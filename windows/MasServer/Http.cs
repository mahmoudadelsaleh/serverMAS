using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;

namespace MasServer
{
    /// <summary>
    /// A small HTTP server on a raw socket, so it runs on Windows 7 without admin
    /// rights and without reserving a URL. One request per connection.
    /// </summary>
    public partial class HttpServer
    {
        public const string Version = "1.0.0";
        private const int MaxHead = 16384;

        private TcpListener listener;
        private Thread loop;
        private volatile bool running;
        private readonly JavaScriptSerializer json = new JavaScriptSerializer();
        private readonly Dictionary<string, DateTime> sessions = new Dictionary<string, DateTime>();

        public int Port { get; private set; }
        public Action<string> Log;

        public bool Running { get { return running; } }

        public void Start(int port)
        {
            Stop();
            Port = port;
            listener = new TcpListener(IPAddress.Any, port);
            listener.Start();
            running = true;
            loop = new Thread(AcceptLoop);
            loop.IsBackground = true;
            loop.Start();
        }

        public void Stop()
        {
            running = false;
            try { if (listener != null) listener.Stop(); }
            catch (Exception) { }
            listener = null;
        }

        private void AcceptLoop()
        {
            while (running)
            {
                TcpClient client = null;
                try
                {
                    client = listener.AcceptTcpClient();
                }
                catch (Exception)
                {
                    if (!running) return;
                    continue;
                }
                ThreadPool.QueueUserWorkItem(delegate(object state)
                {
                    TcpClient connection = (TcpClient)state;
                    try
                    {
                        connection.ReceiveTimeout = 20000;
                        connection.SendTimeout = 60000;
                        using (NetworkStream stream = connection.GetStream())
                        {
                            Handle(stream, connection.Client.RemoteEndPoint as IPEndPoint);
                        }
                    }
                    catch (Exception)
                    {
                    }
                    finally
                    {
                        try { connection.Close(); }
                        catch (Exception) { }
                    }
                }, client);
            }
        }

        private class Request
        {
            public string Method;
            public string Path;
            public Dictionary<string, string> Query = new Dictionary<string, string>();
            public Dictionary<string, string> Headers = new Dictionary<string, string>();
            public byte[] Body = new byte[0];
            public string Remote;
        }

        private void Handle(NetworkStream stream, IPEndPoint remote)
        {
            Request request = ReadRequest(stream);
            if (request == null)
            {
                Write(stream, 400, "text/plain; charset=utf-8", Encoding.UTF8.GetBytes("طلب غير صالح"));
                return;
            }
            request.Remote = remote == null ? "127.0.0.1" : remote.Address.ToString();
            Route(request, stream);
        }

        private Request ReadRequest(NetworkStream stream)
        {
            string head = ReadHead(stream);
            if (string.IsNullOrEmpty(head)) return null;
            string[] lines = head.Split(new string[] { "\r\n" }, StringSplitOptions.None);
            if (lines.Length == 0) return null;
            string[] parts = lines[0].Split(' ');
            if (parts.Length < 2) return null;

            Request request = new Request();
            request.Method = parts[0].ToUpperInvariant();
            string target = parts[1];
            string rawPath = target;
            int mark = target.IndexOf('?');
            if (mark >= 0)
            {
                rawPath = target.Substring(0, mark);
                string query = target.Substring(mark + 1);
                foreach (string pair in query.Split('&'))
                {
                    if (pair.Length == 0) continue;
                    int equals = pair.IndexOf('=');
                    string key = equals >= 0 ? pair.Substring(0, equals) : pair;
                    string value = equals >= 0 ? pair.Substring(equals + 1) : "";
                    request.Query[Uri.UnescapeDataString(key)] = Uri.UnescapeDataString(value);
                }
            }
            request.Path = Uri.UnescapeDataString(rawPath);

            for (int i = 1; i < lines.Length; i++)
            {
                int colon = lines[i].IndexOf(':');
                if (colon <= 0) continue;
                string name = lines[i].Substring(0, colon).Trim().ToLowerInvariant();
                string value = lines[i].Substring(colon + 1).Trim();
                request.Headers[name] = value;
            }

            int length = 0;
            string contentLength;
            if (request.Headers.TryGetValue("content-length", out contentLength))
            {
                int.TryParse(contentLength, out length);
            }
            if (length > 0)
            {
                int cap = request.Path.StartsWith("/api/fs/upload/chunk") ? 8 * 1024 * 1024 : 256 * 1024;
                int want = Math.Min(length, cap);
                byte[] body = new byte[want];
                int total = 0;
                while (total < want)
                {
                    int read = stream.Read(body, total, want - total);
                    if (read <= 0) break;
                    total += read;
                }
                if (total != want)
                {
                    byte[] trimmed = new byte[total];
                    Buffer.BlockCopy(body, 0, trimmed, 0, total);
                    body = trimmed;
                }
                request.Body = body;
            }
            return request;
        }

        private string ReadHead(NetworkStream stream)
        {
            MemoryStream buffer = new MemoryStream();
            byte[] one = new byte[1];
            int matched = 0;
            while (buffer.Length < MaxHead)
            {
                int read = stream.Read(one, 0, 1);
                if (read <= 0) break;
                buffer.WriteByte(one[0]);
                if ((matched == 0 || matched == 2) && one[0] == 13) matched++;
                else if ((matched == 1 || matched == 3) && one[0] == 10) matched++;
                else matched = 0;
                if (matched == 4) break;
            }
            return Encoding.UTF8.GetString(buffer.ToArray());
        }

        private void Route(Request request, NetworkStream stream)
        {
            if (request.Method != "GET" && request.Method != "HEAD" && request.Method != "POST")
            {
                Write(stream, 405, "text/plain; charset=utf-8", Encoding.UTF8.GetBytes("طريقة غير مسموحة"));
                return;
            }
            bool head = request.Method == "HEAD";

            if (request.Path == "/api/info") { SendJson(stream, 200, InfoJson()); return; }
            if (request.Path == "/api/pair/request" && request.Method == "POST")
            {
                string name = "";
                try
                {
                    Dictionary<string, object> map = J.DeserializeObject(Encoding.UTF8.GetString(request.Body)) as Dictionary<string, object>;
                    if (map != null && map.ContainsKey("name")) name = Convert.ToString(map["name"]);
                }
                catch (Exception) { }
                PairRequest asked = PairRequests.Create(name);
                SendJson(stream, 200, J.Serialize(new Dictionary<string, object>
                {
                    { "id", asked.Id }, { "state", asked.State }, { "seconds", 300 }
                }));
                return;
            }

            if (request.Path == "/api/pair/status")
            {
                PairRequest asked = PairRequests.Get(Get(request, "id"));
                if (asked == null)
                {
                    SendJson(stream, 404, "{\"error\":\"missing\"}");
                    return;
                }
                Dictionary<string, object> map = new Dictionary<string, object>();
                map["state"] = asked.State;
                map["name"] = asked.Name;
                if (asked.State == "approved")
                {
                    map["token"] = asked.Token;
                    map["server"] = Store.Current.SiteTitle;
                    map["port"] = Port;
                }
                SendJson(stream, 200, J.Serialize(map));
                return;
            }
            if (request.Path == "/api/pair" && request.Method == "POST") { Pair(request, stream); return; }
            if (request.Path == "/api/version") { SendJson(stream, 200, "{\"version\":" + Store.Revision + "}"); return; }
            if (request.Path == "/favicon.ico") { Write(stream, 204, "text/plain", new byte[0]); return; }
            if (request.Path == "/login" && request.Method == "POST") { Login(request, stream); return; }
            if (request.Path == "/logout") { Logout(request, stream); return; }
            if (request.Path == "/api/site") { SendJson(stream, 200, SiteJson(request)); return; }
            if (request.Path == "/api/browse") { Browse(request, stream); return; }
            if (request.Path == "/d") { ServeFile(request, stream, head); return; }
            if (request.Path == "/" || request.Path == "/f") { SendHtml(stream, 200, Web.Page(Store.Current.SiteTitle), head); return; }

            if (request.Path.StartsWith("/api/fs/"))
            {
                if (request.Method != "POST") { SendJson(stream, 405, "{\"error\":\"method\"}"); return; }
                FsRoute(request, stream);
                return;
            }

            Write(stream, 404, "text/html; charset=utf-8", Encoding.UTF8.GetBytes(Web.Message("الصفحة غير موجودة")));
        }

        // ------------------------------------------------------------- responses

        private void Write(NetworkStream stream, int code, string contentType, byte[] body)
        {
            string head = "HTTP/1.1 " + code + " " + Reason(code) + "\r\n" +
                "Content-Type: " + contentType + "\r\n" +
                "Content-Length: " + body.Length + "\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n";
            byte[] headBytes = Encoding.UTF8.GetBytes(head);
            stream.Write(headBytes, 0, headBytes.Length);
            if (body.Length > 0) stream.Write(body, 0, body.Length);
            stream.Flush();
        }

        private void SendJson(NetworkStream stream, int code, string body)
        {
            Write(stream, code, "application/json; charset=utf-8", Encoding.UTF8.GetBytes(body));
        }

        private void SendHtml(NetworkStream stream, int code, string body, bool headOnly)
        {
            byte[] bytes = Encoding.UTF8.GetBytes(body);
            if (!headOnly) { Write(stream, code, "text/html; charset=utf-8", bytes); return; }
            string head = "HTTP/1.1 " + code + " " + Reason(code) + "\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: " + bytes.Length + "\r\nConnection: close\r\n\r\n";
            byte[] headBytes = Encoding.UTF8.GetBytes(head);
            stream.Write(headBytes, 0, headBytes.Length);
            stream.Flush();
        }

        private static string Reason(int code)
        {
            switch (code)
            {
                case 200: return "OK";
                case 204: return "No Content";
                case 206: return "Partial Content";
                case 302: return "Found";
                case 400: return "Bad Request";
                case 403: return "Forbidden";
                case 404: return "Not Found";
                case 405: return "Method Not Allowed";
                case 409: return "Conflict";
                case 416: return "Range Not Satisfiable";
                case 500: return "Server Error";
                case 507: return "Insufficient Storage";
                default: return "OK";
            }
        }

        private void ServeFile(Request request, NetworkStream stream, bool headOnly)
        {
            Share share = Store.FindShare(Get(request, "s"));
            if (share == null) { Write(stream, 404, "text/html; charset=utf-8", Encoding.UTF8.GetBytes(Web.Message("الملف غير موجود"))); return; }
            string relative = Get(request, "p");
            string full = Resolve(share, relative);
            if (full == null || !File.Exists(full))
            {
                Write(stream, 404, "text/html; charset=utf-8", Encoding.UTF8.GetBytes(Web.Message("الملف غير موجود")));
                return;
            }
            FileInfo info = new FileInfo(full);
            long size = info.Length;
            long start = 0;
            long end = size - 1;
            bool partial = false;
            string range = Header(request, "range");
            if (!string.IsNullOrEmpty(range) && range.StartsWith("bytes="))
            {
                string spec = range.Substring(6).Split(',')[0].Trim();
                string first = spec.Split('-')[0].Trim();
                string last = spec.Contains("-") ? spec.Substring(spec.IndexOf('-') + 1).Trim() : "";
                long from;
                if (first.Length == 0 && long.TryParse(last, out from) && from > 0)
                {
                    start = Math.Max(0, size - from);
                    partial = true;
                }
                else if (long.TryParse(first, out from))
                {
                    if (from >= size)
                    {
                        string head416 = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + size + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                        byte[] bytes416 = Encoding.UTF8.GetBytes(head416);
                        stream.Write(bytes416, 0, bytes416.Length);
                        stream.Flush();
                        return;
                    }
                    start = from;
                    long to;
                    if (last.Length > 0 && long.TryParse(last, out to)) end = Math.Min(to, size - 1);
                    partial = true;
                }
            }

            long length = size > 0 ? end - start + 1 : 0;
            string type = Mime.For(full);
            string header = "HTTP/1.1 " + (partial ? "206 Partial Content" : "200 OK") + "\r\n" +
                "Content-Type: " + type + "\r\n" +
                "Accept-Ranges: bytes\r\n" +
                "Content-Length: " + length + "\r\n" +
                (partial ? "Content-Range: bytes " + start + "-" + end + "/" + size + "\r\n" : "") +
                "Connection: close\r\n\r\n";
            byte[] headerBytes = Encoding.UTF8.GetBytes(header);
            stream.Write(headerBytes, 0, headerBytes.Length);
            if (headOnly) { stream.Flush(); return; }

            using (FileStream file = new FileStream(full, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
            {
                file.Seek(start, SeekOrigin.Begin);
                byte[] buffer = new byte[64 * 1024];
                long left = length;
                while (left > 0)
                {
                    int want = (int)Math.Min(buffer.Length, left);
                    int read = file.Read(buffer, 0, want);
                    if (read <= 0) break;
                    stream.Write(buffer, 0, read);
                    left -= read;
                }
            }
            stream.Flush();
        }

        /// <summary>Maps a relative path onto the share folder, refusing anything that escapes it.</summary>
        private string Resolve(Share share, string relative)
        {
            try
            {
                string root = Path.GetFullPath(share.Path);
                string combined = Path.GetFullPath(Path.Combine(root, (relative ?? "").Replace('/', Path.DirectorySeparatorChar)));
                if (!combined.StartsWith(root, StringComparison.OrdinalIgnoreCase)) return null;
                return combined;
            }
            catch (Exception)
            {
                return null;
            }
        }

        private static string Get(Request request, string key)
        {
            string value;
            return request.Query.TryGetValue(key, out value) ? value : "";
        }

        private static string Header(Request request, string key)
        {
            string value;
            return request.Headers.TryGetValue(key, out value) ? value : "";
        }
    }
}
