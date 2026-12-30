package com.dk.moa;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * X는 api.fxtwitter.com JSON, 스레드·인스타·페북은 크롤러 UA로 OG 메타 재시도(+숨은 WebView 폴백),
 * 그 외는 OG 메타태그 + HTML 파싱을 시도한다.
 */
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
        public List<String> localImageFiles = new ArrayList<>(); // WebView 프레임 캡처 등 로컬 파일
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

    private static final Pattern TH_TITLE_KO = Pattern.compile("^Threads의\\s*(.*?)\\(@([A-Za-z0-9_.]+)\\)\\s*님\\s*$");
    private static final Pattern TH_TITLE_EN = Pattern.compile("^(.*?)\\s*\\(@([A-Za-z0-9_.]+)\\)\\s+on Threads\\s*$");
    private static final Pattern TH_TITLE_ONLY = Pattern.compile("^(.*?)\\s+on Threads\\s*$");
    private static final Pattern TH_TITLE_AT = Pattern.compile("^@([A-Za-z0-9_.]+)(?:님)?\\s+on Threads\\s*$");

    private static final Pattern IG_TITLE_KO = Pattern.compile("^Instagram의\\s*(.+?)님\\s*[:：]\\s*\"([\\s\\S]*)\"\\s*$");
    private static final Pattern IG_TITLE_EN = Pattern.compile("^(.+?)\\s+on Instagram\\s*[:：]\\s*\"([\\s\\S]*)\"\\s*$");
    private static final Pattern IG_DESC = Pattern.compile("^(.*?) - ([A-Za-z0-9_.]+) - (.*?):\\s*\"([\\s\\S]*)\"");

    public static Result extract(Context ctx, String platform, String url) {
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
        if (Platform.THREADS.equals(platform) || Platform.INSTAGRAM.equals(platform)
                || Platform.FACEBOOK.equals(platform)) {
            return extractSocial(ctx, platform, url);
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

    // ---------------------------------------------------------------- SNS (스레드 · 인스타 · 페북)
    private static Result extractSocial(Context ctx, String platform, String url) {
        String fetchUrl = ShareParser.cleanFetchUrl(url);
        String[] uas;
        if (Platform.FACEBOOK.equals(platform)) {
            uas = new String[]{Http.PAGE_UA, Http.CRAWLER_UA};
        } else {
            // 스레드·인스타는 브라우저 UA에는 메타태그가 없고, 크롤러 UA에만 OG 정보가 있다
            uas = new String[]{Http.CRAWLER_UA, Http.TWITTERBOT_UA, Http.PAGE_UA};
        }
        Result best = null;
        String lastNote = "";
        for (int i = 0; i < uas.length; i++) {
            Result r = fetchAndParse(fetchUrl, platform, uas[i]);
            if (r == null) continue;
            if (r.note != null && !r.note.isEmpty()) lastNote = r.note;
            if (best == null || score(r, platform) > score(best, platform)) best = r;
            if (isComplete(best, platform)) break;
        }
        if (best == null) {
            best = new Result();
            best.note = lastNote.isEmpty() ? "페이지에 접근하지 못했어요" : lastNote;
        }
        // 2차 폴백: 앱 쿠키가 유지되는 숨은 WebView로 페이지를 열어 메타·본문·이미지/프레임을 추출
        if (!isComplete(best, platform) && ctx != null) {
            try {
                WebFallback.Data wd = WebFallback.fetch(ctx, fetchUrl, 14000);
                Result wr = resultFromWeb(wd, platform, url);
                if (wr != null) mergeInto(best, wr);
                if (wd != null && wd.screenshot != null
                        && best.imageUrls.isEmpty() && best.localImageFiles.isEmpty()) {
                    String saved = ImageStore.saveJpeg(ctx, wd.screenshot, 86);
                    if (saved != null) best.localImageFiles.add(saved);
                }
            } catch (Throwable ignore) {
            }
        }
        // 상태 정리
        boolean hasAny = !best.body.isEmpty() || !best.title.isEmpty()
                || !best.imageUrls.isEmpty() || !best.localImageFiles.isEmpty();
        if (!hasAny) {
            best.status = "fallback";
            if (best.note == null || best.note.isEmpty()) best.note = "내용을 가져오지 못했어요";
        } else if (isComplete(best, platform)) {
            best.status = "ok";
            best.note = Platform.label(platform);
        } else {
            best.status = "partial";
            best.note = Platform.label(platform) + " · 일부만 가져옴";
        }
        return best;
    }

    private static Result fetchAndParse(String url, String platform, String ua) {
        Http.Resp resp;
        try {
            resp = Http.get(url, ua, 7000, 9000, 1200000);
        } catch (Exception e) {
            Result f = new Result();
            f.note = "페이지에 접근하지 못했어요";
            return f;
        }
        if (!resp.ok()) {
            Result f = new Result();
            f.note = "HTTP " + resp.code;
            return f;
        }
        String html = resp.body == null ? "" : resp.body;
        String base = resp.finalUrl != null && !resp.finalUrl.isEmpty() ? resp.finalUrl : url;
        try {
            return parseOg(html, base, url, platform);
        } catch (Exception e) {
            Result f = new Result();
            f.note = "페이지를 해석하지 못했어요";
            return f;
        }
    }

    private static int score(Result r, String platform) {
        if (r == null) return 0;
        int s = 0;
        if (!r.title.isEmpty()) s += 2;
        if (!r.body.isEmpty()) s += 4 + Math.min(4, r.body.length() / 120);
        if (!r.author.isEmpty()) s += 1;
        if (!r.handle.isEmpty()) s += 1;
        if (r.postedAt > 0) s += 1;
        s += Math.min(3, r.imageUrls.size()) * 2;
        return s;
    }

    private static boolean isComplete(Result r, String platform) {
        if (r == null) return false;
        if (Platform.INSTAGRAM.equals(platform)) return !r.body.isEmpty() && !r.imageUrls.isEmpty();
        if (Platform.THREADS.equals(platform)) return !r.body.isEmpty() && !r.imageUrls.isEmpty();
        if (Platform.FACEBOOK.equals(platform)) return !r.body.isEmpty() && !r.title.isEmpty();
        return !r.body.isEmpty() && !r.title.isEmpty();
    }

    /** 숨은 WebView에서 뽑은 데이터를 결과로 변환한다. */
    private static Result resultFromWeb(WebFallback.Data wd, String platform, String url) {
        if (wd == null) return null;
        LinkedHashMap<String, String> meta = new LinkedHashMap<>();
        if (notEmpty(wd.ogTitle)) meta.put("og:title", wd.ogTitle);
        if (notEmpty(wd.ogDescription)) meta.put("og:description", wd.ogDescription);
        if (notEmpty(wd.twitterTitle) && !meta.containsKey("twitter:title")) meta.put("twitter:title", wd.twitterTitle);
        if (notEmpty(wd.twitterDescription) && !meta.containsKey("twitter:description")) meta.put("twitter:description", wd.twitterDescription);
        List<String> ogi = new ArrayList<>();
        if (notEmpty(wd.ogImage)) ogi.add(wd.ogImage);
        if (notEmpty(wd.twitterImage) && !ogi.contains(wd.twitterImage)) ogi.add(wd.twitterImage);
        if (notEmpty(wd.videoPoster) && !ogi.contains(wd.videoPoster)) ogi.add(wd.videoPoster);
        if (notEmpty(wd.bestImage) && !ogi.contains(wd.bestImage)) ogi.add(wd.bestImage);
        if (wd.imageUrls != null) {
            for (String u : wd.imageUrls) {
                if (u != null && u.startsWith("http") && !ogi.contains(u) && ogi.size() < 8) ogi.add(u);
            }
        }
        List<String> twi = new ArrayList<>();
        if (notEmpty(wd.twitterImage)) twi.add(wd.twitterImage);
        Result r = buildResult(meta, ogi, twi, wd.documentTitle == null ? "" : wd.documentTitle, url, url, platform);
        if (r.body.isEmpty()) {
            String art = cleanupDomText(wd.articleText);
            if (!art.isEmpty()) {
                r.body = art;
            } else {
                String bt = cleanupDomText(wd.bodyText);
                if (!bt.isEmpty() && bt.length() <= 1200) r.body = bt;
            }
        }
        if (r.author.isEmpty() && r.handle.isEmpty()) {
            String hp = Platform.handleFromUrl(url);
            if (!hp.isEmpty()) r.handle = hp;
        }
        return r;
    }

    private static void mergeInto(Result best, Result web) {
        if (web == null) return;
        if (best.body.isEmpty() && !web.body.isEmpty()) {
            best.body = web.body;
        } else if (!web.body.isEmpty() && best.body.length() < 60 && web.body.length() > best.body.length() * 2 + 40) {
            best.body = web.body; // 짧은 폴백 본문을 더 긴 실제 본문으로 교체
        }
        if (best.title.isEmpty() && !web.title.isEmpty()) best.title = web.title;
        if (best.author.isEmpty() && !web.author.isEmpty()) best.author = web.author;
        if (best.handle.isEmpty() && !web.handle.isEmpty()) best.handle = web.handle;
        if (best.postedAt == 0 && web.postedAt > 0) best.postedAt = web.postedAt;
        if (best.imageUrls.isEmpty()) {
            best.imageUrls = new ArrayList<>(web.imageUrls);
        } else {
            for (String u : web.imageUrls) {
                if (!best.imageUrls.contains(u) && best.imageUrls.size() < 8) best.imageUrls.add(u);
            }
        }
    }

    private static String cleanupDomText(String t) {
        if (t == null) return "";
        String s = t.replace('\u00a0', ' ').replaceAll("[ \\t]+", " ").replaceAll("\\n{2,}", "\n").trim();
        if (s.length() > 1500) s = s.substring(0, 1500).trim();
        return s;
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.trim().isEmpty();
    }

    // ---------------------------------------------------------------- OG / HTML (일반 웹)
    private static Result extractOg(String url, String platform) {
        Result out = new Result();
        Http.Resp resp;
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
        try {
            out = parseOg(html, base, url, platform);
        } catch (Exception e) {
            out = new Result();
            out.note = "페이지를 해석하지 못했어요";
            return out;
        }
        if (out.body.isEmpty() && out.title.isEmpty() && out.imageUrls.isEmpty()) {
            String lower = html.toLowerCase(Locale.ROOT);
            if (lower.contains("loginform") || lower.contains("log in") || lower.contains("login")
                    || lower.contains("checkpoint")) {
                out.note = "로그인 벽에 막힘";
            } else {
                out.note = "메타 정보 없음";
            }
            out.status = "fallback";
        } else if (out.body.isEmpty() && (out.title.isEmpty() || out.imageUrls.isEmpty())) {
            out.status = "partial";
            out.note = "일부 정보만 가져옴";
        } else {
            out.status = "ok";
            out.note = Platform.label(platform);
        }
        return out;
    }

    private static Result parseOg(String html, String base, String url, String platform) {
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
        String docTitle = "";
        Matcher tm = TITLE_PAT.matcher(html);
        if (tm.find()) {
            docTitle = collapse(htmlDecode(tm.group(1)));
        }
        return buildResult(meta, ogImages, twImages, docTitle, base, url, platform);
    }

    private static Result buildResult(LinkedHashMap<String, String> meta, List<String> ogImages,
                                      List<String> twImages, String docTitle, String base, String url, String platform) {
        Result out = new Result();

        List<String> imgs = new ArrayList<>(ogImages);
        for (String s : twImages) if (!imgs.contains(s)) imgs.add(s);

        String rawTitle = collapse(first(meta.get("og:title"), meta.get("twitter:title"), docTitle));
        String rawDesc = collapse(first(meta.get("og:description"), meta.get("twitter:description"),
                meta.get("description")));
        String site = collapse(first(meta.get("og:site_name"), meta.get("application-name"), ""));

        String title = rawTitle;
        String body = rawDesc;
        String author = "";
        String handle = "";

        // 메타 author / twitter:creator 에서 @handle
        String mAuthor = first(meta.get("author"), meta.get("article:author"), meta.get("twitter:creator"));
        if (mAuthor != null) {
            Matcher hm = Pattern.compile("@([A-Za-z0-9_.]{2,30})").matcher(mAuthor);
            if (hm.find()) handle = hm.group(1);
        }

        // 게시 시각 (메타 우선)
        String pub = first(meta.get("article:published_time"), meta.get("og:updated_time"),
                meta.get("article:modified_time"), "");
        long postedAt = parseIso(pub);

        if (Platform.THREADS.equals(platform)) {
            String[] t = parseThreadsTitle(rawTitle);
            if (t != null) {
                author = t[0];
                if (handle.isEmpty()) handle = t[1];
                title = "";
            }
            if (isGenericTitle(title)) title = "";
            if (isGenericDesc(body)) body = "";
            if (!body.isEmpty() && body.equals(title)) body = "";
            // 본문·제목 둘 다 없거나 "Threads" 뿐이면 제목 비움
        } else if (Platform.INSTAGRAM.equals(platform)) {
            String capTitle = "";
            String[] ig = parseInstagramTitle(rawTitle);
            if (ig != null) {
                author = ig[0];
                if (!ig[1].isEmpty()) handle = ig[1];
                capTitle = ig[2];
            }
            String capDesc = "";
            if (rawDesc.contains("comments") || rawDesc.contains("likes") || rawDesc.contains("좋아요")) {
                Matcher dm = IG_DESC.matcher(rawDesc);
                if (dm.find()) {
                    if (handle.isEmpty()) handle = collapse(dm.group(2));
                    long d = parseDateLoose(dm.group(3));
                    if (d > 0 && postedAt == 0) postedAt = d;
                    capDesc = collapse(dm.group(4));
                }
            }
            if (capDesc.isEmpty()) {
                String q = extractQuoted(rawDesc);
                if (!q.isEmpty() && !isGenericDesc(q)) capDesc = q;
            }
            String cap = capTitle.length() >= capDesc.length() ? capTitle : capDesc;
            if (!cap.isEmpty()) body = cap;
            if (isGenericDesc(body)) body = "";
            // 인스타 제목은 "Instagram의 OO님 : 캡션" 형태라 카드 제목으로 쓰지 않는다
            title = "";
        } else if (Platform.FACEBOOK.equals(platform)) {
            if (isGenericTitle(title)) title = "";
            if (isGenericDesc(body)) body = "";
        } else {
            if (body.equals(title)) body = "";
        }

        // 작성자 추정 (스레드·인스타에서 못 뽑았거나 일반 웹)
        if (author.isEmpty() && !title.isEmpty()) {
            Matcher hm = Pattern.compile("@([A-Za-z0-9_.]{2,30})").matcher(title);
            if (handle.isEmpty() && hm.find()) handle = hm.group(1);
            int onIdx = title.indexOf(" on ");
            if (onIdx > 0) author = title.substring(0, onIdx).trim();
            if (author.contains("(@")) author = author.substring(0, author.indexOf("(@")).trim();
            if (author.length() > 60) author = author.substring(0, 60).trim();
        }
        if (author.isEmpty()) {
            boolean social = !Platform.WEB.equals(platform) && !Platform.FACEBOOK.equals(platform);
            if (social && !handle.isEmpty()) {
                // displayName 이 @handle 로 표시된다
            } else if (!site.isEmpty()) {
                author = site;
            } else if (handle.isEmpty()) {
                author = Platform.host(url);
            }
        }
        if (handle.isEmpty()) {
            String hp = Platform.handleFromUrl(url);
            if (!hp.isEmpty()) handle = hp;
        }

        // 이미지
        Set<String> imgSet = new LinkedHashSet<>();
        for (String rawImg : imgs) {
            String abs = resolveUrl(base, rawImg);
            if (abs == null || abs.isEmpty() || isGenericImage(abs)) continue;
            imgSet.add(abs);
            if (imgSet.size() >= 8) break;
        }

        out.title = title.length() > 300 ? title.substring(0, 300) : title;
        out.body = body.length() > 8000 ? body.substring(0, 8000) : body;
        out.author = author;
        out.handle = handle;
        out.postedAt = postedAt;
        out.imageUrls = new ArrayList<>(imgSet);
        return out;
    }

    private static String[] parseThreadsTitle(String t) {
        if (t == null || t.isEmpty()) return null;
        String x = t.trim();
        Matcher m = TH_TITLE_KO.matcher(x);
        if (m.matches()) return new String[]{cleanAuthorName(m.group(1)), m.group(2)};
        Matcher m2 = TH_TITLE_EN.matcher(x);
        if (m2.matches()) return new String[]{cleanAuthorName(m2.group(1)), m2.group(2)};
        Matcher m4 = TH_TITLE_AT.matcher(x);
        if (m4.matches()) return new String[]{"", m4.group(1)};
        Matcher m3 = TH_TITLE_ONLY.matcher(x);
        if (m3.matches()) return new String[]{cleanAuthorName(m3.group(1)), ""};
        return null;
    }

    private static String cleanAuthorName(String raw) {
        if (raw == null) return "";
        String a = raw.trim();
        a = a.replaceAll("\\s*\\(@[^)]*\\)", "").trim();
        if (a.length() > 60) a = a.substring(0, 60).trim();
        // 이모지·기호만 있으면 표시 이름으로 쓰지 않는다
        if (!a.matches(".*[A-Za-z0-9\\uAC00-\\uD7A3\\u3040-\\u30FF\\u4E00-\\u9FFF].*")) return "";
        return a;
    }

    /** 반환 배열: {author, handle, caption} */
    private static String[] parseInstagramTitle(String t) {
        if (t == null || t.isEmpty()) return null;
        String x = t.trim();
        Matcher m = IG_TITLE_KO.matcher(x);
        if (m.matches()) return splitIgAuthor(m.group(1), collapse(m.group(2)));
        Matcher m2 = IG_TITLE_EN.matcher(x);
        if (m2.matches()) return splitIgAuthor(m2.group(1), collapse(m2.group(2)));
        return null;
    }

    private static String[] splitIgAuthor(String rawAuthor, String caption) {
        String a = rawAuthor == null ? "" : rawAuthor.trim();
        String handle = "";
        Matcher hm = Pattern.compile("\\(@([A-Za-z0-9_.]+)\\)").matcher(a);
        if (hm.find()) handle = hm.group(1);
        a = a.replaceAll("\\s*\\(@[^)]*\\)", "").trim();
        if (!a.matches(".*[A-Za-z0-9\\uAC00-\\uD7A3\\u3040-\\u30FF\\u4E00-\\u9FFF].*")) a = "";
        return new String[]{a, handle, caption == null ? "" : caption};
    }

    private static String extractQuoted(String s) {
        if (s == null) return "";
        int a = s.indexOf('"');
        int b = s.lastIndexOf('"');
        if (a >= 0 && b > a) return collapse(s.substring(a + 1, b));
        return "";
    }

    private static boolean isGenericTitle(String t) {
        if (t == null) return true;
        String s = t.trim();
        if (s.isEmpty()) return true;
        String l = s.toLowerCase(Locale.ROOT);
        if (l.equals("threads") || l.equals("instagram") || l.equals("facebook")
                || l.equals("login") || l.equals("log in") || l.equals("로그인")) return true;
        if (l.startsWith("threads •") || l.startsWith("threads ·")
                || l.startsWith("instagram •") || l.startsWith("instagram ·")
                || l.startsWith("log in •") || l.startsWith("login •")
                || l.endsWith("• log in") || l.endsWith("· log in")) return true;
        return false;
    }

    private static boolean isGenericDesc(String d) {
        if (d == null) return true;
        String s = d.trim();
        if (s.isEmpty()) return true;
        String l = s.toLowerCase(Locale.ROOT);
        if (l.contains("log in to instagram") || l.contains("create an account or log in")
                || l.contains("see photos and videos from your friends")
                || l.contains("join threads to share ideas")
                || l.contains("log in with your instagram")) return true;
        return false;
    }

    private static boolean isGenericImage(String u) {
        if (u == null) return true;
        String l = u.toLowerCase(Locale.ROOT);
        if (l.startsWith("data:")) return true;
        if (l.contains("static.cdninstagram.com/rsrc") || l.contains("/rsrc.php/")
                || l.contains("static.xx.fbcdn.net") || l.endsWith(".ico")
                || l.contains("twimg.com/emoji") || l.contains("abs.twimg.com/emoji")) return true;
        return false;
    }

    private static long parseDateLoose(String s) {
        if (s == null) return 0;
        String v = s.trim().replaceAll("\\s+", " ");
        if (v.isEmpty()) return 0;
        try {
            Matcher km = Pattern.compile("(\\d{4})년\\s*(\\d{1,2})월\\s*(\\d{1,2})일").matcher(v);
            if (km.find()) {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-M-d HH:mm", Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
                Date d = f.parse(km.group(1) + "-" + km.group(2) + "-" + km.group(3) + " 00:00");
                if (d != null) return d.getTime();
            }
            for (String fmt : new String[]{"MMMM d, yyyy", "MMM d, yyyy"}) {
                try {
                    SimpleDateFormat f = new SimpleDateFormat(fmt, Locale.US);
                    f.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
                    Date d = f.parse(v);
                    if (d != null) return d.getTime();
                } catch (Exception ignore) {
                }
            }
            Matcher ym = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})").matcher(v);
            if (ym.find()) {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-M-d HH:mm", Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
                Date d = f.parse(ym.group(1) + "-" + ym.group(2) + "-" + ym.group(3) + " 00:00");
                if (d != null) return d.getTime();
            }
        } catch (Exception ignore) {
        }
        return 0;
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
