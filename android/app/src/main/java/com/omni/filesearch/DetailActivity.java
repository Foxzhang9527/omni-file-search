package com.omni.filesearch;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.VideoView;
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
    private VideoView videoView;
    private MediaPlayer player;
    private SeekBar audioBar;
    private TextView audioTime;
    private Button audioToggle;
    private int audioTotal;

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
        if (type == FileType.VIDEO) {
            ui.post(this::previewVideoInline);
            return;
        }
        if (type == FileType.AUDIO) {
            ui.post(this::previewAudioInline);
            return;
        }
        new Thread(() -> {
            View v = null;
            try {
                switch (type) {
                    case FileType.IMAGE:
                        v = previewImage();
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

    /** 视频：应用内直接播放（系统解码器），下方补分辨率与时长 */
    private void previewVideoInline() {
        LinearLayout wrap = Ui.column(this);
        videoView = new VideoView(this);
        videoView.setBackgroundColor(0xFF000000);
        videoView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 210)));
        MediaController mc = new MediaController(this);
        videoView.setMediaController(mc);
        mc.setAnchorView(videoView);
        wrap.addView(videoView);
        final TextView note = Ui.text(this, "正在加载视频…", 11, Ui.TEXT2);
        note.setPadding(0, Ui.dp(this, 6), 0, 0);
        wrap.addView(note);
        wrap.addView(Ui.text(this, "点画面上的控件可暂停、拖动进度、全屏；若系统无该格式解码器，请用下方「用其他应用打开」。", 10.5f, Ui.TEXT2));
        videoView.setOnPreparedListener(mp -> {
            int w = mp.getVideoWidth(), h = mp.getVideoHeight();
            String res = (w > 0 && h > 0) ? w + " × " + h + " · " : "";
            note.setText("内嵌播放中 · " + res + "时长 " + fmt(mp.getDuration()));
            videoView.start();
        });
        videoView.setOnErrorListener((mp, what, extra) -> {
            videoView.setVisibility(View.GONE);
            note.setText("系统播放器无法解码该格式（如 RMVB、部分 MKV），请用下方「用其他应用打开」。");
            return true;
        });
        videoView.setVideoPath(item.path);
        previewBox.removeAllViews();
        previewBox.addView(wrap);
    }

    /** 音频：应用内直接播放，带进度条与播放/暂停 */
    private void previewAudioInline() {
        LinearLayout wrap = Ui.column(this);
        audioTime = Ui.text(this, "00:00 / --:--", 11.5f, Ui.TEXT2);
        wrap.addView(audioTime);
        audioBar = new SeekBar(this);
        audioBar.setMax(1000);
        audioBar.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        wrap.addView(audioBar);
        audioToggle = Ui.button(this, "⏸ 暂停", true);
        wrap.addView(audioToggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(Ui.text(this, "支持 mp3 / m4a / aac / wav / ogg / flac 等系统可解码格式。", 10.5f, Ui.TEXT2));

        player = new MediaPlayer();
        try {
            player.setDataSource(item.path);
            player.setOnPreparedListener(mp -> {
                audioTotal = mp.getDuration();
                audioBar.setMax(audioTotal > 0 ? audioTotal : 1);
                audioTime.setText("00:00 / " + fmt(audioTotal));
                mp.start();
                tickAudio();
            });
            player.setOnCompletionListener(mp -> {
                audioToggle.setText("▶ 播放");
                audioBar.setProgress(0);
                audioTime.setText("00:00 / " + fmt(audioTotal));
            });
            player.setOnErrorListener((mp, what, extra) -> {
                audioTime.setText("当前格式无法播放，请用下方「用其他应用打开」。");
                return true;
            });
            player.prepareAsync();
        } catch (Throwable t) {
            audioTime.setText("无法加载音频：" + t.getMessage());
        }
        audioToggle.setOnClickListener(v -> {
            if (player == null) return;
            try {
                if (player.isPlaying()) {
                    player.pause();
                    audioToggle.setText("▶ 播放");
                } else {
                    player.start();
                    audioToggle.setText("⏸ 暂停");
                    tickAudio();
                }
            } catch (Throwable ignored) {
            }
        });
        audioBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && player != null) {
                    try {
                        player.seekTo(p);
                        audioTime.setText(fmt(p) + " / " + fmt(audioTotal));
                    } catch (Throwable ignored) {
                    }
                }
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        previewBox.removeAllViews();
        previewBox.addView(wrap);
    }

    private void tickAudio() {
        ui.postDelayed(() -> {
            if (player == null || audioBar == null) return;
            try {
                if (player.isPlaying()) {
                    int p = player.getCurrentPosition();
                    audioBar.setProgress(p);
                    audioTime.setText(fmt(p) + " / " + fmt(audioTotal));
                }
            } catch (Throwable ignored) {
            }
            if (player != null) tickAudio();
        }, 400);
    }

    private static String fmt(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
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

    @Override
    protected void onPause() {
        super.onPause();
        try {
            if (videoView != null && videoView.isPlaying()) videoView.pause();
        } catch (Throwable ignored) {
        }
        try {
            if (player != null && player.isPlaying()) {
                player.pause();
                if (audioToggle != null) audioToggle.setText("▶ 播放");
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        try {
            if (videoView != null) videoView.stopPlayback();
        } catch (Throwable ignored) {
        }
        try {
            if (player != null) {
                player.release();
                player = null;
            }
        } catch (Throwable ignored) {
        }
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
