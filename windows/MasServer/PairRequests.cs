using System;
using System.Collections.Generic;

namespace MasServer
{
    public class PairRequest
    {
        public string Id;
        public string Name;
        public long CreatedAt;
        public string State = "pending";   // pending, approved, rejected
        public string Token = "";
    }

    /// <summary>A client asking to be let in. The owner approves or rejects it on the server screen.</summary>
    public static class PairRequests
    {
        private static readonly object Gate = new object();
        private static readonly List<PairRequest> Items = new List<PairRequest>();
        private const long WindowMs = 5 * 60 * 1000L;

        public static PairRequest Create(string name)
        {
            lock (Gate)
            {
                long now = DateTime.Now.Ticks / TimeSpan.TicksPerMillisecond;
                Items.RemoveAll(delegate(PairRequest item) { return now - item.CreatedAt > WindowMs; });
                PairRequest request = new PairRequest();
                request.Id = Store.NewId() + Store.NewId();
                request.Name = string.IsNullOrEmpty(name) ? "جهاز" : name;
                request.CreatedAt = now;
                Items.Add(request);
                return request;
            }
        }

        public static List<PairRequest> Pending()
        {
            lock (Gate)
            {
                long now = DateTime.Now.Ticks / TimeSpan.TicksPerMillisecond;
                List<PairRequest> open = new List<PairRequest>();
                foreach (PairRequest item in Items)
                {
                    if (item.State == "pending" && now - item.CreatedAt <= WindowMs) open.Add(item);
                }
                return open;
            }
        }

        public static PairRequest Get(string id)
        {
            lock (Gate)
            {
                foreach (PairRequest item in Items)
                {
                    if (item.Id == id) return item;
                }
                return null;
            }
        }

        public static PairRequest Approve(string id)
        {
            PairRequest request = Get(id);
            if (request == null || request.State != "pending") return request;
            Device device = new Device();
            device.Id = Store.NewId();
            device.Name = request.Name;
            device.Token = Store.NewToken();
            device.CreatedAt = DateTime.Now.Ticks;
            Store.Current.Devices.Add(device);
            Store.Save();
            request.State = "approved";
            request.Token = device.Token;
            return request;
        }

        public static void Reject(string id)
        {
            PairRequest request = Get(id);
            if (request != null) request.State = "rejected";
        }
    }
}
