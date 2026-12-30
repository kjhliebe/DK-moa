package com.dk.moa;

import org.json.JSONArray;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** 비공식 무료 Google 번역 엔드포인트로 외국어 본문을 한국어로 번역한다(실패 시 조용히 null). */
public class Translator {
    private static final String ENDPOINT =
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=ko&dt=t&q=";
    private static final int CHUNK = 1000;

    /** 본문이 한국어 비중이 낮은 외국어(영어·일본어·중국어 등)인지 판단. */
    public static boolean needsTranslation(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.length() < 4) return false;
        int hangul = 0, foreign = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if ((ch >= 0xAC00 && ch <= 0xD7A3) || (ch >= 0x1100 && ch <= 0x11FF)
                    || (ch >= 0x3130 && ch <= 0x318F)) {
                hangul++;
            } else if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                    || (ch >= 0x00C0 && ch <= 0x024F)) {
                foreign++;
            } else if (ch >= 0x3040 && ch <= 0x30FF) {          // 히라가나·가타카나
                foreign++;
            } else if ((ch >= 0x4E00 && ch <= 0x9FFF) || (ch >= 0x3400 && ch <= 0x4DBF)) { // 한자
                foreign++;
            } else if (ch >= 0x0400 && ch <= 0x04FF) {          // 키릴
                foreign++;
            } else if (ch >= 0x0E00 && ch <= 0x0E7F) {          // 태국어
                foreign++;
            }
        }
        int total = hangul + foreign;
        if (total < 4) return false;
        if (hangul == 0) return true;
        return (hangul * 100 / total) < 35;
    }

    /** 한국어 번역 문자열을 돌려준다. 실패하거나 원문과 같으면 null. */
    public static String translateToKorean(String text) {
        if (text == null) return null;
        String src = text.trim();
        if (src.isEmpty()) return null;
        List<String> chunks = splitChunks(src, CHUNK);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            String c = chunks.get(i);
            if (c.trim().isEmpty()) continue;
            Tr tr = translateChunk(c, "auto");
            if (tr != null && tr.detected != null) {
                String dl = tr.detected.toLowerCase(java.util.Locale.ROOT);
                // "This is huge ㅋㅋ" 처럼 한글이 조금 섞이면 auto 가 ko 로 판단해 번역을 안 하는 경우가 있다
                if (dl.startsWith("ko") && hasEnoughLatin(c)) {
                    Tr tr2 = translateChunk(c, "en");
                    if (tr2 != null) tr = tr2;
                }
            }
            if (tr == null || tr.text == null) return null;
            if (out.length() > 0) out.append("\n");
            out.append(tr.text.trim());
        }
        String res = out.toString().trim();
        if (res.isEmpty()) return null;
        if (res.equals(src)) return null; // 원문과 같으면(이미 한국어 등) 저장하지 않음
        return res;
    }

    private static boolean hasEnoughLatin(String s) {
        int latin = 0, hangul = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')) latin++;
            else if ((ch >= 0xAC00 && ch <= 0xD7A3) || (ch >= 0x3130 && ch <= 0x318F)) hangul++;
        }
        return latin >= 4 && latin >= hangul * 2;
    }

    private static List<String> splitChunks(String text, int maxLen) {
        List<String> out = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        StringBuilder cur = new StringBuilder();
        for (String line : lines) {
            while (line.length() > maxLen) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                out.add(line.substring(0, maxLen));
                line = line.substring(maxLen);
            }
            if (cur.length() > 0 && cur.length() + 1 + line.length() > maxLen) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append('\n');
            cur.append(line);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static class Tr {
        String text;
        String detected;
    }

    private static Tr translateChunk(String chunk, String sl) {
        try {
            String url = ENDPOINT.replace("sl=auto", "sl=" + sl) + URLEncoder.encode(chunk, "UTF-8");
            Http.Resp r = Http.get(url, Http.PAGE_UA, 6000, 9000, 300000);
            if (!r.ok() || r.body == null || r.body.isEmpty()) return null;
            JSONArray root = new JSONArray(r.body);
            JSONArray segs = root.optJSONArray(0);
            if (segs == null) return null;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < segs.length(); i++) {
                JSONArray seg = segs.optJSONArray(i);
                if (seg == null) continue;
                String t = seg.optString(0, "");
                if (t != null) sb.append(t);
            }
            String out = sb.toString();
            if (out.isEmpty()) return null;
            Tr tr = new Tr();
            tr.text = out;
            tr.detected = root.optString(2, "");
            return tr;
        } catch (Exception e) {
            return null;
        }
    }
}
