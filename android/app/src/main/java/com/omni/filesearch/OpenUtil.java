package com.omni.filesearch;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.util.Locale;

/** 用系统“其他应用打开” */
public class OpenUtil {

    public static String mimeOf(String ext) {
        if (ext == null || ext.isEmpty()) return "*/*";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
        if (m != null) return m;
        switch (ext.toLowerCase(Locale.US)) {
            case "mkv":
                return "video/x-matroska";
            case "exe":
                return "application/x-msdownload";
            case "apk":
                return "application/vnd.android.package-archive";
            case "zip":
                return "application/zip";
            case "rar":
                return "application/x-rar-compressed";
            case "7z":
                return "application/x-7z-compressed";
            default:
                return "*/*";
        }
    }

    public static void open(Context c, File f) {
        if (f == null || !f.exists()) {
            Toast.makeText(c, "文件不存在", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(c, "com.omni.filesearch.fileprovider", f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mimeOf(FileType.extOf(f.getName())));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(c, "没有可打开该文件的应用", Toast.LENGTH_SHORT).show();
        }
    }
}
