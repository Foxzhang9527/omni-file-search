package com.omni.filesearch;

import android.content.Context;
import android.media.MediaScannerConnection;

/** 删除/移动后通知媒体库刷新，避免相册里残留空条目 */
public class MediaScan {
    public static void delete(Context c, String path) {
        try {
            MediaScannerConnection.scanFile(c, new String[]{path}, null, null);
        } catch (Throwable ignored) {
        }
    }
}
