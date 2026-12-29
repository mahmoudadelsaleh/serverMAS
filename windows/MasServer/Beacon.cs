using System;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;

namespace MasServer
{
    /// <summary>Announces the server on the LAN so the phones and the Windows client find it.</summary>
    public class Beacon
    {
        public const int Port = 47777;
        private Thread worker;
        private volatile bool running;

        public void Start(int port, string name)
        {
            Stop();
            running = true;
            string payload = "MAS1|" + (name ?? "MAS Server").Replace('|', ' ') + "|" + port + "|" + LocalIp();
            byte[] data = Encoding.UTF8.GetBytes(payload);
            worker = new Thread(delegate()
            {
                UdpClient client = null;
                try
                {
                    client = new UdpClient();
                    client.EnableBroadcast = true;
                }
                catch (Exception)
                {
                    return;
                }
                while (running)
                {
                    try
                    {
                        client.Send(data, data.Length, new IPEndPoint(IPAddress.Broadcast, Port));
                    }
                    catch (Exception)
                    {
                    }
                    for (int i = 0; i < 30 && running; i++) Thread.Sleep(100);
                }
                try { client.Close(); }
                catch (Exception) { }
            });
            worker.IsBackground = true;
            worker.Start();
        }

        public void Stop()
        {
            running = false;
            Thread thread = worker;
            worker = null;
            if (thread != null) thread.Join(300);
        }

        public static string LocalIp()
        {
            try
            {
                IPHostEntry host = Dns.GetHostEntry(Dns.GetHostName());
                foreach (IPAddress address in host.AddressList)
                {
                    if (address.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(address))
                    {
                        string text = address.ToString();
                        if (!text.StartsWith("169.254")) return text;
                    }
                }
            }
            catch (Exception)
            {
            }
            return "127.0.0.1";
        }
    }
}
