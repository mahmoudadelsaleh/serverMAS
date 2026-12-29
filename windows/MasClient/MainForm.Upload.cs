using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Windows.Forms;

namespace MasClient
{
    public partial class MainForm
    {
        private readonly Dictionary<UploadJob, ProgressBar> jobBars = new Dictionary<UploadJob, ProgressBar>();
        private readonly Dictionary<UploadJob, Label> jobStates = new Dictionary<UploadJob, Label>();

        private UploadJob NewJob(string path, string rel)
        {
            UploadJob job = new UploadJob();
            job.Path = path;
            job.Name = Path.GetFileName(path);
            job.Rel = rel == null ? "" : rel;
            try { job.Size = new FileInfo(path).Length; }
            catch (Exception) { job.Size = 0; }
            return job;
        }

        private void PickFiles()
        {
            if (!writable || uploader == null)
            {
                MessageBox.Show(this, "المجلد ده للقراءة بس، الكتابة مقفولة من تطبيق الخادم.", "MAS Client");
                return;
            }
            using (OpenFileDialog dialog = new OpenFileDialog())
            {
                dialog.Multiselect = true;
                dialog.Title = "اختار ملفات للرفع";
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                List<UploadJob> jobs = new List<UploadJob>();
                foreach (string path in dialog.FileNames) jobs.Add(NewJob(path, ""));
                QueueJobs(jobs);
            }
        }

        private void PickFolder()
        {
            if (!writable || uploader == null)
            {
                MessageBox.Show(this, "المجلد ده للقراءة بس، الكتابة مقفولة من تطبيق الخادم.", "MAS Client");
                return;
            }
            using (FolderBrowserDialog dialog = new FolderBrowserDialog())
            {
                dialog.Description = "اختار مجلد للرفع بكل اللي جواه";
                if (dialog.ShowDialog(this) != DialogResult.OK) return;
                List<UploadJob> jobs = new List<UploadJob>();
                Collect(dialog.SelectedPath, jobs);
                QueueJobs(jobs);
            }
        }

        private void Collect(string directory, List<UploadJob> jobs)
        {
            string trimmed = directory.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar);
            string root = Path.GetFileName(trimmed);
            string[] files;
            try { files = Directory.GetFiles(directory, "*", SearchOption.AllDirectories); }
            catch (Exception) { return; }
            foreach (string file in files)
            {
                string rel = file.Substring(trimmed.Length).TrimStart(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar);
                string relDir = Path.GetDirectoryName(rel);
                string target = string.IsNullOrEmpty(relDir) ? root : root + "/" + relDir.Replace('\\', '/');
                jobs.Add(NewJob(file, target));
            }
        }

        private void QueueJobs(List<UploadJob> jobs)
        {
            if (jobs.Count == 0 || uploader == null) return;
            uploader.ShareId = shareId;
            uploader.RootToken = folderToken;
            uploadHost.Height = 170;
            foreach (UploadJob job in jobs)
            {
                AddJobRow(job);
                uploader.Enqueue(job);
            }
            SetStatus("بنرفع " + jobs.Count + " ملف");
        }

        private void AddJobRow(UploadJob job)
        {
            Panel row = new Panel();
            row.Height = 38;
            row.Width = Math.Max(560, uploadPanel.ClientSize.Width - 24);
            row.BackColor = CardAlt;
            row.Margin = new Padding(0, 0, 0, 6);
            row.Padding = new Padding(8, 4, 8, 4);

            Label name = new Label();
            name.Text = string.IsNullOrEmpty(job.Rel) ? job.Name : job.Rel + "/" + job.Name;
            name.ForeColor = TextColor;
            name.AutoSize = false;
            name.Width = 300;
            name.Height = 28;
            name.TextAlign = ContentAlignment.MiddleRight;
            name.Location = new Point(row.Width - 310, 5);
            row.Controls.Add(name);

            ProgressBar bar = new ProgressBar();
            bar.Minimum = 0;
            bar.Maximum = 100;
            bar.Value = 0;
            bar.Width = 220;
            bar.Height = 16;
            bar.Location = new Point(row.Width - 540, 11);
            row.Controls.Add(bar);

            Label state = new Label();
            state.Text = "في الانتظار";
            state.ForeColor = Muted;
            state.AutoSize = false;
            state.Width = 160;
            state.Height = 28;
            state.TextAlign = ContentAlignment.MiddleLeft;
            state.Location = new Point(10, 5);
            row.Controls.Add(state);

            uploadPanel.Controls.Add(row);
            jobBars[job] = bar;
            jobStates[job] = state;
        }

        private void OnUploadUpdate(UploadJob job)
        {
            try
            {
                BeginInvoke(new Action<UploadJob>(UpdateJobRow), job);
            }
            catch (Exception)
            {
            }
        }

        private void UpdateJobRow(UploadJob job)
        {
            ProgressBar bar;
            Label state;
            if (!jobBars.TryGetValue(job, out bar)) return;
            if (!jobStates.TryGetValue(job, out state)) return;
            int percent = job.Size > 0 ? (int)Math.Min(100, (job.Sent * 100L) / job.Size) : 0;
            try { bar.Value = percent; }
            catch (Exception) { }
            if (job.State == "done")
            {
                state.Text = "تم" + (string.IsNullOrEmpty(job.FinalName) || job.FinalName == job.Name ? "" : " · " + job.FinalName);
                state.ForeColor = Color.FromArgb(110, 231, 183);
                LoadBrowse();
            }
            else if (job.State == "fail")
            {
                state.Text = job.Error;
                state.ForeColor = Color.FromArgb(252, 165, 165);
            }
            else if (job.State == "up")
            {
                state.Text = percent + "%";
                state.ForeColor = Muted;
            }
            else
            {
                state.Text = "بيتجهّز";
                state.ForeColor = Muted;
            }
        }

        private void ItemListDragEnter(object sender, DragEventArgs e)
        {
            if (!writable)
            {
                e.Effect = DragDropEffects.None;
                return;
            }
            if (e.Data.GetDataPresent(DataFormats.FileDrop)) e.Effect = DragDropEffects.Copy;
        }

        private void ItemListDragDrop(object sender, DragEventArgs e)
        {
            if (!writable || uploader == null)
            {
                MessageBox.Show(this, "المجلد ده للقراءة بس، الكتابة مقفولة من تطبيق الخادم.", "MAS Client");
                return;
            }
            string[] paths = e.Data.GetData(DataFormats.FileDrop) as string[];
            if (paths == null) return;
            List<UploadJob> jobs = new List<UploadJob>();
            foreach (string path in paths)
            {
                if (Directory.Exists(path)) Collect(path, jobs);
                else if (File.Exists(path)) jobs.Add(NewJob(path, ""));
            }
            QueueJobs(jobs);
        }
    }
}
