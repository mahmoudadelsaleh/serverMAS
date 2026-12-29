using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Net;
using System.Threading;
using System.Windows.Forms;

namespace MasClient
{
    public partial class MainForm : Form
    {
        private readonly Color Bg = Color.FromArgb(5, 7, 13);
        private readonly Color Card = Color.FromArgb(11, 18, 32);
        private readonly Color CardAlt = Color.FromArgb(14, 23, 40);
        private readonly Color Stroke = Color.FromArgb(30, 42, 63);
        private readonly Color TextColor = Color.FromArgb(238, 244, 255);
        private readonly Color Muted = Color.FromArgb(142, 166, 200);
        private readonly Color Accent = Color.FromArgb(14, 165, 233);
        private readonly Color Green = Color.FromArgb(15, 118, 110);
        private readonly Color Deep = Color.FromArgb(30, 64, 175);
        private readonly Color Danger = Color.FromArgb(185, 28, 28);

        private Panel pageServers;
        private Panel pageLibrary;
        private ListView serverList;
        private ListView itemList;
        private TextBox ipBox;
        private Label statusLabel;
        private Label crumbLabel;
        private Label shareStateLabel;
        private Button btnUpFiles;
        private Button btnUpFolder;
        private Button btnMkdir;
        private Button btnBack;
        private FlowLayoutPanel uploadPanel;
        private Panel uploadHost;

        private Discovery discovery;
        private readonly List<Discovery.Found> found = new List<Discovery.Found>();
        private ServerEntry current;
        private Uploader uploader;

        private string shareId = "";
        private string folderToken = "";
        private string shareTitle = "";
        private bool writable;
        private readonly List<TrailEntry> trail = new List<TrailEntry>();

        private class TrailEntry
        {
            public string ShareId;
            public string Token;
            public string Title;
        }

        public MainForm()
        {
            Text = "MAS Client";
            Width = 1000;
            Height = 700;
            MinimumSize = new Size(820, 560);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Bg;
            ForeColor = TextColor;
            RightToLeft = RightToLeft.Yes;
            RightToLeftLayout = true;
            Font = new Font("Segoe UI", 10f);
            AllowDrop = true;

            BuildChrome();
            BuildServersPage();
            BuildLibraryPage();
            ShowServers();

            Load += delegate { StartDiscovery(); };
            FormClosing += delegate { if (discovery != null) discovery.Stop(); };
        }

        private void BuildChrome()
        {
            Panel header = new Panel();
            header.Dock = DockStyle.Top;
            header.Height = 58;
            header.BackColor = Color.FromArgb(7, 11, 20);
            header.Padding = new Padding(16, 10, 16, 10);

            Label title = new Label();
            title.Text = "MAS Client";
            title.Font = new Font("Segoe UI", 15f, FontStyle.Bold);
            title.ForeColor = TextColor;
            title.AutoSize = true;
            title.Location = new Point(16, 14);
            header.Controls.Add(title);

            Label sub = new Label();
            sub.Text = "مكتبة على الشبكة المحلية";
            sub.ForeColor = Muted;
            sub.AutoSize = true;
            sub.Location = new Point(150, 20);
            header.Controls.Add(sub);

            statusLabel = new Label();
            statusLabel.Text = "جاهز";
            statusLabel.ForeColor = Muted;
            statusLabel.AutoSize = false;
            statusLabel.TextAlign = ContentAlignment.MiddleLeft;
            statusLabel.Dock = DockStyle.Left;
            statusLabel.Width = 320;
            header.Controls.Add(statusLabel);

            Button about = MakeButton("عن البرنامج", Color.FromArgb(30, 41, 59));
            about.Width = 110;
            about.Anchor = AnchorStyles.Top | AnchorStyles.Left;
            about.Location = new Point(700, 14);
            about.Click += delegate
            {
                MessageBox.Show(this, "MAS Client\n\nالمطور: محمود عادل", "عن البرنامج");
            };
            header.Controls.Add(about);

            Controls.Add(header);
        }

        private Button MakeButton(string text, Color color)
        {
            Button button = new Button();
            button.Text = text;
            button.AutoSize = false;
            button.Height = 34;
            button.Width = 120;
            button.FlatStyle = FlatStyle.Flat;
            button.FlatAppearance.BorderSize = 0;
            button.BackColor = color;
            button.ForeColor = Color.White;
            button.Font = new Font("Segoe UI", 9.5f, FontStyle.Bold);
            button.Cursor = Cursors.Hand;
            return button;
        }

        private void BuildServersPage()
        {
            pageServers = new Panel();
            pageServers.Dock = DockStyle.Fill;
            pageServers.BackColor = Bg;
            pageServers.Padding = new Padding(16, 12, 16, 12);

            Panel bottom = new Panel();
            bottom.Dock = DockStyle.Bottom;
            bottom.Height = 92;
            bottom.BackColor = Card;
            bottom.Padding = new Padding(12, 10, 12, 10);

            Label hint = new Label();
            hint.Text = "لو الخادم مش ظاهر، اكتب عنوانه زي 192.168.1.5:9999";
            hint.ForeColor = Muted;
            hint.AutoSize = true;
            hint.Location = new Point(12, 8);
            bottom.Controls.Add(hint);

            ipBox = new TextBox();
            ipBox.Location = new Point(12, 38);
            ipBox.Width = 240;
            ipBox.BackColor = Color.FromArgb(8, 16, 30);
            ipBox.ForeColor = TextColor;
            ipBox.BorderStyle = BorderStyle.FixedSingle;
            ipBox.RightToLeft = RightToLeft.No;
            ipBox.Text = "192.168.1.5:9999";
            bottom.Controls.Add(ipBox);

            Button connect = MakeButton("اتصال", Deep);
            connect.Location = new Point(262, 36);
            connect.Click += delegate { ConnectManual(); };
            bottom.Controls.Add(connect);

            Button pair = MakeButton("ربط جهاز", Green);
            pair.Location = new Point(392, 36);
            pair.Click += delegate { PairSelected(); };
            bottom.Controls.Add(pair);

            Button refresh = MakeButton("بحث تاني", Color.FromArgb(30, 41, 59));
            refresh.Location = new Point(522, 36);
            refresh.Click += delegate { StartDiscovery(); };
            bottom.Controls.Add(refresh);

            Button forget = MakeButton("حذف الخادم", Danger);
            forget.Location = new Point(652, 36);
            forget.Click += delegate { ForgetSelected(); };
            bottom.Controls.Add(forget);

            serverList = new ListView();
            serverList.Dock = DockStyle.Fill;
            serverList.View = View.Details;
            serverList.FullRowSelect = true;
            serverList.HideSelection = false;
            serverList.BackColor = Card;
            serverList.ForeColor = TextColor;
            serverList.BorderStyle = BorderStyle.None;
            serverList.Font = new Font("Segoe UI", 10f);
            serverList.Columns.Add("الخادم", 260);
            serverList.Columns.Add("العنوان", 260);
            serverList.Columns.Add("الحالة", 180);
            serverList.DoubleClick += delegate { PairSelected(); };

            pageServers.Controls.Add(serverList);
            pageServers.Controls.Add(bottom);
            Controls.Add(pageServers);
            pageServers.BringToFront();
        }

        private void BuildLibraryPage()
        {
            pageLibrary = new Panel();
            pageLibrary.Dock = DockStyle.Fill;
            pageLibrary.BackColor = Bg;
            pageLibrary.Padding = new Padding(16, 10, 16, 10);
            pageLibrary.Visible = false;

            Panel top = new Panel();
            top.Dock = DockStyle.Top;
            top.Height = 96;
            top.BackColor = Card;
            top.Padding = new Padding(12, 8, 12, 8);

            crumbLabel = new Label();
            crumbLabel.Text = "";
            crumbLabel.ForeColor = TextColor;
            crumbLabel.Font = new Font("Segoe UI", 11f, FontStyle.Bold);
            crumbLabel.AutoSize = true;
            crumbLabel.Location = new Point(12, 8);
            top.Controls.Add(crumbLabel);

            shareStateLabel = new Label();
            shareStateLabel.Text = "";
            shareStateLabel.ForeColor = Muted;
            shareStateLabel.AutoSize = true;
            shareStateLabel.Location = new Point(12, 32);
            top.Controls.Add(shareStateLabel);

            btnBack = MakeButton("رجوع", Color.FromArgb(30, 41, 59));
            btnBack.Location = new Point(12, 56);
            btnBack.Width = 90;
            btnBack.Click += delegate { GoBack(); };
            top.Controls.Add(btnBack);

            btnUpFiles = MakeButton("رفع ملفات", Green);
            btnUpFiles.Location = new Point(112, 56);
            btnUpFiles.Width = 110;
            btnUpFiles.Click += delegate { PickFiles(); };
            top.Controls.Add(btnUpFiles);

            btnUpFolder = MakeButton("رفع مجلد", Green);
            btnUpFolder.Location = new Point(232, 56);
            btnUpFolder.Width = 110;
            btnUpFolder.Click += delegate { PickFolder(); };
            top.Controls.Add(btnUpFolder);

            btnMkdir = MakeButton("مجلد جديد", Deep);
            btnMkdir.Location = new Point(352, 56);
            btnMkdir.Width = 110;
            btnMkdir.Click += delegate { MakeFolder(); };
            top.Controls.Add(btnMkdir);

            Button refresh = MakeButton("تحديث", Color.FromArgb(30, 41, 59));
            refresh.Location = new Point(472, 56);
            refresh.Width = 90;
            refresh.Click += delegate { Reload(); };
            top.Controls.Add(refresh);

            itemList = new ListView();
            itemList.Dock = DockStyle.Fill;
            itemList.View = View.Details;
            itemList.FullRowSelect = true;
            itemList.HideSelection = false;
            itemList.BackColor = Card;
            itemList.ForeColor = TextColor;
            itemList.BorderStyle = BorderStyle.None;
            itemList.Font = new Font("Segoe UI", 10f);
            itemList.AllowDrop = true;
            itemList.Columns.Add("الاسم", 420);
            itemList.Columns.Add("النوع", 130);
            itemList.Columns.Add("الحجم", 130);
            itemList.Columns.Add("التاريخ", 160);
            itemList.DoubleClick += delegate { OpenSelected(); };
            itemList.DragEnter += ItemListDragEnter;
            itemList.DragDrop += ItemListDragDrop;
            itemList.MouseUp += ItemListMouseUp;

            uploadHost = new Panel();
            uploadHost.Dock = DockStyle.Bottom;
            uploadHost.Height = 0;
            uploadHost.BackColor = Color.FromArgb(7, 11, 20);
            uploadHost.Padding = new Padding(10, 6, 10, 6);

            uploadPanel = new FlowLayoutPanel();
            uploadPanel.Dock = DockStyle.Fill;
            uploadPanel.FlowDirection = FlowDirection.TopDown;
            uploadPanel.WrapContents = false;
            uploadPanel.AutoScroll = true;
            uploadPanel.BackColor = Color.FromArgb(7, 11, 20);
            uploadHost.Controls.Add(uploadPanel);

            pageLibrary.Controls.Add(itemList);
            pageLibrary.Controls.Add(uploadHost);
            pageLibrary.Controls.Add(top);
            Controls.Add(pageLibrary);
        }

        // ------------------------------------------------------------------ pages

        private void ShowServers()
        {
            pageServers.Visible = true;
            pageLibrary.Visible = false;
            pageServers.BringToFront();
            if (discovery == null) StartDiscovery();
            RenderServers();
        }

        private void ShowLibrary()
        {
            pageServers.Visible = false;
            pageLibrary.Visible = true;
            pageLibrary.BringToFront();
        }

        private void SetStatus(string text)
        {
            if (statusLabel != null) statusLabel.Text = text;
        }

        // -------------------------------------------------------------- discovery

        private void StartDiscovery()
        {
            if (discovery == null)
            {
                discovery = new Discovery();
                discovery.ServerFound += delegate(Discovery.Found item)
                {
                    try
                    {
                        BeginInvoke(new Action<Discovery.Found>(AddFound), item);
                    }
                    catch (Exception)
                    {
                    }
                };
            }
            discovery.Stop();
            found.Clear();
            discovery.Start();
            SetStatus("بندور على خوادم على الشبكة...");
            RenderServers();
        }

        private void AddFound(Discovery.Found item)
        {
            foreach (Discovery.Found existing in found)
            {
                if (existing.Id == item.Id)
                {
                    existing.Name = item.Name;
                    RenderServers();
                    return;
                }
            }
            found.Add(item);
            RenderServers();
            SetStatus("لقينا " + found.Count + " خادم");
        }

        private void RenderServers()
        {
            if (serverList == null) return;
            serverList.BeginUpdate();
            serverList.Items.Clear();
            List<ServerEntry> paired = Store.Load();
            foreach (ServerEntry entry in paired)
            {
                ListViewItem row = new ListViewItem(entry.Name);
                row.SubItems.Add(entry.Base);
                row.SubItems.Add("مربوط");
                row.Tag = entry;
                serverList.Items.Add(row);
            }
            foreach (Discovery.Found item in found)
            {
                bool already = false;
                foreach (ServerEntry entry in paired)
                {
                    if (entry.Base == item.Base) { already = true; break; }
                }
                if (already) continue;
                ListViewItem row = new ListViewItem(item.Name);
                row.SubItems.Add(item.Base);
                row.SubItems.Add("متاح للربط");
                row.Tag = item;
                serverList.Items.Add(row);
            }
            serverList.EndUpdate();
        }

        private void ConnectManual()
        {
            string raw = (ipBox.Text ?? "").Trim();
            if (raw.Length == 0)
            {
                MessageBox.Show(this, "اكتب عنوان الخادم الأول.", "MAS Client");
                return;
            }
            raw = raw.Replace("http://", "").Replace("https://", "").TrimEnd('/');
            string baseUrl = "http://" + raw;
            SetStatus("بنتأكد من " + baseUrl + " ...");
            ThreadPool.QueueUserWorkItem(delegate
            {
                Api.Reply reply = Api.Get(baseUrl, "/api/info", null);
                string name = Api.Str(reply.Body, "name");
                bool isServer = reply.Ok && Api.Str(reply.Body, "app") == "mas-server";
                BeginInvoke(new Action(delegate
                {
                    if (!isServer)
                    {
                        SetStatus("مفيش خادم MAS على العنوان ده");
                        MessageBox.Show(this, "مفيش خادم MAS على العنوان ده.", "MAS Client");
                        return;
                    }
                    SetStatus("لقينا " + name);
                    OpenPairDialog(name, baseUrl);
                }));
            });
        }

        private void PairSelected()
        {
            if (serverList == null) return;
            if (serverList.SelectedItems.Count == 0)
            {
                MessageBox.Show(this, "اختار خادم من الليستة الأول.", "MAS Client");
                return;
            }
            ListViewItem row = serverList.SelectedItems[0];
            ServerEntry entry = row.Tag as ServerEntry;
            if (entry != null)
            {
                OpenServer(entry);
                return;
            }
            Discovery.Found item = row.Tag as Discovery.Found;
            if (item != null) OpenPairDialog(item.Name, item.Base);
        }

        private void ForgetSelected()
        {
            if (serverList == null || serverList.SelectedItems.Count == 0) return;
            ServerEntry entry = serverList.SelectedItems[0].Tag as ServerEntry;
            if (entry == null) return;
            if (MessageBox.Show(this, "حذف " + entry.Name + " من الأجهزة المربوطة؟", "MAS Client",
                MessageBoxButtons.YesNo) != DialogResult.Yes) return;
            Store.Forget(entry.Base);
            RenderServers();
        }

        private void OpenPairDialog(string name, string baseUrl)
        {
            using (PairDialog dialog = new PairDialog(name, baseUrl))
            {
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                ServerEntry entry = new ServerEntry();
                entry.Name = dialog.ServerName;
                entry.Base = baseUrl;
                entry.Token = dialog.Token;
                entry.PairedAt = DateTime.Now.Ticks;
                Store.Remember(entry);
                RenderServers();
                OpenServer(entry);
            }
        }

        private void OpenServer(ServerEntry entry)
        {
            current = entry;
            uploader = new Uploader(entry, OnUploadUpdate);
            shareId = "";
            folderToken = "";
            shareTitle = "";
            writable = false;
            trail.Clear();
            ShowLibrary();
            LoadLibrary();
        }
    }
}
