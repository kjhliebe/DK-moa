package com.dk.moa;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 안드로이드 공유 시트(ACTION_SEND) 수신 → 즉시 저장 → 본문/사진 추출 → 빠른 확인 카드. */
public class ShareActivity extends Activity {
    private Db db;
    private Scrap scrap;
    private LinearLayout card;
    private EditText memoEdit;
    private Set<String> selectedTags = new LinkedHashSet<>();
    private boolean duplicateMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = Db.get(this);
        WebFallback.attachActivity(this);
        getWindow().setStatusBarColor(Ui.col(this, R.color.scrim));
        getWindow().setNavigationBarColor(Ui.col(this, R.color.scrim));
        View dv = getWindow().getDecorView();
        dv.setSystemUiVisibility(dv.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            dv.setSystemUiVisibility(dv.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.TRANSPARENT);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, Ui.dp(this, 28), p, Ui.dp(this, 28));
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        card.setBackground(Ui.rounded(Ui.col(this, R.color.surface), Ui.dp(this, 22)));
        card.setElevation(Ui.dp(this, 6));
        wrap.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.addView(wrap);
        setContentView(sv);

        handleIntent(getIntent());
    }

    @Override
    protected void onResume() {
        super.onResume();
        WebFallback.attachActivity(this);
    }

    @Override
    protected void onDestroy() {
        WebFallback.detachActivity(this);
        super.onDestroy();
    }

    private void handleIntent(Intent it) {
        if (it == null) {
            finish();
            return;
        }
        String action = it.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            finish();
            return;
        }
        String text = null;
        CharSequence cs = it.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (cs != null) text = cs.toString();
        if (text == null || text.trim().isEmpty()) {
            CharSequence cs2 = it.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
            if (cs2 != null) text = cs2.toString();
        }
        CharSequence subCs = it.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        String subject = subCs == null ? "" : subCs.toString().trim();
        if (subject.isEmpty()) {
            CharSequence tcs = it.getCharSequenceExtra("android.intent.extra.TITLE");
            if (tcs != null) subject = tcs.toString().trim();
        }

        List<Uri> streamUris = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri u = it.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) streamUris.add(u);
        } else {
            ArrayList<Uri> list = it.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) streamUris.addAll(list);
        }
        if (it.getClipData() != null) {
            for (int i = 0; i < it.getClipData().getItemCount(); i++) {
                Uri u = it.getClipData().getItemAt(i).getUri();
                if (u != null && !streamUris.contains(u)) streamUris.add(u);
            }
        }
        LinkedHashSet<Uri> uniq = new LinkedHashSet<>(streamUris);
        streamUris = new ArrayList<>(uniq);
        if (streamUris.size() > 12) streamUris = new ArrayList<>(streamUris.subList(0, 12));

        String rawText = text == null ? "" : text;
        if (rawText.trim().isEmpty() && streamUris.isEmpty()) {
            Toast.makeText(this, "공유할 내용이 없어요", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        List<String> urls = ShareParser.findUrls(rawText);
        final String url = ShareParser.pickUrl(urls);
        String cleanText = ShareParser.removeUrls(rawText);
        String platform = !url.isEmpty()
                ? Platform.detect(url)
                : (streamUris.isEmpty() ? Platform.OTHER : Platform.IMAGE);
        String norm = ShareParser.normalizeUrl(url);

        if (!norm.isEmpty()) {
            Scrap dup = db.findByNormUrl(norm);
            if (dup != null) {
                renderDuplicate(dup);
                return;
            }
        }

        final Scrap s = new Scrap();
        s.url = url;
        s.normUrl = norm;
        s.platform = platform;
        s.handle = Platform.handleFromUrl(url);
        s.title = (!subject.isEmpty() && !subject.equals(rawText.trim()) && !subject.equals(url))
                ? subject : "";
        s.body = cleanText;
        s.sharedText = rawText;
        s.savedAt = System.currentTimeMillis();
        s.status = "loading";
        try {
            Uri ref = getReferrer();
            s.sourcePkg = ref == null ? "" : ref.toString();
        } catch (Exception ignore) {
        }
        db.insert(s);
        this.scrap = s;
        renderLoading();

        final Context app = getApplicationContext();
        final List<Uri> uris = streamUris;
        Bg.IO.execute(new Runnable() {
            @Override
            public void run() {
                List<String> savedFiles = new ArrayList<>();
                for (Uri uri : uris) {
                    try {
                        InputStream in = getContentResolver().openInputStream(uri);
                        if (in != null) {
                            String name = ImageStore.saveStream(app, in, 16 * 1024 * 1024);
                            if (name != null) savedFiles.add(name);
                        }
                    } catch (Exception ignore) {
                    }
                }
                Ingest.runExtraction(app, s, savedFiles, new Ingest.Callback() {
                    @Override
                    public void onDone(final String note) {
                        if (isFinishing() || isDestroyed()) {
                            Toast.makeText(app, "DK moa에 저장했어요", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Scrap latest = db.findById(s.id);
                        if (latest != null) scrap = latest;
                        renderDone(scrap, note, false);
                    }
                });
            }
        });
    }

    private TextView button(String text, boolean primary) {
        return Ui.pillButton(this, text, primary);
    }

    private void clearCard() {
        card.removeAllViews();
        memoEdit = null;
        selectedTags = new LinkedHashSet<>();
        duplicateMode = false;
    }

    private void renderLoading() {
        clearCard();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.icon(this, R.drawable.ic_bookmark_filled, Ui.col(this, R.color.accent), 20));
        TextView t = Ui.tv(this, "스크랩 저장 중…", 17f, Ui.col(this, R.color.text), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 8);
        head.addView(t, tlp);
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.col(this, R.color.accent)));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        head.addView(pb, plp);
        card.addView(head);

        if (!scrap.url.isEmpty()) {
            TextView u = Ui.tv(this, scrap.url, 12.5f, Ui.col(this, R.color.text_dim), false);
            u.setMaxLines(1);
            u.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.topMargin = Ui.dp(this, 12);
            card.addView(u, ulp);
        }
        TextView n = Ui.tv(this, "본문과 사진을 가져오는 중이에요. 이 화면을 닫아도 저장은 계속돼요.", 12.5f,
                Ui.col(this, R.color.text_faint), false);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(this, 6);
        card.addView(n, nlp);
    }

    private void renderDuplicate(final Scrap existing) {
        clearCard();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.icon(this, R.drawable.ic_bookmark_filled, Ui.col(this, R.color.accent), 22));
        TextView t = Ui.tv(this, "이미 저장한 링크예요", 17f, Ui.col(this, R.color.text), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 8);
        head.addView(t, tlp);
        card.addView(head);

        String sub = Ui.fmtFull(existing.savedAt) + " 저장 · " + Platform.label(existing.platform);
        TextView subTv = Ui.tv(this, sub, 12.5f, Ui.col(this, R.color.text_dim), false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 6);
        card.addView(subTv, slp);

        String preview = !existing.body.isEmpty() ? existing.body : existing.title;
        if (existing.showTranslated && existing.translatedBody != null && !existing.translatedBody.isEmpty()) {
            preview = existing.translatedBody;
        }
        if (!preview.isEmpty()) {
            TextView pv = Ui.tv(this, preview, 13.5f, Ui.col(this, R.color.text_dim), false);
            pv.setMaxLines(3);
            pv.setEllipsize(TextUtils.TruncateAt.END);
            pv.setLineSpacing(Ui.dp(this, 2), 1f);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.topMargin = Ui.dp(this, 10);
            card.addView(pv, plp);
        }

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this, 18);
        TextView editBtn = button("메모 · 태그 수정", true);
        editBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                scrap = existing;
                renderDone(existing, "이미 저장한 링크예요. 메모·태그·북마크 폴더를 수정할 수 있어요.", true);
            }
        });
        btns.addView(editBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView closeBtn = button("닫기", false);
        LinearLayout.LayoutParams cw = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cw.leftMargin = Ui.dp(this, 8);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        btns.addView(closeBtn, cw);
        card.addView(btns, blp);
    }

    private void renderDone(final Scrap s, String note, boolean dupMode) {
        clearCard();
        duplicateMode = dupMode;
        selectedTags = new LinkedHashSet<>(s.tagList());

        // header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.icon(this, R.drawable.ic_bookmark_filled, Ui.col(this, R.color.accent), 22));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(this, 8);
        TextView titleT = Ui.tv(this, dupMode ? "저장된 스크랩" : "저장했어요", 18f, Ui.col(this, R.color.text), true);
        col.addView(titleT);
        TextView noteT = Ui.tv(this, note, 12.5f, Ui.col(this, R.color.text_dim), false);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(this, 3);
        noteT.setLineSpacing(Ui.dp(this, 1), 1f);
        col.addView(noteT, nlp);
        head.addView(col, clp);
        ImageView closeBtn = Ui.iconButton(this, R.drawable.ic_close, Ui.col(this, R.color.text_dim), "닫기",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        saveQuick(s);
                        finish();
                    }
                });
        head.addView(closeBtn);
        card.addView(head);

        // 미리보기
        if (!s.title.isEmpty()) {
            TextView tt = Ui.tv(this, s.title, 14.5f, Ui.col(this, R.color.text), true);
            tt.setMaxLines(2);
            tt.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(tt, lp);
        }
        String previewText = (s.showTranslated && s.translatedBody != null && !s.translatedBody.isEmpty())
                ? s.translatedBody : s.body;
        if (!previewText.isEmpty()) {
            TextView bt = Ui.tv(this, previewText, 13.5f, Ui.col(this, R.color.text), false);
            bt.setMaxLines(3);
            bt.setEllipsize(TextUtils.TruncateAt.END);
            bt.setLineSpacing(Ui.dp(this, 2), 1f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 4);
            card.addView(bt, lp);
        }

        // 썸네일
        List<String> locs = new ArrayList<>(), rems = new ArrayList<>();
        int n = Math.max(s.imageFiles.size(), s.imageUrls.size());
        for (int i = 0; i < n && locs.size() < 6; i++) {
            String lf = i < s.imageFiles.size() ? s.imageFiles.get(i) : "";
            String ru = i < s.imageUrls.size() ? s.imageUrls.get(i) : "";
            if ((lf != null && !lf.isEmpty()) || (ru != null && !ru.isEmpty())) {
                locs.add(lf == null ? "" : lf);
                rems.add(ru == null ? "" : ru);
            }
        }
        if (!locs.isEmpty()) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            int thumb = Ui.dp(this, 66);
            for (int i = 0; i < locs.size(); i++) {
                ImageView iv = new ImageView(this);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(thumb, thumb);
                if (i > 0) ilp.leftMargin = Ui.dp(this, 6);
                iv.setLayoutParams(ilp);
                iv.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
                iv.setClipToOutline(true);
                row.addView(iv);
                ImageLoader.get().load(iv, locs.get(i), rems.get(i), 300, 300);
            }
            hs.addView(row);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(this, 10);
            card.addView(hs, hlp);
        }

        // 한 줄 메모
        card.addView(sectionLabel("한 줄 메모", 14));
        memoEdit = new EditText(this);
        memoEdit.setHint("메모 (선택)");
        memoEdit.setText(s.memo == null ? "" : s.memo);
        memoEdit.setTextSize(14f);
        memoEdit.setTextColor(Ui.col(this, R.color.text));
        memoEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        memoEdit.setBackground(Ui.roundedStroke(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10),
                Ui.col(this, R.color.divider), 1));
        memoEdit.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        memoEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        memoEdit.setMaxLines(3);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(this, 6);
        card.addView(memoEdit, mlp);

        // 태그
        card.addView(sectionLabel("태그", 12));
        LinearLayout tagChipsRow = new LinearLayout(this);
        tagChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        final Set<String> candidates = new LinkedHashSet<>(selectedTags);
        LinkedHashMap<String, Integer> counts = countTags();
        int added = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (added++ >= 8) break;
            candidates.add(e.getKey());
        }
        candidates.add("나중에");
        candidates.add("아이디어");
        candidates.add("레퍼런스");
        final List<String> candList = new ArrayList<>(candidates);
        for (final String tag : candList) {
            final TextView chip = Ui.tagChip(this, "#" + tag, selectedTags.contains(tag));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!selectedTags.remove(tag)) selectedTags.add(tag);
                    applyTagChip(chip, selectedTags.contains(tag), tag);
                }
            });
            tagChipsRow.addView(chip, lp);
        }
        HorizontalScrollView ths = new HorizontalScrollView(this);
        ths.setHorizontalScrollBarEnabled(false);
        ths.addView(tagChipsRow);
        LinearLayout.LayoutParams thlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        thlp.topMargin = Ui.dp(this, 6);
        card.addView(ths, thlp);

        // 북마크 폴더 (선택)
        card.addView(sectionLabel("북마크 폴더 (선택)", 12));
        final TextView folderStatus = Ui.tv(this, "고르지 않으면 '전체'에만 저장돼요.", 12f,
                Ui.col(this, R.color.text_faint), false);
        LinearLayout.LayoutParams fslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fslp.topMargin = Ui.dp(this, 4);
        card.addView(folderStatus, fslp);
        final LinearLayout folderChipsRow = new LinearLayout(this);
        folderChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView fhs = new HorizontalScrollView(this);
        fhs.setHorizontalScrollBarEnabled(false);
        fhs.addView(folderChipsRow);
        LinearLayout.LayoutParams fhlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fhlp.topMargin = Ui.dp(this, 6);
        card.addView(fhs, fhlp);

        // + 새 폴더
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText newFolderEdit = new EditText(this);
        newFolderEdit.setHint("새 폴더 이름");
        newFolderEdit.setTextSize(13f);
        newFolderEdit.setTextColor(Ui.col(this, R.color.text));
        newFolderEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        newFolderEdit.setSingleLine(true);
        newFolderEdit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 9)));
        newFolderEdit.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        addRow.addView(newFolderEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView addBtn = Ui.tv(this, "추가", 13f, Ui.col(this, R.color.accent), true);
        addBtn.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        addBtn.setBackground(Ui.pressedBg(this, Ui.rounded(0, Ui.dp(this, 9))));
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.leftMargin = Ui.dp(this, 6);
        addRow.addView(addBtn, ablp);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = Ui.dp(this, 8);
        card.addView(addRow, arlp);

        buildFolderChips(s, folderChipsRow, folderStatus);

        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = newFolderEdit.getText().toString().trim();
                long nid = db.createFolder(name, 0);
                if (nid == -2) {
                    Toast.makeText(ShareActivity.this, "폴더 이름을 입력해 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (nid == -1) {
                    Toast.makeText(ShareActivity.this, "같은 이름의 폴더가 이미 있어요", Toast.LENGTH_SHORT).show();
                    return;
                }
                newFolderEdit.setText("");
                db.setBookmark(s.id, true, nid);
                s.bookmarked = true;
                s.folderId = nid;
                hideKeyboard(newFolderEdit);
                buildFolderChips(s, folderChipsRow, folderStatus);
                Toast.makeText(ShareActivity.this, "‘" + name + "’ 폴더에 담았어요", Toast.LENGTH_SHORT).show();
            }
        });

        // 버튼
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this, 18);
        TextView doneBtn = button("완료", true);
        doneBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                saveQuick(s);
                finish();
            }
        });
        btns.addView(doneBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (s.url != null && !s.url.isEmpty()) {
            TextView openBtn = button("원문 열기", false);
            LinearLayout.LayoutParams ow = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ow.leftMargin = Ui.dp(this, 8);
            openBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    saveQuick(s);
                    Intent i = new Intent(ShareActivity.this, WebViewActivity.class);
                    i.putExtra(WebViewActivity.EXTRA_URL, s.url);
                    i.putExtra(WebViewActivity.EXTRA_TITLE, !s.title.isEmpty() ? s.title : Platform.label(s.platform));
                    startActivity(i);
                    finish();
                }
            });
            btns.addView(openBtn, ow);
        }
        card.addView(btns, blp);
    }

    private void buildFolderChips(final Scrap s, final LinearLayout container, final TextView status) {
        container.removeAllViews();
        final long currentF = s.bookmarked ? s.folderId : -1;
        if (s.bookmarked) {
            String path = folderPathString(s.folderId);
            status.setText("현재: " + path + " (다시 누르면 해제)");
        } else {
            status.setText("고르지 않으면 '전체'에만 저장돼요.");
        }

        // 최상위 북마크
        TextView rootChip = folderChip("북마크 최상위", s.bookmarked && s.folderId == 0);
        rootChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (s.bookmarked && s.folderId == 0) {
                    db.setBookmark(s.id, false, 0);
                    s.bookmarked = false;
                    s.folderId = 0;
                } else {
                    db.setBookmark(s.id, true, 0);
                    s.bookmarked = true;
                    s.folderId = 0;
                }
                buildFolderChips(s, container, status);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.rightMargin = Ui.dp(this, 6);
        container.addView(rootChip, rlp);

        List<Db.Folder> folders = db.getFolders();
        Map<Long, List<String>> paths = new LinkedHashMap<>();
        Map<Long, Db.Folder> byId = new LinkedHashMap<>();
        for (Db.Folder f : folders) byId.put(f.id, f);
        for (Db.Folder f : folders) {
            List<String> p = new ArrayList<>();
            Db.Folder cur = f;
            int guard = 0;
            while (cur != null && guard++ < 50) {
                p.add(0, cur.name);
                cur = cur.parentId > 0 ? byId.get(cur.parentId) : null;
            }
            paths.put(f.id, p);
        }
        for (final Db.Folder f : folders) {
            List<String> p = paths.get(f.id);
            String label = TextUtils.join(" › ", p == null ? new ArrayList<String>() : p);
            TextView chip = folderChip(label, currentF == f.id);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (s.bookmarked && s.folderId == f.id) {
                        db.setBookmark(s.id, false, 0);
                        s.bookmarked = false;
                        s.folderId = 0;
                    } else {
                        db.setBookmark(s.id, true, f.id);
                        s.bookmarked = true;
                        s.folderId = f.id;
                    }
                    buildFolderChips(s, container, status);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            container.addView(chip, lp);
        }
    }

    private TextView folderChip(String label, boolean selected) {
        TextView t = Ui.tv(this, label, 12f,
                selected ? Ui.col(this, R.color.on_accent) : Ui.col(this, R.color.text_dim), selected);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        int fill = selected ? Ui.col(this, R.color.accent) : Ui.col(this, R.color.surface_alt);
        t.setBackground(Ui.pressedBg(this, Ui.rounded(fill, Ui.dp(this, 14))));
        t.setClickable(true);
        return t;
    }

    private String folderPathString(long folderId) {
        if (folderId <= 0) return "북마크 최상위";
        List<Db.Folder> folders = db.getFolders();
        Map<Long, Db.Folder> byId = new LinkedHashMap<>();
        for (Db.Folder f : folders) byId.put(f.id, f);
        List<String> p = new ArrayList<>();
        Db.Folder cur = byId.get(folderId);
        int guard = 0;
        while (cur != null && guard++ < 50) {
            p.add(0, cur.name);
            cur = cur.parentId > 0 ? byId.get(cur.parentId) : null;
        }
        if (p.isEmpty()) return "북마크";
        return "북마크 › " + TextUtils.join(" › ", p);
    }

    private void applyTagChip(TextView chip, boolean selected, String tag) {
        chip.setText("#" + tag);
        chip.setTextColor(selected ? Ui.col(this, R.color.on_accent) : Ui.col(this, R.color.accent));
        chip.setTypeface(selected
                ? android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                : android.graphics.Typeface.DEFAULT);
        int fill = selected ? Ui.col(this, R.color.accent) : Ui.col(this, R.color.accent_soft);
        chip.setBackground(Ui.pressedBg(this, Ui.rounded(fill, Ui.dp(this, 7))));
    }

    private TextView sectionLabel(String text, int topMarginDp) {
        TextView t = Ui.tv(this, text, 12f, Ui.col(this, R.color.text_dim), true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, topMarginDp);
        t.setLayoutParams(lp);
        return t;
    }

    private LinkedHashMap<String, Integer> countTags() {
        LinkedHashMap<String, Integer> map = new LinkedHashMap<>();
        try {
            for (Scrap s : db.queryAll()) {
                for (String t : s.tagList()) {
                    Integer c = map.get(t);
                    map.put(t, c == null ? 1 : c + 1);
                }
            }
        } catch (Exception ignore) {
        }
        List<Map.Entry<String, Integer>> list = new ArrayList<>(map.entrySet());
        java.util.Collections.sort(list, new java.util.Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                int c = b.getValue().compareTo(a.getValue());
                if (c != 0) return c;
                return a.getKey().compareToIgnoreCase(b.getKey());
            }
        });
        LinkedHashMap<String, Integer> sorted = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : list) sorted.put(e.getKey(), e.getValue());
        return sorted;
    }

    private void saveQuick(Scrap s) {
        String memo = memoEdit != null ? memoEdit.getText().toString().trim() : s.memo;
        String tags = Scrap.joinTags(selectedTags);
        try {
            db.updateMemoTags(s.id, memo, tags);
            s.memo = memo;
            s.tags = tags;
        } catch (Exception ignore) {
        }
    }

    private void hideKeyboard(View v) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Exception ignore) {
        }
    }
}
