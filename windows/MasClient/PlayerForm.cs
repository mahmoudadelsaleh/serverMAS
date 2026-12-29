using System;
using System.Drawing;
using System.IO;
using System.Text;
using System.Windows.Forms;

namespace MasClient
{
    /// <summary>Plays what the server serves, inside the app, without saving anything to disk.</summary>
    public class PlayerForm : Form
    {
        public PlayerForm(string url, string kind, string title)
        {
            Text = title;
            Width = 940;
            Height = 640;
            StartPosition = FormStartPosition.CenterParent;
            BackColor = Color.FromArgb(5, 7, 13);
            RightToLeft = RightToLeft.Yes;
            RightToLeftLayout = true;
            Font = new Font("Segoe UI", 10f);

            WebBrowser browser = new WebBrowser();
            browser.Dock = DockStyle.Fill;
            browser.ScriptErrorsSuppressed = true;
            browser.IsWebBrowserContextMenuEnabled = false;
            browser.AllowWebBrowserDrop = false;

            string tag = kind == "audio" ? "audio" : "video";
            string height = kind == "audio" ? "90" : "86vh";
            string safeUrl = url.Replace("&", "&amp;");
            StringBuilder html = new StringBuilder();
            html.Append("<!doctype html><html dir='rtl'><head><meta charset='utf-8'></head>");
            html.Append("<body style='margin:0;background:#05070d;color:#eef4ff;font-family:Segoe UI,Tahoma;display:grid;place-items:center;height:100vh'>");
            html.Append("<").Append(tag).Append(" controls autoplay style='width:100%;max-height:").Append(height).Append("' src='").Append(safeUrl).Append("'></").Append(tag).Append(">");
            html.Append("</body></html>");

            string file = Path.Combine(Path.GetTempPath(), "mas-player-" + Guid.NewGuid().ToString("N") + ".html");
            try
            {
                File.WriteAllText(file, html.ToString(), Encoding.UTF8);
                browser.Navigate(file);
            }
            catch (Exception)
            {
            }

            Controls.Add(browser);
        }
    }
}
