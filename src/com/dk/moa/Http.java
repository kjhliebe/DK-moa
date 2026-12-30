package com.dk.moa;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.GZIPInputStream;

/** HTTPS 전용 경량 HTTP 클라이언트 (리디렉션 · gzip 처리). */
public class Http {
    public static final String PAGE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
    public static final String API_UA = "DK-moa/1.0 (Android; personal scrapbook)";
    /** 메타태그(og:*) 미리보기를 제공하는 크롤러/봇 User-Agent (스레드·인스타 추출용). */
    public static final String CRAWLER_UA =
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)";
    public static final String TWITTERBOT_UA = "Twitterbot/1.0";

    public static class Resp {
        public int code = 0;
        public String body = "";
        public String contentType = "";
        public String finalUrl = "";
        public boolean ok() {
            return code >= 200 && code < 300;
        }
    }

    public static class Bytes {
        public byte[] data;
        public String contentType = "";
        public String finalUrl = "";
    }

    public static Resp get(String url, String userAgent, int connectMs, int readMs, int maxChars)
            throws IOException {
        Resp r = new Resp();
        String current = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(connectMs);
                c.setReadTimeout(readMs);
                c.setRequestMethod("GET");
                c.setRequestProperty("User-Agent", userAgent);
                c.setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8");
                c.setRequestProperty("Accept-Language", "ko,en-US;q=0.8,en;q=0.6");
                c.setRequestProperty("Accept-Encoding", "gzip");
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) {
                        r.code = code;
                        r.finalUrl = current;
                        return r;
                    }
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                r.code = code;
                r.finalUrl = current;
                r.contentType = c.getContentType() == null ? "" : c.getContentType();
                InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                if (in != null) {
                    String enc = c.getContentEncoding();
                    if (enc != null && enc.toLowerCase().contains("gzip")) {
                        in = new GZIPInputStream(in);
                    }
                    r.body = readText(in, maxChars);
                    in.close();
                }
                return r;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("리디렉션이 너무 많아요");
    }

    private static String readText(InputStream in, int maxChars) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int maxBytes = maxChars * 4; // UTF-8 멀티바이트 여유
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
            total += n;
            if (total >= maxBytes) break;
        }
        return bos.toString("UTF-8");
    }

    public static Bytes download(String url, int timeoutMs, int maxBytes) throws IOException {
        return download(url, PAGE_UA, null, timeoutMs, maxBytes);
    }

    public static Bytes download(String url, String userAgent, String referer, int timeoutMs, int maxBytes)
            throws IOException {
        String current = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(timeoutMs);
                c.setReadTimeout(timeoutMs);
                c.setRequestMethod("GET");
                c.setRequestProperty("User-Agent", userAgent == null ? PAGE_UA : userAgent);
                c.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
                c.setRequestProperty("Accept-Encoding", "identity");
                if (referer != null && !referer.isEmpty()) {
                    c.setRequestProperty("Referer", referer);
                }
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("HTTP " + code);
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                InputStream in = c.getInputStream();
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > maxBytes) {
                        in.close();
                        throw new IOException("파일이 너무 커요");
                    }
                    bos.write(buf, 0, n);
                }
                in.close();
                Bytes b = new Bytes();
                b.data = bos.toByteArray();
                b.contentType = c.getContentType() == null ? "" : c.getContentType();
                b.finalUrl = current;
                return b;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("리디렉션이 너무 많아요");
    }
}
