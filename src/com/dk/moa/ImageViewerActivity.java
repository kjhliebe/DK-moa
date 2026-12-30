package com.dk.moa;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/** 전체 화면 이미지 뷰어 — 좌우 스와이프/버튼으로 다중 이미지 이동. */
public class ImageViewerActivity extends Activity {
    public static final String EXTRA_FILES = "files";
    public static final String EXTRA_URLS = "urls";
    public static final String EXTRA_INDEX = "index";

    private ArrayList<String> files;
    private ArrayList<String> urls;
    private int index = 0;
    private ImageView image;
    private TextView counter;
    private ImageView prevBtn, nextBtn;
    private GestureDetector detector;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int bg = Ui.col(this, R.color.viewer_bg);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        View dv = getWindow().getDecorView();
        dv.setSystemUiVisibility(dv.getSystemUiVisibility()
                & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        files = getIntent().getStringArrayListExtra(EXTRA_FILES);
        urls = getIntent().getStringArrayListExtra(EXTRA_URLS);
        if (files == null) files = new ArrayList<>();
        if (urls == null) urls = new ArrayList<>();
        index = getIntent().getIntExtra(EXTRA_INDEX, 0);
        if (index < 0) index = 0;
        if (index >= files.size()) index = Math.max(0, files.size() - 1);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);

        image = new ImageView(this);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        image.setLayoutParams(ilp);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(bg);
        root.addView(image);

        ImageView close = new ImageView(this);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
        clp.leftMargin = Ui.dp(this, 8);
        clp.topMargin = Ui.dp(this, 10);
        clp.gravity = Gravity.TOP | Gravity.LEFT;
        close.setLayoutParams(clp);
        close.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        close.setImageResource(R.drawable.ic_close);
        close.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        close.setBackground(Ui.pressedBg(this, Ui.circle(0x55000000)));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        root.addView(close);

        counter = Ui.tv(this, "", 14f, Color.WHITE, true);
        counter.setGravity(Gravity.CENTER);
        counter.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        counter.setBackground(Ui.rounded(0x66000000, Ui.dp(this, 14)));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        tlp.topMargin = Ui.dp(this, 16);
        root.addView(counter, tlp);

        prevBtn = makeArrow(R.drawable.ic_chevron_left, Gravity.LEFT);
        nextBtn = makeArrow(R.drawable.ic_chevron_right, Gravity.RIGHT);
        root.addView(prevBtn);
        root.addView(nextBtn);

        detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > 60 && Math.abs(dx) > Math.abs(dy)) {
                    if (dx < 0) show(index + 1);
                    else show(index - 1);
                    return true;
                }
                return false;
            }
        });
        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return detector.onTouchEvent(event);
            }
        });

        setContentView(root);
        show(index);
    }

    private ImageView makeArrow(int res, int gravity) {
        ImageView iv = new ImageView(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        lp.gravity = gravity | Gravity.CENTER_VERTICAL;
        lp.leftMargin = Ui.dp(this, 8);
        lp.rightMargin = Ui.dp(this, 8);
        iv.setLayoutParams(lp);
        iv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        iv.setImageResource(res);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        iv.setBackground(Ui.pressedBg(this, Ui.circle(0x55000000)));
        iv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (v == prevBtn) show(index - 1);
                else show(index + 1);
            }
        });
        return iv;
    }

    private void show(int newIndex) {
        if (newIndex < 0 || newIndex >= files.size()) return;
        index = newIndex;
        counter.setText((index + 1) + " / " + files.size());
        String lf = index < files.size() ? files.get(index) : "";
        String ru = index < urls.size() ? urls.get(index) : "";
        image.setPadding(0, 0, 0, 0);
        ImageLoader.get().load(image, lf, ru, 1440, 1440, ImageView.ScaleType.FIT_CENTER);
        if (files.size() > 1) {
            prevBtn.setVisibility(index > 0 ? View.VISIBLE : View.INVISIBLE);
            nextBtn.setVisibility(index < files.size() - 1 ? View.VISIBLE : View.INVISIBLE);
        } else {
            prevBtn.setVisibility(View.GONE);
            nextBtn.setVisibility(View.GONE);
        }
    }
}
