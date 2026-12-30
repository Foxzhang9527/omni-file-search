package com.omni.filesearch;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 文件详情 + 内容预览 + 删除 */
public class DetailActivity extends AppCompatActivity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private File file;
    private FileItem item;
    private LinearLayout previewBox;
    private TextView pathView;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String path = getIntent().getStringExtra("path");
        if (path == null) {
            finish();
            return;
        }
        file = new File(path);
        String name = file.getName();
        item = new FileItem(name, path, file.length(), file.lastModified(),
                FileType.typeOf(name), FileType.extOf(name));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.column(this);
        col.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 24));
        sv.addView(col);

        // 顶部返回
        LinearLayout topBar = Ui.row(this);
        TextView back = Ui.text(this, "← 返回检索列表", 12.5f, Ui.ACCENT);
        back.setOnClickListener(v -> finish());
        topBar.addView(back);
        col.addView(topBar);

        // 类型徽标 + 名称
        LinearLayout titleRow = Ui.row(this);
        titleRow.setPadding(0, Ui.dp(this, 12), 0, 0);
        TextView tag = Ui.text(this, FileType.tag(item.type), 11, 0xFFFFFFFF);
        tag.setTypeface(null, Typeface.BOLD);
        tag.setGravity(Gravity.CENTER);
        tag.setBackground(Ui.round(FileType.color(item.type), 8, this));
        tag.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        titleRow.addView(tag);
        TextView typeName = Ui.text(this, "  " + FileType.label(item.type), 12, Ui.TEXT2);
        titleRow.addView(typeName);
        col.addView(titleRow);

        TextView nameView = Ui.text(this, name, 17, Ui.TEXT);
        nameView.setTypeface(null, Typeface.BOLD);
        nameView.setTextIsSelectable(true);
        nameView.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        col.addView(nameView);

        // 信息卡
        LinearLayout info = Ui.column(this);
        info.setBackground(Ui.round(Ui.CARD, 12, this));
        info.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        info.addView(infoLine("存放位置", path));
        info.addView(infoLine("大小", FileType.size(item.size)));
        info.addView(infoLine("修改时间", FileType.time(item.mtime)));
        info.addView(infoLine("扩展名", item.ext.isEmpty() ? "无" : "." + item.ext));
        info.addView(infoLine("可读/可写", (file.canRead() ? "可读" : "不可读") + " / " + (file.canWrite() ? "可写" : "不可写")));
        col.addView(info);

        // 预览区
        previewBox = Ui.column(this);
        previewBox.setBackground(Ui.round(Ui.CARD, 12, this));
        previewBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(this, 12);
        col.addView(previewBox, plp);
        previewBox.addView(Ui.text(this, "正在读取内容…", 12, Ui.TEXT2));

        // 操作按钮
        LinearLayout btnRow = Ui.row(this);
        btnRow.setPadding(0, Ui.dp(this, 16), 0, 0);
        Button open = Ui.button(this, "用其他应用打开", false);
        open.setOnClickListener(v -> OpenUtil.open(this, file));
        btnRow.addView(open, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnRow.addView(spacer(8));
        Button copy = Ui.button(this, "复制路径", false);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("path", item.path));
            Toast.makeText(this, "路径已复制", Toast.LENGTH_SHORT).show();
        });
        btnRow.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(btnRow);

        LinearLayout delRow = Ui.row(this);
        delRow.setPadding(0, Ui.dp(this, 10), 0, 0);
        Button bin = Ui.button(this, "移到回收站（可恢复）", false);
        bin.setTextColor(0xFFFFD166);
        bin.setOnClickListener(v -> moveToBin());
        delRow.addView(bin, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        delRow.addView(spacer(8));
        Button purge = Ui.button(this, "永久删除", false);
        purge.setTextColor(Ui.RED);
        purge.setOnClickListener(v -> confirmPurge());
        delRow.addView(purge, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(delRow);

        setContentView(sv);
        loadPreview();
    }

    private View spacer(int dp) {
        Space s = new Space(this);
        s.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, dp), 1));
        return s;
    }

    private View infoLine(String k, String v) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        TextView kk = Ui.text(this, k, 11.5f, Ui.TEXT2);
        kk.setMinWidth(Ui.dp(this, 62));
        TextView vv = Ui.text(this, v, 11.5f, Ui.TEXT);
        vv.setTextIsSelectable(true);
        vv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(kk);
        r.addView(vv);
        return r;
    }

    // ---------------- 预览 ----------------

    private void loadPreview() {
        final int type = item.type;
        new Thread(() -> {
            View v = null;
            try {
                switch (type) {
                    case FileType.IMAGE:
                        v = previewImage();
                        break;
                    case FileType.VIDEO:
                        v = previewVideo();
                        break;
                    case FileType.AUDIO:
                        v = simpleNote("音频文件，点下方「用其他应用打开」即可播放。");
                        break;
                    case FileType.TXT:
                        v = previewText();
                        break;
                    case FileType.DOC:
                        v = FileType.isText(item.ext) ? previewText() : (isZip(item.ext) ? previewZip() : simpleNote("文档（" + item.ext + "），可用其他应用打开查看。"));
                        break;
                    case FileType.ARCHIVE:
                    case FileType.APK:
                        v = previewZip();
                        break;
                    case FileType.PROGRAM:
                        v = previewBinary();
                        break;
                    default:
                        v = previewBinary();
                        break;
                }
            } catch (Throwable t) {
                v = simpleNote("预览失败：" + t.getMessage());
            }
            final View fv = v;
            ui.post(() -> {
                previewBox.removeAllViews();
                if (fv != null) previewBox.addView(fv);
            });
        }).start();
    }

    private boolean isZip(String ext) {
        return ext.equals("zip") || ext.equals("apk") || ext.equals("jar") || ext.equals("xapk") || ext.equals("docx") || ext.equals("xlsx") || ext.equals("pptx") || ext.equals("epub");
    }

    private View previewImage() {
        Bitmap bmp = ThumbLoader.decode(item.path, 1400);
        if (bmp == null) return simpleNote("无法解码该图片（可能是 HEIC 等格式或文件损坏）。");
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int maxH = Ui.dp(this, 420);
        iv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        LinearLayout wrap = Ui.column(this);
        wrap.addView(iv);
        wrap.addView(Ui.text(this, bmp.getWidth() + " × " + bmp.getHeight() + " 像素", 11, Ui.TEXT2));
        return wrap;
    }

    private View previewVideo() {
        LinearLayout wrap = Ui.column(this);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(item.path);
            Bitmap frame = r.getFrameAtTime(0);
            String dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (frame != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(frame);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 260)));
                wrap.addView(iv);
            }
            StringBuilder sb = new StringBuilder();
            if (w != null && h != null) sb.append(w).append(" × ").append(h).append("  ·  ");
            if (dur != null) {
                long s = Long.parseLong(dur) / 1000;
                sb.append(String.format(Locale.US, "时长 %d:%02d", s / 60, s % 60));
            }
            wrap.addView(Ui.text(this, sb.length() == 0 ? "视频首帧" : sb.toString(), 11, Ui.TEXT2));
        } catch (Throwable t) {
            wrap.addView(Ui.text(this, "无法读取视频首帧（格式可能不受系统支持）", 11, Ui.TEXT2));
        } finally {
            try {
                r.release();
            } catch (Throwable ignored) {
            }
        }
        return wrap;
    }

    private View previewText() {
        String content;
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(file.length(), 200 * 1024)];
            int n = in.read(buf);
            content = n <= 0 ? "" : new String(buf, 0, n, "UTF-8");
        } catch (Exception e) {
            return simpleNote("读取失败：" + e.getMessage());
        }
        if (content.length() > 4000) content = content.substring(0, 4000) + "\n\n……（仅显示前 4000 字）";
        TextView t = new TextView(this);
        t.setText(content);
        t.setTextSize(11);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        return t;
    }

    private View previewZip() {
        LinearLayout wrap = Ui.column(this);
        if (item.type == FileType.APK) {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageArchiveInfo(item.path, 0);
            if (pi != null) {
                wrap.addView(Ui.text(this, "包名：" + pi.packageName, 11.5f, Ui.TEXT));
                wrap.addView(Ui.text(this, "版本：" + pi.versionName + "（" + pi.versionCode + "）", 11.5f, Ui.TEXT));
            }
        }
        wrap.addView(Ui.text(this, "包内文件（最多列 200 个）：", 11.5f, Ui.TEXT2));
        StringBuilder sb = new StringBuilder();
        int count = 0, total = 0;
        try (ZipFile zf = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                total++;
                if (count < 200) {
                    sb.append(e.isDirectory() ? "📁 " : "   ").append(e.getName());
                    if (!e.isDirectory()) sb.append("   (").append(FileType.size(e.getSize())).append(")");
                    sb.append("\n");
                    count++;
                }
            }
        } catch (Throwable t) {
            wrap.addView(Ui.text(this, "无法解析压缩包结构：" + t.getMessage() + "\n（rar / 7z 等格式只支持用其他应用打开）", 11.5f, Ui.TEXT2));
            return wrap;
        }
        TextView t = new TextView(this);
        t.setText(sb.toString());
        t.setTextSize(10.5f);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        wrap.addView(t);
        wrap.addView(Ui.text(this, "共 " + total + " 个条目", 11, Ui.TEXT2));
        return wrap;
    }

    private View previewBinary() {
        StringBuilder sb = new StringBuilder();
        byte[] head = new byte[256];
        int n;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            n = raf.read(head);
        } catch (Exception e) {
            return simpleNote("读取失败：" + e.getMessage());
        }
        String kind = "未知格式";
        if (n >= 2 && head[0] == 'M' && head[1] == 'Z') {
            kind = "Windows 可执行文件（PE，MZ 头）";
        } else if (n >= 4 && head[0] == 0x7F && head[1] == 'E' && head[2] == 'L' && head[3] == 'F') {
            kind = "Linux/Android 可执行文件（ELF 头）";
        } else if (n >= 4 && head[0] == 'P' && head[1] == 'K') {
            kind = "ZIP 容器";
        }
        sb.append("文件头识别：").append(kind).append("\n\n");
        for (int i = 0; i < Math.min(n, 128); i += 16) {
            sb.append(String.format(Locale.US, "%04X  ", i));
            StringBuilder asc = new StringBuilder();
            for (int j = 0; j < 16 && i + j < n; j++) {
                int v = head[i + j] & 0xFF;
                sb.append(String.format(Locale.US, "%02X ", v));
                asc.append(v >= 32 && v < 127 ? (char) v : '.');
            }
            sb.append(" ").append(asc).append("\n");
        }
        TextView t = new TextView(this);
        t.setText(sb.toString());
        t.setTextSize(10);
        t.setTextColor(Ui.TEXT);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        LinearLayout wrap = Ui.column(this);
        wrap.addView(t);
        return wrap;
    }

    private View simpleNote(String s) {
        TextView t = Ui.text(this, s, 12, Ui.TEXT2);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        return t;
    }

    // ---------------- 删除 ----------------

    private void moveToBin() {
        new Thread(() -> {
            String err = null;
            try {
                RecycleBin.moveToBin(file);
                MediaScan.delete(this, item.path);
            } catch (Throwable t) {
                err = t.getMessage();
            }
            final String e = err;
            ui.post(() -> {
                if (e == null) {
                    Toast.makeText(this, "已移入回收站", Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    Toast.makeText(this, "移动失败：" + e, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void confirmPurge() {
        new AlertDialog.Builder(this)
                .setTitle("永久删除")
                .setMessage("将彻底删除该文件，无法恢复：\n\n" + item.path)
                .setPositiveButton("永久删除", (d, w) -> new Thread(() -> {
                    final boolean ok = file.delete();
                    if (ok) MediaScan.delete(this, item.path);
                    ui.post(() -> {
                        if (ok) {
                            Toast.makeText(this, "已永久删除", Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Toast.makeText(this, "删除失败，可能没有写入权限", Toast.LENGTH_LONG).show();
                        }
                    });
                }).start())
                .setNegativeButton("取消", null)
                .show();
    }
}
