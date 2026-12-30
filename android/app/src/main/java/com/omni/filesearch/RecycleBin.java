package com.omni.filesearch;

import android.content.Context;
import android.os.Environment;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 回收站：文件移动到应用自有目录，可恢复，也可彻底清空 */
public class RecycleBin {

    public static class Record {
        public String id;
        public String name;
        public String origPath;
        public long size;
        public long deletedAt;
        public File file;
    }

    public static File root() {
        return new File(Environment.getExternalStorageDirectory(), ".filefinder_recycle");
    }

    private static File itemsDir() {
        File f = new File(root(), "items");
        if (!f.exists()) f.mkdirs();
        return f;
    }

    private static File metaDir() {
        File f = new File(root(), "meta");
        if (!f.exists()) f.mkdirs();
        return f;
    }

    public static String newId() {
        return String.format(Locale.US, "%d_%04d", System.currentTimeMillis(), (int) (Math.random() * 9999));
    }

    /** 移动到回收站，返回记录；失败抛异常 */
    public static Record moveToBin(File src) throws IOException {
        if (src == null || !src.exists()) throw new IOException("文件不存在");
        Record r = new Record();
        r.id = newId();
        r.name = src.getName();
        r.origPath = src.getAbsolutePath();
        r.size = src.length();
        r.deletedAt = System.currentTimeMillis();
        File dest = new File(itemsDir(), r.id);
        if (src.getParentFile() != null && !isSameVolume(src, dest)) {
            copy(src, dest);
            if (!src.delete()) throw new IOException("复制成功但原文件删除失败");
        } else if (!src.renameTo(dest)) {
            copy(src, dest);
            if (!src.delete()) throw new IOException("复制成功但原文件删除失败");
        }
        r.file = dest;
        JSONObject o = new JSONObject();
        try {
            o.put("id", r.id);
            o.put("name", r.name);
            o.put("origPath", r.origPath);
            o.put("size", r.size);
            o.put("deletedAt", r.deletedAt);
        } catch (Exception ignored) {
        }
        writeText(new File(metaDir(), r.id + ".json"), o.toString());
        return r;
    }

    private static boolean isSameVolume(File a, File b) {
        String pa = a.getAbsolutePath();
        String pb = b.getAbsolutePath();
        String ra = pa.startsWith("/storage/") ? "/storage/" + pa.split("/")[2] : "/";
        String rb = pb.startsWith("/storage/") ? "/storage/" + pb.split("/")[2] : "/";
        return ra.equals(rb);
    }

    public static void copy(File src, File dest) throws IOException {
        File p = dest.getParentFile();
        if (p != null && !p.exists()) p.mkdirs();
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    public static boolean restore(Record r) {
        if (r == null || r.file == null || !r.file.exists()) return false;
        File target = new File(r.origPath);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        boolean ok;
        if (isSameVolume(r.file, target)) {
            ok = r.file.renameTo(target);
        } else {
            ok = false;
        }
        if (!ok) {
            try {
                copy(r.file, target);
                r.file.delete();
                ok = true;
            } catch (IOException e) {
                return false;
            }
        }
        new File(metaDir(), r.id + ".json").delete();
        return ok;
    }

    public static boolean purge(Record r) {
        if (r == null) return false;
        boolean ok = r.file == null || !r.file.exists() || r.file.delete();
        new File(metaDir(), r.id + ".json").delete();
        return ok;
    }

    public static List<Record> list() {
        List<Record> out = new ArrayList<>();
        File[] fs = metaDir().listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            if (!f.getName().endsWith(".json")) continue;
            try {
                JSONObject o = new JSONObject(readText(f));
                Record r = new Record();
                r.id = o.optString("id");
                r.name = o.optString("name");
                r.origPath = o.optString("origPath");
                r.size = o.optLong("size");
                r.deletedAt = o.optLong("deletedAt");
                r.file = new File(itemsDir(), r.id);
                out.add(r);
            } catch (Exception ignored) {
            }
        }
        out.sort((a, b) -> Long.compare(b.deletedAt, a.deletedAt));
        return out;
    }

    public static int count() {
        File[] fs = metaDir().listFiles();
        return fs == null ? 0 : fs.length;
    }

    private static void writeText(File f, String s) throws IOException {
        try (OutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes("UTF-8"));
        }
    }

    private static String readText(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), 8192)];
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n, "UTF-8");
        }
    }
}
