using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Text;
using System.Web.Script.Serialization;

namespace MasClient
{
    /// <summary>Small JSON-over-HTTP helper. The token is the whole permission on the server.</summary>
    public static class Api
    {
        private static readonly JavaScriptSerializer Serializer = new JavaScriptSerializer();

        public class Reply
        {
            public int Code;
            public Dictionary<string, object> Body;
            public bool Ok { get { return Code >= 200 && Code < 300; } }
            public string Error
            {
                get { return Body != null && Body.ContainsKey("error") ? Convert.ToString(Body["error"]) : ""; }
            }
        }

        public static Reply Get(string baseUrl, string path, string token)
        {
            return Send(baseUrl, path, token, "GET", null, null);
        }

        public static Reply Post(string baseUrl, string path, string token, Dictionary<string, object> body)
        {
            string json = body == null ? "{}" : Serializer.Serialize(body);
            return Send(baseUrl, path, token, "POST", Encoding.UTF8.GetBytes(json), "application/json; charset=utf-8");
        }

        public static Reply SendBytes(string baseUrl, string path, string token, byte[] bytes, int offset, int count)
        {
            byte[] slice = new byte[count];
            Buffer.BlockCopy(bytes, offset, slice, 0, count);
            return Send(baseUrl, path, token, "POST", slice, "application/octet-stream");
        }

        private static Reply Send(string baseUrl, string path, string token, string method, byte[] payload, string contentType)
        {
            Reply reply = new Reply();
            HttpWebRequest request = null;
            try
            {
                request = (HttpWebRequest)WebRequest.Create(baseUrl.TrimEnd('/') + path);
                request.Method = method;
                request.Timeout = 15000;
                request.ReadWriteTimeout = 120000;
                request.Accept = "application/json";
                if (!string.IsNullOrEmpty(token)) request.Headers["X-Mas-Token"] = token;
                if (payload != null)
                {
                    request.ContentType = contentType;
                    request.ContentLength = payload.Length;
                    using (Stream stream = request.GetRequestStream())
                    {
                        stream.Write(payload, 0, payload.Length);
                    }
                }
                using (HttpWebResponse response = (HttpWebResponse)request.GetResponse())
                {
                    reply.Code = (int)response.StatusCode;
                    reply.Body = ReadJson(response);
                }
            }
            catch (WebException error)
            {
                HttpWebResponse response = error.Response as HttpWebResponse;
                if (response != null)
                {
                    reply.Code = (int)response.StatusCode;
                    reply.Body = ReadJson(response);
                }
                else
                {
                    reply.Code = -1;
                    reply.Body = new Dictionary<string, object>();
                }
            }
            catch (Exception)
            {
                reply.Code = -1;
                reply.Body = new Dictionary<string, object>();
            }
            return reply;
        }

        private static Dictionary<string, object> ReadJson(HttpWebResponse response)
        {
            try
            {
                using (Stream stream = response.GetResponseStream())
                {
                    if (stream == null) return new Dictionary<string, object>();
                    using (StreamReader reader = new StreamReader(stream, Encoding.UTF8))
                    {
                        string text = reader.ReadToEnd();
                        if (string.IsNullOrWhiteSpace(text)) return new Dictionary<string, object>();
                        object parsed = Serializer.DeserializeObject(text);
                        Dictionary<string, object> map = parsed as Dictionary<string, object>;
                        return map ?? new Dictionary<string, object>();
                    }
                }
            }
            catch (Exception)
            {
                return new Dictionary<string, object>();
            }
        }

        public static Dictionary<string, object> Map(object value)
        {
            Dictionary<string, object> map = value as Dictionary<string, object>;
            return map ?? new Dictionary<string, object>();
        }

        public static object[] List(Dictionary<string, object> map, string key)
        {
            if (map == null || !map.ContainsKey(key)) return new object[0];
            object[] array = map[key] as object[];
            return array ?? new object[0];
        }

        public static string Str(Dictionary<string, object> map, string key)
        {
            if (map == null || !map.ContainsKey(key) || map[key] == null) return "";
            return Convert.ToString(map[key]);
        }

        public static bool Flag(Dictionary<string, object> map, string key)
        {
            if (map == null || !map.ContainsKey(key) || map[key] == null) return false;
            object value = map[key];
            if (value is bool) return (bool)value;
            return Convert.ToString(value) == "true";
        }

        public static long Num(Dictionary<string, object> map, string key)
        {
            if (map == null || !map.ContainsKey(key) || map[key] == null) return 0L;
            try { return Convert.ToInt64(map[key]); }
            catch (Exception) { return 0L; }
        }

        public static string MediaUrl(string baseUrl, string path, string token)
        {
            string separator = path.IndexOf('?') >= 0 ? "&" : "?";
            return baseUrl.TrimEnd('/') + path + separator + "token=" + Uri.EscapeDataString(token);
        }
    }
}
