using System;
using System.Collections.Generic;
using System.IO;
using System.Web.Script.Serialization;

namespace MasClient
{
    public class ServerEntry
    {
        public string Name { get; set; }
        public string Base { get; set; }
        public string Token { get; set; }
        public long PairedAt { get; set; }
    }

    /// <summary>Paired servers, kept in %APPDATA%\MasClient so they survive restarts.</summary>
    public static class Store
    {
        private static string Folder
        {
            get
            {
                string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "MasClient");
                if (!Directory.Exists(dir)) Directory.CreateDirectory(dir);
                return dir;
            }
        }

        private static string FilePath { get { return Path.Combine(Folder, "servers.json"); } }

        public static List<ServerEntry> Load()
        {
            List<ServerEntry> list = new List<ServerEntry>();
            try
            {
                if (!File.Exists(FilePath)) return list;
                JavaScriptSerializer serializer = new JavaScriptSerializer();
                List<ServerEntry> saved = serializer.Deserialize<List<ServerEntry>>(File.ReadAllText(FilePath));
                if (saved != null) list.AddRange(saved);
            }
            catch (Exception) { }
            return list;
        }

        public static void Save(List<ServerEntry> list)
        {
            try
            {
                JavaScriptSerializer serializer = new JavaScriptSerializer();
                File.WriteAllText(FilePath, serializer.Serialize(list));
            }
            catch (Exception) { }
        }

        public static void Remember(ServerEntry entry)
        {
            List<ServerEntry> list = Load();
            list.RemoveAll(delegate(ServerEntry item) { return item.Base == entry.Base; });
            list.Insert(0, entry);
            Save(list);
        }

        public static void Forget(string baseUrl)
        {
            List<ServerEntry> list = Load();
            list.RemoveAll(delegate(ServerEntry item) { return item.Base == baseUrl; });
            Save(list);
        }
    }
}
