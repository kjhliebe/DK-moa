package com.dk.moa;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 비동기 이미지 로더 (메모리 LRU + 내부 저장소 파일 캐시). */
public class ImageLoader {
    private static ImageLoader inst;
    private final LruCache<String, Bitmap> cache;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());

    public static synchronized ImageLoader get() {
        if (inst == null) inst = new ImageLoader();
        return inst;
    }

    private ImageLoader() {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 6);
        cache = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    public void clearMemory() {
        cache.evictAll();
    }

    public void load(final ImageView iv, String localName, String remoteUrl, int reqW, int reqH) {
        load(iv, localName, remoteUrl, reqW, reqH, ImageView.ScaleType.CENTER_CROP);
    }

    public void load(final ImageView iv, String localName, String remoteUrl, int reqW, int reqH,
                     final ImageView.ScaleType loadedScale) {
        final Context app = iv.getContext().getApplicationContext();
        boolean hasLocal = localName != null && !localName.isEmpty();
        boolean hasRemote = remoteUrl != null && !remoteUrl.isEmpty();
        if (!hasLocal && !hasRemote) return;

        final String key = (hasLocal ? "f:" + localName : "u:" + remoteUrl) + ":" + reqW + "x" + reqH;
        iv.setTag(key);
        Bitmap cached = cache.get(key);
        if (cached != null && !cached.isRecycled()) {
            iv.setPadding(0, 0, 0, 0);
            iv.setImageTintList(null);
            iv.setScaleType(loadedScale);
            iv.setImageBitmap(cached);
            return;
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setImageResource(R.drawable.ic_image);
        int faint = app.getColor(R.color.text_faint);
        iv.setImageTintList(ColorStateList.valueOf(faint));
        int pad = Math.min(iv.getWidth(), iv.getHeight());
        int p = pad > 0 ? (int) (pad * 0.28f) : 36;
        iv.setPadding(p, p, p, p);

        final String localFinal = localName;
        final String remoteFinal = remoteUrl;
        pool.execute(new Runnable() {
            @Override
            public void run() {
                File f = null;
                if (localFinal != null && !localFinal.isEmpty()) {
                    File lf = ImageStore.file(app, localFinal);
                    if (lf.exists() && lf.length() > 0) f = lf;
                }
                if (f == null && remoteFinal != null && !remoteFinal.isEmpty()) {
                    File cachedFile = ImageStore.findRemoteCache(app, remoteFinal);
                    if (cachedFile == null) {
                        String name = ImageStore.ensureRemote(app, remoteFinal);
                        if (name != null) cachedFile = ImageStore.file(app, name);
                    }
                    f = cachedFile;
                }
                final Bitmap bm = f != null ? ImageStore.decode(f, reqW, reqH) : null;
                if (bm == null) return;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        Object tag = iv.getTag();
                        if (key.equals(tag)) {
                            cache.put(key, bm);
                            iv.setPadding(0, 0, 0, 0);
                            iv.setImageTintList(null);
                            iv.setScaleType(loadedScale);
                            iv.setImageBitmap(bm);
                        }
                    }
                });
            }
        });
    }
}
