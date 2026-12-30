package com.omni.filesearch;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements Indexer.Listener, ItemAdapter.OnItemClick {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService filterPool = Executors.newSingleThreadExecutor();

    private ArrayList<FileItem> index = new ArrayList<>();
    private Indexer indexer;
    private volatile boolean indexing;
    private boolean stoppedByUser;

    private ItemAdapter adapter;
    private EditText et;
    private TextView stat, tvRecycle, chipSize, chipTime, chipSort, tvScope;
    private ProgressBar progress;
    private Button btnScan;
    private LinearLayout gate, chipRow;
    private RecyclerView rv;

    private int selType = -1;
    private int selSize = 0;
    private int selTime = 0;
    private int selSort = 0;
    private String scope = null;
    private final List<TextView> chips = new ArrayList<>();

    private static final String[] SIZE_NAMES = {"不限", "小于 1 MB", "1 MB – 100 MB", "大于 100 MB"};
    private static final String[] TIME_NAMES = {"不限", "今天", "最近 7 天", "最近 30 天"};
    private static final String[] SORT_NAMES = {"时间最新", "体积最大", "名称 A→Z"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.addView(buildContent());
        root.addView(buildGate());
        setContentView(root);
        updateRecycleCount();
    }

    // ---------------- UI ----------------

    private View buildContent() {
        LinearLayout col = Ui.column(this);
        col.setBackgroundColor(Ui.BG);

        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 6));
        TextView title = Ui.text(this, "全盘检索", 20, Ui.TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(title);
        Space sp = new Space(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));

        tvRecycle = Ui.text(this, "回收站", 12.5f, Ui.ACCENT);
        tvRecycle.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        tvRecycle.setBackground(Ui.round(Ui.CARD2, 8, this));
        tvRecycle.setOnClickListener(v -> startActivity(new Intent(this, RecycleActivity.class)));
        head.addView(tvRecycle);
        col.addView(head);

        // 搜索输入
        LinearLayout searchRow = Ui.row(this);
        searchRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 2));
        et = new EditText(this);
        et.setHint("输入关键词，如 mp4、IMG_、微信、zip");
        et.setHintTextColor(0xFF5D6875);
        et.setTextColor(Ui.TEXT);
        et.setTextSize(14);
        et.setSingleLine(true);
        et.setBackground(Ui.round(Ui.CARD, 10, this));
        et.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        et.setLayoutParams(new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                ui.removeCallbacks(filterRunnable);
                ui.postDelayed(filterRunnable, 280);
            }
        });
        searchRow.addView(et);

        btnScan = Ui.button(this, "重新索引", false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
        blp.leftMargin = Ui.dp(this, 8);
        btnScan.setLayoutParams(blp);
        btnScan.setOnClickListener(v -> {
            if (indexing) {
                stoppedByUser = true;
                if (indexer != null) indexer.stop();
                stat.setText("已停止索引");
            } else {
                startIndex();
            }
        });
        searchRow.addView(btnScan);
        col.addView(searchRow);

        // 类型筛选
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chipRow = Ui.row(this);
        chipRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 4));
        addChip("全部", -1);
        addChip("图片", FileType.IMAGE);
        addChip("视频", FileType.VIDEO);
        addChip("音频", FileType.AUDIO);
        addChip("TXT文本", FileType.TXT);
        addChip("文档", FileType.DOC);
        addChip("压缩包", FileType.ARCHIVE);
        addChip("APK", FileType.APK);
        addChip("EXE/程序", FileType.PROGRAM);
        addChip("其他", FileType.OTHER);
        hs.addView(chipRow);
        col.addView(hs);

        // 条件行
        HorizontalScrollView hs2 = new HorizontalScrollView(this);
        hs2.setHorizontalScrollBarEnabled(false);
        LinearLayout condRow = Ui.row(this);
        condRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 2));
        chipSize = pill("大小：不限");
        chipSize.setOnClickListener(v -> pickOption("文件大小", SIZE_NAMES, selSize, idx -> {
            selSize = idx;
            chipSize.setText("大小：" + SIZE_NAMES[idx]);
            applyFilter();
        }));
        chipTime = pill("时间：不限");
        chipTime.setOnClickListener(v -> pickOption("修改时间", TIME_NAMES, selTime, idx -> {
            selTime = idx;
            chipTime.setText("时间：" + TIME_NAMES[idx]);
            applyFilter();
        }));
        chipSort = pill("排序：时间最新");
        chipSort.setOnClickListener(v -> pickOption("排序方式", SORT_NAMES, selSort, idx -> {
            selSort = idx;
            chipSort.setText("排序：" + SORT_NAMES[idx]);
            applyFilter();
        }));
        condRow.addView(chipSize);
        condRow.addView(gap(8));
        condRow.addView(chipTime);
        condRow.addView(gap(8));
        condRow.addView(chipSort);
        hs2.addView(condRow);
        col.addView(hs2);

        // 范围行
        LinearLayout scopeRow = Ui.row(this);
        scopeRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 2));
        tvScope = Ui.text(this, "范围：全部存储", 11.5f, Ui.TEXT2);
        tvScope.setSingleLine(true);
        tvScope.setEllipsize(android.text.TextUtils.TruncateAt.START);
        tvScope.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvScope.setOnClickListener(v -> openPicker());
        Button btnPick = Ui.button(this, "选择目录", false);
        btnPick.setTextSize(11.5f);
        btnPick.setOnClickListener(v -> openPicker());
        scopeRow.addView(tvScope);
        scopeRow.addView(btnPick);
        col.addView(scopeRow);

        // 状态 + 进度
        LinearLayout statusRow = Ui.row(this);
        statusRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 4));
        stat = Ui.text(this, "准备就绪", 11.5f, Ui.TEXT2);
        stat.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusRow.addView(stat);
        col.addView(statusRow);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgress(0);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3));
        plp.leftMargin = Ui.dp(this, 16);
        plp.rightMargin = Ui.dp(this, 16);
        progress.setLayoutParams(plp);
        col.addView(progress);

        rv = new RecyclerView(this);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ItemAdapter(this, this);
        rv.setAdapter(adapter);
        rv.setClipToPadding(false);
        rv.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        rv.setLayoutParams(rlp);
        col.addView(rv);

        return col;
    }

    private View buildGate() {
        gate = Ui.column(this);
        gate.setBackgroundColor(Ui.BG);
        gate.setGravity(Gravity.CENTER);
        gate.setPadding(Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32));

        TextView icon = Ui.text(this, "🔍", 46, Ui.TEXT);
        icon.setGravity(Gravity.CENTER);
        TextView t = Ui.text(this, "需要「所有文件访问」权限", 17, Ui.TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 8));
        TextView d = Ui.text(this, "要检索手机里所有图片、视频、安装包、exe、压缩包，需要授予本应用读取全部存储的权限。授权后应用只在你点击检索时扫描本地文件，数据不外传、不联网。", 12.5f, Ui.TEXT2);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, 0, 0, Ui.dp(this, 20));
        Button go = Ui.button(this, "去授权", true);
        go.setOnClickListener(v -> requestAllFiles());
        gate.addView(icon);
        gate.addView(t);
        gate.addView(d);
        gate.addView(go);
        gate.setVisibility(View.GONE);
        return gate;
    }

    private TextView pill(String s) {
        TextView t = Ui.text(this, s, 11.5f, Ui.TEXT);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        t.setBackground(Ui.roundStroke(Ui.CARD, Ui.LINE, 8, this));
        return t;
    }

    private View gap(int dp) {
        Space s = new Space(this);
        s.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, dp), 1));
        return s;
    }

    private void addChip(String label, final int type) {
        TextView t = Ui.text(this, label, 12, Ui.TEXT2);
        t.setPadding(Ui.dp(this, 13), Ui.dp(this, 7), Ui.dp(this, 13), Ui.dp(this, 7));
        t.setBackground(Ui.roundStroke(Ui.CARD, Ui.LINE, 9, this));
        t.setTag(type);
        t.setOnClickListener(v -> {
            selType = type;
            for (TextView c : chips) {
                boolean on = ((Integer) c.getTag()) == type;
                c.setTextColor(on ? 0xFFFFFFFF : Ui.TEXT2);
                c.setBackground(on ? Ui.round(Ui.ACCENT, 9, this) : Ui.roundStroke(Ui.CARD, Ui.LINE, 9, this));
            }
            applyFilter();
        });
        chips.add(t);
        chipRow.addView(t);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) t.getLayoutParams();
        lp.rightMargin = Ui.dp(this, 8);
        t.setLayoutParams(lp);
        if (type == selType) {
            t.setTextColor(0xFFFFFFFF);
            t.setBackground(Ui.round(Ui.ACCENT, 9, this));
        }
    }

    // ---------------- 权限 ----------------

    private boolean hasAllFiles() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAllFiles() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                } catch (Exception e2) {
                    Toast.makeText(this, "请到系统设置 → 应用 → 全盘检索 → 权限 中开启", Toast.LENGTH_LONG).show();
                }
            }
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, 7);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] p, @NonNull int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (hasAllFiles() && index.isEmpty()) startIndex();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateRecycleCount();
        if (hasAllFiles()) {
            gate.setVisibility(View.GONE);
            if (index.isEmpty() && !indexing) startIndex();
        } else {
            gate.setVisibility(View.VISIBLE);
            progress.setVisibility(View.GONE);
            stat.setText("等待授权");
        }
    }

    // ---------------- 索引 ----------------

    private void startIndex() {
        if (indexing) return;
        indexing = true;
        stoppedByUser = false;
        index.clear();
        adapter.submit(new ArrayList<>());
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        stat.setText("正在扫描存储…");
        btnScan.setText("停止");
        indexer = new Indexer(this);
        indexer.start();
    }

    @Override
    public void onProgress(int scanned, int hits, String current) {
        ui.post(() -> {
            stat.setText(String.format(Locale.US, "扫描中：已看 %,d 个文件，收集 %,d", scanned, hits));
        });
    }

    @Override
    public void onDone(int scanned) {
        ui.post(() -> {
            indexing = false;
            progress.setVisibility(View.GONE);
            btnScan.setText("重新索引");
            if (indexer != null) {
                index = new ArrayList<>(indexer.items);
            }
            if (stoppedByUser) {
                stat.setText(stopMsg(scanned));
            }
            applyFilter();
        });
    }

    private String stopMsg(int scanned) {
        return String.format(Locale.US, "已停止，当前 %,d 个文件可检索", scanned);
    }

    // ---------------- 筛选 ----------------

    private final Runnable filterRunnable = this::applyFilter;

    private void applyFilter() {
        if (index.isEmpty()) {
            adapter.submit(new ArrayList<>());
            if (!indexing) stat.setText("还没有索引结果，点右上角「重新索引」");
            return;
        }
        final ArrayList<FileItem> snapshot;
        synchronized (index) {
            snapshot = new ArrayList<>(index);
        }
        final String kw = et.getText().toString().trim().toLowerCase(Locale.US);
        final int type = selType, size = selSize, time = selTime, sort = selSort;
        final String scopePath = scope;
        filterPool.execute(() -> {
            List<FileItem> out = new ArrayList<>();
            long now = System.currentTimeMillis();
            long cutoff = 0;
            if (time == 1) {
                java.util.Calendar c = java.util.Calendar.getInstance();
                c.set(java.util.Calendar.HOUR_OF_DAY, 0);
                c.set(java.util.Calendar.MINUTE, 0);
                c.set(java.util.Calendar.SECOND, 0);
                cutoff = c.getTimeInMillis();
            } else if (time == 2) {
                cutoff = now - 7L * 86400000L;
            } else if (time == 3) {
                cutoff = now - 30L * 86400000L;
            }
            for (FileItem it : snapshot) {
                if (type >= 0 && it.type != type) continue;
                if (scopePath != null && !it.path.startsWith(scopePath)) continue;
                if (cutoff > 0 && it.mtime < cutoff) continue;
                if (size == 1 && it.size >= 1048576L) continue;
                if (size == 2 && (it.size < 1048576L || it.size > 104857600L)) continue;
                if (size == 3 && it.size <= 104857600L) continue;
                if (!kw.isEmpty()) {
                    String n = it.name.toLowerCase(Locale.US);
                    if (!n.contains(kw) && !it.path.toLowerCase(Locale.US).contains(kw)) continue;
                }
                out.add(it);
            }
            if (sort == 0) Collections.sort(out, (a, b) -> Long.compare(b.mtime, a.mtime));
            else if (sort == 1) Collections.sort(out, (a, b) -> Long.compare(b.size, a.size));
            else Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
            final List<FileItem> res = out;
            ui.post(() -> {
                adapter.submit(res);
                long total = 0;
                for (FileItem i : res) total += i.size;
                stat.setText(String.format(Locale.US, "命中 %,d 个文件 · 合计 %s · 索引 %,d",
                        res.size(), FileType.size(total), snapshot.size()));
            });
        });
    }

    private void updateRecycleCount() {
        new Thread(() -> {
            int n = 0;
            try { n = RecycleBin.count(); } catch (Throwable ignored) { }
            final int fn = n;
            ui.post(() -> tvRecycle.setText("回收站 " + fn));
        }).start();
    }

    private void openPicker() {
        FolderPicker p = new FolderPicker(this, scope, path -> {
            scope = path;
            tvScope.setText("范围：" + path);
            applyFilter();
        });
        p.show();
    }

    private void pickOption(String title, String[] names, int cur, java.util.function.IntConsumer cb) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(names, cur, (d, which) -> {
                    cb.accept(which);
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------- 列表交互 ----------------

    @Override
    public void onClick(FileItem item) {
        Intent i = new Intent(this, DetailActivity.class);
        i.putExtra("path", item.path);
        startActivity(i);
    }

    @Override
    public void onLongClick(FileItem item) {
        String[] acts = {"查看内容与详情", "移到回收站（可恢复）", "永久删除", "复制完整路径", "用其他应用打开"};
        new AlertDialog.Builder(this)
                .setTitle(item.name)
                .setItems(acts, (d, which) -> {
                    switch (which) {
                        case 0:
                            onClick(item);
                            break;
                        case 1:
                            doMoveToBin(item);
                            break;
                        case 2:
                            confirmPurge(item);
                            break;
                        case 3:
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("path", item.path));
                            Toast.makeText(this, "路径已复制", Toast.LENGTH_SHORT).show();
                            break;
                        case 4:
                            OpenUtil.open(this, new File(item.path));
                            break;
                    }
                })
                .show();
    }

    private void doMoveToBin(FileItem item) {
        Toast.makeText(this, "正在移入回收站…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String err = null;
            try {
                RecycleBin.moveToBin(new File(item.path));
                MediaScan.delete(this, item.path);
            } catch (Throwable t) {
                err = t.getMessage();
            }
            final String e = err;
            ui.post(() -> {
                if (e == null) {
                    synchronized (index) {
                        index.remove(item);
                    }
                    applyFilter();
                    updateRecycleCount();
                    Toast.makeText(this, "已移入回收站，可在回收站恢复", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "移动失败：" + e, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void confirmPurge(FileItem item) {
        new AlertDialog.Builder(this)
                .setTitle("永久删除")
                .setMessage("将彻底删除：\n" + item.path + "\n\n此操作不可恢复。")
                .setPositiveButton("永久删除", (d, w) -> new Thread(() -> {
                    File f = new File(item.path);
                    final boolean ok = f.delete();
                    if (ok) MediaScan.delete(this, item.path);
                    ui.post(() -> {
                        if (ok) {
                            synchronized (index) {
                                index.remove(item);
                            }
                            applyFilter();
                            Toast.makeText(this, "已永久删除", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "删除失败，可能没有写入权限", Toast.LENGTH_LONG).show();
                        }
                    });
                }).start())
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (!hasAllFiles()) {
            super.onBackPressed();
            return;
        }
        super.onBackPressed();
    }
}
