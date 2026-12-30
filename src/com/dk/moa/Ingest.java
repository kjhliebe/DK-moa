package com.dk.moa;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** 공유 수신 · '+ 링크 붙여넣기'에서 공통으로 쓰는 저장 + 본문/사진 추출 파이프라인. */
public class Ingest {
    public interface Callback {
        void onDone(String note);
    }

    /**
     * 백그라운드에서 플랫폼 추출 → 이미지 다운로드 → DB 업데이트.
     * scrap 은 이미 DB에 insert 되어 있어야 한다.
     */
    public static void runExtraction(final Context ctx, final Scrap scrap, final List<String> sharedFiles,
                                     final Callback cb) {
        final Context app = ctx.getApplicationContext();
        final Db db = Db.get(app);
        Bg.IO.execute(new Runnable() {
            @Override
            public void run() {
                String extractNote = "";
                try {
                    List<String> files = new ArrayList<>();
                    List<String> urls = new ArrayList<>();
                    if (sharedFiles != null) {
                        for (String f : sharedFiles) {
                            if (f != null && !f.isEmpty()) {
                                files.add(f);
                                urls.add("");
                            }
                        }
                    }
                    if (scrap.url != null && !scrap.url.isEmpty()) {
                        Extractor.Result er = Extractor.extract(scrap.platform, scrap.url);
                        extractNote = er.note == null ? "" : er.note;
                        if (!er.author.isEmpty()) scrap.author = er.author;
                        if (!er.handle.isEmpty()) scrap.handle = er.handle;
                        if (!er.title.isEmpty()) scrap.title = er.title;
                        if (!er.body.isEmpty()) scrap.body = er.body;
                        if (er.postedAt > 0) scrap.postedAt = er.postedAt;
                        List<String> extras = er.imageUrls;
                        int n = Math.min(extras.size(), 8);
                        for (int i = 0; i < n; i++) {
                            String iu = extras.get(i);
                            String saved = ImageStore.download(app, iu, 12 * 1024 * 1024);
                            files.add(saved == null ? "" : saved);
                            urls.add(iu);
                        }
                        if ("ok".equals(er.status)) {
                            scrap.status = "ok";
                        } else if (!scrap.body.isEmpty() || !scrap.title.isEmpty() || files.size() > 0) {
                            scrap.status = "partial";
                        } else {
                            scrap.status = "fallback";
                        }
                    } else {
                        scrap.status = (!scrap.body.isEmpty() || files.size() > 0) ? "ok" : "fallback";
                        extractNote = "이미지";
                    }
                    if (scrap.body.isEmpty() && scrap.title.isEmpty() && files.isEmpty()) {
                        String raw = scrap.sharedText == null ? "" : scrap.sharedText.trim();
                        if (!raw.isEmpty()) scrap.body = raw;
                    }
                    scrap.imageFiles = files;
                    scrap.imageUrls = urls;
                    db.update(scrap);
                } catch (Exception e) {
                    scrap.status = (!scrap.body.isEmpty() || !(sharedFiles == null || sharedFiles.isEmpty()))
                            ? "partial" : "fallback";
                    try { db.update(scrap); } catch (Exception ignore) {}
                }
                final String note = describe(scrap, extractNote);
                if (cb != null) {
                    Bg.ui(new Runnable() {
                        @Override
                        public void run() {
                            cb.onDone(note);
                        }
                    });
                }
            }
        });
    }

    public static int countImages(Scrap s) {
        int c = 0;
        int n = Math.max(s.imageFiles.size(), s.imageUrls.size());
        for (int i = 0; i < n; i++) {
            String f = i < s.imageFiles.size() ? s.imageFiles.get(i) : "";
            String u = i < s.imageUrls.size() ? s.imageUrls.get(i) : "";
            if ((f != null && !f.isEmpty()) || (u != null && !u.isEmpty())) c++;
        }
        return c;
    }

    public static String describe(Scrap s, String extractNote) {
        String pl = Platform.label(s.platform);
        int imgs = countImages(s);
        if ("loading".equals(s.status)) return "내용을 가져오는 중…";
        if ("ok".equals(s.status)) {
            boolean hasText = !s.body.isEmpty() || !s.title.isEmpty();
            if (hasText && imgs > 0) return pl + " · 본문과 사진 " + imgs + "장을 가져왔어요";
            if (hasText) return pl + " · 본문을 가져왔어요";
            if (imgs > 0) return pl + " · 사진 " + imgs + "장을 가져왔어요";
            return pl + " · 저장했어요";
        }
        String why = (extractNote == null || extractNote.isEmpty()) ? "" : extractNote;
        if ("partial".equals(s.status)) {
            return pl + " · 일부만 가져왔어요" + (why.isEmpty() ? "" : " (" + why + ")")
                    + (imgs > 0 ? " · 사진 " + imgs + "장" : "");
        }
        return pl + " · 공유된 내용만 저장했어요" + (why.isEmpty() ? "" : " (" + why + ")");
    }
}
