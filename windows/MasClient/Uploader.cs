using System;
using System.Collections.Generic;
using System.IO;
using System.Threading;

namespace MasClient
{
    public class UploadJob
    {
        public string Path;
        public string Rel;
        public string Name;
        public long Size;
        public long Sent;
        public string State = "wait";   // wait, prep, up, done, fail
        public string Error = "";
        public string Uid = "";
        public string Token = "";
        public string FinalName = "";
        public object Tag;
    }

    /// <summary>Chunked, resumable upload queue. Two files go at a time, each chunk is retried.</summary>
    public class Uploader
    {
        public const int ChunkSize = 1024 * 1024;
        private const int MaxActive = 2;

        private readonly ServerEntry server;
        private readonly Action<UploadJob> onUpdate;
        private readonly object gate = new object();
        private readonly Queue<UploadJob> queue = new Queue<UploadJob>();
        private readonly Dictionary<string, string> dirTokens = new Dictionary<string, string>();
        private int active;
        private string folderToken;

        public Uploader(ServerEntry server, Action<UploadJob> onUpdate)
        {
            this.server = server;
            this.onUpdate = onUpdate;
        }

        public void SetFolder(string token)
        {
            lock (gate)
            {
                folderToken = token;
                dirTokens.Clear();
            }
        }

        public void Enqueue(UploadJob job)
        {
            lock (gate) { queue.Enqueue(job); }
            Notify(job);
            Pump();
        }

        private void Pump()
        {
            lock (gate)
            {
                while (active < MaxActive && queue.Count > 0)
                {
                    UploadJob job = queue.Dequeue();
                    active++;
                    ThreadPool.QueueUserWorkItem(delegate(object state)
                    {
                        UploadJob current = (UploadJob)state;
                        try { Work(current); }
                        catch (Exception error) { Fail(current, Describe(error)); }
                        finally
                        {
                            lock (gate) { active--; }
                            Pump();
                        }
                    }, job);
                }
            }
        }

        private string FsQuery(string shareId, string token)
        {
            string query = "?s=" + Uri.EscapeDataString(shareId);
            if (!string.IsNullOrEmpty(token)) query += "&t=" + Uri.EscapeDataString(token);
            return query;
        }

        public string ShareId;
        public string RootToken;

        private string EnsureFolder(string rel)
        {
            if (string.IsNullOrEmpty(rel)) return RootToken;
            string[] parts = rel.Split(new char[] { '/', '\\' }, StringSplitOptions.RemoveEmptyEntries);
            string acc = "";
            string token = RootToken;
            foreach (string part in parts)
            {
                acc = acc.Length == 0 ? part : acc + "/" + part;
                string known;
                if (dirTokens.TryGetValue(acc, out known)) { token = known; continue; }
                Dictionary<string, object> body = new Dictionary<string, object>();
                body["name"] = part;
                Api.Reply reply = Api.Post(server.Base, "/api/fs/mkdir" + FsQuery(ShareId, token), server.Token, body);
                if (!reply.Ok) throw new UploadError(reply);
                token = Api.Str(reply.Body, "t");
                dirTokens[acc] = token;
            }
            return token;
        }

        private void Work(UploadJob job)
        {
            job.State = "prep";
            Notify(job);

            string token = EnsureFolder(job.Rel);

            Dictionary<string, object> init = new Dictionary<string, object>();
            init["name"] = job.Name;
            init["size"] = job.Size;
            Api.Reply started = Api.Post(server.Base, "/api/fs/upload/init" + FsQuery(ShareId, token), server.Token, init);
            if (!started.Ok) throw new UploadError(started);
            job.Uid = Api.Str(started.Body, "uid");
            job.Token = token;
            long chunkSize = Api.Num(started.Body, "chunkSize");
            if (chunkSize <= 0) chunkSize = ChunkSize;

            HashSet<long> have = new HashSet<long>();
            Api.Reply status = Api.Get(server.Base, "/api/fs/upload/status?uid=" + Uri.EscapeDataString(job.Uid), server.Token);
            foreach (object item in Api.List(status.Body, "chunks"))
            {
                try { have.Add(Convert.ToInt64(item)); }
                catch (Exception) { }
            }

            job.State = "up";
            Notify(job);

            using (FileStream stream = new FileStream(job.Path, FileMode.Open, FileAccess.Read, FileShare.Read))
            {
                byte[] buffer = new byte[chunkSize];
                long index = 0;
                long position = 0;
                while (position < job.Size)
                {
                    int want = (int)Math.Min(chunkSize, job.Size - position);
                    if (have.Contains(index))
                    {
                        position += want;
                        job.Sent = position;
                        Notify(job);
                        index++;
                        continue;
                    }
                    stream.Seek(position, SeekOrigin.Begin);
                    int read = 0;
                    while (read < want)
                    {
                        int got = stream.Read(buffer, read, want - read);
                        if (got <= 0) break;
                        read += got;
                    }
                    if (read <= 0) break;
                    SendChunk(job, buffer, read, index, token);
                    position += read;
                    job.Sent = position;
                    Notify(job);
                    index++;
                }
            }

            Dictionary<string, object> finish = new Dictionary<string, object>();
            finish["uid"] = job.Uid;
            Api.Reply done = Api.Post(server.Base, "/api/fs/upload/finish" + FsQuery(ShareId, token), server.Token, finish);
            if (!done.Ok) throw new UploadError(done);
            job.FinalName = Api.Str(done.Body, "name");
            job.State = "done";
            job.Sent = job.Size;
            Notify(job);
        }

        private void SendChunk(UploadJob job, byte[] buffer, int length, long index, string token)
        {
            string path = "/api/fs/upload/chunk" + FsQuery(ShareId, token) + "&uid=" + Uri.EscapeDataString(job.Uid) + "&i=" + index;
            for (int attempt = 1; ; attempt++)
            {
                Api.Reply reply = Api.SendBytes(server.Base, path, server.Token, buffer, 0, length);
                if (reply.Ok) return;
                if (attempt >= 3) throw new UploadError(reply);
                Thread.Sleep(800);
            }
        }

        private void Fail(UploadJob job, string message)
        {
            job.State = "fail";
            job.Error = message;
            Notify(job);
        }

        private void Notify(UploadJob job)
        {
            Action<UploadJob> handler = onUpdate;
            if (handler != null) handler(job);
        }

        private string Describe(Exception error)
        {
            UploadError upload = error as UploadError;
            if (upload != null) return upload.Message;
            if (error is IOException) return "مش قادر أقرأ الملف";
            return "فشل الرفع";
        }
    }

    public class UploadError : Exception
    {
        public UploadError(Api.Reply reply)
            : base(Text(reply))
        {
        }

        private static string Text(Api.Reply reply)
        {
            string kind = reply.Error;
            if (kind == "space" || reply.Code == 507) return "مساحة الخادم قربت تخلص";
            if (kind == "nogrant") return "المجلد مش متفعّل للكتابة على الجهاز";
            if (kind == "readonly") return "المجلد للقراءة بس";
            if (kind == "token") return "محتاج ربط الجهاز تاني";
            if (reply.Code == 403) return "مش مسموح";
            if (reply.Code < 0) return "الشبكة قطعت";
            return "فشل الرفع (" + reply.Code + ")";
        }
    }
}
