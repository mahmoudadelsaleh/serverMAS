using System;
using System.Drawing;
using System.Windows.Forms;

namespace MasServer
{
    public class PromptDialog : Form
    {
        private readonly TextBox field;
        public string Value { get { return field.Text.Trim(); } }

        public PromptDialog(string title, string initial)
        {
            Text = title;
            Width = 460;
            Height = 170;
            StartPosition = FormStartPosition.CenterParent;
            BackColor = Color.FromArgb(11, 18, 32);
            ForeColor = Color.FromArgb(238, 244, 255);
            RightToLeft = RightToLeft.Yes;
            RightToLeftLayout = true;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            Font = new Font("Segoe UI", 10f);

            field = new TextBox();
            field.Text = initial;
            field.Location = new Point(16, 24);
            field.Width = 410;
            field.BackColor = Color.FromArgb(8, 16, 30);
            field.ForeColor = Color.White;
            field.BorderStyle = BorderStyle.FixedSingle;
            Controls.Add(field);

            Button ok = new Button();
            ok.Text = "حفظ";
            ok.Width = 110;
            ok.Height = 32;
            ok.Location = new Point(316, 70);
            ok.FlatStyle = FlatStyle.Flat;
            ok.FlatAppearance.BorderSize = 0;
            ok.BackColor = Color.FromArgb(15, 118, 110);
            ok.ForeColor = Color.White;
            ok.DialogResult = DialogResult.OK;
            Controls.Add(ok);

            Button cancel = new Button();
            cancel.Text = "إلغاء";
            cancel.Width = 110;
            cancel.Height = 32;
            cancel.Location = new Point(196, 70);
            cancel.FlatStyle = FlatStyle.Flat;
            cancel.FlatAppearance.BorderSize = 0;
            cancel.BackColor = Color.FromArgb(30, 41, 59);
            cancel.ForeColor = Color.White;
            cancel.DialogResult = DialogResult.Cancel;
            Controls.Add(cancel);

            AcceptButton = ok;
            CancelButton = cancel;
        }
    }

    public class SettingsDialog : Form
    {
        private readonly TextBox port;
        private readonly TextBox title;
        private readonly TextBox password;
        private readonly TextBox minFree;
        private readonly Config config;

        public SettingsDialog(Config config)
        {
            this.config = config;
            Text = "الإعدادات";
            Width = 480;
            Height = 340;
            StartPosition = FormStartPosition.CenterParent;
            BackColor = Color.FromArgb(11, 18, 32);
            ForeColor = Color.FromArgb(238, 244, 255);
            RightToLeft = RightToLeft.Yes;
            RightToLeftLayout = true;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            Font = new Font("Segoe UI", 10f);

            AddLabel("اسم الموقع", 16, 14);
            title = AddField(config.SiteTitle, 16, 40);

            AddLabel("المنفذ", 16, 76);
            port = AddField(config.Port.ToString(), 16, 102);
            port.RightToLeft = RightToLeft.No;
            port.Width = 120;

            AddLabel("كلمة سر الكتابة من المتصفح (اختياري)", 160, 76);
            password = AddField(config.Password ?? "", 160, 102);
            password.Width = 280;

            AddLabel("أقل مساحة فاضية تفضل على القرص (ميجابايت)", 16, 140);
            minFree = AddField(config.MinFreeMb.ToString(), 16, 166);
            minFree.RightToLeft = RightToLeft.No;
            minFree.Width = 120;

            Label hint = new Label();
            hint.Text = "من غير كلمة سر، الكتابة من المتصفح مسموحة على الجهاز ده بس.";
            hint.ForeColor = Color.FromArgb(142, 166, 200);
            hint.AutoSize = false;
            hint.Width = 420;
            hint.Height = 40;
            hint.Location = new Point(16, 204);
            Controls.Add(hint);

            Button ok = new Button();
            ok.Text = "حفظ";
            ok.Width = 110;
            ok.Height = 34;
            ok.Location = new Point(330, 254);
            ok.FlatStyle = FlatStyle.Flat;
            ok.FlatAppearance.BorderSize = 0;
            ok.BackColor = Color.FromArgb(15, 118, 110);
            ok.ForeColor = Color.White;
            ok.DialogResult = DialogResult.OK;
            ok.Click += delegate { Apply(); };
            Controls.Add(ok);

            Button cancel = new Button();
            cancel.Text = "إلغاء";
            cancel.Width = 110;
            cancel.Height = 34;
            cancel.Location = new Point(210, 254);
            cancel.FlatStyle = FlatStyle.Flat;
            cancel.FlatAppearance.BorderSize = 0;
            cancel.BackColor = Color.FromArgb(30, 41, 59);
            cancel.ForeColor = Color.White;
            cancel.DialogResult = DialogResult.Cancel;
            Controls.Add(cancel);

            AcceptButton = ok;
            CancelButton = cancel;
        }

        private void AddLabel(string text, int x, int y)
        {
            Label label = new Label();
            label.Text = text;
            label.AutoSize = true;
            label.ForeColor = Color.FromArgb(142, 166, 200);
            label.Location = new Point(x, y);
            Controls.Add(label);
        }

        private TextBox AddField(string value, int x, int y)
        {
            TextBox box = new TextBox();
            box.Text = value;
            box.Location = new Point(x, y);
            box.Width = 420;
            box.BackColor = Color.FromArgb(8, 16, 30);
            box.ForeColor = Color.White;
            box.BorderStyle = BorderStyle.FixedSingle;
            Controls.Add(box);
            return box;
        }

        private void Apply()
        {
            int parsedPort;
            if (int.TryParse(port.Text.Trim(), out parsedPort) && parsedPort >= 1024 && parsedPort <= 65535)
            {
                config.Port = parsedPort;
            }
            if (title.Text.Trim().Length > 0) config.SiteTitle = title.Text.Trim();
            config.Password = password.Text.Trim();
            int free;
            if (int.TryParse(minFree.Text.Trim(), out free) && free >= 50) config.MinFreeMb = free;
        }
    }
}
