using System;
using System.Drawing;
using System.IO;
using System.Windows.Forms;

namespace MasServer
{
    public class MainForm : Form
    {
        private readonly Color Bg = Color.FromArgb(5, 7, 13);
        private readonly Color Card = Color.FromArgb(11, 18, 32);
        private readonly Color CardAlt = Color.FromArgb(14, 23, 40);
        private readonly Color Muted = Color.FromArgb(142, 166, 200);
        private readonly Color TextColor = Color.FromArgb(238, 244, 255);
        private readonly Color Green = Color.FromArgb(15, 118, 110);
        private readonly Color Deep = Color.FromArgb(30, 64, 175);
        private readonly Color Danger = Color.FromArgb(185, 28, 28);

        private readonly HttpServer server = new HttpServer();
        private readonly Beacon beacon = new Beacon();

        private ListView shareList;
        private ListView deviceList;
        private ListView requestList;
        private Label statusLabel;
        private Label urlLabel;
        private Label pairLabel;
        private Button startButton;

        public MainForm()
        {
            Text = "MAS Server";
            Width = 900;
            Height = 720;
            MinimumSize = new Size(760, 620);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Bg;
            ForeColor = TextColor;
            RightToLeft = RightToLeft.Yes;
            RightToLeftLayout = true;
            Font = new Font("Segoe UI", 10f);

            BuildUi();
            Render();

            System.Windows.Forms.Timer clock = new System.Windows.Forms.Timer();
            clock.Interval = 2000;
            clock.Tick += delegate { RefreshPairLabel(); RefreshRequests(); };
            clock.Start();
            FormClosing += delegate { StopServer(); };
        }

        private Button MakeButton(string text, Color color)
        {
            Button button = new Button();
            button.Text = text;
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

        private Panel MakeCard(string title, int height)
        {
            Panel card = new Panel();
            card.Height = height;
            card.Dock = DockStyle.Top;
            card.BackColor = Card;
            card.Padding = new Padding(14, 10, 14, 10);
            card.Margin = new Padding(0, 0, 0, 10);

            Label label = new Label();
            label.Text = title;
            label.Font = new Font("Segoe UI", 11f, FontStyle.Bold);
            label.ForeColor = TextColor;
            label.AutoSize = true;
            label.Location = new Point(14, 8);
            card.Controls.Add(label);
            return card;
        }

        private void BuildUi()
        {
            Panel header = new Panel();
            header.Dock = DockStyle.Top;
            header.Height = 62;
            header.BackColor = Color.FromArgb(7, 11, 20);
            Label title = new Label();
            title.Text = "MAS Server";
            title.Font = new Font("Segoe UI", 15f, FontStyle.Bold);
            title.ForeColor = TextColor;
            title.AutoSize = true;
            title.Location = new Point(18, 12);
            header.Controls.Add(title);
            statusLabel = new Label();
            statusLabel.Text = "الخادم متوقف";
            statusLabel.ForeColor = Muted;
            statusLabel.AutoSize = true;
            statusLabel.Location = new Point(140, 19);
            header.Controls.Add(statusLabel);
            Controls.Add(header);

            Panel body = new Panel();
            body.Dock = DockStyle.Fill;
            body.AutoScroll = true;
            body.BackColor = Bg;
            body.Padding = new Padding(16, 10, 16, 16);

            Panel run = MakeCard("التشغيل", 104);
            urlLabel = new Label();
            urlLabel.Text = "";
            urlLabel.ForeColor = Color.FromArgb(125, 211, 252);
            urlLabel.AutoSize = true;
            urlLabel.Location = new Point(14, 38);
            run.Controls.Add(urlLabel);
            startButton = MakeButton("تشغيل الخادم", Green);
            startButton.Location = new Point(14, 62);
            startButton.Click += delegate { ToggleServer(); };
            run.Controls.Add(startButton);
            Button settings = MakeButton("إعدادات", Color.FromArgb(30, 41, 59));
            settings.Location = new Point(144, 62);
            settings.Click += delegate { OpenSettings(); };
            run.Controls.Add(settings);
            body.Controls.Add(run);

            Panel shares = MakeCard("المجلدات المشتركة", 300);
            shareList = new ListView();
            shareList.View = View.Details;
            shareList.FullRowSelect = true;
            shareList.HideSelection = false;
            shareList.BackColor = CardAlt;
            shareList.ForeColor = TextColor;
            shareList.BorderStyle = BorderStyle.None;
            shareList.Location = new Point(14, 36);
            shareList.Width = 820;
            shareList.Height = 190;
            shareList.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            shareList.Columns.Add("الاسم", 220);
            shareList.Columns.Add("المسار", 380);
            shareList.Columns.Add("الصلاحية", 180);
            shareList.DoubleClick += delegate { ToggleWrite(); };
            shares.Controls.Add(shareList);

            Button add = MakeButton("إضافة مجلد", Deep);
            add.Location = new Point(14, 236);
            add.Click += delegate { AddShare(); };
            shares.Controls.Add(add);
            Button toggle = MakeButton("قراءة / كتابة", Green);
            toggle.Width = 140;
            toggle.Location = new Point(144, 236);
            toggle.Click += delegate { ToggleWrite(); };
            shares.Controls.Add(toggle);
            Button rename = MakeButton("تعديل الاسم", Color.FromArgb(30, 41, 59));
            rename.Location = new Point(294, 236);
            rename.Click += delegate { RenameShare(); };
            shares.Controls.Add(rename);
            Button remove = MakeButton("إزالة", Danger);
            remove.Width = 100;
            remove.Location = new Point(424, 236);
            remove.Click += delegate { RemoveShare(); };
            shares.Controls.Add(remove);
            body.Controls.Add(shares);

            Panel pair = MakeCard("الأجهزة الموصولة", 340);
            pairLabel = new Label();
            pairLabel.Text = "اضغط إقران جهاز واكتب ال6 أرقام في التطبيق.";
            pairLabel.ForeColor = Muted;
            pairLabel.AutoSize = true;
            pairLabel.Location = new Point(14, 36);
            pair.Controls.Add(pairLabel);
            Button pairing = MakeButton("إقران جهاز", Green);
            pairing.Location = new Point(14, 60);
            pairing.Click += delegate { OpenPairing(); };
            pair.Controls.Add(pairing);
            Button revoke = MakeButton("إزالة الجهاز", Danger);
            revoke.Width = 120;
            revoke.Location = new Point(144, 60);
            revoke.Click += delegate { RevokeDevice(); };
            pair.Controls.Add(revoke);
            requestList = new ListView();
            requestList.View = View.Details;
            requestList.FullRowSelect = true;
            requestList.BackColor = Color.FromArgb(24, 32, 20);
            requestList.ForeColor = Color.FromArgb(255, 228, 189);
            requestList.BorderStyle = BorderStyle.None;
            requestList.Location = new Point(14, 102);
            requestList.Width = 820;
            requestList.Height = 74;
            requestList.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            requestList.Columns.Add("طلب إقران من", 420);
            requestList.Columns.Add("الوقت", 200);
            pair.Controls.Add(requestList);
            Button approve = MakeButton("موافقة", Green);
            approve.Width = 100;
            approve.Location = new Point(14, 182);
            approve.Click += delegate { ApproveRequest(); };
            pair.Controls.Add(approve);
            Button deny = MakeButton("رفض", Danger);
            deny.Width = 100;
            deny.Location = new Point(124, 182);
            deny.Click += delegate { RejectRequest(); };
            pair.Controls.Add(deny);

            deviceList = new ListView();
            deviceList.View = View.Details;
            deviceList.FullRowSelect = true;
            deviceList.BackColor = CardAlt;
            deviceList.ForeColor = TextColor;
            deviceList.BorderStyle = BorderStyle.None;
            deviceList.Location = new Point(14, 224);
            deviceList.Width = 820;
            deviceList.Height = 96;
            deviceList.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            deviceList.Columns.Add("الجهاز", 300);
            deviceList.Columns.Add("اتضاف", 240);
            pair.Controls.Add(deviceList);
            body.Controls.Add(pair);

            Panel about = MakeCard("MAS Server", 70);
            Label credit = new Label();
            credit.Text = "المطور: محمود عادل";
            credit.ForeColor = TextColor;
            credit.AutoSize = true;
            credit.Location = new Point(14, 36);
            about.Controls.Add(credit);
            body.Controls.Add(about);

            Controls.Add(body);
            header.BringToFront();
        }

        private void Render()
        {
            Config config = Store.Current;
            shareList.BeginUpdate();
            shareList.Items.Clear();
            foreach (Share share in config.Shares)
            {
                ListViewItem row = new ListViewItem(share.Name);
                row.SubItems.Add(share.Path);
                row.SubItems.Add(share.Writable ? "قراءة وكتابة" : "قراءة فقط");
                row.Tag = share;
                row.ForeColor = share.Writable ? Color.FromArgb(110, 231, 183) : TextColor;
                shareList.Items.Add(row);
            }
            shareList.EndUpdate();

            deviceList.BeginUpdate();
            deviceList.Items.Clear();
            foreach (Device device in config.Devices)
            {
                ListViewItem row = new ListViewItem(device.Name);
                row.SubItems.Add(new DateTime(device.CreatedAt).ToString("d MMM yyyy"));
                row.Tag = device;
                deviceList.Items.Add(row);
            }
            deviceList.EndUpdate();

            RefreshRequests();

            bool running = server.Running;
            statusLabel.Text = running ? "الخادم يعمل" : "الخادم متوقف";
            statusLabel.ForeColor = running ? Color.FromArgb(110, 231, 183) : Muted;
            startButton.Text = running ? "إيقاف الخادم" : "تشغيل الخادم";
            startButton.BackColor = running ? Danger : Green;
            urlLabel.Text = running ? "http://" + Beacon.LocalIp() + ":" + config.Port : "الخادم متوقف";
            if (HttpServer.PairingOpen) pairLabel.Text = "كود الإقران: " + HttpServer.CurrentCode + " (صالح 5 دقايق)";
            else pairLabel.Text = "اضغط إقران جهاز واكتب ال6 أرقام في التطبيق.";
        }


        private void ApproveRequest()
        {
            if (requestList.SelectedItems.Count == 0)
            {
                MessageBox.Show(this, "اختار الطلب من الليستة الأول.", "MAS Server");
                return;
            }
            PairRequest request = requestList.SelectedItems[0].Tag as PairRequest;
            if (request == null) return;
            PairRequests.Approve(request.Id);
            Render();
        }

        private void RejectRequest()
        {
            if (requestList.SelectedItems.Count == 0) return;
            PairRequest request = requestList.SelectedItems[0].Tag as PairRequest;
            if (request == null) return;
            PairRequests.Reject(request.Id);
            Render();
        }

        private void RefreshRequests()
        {
            if (requestList == null) return;
            int count = PairRequests.Pending().Count;
            if (count == requestList.Items.Count) return;
            requestList.BeginUpdate();
            requestList.Items.Clear();
            foreach (PairRequest request in PairRequests.Pending())
            {
                ListViewItem row = new ListViewItem(request.Name);
                row.SubItems.Add(new DateTime(request.CreatedAt * TimeSpan.TicksPerMillisecond).ToString("HH:mm"));
                row.Tag = request;
                requestList.Items.Add(row);
            }
            requestList.EndUpdate();
        }

        private void RefreshPairLabel()
        {
            if (pairLabel == null) return;
            if (HttpServer.PairingOpen) pairLabel.Text = "كود الإقران: " + HttpServer.CurrentCode + " · صالح 5 دقايق";
            else if (pairLabel.Text.StartsWith("كود الإقران")) pairLabel.Text = "اضغط إقران جهاز واكتب ال6 أرقام في التطبيق.";
        }

        private void ToggleServer()
        {
            if (server.Running) { StopServer(); Render(); return; }
            try
            {
                server.Start(Store.Current.Port);
                beacon.Start(Store.Current.Port, Store.Current.SiteTitle);
            }
            catch (Exception error)
            {
                MessageBox.Show(this, "مش قادر أشغّل الخادم على المنفذ " + Store.Current.Port + ".\n" + error.Message, "MAS Server");
            }
            Render();
        }

        private void StopServer()
        {
            beacon.Stop();
            server.Stop();
            Render();
        }

        private void AddShare()
        {
            using (FolderBrowserDialog dialog = new FolderBrowserDialog())
            {
                dialog.Description = "اختار المجلد اللي تشاركه على الشبكة";
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                Share share = new Share();
                share.Id = Store.NewId();
                share.Name = Path.GetFileName(dialog.SelectedPath.TrimEnd('\\'));
                if (string.IsNullOrEmpty(share.Name)) share.Name = dialog.SelectedPath;
                share.Path = dialog.SelectedPath;
                share.Section = "مجلدات";
                share.Writable = false;
                share.Public = true;
                Store.Current.Shares.Add(share);
                Store.Save();
                Render();
            }
        }

        private Share SelectedShare()
        {
            if (shareList.SelectedItems.Count == 0)
            {
                MessageBox.Show(this, "اختار مجلد من الليستة الأول.", "MAS Server");
                return null;
            }
            return shareList.SelectedItems[0].Tag as Share;
        }

        private void ToggleWrite()
        {
            Share share = SelectedShare();
            if (share == null) return;
            share.Writable = !share.Writable;
            Store.Save();
            Render();
        }

        private void RenameShare()
        {
            Share share = SelectedShare();
            if (share == null) return;
            using (PromptDialog dialog = new PromptDialog("اسم المجلد على الموقع", share.Name))
            {
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                if (dialog.Value.Length == 0) return;
                share.Name = dialog.Value;
                Store.Save();
                Render();
            }
        }

        private void RemoveShare()
        {
            Share share = SelectedShare();
            if (share == null) return;
            if (MessageBox.Show(this, "إزالة " + share.Name + " من المشاركة؟ الملفات نفسها مش هتتأثر.", "MAS Server",
                MessageBoxButtons.YesNo) != DialogResult.Yes) return;
            Store.Current.Shares.Remove(share);
            Store.Save();
            Render();
        }

        private void OpenPairing()
        {
            if (!server.Running)
            {
                MessageBox.Show(this, "شغّل الخادم الأول.", "MAS Server");
                return;
            }
            string code = HttpServer.OpenPairing();
            pairLabel.Text = "كود الإقران: " + code + " (صالح 5 دقايق)";
            MessageBox.Show(this, "كود الإقران: " + code + "\n\nاكتبه في التطبيق على الموبايل أو الكمبيوتر.", "إقران جهاز");
            Render();
        }

        private void RevokeDevice()
        {
            if (deviceList.SelectedItems.Count == 0) return;
            Device device = deviceList.SelectedItems[0].Tag as Device;
            if (device == null) return;
            Store.Current.Devices.Remove(device);
            Store.Save();
            Render();
        }

        private void OpenSettings()
        {
            using (SettingsDialog dialog = new SettingsDialog(Store.Current))
            {
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                Store.Save();
                if (server.Running) { StopServer(); ToggleServer(); }
                Render();
            }
        }
    }
}
