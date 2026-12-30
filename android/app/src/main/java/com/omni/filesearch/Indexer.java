package com.omni.filesearch;

import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 全盘索引：遍历手机所有可读存储卷，收集文件元数据 */
public class Indexer {

    public interface Listener {
        void onProgress(int scanned, int hits, String current);

        void onDone(int scanned);
    }

    private static final String[] SKIP = {
            "/Android/data", "/Android/obb", "/.filefinder_recycle", "/lost+found", "/Android/media"
    };

    public final List<FileItem> items = Collections.synchronizedList(new ArrayList<>());
    private final Listener listener;
    private volatile boolean stopped;
    private long lastPost;

    public Indexer(Listener l) {
        this.listener = l;
    }

    public void stop() {
        stopped = true;
    }

    public void start() {
        Thread t = new Thread(this::walk, "indexer");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private void walk() {
        int scanned = 0;
        for (File root : roots()) {
            if (stopped) break;
            scanned = walkDir(root, scanned);
        }
        listener.onDone(scanned);
    }

    private int walkDir(File dir, int scanned) {
        if (stopped || dir == null) return scanned;
        File[] children;
        try {
            children = dir.listFiles();
        } catch (Throwable t) {
            return scanned;
        }
        if (children == null) return scanned;
        for (File f : children) {
            if (stopped) return scanned;
            String p = f.getAbsolutePath();
            if (f.isDirectory()) {
                if (shouldSkip(p)) continue;
                scanned = walkDir(f, scanned);
            } else {
                scanned++;
                String name = f.getName();
                items.add(new FileItem(name, p, f.length(), f.lastModified(),
                        FileType.typeOf(name), FileType.extOf(name)));
                long now = System.currentTimeMillis();
                if (now - lastPost > 250) {
                    lastPost = now;
                    listener.onProgress(scanned, items.size(), p);
                }
            }
        }
        return scanned;
    }

    private boolean shouldSkip(String path) {
        for (String s : SKIP) {
            if (path.contains(s)) return true;
        }
        return false;
    }

    private List<File> roots() {
        List<File> out = new ArrayList<>();
        File primary = Environment.getExternalStorageDirectory();
        if (primary != null && primary.exists()) out.add(primary);
        File storage = new File("/storage");
        File[] vols = storage.listFiles();
        if (vols != null) {
            for (File v : vols) {
                String n = v.getName();
                if (n.equals("emulated") || n.equals("self")) continue;
                if (!v.canRead()) continue;
                boolean dup = false;
                for (File o : out) {
                    try {
                        if (o.getCanonicalPath().equals(v.getCanonicalPath())) dup = true;
                    } catch (Throwable ignored) {
                    }
                }
                if (!dup) out.add(v);
            }
        }
        return out;
    }

    public static String fmtRoots() {
        return String.format(Locale.US, "%d 个存储卷", new Indexer(null).roots().size());
    }
}
