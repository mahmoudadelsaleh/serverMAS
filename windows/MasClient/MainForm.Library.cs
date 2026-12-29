using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Net;
using System.Threading;
using System.Windows.Forms;

namespace MasClient
{
    public partial class MainForm
    {
        private void LoadLibrary()
        {
            if (current == null) return;
            SetStatus("بنجيب المكتبة...");
            crumbLabel.Text = current.Name;
            shareStateLabel.Text = current.Base;
            SetWriteButtons(false);
            ThreadPool.QueueUserWorkItem(delegate
            {
                Api.Reply reply = Api.Get(current.Base, "/api/site", current.Token);
                BeginInvoke(new Action(delegate
                {
                    if (!reply.Ok)
                    {
                        SetStatus("مش قادر أوصل للخادم");
                        itemList.Items.Clear();
                        MessageBox.Show(this, "مش قادر أوصل للخادم. اتأكد إن الخادم شغال والجهازين على نفس الشبكة.", "MAS Client");
                        return;
                    }
                    RenderItems(Api.List(reply.Body, "items"), true);
                    SetStatus("المكتبة جاهزة");
                }));
            });
        }

        private void LoadBrowse()
        {
            if (current == null) return;
            SetStatus("بنجيب الملفات...");
            string path = "/api/browse?s=" + Uri.EscapeDataString(shareId);
            if (!string.IsNullOrEmpty(folderToken)) path += "&t=" + Uri.EscapeDataString(folderToken);
            ThreadPool.QueueUserWorkItem(delegate
            {
                Api.Reply reply = Api.Get(current.Base, path, current.Token);
                BeginInvoke(new Action(delegate
                {
                    if (!reply.Ok)
                    {
                        SetStatus("مش قادر أفتح المجلد");
                        return;
                    }
                    writable = Api.Flag(reply.Body, "writable");
                    RenderItems(Api.List(reply.Body, "items"), false);
                    UpdateShareState();
                    SetStatus("المجلد اتفتح");
                }));
            });
        }

        private void Reload()
        {
            if (current == null) return;
            if (string.IsNullOrEmpty(shareId)) LoadLibrary(); else LoadBrowse();
        }

        private void UpdateShareState()
        {
            string state = writable ? "قراءة وكتابة" : "قراءة فقط";
            shareStateLabel.Text = current.Base + " · " + state;
            SetWriteButtons(writable);
            if (uploader != null) uploader.SetFolder(folderToken);
            if (!writable)
            {
                shareStateLabel.Text += " · الكتابة مقفولة للمجلد ده من تطبيق الخادم";
            }
        }

        private void SetWriteButtons(bool enabled)
        {
            if (btnUpFiles == null) return;
            btnUpFiles.Enabled = enabled;
            btnUpFolder.Enabled = enabled;
            btnMkdir.Enabled = enabled;
            btnUpFiles.BackColor = enabled ? Green : Color.FromArgb(30, 41, 59);
            btnUpFolder.BackColor = enabled ? Green : Color.FromArgb(30, 41, 59);
            btnMkdir.BackColor = enabled ? Deep : Color.FromArgb(30, 41, 59);
        }

        private void RenderItems(object[] items, bool library)
        {
            itemList.BeginUpdate();
            itemList.Items.Clear();
            foreach (object raw in items)
            {
                Dictionary<string, object> item = Api.Map(raw);
                string kind = Api.Str(item, "kind");
                ListViewItem row = new ListViewItem(Api.Str(item, "title"));
                row.SubItems.Add(Api.Str(item, "kindLabel"));
                row.SubItems.Add(Api.Str(item, "size"));
                row.SubItems.Add(Api.Str(item, "date"));
                row.Tag = item;
                row.ForeColor = kind == "folder" ? Color.FromArgb(125, 211, 252) : TextColor;
                itemList.Items.Add(row);
            }
            itemList.EndUpdate();
        }

        private void OpenSelected()
        {
            if (itemList.SelectedItems.Count == 0) return;
            Dictionary<string, object> item = itemList.SelectedItems[0].Tag as Dictionary<string, object>;
            if (item == null) return;
            string kind = Api.Str(item, "kind");
            if (kind == "folder")
            {
                if (string.IsNullOrEmpty(shareId))
                {
                    shareId = Api.Str(item, "id");
                    shareTitle = Api.Str(item, "title");
                    folderToken = "";
                    trail.Clear();
                    LoadBrowse();
                }
                else
                {
                    TrailEntry entry = new TrailEntry();
                    entry.ShareId = shareId;
                    entry.Token = folderToken;
                    entry.Title = shareTitle;
                    trail.Add(entry);
                    folderToken = Api.Str(item, "id");
                    shareTitle = Api.Str(item, "title");
                    LoadBrowse();
                }
                crumbLabel.Text = current.Name + " › " + shareTitle;
                return;
            }
            Play(item);
        }

        private void Play(Dictionary<string, object> item)
        {
            string kind = Api.Str(item, "kind");
            string url = Api.Str(item, "url");
            string path = url.StartsWith("/media/") ? url : Api.Str(item, "download");
            if (string.IsNullOrEmpty(path)) return;
            if (kind == "video" || kind == "audio" || kind == "image")
            {
                string full = Api.MediaUrl(current.Base, path, current.Token);
                using (PlayerForm player = new PlayerForm(full, kind, Api.Str(item, "title")))
                {
                    player.ShowDialog(this);
                }
                return;
            }
            string direct = Api.MediaUrl(current.Base, path, current.Token);
            try
            {
                System.Diagnostics.Process.Start(direct);
            }
            catch (Exception)
            {
                MessageBox.Show(this, "مش قادر أفتح الملف ده.", "MAS Client");
            }
        }

        private void Download(Dictionary<string, object> item)
        {
            string path = Api.Str(item, "download");
            if (string.IsNullOrEmpty(path)) path = Api.Str(item, "url");
            if (string.IsNullOrEmpty(path)) return;
            string name = Api.Str(item, "title");
            using (SaveFileDialog dialog = new SaveFileDialog())
            {
                dialog.FileName = name;
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                string target = dialog.FileName;
                string url = Api.MediaUrl(current.Base, path, current.Token);
                SetStatus("بيتنزّل " + name + " ...");
                ThreadPool.QueueUserWorkItem(delegate
                {
                    bool ok = true;
                    try
                    {
                        using (WebClient client = new WebClient())
                        {
                            client.Headers["X-Mas-Token"] = current.Token;
                            client.DownloadFile(url, target);
                        }
                    }
                    catch (Exception)
                    {
                        ok = false;
                    }
                    BeginInvoke(new Action(delegate
                    {
                        SetStatus(ok ? "تم التنزيل" : "التنزيل فشل");
                        if (!ok) MessageBox.Show(this, "التنزيل فشل.", "MAS Client");
                    }));
                });
            }
        }

        private void GoBack()
        {
            if (trail.Count > 0)
            {
                TrailEntry entry = trail[trail.Count - 1];
                trail.RemoveAt(trail.Count - 1);
                shareId = entry.ShareId;
                folderToken = entry.Token;
                shareTitle = entry.Title;
                crumbLabel.Text = current.Name + (string.IsNullOrEmpty(shareTitle) ? "" : " › " + shareTitle);
                LoadBrowse();
                return;
            }
            if (!string.IsNullOrEmpty(shareId))
            {
                shareId = "";
                folderToken = "";
                shareTitle = "";
                writable = false;
                crumbLabel.Text = current.Name;
                SetWriteButtons(false);
                LoadLibrary();
                return;
            }
            ShowServers();
        }

        private void ItemListMouseUp(object sender, MouseEventArgs e)
        {
            if (e.Button != MouseButtons.Right) return;
            ListViewItem row = itemList.GetItemAt(e.X, e.Y);
            if (row == null) return;
            row.Selected = true;
            Dictionary<string, object> item = row.Tag as Dictionary<string, object>;
            if (item == null) return;

            ContextMenuStrip menu = new ContextMenuStrip();
            menu.RightToLeft = RightToLeft.Yes;
            menu.BackColor = Card;
            menu.ForeColor = TextColor;
            string kind = Api.Str(item, "kind");
            if (kind == "folder") menu.Items.Add("فتح", null, delegate { OpenSelected(); });
            else menu.Items.Add("تشغيل", null, delegate { Play(item); });
            if (kind != "folder") menu.Items.Add("تنزيل", null, delegate { Download(item); });
            if (writable && !string.IsNullOrEmpty(shareId))
            {
                menu.Items.Add(new ToolStripSeparator());
                menu.Items.Add("تسمية", null, delegate { Rename(item); });
                menu.Items.Add("حذف", null, delegate { Delete(item); });
            }
            menu.Show(itemList, e.Location);
        }

        private void Rename(Dictionary<string, object> item)
        {
            string currentName = Api.Str(item, "title");
            string next = Prompt("الاسم الجديد", currentName);
            if (string.IsNullOrEmpty(next) || next == currentName) return;
            Dictionary<string, object> body = new Dictionary<string, object>();
            body["name"] = next;
            string path = "/api/fs/rename?s=" + Uri.EscapeDataString(shareId) + "&t=" + Uri.EscapeDataString(Api.Str(item, "id"));
            Api.Reply reply = Api.Post(current.Base, path, current.Token, body);
            if (!reply.Ok)
            {
                MessageBox.Show(this, Explain(reply), "MAS Client");
                return;
            }
            LoadBrowse();
        }

        private void Delete(Dictionary<string, object> item)
        {
            string name = Api.Str(item, "title");
            if (MessageBox.Show(this, "حذف " + name + "؟", "MAS Client", MessageBoxButtons.YesNo) != DialogResult.Yes) return;
            string path = "/api/fs/delete?s=" + Uri.EscapeDataString(shareId) + "&t=" + Uri.EscapeDataString(Api.Str(item, "id"));
            Api.Reply reply = Api.Post(current.Base, path, current.Token, new Dictionary<string, object>());
            if (!reply.Ok)
            {
                MessageBox.Show(this, Explain(reply), "MAS Client");
                return;
            }
            LoadBrowse();
        }

        private void MakeFolder()
        {
            if (!writable) return;
            string name = Prompt("اسم المجلد الجديد", "");
            if (string.IsNullOrEmpty(name)) return;
            Dictionary<string, object> body = new Dictionary<string, object>();
            body["name"] = name;
            string path = "/api/fs/mkdir?s=" + Uri.EscapeDataString(shareId);
            if (!string.IsNullOrEmpty(folderToken)) path += "&t=" + Uri.EscapeDataString(folderToken);
            Api.Reply reply = Api.Post(current.Base, path, current.Token, body);
            if (!reply.Ok)
            {
                MessageBox.Show(this, Explain(reply), "MAS Client");
                return;
            }
            LoadBrowse();
        }

        private string Explain(Api.Reply reply)
        {
            string kind = reply.Error;
            if (kind == "space" || reply.Code == 507) return "مساحة الخادم قربت تخلص.";
            if (kind == "nogrant") return "المجلد مش متفعّل للكتابة على جهاز الخادم. افتح تطبيق الخادم وفعّل الكتابة.";
            if (kind == "readonly") return "المجلد ده للقراءة بس.";
            if (kind == "token") return "محتاج تربط الجهاز تاني.";
            if (reply.Code < 0) return "الشبكة قطعت.";
            return "العملية فشلت (" + reply.Code + ").";
        }

        private string Prompt(string title, string initial)
        {
            using (PromptDialog dialog = new PromptDialog(title, initial))
            {
                if (dialog.ShowDialog(this) != DialogResult.OK) return "";
                return dialog.Value;
            }
        }
    }
}
