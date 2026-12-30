package com.dk.moa;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** X는 api.fxtwitter.com JSON, 그 외는 OG 메타태그 + HTML 파싱을 시도한다. */
public class Extractor {
    public static class Result {
        public String title = "";
        public String body = "";
        public String author = "";
        public String handle = "";
        public long postedAt = 0;
        public String status = "fallback"; // ok | partial | fallback
        public String note = "";
        public List<String> imageUrls = new ArrayList<>();
    }

    private static final Pattern X_STATUS_PAT = Pattern.compile(
            "(?i)(?:x|twitter|fxtwitter|vxtwitter|fixupx|fixvx)\\.com/([A-Za-z0-9_]{1,20})/status(?:es)?/(\\d+)");
    private static final Pattern X_I_STATUS_PAT = Pattern.compile(
            "(?i)(?:x|twitter)\\.com/i/(?:web/)?status/(\\d+)");

    private static final Pattern META_PAT = Pattern.compile("<meta\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_PAT = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.DOTALL);
    private static final Pattern TITLE_PAT = Pattern.compile(
            "<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern META_CHARSET_PAT = Pattern.compile(
            "charset\\s*=\\s*[\"']?([A-Za-z0-9_\\-]+)", Pattern.CASE_INSENSITIVE);

    public static Result extract(String platform, String url) {
        if (Platform.X.equals(platform)) {
            Result r = extractX(url);
            if (r != null && "ok".equals(r.status)) return r;
            Result f = new Result();
            if (r != null) {
                f.title = r.title;
                f.body = r.body;
                f.author = r.author;
                f.handle = r.handle;
                f.postedAt = r.postedAt;
                f.imageUrls = r.imageUrls;
            }
            f.status = "fallback";
            f.note = (r != null && !r.note.isEmpty()) ? r.note : "X 정보를 가져오지 못했어요";
            return f;
        }
        try {
            return extractOg(url, platform);
        } catch (Exception e) {
            Result f = new Result();
            f.status = "fallback";
            f.note = "페이지에 접근하지 못했어요";
            return f;
        }
    }

    // ---------------------------------------------------------------- X / fxtwitter
    private static Result extractX(String url) {
        Result out = new Result();
        String handle = null, id = null;
        Matcher m = X_STATUS_PAT.matcher(url);
        if (m.find()) {
            handle = m.group(1);
            id = m.group(2);
        } else {
            Matcher m2 = X_I_STATUS_PAT.matcher(url);
            if (m2.find()) {
                id = m2.group(1);
            }
        }
        if (id == null) {
            out.status = "fallback";
            out.note = "X 글 주소를 알아보지 못했어요";
            return out;
        }
        String api = handle != null
                ? "https://api.fxtwitter.com/" + handle + "/status/" + id
                : "https://api.fxtwitter.com/status/" + id;
        try {
            Http.Resp resp = Http.get(api, Http.API_UA, 6000, 9000, 1500000);
            if (!resp.ok()) {
                out.status = "fallback";
                out.note = "X 서버 응답 " + resp.code;
                return out;
            }
            JSONObject root = new JSONObject(resp.body);
            if (root.optInt("code", 0) != 200) {
                out.status = "fallback";
                out.note = "X 글을 찾지 못했어요";
                return out;
            }
            JSONObject tw = root.optJSONObject("tweet");
            if (tw == null) {
                out.status = "fallback";
                out.note = "X 글 형식이 달라요";
                return out;
            }
            String text = tw.optString("text", "");
            if (text.isEmpty()) {
                JSONObject rt = tw.optJSONObject("raw_text");
                if (rt != null) text = rt.optString("text", "");
            }
            out.body = text;
            JSONObject author = tw.optJSONObject("author");
            if (author != null) {
                out.author = author.optString("name", "");
                out.handle = author.optString("screen_name", "");
            }
            out.postedAt = tw.optLong("created_timestamp", 0) * 1000L;
            Set<String> imgs = new LinkedHashSet<>();
            collectMedia(tw.optJSONObject("media"), imgs);

            JSONObject quote = tw.optJSONObject("quote");
            if (quote != null) {
                String qtext = quote.optString("text", "");
                if (!qtext.isEmpty()) {
                    JSONObject qa = quote.optJSONObject("author");
                    String qh = qa != null ? qa.optString("screen_name", "") : "";
                    String qn = qa != null ? qa.optString("name", "") : "";
                    out.body = out.body + "\n\n↳ 인용" + (qh.isEmpty() ? "" : " @" + qh)
                            + (qn.isEmpty() ? "" : " (" + qn + ")") + "\n" + qtext;
                }
                collectMedia(quote.optJSONObject("media"), imgs);
            }
            out.imageUrls = new ArrayList<>(imgs);
            if (out.imageUrls.size() > 8) out.imageUrls = out.imageUrls.subList(0, 8);

            if (out.body.isEmpty() && out.author.isEmpty() && out.imageUrls.isEmpty()) {
                out.status = "fallback";
                out.note = "X 글 내용이 비어 있어요";
            } else {
                out.status = "ok";
                out.note = "X";
            }
            return out;
        } catch (Exception e) {
            out.status = "fallback";
            out.note = "X 정보를 가져오지 못했어요";
            return out;
        }
    }

    private static void collectMedia(JSONObject media, Set<String> imgs) {
        if (media == null || imgs.size() >= 10) return;
        JSONArray all = media.optJSONArray("all");
        if (all == null) all = media.optJSONArray("photos");
        if (all == null) return;
        for (int i = 0; i < all.length() && imgs.size() < 10; i++) {
            JSONObject m = all.optJSONObject(i);
            if (m == null) continue;
            String type = m.optString("type", "photo");
            if ("photo".equals(type) || type.isEmpty()) {
                String u = m.optString("url", "");
                if (!u.isEmpty()) imgs.add(u);
            } else if ("video".equals(type) || "gif".equals(type)) {
                String th = m.optString("thumbnail_url", "");
                if (th.isEmpty()) th = m.optString("url", "");
                if (!th.isEmpty()) imgs.add(th);
            }
        }
    }

    // ---------------------------------------------------------------- OG / HTML
    private static Result extractOg(String url, String platform) {
        Result out = new Result();
        Http.Resp resp = null;
        try {
            resp = Http.get(url, Http.PAGE_UA, 7000, 9000, 1200000);
        } catch (Exception e) {
            out.note = "페이지에 접근하지 못했어요";
            return out;
        }
        if (!resp.ok()) {
            out.note = "HTTP " + resp.code;
            return out;
        }
        String html = resp.body == null ? "" : resp.body;
        String base = resp.finalUrl != null && !resp.finalUrl.isEmpty() ? resp.finalUrl : url;

        LinkedHashMap<String, String> meta = new LinkedHashMap<>();
        List<String> ogImages = new ArrayList<>();
        List<String> twImages = new ArrayList<>();
        Matcher mm = META_PAT.matcher(html);
        while (mm.find()) {
            String tag = mm.group();
            String key = null, content = null;
            Matcher am = ATTR_PAT.matcher(tag);
            while (am.find()) {
                String k = am.group(1).toLowerCase(Locale.ROOT);
                String v = am.group(2) != null ? am.group(2) : am.group(3);
                if ("property".equals(k) || "name".equals(k) || "itemprop".equals(k)) {
                    if (key == null && v != null) key = v.trim().toLowerCase(Locale.ROOT);
                } else if ("content".equals(k)) {
                    content = v;
                }
            }
            if (key == null || content == null) continue;
            String val = htmlDecode(content).trim();
            if (val.isEmpty()) continue;
            if (!meta.containsKey(key)) meta.put(key, val);
            if ("og:image".equals(key) || "og:image:url".equals(key)) {
                if (!ogImages.contains(val)) ogImages.add(val);
            } else if ("twitter:image".equals(key) || "twitter:image:src".equals(key)) {
                if (!twImages.contains(val)) twImages.add(val);
            }
        }
        if (ogImages.isEmpty() && meta.containsKey("og:image:secure_url")) {
            ogImages.add(meta.get("og:image:secure_url"));
        }
        if (ogImages.isEmpty()) ogImages.addAll(twImages);

        String docTitle = "";
        Matcher tm = TITLE_PAT.matcher(html);
        if (tm.find()) {
            docTitle = collapse(htmlDecode(tm.group(1)));
        }

        String title = first(meta.get("og:title"), meta.get("twitter:title"), docTitle);
        String desc = first(meta.get("og:description"), meta.get("twitter:description"),
                meta.get("description"));
        title = collapse(title);
        desc = collapse(desc);
        if (desc.equals(title)) desc = "";
        String site = collapse(first(meta.get("og:site_name"), meta.get("application-name"), ""));

        // 작성자 추정
        String handle = "";
        String mAuthor = first(meta.get("author"), meta.get("article:author"), meta.get("twitter:creator"));
        if (mAuthor != null) {
            Matcher hm = Pattern.compile("@([A-Za-z0-9_.]{2,30})").matcher(mAuthor);
            if (hm.find()) handle = hm.group(1);
        }
        String author = "";
        if (!title.isEmpty()) {
            Matcher hm = Pattern.compile("@([A-Za-z0-9_.]{2,30})").matcher(title);
            if (handle.isEmpty() && hm.find()) handle = hm.group(1);
            // "이름 (@handle) on Threads" / "이름 on Instagram: ..."
            int onIdx = title.indexOf(" on ");
            if (onIdx > 0) author = title.substring(0, onIdx).trim();
            if (author.contains("(@")) author = author.substring(0, author.indexOf("(@")).trim();
            if (author.length() > 60) author = author.substring(0, 60).trim();
        }
        if (author.isEmpty()) {
            if (!site.isEmpty()) author = site;
            else if (!handle.isEmpty()) author = "";
            else author = Platform.host(url);
        }
        if (handle.isEmpty()) {
            String hp = Platform.handleFromUrl(url);
            if (!hp.isEmpty()) handle = hp;
        }

        // 게시 시각
        String pub = first(meta.get("article:published_time"), meta.get("og:updated_time"),
                meta.get("article:modified_time"), "");
        out.postedAt = parseIso(pub);

        // 이미지
        Set<String> imgs = new LinkedHashSet<>();
        for (String rawImg : ogImages) {
            String abs = resolveUrl(base, rawImg);
            if (abs != null && !abs.isEmpty() && !abs.startsWith("data:")) imgs.add(abs);
            if (imgs.size() >= 6) break;
        }

        out.title = title.length() > 300 ? title.substring(0, 300) : title;
        out.body = desc;
        out.author = author;
        out.handle = handle;
        out.imageUrls = new ArrayList<>(imgs);

        if (out.body.isEmpty() && out.title.isEmpty() && out.imageUrls.isEmpty()) {
            String lower = html.toLowerCase(Locale.ROOT);
            if (lower.contains("loginform") || lower.contains("log in") || lower.contains("login")
                    || lower.contains("checkpoint")) {
                out.note = "로그인 벽에 막힘";
                out.status = "fallback";
            } else {
                out.note = "메타 정보 없음";
                out.status = "fallback";
            }
        } else if (out.body.isEmpty() && (out.title.isEmpty() || out.imageUrls.isEmpty())) {
            out.status = "partial";
            out.note = "일부 정보만 가져옴";
        } else {
            out.status = "ok";
            out.note = Platform.label(platform);
        }
        return out;
    }

    private static String first(String... vals) {
        for (String v : vals) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static String collapse(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s+", " ").trim();
    }

    private static String resolveUrl(String base, String u) {
        if (u == null) return "";
        u = u.trim();
        if (u.isEmpty()) return "";
        if (u.startsWith("https://") || u.startsWith("http://")) return u;
        if (u.startsWith("//")) return "https:" + u;
        try {
            return new java.net.URL(new java.net.URL(base), u).toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static long parseIso(String s) {
        if (s == null || s.length() < 10) return 0;
        String v = s.trim();
        try {
            if (v.length() >= 19 && v.charAt(10) == 'T') {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = f.parse(v.substring(0, 19));
                if (d != null) return d.getTime();
            }
            SimpleDateFormat f2 = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f2.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d2 = f2.parse(v.substring(0, 10));
            if (d2 != null) return d2.getTime();
        } catch (Exception ignore) {
        }
        return 0;
    }

    private static String htmlDecode(String s) {
        if (s == null) return "";
        String out = s.replace("&quot;", "\"").replace("&#34;", "\"")
                .replace("&#39;", "'").replace("&apos;", "'")
                .replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ");
        // &#123; / &#x1F600;
        StringBuilder sb = new StringBuilder();
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(out);
        int last = 0;
        while (m.find()) {
            sb.append(out, last, m.start());
            try {
                int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                sb.appendCodePoint(cp);
            } catch (Exception e) {
                sb.append(m.group());
            }
            last = m.end();
        }
        sb.append(out.substring(last));
        // &amp; 는 마지막에
        return sb.toString().replace("&amp;", "&");
    }
}
