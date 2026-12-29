using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Net.Sockets;
using System.Text;
using System.Web.Script.Serialization;

namespace MasServer
{
    public partial class HttpServer
    {
        private static readonly JavaScriptSerializer J = new JavaScriptSerializer();

        // ------------------------------------------------------------- auth

        private Device Device(Request request)
        {
            string token = Header(request, "x-mas-token");
            if (string.IsNullOrEmpty(token)) token = Get(request, "token");
            Device device = Store.FindDevice(token);
            if (device != null) device.LastSeen = DateTime.Now.Ticks;
            return device;
        }

        private string SessionOf(Request request)
        {
            string cookie = Header(request, "cookie");
            if (string.IsNullOrEmpty(cookie)) return "";
            foreach (string part in cookie.Split(';'))
            {
                string trimmed = part.Trim();
                if (trimmed.StartsWith("SID="))
                {
                    string sid = trimmed.Substring(4);
                    DateTime expiry;
                    if (sessions.TryGetValue(sid, out expiry) && expiry > DateTime.UtcNow) return sid;
                    return "";
                }
            }
            return "";
        }

        private bool IsLoopback(Request request)
        {
            return request.Remote == "127.0.0.1" || request.Remote == "::1";
        }

        private bool CanWrite(Request request, Share share)
        {
            if (share == null || !share.Writable) return false;
            if (Device(request) != null) return true;
            if (SessionOf(request).Length > 0) return true;
            return IsLoopback(request);
        }

        private void Login(Request request, NetworkStream stream)
        {
            string body = Encoding.UTF8.GetString(request.Body);
            string password = "";
            if (body.TrimStart().StartsWith("{"))
            {
                try
                {
                    Dictionary<string, object> map = J.DeserializeObject(body) as Dictionary<string, object>;
                    if (map != null && map.ContainsKey("password")) password = Convert.ToString(map["password"]);
                }
                catch (Exception) { }
            }
            else
            {
                foreach (string pair in body.Split('&'))
                {
                    if (pair.StartsWith("password=")) password = Uri.UnescapeDataString(pair.Substring(9).Replace("+", " "));
                }
            }

            string expected = Store.Current.Password ?? "";
            if (expected.Length == 0)
            {
                SendJson(stream, 403, "{\"error\":\"nopassword\"}");
                return;
            }
            if (password != expected)
            {
                SendJson(stream, 403, "{\"error\":\"password\"}");
                return;
            }
            string sid = Store.NewToken();
            sessions[sid] = DateTime.UtcNow.AddDays(7);
            string head = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\n" +
                "Set-Cookie: SID=" + sid + "; Path=/; HttpOnly; SameSite=Lax\r\n" +
                "Content-Length: 11\r\nConnection: close\r\n\r\n{\"ok\":true}";
            byte[] bytes = Encoding.UTF8.GetBytes(head);
            stream.Write(bytes, 0, bytes.Length);
            stream.Flush();
        }

        private void Logout(Request request, NetworkStream stream)
        {
            string sid = SessionOf(request);
            if (sid.Length > 0) sessions.Remove(sid);
            string head = "HTTP/1.1 302 Found\r\nLocation: /\r\nSet-Cookie: SID=; Path=/; Max-Age=0\r\n" +
                "Content-Length: 0\r\nConnection: close\r\n\r\n";
            byte[] bytes = Encoding.UTF8.GetBytes(head);
            stream.Write(bytes, 0, bytes.Length);
            stream.Flush();
        }

        // ------------------------------------------------------------ pairing

        private string InfoJson()
        {
            return J.Serialize(new Dictionary<string, object>
            {
                { "app", "mas-server" },
                { "name", Store.Current.SiteTitle },
                { "version", Version },
                { "port", Port },
                { "pairing", PairingOpen },
                { "writable", true }
            });
        }

        private static DateTime pairingUntil = DateTime.MinValue;
        private static string pairingCode = "";

        public static bool PairingOpen { get { return DateTime.UtcNow < pairingUntil; } }

        public static string OpenPairing()
        {
            Random random = new Random();
            pairingCode = random.Next(100000, 999999).ToString(CultureInfo.InvariantCulture);
            pairingUntil = DateTime.UtcNow.AddMinutes(5);
            return pairingCode;
        }

        public static string CurrentCode { get { return PairingOpen ? pairingCode : ""; } }
        public static void ClosePairing() { pairingUntil = DateTime.MinValue; pairingCode = ""; }

        private void Pair(Request request, NetworkStream stream)
        {
            if (!PairingOpen)
            {
                SendJson(stream, 403, "{\"error\":\"closed\"}");
                return;
            }
            string code = "";
            string name = "";
            try
            {
                Dictionary<string, object> map = J.DeserializeObject(Encoding.UTF8.GetString(request.Body)) as Dictionary<string, object>;
                if (map != null)
                {
                    if (map.ContainsKey("code")) code = Convert.ToString(map["code"]).Trim();
                    if (map.ContainsKey("name")) name = Convert.ToString(map["name"]).Trim();
                }
            }
            catch (Exception) { }
            if (code != pairingCode)
            {
                SendJson(stream, 403, "{\"error\":\"code\"}");
                return;
            }
            Device device = new Device();
            device.Id = Store.NewId();
            device.Name = name.Length == 0 ? "جهاز" : name;
            device.Token = Store.NewToken();
            device.CreatedAt = DateTime.Now.Ticks;
            Store.Current.Devices.Add(device);
            Store.Save();
            ClosePairing();
            SendJson(stream, 200, J.Serialize(new Dictionary<string, object>
            {
                { "token", device.Token },
                { "deviceId", device.Id },
                { "name", device.Name },
                { "server", Store.Current.SiteTitle },
                { "port", Port }
            }));
        }

        // ------------------------------------------------------- library json

        private string SiteJson(Request request)
        {
            List<object> items = new List<object>();
            foreach (Share share in Store.Current.Shares)
            {
                if (!Directory.Exists(share.Path)) continue;
                items.Add(new Dictionary<string, object>
                {
                    { "id", share.Id },
                    { "title", share.Name },
                    { "category", string.IsNullOrEmpty(share.Section) ? "مجلدات" : share.Section },
                    { "kind", "folder" },
                    { "kindLabel", "مجلد" },
                    { "size", "" },
                    { "sizeBytes", 0 },
                    { "date", "" },
                    { "url", "/f?s=" + share.Id },
                    { "download", "" },
                    { "mime", "inode/directory" },
                    { "writable", share.Writable }
                });
            }
            return J.Serialize(new Dictionary<string, object>
            {
                { "title", Store.Current.SiteTitle },
                { "user", SessionOf(request).Length > 0 ? "مالك" : "زائر" },
                { "isAdmin", SessionOf(request).Length > 0 || IsLoopback(request) },
                { "version", Store.Revision },
                { "totalSize", "" },
                { "themeLabel", "MAS" },
                { "categories", new List<object>() },
                { "items", items }
            });
        }

        private void Browse(Request request, NetworkStream stream)
        {
            Share share = Store.FindShare(Get(request, "s"));
            if (share == null || !Directory.Exists(share.Path))
            {
                SendJson(stream, 404, "{\"error\":\"missing\"}");
                return;
            }
            string relative = Get(request, "p");
            string full = Resolve(share, relative);
            if (full == null || !Directory.Exists(full))
            {
                SendJson(stream, 404, "{\"error\":\"missing\"}");
                return;
            }
            List<object> items = new List<object>();
            try
            {
                foreach (string dir in Directory.GetDirectories(full))
                {
                    DirectoryInfo info = new DirectoryInfo(dir);
                    if (info.Name.StartsWith(".")) continue;
                    string path = Join(relative, info.Name);
                    items.Add(new Dictionary<string, object>
                    {
                        { "id", path },
                        { "title", info.Name },
                        { "kind", "folder" },
                        { "kindLabel", "مجلد" },
                        { "size", "" },
                        { "sizeBytes", 0 },
                        { "date", info.LastWriteTime.ToString("d MMM yyyy", CultureInfo.InvariantCulture) },
                        { "url", "/f?s=" + share.Id + "&p=" + Uri.EscapeDataString(path) },
                        { "download", "" },
                        { "mime", "inode/directory" },
                        { "writable", share.Writable }
                    });
                }
                foreach (string file in Directory.GetFiles(full))
                {
                    FileInfo info = new FileInfo(file);
                    if (info.Name.StartsWith(".")) continue;
                    string path = Join(relative, info.Name);
                    items.Add(new Dictionary<string, object>
                    {
                        { "id", path },
                        { "title", info.Name },
                        { "kind", Mime.Kind(file) },
                        { "kindLabel", Mime.KindLabel(file) },
                        { "size", Mime.Size(info.Length) },
                        { "sizeBytes", info.Length },
                        { "date", info.LastWriteTime.ToString("d MMM yyyy", CultureInfo.InvariantCulture) },
                        { "url", "/d?s=" + share.Id + "&p=" + Uri.EscapeDataString(path) },
                        { "download", "/d?s=" + share.Id + "&p=" + Uri.EscapeDataString(path) + "&dl=1" },
                        { "mime", Mime.For(file) },
                        { "writable", share.Writable }
                    });
                }
            }
            catch (Exception)
            {
            }
            SendJson(stream, 200, J.Serialize(new Dictionary<string, object>
            {
                { "title", Store.Current.SiteTitle },
                { "shareTitle", share.Name },
                { "shareId", share.Id },
                { "writable", share.Writable },
                { "canWrite", share.Writable && CanWrite(request, share) },
                { "path", relative },
                { "user", SessionOf(request).Length > 0 ? "مالك" : "زائر" },
                { "isAdmin", SessionOf(request).Length > 0 || IsLoopback(request) },
                { "version", Store.Revision },
                { "themeLabel", "MAS" },
                { "items", items }
            }));
        }

        private static string Join(string relative, string name)
        {
            return string.IsNullOrEmpty(relative) ? name : relative + "/" + name;
        }
    }
}
