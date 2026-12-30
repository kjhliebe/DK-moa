package com.dk.moa;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 숨은(오프스크린) WebView로 앱 쿠키(로그인 세션)를 유지한 채 페이지를 실제로 열어
 * OG 메타 · 본문 DOM 텍스트 · <img>/<video poster> URL 을 추출하고,
 * 이미지 URL이 없으면 대표 영역을 Bitmap 으로 캡처(JPG 썸네일)한다.
 * 메인 스레드를 막지 않도록 호출자는 백그라운드 스레드에서 fetch()를 부른다(내부에서 메인에 post 후 대기).
 */
public class WebFallback {
    public static class Data {
        public String ogTitle = "";
        public String twitterTitle = "";
        public String ogDescription = "";
        public String twitterDescription = "";
        public String ogImage = "";
        public String twitterImage = "";
        public String documentTitle = "";
        public String articleText = "";
        public String bodyText = "";
        public String videoPoster = "";
        public String bestImage = "";
        public List<String> imageUrls = new ArrayList<>();
        public Bitmap screenshot;
    }

    private static WeakReference<Activity> currentActivity = new WeakReference<>(null);
    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static String jsCache = null;

    public static void attachActivity(Activity a) {
        if (a != null) currentActivity = new WeakReference<>(a);
    }

    public static void detachActivity(Activity a) {
        if (currentActivity.get() == a) currentActivity = new WeakReference<>(null);
    }

    /** 백그라운드 스레드에서 호출. 최대 timeoutMs(+정리) 만큼 기다렸다가 결과를 돌려준다. */
    public static Data fetch(Context ctx, String url, int timeoutMs) {
        final Data data = new Data();
        if (ctx == null || url == null || url.isEmpty()) return data;
        boolean locked = false;
        try {
            locked = LOCK.tryLock(timeoutMs + 6000L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return data;
        }
        if (!locked) return data;
        try {
            return fetchInternal(ctx.getApplicationContext(), url, timeoutMs);
        } finally {
            LOCK.unlock();
        }
    }

    private static Data fetchInternal(final Context app, final String url, int timeoutMs) {
        final Data data = new Data();
        final CountDownLatch done = new CountDownLatch(1);
        final boolean[] finished = {false};
        final WebView[] wvRef = new WebView[1];
        final FrameLayout[] boxRef = new FrameLayout[1];
        final Runnable[] extractRef = new Runnable[1];

        final Runnable cleanup = new Runnable() {
            @Override public void run() {
                WebView wv = wvRef[0];
                FrameLayout box = boxRef[0];
                wvRef[0] = null;
                boxRef[0] = null;
                try {
                    if (box != null && box.getParent() instanceof ViewGroup) {
                        ((ViewGroup) box.getParent()).removeView(box);
                    }
                } catch (Throwable ignore) {
                }
                try {
                    if (wv != null) {
                        wv.stopLoading();
                        wv.setWebViewClient(new WebViewClient());
                        wv.loadUrl("about:blank");
                        wv.destroy();
                    }
                } catch (Throwable ignore) {
                }
            }
        };

        final Runnable finish = new Runnable() {
            @Override public void run() {
                if (finished[0]) return;
                finished[0] = true;
                Runnable er = extractRef[0];
                if (er != null) {
                    try { MAIN.removeCallbacks(er); } catch (Throwable ignore) {}
                }
                cleanup.run();
                done.countDown();
            }
        };

        MAIN.post(new Runnable() {
            @Override public void run() {
                try {
                    Activity act = currentActivity.get();
                    Context wctx = act != null ? act : app;
                    WebView wv = new WebView(wctx);
                    wvRef[0] = wv;
                    CookieManager cm = CookieManager.getInstance();
                    cm.setAcceptCookie(true);
                    cm.setAcceptThirdPartyCookies(wv, true);
                    WebSettings s = wv.getSettings();
                    s.setJavaScriptEnabled(true);
                    s.setDomStorageEnabled(true);
                    s.setDatabaseEnabled(true);
                    s.setLoadWithOverviewMode(true);
                    s.setUseWideViewPort(true);
                    s.setMediaPlaybackRequiresUserGesture(false);
                    s.setSupportMultipleWindows(false);
                    s.setJavaScriptCanOpenWindowsAutomatically(false);
                    s.setCacheMode(WebSettings.LOAD_DEFAULT);

                    DisplayMetrics dm = wctx.getResources().getDisplayMetrics();
                    final int w = Math.max(320, dm.widthPixels);
                    final int h = Math.min(Math.max(480, dm.heightPixels), Math.round(w * 1.25f));

                    if (act != null) {
                        try {
                            ViewGroup content = (ViewGroup) act.findViewById(android.R.id.content);
                            FrameLayout box = new FrameLayout(act);
                            box.setAlpha(0.01f); // 화면에는 보이지 않게(레이아웃·렌더링은 유지)
                            box.setClickable(false);
                            box.setFocusable(false);
                            content.addView(box, 0, new FrameLayout.LayoutParams(w, h));
                            box.addView(wv, new FrameLayout.LayoutParams(w, h));
                            boxRef[0] = box;
                        } catch (Throwable ignore) {
                        }
                    }
                    if (wv.getParent() == null) {
                        wv.measure(
                                android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                                android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY));
                        wv.layout(0, 0, w, h);
                    }

                    final Runnable extract = new Runnable() {
                        @Override public void run() {
                            WebView view = wvRef[0];
                            if (view == null || finished[0]) return;
                            final String js = loadJs(app);
                            if (js == null || js.isEmpty()) {
                                finish.run();
                                return;
                            }
                            try {
                                view.evaluateJavascript(js, new ValueCallback<String>() {
                                    @Override public void onReceiveValue(String value) {
                                        try {
                                            parseJsResult(value, data);
                                        } catch (Throwable ignore) {
                                        }
                                        // 이미지 URL이 하나도 없으면 페이지 프레임을 Bitmap으로 캡처
                                        if (data.ogImage.isEmpty() && data.twitterImage.isEmpty()
                                                && data.videoPoster.isEmpty() && data.bestImage.isEmpty()) {
                                            try {
                                                WebView v = wvRef[0];
                                                if (v != null && v.getWidth() > 0 && v.getHeight() > 0) {
                                                    Bitmap bm = Bitmap.createBitmap(v.getWidth(), v.getHeight(),
                                                            Bitmap.Config.ARGB_8888);
                                                    Canvas cvs = new Canvas(bm);
                                                    v.draw(cvs);
                                                    data.screenshot = bm;
                                                }
                                            } catch (Throwable ignore) {
                                            }
                                        }
                                        finish.run();
                                    }
                                });
                            } catch (Throwable t) {
                                finish.run();
                            }
                        }
                    };
                    extractRef[0] = extract;

                    wv.setWebViewClient(new WebViewClient() {
                        @Override public void onPageFinished(WebView view, String u) {
                            if (finished[0]) return;
                            Runnable er = extractRef[0];
                            if (er != null) {
                                try { MAIN.removeCallbacks(er); } catch (Throwable ignore) {}
                                // 페이지 스크립트가 본문·이미지를 그릴 시간을 준 뒤 추출
                                MAIN.postDelayed(er, 1300);
                            }
                        }

                        @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                            if (request != null && request.isForMainFrame()) {
                                Runnable er = extractRef[0];
                                if (er != null) {
                                    try { MAIN.removeCallbacks(er); } catch (Throwable ignore) {}
                                }
                                MAIN.postDelayed(finish, 400);
                            }
                        }
                    });
                    wv.loadUrl(url);

                    // 전체 타임아웃
                    MAIN.postDelayed(finish, timeoutMs);
                } catch (Throwable t) {
                    finish.run();
                }
            }
        });

        try {
            done.await(timeoutMs + 3000L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignore) {
        }
        if (!finished[0]) {
            Runnable er = extractRef[0];
            if (er != null) {
                try { MAIN.removeCallbacks(er); } catch (Throwable ignore) {}
            }
            MAIN.post(finish);
            try { done.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException ignore) {}
        }
        return data;
    }

    private static String loadJs(Context app) {
        if (jsCache != null) return jsCache;
        InputStream in = null;
        try {
            in = app.getResources().openRawResource(R.raw.web_extract);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            jsCache = bos.toString("UTF-8");
            return jsCache;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignore) {}
        }
    }

    private static void parseJsResult(String value, Data d) {
        if (value == null || value.isEmpty() || "null".equals(value)) return;
        String json = value;
        try {
            Object first = new JSONTokener(value).nextValue();
            if (first instanceof String) {
                json = (String) first;
            } else if (first == null) {
                return;
            } else if (first instanceof JSONObject) {
                fill((JSONObject) first, d);
                return;
            }
        } catch (Throwable ignore) {
        }
        try {
            fill(new JSONObject(json), d);
        } catch (Throwable ignore) {
        }
    }

    private static void fill(JSONObject o, Data d) {
        d.ogTitle = o.optString("ogTitle", "");
        d.twitterTitle = o.optString("twitterTitle", "");
        d.ogDescription = o.optString("ogDescription", "");
        d.twitterDescription = o.optString("twitterDescription", "");
        d.ogImage = o.optString("ogImage", "");
        d.twitterImage = o.optString("twitterImage", "");
        d.documentTitle = o.optString("documentTitle", "");
        d.articleText = o.optString("articleText", "");
        d.bodyText = o.optString("bodyText", "");
        d.videoPoster = o.optString("videoPoster", "");
        d.bestImage = o.optString("bestImage", "");
        JSONArray arr = o.optJSONArray("imageUrls");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String u = arr.optString(i, "");
                if (!u.isEmpty()) d.imageUrls.add(u);
            }
        }
    }
}
