package com.dk.moa;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 로컬 SQLite 저장소: scraps(글) + bookmark_folders(크롬식 계층형 북마크 폴더). */
public class Db extends SQLiteOpenHelper {
    private static final String NAME = "moa.db";
    private static final int VER = 2;
    private static Db inst;

    public static synchronized Db get(Context c) {
        if (inst == null) inst = new Db(c.getApplicationContext());
        return inst;
    }

    private Db(Context c) {
        super(c, NAME, null, VER);
    }

    @Override
    public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE scraps ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "url TEXT NOT NULL DEFAULT '',"
                + "norm_url TEXT NOT NULL DEFAULT '',"
                + "platform TEXT NOT NULL DEFAULT 'web',"
                + "author TEXT NOT NULL DEFAULT '',"
                + "handle TEXT NOT NULL DEFAULT '',"
                + "title TEXT NOT NULL DEFAULT '',"
                + "body TEXT NOT NULL DEFAULT '',"
                + "memo TEXT NOT NULL DEFAULT '',"
                + "tags TEXT NOT NULL DEFAULT '',"
                + "saved_at INTEGER NOT NULL DEFAULT 0,"
                + "posted_at INTEGER NOT NULL DEFAULT 0,"
                + "shared_text TEXT NOT NULL DEFAULT '',"
                + "status TEXT NOT NULL DEFAULT 'ok',"
                + "image_files TEXT NOT NULL DEFAULT '[]',"
                + "image_urls TEXT NOT NULL DEFAULT '[]',"
                + "source_pkg TEXT NOT NULL DEFAULT '',"
                + "is_liked INTEGER NOT NULL DEFAULT 0,"
                + "bookmarked INTEGER NOT NULL DEFAULT 0,"
                + "folder_id INTEGER,"
                + "translated_body TEXT NOT NULL DEFAULT '',"
                + "show_translated INTEGER NOT NULL DEFAULT 0"
                + ")");
        d.execSQL("CREATE INDEX idx_scraps_saved ON scraps(saved_at DESC)");
        d.execSQL("CREATE INDEX idx_scraps_norm ON scraps(norm_url)");
        d.execSQL("CREATE TABLE bookmark_folders ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL,"
                + "parent_id INTEGER,"
                + "sort_order INTEGER NOT NULL DEFAULT 0,"
                + "created_at INTEGER NOT NULL DEFAULT 0"
                + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // v1.0.0 -> v1.0.1: 번역 캐시 컴럼을 추가한다. 기존 데이터는 그대로 보존.
        if (oldVersion < 2) {
            if (!hasColumn(db, "scraps", "translated_body")) {
                db.execSQL("ALTER TABLE scraps ADD COLUMN translated_body TEXT NOT NULL DEFAULT ''");
            }
            if (!hasColumn(db, "scraps", "show_translated")) {
                db.execSQL("ALTER TABLE scraps ADD COLUMN show_translated INTEGER NOT NULL DEFAULT 0");
            }
        }
    }

    private static boolean hasColumn(SQLiteDatabase db, String table, String column) {
        Cursor c = null;
        try {
            c = db.rawQuery("PRAGMA table_info(" + table + ")", null);
            while (c.moveToNext()) {
                if (column.equalsIgnoreCase(c.getString(1))) return true;
            }
        } catch (Exception ignore) {
        } finally {
            if (c != null) c.close();
        }
        return false;
    }

    // ------------------------------------------------------------ scraps
    private ContentValues toValues(Scrap s) {
        ContentValues cv = new ContentValues();
        cv.put("url", nz(s.url));
        cv.put("norm_url", nz(s.normUrl));
        cv.put("platform", nz(s.platform));
        cv.put("author", nz(s.author));
        cv.put("handle", nz(s.handle));
        cv.put("title", nz(s.title));
        cv.put("body", nz(s.body));
        cv.put("memo", nz(s.memo));
        cv.put("tags", nz(s.tags));
        cv.put("saved_at", s.savedAt);
        cv.put("posted_at", s.postedAt);
        cv.put("shared_text", nz(s.sharedText));
        cv.put("status", nz(s.status));
        cv.put("image_files", Scrap.toJsonArray(s.imageFiles));
        cv.put("image_urls", Scrap.toJsonArray(s.imageUrls));
        cv.put("source_pkg", nz(s.sourcePkg));
        cv.put("is_liked", s.liked ? 1 : 0);
        cv.put("bookmarked", s.bookmarked ? 1 : 0);
        cv.put("translated_body", nz(s.translatedBody));
        cv.put("show_translated", s.showTranslated ? 1 : 0);
        if (s.folderId > 0) cv.put("folder_id", s.folderId);
        else cv.putNull("folder_id");
        return cv;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private Scrap fromCursor(Cursor c) {
        Scrap s = new Scrap();
        s.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        s.url = c.getString(c.getColumnIndexOrThrow("url"));
        s.normUrl = c.getString(c.getColumnIndexOrThrow("norm_url"));
        s.platform = c.getString(c.getColumnIndexOrThrow("platform"));
        s.author = c.getString(c.getColumnIndexOrThrow("author"));
        s.handle = c.getString(c.getColumnIndexOrThrow("handle"));
        s.title = c.getString(c.getColumnIndexOrThrow("title"));
        s.body = c.getString(c.getColumnIndexOrThrow("body"));
        s.memo = c.getString(c.getColumnIndexOrThrow("memo"));
        s.tags = c.getString(c.getColumnIndexOrThrow("tags"));
        s.savedAt = c.getLong(c.getColumnIndexOrThrow("saved_at"));
        s.postedAt = c.getLong(c.getColumnIndexOrThrow("posted_at"));
        s.sharedText = c.getString(c.getColumnIndexOrThrow("shared_text"));
        s.status = c.getString(c.getColumnIndexOrThrow("status"));
        s.imageFiles = Scrap.fromJsonArray(c.getString(c.getColumnIndexOrThrow("image_files")));
        s.imageUrls = Scrap.fromJsonArray(c.getString(c.getColumnIndexOrThrow("image_urls")));
        s.sourcePkg = c.getString(c.getColumnIndexOrThrow("source_pkg"));
        s.liked = c.getInt(c.getColumnIndexOrThrow("is_liked")) != 0;
        s.bookmarked = c.getInt(c.getColumnIndexOrThrow("bookmarked")) != 0;
        int fi = c.getColumnIndexOrThrow("folder_id");
        s.folderId = c.isNull(fi) ? 0 : c.getLong(fi);
        int ti = c.getColumnIndex("translated_body");
        s.translatedBody = ti >= 0 ? nz(c.getString(ti)) : "";
        int si = c.getColumnIndex("show_translated");
        s.showTranslated = si >= 0 && c.getInt(si) != 0;
        return s;
    }

    public synchronized long insert(Scrap s) {
        long id = getWritableDatabase().insert("scraps", null, toValues(s));
        s.id = id;
        return id;
    }

    public synchronized void update(Scrap s) {
        getWritableDatabase().update("scraps", toValues(s), "_id=?", new String[]{String.valueOf(s.id)});
    }

    public synchronized List<Scrap> queryAll() {
        List<Scrap> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT * FROM scraps ORDER BY saved_at DESC, _id DESC", null);
        try {
            while (c.moveToNext()) out.add(fromCursor(c));
        } finally {
            c.close();
        }
        return out;
    }

    public synchronized Scrap findById(long id) {
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM scraps WHERE _id=? LIMIT 1",
                new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) return fromCursor(c);
        } finally {
            c.close();
        }
        return null;
    }

    public synchronized Scrap findByNormUrl(String normUrl) {
        if (normUrl == null || normUrl.isEmpty()) return null;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT * FROM scraps WHERE norm_url=? ORDER BY _id ASC LIMIT 1", new String[]{normUrl});
        try {
            if (c.moveToFirst()) return fromCursor(c);
        } finally {
            c.close();
        }
        return null;
    }

    public synchronized Scrap findFingerprint(String platform, String title, String body, long savedAt) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT * FROM scraps WHERE norm_url='' AND platform=? AND title=? AND body=? AND saved_at=? LIMIT 1",
                new String[]{nz(platform), nz(title), nz(body), String.valueOf(savedAt)});
        try {
            if (c.moveToFirst()) return fromCursor(c);
        } finally {
            c.close();
        }
        return null;
    }

    public synchronized void updateLiked(long id, boolean liked) {
        ContentValues cv = new ContentValues();
        cv.put("is_liked", liked ? 1 : 0);
        getWritableDatabase().update("scraps", cv, "_id=?", new String[]{String.valueOf(id)});
    }

    public synchronized void updateStatus(long id, String status) {
        ContentValues cv = new ContentValues();
        cv.put("status", nz(status));
        getWritableDatabase().update("scraps", cv, "_id=?", new String[]{String.valueOf(id)});
    }

    public synchronized void updateTranslation(long id, String translated, boolean showTranslated) {
        ContentValues cv = new ContentValues();
        cv.put("translated_body", nz(translated));
        cv.put("show_translated", showTranslated ? 1 : 0);
        getWritableDatabase().update("scraps", cv, "_id=?", new String[]{String.valueOf(id)});
    }

    public synchronized void updateShowTranslated(long id, boolean showTranslated) {
        ContentValues cv = new ContentValues();
        cv.put("show_translated", showTranslated ? 1 : 0);
        getWritableDatabase().update("scraps", cv, "_id=?", new String[]{String.valueOf(id)});
    }

    public synchronized void updateMemoTags(long id, String memo, String tags) {
        ContentValues cv = new ContentValues();
        cv.put("memo", nz(memo));
        cv.put("tags", nz(tags));
        getWritableDatabase().update("scraps", cv, "_id=?", new String[]{String.valueOf(id)});
    }

    public synchronized void setBookmark(long scrapId, boolean bookmarked, long folderId) {
        ContentValues cv = new ContentValues();
        cv.put("bookmarked", bookmarked ? 1 : 0);
        if (bookmarked && folderId > 0) cv.put("folder_id", folderId);
        else cv.putNull("folder_id");
        getWritableDatabase().update("scraps", cv, "_id=?", new String[]{String.valueOf(scrapId)});
    }

    public synchronized void deleteScrap(long id) {
        SQLiteDatabase d = getWritableDatabase();
        d.delete("scraps", "_id=?", new String[]{String.valueOf(id)});
    }

    public synchronized int count() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM scraps", null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    // ------------------------------------------------------------ bookmark folders
    public static class Folder {
        public long id;
        public String name = "";
        public long parentId = 0; // 0 = 최상위(북마크 루트)
        public long sortOrder = 0;
        public long createdAt = 0;
    }

    public synchronized List<Folder> getFolders() {
        List<Folder> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT _id, name, parent_id, sort_order, created_at FROM bookmark_folders "
                        + "ORDER BY sort_order ASC, created_at ASC, _id ASC", null);
        try {
            while (c.moveToNext()) {
                Folder f = new Folder();
                f.id = c.getLong(0);
                f.name = c.getString(1);
                f.parentId = c.isNull(2) ? 0 : c.getLong(2);
                f.sortOrder = c.getLong(3);
                f.createdAt = c.getLong(4);
                out.add(f);
            }
        } finally {
            c.close();
        }
        return out;
    }

    private boolean siblingNameExists(String name, long parentId, long excludeId) {
        Cursor c;
        if (parentId <= 0) {
            c = getReadableDatabase().rawQuery(
                    "SELECT _id FROM bookmark_folders WHERE parent_id IS NULL AND lower(name)=lower(?) AND _id<>? LIMIT 1",
                    new String[]{name, String.valueOf(excludeId)});
        } else {
            c = getReadableDatabase().rawQuery(
                    "SELECT _id FROM bookmark_folders WHERE parent_id=? AND lower(name)=lower(?) AND _id<>? LIMIT 1",
                    new String[]{String.valueOf(parentId), name, String.valueOf(excludeId)});
        }
        try {
            return c.moveToFirst();
        } finally {
            c.close();
        }
    }

    private long nextSortOrder(long parentId) {
        Cursor c;
        if (parentId <= 0) {
            c = getReadableDatabase().rawQuery(
                    "SELECT COALESCE(MAX(sort_order), 0) FROM bookmark_folders WHERE parent_id IS NULL", null);
        } else {
            c = getReadableDatabase().rawQuery(
                    "SELECT COALESCE(MAX(sort_order), 0) FROM bookmark_folders WHERE parent_id=?",
                    new String[]{String.valueOf(parentId)});
        }
        try {
            return c.moveToFirst() ? c.getLong(0) + 1 : 1;
        } finally {
            c.close();
        }
    }

    /** 같은 부모 아래 중복 이름이 있으면 -1, 빈 이름이면 -2. */
    public synchronized long createFolder(String name, long parentId) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return -2;
        if (n.length() > 60) n = n.substring(0, 60);
        if (siblingNameExists(n, parentId, -1)) return -1;
        ContentValues cv = new ContentValues();
        cv.put("name", n);
        if (parentId > 0) cv.put("parent_id", parentId);
        else cv.putNull("parent_id");
        cv.put("sort_order", nextSortOrder(parentId));
        cv.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insert("bookmark_folders", null, cv);
    }

    /** 백업 복원용: 중복 검사 없이 지정 값으로 생성. */
    public synchronized long insertFolderRaw(String name, long parentId, long sortOrder, long createdAt) {
        ContentValues cv = new ContentValues();
        cv.put("name", nz(name).trim());
        if (parentId > 0) cv.put("parent_id", parentId);
        else cv.putNull("parent_id");
        cv.put("sort_order", sortOrder);
        cv.put("created_at", createdAt > 0 ? createdAt : System.currentTimeMillis());
        return getWritableDatabase().insert("bookmark_folders", null, cv);
    }

    public synchronized Folder findFolder(long id) {
        for (Folder f : getFolders()) if (f.id == id) return f;
        return null;
    }

    public synchronized boolean renameFolder(long id, String newName) {
        String n = newName == null ? "" : newName.trim();
        if (n.isEmpty()) return false;
        if (n.length() > 60) n = n.substring(0, 60);
        Folder f = findFolder(id);
        if (f == null) return false;
        if (siblingNameExists(n, f.parentId, id)) return false;
        ContentValues cv = new ContentValues();
        cv.put("name", n);
        getWritableDatabase().update("bookmark_folders", cv, "_id=?", new String[]{String.valueOf(id)});
        return true;
    }

    public synchronized Set<Long> getDescendantIds(long id) {
        Set<Long> out = new LinkedHashSet<>();
        out.add(id);
        List<Folder> all = getFolders();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Folder f : all) {
                if (!out.contains(f.id) && f.parentId > 0 && out.contains(f.parentId)) {
                    out.add(f.id);
                    changed = true;
                }
            }
        }
        return out;
    }

    /** sameSiblingName 이면 false. 자기 자신/하위 폴더로는 이동 불가. */
    public synchronized boolean moveFolder(long id, long newParentId) {
        if (id == newParentId) return false;
        Folder f = findFolder(id);
        if (f == null) return false;
        if (newParentId > 0) {
            if (findFolder(newParentId) == null) return false;
            if (getDescendantIds(id).contains(newParentId)) return false;
        }
        if (siblingNameExists(f.name, newParentId, id)) return false;
        ContentValues cv = new ContentValues();
        if (newParentId > 0) cv.put("parent_id", newParentId);
        else cv.putNull("parent_id");
        cv.put("sort_order", nextSortOrder(newParentId));
        getWritableDatabase().update("bookmark_folders", cv, "_id=?", new String[]{String.valueOf(id)});
        return true;
    }

    /** 폴더 + 하위 폴더 삭제. 안의 글은 지우지 않고 북마크 최상위(folder_id NULL)로 보존. */
    public synchronized int deleteFolderTree(long id) {
        Set<Long> ids = getDescendantIds(id);
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransaction();
        try {
            for (Long fid : ids) {
                ContentValues cv = new ContentValues();
                cv.putNull("folder_id");
                d.update("scraps", cv, "folder_id=?", new String[]{String.valueOf(fid)});
                d.delete("bookmark_folders", "_id=?", new String[]{String.valueOf(fid)});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        return ids.size();
    }
}
