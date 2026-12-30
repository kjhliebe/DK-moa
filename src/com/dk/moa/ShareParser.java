package com.dk.moa;

import android.net.Uri;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 공유된 텍스트에서 URL을 뽑고, 중복 판정용으로 URL을 정규화한다. */
public class ShareParser {
    private static final Pattern URL_PAT = Pattern.compile("https?://[^\\s<>\"'\\u3000\\u0000-\\u001f]+",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> TRACK_KEYS = new HashSet<>(Arrays.asList(
            "fbclid", "gclid", "dclid", "igshid", "igsh", "si", "yclid", "msclkid",
            "mc_cid", "mc_eid", "spm", "ref", "ref_src", "ref_url", "feature", "trk",
            "trackingid", "mibextid", "extid", "rdid", "__cft__", "__tn__", "comment_tracking",
            "refid", "sfnsn", "locale", "_rdr", "eav", "paipv", "s_code", "s_cid", "_branch_match_id",
            "share_id", "share_url", "is_from_webapp", "sender_device", "web_id"
    ));

    private static final Set<String> FB_KEEP = new HashSet<>(Arrays.asList(
            "story_fbid", "id", "v", "fbid", "set", "comment_id", "reply_comment_id"
    ));

    public static List<String> findUrls(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        Matcher m = URL_PAT.matcher(text);
        while (m.find()) {
            String u = cleanUrlTail(m.group());
            if (!u.isEmpty()) out.add(u);
        }
        return out;
    }

    private static String cleanUrlTail(String u) {
        while (u.length() > 8) {
            char c = u.charAt(u.length() - 1);
            if (c == '.' || c == ',' || c == ';' || c == ':' || c == '!' || c == '?'
                    || c == '"' || c == '\'' || c == '>' || c == '…' || c == '、' || c == '。') {
                u = u.substring(0, u.length() - 1);
                continue;
            }
            if (c == ')') {
                int open = 0, close = 0;
                for (int i = 0; i < u.length(); i++) {
                    if (u.charAt(i) == '(') open++;
                    else if (u.charAt(i) == ')') close++;
                }
                if (close > open) {
                    u = u.substring(0, u.length() - 1);
                    continue;
                }
            }
            if (c == ']' || c == '}') {
                u = u.substring(0, u.length() - 1);
                continue;
            }
            break;
        }
        return u.trim();
    }

    /** 공유 텍스트에 여러 URL이 있으면 SNS 글 URL을 우선 고른다. */
    public static String pickUrl(List<String> urls) {
        if (urls == null || urls.isEmpty()) return "";
        for (String u : urls) {
            String p = Platform.detect(u);
            if (!Platform.WEB.equals(p)) return u;
        }
        return urls.get(0);
    }

    public static String removeUrls(String text) {
        if (text == null) return "";
        String s = URL_PAT.matcher(text).replaceAll(" ");
        s = s.replace("\u200d", "").replace("\u200b", "").replace("\ufeff", "");
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    /**
     * 원본에서 추출할 때 쓰는 URL. 스레드·인스타·X는 추적 쿼리(?xmt=, ?igsh=, ?s= 등)를 떼어도
     * 같은 글이 열리므로 경로만 남김(스레드의 경우 ?xmt 등이 페이지를 다르게 보여 주는 문제 방지).
     */
    public static String cleanFetchUrl(String url) {
        if (url == null) return "";
        String raw = url.trim();
        if (raw.isEmpty()) return "";
        if (!raw.contains("://")) raw = "https://" + raw;
        String p = Platform.detect(raw);
        if (Platform.THREADS.equals(p) || Platform.INSTAGRAM.equals(p) || Platform.X.equals(p)) {
            try {
                Uri u = Uri.parse(raw);
                String host = u.getHost();
                if (host == null || host.isEmpty()) return raw;
                List<String> segs = u.getPathSegments();
                String path = joinPath(segs);
                if (path.isEmpty()) return raw;
                return "https://" + host + path;
            } catch (Exception e) {
                return raw;
            }
        }
        return raw;
    }

    public static String normalizeUrl(String url) {
        if (url == null) return "";
        String raw = url.trim();
        if (raw.isEmpty()) return "";
        if (!raw.contains("://")) raw = "https://" + raw;
        Uri u;
        try {
            u = Uri.parse(raw);
        } catch (Exception e) {
            return raw.toLowerCase(Locale.ROOT);
        }
        String host = Platform.host(raw);
        if (host.isEmpty()) return raw.toLowerCase(Locale.ROOT);
        List<String> segs = u.getPathSegments();
        if (segs == null) segs = new ArrayList<>();
        String platform = Platform.detect(raw);

        if (Platform.X.equals(platform)) {
            for (int i = 0; i + 2 < segs.size(); i++) {
                if ("status".equals(segs.get(i + 1)) || "statuses".equals(segs.get(i + 1))) {
                    String h = segs.get(i).toLowerCase(Locale.ROOT);
                    String id = segs.get(i + 2);
                    if (!h.equals("i") && !h.equals("web")) {
                        return "https://x.com/" + h + "/status/" + id;
                    }
                    return "https://x.com/i/status/" + id;
                }
            }
            if (segs.size() >= 4 && "i".equals(segs.get(0)) && "web".equals(segs.get(1))
                    && "status".equals(segs.get(2))) {
                return "https://x.com/i/status/" + segs.get(3);
            }
            if (segs.size() >= 3 && "i".equals(segs.get(0)) && "status".equals(segs.get(1))) {
                return "https://x.com/i/status/" + segs.get(2);
            }
            return "https://x.com" + joinPath(segs);
        }

        if (Platform.INSTAGRAM.equals(platform)) {
            for (int i = 0; i + 1 < segs.size(); i++) {
                String s = segs.get(i);
                if ("p".equals(s) || "reel".equals(s) || "reels".equals(s) || "tv".equals(s)) {
                    String type = "reels".equals(s) ? "reel" : s;
                    return "https://instagram.com/" + type + "/" + segs.get(i + 1);
                }
                if ("stories".equals(s) && i + 2 < segs.size()) {
                    return "https://instagram.com/stories/" + segs.get(i + 1).toLowerCase(Locale.ROOT)
                            + "/" + segs.get(i + 2);
                }
            }
            if (segs.isEmpty()) return "https://instagram.com";
            return "https://instagram.com/" + joinLowerSegs(segs);
        }

        if (Platform.THREADS.equals(platform)) {
            return "https://threads.net" + joinPath(segs);
        }

        if (Platform.FACEBOOK.equals(platform)) {
            TreeMap<String, String> keep = new TreeMap<>();
            try {
                for (String k : u.getQueryParameterNames()) {
                    if (FB_KEEP.contains(k.toLowerCase(Locale.ROOT))) {
                        String v = u.getQueryParameter(k);
                        if (v != null) keep.put(k, v);
                    }
                }
            } catch (Exception ignore) {
            }
            StringBuilder sb = new StringBuilder("https://facebook.com");
            sb.append(joinPath(segs));
            if (!keep.isEmpty()) {
                sb.append('?');
                boolean first = true;
                for (Map.Entry<String, String> e : keep.entrySet()) {
                    if (!first) sb.append('&');
                    first = false;
                    sb.append(e.getKey()).append('=').append(e.getValue());
                }
            }
            return sb.toString();
        }

        // 일반 웹
        StringBuilder sb = new StringBuilder("https://").append(host);
        String path = joinPath(segs);
        sb.append(path);
        TreeMap<String, String> keep = new TreeMap<>();
        try {
            for (String k : u.getQueryParameterNames()) {
                String kl = k.toLowerCase(Locale.ROOT);
                if (kl.startsWith("utm_") || TRACK_KEYS.contains(kl)) continue;
                String v = u.getQueryParameter(k);
                if (v != null) keep.put(k, v);
            }
        } catch (Exception ignore) {
        }
        if (!keep.isEmpty()) {
            sb.append('?');
            boolean first = true;
            for (Map.Entry<String, String> e : keep.entrySet()) {
                if (!first) sb.append('&');
                first = false;
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
        }
        return sb.toString();
    }

    private static String joinPath(List<String> segs) {
        if (segs == null || segs.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : segs) {
            if (s == null || s.isEmpty()) continue;
            sb.append('/').append(s);
        }
        return sb.toString();
    }

    private static String joinLowerSegs(List<String> segs) {
        if (segs == null || segs.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : segs) {
            if (s == null || s.isEmpty()) continue;
            if (sb.length() > 0) sb.append('/');
            sb.append(s.toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }
}
