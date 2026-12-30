package com.omni.filesearch;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;
import java.util.Locale;

/** 回收站：恢复 / 永久删除 / 清空 */
public class RecycleActivity extends AppCompatActivity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private TextView summary;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.column(this);
        col.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 24));
        sv.addView(col);

        LinearLayout top = Ui.row(this);
        TextView back = Ui.text(this, "← 返回检索列表", 12.5f, Ui.ACCENT);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        Space sp = new Space(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView empty = Ui.text(this, "清空回收站", 12.5f, Ui.RED);
        empty.setOnClickListener(v -> confirmEmpty());
        top.addView(empty);
        col.addView(top);

        TextView title = Ui.text(this, "回收站", 20, Ui.TEXT);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        col.addView(title);

        summary = Ui.text(this, "读取中…", 11.5f, Ui.TEXT2);
        summary.setPadding(0, 0, 0, Ui.dp(this, 10));
        col.addView(summary);

        list = Ui.column(this);
        col.addView(list);

        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        new Thread(() -> {
            final List<RecycleBin.Record> recs = RecycleBin.list();
            long total = 0;
            for (RecycleBin.Record r : recs) total += r.size;
            final long tt = total;
            ui.post(() -> {
                summary.setText(String.format(Locale.US, "共 %d 个文件 · 占用 %s · 位置 %s",
                        recs.size(), FileType.size(tt), RecycleBin.root().getAbsolutePath()));
                list.removeAllViews();
                if (recs.isEmpty()) {
                    TextView t = Ui.text(this, "回收站是空的。\n\n检索结果里长按或进入详情，可以把文件先移到回收站，\n随时在这里恢复，确认没用再彻底清空。", 12.5f, Ui.TEXT2);
                    t.setGravity(Gravity.CENTER);
                    t.setPadding(0, Ui.dp(this, 40), 0, 0);
                    list.addView(t);
                    return;
                }
                for (RecycleBin.Record r : recs) list.addView(rowOf(r));
            });
        }).start();
    }

    private View rowOf(RecycleBin.Record r) {
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.round(Ui.CARD, 12, this));
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        card.setLayoutParams(lp);

        TextView name = Ui.text(this, r.name, 14, Ui.TEXT);
        name.setTypeface(null, Typeface.BOLD);
        card.addView(name);

        TextView meta = Ui.text(this, FileType.size(r.size) + " · 删除于 " + FileType.time(r.deletedAt), 11, Ui.TEXT2);
        meta.setPadding(0, Ui.dp(this, 3), 0, 0);
        card.addView(meta);

        TextView orig = Ui.text(this, "原位置：" + r.origPath, 10.5f, 0xFF6B7684);
        orig.setSingleLine(false);
        orig.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 6));
        card.addView(orig);

        LinearLayout bar = Ui.row(this);
        Button restore = Ui.button(this, "恢复原位置", false);
        restore.setTextColor(Ui.GREEN);
        restore.setOnClickListener(v -> doRestore(r));
        Button purge = Ui.button(this, "永久删除", false);
        purge.setTextColor(Ui.RED);
        purge.setOnClickListener(v -> doPurge(r));
        bar.addView(restore, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Space sp = new Space(this);
        bar.addView(sp, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        bar.addView(purge, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(bar);
        return card;
    }

    private void doRestore(RecycleBin.Record r) {
        new Thread(() -> {
            final boolean ok = RecycleBin.restore(r);
            ui.post(() -> {
                Toast.makeText(this, ok ? "已恢复到原位置" : "恢复失败，原目录可能不可写", Toast.LENGTH_SHORT).show();
                reload();
            });
        }).start();
    }

    private void doPurge(RecycleBin.Record r) {
        new AlertDialog.Builder(this)
                .setTitle("彻底删除")
                .setMessage("将永久删除：\n" + r.name + "\n\n无法恢复。")
                .setPositiveButton("彻底删除", (d, w) -> new Thread(() -> {
                    final boolean ok = RecycleBin.purge(r);
                    ui.post(() -> {
                        Toast.makeText(this, ok ? "已彻底删除" : "删除失败", Toast.LENGTH_SHORT).show();
                        reload();
                    });
                }).start())
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmEmpty() {
        new AlertDialog.Builder(this)
                .setTitle("清空回收站")
                .setMessage("回收站内所有文件将被永久删除，无法恢复。")
                .setPositiveButton("清空", (d, w) -> new Thread(() -> {
                    for (RecycleBin.Record r : RecycleBin.list()) RecycleBin.purge(r);
                    ui.post(() -> {
                        Toast.makeText(this, "回收站已清空", Toast.LENGTH_SHORT).show();
                        reload();
                    });
                }).start())
                .setNegativeButton("取消", null)
                .show();
    }
}
