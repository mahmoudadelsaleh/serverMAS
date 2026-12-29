using System;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;

namespace MasClient
{
    /// <summary>Listens for the UDP beacon the phone broadcasts on the local network.</summary>
    public class Discovery
    {
        public class Found
        {
            public string Name;
            public string Host;
            public int Port;
            public string Base { get { return "http://" + Host + ":" + Port; } }
            public string Id { get { return Host + ":" + Port; } }
        }

        public const int Port = 47777;

        private Thread worker;
        private volatile bool running;

        public event Action<Found> ServerFound;

        public void Start()
        {
            if (running) return;
            running = true;
            worker = new Thread(Loop);
            worker.IsBackground = true;
            worker.Start();
        }

        public void Stop()
        {
            running = false;
            Thread thread = worker;
            worker = null;
            if (thread != null) thread.Join(400);
        }

        private void Loop()
        {
            UdpClient client = null;
            try
            {
                client = new UdpClient();
                client.ExclusiveAddressUse = false;
                client.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                client.Client.Bind(new IPEndPoint(IPAddress.Any, Port));
                client.Client.ReceiveTimeout = 1200;
            }
            catch (Exception)
            {
                return;
            }

            while (running)
            {
                try
                {
                    IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
                    byte[] data = client.Receive(ref remote);
                    string text = Encoding.UTF8.GetString(data);
                    string[] parts = text.Split('|');
                    if (parts.Length < 3 || parts[0] != "MAS1") continue;
                    Found found = new Found();
                    found.Name = string.IsNullOrEmpty(parts[1]) ? "خادم" : parts[1];
                    int port;
                    if (!int.TryParse(parts[2], out port)) continue;
                    found.Port = port;
                    found.Host = parts.Length > 3 && parts[3].Length > 0 ? parts[3] : remote.Address.ToString();
                    Action<Found> handler = ServerFound;
                    if (handler != null) handler(found);
                }
                catch (SocketException)
                {
                    continue;
                }
                catch (Exception)
                {
                    break;
                }
            }
            try { client.Close(); }
            catch (Exception) { }
        }
    }
}
