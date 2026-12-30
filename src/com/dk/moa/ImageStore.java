package com.dk.moa;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicInteger;

/** 앱 내부 저장소(files/images)에 이미지 파일 캐시를 관리한다. */
public class ImageStore {
    private static final AtomicInteger SEQ = new AtomicInteger(1);

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "images");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context c, String name) {
        return new File(dir(c), name);
    }

    public static String extFromMagic(byte[] b) {
        if (b == null || b.length < 12) return null;
        int b0 = b[0] & 0xFF, b1 = b[1] & 0xFF, b2 = b[2] & 0xFF, b3 = b[3] & 0xFF;
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return "jpg";
        if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return "png";
        if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46) return "gif";
        if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }

    public static String saveBytes(Context c, byte[] data) {
        String ext = extFromMagic(data);
        if (ext == null) return null;
        String name = "img_" + System.currentTimeMillis() + "_" + SEQ.getAndIncrement() + "." + ext;
        File dst = file(c, name);
        File tmp = new File(dir(c), name + ".tmp");
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(tmp);
            fos.write(data);
            fos.flush();
            fos.close();
            fos = null;
            if (!tmp.renameTo(dst)) {
                // rename 실패 시 직접 복사
                FileOutputStream f2 = new FileOutputStream(dst);
                f2.write(data);
                f2.close();
                tmp.delete();
            }
            return name;
        } catch (Exception e) {
            try { if (fos != null) fos.close(); } catch (Exception ignore) {}
            tmp.delete();
            return null;
        }
    }

    /** Bitmap(WebView 프레임 캡처 등)을 로컬 JPG 썸네일로 저장하고 파일명을 반환한다. */
    public static String saveJpeg(Context c, Bitmap bm, int quality) {
        if (bm == null || bm.isRecycled()) return null;
        String name = "img_" + System.currentTimeMillis() + "_" + SEQ.getAndIncrement() + ".jpg";
        File dst = file(c, name);
        File tmp = new File(dir(c), name + ".tmp");
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(tmp);
            bm.compress(Bitmap.CompressFormat.JPEG, quality, fos);
            fos.flush();
            fos.close();
            fos = null;
            if (!tmp.renameTo(dst)) {
                tmp.delete();
                return null;
            }
            return name;
        } catch (Exception e) {
            try { if (fos != null) fos.close(); } catch (Exception ignore) {}
            tmp.delete();
            return null;
        }
    }

    public static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int total = 0, n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) throw new IOException("파일이 너무 커요");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    public static String saveStream(Context c, InputStream in, int maxBytes) {
        try {
            byte[] data = readLimited(in, maxBytes);
            return saveBytes(c, data);
        } catch (Exception e) {
            return null;
        } finally {
            try { in.close(); } catch (Exception ignore) {}
        }
    }

    public static String download(Context c, String url, int maxBytes) {
        try {
            Http.Bytes b = Http.download(url, 9000, maxBytes);
            return saveBytes(c, b.data);
        } catch (Exception e) {
            return null;
        }
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static final String CACHE_PREFIX = "rc_";

    public static File findRemoteCache(Context c, String url) {
        if (url == null || url.isEmpty()) return null;
        String prefix = CACHE_PREFIX + md5(url) + ".";
        File dir = dir(c);
        File[] list = dir.listFiles();
        if (list == null) return null;
        for (File f : list) {
            if (f.getName().startsWith(prefix) && f.length() > 0) return f;
        }
        return null;
    }

    /** 원격 이미지를 앱 캐시로 내려받고 파일명을 반환한다. 실패 시 null. */
    public static String ensureRemote(Context c, String url) {
        File existing = findRemoteCache(c, url);
        if (existing != null) return existing.getName();
        try {
            Http.Bytes b = Http.download(url, 9000, 12 * 1024 * 1024);
            String ext = extFromMagic(b.data);
            if (ext == null) return null;
            String name = CACHE_PREFIX + md5(url) + "." + ext;
            File dst = file(c, name);
            File tmp = new File(dir(c), name + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(b.data);
            fos.flush();
            fos.close();
            if (!tmp.renameTo(dst)) {
                FileOutputStream f2 = new FileOutputStream(dst);
                f2.write(b.data);
                f2.close();
                tmp.delete();
            }
            return name;
        } catch (Exception e) {
            return null;
        }
    }

    public static Bitmap decode(File f, int reqW, int reqH) {
        if (f == null || !f.exists() || f.length() == 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void deleteFiles(Context c, java.util.List<String> names) {
        if (names == null) return;
        for (String n : names) {
            if (n == null || n.isEmpty()) continue;
            try {
                File f = file(c, n);
                if (f.exists()) f.delete();
            } catch (Exception ignore) {
            }
        }
    }
}
