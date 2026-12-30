using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Windows.Forms;
using Microsoft.VisualBasic.FileIO;

[assembly: System.Reflection.AssemblyTitle("全盘检索")]
[assembly: System.Reflection.AssemblyDescription("全盘检索 · 手机 / 电脑文件搜索与清理（Windows 版）")]
[assembly: System.Reflection.AssemblyProduct("全盘检索")]
[assembly: System.Reflection.AssemblyCompany("OmniSearch")]
[assembly: System.Reflection.AssemblyVersion("1.2.0.0")]
[assembly: System.Reflection.AssemblyFileVersion("1.2.0.0")]
[assembly: System.Reflection.AssemblyInformationalVersion("1.2")]
namespace OmniSearch
{
    public class Item
    {
        public string Path;
        public string Name;
        public string Ext;
        public long Size;
        public DateTime MTime;
        public byte Type;
    }

    public static class FType
    {
        public const byte Other = 0, Image = 1, Video = 2, Audio = 3, Doc = 4, Archive = 5, Exe = 6, Install = 7, Txt = 8;

        static Dictionary<string, byte> map = new Dictionary<string, byte>();

        static FType()
        {
            Add(Image, "jpg jpeg png gif bmp webp heic heif tif tiff svg ico raw dng psd");
            Add(Video, "mp4 mkv avi mov wmv flv webm 3gp m4v ts rmvb rm mpeg mpg");
            Add(Audio, "mp3 wav flac aac ogg m4a wma amr ape opus mid midi");
            Add(Txt, "txt text log md nfo readme");
            Add(Doc, "pdf doc docx xls xlsx ppt pptx csv json xml html htm ini cfg yaml yml js ts py java kt c cpp h css sh bat sql epub mobi rtf properties gradle srt ass");
            Add(Archive, "zip rar 7z tar gz bz2 xz tgz tbz zst lz4 iso jar war cab");
            Add(Install, "msi msix appx apk xapk");
            Add(Exe, "exe dll sys so bin elf dmg pkg deb rpm appimage vbs cmd ps1 com scr ocx cpl drv");
        }

        static void Add(byte type, string exts)
        {
            foreach (string e in exts.Split(' '))
            {
                if (e.Length == 0) continue;
                map[e] = type;
            }
        }

        public static string ExtOf(string name)
        {
            int i = name.LastIndexOf('.');
            if (i <= 0 || i == name.Length - 1) return "";
            return name.Substring(i + 1).ToLowerInvariant();
        }

        public static byte Of(string name)
        {
            byte t;
            if (map.TryGetValue(ExtOf(name), out t)) return t;
            return Other;
        }

        public static string Name(byte t)
        {
            switch (t)
            {
                case Image: return "图片";
                case Video: return "视频";
                case Audio: return "音频";
                case Doc: return "文档";
                case Txt: return "TXT文本";
                case Archive: return "压缩包";
                case Install: return "安装包";
                case Exe: return "可执行";
                default: return "其他";
            }
        }

        public static string SizeText(long b)
        {
            if (b < 1024) return b + " B";
            double kb = b / 1024.0;
            if (kb < 1024) return string.Format("{0:0.0} KB", kb);
            double mb = kb / 1024.0;
            if (mb < 1024) return string.Format("{0:0.0} MB", mb);
            return string.Format("{0:0.00} GB", mb / 1024.0);
        }
    }

    public class Scanner
    {
        public List<Item> Items = new List<Item>();
        public volatile bool Stopped;
        public volatile int Scanned;
        public volatile string Current = "";
        public bool SkipSystem = true;
        public List<string> Roots = new List<string>();

        static readonly string[] SysDirs = new string[]
        {
            "c:\\windows", "c:\\$recycle.bin", "c:\\system volume information", "c:\\$winreagent",
            "c:\\program files\\windowsapps", "c:\\programdata\\microsoft\\windows defender",
            "c:\\programdata\\microsoft\\windows\\wdi", "c:\\recovery"
        };

        public void Run()
        {
            foreach (string root in Roots)
            {
                if (Stopped) return;
                Walk(root);
            }
        }

        bool SkipDir(string dir)
        {
            if (!SkipSystem) return false;
            string d = dir.ToLowerInvariant().TrimEnd('\\');
            foreach (string s in SysDirs)
            {
                if (d == s) return true;
            }
            if (d.EndsWith("\\.git") || d.EndsWith("\\node_modules")) return false;
            return false;
        }

        void Walk(string rootPath)
        {
            Stack<string> stack = new Stack<string>();
            stack.Push(rootPath);
            while (stack.Count > 0)
            {
                if (Stopped) return;
                string dir = stack.Pop();
                DirectoryInfo di;
                try { di = new DirectoryInfo(dir); } catch { continue; }
                try
                {
                    foreach (FileSystemInfo fsi in di.EnumerateFileSystemInfos())
                    {
                        if (Stopped) return;
                        DirectoryInfo sub = fsi as DirectoryInfo;
                        if (sub != null)
                        {
                            try
                            {
                                if ((sub.Attributes & FileAttributes.ReparsePoint) != 0) continue;
                            }
                            catch { continue; }
                            if (SkipDir(sub.FullName)) continue;
                            stack.Push(sub.FullName);
                        }
                        else
                        {
                            FileInfo fi = fsi as FileInfo;
                            if (fi == null) continue;
                            Item it;
                            try
                            {
                                it = new Item();
                                it.Path = fi.FullName;
                                it.Name = fi.Name;
                                it.Ext = FType.ExtOf(fi.Name);
                                it.Size = fi.Length;
                                it.MTime = fi.LastWriteTime;
                                it.Type = FType.Of(fi.Name);
                            }
                            catch { continue; }
                            Items.Add(it);
                            Scanned++;
                            if (Scanned % 400 == 0) Current = it.Path;
                        }
                    }
                }
                catch (UnauthorizedAccessException) { }
                catch (IOException) { }
                catch (Exception) { }
            }
        }
    }

    public class ZipEntryInfo
    {
        public string Name;
        public long Size;
        public bool Dir;
    }

    public static class ZipLite
    {
        public static List<ZipEntryInfo> Read(string path, int max)
        {
            List<ZipEntryInfo> outList = new List<ZipEntryInfo>();
            using (FileStream fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
            {
                int tailLen = (int)Math.Min(fs.Length, 66560);
                byte[] tail = new byte[tailLen];
                fs.Seek(fs.Length - tailLen, SeekOrigin.Begin);
                fs.Read(tail, 0, tailLen);
                int eocd = -1;
                for (int i = tailLen - 22; i >= 0; i--)
                {
                    if (tail[i] == 0x50 && tail[i + 1] == 0x4b && tail[i + 2] == 0x05 && tail[i + 3] == 0x06)
                    {
                        eocd = i;
                        break;
                    }
                }
                if (eocd < 0) throw new Exception("不是标准 ZIP 结构");
                int count = BitConverter.ToUInt16(tail, eocd + 10);
                long cdOffset = BitConverter.ToUInt32(tail, eocd + 16);
                fs.Seek(cdOffset, SeekOrigin.Begin);
                byte[] hdr = new byte[46];
                for (int i = 0; i < count && i < max; i++)
                {
                    if (fs.Read(hdr, 0, 46) != 46) break;
                    if (BitConverter.ToUInt32(hdr, 0) != 0x02014b50) break;
                    ushort flags = BitConverter.ToUInt16(hdr, 8);
                    long uncomp = BitConverter.ToUInt32(hdr, 24);
                    int nameLen = BitConverter.ToUInt16(hdr, 28);
                    int extraLen = BitConverter.ToUInt16(hdr, 30);
                    int commentLen = BitConverter.ToUInt16(hdr, 32);
                    byte[] nameBuf = new byte[nameLen];
                    if (fs.Read(nameBuf, 0, nameLen) != nameLen) break;
                    string name;
                    try
                    {
                        UTF8Encoding strict = new UTF8Encoding(false, true);
                        name = strict.GetString(nameBuf);
                    }
                    catch
                    {
                        name = Encoding.GetEncoding(936).GetString(nameBuf);
                    }
                    if (extraLen + commentLen > 0) fs.Seek(extraLen + commentLen, SeekOrigin.Current);
                    ZipEntryInfo e = new ZipEntryInfo();
                    e.Name = name;
                    e.Size = uncomp;
                    e.Dir = name.EndsWith("/");
                    outList.Add(e);
                }
            }
            return outList;
        }
    }

    public class MainForm : Form
    {
        TextBox txtKeyword;
        ComboBox cboType, cboSize, cboTime;
        Button btnSearch, btnPick, btnRescan;
        SplitContainer splitHost;
        Label lblScope, lblStatus, lblCount;
        CheckBox chkSystem;
        ProgressBar bar;
        ListView list;
        PictureBox pic;
        Label lblName, lblMeta;
        TextBox txtInfo;
        Button btnOpen, btnFolder, btnCopy, btnBin, btnPurge;

        List<Item> index = new List<Item>();
        List<Item> shown = new List<Item>();
        Scanner scanner;
        Thread scanThread;
        volatile bool scanning;
        string scopePath = "";
        int sortCol = 3;
        bool sortAsc = false;
        ImageList iconList = new ImageList();
        ImageList thumbList = new ImageList();
        Dictionary<string, int> iconCache = new Dictionary<string, int>();
        Dictionary<string, int> thumbCache = new Dictionary<string, int>();
        System.Windows.Forms.Timer debounce;

        const int LIMIT = 20000;

        public MainForm() : this(null) { }

        public MainForm(string startPath)
        {
            Text = "全盘检索 · 手机 / 电脑文件搜索与清理";
            Width = 1340;
            Height = 800;
            MinimumSize = new Size(1100, 640);
            BackColor = Color.FromArgb(246, 247, 249);
            Font = new Font("Microsoft YaHei UI", 9f);
            StartPosition = FormStartPosition.CenterScreen;

            BuildUi();
            debounce = new System.Windows.Forms.Timer();
            debounce.Interval = 320;
            debounce.Tick += delegate { debounce.Stop(); ApplyFilter(false); };

            if (!string.IsNullOrEmpty(startPath))
            {
                scopePath = startPath;
                lblScope.Text = "范围：" + startPath;
                Shown += delegate { StartScan(); };
            }
        }

        // ---------------- 界面 ----------------

        void BuildUi()
        {
            Panel top = new Panel();
            top.Dock = DockStyle.Top;
            top.Height = 132;
            top.BackColor = Color.White;
            top.Padding = new Padding(16, 12, 16, 10);
            Controls.Add(top);

            Label title = new Label();
            title.Text = "全盘检索";
            title.Font = new Font("Microsoft YaHei UI", 15f, FontStyle.Bold);
            title.ForeColor = Color.FromArgb(17, 24, 39);
            title.AutoSize = true;
            title.Location = new Point(16, 12);
            top.Controls.Add(title);

            Label sub = new Label();
            sub.Text = "按关键词、类型、大小、时间、目录检索全盘文件，可看内容与位置，可删除（回收站 / 永久）";
            sub.ForeColor = Color.FromArgb(107, 114, 128);
            sub.AutoSize = true;
            sub.Location = new Point(110, 20);
            top.Controls.Add(sub);

            txtKeyword = new TextBox();
            txtKeyword.Location = new Point(16, 52);
            txtKeyword.Width = 300;
            txtKeyword.Font = new Font("Microsoft YaHei UI", 10f);
            txtKeyword.BorderStyle = BorderStyle.FixedSingle;
            Cue(txtKeyword, "关键词：mp4、IMG_、微信、zip、安装包");
            txtKeyword.TextChanged += delegate
            {
                debounce.Stop();
                debounce.Start();
            };
            txtKeyword.KeyDown += delegate(object s, KeyEventArgs e)
            {
                if (e.KeyCode == Keys.Enter) ApplyFilter(true);
            };
            top.Controls.Add(txtKeyword);

            cboType = Combo(top, 326, 130, new string[] { "全部类型", "图片", "视频", "音频", "TXT文本", "文档", "压缩包", "可执行 exe/dll", "安装包", "其他" });
            cboType.SelectedIndex = 0;
            cboSize = Combo(top, 464, 128, new string[] { "不限大小", "小于 1 MB", "1 MB – 100 MB", "大于 100 MB", "大于 1 GB" });
            cboTime = Combo(top, 600, 130, new string[] { "不限时间", "今天", "最近 7 天", "最近 30 天", "最近 1 年" });

            btnSearch = Flat(top, "开始检索", 740, 50, 96, 26, Color.FromArgb(37, 99, 235), Color.White);
            btnSearch.Click += delegate { StartScan(); };

            btnRescan = Flat(top, "重新索引", 844, 50, 92, 26, Color.FromArgb(238, 240, 243), Color.FromArgb(31, 41, 55));
            btnRescan.Click += delegate
            {
                if (scanning) StopScan();
                else StartScan();
            };

            chkSystem = new CheckBox();
            chkSystem.Text = "包含系统目录（C:\\Windows 等，较慢）";
            chkSystem.AutoSize = true;
            chkSystem.Location = new Point(948, 54);
            chkSystem.ForeColor = Color.FromArgb(107, 114, 128);
            chkSystem.Checked = false;
            top.Controls.Add(chkSystem);

            lblScope = new Label();
            lblScope.Text = "范围：全部磁盘";
            lblScope.AutoSize = true;
            lblScope.ForeColor = Color.FromArgb(31, 41, 55);
            lblScope.Location = new Point(16, 92);
            top.Controls.Add(lblScope);

            btnPick = Flat(top, "指定目录…", 128, 88, 88, 22, Color.FromArgb(238, 240, 243), Color.FromArgb(31, 41, 55));
            btnPick.Click += delegate { PickFolder(); };
            Button btnAll = Flat(top, "恢复全盘", 222, 88, 80, 22, Color.FromArgb(238, 240, 243), Color.FromArgb(31, 41, 55));
            btnAll.Click += delegate
            {
                scopePath = "";
                lblScope.Text = "范围：全部磁盘";
                ApplyFilter(true);
            };

            bar = new ProgressBar();
            bar.Location = new Point(318, 92);
            bar.Width = 300;
            bar.Height = 14;
            bar.Style = ProgressBarStyle.Continuous;
            bar.Maximum = 100;
            top.Controls.Add(bar);

            lblStatus = new Label();
            lblStatus.Text = "准备就绪";
            lblStatus.AutoSize = true;
            lblStatus.ForeColor = Color.FromArgb(107, 114, 128);
            lblStatus.Location = new Point(628, 92);
            top.Controls.Add(lblStatus);

            // 主体
            SplitContainer split = new SplitContainer();
            split.Dock = DockStyle.Fill;
            split.FixedPanel = FixedPanel.Panel1;
            split.Panel1.Padding = new Padding(12, 8, 6, 8);
            split.Panel2.Padding = new Padding(6, 8, 12, 8);
            split.BackColor = Color.FromArgb(246, 247, 249);
            Controls.Add(split);
            split.BringToFront();
            splitHost = split;

            iconList.ImageSize = new Size(18, 18);
            iconList.ColorDepth = ColorDepth.Depth32Bit;
            thumbList.ImageSize = new Size(44, 44);
            thumbList.ColorDepth = ColorDepth.Depth32Bit;

            list = new ListView();
            list.Dock = DockStyle.Fill;
            list.View = View.Details;
            list.FullRowSelect = true;
            list.MultiSelect = true;
            list.HideSelection = false;
            list.SmallImageList = iconList;
            list.BorderStyle = BorderStyle.FixedSingle;
            list.BackColor = Color.White;
            list.Font = new Font("Microsoft YaHei UI", 9f);
            list.Columns.Add("名称", 250);
            list.Columns.Add("类型", 66);
            list.Columns.Add("大小", 78, HorizontalAlignment.Right);
            list.Columns.Add("修改时间", 122);
            list.Columns.Add("所在位置", 300);
            list.Resize += delegate { LayoutColumns(); };
            list.ColumnClick += delegate(object s, ColumnClickEventArgs e)
            {
                if (sortCol == e.Column) sortAsc = !sortAsc;
                else { sortCol = e.Column; sortAsc = e.Column == 0; }
                ApplyFilter(false);
            };
            list.SelectedIndexChanged += delegate { ShowPreview(); };
            list.DoubleClick += delegate { OpenSelected(); };
            list.MouseUp += delegate(object s, MouseEventArgs e) { if (e.Button == MouseButtons.Right) ContextMenu(s as Control); };
            split.Panel1.Controls.Add(list);

            lblCount = new Label();
            lblCount.Dock = DockStyle.Bottom;
            lblCount.Height = 24;
            lblCount.ForeColor = Color.FromArgb(107, 114, 128);
            lblCount.Text = "尚未检索";
            split.Panel1.Controls.Add(lblCount);

            // 预览面板（控件的 Dock 生效顺序与添加顺序相反，所以按 Fill→Bottom→Top 的顺序添加）
            Panel p2 = split.Panel2;
            p2.BackColor = Color.White;
            p2.Padding = new Padding(12);

            txtInfo = new TextBox();
            txtInfo.Dock = DockStyle.Fill;
            txtInfo.Multiline = true;
            txtInfo.ReadOnly = true;
            txtInfo.ScrollBars = ScrollBars.Both;
            txtInfo.WordWrap = false;
            txtInfo.BorderStyle = BorderStyle.FixedSingle;
            txtInfo.BackColor = Color.FromArgb(250, 251, 252);
            txtInfo.Font = new Font("Consolas", 8.5f);
            txtInfo.Text = "在左侧选中一个文件，这里会显示图片预览、文本内容、压缩包目录或可执行文件信息。";
            p2.Controls.Add(txtInfo);

            Panel actionBar = new Panel();
            actionBar.Dock = DockStyle.Bottom;
            actionBar.Height = 106;
            actionBar.Padding = new Padding(0, 6, 0, 0);
            p2.Controls.Add(actionBar);

            TableLayoutPanel grid = new TableLayoutPanel();
            grid.Dock = DockStyle.Fill;
            grid.ColumnCount = 2;
            grid.RowCount = 3;
            grid.BackColor = Color.White;
            for (int i = 0; i < 2; i++) grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50f));
            for (int i = 0; i < 3; i++) grid.RowStyles.Add(new RowStyle(SizeType.Absolute, 33f));
            actionBar.Controls.Add(grid);

            btnOpen = GridBtn(grid, 0, 0, "打开文件", Color.FromArgb(37, 99, 235), Color.White);
            btnOpen.Click += delegate { OpenSelected(); };
            btnFolder = GridBtn(grid, 1, 0, "所在文件夹", Color.FromArgb(238, 240, 243), Color.FromArgb(31, 41, 55));
            btnFolder.Click += delegate { OpenInExplorer(); };
            btnCopy = GridBtn(grid, 0, 1, "复制路径", Color.FromArgb(238, 240, 243), Color.FromArgb(31, 41, 55));
            btnCopy.Click += delegate { CopyPath(); };
            btnBin = GridBtn(grid, 1, 1, "移到回收站", Color.FromArgb(255, 247, 221), Color.FromArgb(146, 96, 0));
            btnBin.Click += delegate { DeleteSelected(false); };
            btnPurge = GridBtn(grid, 0, 2, "永久删除", Color.FromArgb(253, 232, 231), Color.FromArgb(176, 42, 35));
            btnPurge.Click += delegate { DeleteSelected(true); };
            Label tip = new Label();
            tip.Text = "可多选批量删除";
            tip.ForeColor = Color.FromArgb(150, 158, 170);
            tip.Dock = DockStyle.Fill;
            tip.TextAlign = ContentAlignment.MiddleLeft;
            grid.Controls.Add(tip, 1, 2);

            lblMeta = new Label();
            lblMeta.Dock = DockStyle.Top;
            lblMeta.Height = 88;
            lblMeta.ForeColor = Color.FromArgb(75, 85, 99);
            p2.Controls.Add(lblMeta);

            lblName = new Label();
            lblName.Dock = DockStyle.Top;
            lblName.Height = 44;
            lblName.Font = new Font("Microsoft YaHei UI", 10.5f, FontStyle.Bold);
            lblName.ForeColor = Color.FromArgb(17, 24, 39);
            lblName.Padding = new Padding(0, 8, 0, 0);
            p2.Controls.Add(lblName);

            pic = new PictureBox();
            pic.Dock = DockStyle.Top;
            pic.Height = 240;
            pic.SizeMode = PictureBoxSizeMode.Zoom;
            pic.BackColor = Color.FromArgb(242, 244, 247);
            pic.BorderStyle = BorderStyle.FixedSingle;
            p2.Controls.Add(pic);
        }

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        static extern IntPtr SendMessage(IntPtr hWnd, int msg, IntPtr wParam, string lParam);

        void Cue(TextBox t, string hint)
        {
            SendMessage(t.Handle, 0x1501, (IntPtr)1, hint);
        }

        ComboBox Combo(Control parent, int x, int w, string[] values)
        {
            ComboBox c = new ComboBox();
            c.DropDownStyle = ComboBoxStyle.DropDownList;
            c.Location = new Point(x, 52);
            c.Width = w;
            c.Font = new Font("Microsoft YaHei UI", 9f);
            c.Items.AddRange(values);
            c.SelectedIndex = 0;
            c.SelectedIndexChanged += delegate { if (index.Count > 0) ApplyFilter(false); };
            parent.Controls.Add(c);
            return c;
        }

        Button Flat(Control parent, string text, int x, int y, int w, int h, Color back, Color fore)
        {
            Button b = new Button();
            b.Text = text;
            b.Location = new Point(x, y);
            b.Width = w;
            b.Height = h;
            b.FlatStyle = FlatStyle.Flat;
            b.FlatAppearance.BorderSize = 0;
            b.BackColor = back;
            b.ForeColor = fore;
            b.Font = new Font("Microsoft YaHei UI", 9f);
            b.Cursor = Cursors.Hand;
            parent.Controls.Add(b);
            return b;
        }

        Button GridBtn(TableLayoutPanel grid, int col, int row, string text, Color back, Color fore)
        {
            Button b = new Button();
            b.Text = text;
            b.Dock = DockStyle.Fill;
            b.Margin = new Padding(2);
            b.FlatStyle = FlatStyle.Flat;
            b.FlatAppearance.BorderSize = 0;
            b.BackColor = back;
            b.ForeColor = fore;
            b.Font = new Font("Microsoft YaHei UI", 9f);
            b.Cursor = Cursors.Hand;
            grid.Controls.Add(b, col, row);
            return b;
        }

        void LayoutColumns()
        {
            if (list.Columns.Count < 5) return;
            try
            {
                int used = list.Columns[0].Width + list.Columns[1].Width + list.Columns[2].Width + list.Columns[3].Width;
                int w = list.ClientSize.Width - used - 24;
                list.Columns[4].Width = Math.Max(180, w);
            }
            catch { }
        }

        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e);
            if (splitHost != null)
            {
                try { splitHost.SplitterDistance = Math.Max(560, ClientSize.Width - 500); }
                catch { }
            }
            LayoutColumns();
        }

        void ContextMenu(Control anchor)
        {
            if (list.SelectedItems.Count == 0) return;
            ContextMenuStrip menu = new ContextMenuStrip();
            menu.Items.Add("打开文件", null, delegate { OpenSelected(); });
            menu.Items.Add("打开所在文件夹", null, delegate { OpenInExplorer(); });
            menu.Items.Add("复制完整路径", null, delegate { CopyPath(); });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("移到回收站（可恢复）", null, delegate { DeleteSelected(false); });
            menu.Items.Add("永久删除", null, delegate { DeleteSelected(true); });
            menu.Show(anchor, anchor.PointToClient(Cursor.Position));
        }

        // ---------------- 检索 ----------------

        void PickFolder()
        {
            FolderBrowserDialog d = new FolderBrowserDialog();
            d.Description = "选择要检索的目录（含子目录）";
            if (d.ShowDialog() == DialogResult.OK)
            {
                scopePath = d.SelectedPath;
                lblScope.Text = "范围：" + scopePath;
            }
        }

        void StartScan()
        {
            if (scanning) return;
            scanner = new Scanner();
            scanner.SkipSystem = !chkSystem.Checked;
            if (scopePath.Length > 0)
            {
                scanner.Roots.Add(scopePath);
            }
            else
            {
                foreach (DriveInfo di in DriveInfo.GetDrives())
                {
                    try
                    {
                        if (!di.IsReady) continue;
                        if (di.DriveType != DriveType.Fixed && di.DriveType != DriveType.Removable) continue;
                        string root = di.RootDirectory.FullName;
                        if (root.StartsWith("A:") || root.StartsWith("B:")) continue;
                        scanner.Roots.Add(root);
                    }
                    catch { }
                }
            }
            if (scanner.Roots.Count == 0)
            {
                MessageBox.Show("没有可检索的磁盘。", "提示", MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }
            scanning = true;
            btnRescan.Text = "停止";
            btnSearch.Enabled = false;
            bar.Style = ProgressBarStyle.Marquee;
            lblStatus.Text = "正在索引…";
            list.Items.Clear();
            index.Clear();
            shown.Clear();
            pic.Image = null;
            txtInfo.Text = "";
            lblName.Text = "";

            scanThread = new Thread(delegate()
            {
                try { scanner.Run(); }
                catch (Exception ex) { Post(delegate { lblStatus.Text = "索引异常：" + ex.Message; }); }
                Post(delegate { ScanDone(); });
            });
            scanThread.IsBackground = true;
            scanThread.Start();

            StartProgressTimer();
        }

        System.Windows.Forms.Timer progressTimer;

        void StartProgressTimer()
        {
            if (progressTimer == null)
            {
                progressTimer = new System.Windows.Forms.Timer();
                progressTimer.Interval = 300;
                progressTimer.Tick += delegate
                {
                    if (!scanning) { progressTimer.Stop(); return; }
                    Scanner s = scanner;
                    if (s == null) return;
                    lblStatus.Text = string.Format("已索引 {0:N0} 个文件 · {1}", s.Scanned, Shorten(s.Current));
                };
            }
            progressTimer.Start();
        }

        static string Shorten(string p)
        {
            if (p == null) return "";
            if (p.Length <= 52) return p;
            return "…" + p.Substring(p.Length - 50);
        }

        void StopScan()
        {
            if (scanner != null) scanner.Stopped = true;
        }

        void ScanDone()
        {
            scanning = false;
            btnRescan.Text = "重新索引";
            btnSearch.Enabled = true;
            bar.Style = ProgressBarStyle.Continuous;
            bar.Value = 0;
            index = scanner.Items;
            lblStatus.Text = string.Format("索引完成：{0:N0} 个文件", index.Count);
            ApplyFilter(true);
        }

        void Post(Action a)
        {
            try { BeginInvoke(a); }
            catch { }
        }

        int TypeFilter()
        {
            switch (cboType.SelectedIndex)
            {
                case 1: return FType.Image;
                case 2: return FType.Video;
                case 3: return FType.Audio;
                case 4: return FType.Txt;
                case 5: return FType.Doc;
                case 6: return FType.Archive;
                case 7: return FType.Exe;
                case 8: return FType.Install;
                case 9: return FType.Other;
                default: return -1;
            }
        }

        void ApplyFilter(bool announce)
        {
            if (index.Count == 0) return;
            string kw = txtKeyword.Text.Trim().ToLowerInvariant();
            int tf = TypeFilter();
            int sz = cboSize.SelectedIndex;
            int tm = cboTime.SelectedIndex;
            DateTime now = DateTime.Now;
            DateTime cutoff = DateTime.MinValue;
            if (tm == 1) cutoff = now.Date;
            else if (tm == 2) cutoff = now.AddDays(-7);
            else if (tm == 3) cutoff = now.AddDays(-30);
            else if (tm == 4) cutoff = now.AddYears(-1);
            string before = list.SelectedItems.Count > 0 ? SelectedItem().Path : null;

            List<Item> res = new List<Item>();
            foreach (Item it in index)
            {
                if (tf >= 0 && it.Type != tf) continue;
                if (scopePath.Length > 0 && !it.Path.StartsWith(scopePath, StringComparison.OrdinalIgnoreCase)) continue;
                if (cutoff != DateTime.MinValue && it.MTime < cutoff) continue;
                if (sz == 1 && it.Size >= 1048576) continue;
                if (sz == 2 && (it.Size < 1048576 || it.Size > 104857600)) continue;
                if (sz == 3 && it.Size <= 104857600) continue;
                if (sz == 4 && it.Size <= 1073741824) continue;
                if (kw.Length > 0)
                {
                    if (it.Name.ToLowerInvariant().IndexOf(kw) < 0 && it.Path.ToLowerInvariant().IndexOf(kw) < 0) continue;
                }
                res.Add(it);
            }
            Comparison<Item> cmp;
            if (sortCol == 0) cmp = delegate(Item a, Item b) { return string.Compare(a.Name, b.Name, StringComparison.OrdinalIgnoreCase); };
            else if (sortCol == 1) cmp = delegate(Item a, Item b) { return string.Compare(FType.Name(a.Type), FType.Name(b.Type)); };
            else if (sortCol == 2) cmp = delegate(Item a, Item b) { return a.Size.CompareTo(b.Size); };
            else if (sortCol == 4) cmp = delegate(Item a, Item b) { return string.Compare(a.Path, b.Path, StringComparison.OrdinalIgnoreCase); };
            else cmp = delegate(Item a, Item b) { return a.MTime.CompareTo(b.MTime); };
            res.Sort(cmp);
            if (!sortAsc) res.Reverse();

            shown = res;
            list.BeginUpdate();
            list.Items.Clear();
            long total = 0;
            foreach (Item it in res) total += it.Size;
            int n = Math.Min(res.Count, LIMIT);
            for (int i = 0; i < n; i++)
            {
                Item it = res[i];
                ListViewItem lvi = new ListViewItem(it.Name, IconFor(it.Ext, true));
                lvi.SubItems.Add(FType.Name(it.Type));
                lvi.SubItems.Add(FType.SizeText(it.Size));
                lvi.SubItems.Add(it.MTime.ToString("yyyy-MM-dd HH:mm"));
                lvi.SubItems.Add(it.Path);
                lvi.Tag = it;
                list.Items.Add(lvi);
                if (before != null && before == it.Path) lvi.Selected = true;
            }
            list.EndUpdate();
            colSortArrow();

            string msg = string.Format("命中 {0:N0} 个文件 · 合计 {1}", res.Count, FType.SizeText(total));
            if (res.Count > LIMIT) msg += string.Format(" · 列表仅显示前 {0:N0} 条，请细化条件", LIMIT);
            msg += string.Format(" · 索引 {0:N0}", index.Count);
            lblCount.Text = msg;
            if (announce) lblStatus.Text = msg;
        }

        void colSortArrow()
        {
            for (int i = 0; i < list.Columns.Count; i++)
            {
                string t = list.Columns[i].Text.TrimEnd('↑', '↓', ' ');
                list.Columns[i].Text = i == sortCol ? t + (sortAsc ? " ↑" : " ↓") : t;
            }
        }

        int IconFor(string ext, bool small)
        {
            Dictionary<string, int> cache = small ? iconCache : thumbCache;
            ImageList il = small ? iconList : thumbList;
            int idx;
            if (cache.TryGetValue(ext, out idx)) return idx;
            IntPtr h = IntPtr.Zero;
            try
            {
                SHFILEINFO shi = new SHFILEINFO();
                uint flags = SHGFI_ICON | (small ? SHGFI_SMALLICON : SHGFI_LARGEICON) | SHGFI_USEFILEATTRIBUTES;
                string key = ext.Length == 0 ? "noext" : "x." + ext;
                SHGetFileInfo(key, FILE_ATTRIBUTE_NORMAL, ref shi, (uint)Marshal.SizeOf(shi), flags);
                h = shi.hIcon;
                if (h != IntPtr.Zero)
                {
                    Icon ic = Icon.FromHandle(h);
                    il.Images.Add(ic);
                    idx = il.Images.Count - 1;
                    cache[ext] = idx;
                    return idx;
                }
            }
            catch { }
            return 0;
        }

        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        struct SHFILEINFO
        {
            public IntPtr hIcon;
            public int iIcon;
            public uint dwAttributes;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)]
            public string szDisplayName;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 80)]
            public string szTypeName;
        }

        const uint SHGFI_ICON = 0x100, SHGFI_LARGEICON = 0x0, SHGFI_SMALLICON = 0x1, SHGFI_USEFILEATTRIBUTES = 0x10;
        const uint FILE_ATTRIBUTE_NORMAL = 0x80;

        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        static extern IntPtr SHGetFileInfo(string path, uint attrs, ref SHFILEINFO info, uint size, uint flags);

        // ---------------- 预览 ----------------

        Item SelectedItem()
        {
            if (list.SelectedItems.Count == 0) return null;
            return list.SelectedItems[0].Tag as Item;
        }

        void ShowPreview()
        {
            Item it = SelectedItem();
            pic.Image = null;
            if (it == null)
            {
                lblName.Text = "";
                lblMeta.Text = "";
                txtInfo.Text = "";
                return;
            }
            lblName.Text = it.Name;
            string kindText;
            try
            {
                kindText = string.Format("{0}  |  {1}  |  {2:yyyy-MM-dd HH:mm}\r\n{3}",
                    FType.Name(it.Type), FType.SizeText(it.Size), it.MTime, it.Path);
            }
            catch { kindText = it.Path; }
            lblMeta.Text = kindText;

            ThreadPool.QueueUserWorkItem(delegate
            {
                string info = "";
                Image bmp = null;
                try
                {
                    switch (it.Type)
                    {
                        case FType.Image:
                            bmp = LoadThumb(it.Path);
                            info = string.Format("图片文件：{0}\r\n大小 {1}\r\n修改时间 {2}", it.Name, FType.SizeText(it.Size), it.MTime);
                            try
                            {
                                using (FileStream fs = new FileStream(it.Path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                                using (Image img = Image.FromStream(fs, false, false))
                                {
                                    info += string.Format("\r\n像素 {0} × {1}", img.Width, img.Height);
                                }
                            }
                            catch { }
                            break;
                        case FType.Video:
                            info = string.Format("视频文件：{0}\r\n大小 {1}\r\n修改时间 {2}\r\n\r\n电脑版不内置解码器，点「打开文件」用系统播放器播放。", it.Name, FType.SizeText(it.Size), it.MTime);
                            break;
                        case FType.Audio:
                            info = string.Format("音频文件：{0}\r\n大小 {1}\r\n修改时间 {2}\r\n\r\n点「打开文件」用系统播放器播放。", it.Name, FType.SizeText(it.Size), it.MTime);
                            break;
                        case FType.Txt:
                        case FType.Doc:
                            info = DocPreview(it);
                            break;
                        case FType.Archive:
                            info = ZipPreview(it);
                            break;
                        case FType.Exe:
                        case FType.Install:
                            info = PePreview(it);
                            break;
                        default:
                            info = string.Format("文件：{0}\r\n大小 {1}\r\n修改时间 {2}\r\n\r\n该类型无内置预览，可点「打开文件」查看。", it.Name, FType.SizeText(it.Size), it.MTime);
                            break;
                    }
                }
                catch (Exception ex)
                {
                    info = "预览失败：" + ex.Message;
                }
                Image fImg = bmp;
                string fInfo = info;
                Item cur = it;
                Post(delegate
                {
                    Item sel = SelectedItem();
                    if (sel == null || sel.Path != cur.Path) return;
                    if (fImg != null) pic.Image = fImg;
                    txtInfo.Text = fInfo;
                });
            });
        }

        static Image LoadThumb(string path)
        {
            using (FileStream fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
            {
                Image src = Image.FromStream(fs, false, false);
                int max = 420;
                if (src.Width <= max && src.Height <= max) return new Bitmap(src);
                double k = Math.Min((double)max / src.Width, (double)max / src.Height);
                Bitmap bmp = new Bitmap((int)(src.Width * k), (int)(src.Height * k));
                using (Graphics g = Graphics.FromImage(bmp))
                {
                    g.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
                    g.DrawImage(src, 0, 0, bmp.Width, bmp.Height);
                }
                return bmp;
            }
        }

        string DocPreview(Item it)
        {
            if (it.Ext == "zip" || it.Ext == "jar") return ZipPreview(it);
            if (it.Ext == "pdf")
            {
                return string.Format("PDF 文档：{0}\r\n大小 {1}\r\n\r\n点「打开文件」用系统 PDF 阅读器查看内容。", it.Path, FType.SizeText(it.Size));
            }
            bool text = " txt text log md nfo readme json xml csv ini cfg yaml yml js ts py java kt c cpp h css sh bat sql properties gradle srt ass html htm tex".IndexOf(" " + it.Ext + " ") >= 0;
            if (!text)
            {
                return string.Format("{0} 文档\r\n大小 {1}\r\n\r\n可用「打开文件」调用 Office / 默认程序查看。", it.Ext.ToUpperInvariant(), FType.SizeText(it.Size));
            }
            byte[] buf = new byte[(int)Math.Min(it.Size, 128 * 1024)];
            using (FileStream fs = new FileStream(it.Path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
            {
                int n = fs.Read(buf, 0, buf.Length);
                string s = Encoding.UTF8.GetString(buf, 0, n);
                if (s.IndexOf('\uFFFD') >= 0)
                {
                    try { s = Encoding.GetEncoding(936).GetString(buf, 0, n); } catch { }
                }
                if (s.Length > 6000) s = s.Substring(0, 6000) + "\r\n\r\n……（仅显示前 6000 字）";
                return s;
            }
        }

        string ZipPreview(Item it)
        {
            StringBuilder sb = new StringBuilder();
            sb.AppendFormat("压缩包目录（{0}）：\r\n\r\n", it.Path);
            try
            {
                List<ZipEntryInfo> ents = ZipLite.Read(it.Path, 300);
                foreach (ZipEntryInfo e in ents)
                {
                    sb.Append(e.Dir ? "[目录] " : "[文件] ");
                    sb.Append(e.Name);
                    if (!e.Dir) sb.Append("   " + FType.SizeText(e.Size));
                    sb.Append("\r\n");
                }
                sb.AppendFormat("\r\n共 {0} 个条目（最多列 300）", ents.Count);
            }
            catch (Exception ex)
            {
                sb.Append("无法解析该压缩包结构：" + ex.Message + "\r\n（rar / 7z 只支持用默认程序打开）");
            }
            return sb.ToString();
        }

        string PePreview(Item it)
        {
            StringBuilder sb = new StringBuilder();
            sb.AppendFormat("{0}\r\n大小 {1}\r\n修改时间 {2}\r\n", it.Path, FType.SizeText(it.Size), it.MTime);
            try
            {
                FileVersionInfo vi = FileVersionInfo.GetVersionInfo(it.Path);
                if (!string.IsNullOrEmpty(vi.ProductName)) sb.Append("产品名：" + vi.ProductName + "\r\n");
                if (!string.IsNullOrEmpty(vi.CompanyName)) sb.Append("公司：" + vi.CompanyName + "\r\n");
                if (!string.IsNullOrEmpty(vi.FileVersion)) sb.Append("版本：" + vi.FileVersion + "\r\n");
                if (!string.IsNullOrEmpty(vi.FileDescription)) sb.Append("说明：" + vi.FileDescription + "\r\n");
            }
            catch { }
            byte[] head = new byte[4096];
            int n = 0;
            try
            {
                using (FileStream fs = new FileStream(it.Path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite))
                {
                    n = fs.Read(head, 0, head.Length);
                }
            }
            catch { }
            string kind = "未知";
            if (n >= 2 && head[0] == 0x4D && head[1] == 0x5A)
            {
                kind = "Windows PE（MZ 头）";
                if (n > 0x40)
                {
                    int peOff = BitConverter.ToInt32(head, 0x3C);
                    if (peOff > 0 && peOff + 6 < n && head[peOff] == 'P' && head[peOff + 1] == 'E')
                    {
                        int machine = BitConverter.ToUInt16(head, peOff + 4);
                        if (machine == 0x8664) kind += " · x64";
                        else if (machine == 0x14C) kind += " · x86";
                        else if (machine == 0xAA64) kind += " · ARM64";
                    }
                }
            }
            else if (n >= 4 && head[0] == 0x7F && head[1] == 'E' && head[2] == 'L' && head[3] == 'F')
            {
                kind = "ELF（Linux/Android 可执行）";
            }
            else if (n >= 4 && head[0] == 'P' && head[1] == 'K')
            {
                kind = "ZIP 容器（可能是 APK/JAR）";
            }
            sb.Append("\r\n文件头识别：" + kind + "\r\n\r\n十六进制（前 256 字节）：\r\n");
            int limit = Math.Min(n, 256);
            for (int i = 0; i < limit; i += 16)
            {
                sb.Append(i.ToString("X4") + "  ");
                StringBuilder asc = new StringBuilder();
                for (int j = 0; j < 16 && i + j < limit; j++)
                {
                    int v = head[i + j];
                    sb.Append(v.ToString("X2") + " ");
                    asc.Append(v >= 32 && v < 127 ? (char)v : '.');
                }
                sb.Append(" " + asc.ToString() + "\r\n");
            }
            return sb.ToString();
        }

        // ---------------- 操作 ----------------

        void OpenSelected()
        {
            Item it = SelectedItem();
            if (it == null) return;
            try { Process.Start(new ProcessStartInfo(it.Path) { UseShellExecute = true }); }
            catch (Exception ex) { MessageBox.Show("无法打开：" + ex.Message, "提示"); }
        }

        void OpenInExplorer()
        {
            Item it = SelectedItem();
            if (it == null) return;
            try { Process.Start("explorer.exe", "/select,\"" + it.Path + "\""); }
            catch (Exception ex) { MessageBox.Show("无法定位：" + ex.Message, "提示"); }
        }

        void CopyPath()
        {
            Item it = SelectedItem();
            if (it == null) return;
            try
            {
                Clipboard.SetText(it.Path);
                lblStatus.Text = "路径已复制";
            }
            catch { }
        }

        void DeleteSelected(bool permanent)
        {
            List<ListViewItem> sel = new List<ListViewItem>();
            foreach (ListViewItem lvi in list.SelectedItems) sel.Add(lvi);
            if (sel.Count == 0) return;
            string msg = permanent
                ? string.Format("将永久删除 {0} 个文件，删除后无法恢复：\r\n\r\n{1}", sel.Count, sel[0].SubItems[4].Text + (sel.Count > 1 ? "\r\n…" : ""))
                : string.Format("将把 {0} 个文件移到回收站（可恢复）：\r\n\r\n{1}", sel.Count, sel[0].SubItems[4].Text + (sel.Count > 1 ? "\r\n…" : ""));
            DialogResult r = MessageBox.Show(msg, permanent ? "永久删除" : "移到回收站",
                MessageBoxButtons.OKCancel, permanent ? MessageBoxIcon.Warning : MessageBoxIcon.Question);
            if (r != DialogResult.OK) return;

            int okCount = 0, failCount = 0;
            foreach (ListViewItem lvi in sel)
            {
                Item it = lvi.Tag as Item;
                if (it == null) continue;
                try
                {
                    if (permanent)
                    {
                        File.SetAttributes(it.Path, FileAttributes.Normal);
                        File.Delete(it.Path);
                    }
                    else
                    {
                        FileSystem.DeleteFile(it.Path, UIOption.OnlyErrorDialogs, RecycleOption.SendToRecycleBin, UICancelOption.DoNothing);
                    }
                    okCount++;
                    RemoveFromIndex(it.Path);
                    list.Items.Remove(lvi);
                }
                catch (Exception ex)
                {
                    failCount++;
                    if (failCount == 1) MessageBox.Show("删除失败：" + it.Path + "\r\n" + ex.Message, "提示");
                }
            }
            lblStatus.Text = string.Format("已删除 {0} 个，失败 {1} 个", okCount, failCount);
            lblCount.Text = lblStatus.Text;
            pic.Image = null;
            txtInfo.Text = "";
            lblName.Text = "";
        }

        void RemoveFromIndex(string path)
        {
            for (int i = index.Count - 1; i >= 0; i--)
            {
                if (index[i].Path == path) index.RemoveAt(i);
            }
        }
    }

    static class Program
    {
        [STAThread]
        static int Main(string[] args)
        {
            if (args.Length > 0 && args[0] == "--selftest")
            {
                Scanner s = new Scanner();
                s.SkipSystem = true;
                s.Roots.Add(args.Length > 1 ? args[1] : Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments));
                s.Run();
                int img = 0, vid = 0, arc = 0, exe = 0, txt = 0, doc = 0;
                foreach (Item it in s.Items)
                {
                    if (it.Type == FType.Image) img++;
                    else if (it.Type == FType.Video) vid++;
                    else if (it.Type == FType.Archive) arc++;
                    else if (it.Type == FType.Exe) exe++;
                    else if (it.Type == FType.Txt) txt++;
                    else if (it.Type == FType.Doc) doc++;
                }
                string line = "scanned=" + s.Items.Count + " image=" + img + " video=" + vid + " archive=" + arc + " exe=" + exe + " txt=" + txt + " doc=" + doc;
                Console.WriteLine(line);
                System.IO.File.WriteAllText(System.IO.Path.Combine(System.IO.Path.GetTempPath(), "omniscan_selftest.txt"), line);
                return 0;
            }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            string startPath = null;
            if (args.Length > 0 && !args[0].StartsWith("--") && Directory.Exists(args[0])) startPath = args[0];
            Application.Run(new MainForm(startPath));
            return 0;
        }
    }
}
