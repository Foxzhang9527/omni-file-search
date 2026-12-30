package com.omni.filesearch;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 列表缩略图加载（仅图片，异步 + 内存缓存） */
public class ThumbLoader {
    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 16)) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    public static void load(final String path, final ImageView iv) {
        Bitmap cached = CACHE.get(path);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setTag(path);
        POOL.execute(() -> {
            Bitmap bmp = decode(path, 120);
            if (bmp != null) CACHE.put(path, bmp);
            final Bitmap fin = bmp;
            UI.post(() -> {
                Object tag = iv.getTag();
                if (tag instanceof String && tag.equals(path) && fin != null) {
                    iv.setImageBitmap(fin);
                }
            });
        });
    }

    public static Bitmap decode(String path, int target) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= target && o.outHeight / (sample * 2) >= target) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, o2);
        } catch (Throwable t) {
            return null;
        }
    }
}
