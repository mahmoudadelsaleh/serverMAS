using System;
using System.Collections.Generic;
using System.Drawing;
using System.Net;
using System.Threading;
using System.Windows.Forms;

namespace MasClient
{
    public class PromptDialog : Form
    {
        private readonly TextBox field;

        public string Value { get { return field.Text.Trim(); } }

        public PromptDialog(string title, string initial)
        {
            Text = title;
            Width = 420;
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

            Label label = new Label();
            label.Text = title;
            label.AutoSize = true;
            label.Location = new Point(16, 14);
            Controls.Add(label);

            field = new TextBox();
            field.Text = initial;
            field.Location = new Point(16, 44);
            field.Width = 370;
            field.BackColor = Color.FromArgb(8, 16, 30);
            field.ForeColor = Color.White;
            field.BorderStyle = BorderStyle.FixedSingle;
            Controls.Add(field);

            Button ok = new Button();
            ok.Text = "حفظ";
            ok.Width = 100;
            ok.Height = 32;
            ok.Location = new Point(286, 84);
            ok.FlatStyle = FlatStyle.Flat;
            ok.FlatAppearance.BorderSize = 0;
            ok.BackColor = Color.FromArgb(15, 118, 110);
            ok.ForeColor = Color.White;
            ok.DialogResult = DialogResult.OK;
            Controls.Add(ok);

            Button cancel = new Button();
            cancel.Text = "إلغاء";
            cancel.Width = 100;
            cancel.Height = 32;
            cancel.Location = new Point(176, 84);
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

    /// <summary>Reads the six digits shown on the phone and swaps them for a token.</summary>
    public class PairDialog : Form
    {
        private readonly TextBox code;
        private readonly TextBox device;
        private readonly Label state;
        private readonly string baseUrl;
        private readonly Button ok;

        public string Token = "";
        public string ServerName = "";

        public PairDialog(string serverName, string baseUrl)
        {
            this.baseUrl = baseUrl;
            ServerName = serverName;

            Text = "ربط مع " + serverName;
            Width = 440;
            Height = 260;
            StartPosition = FormStartPosition.CenterParent;
            BackColor = Color.FromArgb(11, 18, 32);
            ForeColor = Color.FromArgb(238, 244, 255);
            RightToLeft = RightToLeft.Yes;
            RightToLeftLayout = true;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            Font = new Font("Segoe UI", 10f);

            Label hint = new Label();
            hint.Text = "افتح تطبيق الخادم على الموبايل واضغط فتح الإقران، واكتب الـ6 أرقام هنا.";
            hint.AutoSize = false;
            hint.Width = 390;
            hint.Height = 44;
            hint.Location = new Point(16, 12);
            hint.ForeColor = Color.FromArgb(142, 166, 200);
            Controls.Add(hint);

            code = new TextBox();
            code.Location = new Point(16, 60);
            code.Width = 390;
            code.Height = 34;
            code.Font = new Font("Consolas", 20f);
            code.TextAlign = HorizontalAlignment.Center;
            code.MaxLength = 6;
            code.BackColor = Color.FromArgb(8, 16, 30);
            code.ForeColor = Color.White;
            code.BorderStyle = BorderStyle.FixedSingle;
            code.RightToLeft = RightToLeft.No;
            Controls.Add(code);

            Label nameLabel = new Label();
            nameLabel.Text = "اسم الجهاز";
            nameLabel.AutoSize = true;
            nameLabel.Location = new Point(16, 104);
            nameLabel.ForeColor = Color.FromArgb(142, 166, 200);
            Controls.Add(nameLabel);

            device = new TextBox();
            device.Text = Environment.MachineName;
            device.Location = new Point(16, 128);
            device.Width = 390;
            device.BackColor = Color.FromArgb(8, 16, 30);
            device.ForeColor = Color.White;
            device.BorderStyle = BorderStyle.FixedSingle;
            Controls.Add(device);

            state = new Label();
            state.Text = "";
            state.AutoSize = false;
            state.Width = 390;
            state.Height = 24;
            state.Location = new Point(16, 162);
            state.ForeColor = Color.FromArgb(252, 165, 165);
            Controls.Add(state);

            ok = new Button();
            ok.Text = "طلب إقران";
            ok.Width = 110;
            ok.Height = 34;
            ok.Location = new Point(296, 190);
            ok.FlatStyle = FlatStyle.Flat;
            ok.FlatAppearance.BorderSize = 0;
            ok.BackColor = Color.FromArgb(15, 118, 110);
            ok.ForeColor = Color.White;
            ok.Click += delegate { Pair(); };
            Controls.Add(ok);

            Button cancel = new Button();
            cancel.Text = "إلغاء";
            cancel.Width = 110;
            cancel.Height = 34;
            cancel.Location = new Point(176, 190);
            cancel.FlatStyle = FlatStyle.Flat;
            cancel.FlatAppearance.BorderSize = 0;
            cancel.BackColor = Color.FromArgb(30, 41, 59);
            cancel.ForeColor = Color.White;
            cancel.DialogResult = DialogResult.Cancel;
            Controls.Add(cancel);

            CancelButton = cancel;
            AcceptButton = ok;
            Shown += delegate { code.Focus(); };
        }

        private void Pair()
        {
            string digits = code.Text.Trim();
            if (digits.Length >= 4)
            {
                PairWithCode(digits);
                return;
            }
            RequestAccess();
        }

        private void RequestAccess()
        {
            ok.Enabled = false;
            state.ForeColor = Color.FromArgb(142, 166, 200);
            state.Text = "بنبعت الطلب...";
            string name = device.Text.Trim();
            ThreadPool.QueueUserWorkItem(delegate
            {
                Dictionary<string, object> body = new Dictionary<string, object>();
                body["name"] = name;
                Api.Reply reply = Api.Post(baseUrl, "/api/pair/request", null, body);
                string id = Api.Str(reply.Body, "id");
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        if (!reply.Ok || id.Length == 0)
                        {
                            ok.Enabled = true;
                            state.Text = "مش قادر أبعت الطلب.";
                            return;
                        }
                        state.Text = "في انتظار موافقة صاحب الخادم على الشاشة...";
                        Poll(id, 0);
                    }));
                }
                catch (Exception)
                {
                }
            });
        }

        private void Poll(string id, int tries)
        {
            if (tries > 90 || IsDisposed)
            {
                ok.Enabled = true;
                state.Text = "الطلب انتهت مدته.";
                return;
            }
            ThreadPool.QueueUserWorkItem(delegate
            {
                Thread.Sleep(2000);
                Api.Reply reply = Api.Get(baseUrl, "/api/pair/status?id=" + Uri.EscapeDataString(id), null);
                string step = Api.Str(reply.Body, "state");
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        if (IsDisposed) return;
                        if (step == "approved")
                        {
                            Token = Api.Str(reply.Body, "token");
                            string server = Api.Str(reply.Body, "server");
                            if (server.Length > 0) ServerName = server;
                            if (Token.Length == 0)
                            {
                                ok.Enabled = true;
                                state.Text = "الرد ناقص، جرّب تاني.";
                                return;
                            }
                            DialogResult = DialogResult.OK;
                            Close();
                            return;
                        }
                        if (step == "rejected")
                        {
                            ok.Enabled = true;
                            state.Text = "الخادم رفض طلب الإقران.";
                            return;
                        }
                        Poll(id, tries + 1);
                    }));
                }
                catch (Exception)
                {
                }
            });
        }

        private void PairWithCode(string digits)
        {
            ok.Enabled = false;
            state.Text = "بنربط...";
            state.ForeColor = Color.FromArgb(142, 166, 200);
            string name = device.Text.Trim();
            ThreadPool.QueueUserWorkItem(delegate
            {
                Dictionary<string, object> body = new Dictionary<string, object>();
                body["code"] = digits;
                body["name"] = name;
                Api.Reply reply = Api.Post(baseUrl, "/api/pair", null, body);
                try
                {
                    BeginInvoke(new Action(delegate
                    {
                        ok.Enabled = true;
                        if (reply.Ok)
                        {
                            Token = Api.Str(reply.Body, "token");
                            string server = Api.Str(reply.Body, "server");
                            if (!string.IsNullOrEmpty(server)) ServerName = server;
                            if (string.IsNullOrEmpty(Token))
                            {
                                state.Text = "الرد ناقص، جرّب تاني.";
                                return;
                            }
                            DialogResult = DialogResult.OK;
                            Close();
                            return;
                        }
                        string kind = reply.Error;
                        if (kind == "closed") state.Text = "الإقران مقفول. جرّب طلب إقران.";
                        else if (kind == "code") state.Text = "الأرقام غلط.";
                        else state.Text = "الربط فشل (" + reply.Code + ").";
                    }));
                }
                catch (Exception)
                {
                }
            });
        }
    }
}
