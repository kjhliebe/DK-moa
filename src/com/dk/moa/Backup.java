package com.dk.moa;

import android.content.Context;
import android.util.Base64;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** JSON 백업/복원 (글 + 이미지 base64 + 좋아요 + 북마크 폴더 트리). 스트리밍 처리. */
public class Backup {
    public static class ExportResult {
        public int count = 0;
        public int images = 0;
    }

    public static class ImportResult {
        public int imported = 0;
        public int skipped = 0;
        public int foldersCreated = 0;
        public String error = null;
    }

    // ------------------------------------------------------------ 폴더 경로 계산
    private static Map<Long, List<String>> buildFolderPaths(List<Db.Folder> folders) {
        Map<Long, Db.Folder> byId = new HashMap<>();
        for (Db.Folder f : folders) byId.put(f.id, f);
        Map<Long, List<String>> paths = new LinkedHashMap<>();
        for (Db.Folder f : folders) {
            List<String> p = new ArrayList<>();
            Db.Folder cur = f;
            int guard = 0;
            while (cur != null && guard++ < 100) {
                p.add(0, cur.name);
                cur = cur.parentId > 0 ? byId.get(cur.parentId) : null;
            }
            paths.put(f.id, p);
        }
        return paths;
    }

    // ------------------------------------------------------------ 내보내기
    public static ExportResult exportJson(Context ctx, OutputStream os) throws IOException {
        Db db = Db.get(ctx);
        List<Scrap> all = db.queryAll();
        List<Db.Folder> folders = db.getFolders();
        Map<Long, List<String>> folderPaths = buildFolderPaths(folders);

        ExportResult res = new ExportResult();
        JsonWriter w = new JsonWriter(new OutputStreamWriter(os, "UTF-8"));
        w.setIndent("  ");
        w.beginObject();
        w.name("app").value("DK moa");
        w.name("format").value(3);
        w.name("exportedAt").value(System.currentTimeMillis());

        w.name("folders");
        w.beginArray();
        for (Db.Folder f : folders) {
            List<String> path = folderPaths.get(f.id);
            if (path == null) continue;
            w.beginObject();
            w.name("path").beginArray();
            for (String seg : path) w.value(seg);
            w.endArray();
            w.name("sortOrder").value(f.sortOrder);
            w.name("createdAt").value(f.createdAt);
            w.endObject();
        }
        w.endArray();

        w.name("scraps");
        w.beginArray();
        for (Scrap s : all) {
            w.beginObject();
            w.name("url").value(s.url);
            w.name("platform").value(s.platform);
            w.name("author").value(s.author);
            w.name("handle").value(s.handle);
            w.name("title").value(s.title);
            w.name("body").value(s.body);
            w.name("translatedBody").value(s.translatedBody == null ? "" : s.translatedBody);
            w.name("showTranslated").value(s.showTranslated);
            w.name("memo").value(s.memo);
            w.name("tags").beginArray();
            for (String t : s.tagList()) w.value(t);
            w.endArray();
            w.name("savedAt").value(s.savedAt);
            w.name("postedAt").value(s.postedAt);
            w.name("sharedText").value(s.sharedText);
            w.name("status").value(s.status);
            w.name("sourcePkg").value(s.sourcePkg);
            w.name("liked").value(s.liked);
            w.name("bookmarked").value(s.bookmarked);
            w.name("folderPath").beginArray();
            List<String> fp = s.folderId > 0 ? folderPaths.get(s.folderId) : null;
            if (fp != null) for (String seg : fp) w.value(seg);
            w.endArray();
            w.name("imageUrls").beginArray();
            for (String u : s.imageUrls) w.value(u == null ? "" : u);
            w.endArray();
            w.name("imageFiles").beginArray();
            for (String fn : s.imageFiles) w.value(fn == null ? "" : fn);
            w.endArray();
            w.name("images");
            w.beginArray();
            for (String fn : s.imageFiles) {
                if (fn == null || fn.isEmpty()) continue;
                File f = ImageStore.file(ctx, fn);
                if (!f.exists() || f.length() == 0) continue;
                byte[] data = readAll(f, 16 * 1024 * 1024);
                if (data == null) continue;
                w.beginObject();
                w.name("name").value(fn);
                w.name("data").value(Base64.encodeToString(data, Base64.NO_WRAP));
                w.endObject();
                res.images++;
            }
            w.endArray();
            w.endObject();
            res.count++;
        }
        w.endArray();
        w.endObject();
        w.flush();
        return res;
    }

    private static byte[] readAll(File f, int max) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            return ImageStore.readLimited(in, max);
        } catch (Exception e) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignore) {}
        }
    }

    // ------------------------------------------------------------ 가져오기
    private static String pathKey(List<String> path) {
        StringBuilder sb = new StringBuilder();
        for (String s : path) {
            if (sb.length() > 0) sb.append('\u0001');
            sb.append(s.trim().toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static long findChildByName(Db db, long parentId, String name) {
        for (Db.Folder f : db.getFolders()) {
            if (f.parentId == parentId && f.name.equalsIgnoreCase(name)) return f.id;
        }
        return 0;
    }

    private static long ensurePath(Db db, Map<String, Long> pathMap, List<String> path, ImportResult res) {
        if (path == null || path.isEmpty()) return 0;
        long parent = 0;
        List<String> built = new ArrayList<>();
        for (String raw : path) {
            String name = raw == null ? "" : raw.trim();
            if (name.isEmpty()) continue;
            built.add(name);
            String key = pathKey(built);
            Long id = pathMap.get(key);
            if (id == null) {
                id = findChildByName(db, parent, name);
                if (id == 0) {
                    long created = db.createFolder(name, parent);
                    if (created > 0) {
                        id = created;
                        res.foldersCreated++;
                    } else {
                        long again = findChildByName(db, parent, name);
                        if (again > 0) id = again;
                    }
                }
                if (id == null || id == 0) return parent;
                pathMap.put(key, id);
            }
            parent = id;
        }
        return parent;
    }

    public static ImportResult importJson(Context ctx, InputStream is) {
        ImportResult res = new ImportResult();
        Db db = Db.get(ctx);
        try {
            Map<String, Long> pathMap = new HashMap<>();
            List<Db.Folder> existingFolders = db.getFolders();
            Map<Long, List<String>> existingPaths = buildFolderPaths(existingFolders);
            for (Db.Folder f : existingFolders) {
                List<String> p = existingPaths.get(f.id);
                if (p != null) pathMap.put(pathKey(p), f.id);
            }
            JsonReader r = new JsonReader(new InputStreamReader(is, "UTF-8"));
            r.setLenient(true);
            r.beginObject();
            while (r.hasNext()) {
                String name = r.nextName();
                if ("folders".equals(name)) {
                    r.beginArray();
                    while (r.hasNext()) {
                        List<String> path = new ArrayList<>();
                        r.beginObject();
                        while (r.hasNext()) {
                            String fn = r.nextName();
                            if ("path".equals(fn)) {
                                r.beginArray();
                                while (r.hasNext()) path.add(r.nextString());
                                r.endArray();
                            } else {
                                r.skipValue();
                            }
                        }
                        r.endObject();
                        ensurePath(db, pathMap, path, res);
                    }
                    r.endArray();
                } else if ("scraps".equals(name)) {
                    r.beginArray();
                    while (r.hasNext()) {
                        importScrap(r, ctx, db, pathMap, res);
                    }
                    r.endArray();
                } else {
                    r.skipValue();
                }
            }
            r.endObject();
            r.close();
        } catch (Exception e) {
            res.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        return res;
    }

    private static void importScrap(JsonReader r, Context ctx, Db db, Map<String, Long> pathMap, ImportResult res)
            throws IOException {
        Scrap s = new Scrap();
        s.status = "ok";
        s.savedAt = System.currentTimeMillis();
        List<String> tags = new ArrayList<>();
        List<String> folderPath = new ArrayList<>();
        List<String> imageUrls = new ArrayList<>();
        List<String> imageFilesRaw = new ArrayList<>();
        Map<String, String> decoded = new HashMap<>();
        boolean urlChecked = false;
        Scrap existing = null;
        boolean urlDuplicate = false;

        r.beginObject();
        while (r.hasNext()) {
            String n = r.nextName();
            if ("url".equals(n)) {
                s.url = nextString(r);
                s.normUrl = ShareParser.normalizeUrl(s.url);
                if (!s.normUrl.isEmpty()) {
                    existing = db.findByNormUrl(s.normUrl);
                    urlDuplicate = existing != null;
                    urlChecked = true;
                }
            } else if ("platform".equals(n)) s.platform = nextString(r);
            else if ("author".equals(n)) s.author = nextString(r);
            else if ("handle".equals(n)) s.handle = nextString(r);
            else if ("title".equals(n)) s.title = nextString(r);
            else if ("body".equals(n)) s.body = nextString(r);
            else if ("translatedBody".equals(n)) s.translatedBody = nextString(r);
            else if ("showTranslated".equals(n)) s.showTranslated = nextBool(r, false);
            else if ("memo".equals(n)) s.memo = nextString(r);
            else if ("savedAt".equals(n)) s.savedAt = nextLong(r, System.currentTimeMillis());
            else if ("postedAt".equals(n)) s.postedAt = nextLong(r, 0);
            else if ("sharedText".equals(n)) s.sharedText = nextString(r);
            else if ("status".equals(n)) s.status = nextString(r);
            else if ("sourcePkg".equals(n)) s.sourcePkg = nextString(r);
            else if ("liked".equals(n)) s.liked = nextBool(r, false);
            else if ("bookmarked".equals(n)) s.bookmarked = nextBool(r, false);
            else if ("tags".equals(n)) {
                if (r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray();
                    while (r.hasNext()) tags.add(nextString(r));
                    r.endArray();
                } else if (r.peek() == JsonToken.STRING) {
                    tags.add(r.nextString());
                } else r.skipValue();
            } else if ("folderPath".equals(n)) {
                if (r.peek() == JsonToken.BEGIN_ARRAY) {
                    r.beginArray();
                    while (r.hasNext()) folderPath.add(nextString(r));
                    r.endArray();
                } else r.skipValue();
            } else if ("imageUrls".equals(n)) {
                readStringArray(r, imageUrls);
            } else if ("imageFiles".equals(n)) {
                readStringArray(r, imageFilesRaw);
            } else if ("images".equals(n)) {
                if (r.peek() != JsonToken.BEGIN_ARRAY) {
                    r.skipValue();
                    continue;
                }
                r.beginArray();
                while (r.hasNext()) {
                    String origName = "";
                    String data = "";
                    r.beginObject();
                    while (r.hasNext()) {
                        String in = r.nextName();
                        if ("name".equals(in)) origName = nextString(r);
                        else if ("data".equals(in)) data = nextString(r);
                        else r.skipValue();
                    }
                    r.endObject();
                    if (!urlDuplicate && !origName.isEmpty() && !data.isEmpty()) {
                        try {
                            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
                            String saved = ImageStore.saveBytes(ctx, bytes);
                            if (saved != null) decoded.put(origName, saved);
                        } catch (Exception ignore) {
                        }
                    }
                }
                r.endArray();
            } else {
                r.skipValue();
            }
        }
        r.endObject();

        s.tags = Scrap.joinTags(tags);
        s.imageUrls = imageUrls;
        // 이미지 파일 배열 정렬
        List<String> alignedFiles = new ArrayList<>();
        int size = imageFilesRaw.size();
        for (int i = 0; i < size; i++) {
            String raw = imageFilesRaw.get(i);
            if (raw == null || raw.isEmpty()) alignedFiles.add("");
            else alignedFiles.add(decoded.containsKey(raw) ? decoded.get(raw) : "");
        }
        // 원래 배열이 없고 images 만 있으면 순서대로 추가
        if (size == 0 && !decoded.isEmpty()) {
            alignedFiles.addAll(decoded.values());
        }
        while (alignedFiles.size() < imageUrls.size()) alignedFiles.add("");
        s.imageFiles = alignedFiles;

        if (!urlChecked) {
            s.normUrl = ShareParser.normalizeUrl(s.url);
            if (!s.normUrl.isEmpty()) {
                existing = db.findByNormUrl(s.normUrl);
                urlDuplicate = existing != null;
            } else {
                existing = db.findFingerprint(s.platform, s.title, s.body, s.savedAt);
                urlDuplicate = existing != null;
            }
        }
        if (urlDuplicate) {
            // 중복은 건너뛰되, 방금 저장한 파일이 있으면 정리
            ImageStore.deleteFiles(ctx, new ArrayList<>(decoded.values()));
            res.skipped++;
            return;
        }
        long folderId = ensurePath(db, pathMap, folderPath, res);
        if (folderId > 0) {
            s.bookmarked = true;
            s.folderId = folderId;
        } else {
            s.folderId = 0;
        }
        db.insert(s);
        res.imported++;
    }

    private static void readStringArray(JsonReader r, List<String> out) throws IOException {
        if (r.peek() == JsonToken.BEGIN_ARRAY) {
            r.beginArray();
            while (r.hasNext()) out.add(nextString(r));
            r.endArray();
        } else {
            r.skipValue();
        }
    }

    private static String nextString(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.NULL) {
            r.nextNull();
            return "";
        }
        if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
        if (t == JsonToken.NUMBER) return String.valueOf(r.nextLong());
        return r.nextString();
    }

    private static long nextLong(JsonReader r, long def) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.NUMBER) return r.nextLong();
        if (t == JsonToken.STRING) {
            try { return Long.parseLong(r.nextString()); } catch (Exception e) { return def; }
        }
        r.skipValue();
        return def;
    }

    private static boolean nextBool(JsonReader r, boolean def) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.BOOLEAN) return r.nextBoolean();
        if (t == JsonToken.NUMBER) return r.nextLong() != 0;
        if (t == JsonToken.STRING) {
            String s = r.nextString();
            return "true".equalsIgnoreCase(s) || "1".equals(s);
        }
        r.skipValue();
        return def;
    }
}
