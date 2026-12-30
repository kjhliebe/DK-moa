package com.dk.moa;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 공통 UI 헬퍼: dp, 둥근 배경, 단색 선 아이콘 버튼, 칩, 상태바. */
public class Ui {
    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static int col(Context c, int res) {
        return c.getColor(res);
    }

    public static boolean isNight(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    public static GradientDrawable rounded(int fill, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable roundedStroke(int fill, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable g = rounded(fill, radiusPx);
        g.setStroke(strokePx, strokeColor);
        return g;
    }

    public static GradientDrawable circle(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        return g;
    }

    public static Drawable pressedBg(Context c, Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(col(c, R.color.ripple)), content, null);
    }

    public static RippleDrawable rippleMask(Context c, float radiusPx) {
        GradientDrawable mask = rounded(0xFFFFFFFF, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(col(c, R.color.ripple)), null, mask);
    }

    public static void applyBars(Activity a) {
        Window w = a.getWindow();
        int bg = col(a, R.color.bg);
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        View dv = w.getDecorView();
        int flags = dv.getSystemUiVisibility();
        boolean night = isNight(a);
        if (night) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) {
            if (night) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        dv.setSystemUiVisibility(flags);
    }

    public static TextView tv(Context c, CharSequence text, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    public static ImageView icon(Context c, int res, int tint, int sizeDp) {
        ImageView iv = new ImageView(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp));
        iv.setLayoutParams(lp);
        iv.setImageResource(res);
        iv.setImageTintList(ColorStateList.valueOf(tint));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return iv;
    }

    public static ImageView iconButton(Context c, int res, int tint, String desc, View.OnClickListener l) {
        ImageView iv = new ImageView(c);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 42), dp(c, 42)));
        int pad = dp(c, 10);
        iv.setPadding(pad, pad, pad, pad);
        iv.setImageResource(res);
        iv.setImageTintList(ColorStateList.valueOf(tint));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription(desc);
        iv.setBackground(rippleMask(c, dp(c, 21)));
        iv.setClickable(true);
        iv.setFocusable(true);
        if (l != null) iv.setOnClickListener(l);
        return iv;
    }

    public static void setTint(ImageView iv, int color) {
        iv.setImageTintList(ColorStateList.valueOf(color));
    }

    public static TextView pillButton(Context c, String text, boolean primary) {
        TextView t = tv(c, text, 14f, primary ? col(c, R.color.on_accent) : col(c, R.color.text), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 11), dp(c, 16), dp(c, 11));
        int fill = primary ? col(c, R.color.accent) : col(c, R.color.surface_alt);
        t.setBackground(pressedBg(c, rounded(fill, dp(c, 12))));
        t.setClickable(true);
        return t;
    }

    /** 태그 칩 (단색 계열). */
    public static TextView tagChip(Context c, String label, boolean selected) {
        TextView t = tv(c, label, 12f,
                selected ? col(c, R.color.on_accent) : col(c, R.color.accent), selected);
        t.setPadding(dp(c, 9), dp(c, 4), dp(c, 9), dp(c, 4));
        int fill = selected ? col(c, R.color.accent) : col(c, R.color.accent_soft);
        t.setBackground(pressedBg(c, rounded(fill, dp(c, 7))));
        t.setClickable(true);
        return t;
    }

    /** 플랫폼 필터 칩 (아이콘 + 라벨). */
    public static LinearLayout platformChip(Context c, String platformKey, boolean selected) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 11), dp(c, 6), dp(c, 12), dp(c, 6));
        int fg = selected ? col(c, R.color.on_accent) : col(c, R.color.text_dim);
        ImageView ic = new ImageView(c);
        ic.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 14), dp(c, 14)));
        ic.setImageResource(Platform.iconRes(platformKey));
        ic.setImageTintList(ColorStateList.valueOf(fg));
        row.addView(ic);
        TextView t = tv(c, Platform.label(platformKey), 12.5f, fg, selected);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(c, 5);
        row.addView(t, tlp);
        int fill = selected ? col(c, R.color.accent) : col(c, R.color.surface_alt);
        row.setBackground(pressedBg(c, rounded(fill, dp(c, 16))));
        row.setClickable(true);
        return row;
    }

    /** 북마크 폴더 선택 시트/트리용 행: 들여쓰기 + 폴더 아이콘 + 이름 (+ 선택 표시). */
    public static LinearLayout folderRow(Context c, int depth, String name, boolean selected,
                                         boolean showCheck, boolean showMore) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padL = dp(c, 14 + Math.min(depth, 10) * 16);
        row.setPadding(padL, dp(c, 10), dp(c, 12), dp(c, 10));
        int fg = selected ? col(c, R.color.accent) : col(c, R.color.text);
        ImageView ic = new ImageView(c);
        ic.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18)));
        ic.setImageResource(R.drawable.ic_folder);
        ic.setImageTintList(ColorStateList.valueOf(selected ? col(c, R.color.accent) : col(c, R.color.text_dim)));
        row.addView(ic);
        TextView tv = tv(c, name, 14.5f, fg, selected);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(c, 8);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(tv, tlp);
        if (showCheck && selected) {
            ImageView chk = new ImageView(c);
            chk.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 16), dp(c, 16)));
            chk.setImageResource(R.drawable.ic_check);
            chk.setImageTintList(ColorStateList.valueOf(col(c, R.color.accent)));
            row.addView(chk);
        }
        if (selected) {
            row.setBackground(rounded(col(c, R.color.accent_soft), dp(c, 8)));
        }
        return row;
    }

    public static String fmtShort(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("M.d HH:mm", Locale.KOREA).format(new Date(ms));
    }

    public static String fmtFull(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("yyyy년 M월 d일 HH:mm", Locale.KOREA).format(new Date(ms));
    }

    public static String fmtFileStamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmm", Locale.KOREA).format(new Date());
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(col(c, R.color.divider));
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    public static View space(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        return v;
    }
}
