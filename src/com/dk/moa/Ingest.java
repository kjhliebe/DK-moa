package com.dk.moa;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 공유 수신 · '+ 링크 붙여넣기' · '다시 불러오기'에서 공통으로 쓰는 저장 + 본문/사진/번역 추출 파이프라인. */
public class Ingest {
    public interface Callback {
        void onDone(String note);
    }

    /**
     * 백그라운드에서 플랫폼 추출 → 이미지 다운로드 → 한글 번역 → DB 업데이트.
     * scrap 은 이미 DB에 insert 되어 있어야 한다.
     */
    public static void runExtraction(final Context ctx, final Scrap scrap, final List<String> sharedFiles,
                                     final Callback cb) {
        run(ctx, scrap, sharedFiles, false, cb);
    }

    /** 이미 저장된 글을 원본 URL에서 본문·사진·번역 다시 수집(못 가져온 항목은 기존 값 유지). */
    public static void reExtract(final Context ctx, final Scrap scrap, final Callback cb) {
        run(ctx, scrap, null, true, cb);
    }

    private static void run(final Context ctx, final Scrap scrap, final List<String> sharedFiles,
                            final boolean refresh, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        final Db db = Db.get(app);
        Bg.IO.execute(new Runnable() {
            @Override
            public void run() {
                String extractNote = "";
                try {
                    String prevBody = scrap.body == null ? "" : scrap.body;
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
                        Extractor.Result er = Extractor.extract(app, scrap.platform, scrap.url);
                        extractNote = er.note == null ? "" : er.note;
                        if (refresh) {
                            // 제목은 새 결과대로 교체한다(기존에 남은 "Threads" 같은 빈 제목 제거)
                            scrap.title = er.title;
                            if (!er.body.isEmpty()) scrap.body = er.body;
                            if (!er.author.isEmpty()) scrap.author = er.author;
                            if (!er.handle.isEmpty()) scrap.handle = er.handle;
                            if (er.postedAt > 0) scrap.postedAt = er.postedAt;
                            if (scrap.platform == null || scrap.platform.isEmpty()
                                    || Platform.WEB.equals(scrap.platform)) {
                                String np = Platform.detect(scrap.url);
                                if (np != null && !np.isEmpty()) scrap.platform = np;
                            }
                        } else {
                            if (!er.author.isEmpty()) scrap.author = er.author;
                            if (!er.handle.isEmpty()) scrap.handle = er.handle;
                            if (!er.title.isEmpty()) scrap.title = er.title;
                            if (!er.body.isEmpty()) scrap.body = er.body;
                            if (er.postedAt > 0) scrap.postedAt = er.postedAt;
                        }

                        List<String> newFiles = new ArrayList<>();
                        List<String> newUrls = new ArrayList<>();
                        List<String> extras = er.imageUrls;
                        int n = Math.min(extras.size(), 8);
                        for (int i = 0; i < n; i++) {
                            String iu = extras.get(i);
                            String saved = ImageStore.download(app, iu, 12 * 1024 * 1024);
                            newFiles.add(saved == null ? "" : saved);
                            newUrls.add(iu);
                        }
                        for (String lf : er.localImageFiles) {
                            if (lf != null && !lf.isEmpty()) {
                                newFiles.add(lf);
                                newUrls.add("");
                            }
                        }

                        if (refresh) {
                            boolean newHasMedia = !newFiles.isEmpty() || !newUrls.isEmpty();
                            boolean oldHasLocal = hasLocalFile(scrap.imageFiles);
                            boolean newHasLocal = hasLocalFile(newFiles);
                            if (newHasMedia && (newHasLocal || !oldHasLocal)) {
                                List<String> oldFiles = new ArrayList<>(scrap.imageFiles);
                                files = newFiles;
                                urls = newUrls;
                                for (String of : oldFiles) {
                                    if (of != null && !of.isEmpty() && !newFiles.contains(of)) {
                                        ImageStore.deleteFiles(app, Collections.singletonList(of));
                                    }
                                }
                            } else {
                                // 새 사진을 못 구했으면 기존 사진 유지
                                files = new ArrayList<>(scrap.imageFiles);
                                urls = new ArrayList<>(scrap.imageUrls);
                            }
                        } else {
                            files.addAll(newFiles);
                            urls.addAll(newUrls);
                        }

                        if ("ok".equals(er.status)) {
                            scrap.status = "ok";
                        } else if (!scrap.body.isEmpty() || !scrap.title.isEmpty()
                                || countUrls(files, urls) > 0) {
                            scrap.status = "partial";
                        } else {
                            scrap.status = "fallback";
                        }
                    } else {
                        scrap.status = (!scrap.body.isEmpty() || files.size() > 0) ? "ok" : "fallback";
                        extractNote = "이미지";
                    }
                    if (!refresh && scrap.body.isEmpty() && scrap.title.isEmpty()
                            && files.isEmpty() && urls.isEmpty()) {
                        String raw = scrap.sharedText == null ? "" : scrap.sharedText.trim();
                        if (!raw.isEmpty()) scrap.body = raw;
                    }
                    scrap.imageFiles = files;
                    scrap.imageUrls = urls;

                    // 외국어 본문이면 한글 번역(실패해도 원문 저장은 그대로)
                    String nowBody = scrap.body == null ? "" : scrap.body;
                    if (!refresh || !nowBody.equals(prevBody)) {
                        scrap.translatedBody = "";
                        scrap.showTranslated = false;
                    }
                    if (scrap.translatedBody.isEmpty() && Translator.needsTranslation(nowBody)) {
                        String tr = null;
                        try { tr = Translator.translateToKorean(nowBody); } catch (Throwable ignore) {}
                        if (tr != null && !tr.trim().isEmpty() && !tr.trim().equals(nowBody.trim())) {
                            scrap.translatedBody = tr.trim();
                            scrap.showTranslated = true;
                        }
                    }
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

    private static boolean hasLocalFile(List<String> files) {
        if (files == null) return false;
        for (String f : files) if (f != null && !f.isEmpty()) return true;
        return false;
    }

    private static int countUrls(List<String> files, List<String> urls) {
        int n = Math.max(files.size(), urls.size());
        int c = 0;
        for (int i = 0; i < n; i++) {
            String f = i < files.size() ? files.get(i) : "";
            String u = i < urls.size() ? urls.get(i) : "";
            if ((f != null && !f.isEmpty()) || (u != null && !u.isEmpty())) c++;
        }
        return c;
    }

    public static int countImages(Scrap s) {
        return countUrls(s.imageFiles, s.imageUrls);
    }

    public static String describe(Scrap s, String extractNote) {
        String pl = Platform.label(s.platform);
        int imgs = countImages(s);
        if ("loading".equals(s.status)) return "내용을 가져오는 중…";
        boolean translated = s.showTranslated && s.translatedBody != null && !s.translatedBody.isEmpty();
        if ("ok".equals(s.status)) {
            boolean hasText = !s.body.isEmpty() || !s.title.isEmpty();
            String tr = translated ? " · 한글 번역" : "";
            if (hasText && imgs > 0) return pl + " · 본문과 사진 " + imgs + "장을 가져왔어요" + tr;
            if (hasText) return pl + " · 본문을 가져왔어요" + tr;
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
