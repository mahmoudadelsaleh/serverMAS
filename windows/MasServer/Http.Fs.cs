using System;
using System.Collections.Generic;
using System.IO;
using System.Net.Sockets;
using System.Text;
using System.Web.Script.Serialization;

namespace MasServer
{
    public partial class HttpServer
    {
        private static readonly JavaScriptSerializer FsJson = new JavaScriptSerializer();

        private void FsRoute(Request request, NetworkStream stream)
        {
            string action = request.Path.Substring("/api/fs/".Length);
            Share share = Store.FindShare(Get(request, "s"));
            if (share == null || !Directory.Exists(share.Path))
            {
                SendJson(stream, 404, "{\"error\":\"missing\"}");
                return;
            }
            if (!share.Writable)
            {
                SendJson(stream, 403, "{\"error\":\"readonly\"}");
                return;
            }
            if (!CanWrite(request, share))
            {
                SendJson(stream, 403, "{\"error\":\"token\"}");
                return;
            }

            switch (action)
            {
                case "mkdir": FsMkdir(request, stream, share); return;
                case "rename": FsRename(request, stream, share); return;
                case "delete": FsDelete(request, stream, share); return;
                case "upload/init": FsUploadInit(request, stream, share); return;
                case "upload/chunk": FsUploadChunk(request, stream, share); return;
                case "upload/status": FsUploadStatus(request, stream); return;
                case "upload/finish": FsUploadFinish(request, stream, share); return;
                default: SendJson(stream, 404, "{\"error\":\"action\"}"); return;
            }
        }

        private Dictionary<string, object> Body(Request request)
        {
            try
            {
                Dictionary<string, object> map = FsJson.DeserializeObject(Encoding.UTF8.GetString(request.Body)) as Dictionary<string, object>;
                return map ?? new Dictionary<string, object>();
            }
            catch (Exception)
            {
                return new Dictionary<string, object>();
            }
        }

        private static string Text(Dictionary<string, object> map, string key)
        {
            return map.ContainsKey(key) && map[key] != null ? Convert.ToString(map[key]).Trim() : "";
        }

        private static long Number(Dictionary<string, object> map, string key)
        {
            if (!map.ContainsKey(key) || map[key] == null) return 0L;
            try { return Convert.ToInt64(map[key]); } catch (Exception) { return 0L; }
        }

        private void FsMkdir(Request request, NetworkStream stream, Share share)
        {
            Dictionary<string, object> body = Body(request);
            string name = Text(body, "name");
            if (!Clean(name)) { SendJson(stream, 400, "{\"error\":\"name\"}"); return; }
            string parent = Resolve(share, Get(request, "p"));
            if (parent == null || !Directory.Exists(parent)) { SendJson(stream, 404, "{\"error\":\"missing\"}"); return; }
            string finalName = FreeName(parent, name);
            try
            {
                Directory.CreateDirectory(Path.Combine(parent, finalName));
            }
            catch (Exception)
            {
                SendJson(stream, 500, "{\"error\":\"create\"}");
                return;
            }
            Store.Touch();
            SendJson(stream, 200, FsJson.Serialize(new Dictionary<string, object> { { "name", finalName } }));
        }

        private void FsRename(Request request, NetworkStream stream, Share share)
        {
            Dictionary<string, object> body = Body(request);
            string name = Text(body, "name");
            if (!Clean(name)) { SendJson(stream, 400, "{\"error\":\"name\"}"); return; }
            string full = Resolve(share, Get(request, "p"));
            if (full == null || (!File.Exists(full) && !Directory.Exists(full)))
            {
                SendJson(stream, 404, "{\"error\":\"missing\"}");
                return;
            }
            string parent = Path.GetDirectoryName(full);
            if (parent == null) { SendJson(stream, 400, "{\"error\":\"root\"}"); return; }
            string finalName = FreeName(parent, name);
            try
            {
                if (Directory.Exists(full)) Directory.Move(full, Path.Combine(parent, finalName));
                else File.Move(full, Path.Combine(parent, finalName));
            }
            catch (Exception)
            {
                SendJson(stream, 409, "{\"error\":\"rename\"}");
                return;
            }
            Store.Touch();
            SendJson(stream, 200, FsJson.Serialize(new Dictionary<string, object> { { "name", finalName } }));
        }

        private void FsDelete(Request request, NetworkStream stream, Share share)
        {
            string full = Resolve(share, Get(request, "p"));
            if (full == null || (!File.Exists(full) && !Directory.Exists(full)))
            {
                SendJson(stream, 404, "{\"error\":\"missing\"}");
                return;
            }
            if (string.Equals(Path.GetFullPath(full).TrimEnd('\\'), Path.GetFullPath(share.Path).TrimEnd('\\'), StringComparison.OrdinalIgnoreCase))
            {
                SendJson(stream, 400, "{\"error\":\"root\"}");
                return;
            }
            try
            {
                if (Directory.Exists(full)) Directory.Delete(full, true);
                else File.Delete(full);
            }
            catch (Exception)
            {
                SendJson(stream, 409, "{\"error\":\"delete\"}");
                return;
            }
            Store.Touch();
            SendJson(stream, 200, "{\"ok\":true}");
        }

        private string UploadDir(string uid)
        {
            return Path.Combine(Path.Combine(Path.GetTempPath(), "MasServer"), uid);
        }

        private void FsUploadInit(Request request, NetworkStream stream, Share share)
        {
            Dictionary<string, object> body = Body(request);
            string name = Text(body, "name");
            long size = Number(body, "size");
            if (!Clean(name) || size <= 0)
            {
                SendJson(stream, 400, "{\"error\":\"name\"}");
                return;
            }
            string parent = Resolve(share, Get(request, "p"));
            if (parent == null || !Directory.Exists(parent))
            {
                SendJson(stream, 404, "{\"error\":\"missing\"}");
                return;
            }
            long free = FreeBytes(share);
            long floor = Store.Current.MinFreeMb * 1024L * 1024L;
            if (free >= 0 && free - size < floor)
            {
                SendJson(stream, 507, FsJson.Serialize(new Dictionary<string, object>
                {
                    { "error", "space" }, { "free", free }, { "need", size + floor }, { "minFreeMb", Store.Current.MinFreeMb }
                }));
                return;
            }
            string uid = Store.NewId() + Store.NewId();
            string dir = UploadDir(uid);
            try { Directory.CreateDirectory(dir); }
            catch (Exception) { SendJson(stream, 500, "{\"error\":\"temp\"}"); return; }
            Dictionary<string, object> meta = new Dictionary<string, object>
            {
                { "s", share.Id }, { "p", Get(request, "p") }, { "name", name }, { "size", size }
            };
            File.WriteAllText(Path.Combine(dir, "meta.json"), FsJson.Serialize(meta));
            SendJson(stream, 200, FsJson.Serialize(new Dictionary<string, object>
            {
                { "uid", uid }, { "chunkSize", 1024 * 1024 }
            }));
        }

        private void FsUploadChunk(Request request, NetworkStream stream, Share share)
        {
            string uid = Get(request, "uid");
            int index;
            if (!int.TryParse(Get(request, "i"), out index) || index < 0 || request.Body.Length == 0)
            {
                SendJson(stream, 400, "{\"error\":\"chunk\"}");
                return;
            }
            string dir = UploadDir(uid);
            if (!Directory.Exists(dir)) { SendJson(stream, 404, "{\"error\":\"upload\"}"); return; }
            try
            {
                File.WriteAllBytes(Path.Combine(dir, index.ToString()), request.Body);
            }
            catch (Exception)
            {
                SendJson(stream, 500, "{\"error\":\"disk\"}");
                return;
            }
            SendJson(stream, 200, FsJson.Serialize(new Dictionary<string, object>
            {
                { "i", index }, { "received", request.Body.Length }
            }));
        }

        private void FsUploadStatus(Request request, NetworkStream stream)
        {
            string uid = Get(request, "uid");
            string dir = UploadDir(uid);
            if (!Directory.Exists(dir)) { SendJson(stream, 404, "{\"error\":\"upload\"}"); return; }
            List<int> chunks = new List<int>();
            foreach (string file in Directory.GetFiles(dir))
            {
                int index;
                if (int.TryParse(Path.GetFileName(file), out index)) chunks.Add(index);
            }
            chunks.Sort();
            SendJson(stream, 200, FsJson.Serialize(new Dictionary<string, object> { { "chunks", chunks } }));
        }

        private void FsUploadFinish(Request request, NetworkStream stream, Share share)
        {
            Dictionary<string, object> body = Body(request);
            string uid = Text(body, "uid");
            string dir = UploadDir(uid);
            if (!Directory.Exists(dir)) { SendJson(stream, 404, "{\"error\":\"upload\"}"); return; }
            Dictionary<string, object> meta;
            try
            {
                meta = FsJson.DeserializeObject(File.ReadAllText(Path.Combine(dir, "meta.json"))) as Dictionary<string, object>;
            }
            catch (Exception)
            {
                SendJson(stream, 404, "{\"error\":\"upload\"}");
                return;
            }
            if (meta == null) { SendJson(stream, 404, "{\"error\":\"upload\"}"); return; }
            string name = Convert.ToString(meta["name"]);
            long size = Number(meta, "size");
            string parent = Resolve(share, Convert.ToString(meta["p"]));
            if (parent == null || !Directory.Exists(parent)) { SendJson(stream, 404, "{\"error\":\"missing\"}"); return; }

            long free = FreeBytes(share);
            long floor = Store.Current.MinFreeMb * 1024L * 1024L;
            if (free >= 0 && free - size < floor)
            {
                SendJson(stream, 507, FsJson.Serialize(new Dictionary<string, object>
                {
                    { "error", "space" }, { "free", free }, { "need", size + floor }
                }));
                return;
            }

            List<int> chunks = new List<int>();
            foreach (string file in Directory.GetFiles(dir))
            {
                int index;
                if (int.TryParse(Path.GetFileName(file), out index)) chunks.Add(index);
            }
            chunks.Sort();
            if (chunks.Count == 0) { SendJson(stream, 409, "{\"error\":\"empty\"}"); return; }

            string finalName = FreeName(parent, name);
            string target = Path.Combine(parent, finalName);
            try
            {
                using (FileStream output = new FileStream(target, FileMode.Create, FileAccess.Write, FileShare.None))
                {
                    foreach (int index in chunks)
                    {
                        string part = Path.Combine(dir, index.ToString());
                        if (!File.Exists(part)) continue;
                        byte[] bytes = File.ReadAllBytes(part);
                        output.Write(bytes, 0, bytes.Length);
                    }
                }
            }
            catch (Exception)
            {
                SendJson(stream, 500, "{\"error\":\"write\"}");
                return;
            }
            try { Directory.Delete(dir, true); }
            catch (Exception) { }
            Store.Touch();
            SendJson(stream, 200, FsJson.Serialize(new Dictionary<string, object>
            {
                { "name", finalName }, { "size", size }
            }));
        }

        private static bool Clean(string name)
        {
            if (string.IsNullOrEmpty(name)) return false;
            if (name == "." || name == "..") return false;
            foreach (char bad in Path.GetInvalidFileNameChars())
            {
                if (name.IndexOf(bad) >= 0) return false;
            }
            return name.IndexOf('/') < 0 && name.IndexOf('\\') < 0;
        }

        /// <summary>Never overwrites: «ملف (2).pdf» when the name is taken.</summary>
        private static string FreeName(string folder, string wanted)
        {
            string candidate = wanted;
            int index = 2;
            while (File.Exists(Path.Combine(folder, candidate)) || Directory.Exists(Path.Combine(folder, candidate)))
            {
                string baseName = Path.GetFileNameWithoutExtension(wanted);
                string ext = Path.GetExtension(wanted);
                candidate = baseName + " (" + index + ")" + ext;
                index++;
                if (index > 999) break;
            }
            return candidate;
        }

        private static long FreeBytes(Share share)
        {
            try
            {
                string root = Path.GetPathRoot(Path.GetFullPath(share.Path));
                DriveInfo drive = new DriveInfo(root);
                return drive.AvailableFreeSpace;
            }
            catch (Exception)
            {
                return -1;
            }
        }
    }
}
