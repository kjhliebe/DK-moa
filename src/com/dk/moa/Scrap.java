package com.dk.moa;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** 저장된 스크랩 1건. */
public class Scrap {
    public long id = 0;
    public String url = "";
    public String normUrl = "";
    public String platform = Platform.WEB;
    public String author = "";
    public String handle = "";
    public String title = "";
    public String body = "";
    public String translatedBody = ""; // 외국어 본문의 한글 번역 캐시(번역 성공 시에만 채움)
    public boolean showTranslated = false; // true 면 카드에 번역을 먼저 보여 준다
    public String memo = "";
    public String tags = "";
    public long savedAt = 0;
    public long postedAt = 0;
    public String sharedText = "";
    public String status = "ok"; // ok | partial | fallback | loading
    public String sourcePkg = "";
    public List<String> imageFiles = new ArrayList<>();
    public List<String> imageUrls = new ArrayList<>();
    public boolean liked = false;
    public boolean bookmarked = false;
    public long folderId = 0; // 0 = 폴더 없음(북마크 최상위 또는 미분류)

    public List<String> tagList() {
        return splitTags(tags);
    }

    public static List<String> splitTags(String s) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (s != null) {
            for (String p : s.split("[,，\\n]")) {
                String t = p.trim();
                while (t.startsWith("#")) t = t.substring(1).trim();
                if (!t.isEmpty()) set.add(t);
            }
        }
        return new ArrayList<>(set);
    }

    public static String normalizeTags(String s) {
        return joinTags(splitTags(s));
    }

    public static String joinTags(Collection<String> col) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (col != null) {
            for (String raw : col) {
                if (raw == null) continue;
                for (String p : raw.split("[,，\\n]")) {
                    String t = p.trim();
                    while (t.startsWith("#")) t = t.substring(1).trim();
                    if (!t.isEmpty()) set.add(t);
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String t : set) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(t);
        }
        return sb.toString();
    }

    public static String toJsonArray(List<String> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (String s : list) arr.put(s == null ? "" : s);
        }
        return arr.toString();
    }

    public static List<String> fromJsonArray(String json) {
        List<String> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                out.add(arr.optString(i, ""));
            }
        } catch (Exception ignore) {
        }
        return out;
    }
}
