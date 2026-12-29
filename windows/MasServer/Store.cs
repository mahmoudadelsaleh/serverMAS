using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Web.Script.Serialization;

namespace MasServer
{
    public class Share
    {
        public string Id { get; set; }
        public string Name { get; set; }
        public string Path { get; set; }
        public string Section { get; set; }
        public bool Writable { get; set; }
        public bool Public { get; set; }
    }

    public class Device
    {
        public string Id { get; set; }
        public string Name { get; set; }
        public string Token { get; set; }
        public long CreatedAt { get; set; }
        public long LastSeen { get; set; }
    }

    public class Config
    {
        public int Port { get; set; }
        public string SiteTitle { get; set; }
        public int MinFreeMb { get; set; }
        public string Password { get; set; }
        public List<Share> Shares { get; set; }
        public List<Device> Devices { get; set; }

        public Config()
        {
            Port = 9999;
            SiteTitle = "Mahmoud Library Sharing";
            MinFreeMb = 300;
            Password = "";
            Shares = new List<Share>();
            Devices = new List<Device>();
        }
    }

    /// <summary>Config, shares and paired devices, kept in %APPDATA%\MasServer\server.json.</summary>
    public static class Store
    {
        private static readonly object Gate = new object();
        private static Config config;

        public static string Folder
        {
            get
            {
                string dir = System.IO.Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "MasServer");
                if (!Directory.Exists(dir)) Directory.CreateDirectory(dir);
                return dir;
            }
        }

        private static string FilePath { get { return System.IO.Path.Combine(Folder, "server.json"); } }

        public static Config Current
        {
            get
            {
                lock (Gate)
                {
                    if (config == null) config = Load();
                    return config;
                }
            }
        }

        private static Config Load()
        {
            try
            {
                if (File.Exists(FilePath))
                {
                    JavaScriptSerializer serializer = new JavaScriptSerializer();
                    Config loaded = serializer.Deserialize<Config>(File.ReadAllText(FilePath));
                    if (loaded != null)
                    {
                        if (loaded.Shares == null) loaded.Shares = new List<Share>();
                        if (loaded.Devices == null) loaded.Devices = new List<Device>();
                        if (loaded.Port < 1024 || loaded.Port > 65535) loaded.Port = 9999;
                        if (loaded.MinFreeMb <= 0) loaded.MinFreeMb = 300;
                        if (string.IsNullOrEmpty(loaded.SiteTitle)) loaded.SiteTitle = "Mahmoud Library Sharing";
                        return loaded;
                    }
                }
            }
            catch (Exception)
            {
            }
            return new Config();
        }

        public static int Revision = 1;

        public static void Touch() { Revision++; }

        public static void Save()
        {
            Revision++;
            lock (Gate)
            {
                try
                {
                    JavaScriptSerializer serializer = new JavaScriptSerializer();
                    File.WriteAllText(FilePath, serializer.Serialize(config));
                }
                catch (Exception)
                {
                }
            }
        }

        public static string NewId()
        {
            byte[] bytes = new byte[5];
            using (RandomNumberGenerator rng = RandomNumberGenerator.Create()) rng.GetBytes(bytes);
            return BitConverter.ToString(bytes).Replace("-", "").ToLowerInvariant();
        }

        public static string NewToken()
        {
            byte[] bytes = new byte[24];
            using (RandomNumberGenerator rng = RandomNumberGenerator.Create()) rng.GetBytes(bytes);
            return Convert.ToBase64String(bytes).Replace("+", "-").Replace("/", "_").Replace("=", "");
        }

        public static Share FindShare(string id)
        {
            if (string.IsNullOrEmpty(id)) return null;
            foreach (Share share in Current.Shares)
            {
                if (share.Id == id) return share;
            }
            return null;
        }

        public static Device FindDevice(string token)
        {
            if (string.IsNullOrEmpty(token)) return null;
            foreach (Device device in Current.Devices)
            {
                if (device.Token == token) return device;
            }
            return null;
        }
    }
}
