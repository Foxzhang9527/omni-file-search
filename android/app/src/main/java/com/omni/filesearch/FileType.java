package com.omni.filesearch;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** 文件类型判定与展示信息 */
public class FileType {
    public static final int OTHER = 0;
    public static final int IMAGE = 1;
    public static final int VIDEO = 2;
    public static final int AUDIO = 3;
    public static final int DOC = 4;
    public static final int ARCHIVE = 5;
    public static final int APK = 6;
    public static final int PROGRAM = 7;
    public static final int TXT = 8;

    private static final Map<String, Integer> MAP = new HashMap<>();

    private static void put(int type, String... exts) {
        for (String e : exts) MAP.put(e, type);
    }

    static {
        put(IMAGE, "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "avif", "tif", "tiff",
                "svg", "ico", "raw", "dng", "psd");
        put(VIDEO, "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "m4v", "ts", "rmvb", "rm", "mpeg", "mpg");
        put(AUDIO, "mp3", "wav", "flac", "aac", "ogg", "m4a", "wma", "amr", "ape", "opus", "mid", "midi");
        put(TXT, "txt", "text", "log", "md", "readme", "nfo");
        put(DOC, "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "json", "xml", "html",
                "htm", "ini", "cfg", "yaml", "yml", "js", "ts", "py", "java", "kt", "c", "cpp", "h",
                "css", "sh", "bat", "sql", "epub", "mobi", "rtf", "properties", "gradle", "srt", "ass", "tex");
        put(ARCHIVE, "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "tbz", "zst", "lz4", "iso", "jar", "war", "cab");
        put(APK, "apk", "xapk", "apks", "aab");
        put(PROGRAM, "exe", "dll", "sys", "so", "msi", "bin", "elf", "a", "o", "dmg", "pkg", "deb", "rpm", "appimage", "vbs", "cmd", "ps1");
    }

    public static String extOf(String name) {
        int i = name.lastIndexOf('.');
        if (i <= 0 || i == name.length() - 1) return "";
        return name.substring(i + 1).toLowerCase(Locale.US);
    }

    public static int typeOf(String name) {
        Integer t = MAP.get(extOf(name));
        return t == null ? OTHER : t;
    }

    public static String label(int type) {
        switch (type) {
            case IMAGE: return "图片";
            case VIDEO: return "视频";
            case AUDIO: return "音频";
            case DOC: return "文档";
            case ARCHIVE: return "压缩包";
            case APK: return "安装包";
            case PROGRAM: return "程序";
            case TXT: return "TXT文本";
            default: return "其他";
        }
    }

    public static String tag(int type) {
        switch (type) {
            case IMAGE: return "图";
            case VIDEO: return "视";
            case AUDIO: return "音";
            case DOC: return "文";
            case ARCHIVE: return "包";
            case APK: return "APK";
            case PROGRAM: return "EXE";
            case TXT: return "TXT";
            default: return "他";
        }
    }

    /** 标签底色 */
    public static int color(int type) {
        switch (type) {
            case IMAGE: return 0xFF1D7A46;
            case VIDEO: return 0xFF7A3E9D;
            case AUDIO: return 0xFF8A5A1D;
            case DOC: return 0xFF1F5B96;
            case ARCHIVE: return 0xFF7A6B1D;
            case APK: return 0xFF1A6B6B;
            case PROGRAM: return 0xFF8A2E35;
            case TXT: return 0xFF3A6E8A;
            default: return 0xFF3F4753;
        }
    }

    public static boolean isText(String ext) {
        if (ext == null || ext.length() == 0) return false;
        return (" txt text log md nfo readme json xml csv ini cfg yaml yml js ts py java kt c cpp h css sh bat sql properties gradle srt ass html htm tex ").contains(" " + ext + " ");
    }

    public static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    public static String time(long ms) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        return f.format(new java.util.Date(ms));
    }
}
