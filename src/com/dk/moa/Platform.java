package com.dk.moa;

import android.net.Uri;

import java.util.List;
import java.util.Locale;

/** 플랫폼 감지 · 라벨 · 단색 선 아이콘 매핑. */
public class Platform {
    public static final String ALL = "all";
    public static final String X = "x";
    public static final String INSTAGRAM = "instagram";
    public static final String THREADS = "threads";
    public static final String FACEBOOK = "facebook";
    public static final String WEB = "web";
    public static final String IMAGE = "image";
    public static final String OTHER = "other";

    public static final String[] FILTER_KEYS = {ALL, X, INSTAGRAM, THREADS, FACEBOOK, WEB, IMAGE};

    public static String detect(String url) {
        if (url == null || url.isEmpty()) return WEB;
        String host = host(url);
        if (host.isEmpty()) return WEB;
        if (host.equals("x.com") || host.equals("twitter.com") || host.equals("fxtwitter.com")
                || host.equals("vxtwitter.com") || host.equals("fixupx.com") || host.equals("fixvx.com")
                || host.equals("twstalker.com")) {
            return X;
        }
        if (host.equals("instagram.com") || host.equals("instagr.am")) return INSTAGRAM;
        if (host.equals("threads.net") || host.equals("threads.com")
                || host.endsWith(".threads.net") || host.endsWith(".threads.com")) return THREADS;
        if (host.equals("facebook.com") || host.equals("fb.com") || host.equals("fb.watch")
                || host.equals("fb.me")) {
            return FACEBOOK;
        }
        return WEB;
    }

    public static String host(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost();
            if (h == null) return "";
            h = h.toLowerCase(Locale.ROOT);
            for (int i = 0; i < 4; i++) {
                if (h.startsWith("www.")) h = h.substring(4);
                else if (h.startsWith("m.")) h = h.substring(2);
                else if (h.startsWith("mobile.")) h = h.substring(7);
                else if (h.startsWith("web.")) h = h.substring(4);
                else if (h.startsWith("lm.")) h = h.substring(3);
                else break;
            }
            return h;
        } catch (Exception e) {
            return "";
        }
    }

    public static String label(String p) {
        if (X.equals(p)) return "X";
        if (INSTAGRAM.equals(p)) return "인스타";
        if (THREADS.equals(p)) return "스레드";
        if (FACEBOOK.equals(p)) return "페북";
        if (IMAGE.equals(p)) return "이미지";
        if (OTHER.equals(p)) return "기타";
        if (ALL.equals(p)) return "전체";
        return "웹";
    }

    public static int iconRes(String p) {
        if (X.equals(p)) return R.drawable.ic_x;
        if (INSTAGRAM.equals(p)) return R.drawable.ic_instagram;
        if (THREADS.equals(p)) return R.drawable.ic_threads;
        if (FACEBOOK.equals(p)) return R.drawable.ic_facebook;
        if (IMAGE.equals(p)) return R.drawable.ic_image;
        if (ALL.equals(p)) return R.drawable.ic_layers;
        return R.drawable.ic_web;
    }

    /** URL 경로에서 작성자 핸들을 추정한다. */
    public static String handleFromUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri u = Uri.parse(url);
            List<String> seg = u.getPathSegments();
            if (seg == null || seg.isEmpty()) return "";
            String p = detect(url);
            if (X.equals(p)) {
                for (int i = 0; i + 1 < seg.size(); i++) {
                    if ("status".equals(seg.get(i + 1)) || "statuses".equals(seg.get(i + 1))) {
                        String h = seg.get(i);
                        if (!"i".equals(h) && !"web".equals(h)) return h;
                    }
                }
                if (seg.size() >= 4 && "i".equals(seg.get(0)) && "web".equals(seg.get(1))
                        && "status".equals(seg.get(2))) {
                    return "";
                }
                return "";
            }
            if (THREADS.equals(p)) {
                String h = seg.get(0);
                if ("t".equals(h) || "share".equals(h) || "intent".equals(h) || "login".equals(h)) return "";
                if (h.startsWith("@")) h = h.substring(1);
                if (h.isEmpty() || !h.matches("[A-Za-z0-9_.]+")) return "";
                return h;
            }
            if (INSTAGRAM.equals(p)) {
                for (int i = 1; i < seg.size(); i++) {
                    String s = seg.get(i);
                    if ("p".equals(s) || "reel".equals(s) || "reels".equals(s) || "tv".equals(s)) {
                        String h = seg.get(i - 1);
                        if (!"p".equals(h) && !"reel".equals(h) && !"explore".equals(h)
                                && !"share".equals(h)) {
                            return h;
                        }
                    }
                }
                return "";
            }
            if (FACEBOOK.equals(p)) {
                String h = seg.get(0);
                if ("share".equals(h) || "watch".equals(h) || "groups".equals(h) || "reel".equals(h)
                        || "reels".equals(h) || "photo".equals(h) || "photos".equals(h)
                        || "permalink.php".equals(h) || "story.php".equals(h)
                        || "profile.php".equals(h) || "home.php".equals(h)) {
                    return "";
                }
                return h;
            }
        } catch (Exception ignore) {
        }
        return "";
    }
}
