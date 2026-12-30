package com.omni.filesearch;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 简易目录选择器：从存储根目录逐级进入，选定后返回真实路径 */
public class FolderPicker extends Dialog {

    public interface OnPick {
        void onPick(String path);
    }

    private final Context ctx;
    private final OnPick pick;
    private final List<String> entries = new ArrayList<>();
    private final ArrayAdapter<String> adapter;
    private File current;
    private TextView title;

    public FolderPicker(Context c, String start, OnPick p) {
        super(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        this.ctx = c;
        this.pick = p;
        String s = start;
        if (s == null || s.isEmpty() || !new File(s).exists()) {
            s = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
        }
        this.current = new File(s);
        this.adapter = new ArrayAdapter<String>(c, android.R.layout.simple_list_item_1, entries) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convertView, parent);
                t.setTextColor(Ui.TEXT);
                t.setTextSize(14);
                t.setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 12), Ui.dp(ctx, 16), Ui.dp(ctx, 12));
                return t;
            }
        };
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        android.widget.LinearLayout root = Ui.column(ctx);
        root.setBackground(Ui.round(Ui.CARD, 16, ctx));
        root.setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 12), Ui.dp(ctx, 4), Ui.dp(ctx, 8));

        title = Ui.text(ctx, "", 13, Ui.TEXT2);
        title.setPadding(Ui.dp(ctx, 16), 0, Ui.dp(ctx, 16), Ui.dp(ctx, 8));
        root.addView(title);

        ListView lv = new ListView(ctx);
        lv.setAdapter(adapter);
        lv.setDivider(null);
        lv.setBackgroundColor(Color.TRANSPARENT);
        root.addView(lv, new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 300)));
        lv.setOnItemClickListener((p, v, pos, id) -> {
            String name = entries.get(pos);
            if (name.equals("⬆  上一级")) {
                File parent = current.getParentFile();
                if (parent != null && parent.canRead()) {
                    current = parent;
                    reload();
                }
            } else if (name.startsWith("✅")) {
                pick.onPick(current.getAbsolutePath());
                dismiss();
            } else {
                File next = new File(current, name.substring(0, name.length() - 1));
                if (next.isDirectory() && next.canRead()) {
                    current = next;
                    reload();
                }
            }
        });

        android.widget.LinearLayout bar = Ui.row(ctx);
        bar.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), 0);
        android.widget.Button ok = Ui.button(ctx, "选择当前目录", true);
        ok.setOnClickListener(v -> {
            pick.onPick(current.getAbsolutePath());
            dismiss();
        });
        android.widget.Button cancel = Ui.button(ctx, "取消", false);
        cancel.setOnClickListener(v -> dismiss());
        bar.addView(ok, new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.Space sp = new android.widget.Space(ctx);
        bar.addView(sp, new android.widget.LinearLayout.LayoutParams(Ui.dp(ctx, 8), 1));
        bar.addView(cancel);
        root.addView(bar);

        setContentView(root);
        reload();
    }

    private void reload() {
        title.setText("当前：" + current.getAbsolutePath());
        entries.clear();
        File parent = current.getParentFile();
        if (parent != null && parent.canRead() && current.getAbsolutePath().startsWith("/storage")) {
            entries.add("⬆  上一级");
        }
        entries.add("✅  就搜这个目录（含子目录）");
        File[] fs = current.listFiles();
        List<String> dirs = new ArrayList<>();
        if (fs != null) {
            for (File f : fs) {
                try {
                    if (f.isDirectory() && !f.getName().startsWith(".") && f.canRead()) dirs.add(f.getName() + "/");
                } catch (Throwable ignored) {
                }
            }
        }
        Collections.sort(dirs, String.CASE_INSENSITIVE_ORDER);
        entries.addAll(dirs);
        adapter.notifyDataSetChanged();
    }
}
