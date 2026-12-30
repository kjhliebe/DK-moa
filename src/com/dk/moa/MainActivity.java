package com.dk.moa;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewDatabase;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** DK moa 메인 화면: 전체/좋아요 풀폭 피드 + 크롬식 계층형 북마크 폴더 + 검색·필터·설정. */
public class MainActivity extends Activity {
    private static final int REQ_EXPORT = 2001;
    private static final int REQ_IMPORT = 2002;
    private static final int PAGE_SIZE = 40;

    private Db db;

    private LinearLayout root, appBar, brandBox, searchRow, filterPanel, bottomNav;
    private ImageView backBtn, plusBtn, searchBtn, filterBtn, settingsBtn, clearSearchBtn;
    private TextView brandTv, appTitleTv;
    private View appSpacer;
    private EditText searchEdit;
    private HorizontalScrollView platformScroll, tagScroll;
    private LinearLayout platformRow, tagRow;
    private FrameLayout contentHost;
    private ScrollView feedScroll;
    private LinearLayout feedContainer;
    private final ImageView[] tabIcons = new ImageView[3];
    private final TextView[] tabLabels = new TextView[3];

    // 상태
    private int bottomTab = 0; // 0 전체, 1 좋아요, 2 북마크
    private long bookmarkFolderId = 0;
    private String currentQuery = "";
    private String currentPlatform = Platform.ALL;
    private String currentTag = "";
    private boolean searchOpen = false;
    private boolean filterOpen = false;
    private int renderLimit = PAGE_SIZE;

    // 데이터
    private List<Scrap> allScraps = new ArrayList<>();
    private List<Db.Folder> folders = new ArrayList<>();
    private final Map<Long, Db.Folder> folderById = new HashMap<>();
    private final Map<Long, List<Db.Folder>> folderChildren = new HashMap<>();
    private final Map<Long, Integer> folderSubtreeCount = new HashMap<>();
    private final LinkedHashMap<String, Integer> tagCounts = new LinkedHashMap<>();

    private int screenW;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applyBars(this);
        db = Db.get(this);
        WebFallback.attachActivity(this);
        screenW = getResources().getDisplayMetrics().widthPixels;

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.col(this, R.color.bg));

        buildAppBar();
        buildSearchRow();
        buildFilterPanel();

        contentHost = new FrameLayout(this);
        feedScroll = new ScrollView(this);
        feedScroll.setVerticalScrollBarEnabled(false);
        feedScroll.setBackgroundColor(Ui.col(this, R.color.bg));
        feedContainer = new LinearLayout(this);
        feedContainer.setOrientation(LinearLayout.VERTICAL);
        feedScroll.addView(feedContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentHost.addView(feedScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(contentHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        buildBottomNav();
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        WebFallback.attachActivity(this);
        reloadData();
    }

    @Override
    protected void onDestroy() {
        WebFallback.detachActivity(this);
        super.onDestroy();
    }

    // ============================================================ 레이아웃 구성
    private void buildAppBar() {
        appBar = new LinearLayout(this);
        appBar.setOrientation(LinearLayout.HORIZONTAL);
        appBar.setGravity(Gravity.CENTER_VERTICAL);
        appBar.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        appBar.setBackgroundColor(Ui.col(this, R.color.bg));

        backBtn = Ui.iconButton(this, R.drawable.ic_arrow_back, Ui.col(this, R.color.text), "뒤로",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { goParentFolder(); }
                });
        backBtn.setVisibility(View.GONE);
        appBar.addView(backBtn);

        brandBox = new LinearLayout(this);
        brandBox.setOrientation(LinearLayout.HORIZONTAL);
        brandBox.setGravity(Gravity.CENTER_VERTICAL);
        brandBox.setPadding(Ui.dp(this, 8), 0, 0, 0);
        brandBox.addView(Ui.icon(this, R.drawable.ic_layers, Ui.col(this, R.color.accent), 20));
        brandTv = Ui.tv(this, "DK moa", 21f, Ui.col(this, R.color.text), true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = Ui.dp(this, 6);
        brandBox.addView(brandTv, blp);
        appBar.addView(brandBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        appTitleTv = Ui.tv(this, "북마크", 18f, Ui.col(this, R.color.text), true);
        appTitleTv.setMaxLines(1);
        appTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        atlp.leftMargin = Ui.dp(this, 4);
        appTitleTv.setVisibility(View.GONE);
        appBar.addView(appTitleTv, atlp);

        appSpacer = new View(this);
        appBar.addView(appSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        plusBtn = Ui.iconButton(this, R.drawable.ic_plus, Ui.col(this, R.color.text), "링크 붙여넣기",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showAddLinkDialog(); }
                });
        appBar.addView(plusBtn);
        searchBtn = Ui.iconButton(this, R.drawable.ic_search, Ui.col(this, R.color.text_dim), "검색",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleSearch(); }
                });
        appBar.addView(searchBtn);
        filterBtn = Ui.iconButton(this, R.drawable.ic_filter, Ui.col(this, R.color.text_dim), "필터",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleFilter(); }
                });
        appBar.addView(filterBtn);
        settingsBtn = Ui.iconButton(this, R.drawable.ic_settings, Ui.col(this, R.color.text_dim), "설정",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showSettings(); }
                });
        appBar.addView(settingsBtn);

        root.addView(appBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54)));
    }

    private void buildSearchRow() {
        searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 21)));
        searchRow.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 2), 0);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 42));
        slp.leftMargin = Ui.dp(this, 14);
        slp.rightMargin = Ui.dp(this, 14);
        slp.bottomMargin = Ui.dp(this, 8);
        searchRow.setLayoutParams(slp);

        ImageView ic = new ImageView(this);
        ic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        ic.setImageResource(R.drawable.ic_search);
        ic.setImageTintList(ColorStateList.valueOf(Ui.col(this, R.color.text_dim)));
        searchRow.addView(ic);

        searchEdit = new EditText(this);
        searchEdit.setBackground(null);
        searchEdit.setHint("작성자·본문·메모·태그·링크 검색");
        searchEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        searchEdit.setTextColor(Ui.col(this, R.color.text));
        searchEdit.setTextSize(14.5f);
        searchEdit.setSingleLine(true);
        searchEdit.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchEdit.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 4), 0);
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                currentQuery = s.toString().trim();
                renderLimit = PAGE_SIZE;
                updateChrome();
                render();
            }
        });
        searchRow.addView(searchEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        clearSearchBtn = Ui.iconButton(this, R.drawable.ic_close, Ui.col(this, R.color.text_dim), "검색어 지우기",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { searchEdit.setText(""); }
                });
        clearSearchBtn.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        clearSearchBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        searchRow.addView(clearSearchBtn);
        searchRow.setVisibility(View.GONE);
        root.addView(searchRow);
    }

    private void buildFilterPanel() {
        filterPanel = new LinearLayout(this);
        filterPanel.setOrientation(LinearLayout.VERTICAL);
        filterPanel.setPadding(0, 0, 0, Ui.dp(this, 8));

        platformScroll = new HorizontalScrollView(this);
        platformScroll.setHorizontalScrollBarEnabled(false);
        platformRow = new LinearLayout(this);
        platformRow.setOrientation(LinearLayout.HORIZONTAL);
        platformRow.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        platformScroll.addView(platformRow);
        filterPanel.addView(platformScroll);

        tagScroll = new HorizontalScrollView(this);
        tagScroll.setHorizontalScrollBarEnabled(false);
        tagRow = new LinearLayout(this);
        tagRow.setOrientation(LinearLayout.HORIZONTAL);
        tagRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), 0);
        tagScroll.addView(tagRow);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagScroll.setLayoutParams(tlp);
        filterPanel.addView(tagScroll);

        filterPanel.setVisibility(View.GONE);
        filterPanel.setBackgroundColor(Ui.col(this, R.color.bg));
        root.addView(filterPanel);
    }

    private void buildBottomNav() {
        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.VERTICAL);
        bottomNav.setBackgroundColor(Ui.col(this, R.color.bg));
        bottomNav.addView(Ui.divider(this));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundColor(Ui.col(this, R.color.bg));
        String[] labels = {"전체", "좋아요", "북마크"};
        int[] icons = {R.drawable.ic_layers, R.drawable.ic_heart, R.drawable.ic_bookmark};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 6));
            item.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
            item.setClickable(true);
            ImageView iv = new ImageView(this);
            iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
            iv.setImageResource(icons[i]);
            item.addView(iv);
            TextView tv = Ui.tv(this, labels[i], 10.5f, Ui.col(this, R.color.text_dim), false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(this, 3);
            item.addView(tv, tlp);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(idx); }
            });
            row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabIcons[i] = iv;
            tabLabels[i] = tv;
        }
        bottomNav.addView(row);
        root.addView(bottomNav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ============================================================ 데이터 로딩
    private void reloadData() {
        allScraps = db.queryAll();
        folders = db.getFolders();
        folderById.clear();
        folderChildren.clear();
        for (Db.Folder f : folders) {
            folderById.put(f.id, f);
            List<Db.Folder> kids = folderChildren.get(f.parentId);
            if (kids == null) {
                kids = new ArrayList<>();
                folderChildren.put(f.parentId, kids);
            }
            kids.add(f);
        }
        // 폴더별 서브트리 글 개수
        Map<Long, Integer> direct = new HashMap<>();
        for (Scrap s : allScraps) {
            if (s.bookmarked && s.folderId > 0) {
                Integer c = direct.get(s.folderId);
                direct.put(s.folderId, c == null ? 1 : c + 1);
            }
        }
        folderSubtreeCount.clear();
        computeSubtreeCounts(0, direct);

        // 태그 빈도
        Map<String, Integer> raw = new HashMap<>();
        for (Scrap s : allScraps) {
            for (String t : s.tagList()) {
                Integer c = raw.get(t);
                raw.put(t, c == null ? 1 : c + 1);
            }
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(raw.entrySet());
        Collections.sort(entries, new Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                int c = b.getValue().compareTo(a.getValue());
                if (c != 0) return c;
                return a.getKey().compareToIgnoreCase(b.getKey());
            }
        });
        tagCounts.clear();
        for (Map.Entry<String, Integer> e : entries) tagCounts.put(e.getKey(), e.getValue());
        if (!currentTag.isEmpty() && !tagCounts.containsKey(currentTag)) currentTag = "";

        updateBottomNav();
        updatePlatformChips();
        updateTagChips();
        updateChrome();
        render();
    }

    private int computeSubtreeCounts(long folderId, Map<Long, Integer> direct) {
        int total = 0;
        if (folderId > 0) {
            Integer d = direct.get(folderId);
            total += d == null ? 0 : d;
        }
        List<Db.Folder> kids = folderChildren.get(folderId);
        if (kids != null) {
            for (Db.Folder k : kids) total += computeSubtreeCounts(k.id, direct);
        }
        if (folderId > 0) folderSubtreeCount.put(folderId, total);
        return total;
    }

    // ============================================================ 상단/하단 상태
    private void updateChrome() {
        boolean bookmarkTab = bottomTab == 2;
        boolean inSub = bookmarkTab && bookmarkFolderId != 0;
        if (inSub) {
            backBtn.setVisibility(View.VISIBLE);
            brandBox.setVisibility(View.GONE);
            appTitleTv.setVisibility(View.VISIBLE);
            appTitleTv.setText("북마크");
            appSpacer.setVisibility(View.GONE);
        } else {
            backBtn.setVisibility(View.GONE);
            brandBox.setVisibility(View.VISIBLE);
            appTitleTv.setVisibility(View.GONE);
            appSpacer.setVisibility(View.VISIBLE);
        }
        Ui.setTint(searchBtn, Ui.col(this, (searchOpen || !currentQuery.isEmpty()) ? R.color.accent : R.color.text_dim));
        Ui.setTint(filterBtn, Ui.col(this,
                (!Platform.ALL.equals(currentPlatform) || !currentTag.isEmpty()) ? R.color.accent : R.color.text_dim));
        searchRow.setVisibility(searchOpen ? View.VISIBLE : View.GONE);
        filterPanel.setVisibility(filterOpen ? View.VISIBLE : View.GONE);
    }

    private void updateBottomNav() {
        for (int i = 0; i < 3; i++) {
            boolean sel = bottomTab == i;
            Ui.setTint(tabIcons[i], Ui.col(this, sel ? R.color.accent : R.color.text_dim));
            tabLabels[i].setTextColor(Ui.col(this, sel ? R.color.accent : R.color.text_dim));
            tabLabels[i].setTypeface(sel
                    ? android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    : android.graphics.Typeface.DEFAULT);
        }
    }

    private void updatePlatformChips() {
        platformRow.removeAllViews();
        for (final String key : Platform.FILTER_KEYS) {
            boolean sel = key.equals(currentPlatform);
            LinearLayout chip = Ui.platformChip(this, key, sel);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    currentPlatform = key;
                    renderLimit = PAGE_SIZE;
                    updatePlatformChips();
                    updateChrome();
                    render();
                }
            });
            platformRow.addView(chip, lp);
        }
    }

    private void updateTagChips() {
        tagRow.removeAllViews();
        if (tagCounts.isEmpty()) {
            tagScroll.setVisibility(View.GONE);
            return;
        }
        tagScroll.setVisibility(View.VISIBLE);
        for (final String tag : tagCounts.keySet()) {
            boolean sel = tag.equals(currentTag);
            TextView chip = Ui.tagChip(this, "#" + tag, sel);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    currentTag = tag.equals(currentTag) ? "" : tag;
                    renderLimit = PAGE_SIZE;
                    updateTagChips();
                    updateChrome();
                    render();
                }
            });
            tagRow.addView(chip, lp);
        }
    }

    private void switchTab(int tab) {
        bottomTab = tab;
        if (tab != 2) bookmarkFolderId = 0;
        renderLimit = PAGE_SIZE;
        updateBottomNav();
        updateChrome();
        render();
        feedScroll.scrollTo(0, 0);
    }

    private void openFolder(long id) {
        bookmarkFolderId = id;
        renderLimit = PAGE_SIZE;
        updateChrome();
        render();
        feedScroll.scrollTo(0, 0);
    }

    private void goParentFolder() {
        if (bottomTab != 2 || bookmarkFolderId == 0) return;
        Db.Folder cur = folderById.get(bookmarkFolderId);
        bookmarkFolderId = cur == null ? 0 : cur.parentId;
        renderLimit = PAGE_SIZE;
        updateChrome();
        render();
        feedScroll.scrollTo(0, 0);
    }

    private void toggleSearch() {
        searchOpen = !searchOpen;
        if (searchOpen) {
            searchRow.setVisibility(View.VISIBLE);
            searchEdit.requestFocus();
            searchEdit.postDelayed(new Runnable() {
                @Override public void run() { showKeyboard(searchEdit); }
            }, 120);
        } else {
            hideKeyboard(searchEdit);
            searchEdit.setText("");
            currentQuery = "";
        }
        updateChrome();
        render();
    }

    private void toggleFilter() {
        filterOpen = !filterOpen;
        updateChrome();
    }

    // ============================================================ 렌더링
    private boolean matchesFilters(Scrap s) {
        if (!Platform.ALL.equals(currentPlatform) && !currentPlatform.equals(s.platform)) return false;
        if (!currentTag.isEmpty()) {
            boolean hit = false;
            for (String t : s.tagList()) {
                if (t.equalsIgnoreCase(currentTag)) { hit = true; break; }
            }
            if (!hit) return false;
        }
        if (!currentQuery.isEmpty()) {
            String q = currentQuery.toLowerCase(Locale.ROOT);
            if (!contains(s.title, q) && !contains(s.body, q) && !contains(s.translatedBody, q)
                    && !contains(s.memo, q)
                    && !contains(s.url, q) && !contains(s.author, q) && !contains(s.handle, q)
                    && !contains(s.tags, q) && !contains(s.sharedText, q)) {
                return false;
            }
        }
        return true;
    }

    private static boolean contains(String hay, String needleLower) {
        return hay != null && hay.toLowerCase(Locale.ROOT).contains(needleLower);
    }

    private void render() {
        feedContainer.removeAllViews();
        if (bottomTab == 2) renderBookmarkTab();
        else renderFeed();
    }

    private void renderFeed() {
        List<Scrap> items = new ArrayList<>();
        int scopeTotal = 0;
        for (Scrap s : allScraps) {
            if (bottomTab == 1 && !s.liked) continue;
            scopeTotal++;
            if (matchesFilters(s)) items.add(s);
        }
        if (items.isEmpty()) {
            if (scopeTotal == 0) {
                if (bottomTab == 1) {
                    feedContainer.addView(buildEmpty(R.drawable.ic_heart, "좋아요한 글이 없어요",
                            "피드에서 하트를 눌러 여기에 모아 보세요.", false));
                } else {
                    feedContainer.addView(buildEmpty(R.drawable.ic_layers, "아직 저장한 스크랩이 없어요",
                            "X·인스타·스레드·페북에서 공유를 눌러 ‘DK moa’를 고르거나,\n위 + 버튼으로 링크를 붙여넣어 보세요.", false));
                }
            } else {
                feedContainer.addView(buildEmpty(R.drawable.ic_search, "조건에 맞는 스크랩이 없어요",
                        "검색어나 필터를 지워 보세요.", true));
            }
            return;
        }
        addPostItems(items);
    }

    private void addPostItems(List<Scrap> items) {
        int limit = Math.min(items.size(), renderLimit);
        for (int i = 0; i < limit; i++) {
            feedContainer.addView(buildPostView(items.get(i)));
        }
        if (items.size() > limit) {
            TextView more = Ui.tv(this, "더 보기 (" + (items.size() - limit) + "개 남음)", 14f,
                    Ui.col(this, R.color.accent), true);
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 18));
            more.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
            more.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    renderLimit += PAGE_SIZE;
                    render();
                }
            });
            feedContainer.addView(more, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            feedContainer.addView(Ui.divider(this));
        }
    }

    private View buildEmpty(int iconRes, String title, String sub, boolean reset) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(this, 32), Ui.dp(this, 76), Ui.dp(this, 32), Ui.dp(this, 48));
        box.addView(Ui.icon(this, iconRes, Ui.col(this, R.color.text_faint), 42));
        TextView t = Ui.tv(this, title, 15.5f, Ui.col(this, R.color.text_dim), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 16);
        box.addView(t, tlp);
        TextView s = Ui.tv(this, sub, 13f, Ui.col(this, R.color.text_faint), false);
        s.setGravity(Gravity.CENTER);
        s.setLineSpacing(Ui.dp(this, 3), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 8);
        box.addView(s, slp);
        if (reset) {
            TextView resetTv = Ui.tv(this, "검색·필터 초기화", 13.5f, Ui.col(this, R.color.accent), true);
            resetTv.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            resetTv.setBackground(Ui.pressedBg(this, Ui.rounded(Ui.col(this, R.color.accent_soft), Ui.dp(this, 10))));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(this, 18);
            resetTv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    currentQuery = "";
                    currentPlatform = Platform.ALL;
                    currentTag = "";
                    searchEdit.setText("");
                    renderLimit = PAGE_SIZE;
                    updatePlatformChips();
                    updateTagChips();
                    updateChrome();
                    render();
                }
            });
            box.addView(resetTv, rlp);
        }
        return box;
    }

    // ============================================================ 북마크 탭
    private List<Db.Folder> pathTo(long folderId) {
        List<Db.Folder> path = new ArrayList<>();
        Db.Folder cur = folderId > 0 ? folderById.get(folderId) : null;
        int guard = 0;
        while (cur != null && guard++ < 100) {
            path.add(0, cur);
            cur = cur.parentId > 0 ? folderById.get(cur.parentId) : null;
        }
        return path;
    }

    private String folderPathLabel(long folderId) {
        List<Db.Folder> path = pathTo(folderId);
        if (path.isEmpty()) return "북마크";
        StringBuilder sb = new StringBuilder("북마크");
        for (Db.Folder f : path) sb.append(" › ").append(f.name);
        return sb.toString();
    }

    private Set<Long> subtreeFolderIds(long folderId) {
        Set<Long> ids = new LinkedHashSet<>();
        if (folderId == 0) {
            ids.add(0L);
            for (Db.Folder f : folders) ids.add(f.id);
        } else {
            ids.addAll(db.getDescendantIds(folderId));
        }
        return ids;
    }

    private void renderBookmarkTab() {
        // 1) 브레드크럼
        HorizontalScrollView bhs = new HorizontalScrollView(this);
        bhs.setHorizontalScrollBarEnabled(false);
        LinearLayout brow = new LinearLayout(this);
        brow.setOrientation(LinearLayout.HORIZONTAL);
        brow.setGravity(Gravity.CENTER_VERTICAL);
        brow.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 6));
        List<Db.Folder> path = pathTo(bookmarkFolderId);
        brow.addView(breadcrumbSegment("북마크", path.isEmpty(), new View.OnClickListener() {
            @Override public void onClick(View v) { openFolder(0); }
        }));
        for (final Db.Folder f : path) {
            ImageView sep = new ImageView(this);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(this, 12), Ui.dp(this, 12));
            slp.leftMargin = Ui.dp(this, 3);
            slp.rightMargin = Ui.dp(this, 3);
            sep.setLayoutParams(slp);
            sep.setImageResource(R.drawable.ic_chevron_right);
            sep.setImageTintList(ColorStateList.valueOf(Ui.col(this, R.color.text_faint)));
            brow.addView(sep);
            boolean isLast = f.id == bookmarkFolderId;
            brow.addView(breadcrumbSegment(f.name, isLast, new View.OnClickListener() {
                @Override public void onClick(View v) { openFolder(f.id); }
            }));
        }
        bhs.addView(brow);
        feedContainer.addView(bhs);

        // 2) 액션 줄: + 폴더 추가 / 개수
        LinearLayout act = new LinearLayout(this);
        act.setOrientation(LinearLayout.HORIZONTAL);
        act.setGravity(Gravity.CENTER_VERTICAL);
        act.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 14), Ui.dp(this, 6));
        LinearLayout addFolderBtn = new LinearLayout(this);
        addFolderBtn.setOrientation(LinearLayout.HORIZONTAL);
        addFolderBtn.setGravity(Gravity.CENTER_VERTICAL);
        addFolderBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        addFolderBtn.setBackground(Ui.pressedBg(this, Ui.rounded(0, Ui.dp(this, 10))));
        addFolderBtn.setClickable(true);
        addFolderBtn.addView(Ui.icon(this, R.drawable.ic_plus, Ui.col(this, R.color.accent), 14));
        TextView addTv = Ui.tv(this, "폴더 추가", 13.5f, Ui.col(this, R.color.accent), true);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atlp.leftMargin = Ui.dp(this, 4);
        addFolderBtn.addView(addTv, atlp);
        addFolderBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAddFolderDialog(bookmarkFolderId); }
        });
        act.addView(addFolderBtn);
        View sp = new View(this);
        act.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        int subCount = bookmarkFolderId > 0
                ? (folderSubtreeCount.get(bookmarkFolderId) == null ? 0 : folderSubtreeCount.get(bookmarkFolderId))
                : countRootBookmarks();
        TextView info = Ui.tv(this, "글 " + subCount + "개", 12.5f, Ui.col(this, R.color.text_faint), false);
        act.addView(info);
        feedContainer.addView(act);
        feedContainer.addView(Ui.divider(this));

        // 3) 검색 중이면 폴더+글 검색 결과
        if (!currentQuery.isEmpty()) {
            renderBookmarkSearch();
            return;
        }

        // 4) 하위 폴더
        List<Db.Folder> children = folderChildren.get(bookmarkFolderId);
        boolean hasFolders = children != null && !children.isEmpty();
        if (hasFolders) {
            for (Db.Folder f : children) {
                feedContainer.addView(buildFolderRow(f, false));
                feedContainer.addView(Ui.divider(this));
            }
        }

        // 5) 이 폴더에 담긴 글
        List<Scrap> posts = new ArrayList<>();
        List<Scrap> unfiltered = new ArrayList<>();
        for (Scrap s : allScraps) {
            if (s.bookmarked && s.folderId == bookmarkFolderId) {
                unfiltered.add(s);
                if (matchesFilters(s)) posts.add(s);
            }
        }
        if (posts.isEmpty()) {
            if (!unfiltered.isEmpty()) {
                feedContainer.addView(buildEmpty(R.drawable.ic_search, "조건에 맞는 스크랩이 없어요",
                        "검색어나 필터를 지워 보세요.", true));
            } else if (!hasFolders) {
                if (bookmarkFolderId == 0) {
                    feedContainer.addView(buildEmpty(R.drawable.ic_bookmark, "북마크한 글이 없어요",
                            "피드에서 북마크 아이콘을 눌러 폴더에 담아 보세요.\n위 ‘폴더 추가’로 하위 폴더를 만들 수도 있어요.", false));
                } else {
                    feedContainer.addView(buildEmpty(R.drawable.ic_folder, "이 폴더가 비어 있어요",
                            "피드에서 북마크 아이콘을 눌러 이 폴더에 담아 보세요.\n위 ‘폴더 추가’로 하위 폴더를 만들 수도 있어요.", false));
                }
            } else {
                LinearLayout hintBox = new LinearLayout(this);
                hintBox.setGravity(Gravity.CENTER);
                hintBox.setPadding(Ui.dp(this, 24), Ui.dp(this, 26), Ui.dp(this, 24), Ui.dp(this, 30));
                hintBox.addView(Ui.tv(this, "이 폴더에 담긴 글이 없어요", 13f, Ui.col(this, R.color.text_faint), false));
                feedContainer.addView(hintBox);
            }
            return;
        }
        addPostItems(posts);
    }

    private int countRootBookmarks() {
        int c = 0;
        for (Scrap s : allScraps) if (s.bookmarked && s.folderId == 0) c++;
        return c;
    }

    private TextView breadcrumbSegment(String label, boolean current, View.OnClickListener l) {
        TextView tv = Ui.tv(this, label, 14.5f,
                current ? Ui.col(this, R.color.text) : Ui.col(this, R.color.accent), current);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        if (!current) {
            tv.setBackground(Ui.pressedBg(this, Ui.rounded(0, Ui.dp(this, 6))));
            tv.setOnClickListener(l);
        }
        return tv;
    }

    private void renderBookmarkSearch() {
        String q = currentQuery.toLowerCase(Locale.ROOT);
        Set<Long> subtree = subtreeFolderIds(bookmarkFolderId);

        // 폴더명 검색 (현재 위치의 하위 폴더들)
        List<Db.Folder> matchedFolders = new ArrayList<>();
        for (Db.Folder f : folders) {
            if (f.id != bookmarkFolderId && subtree.contains(f.id)) {
                if (f.name.toLowerCase(Locale.ROOT).contains(q)) matchedFolders.add(f);
            }
        }
        // 담긴 글 검색 (현재 위치 + 하위 폴더 전체)
        List<Scrap> matchedPosts = new ArrayList<>();
        for (Scrap s : allScraps) {
            if (s.bookmarked && subtree.contains(s.folderId) && matchesFilters(s)) {
                matchedPosts.add(s);
            }
        }
        if (matchedFolders.isEmpty() && matchedPosts.isEmpty()) {
            feedContainer.addView(buildEmpty(R.drawable.ic_search, "검색 결과가 없어요",
                    "폴더 이름과 이 위치에 담긴 글에서 찾아봤어요.", true));
            return;
        }
        if (!matchedFolders.isEmpty()) {
            feedContainer.addView(sectionHeader("폴더 " + matchedFolders.size()));
            for (Db.Folder f : matchedFolders) {
                feedContainer.addView(buildFolderRow(f, true));
                feedContainer.addView(Ui.divider(this));
            }
        }
        if (!matchedPosts.isEmpty()) {
            feedContainer.addView(sectionHeader("글 " + matchedPosts.size()));
            addPostItems(matchedPosts);
        }
    }

    private TextView sectionHeader(String text) {
        TextView tv = Ui.tv(this, text, 12f, Ui.col(this, R.color.text_dim), true);
        tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 6));
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private View buildFolderRow(final Db.Folder f, boolean showPath) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 4), Ui.dp(this, 11));
        row.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
        row.setClickable(true);

        ImageView ic = new ImageView(this);
        ic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        ic.setImageResource(R.drawable.ic_folder);
        ic.setImageTintList(ColorStateList.valueOf(Ui.col(this, R.color.text_dim)));
        row.addView(ic);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(this, 12);
        TextView name = Ui.tv(this, f.name, 15f, Ui.col(this, R.color.text), true);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(name);
        String sub;
        if (showPath) {
            sub = folderPathLabel(f.id) + " · 글 " + countInSubtree(f.id) + "개";
        } else {
            int count = folderSubtreeCount.get(f.id) == null ? 0 : folderSubtreeCount.get(f.id);
            int subFolders = folderChildren.get(f.id) == null ? 0 : folderChildren.get(f.id).size();
            sub = "글 " + count + "개" + (subFolders > 0 ? " · 하위 폴더 " + subFolders + "개" : "");
        }
        TextView subTv = Ui.tv(this, sub, 12.5f, Ui.col(this, R.color.text_dim), false);
        subTv.setMaxLines(1);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        col.addView(subTv, stlp);
        row.addView(col, clp);

        final ImageView moreBtn = Ui.iconButton(this, R.drawable.ic_more, Ui.col(this, R.color.text_dim), "더보기",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showFolderMenu(f, v); }
                });
        moreBtn.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        moreBtn.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        row.addView(moreBtn);

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openFolder(f.id); }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showFolderMenu(f, v);
                return true;
            }
        });
        return row;
    }

    private int countInSubtree(long folderId) {
        Integer c = folderSubtreeCount.get(folderId);
        if (c != null) return c;
        int n = 0;
        for (Scrap s : allScraps) if (s.bookmarked && s.folderId == folderId) n++;
        return n;
    }

    // ============================================================ 피드 카드
    private String displayName(Scrap s) {
        if (s.author != null && !s.author.trim().isEmpty()) return s.author.trim();
        if (s.handle != null && !s.handle.trim().isEmpty()) return "@" + s.handle.trim();
        String host = Platform.host(s.url);
        if (!host.isEmpty()) return host;
        if (Platform.IMAGE.equals(s.platform)) return "공유한 이미지";
        return Platform.label(s.platform);
    }

    private String initialOf(String name) {
        if (name == null) return "·";
        String t = name.trim();
        while (t.startsWith("@") || t.startsWith("#")) t = t.substring(1);
        if (t.isEmpty()) return "·";
        return t.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private boolean isLongText(String body) {
        if (body == null) return false;
        if (body.length() > 170) return true;
        int lines = 1;
        for (int i = 0; i < body.length(); i++) if (body.charAt(i) == '\n') lines++;
        return lines > 5;
    }

    private View buildPostView(final Scrap s) {
        final LinearLayout post = new LinearLayout(this);
        post.setOrientation(LinearLayout.VERTICAL);
        post.setBackgroundColor(Ui.col(this, R.color.bg));

        // ---------- 헤더 한 줄 ----------
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 4), 0);

        String displayName = displayName(s);
        TextView avatar = new TextView(this);
        int av = Ui.dp(this, 40);
        avatar.setLayoutParams(new LinearLayout.LayoutParams(av, av));
        avatar.setGravity(Gravity.CENTER);
        avatar.setText(initialOf(displayName));
        avatar.setTextSize(16f);
        avatar.setTextColor(Ui.col(this, R.color.text_dim));
        avatar.setBackground(Ui.circle(Ui.col(this, R.color.surface_alt)));
        avatar.setIncludeFontPadding(false);
        header.addView(avatar);

        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nclp.leftMargin = Ui.dp(this, 10);
        TextView nameTv = Ui.tv(this, displayName, 14.5f, Ui.col(this, R.color.text), true);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameCol.addView(nameTv);
        String saved = Ui.fmtShort(s.savedAt) + " 저장";
        String sub = (s.handle != null && !s.handle.isEmpty()) ? "@" + s.handle + " · " + saved : saved;
        TextView subTv = Ui.tv(this, sub, 12.5f, Ui.col(this, R.color.text_dim), false);
        subTv.setMaxLines(1);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        nameCol.addView(subTv, stlp);
        header.addView(nameCol, nclp);

        ImageView platIcon = new ImageView(this);
        LinearLayout.LayoutParams pilp = new LinearLayout.LayoutParams(Ui.dp(this, 15), Ui.dp(this, 15));
        pilp.leftMargin = Ui.dp(this, 6);
        platIcon.setLayoutParams(pilp);
        platIcon.setImageResource(Platform.iconRes(s.platform));
        platIcon.setImageTintList(ColorStateList.valueOf(Ui.col(this, R.color.text_faint)));
        platIcon.setContentDescription(Platform.label(s.platform));
        header.addView(platIcon);

        ImageView more = Ui.iconButton(this, R.drawable.ic_more, Ui.col(this, R.color.text_dim), "더보기",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showPostMenu(s, v); }
                });
        more.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        more.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        header.addView(more);
        post.addView(header);

        // ---------- 본문 ----------
        LinearLayout bodyBox = new LinearLayout(this);
        bodyBox.setOrientation(LinearLayout.VERTICAL);
        bodyBox.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), 0);
        boolean addedBody = false;
        boolean hasTitle = !s.title.isEmpty() && !s.title.equals(s.body);
        if (hasTitle) {
            TextView ttv = Ui.tv(this, s.title, 15f, Ui.col(this, R.color.text), true);
            ttv.setMaxLines(2);
            ttv.setEllipsize(TextUtils.TruncateAt.END);
            ttv.setLineSpacing(Ui.dp(this, 2), 1f);
            bodyBox.addView(ttv);
            addedBody = true;
        }
        if (!s.body.isEmpty()) {
            final TextView bodyTv = Ui.tv(this, "", 15f, Ui.col(this, R.color.text), false);
            bodyTv.setLineSpacing(Ui.dp(this, 4), 1f);
            if (hasTitle) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 4);
                bodyBox.addView(bodyTv, lp);
            } else {
                bodyBox.addView(bodyTv);
            }
            addedBody = true;

            final boolean[] expanded = {false};
            final TextView moreTv = Ui.tv(this, "더 보기", 13.5f, Ui.col(this, R.color.accent), true);
            moreTv.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 2));
            moreTv.setBackground(Ui.pressedBg(this, Ui.rounded(0, Ui.dp(this, 6))));
            final Runnable[] applyRef = new Runnable[1];
            final Runnable applyBody = new Runnable() {
                @Override public void run() {
                    boolean showTr = s.showTranslated && s.translatedBody != null && !s.translatedBody.isEmpty();
                    String text = showTr ? s.translatedBody : s.body;
                    bodyTv.setText(text);
                    boolean longText = isLongText(text);
                    moreTv.setVisibility(longText ? View.VISIBLE : View.GONE);
                    if (longText && !expanded[0]) {
                        bodyTv.setMaxLines(6);
                        bodyTv.setEllipsize(TextUtils.TruncateAt.END);
                        moreTv.setText("더 보기");
                    } else {
                        bodyTv.setMaxLines(Integer.MAX_VALUE);
                        bodyTv.setEllipsize(null);
                        if (longText) moreTv.setText("접기");
                    }
                }
            };
            applyRef[0] = applyBody;
            moreTv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    expanded[0] = !expanded[0];
                    applyRef[0].run();
                }
            });
            applyBody.run();
            bodyBox.addView(moreTv);

            // 한글 번역 토글: 번역이 있으면 원문/번역 전환, 없으면 '한글 번역' 버튼
            final TextView trBtn = Ui.tv(this, "", 12.5f, Ui.col(this, R.color.accent), true);
            trBtn.setPadding(0, Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 2));
            trBtn.setBackground(Ui.pressedBg(this, Ui.rounded(0, Ui.dp(this, 6))));
            if (s.translatedBody != null && !s.translatedBody.isEmpty()) {
                trBtn.setText(s.showTranslated ? "원문 보기" : "번역 보기");
                trBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        s.showTranslated = !s.showTranslated;
                        db.updateShowTranslated(s.id, s.showTranslated);
                        trBtn.setText(s.showTranslated ? "원문 보기" : "번역 보기");
                        expanded[0] = false;
                        applyRef[0].run();
                    }
                });
            } else if (Translator.needsTranslation(s.body)) {
                trBtn.setText("한글 번역");
                trBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (trBtn.getTag() != null) return;
                        trBtn.setTag("busy");
                        trBtn.setText("번역 중…");
                        final String src = s.body;
                        Bg.IO.execute(new Runnable() {
                            @Override public void run() {
                                final String tr = Translator.translateToKorean(src);
                                Bg.ui(new Runnable() {
                                    @Override public void run() {
                                        if (isFinishing() || isDestroyed()) return;
                                        trBtn.setTag(null);
                                        if (tr != null && !tr.trim().isEmpty() && !tr.trim().equals(src.trim())) {
                                            s.translatedBody = tr.trim();
                                            s.showTranslated = true;
                                            db.updateTranslation(s.id, s.translatedBody, true);
                                            trBtn.setText("원문 보기");
                                            expanded[0] = false;
                                            applyRef[0].run();
                                        } else {
                                            trBtn.setText("한글 번역");
                                            Toast.makeText(MainActivity.this, "번역하지 못했어요", Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                            }
                        });
                    }
                });
            } else {
                trBtn.setVisibility(View.GONE);
            }
            bodyBox.addView(trBtn);
        } else if (hasTitle) {
            // 제목만 표시
        }
        if ("loading".equals(s.status)) {
            TextView ld = Ui.tv(this, "본문과 사진을 가져오는 중이에요…", 13.5f, Ui.col(this, R.color.text_faint), false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 4);
            bodyBox.addView(ld, lp);
            addedBody = true;
        } else if (!addedBody && Ingest.countImages(s) == 0) {
            TextView ld = Ui.tv(this, "본문을 가져오지 못했어요. 원문 열기로 확인해 보세요.", 13.5f,
                    Ui.col(this, R.color.text_faint), false);
            bodyBox.addView(ld);
            addedBody = true;
        }
        if (addedBody) post.addView(bodyBox);

        // ---------- 미디어 (풀폭 가로 스크롤 + 점 인디케이터) ----------
        final List<String> locs = new ArrayList<>();
        final List<String> rems = new ArrayList<>();
        int total = Math.max(s.imageFiles.size(), s.imageUrls.size());
        for (int i = 0; i < total && locs.size() < 10; i++) {
            String lf = i < s.imageFiles.size() ? s.imageFiles.get(i) : "";
            String ru = i < s.imageUrls.size() ? s.imageUrls.get(i) : "";
            if (lf == null) lf = "";
            if (ru == null) ru = "";
            boolean hasLocal = !lf.isEmpty() && ImageStore.file(this, lf).exists();
            boolean hasRemote = !ru.isEmpty();
            if (hasLocal || hasRemote) {
                locs.add(lf);
                rems.add(ru);
            }
        }
        final int count = locs.size();
        if (count > 0) {
            final int mediaH = Math.min(screenW, Ui.dp(this, 440));
            FrameLayout mediaBox = new FrameLayout(this);
            mediaBox.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, mediaH));

            final HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
            hs.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout pages = new LinearLayout(this);
            pages.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < count; i++) {
                FrameLayout page = new FrameLayout(this);
                page.setLayoutParams(new LinearLayout.LayoutParams(screenW, mediaH));
                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                iv.setBackgroundColor(Ui.col(this, R.color.surface_alt));
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setContentDescription("사진 " + (i + 1));
                ImageLoader.get().load(iv, locs.get(i), rems.get(i), screenW, mediaH);
                final int idx = i;
                iv.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openViewer(locs, rems, idx); }
                });
                page.addView(iv);
                pages.addView(page);
            }
            hs.addView(pages);
            mediaBox.addView(hs);

            if (count > 1) {
                LinearLayout pill = new LinearLayout(this);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER);
                pill.setPadding(Ui.dp(this, 7), Ui.dp(this, 5), Ui.dp(this, 7), Ui.dp(this, 5));
                pill.setBackground(Ui.rounded(0x73000000, Ui.dp(this, 12)));
                final List<View> dots = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    View dot = new View(this);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 6), Ui.dp(this, 6));
                    if (i > 0) dlp.leftMargin = Ui.dp(this, 5);
                    dot.setLayoutParams(dlp);
                    dot.setBackground(Ui.circle(i == 0 ? 0xFFFFFFFF : 0x66FFFFFF));
                    dots.add(dot);
                    pill.addView(dot);
                }
                FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                plp.bottomMargin = Ui.dp(this, 12);
                mediaBox.addView(pill, plp);

                hs.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                    @Override public void onScrollChange(View v, int scrollX, int scrollY, int oldX, int oldY) {
                        int page = Math.round(scrollX / (float) screenW);
                        if (page < 0) page = 0;
                        if (page >= dots.size()) page = dots.size() - 1;
                        for (int k = 0; k < dots.size(); k++) {
                            dots.get(k).setBackground(Ui.circle(k == page ? 0xFFFFFFFF : 0x66FFFFFF));
                            dots.get(k).setLayoutParams(dots.get(k).getLayoutParams());
                        }
                    }
                });
            }
            post.addView(mediaBox);
        }

        // ---------- 한 줄 메모 ----------
        if (!s.memo.isEmpty()) {
            LinearLayout memoBox = new LinearLayout(this);
            memoBox.setOrientation(LinearLayout.HORIZONTAL);
            memoBox.setGravity(Gravity.TOP);
            memoBox.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            memoBox.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 9)));
            TextView lbl = Ui.tv(this, "메모", 11.5f, Ui.col(this, R.color.accent), true);
            memoBox.addView(lbl);
            TextView mt = Ui.tv(this, s.memo, 13.5f, Ui.col(this, R.color.text), false);
            mt.setLineSpacing(Ui.dp(this, 2), 1f);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mlp.leftMargin = Ui.dp(this, 8);
            memoBox.addView(mt, mlp);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = Ui.dp(this, 14);
            blp.rightMargin = Ui.dp(this, 14);
            blp.topMargin = Ui.dp(this, 10);
            post.addView(memoBox, blp);
        }

        // ---------- 태그 ----------
        final List<String> tags = s.tagList();
        if (!tags.isEmpty()) {
            LinearLayout tagRow = new LinearLayout(this);
            tagRow.setOrientation(LinearLayout.HORIZONTAL);
            tagRow.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            for (final String tag : tags) {
                TextView chip = Ui.tagChip(this, "#" + tag, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(this, 6);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        currentTag = tag.equalsIgnoreCase(currentTag) ? "" : tag;
                        renderLimit = PAGE_SIZE;
                        updateTagChips();
                        updateChrome();
                        render();
                    }
                });
                tagRow.addView(chip, lp);
            }
            HorizontalScrollView ths = new HorizontalScrollView(this);
            ths.setHorizontalScrollBarEnabled(false);
            ths.addView(tagRow);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(this, 8);
            post.addView(ths, tlp);
        }

        // ---------- 하단 액션 줄 ----------
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 8));

        final ImageView heartBtn = Ui.iconButton(this,
                s.liked ? R.drawable.ic_heart_filled : R.drawable.ic_heart,
                Ui.col(this, s.liked ? R.color.accent : R.color.text_dim),
                s.liked ? "좋아요 취소" : "좋아요", null);
        heartBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                s.liked = !s.liked;
                db.updateLiked(s.id, s.liked);
                heartBtn.setImageResource(s.liked ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
                Ui.setTint(heartBtn, Ui.col(this_(), s.liked ? R.color.accent : R.color.text_dim));
                heartBtn.setContentDescription(s.liked ? "좋아요 취소" : "좋아요");
                if (bottomTab == 1 && !s.liked) {
                    reloadData();
                }
            }
        });
        actions.addView(heartBtn);

        final ImageView bookmarkBtn = Ui.iconButton(this,
                s.bookmarked ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark,
                Ui.col(this, s.bookmarked ? R.color.accent : R.color.text_dim),
                s.bookmarked ? "북마크 편집" : "북마크에 추가", null);
        bookmarkBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                showBookmarkDialog(s, s.bookmarked ? s.folderId : 0);
            }
        });
        actions.addView(bookmarkBtn);

        actions.addView(Ui.iconButton(this, R.drawable.ic_edit, Ui.col(this, R.color.text_dim), "메모·태그 편집",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showEditDialog(s); }
                }));

        if (!s.url.isEmpty()) {
            actions.addView(Ui.iconButton(this, R.drawable.ic_browser, Ui.col(this, R.color.text_dim), "원문 열기",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { openWebView(s); }
                    }));
            actions.addView(Ui.iconButton(this, R.drawable.ic_link, Ui.col(this, R.color.text_dim), "링크 복사",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { copyUrl(s); }
                    }));
            actions.addView(Ui.iconButton(this, R.drawable.ic_refresh, Ui.col(this, R.color.text_dim), "다시 불러오기",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { reExtractScrap(s); }
                    }));
        }
        actions.addView(Ui.iconButton(this, R.drawable.ic_share, Ui.col(this, R.color.text_dim), "다시 공유",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { sharePost(s); }
                }));
        actions.addView(Ui.iconButton(this, R.drawable.ic_delete, Ui.col(this, R.color.text_dim), "삭제",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { confirmDelete(s); }
                }));
        post.addView(actions);

        post.addView(Ui.divider(this));
        return post;
    }

    private Context this_() {
        return this;
    }

    // ============================================================ 동작
    private void openViewer(List<String> locs, List<String> rems, int index) {
        Intent i = new Intent(this, ImageViewerActivity.class);
        i.putStringArrayListExtra(ImageViewerActivity.EXTRA_FILES, new ArrayList<>(locs));
        i.putStringArrayListExtra(ImageViewerActivity.EXTRA_URLS, new ArrayList<>(rems));
        i.putExtra(ImageViewerActivity.EXTRA_INDEX, index);
        try { startActivity(i); } catch (Exception ignore) {}
    }

    private void openWebView(Scrap s) {
        if (s.url == null || s.url.isEmpty()) return;
        Intent i = new Intent(this, WebViewActivity.class);
        i.putExtra(WebViewActivity.EXTRA_URL, s.url);
        i.putExtra(WebViewActivity.EXTRA_TITLE, !s.title.isEmpty() ? s.title : Platform.label(s.platform));
        startActivity(i);
    }

    private void copyUrl(Scrap s) {
        if (s.url == null || s.url.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("url", s.url));
            Toast.makeText(this, "링크를 복사했어요", Toast.LENGTH_SHORT).show();
        }
    }

    private void sharePost(Scrap s) {
        StringBuilder sb = new StringBuilder();
        if (!s.title.isEmpty()) sb.append(s.title).append("\n");
        if (!s.memo.isEmpty()) sb.append(s.memo).append("\n");
        if (!s.url.isEmpty()) {
            sb.append(s.url);
        } else if (!s.body.isEmpty()) {
            String b = s.body.length() > 300 ? s.body.substring(0, 300) + "…" : s.body;
            sb.append(b);
        }
        if (sb.length() == 0) sb.append(Platform.label(s.platform));
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, sb.toString());
        if (!s.title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, s.title);
        try {
            startActivity(Intent.createChooser(send, "DK moa에서 공유"));
        } catch (Exception e) {
            Toast.makeText(this, "공유할 앱을 찾지 못했어요", Toast.LENGTH_SHORT).show();
        }
    }

    private void showPostMenu(final Scrap s, View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        if (!s.url.isEmpty()) popup.getMenu().add(0, 1, 1, "원문 열기");
        if (!s.url.isEmpty()) popup.getMenu().add(0, 2, 2, "URL 복사");
        if (!s.url.isEmpty()) popup.getMenu().add(0, 5, 3, "다시 불러오기");
        popup.getMenu().add(0, 3, 4, "메모 · 태그 편집");
        popup.getMenu().add(0, 4, 5, "삭제");
        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(android.view.MenuItem item) {
                switch (item.getItemId()) {
                    case 1: openWebView(s); return true;
                    case 2: copyUrl(s); return true;
                    case 5: reExtractScrap(s); return true;
                    case 3: showEditDialog(s); return true;
                    case 4: confirmDelete(s); return true;
                }
                return false;
            }
        });
        popup.show();
    }

    /** 원본 URL에서 본문·사진·번역을 다시 가져온다(기존 v1.0.0에 빈 제목·썸네일로 저장된 글 보정용). */
    private void reExtractScrap(final Scrap s) {
        if (s.url == null || s.url.isEmpty()) return;
        s.status = "loading";
        try { db.updateStatus(s.id, "loading"); } catch (Exception ignore) {}
        reloadData();
        Toast.makeText(this, "원본에서 다시 불러오는 중…", Toast.LENGTH_SHORT).show();
        final Context app = getApplicationContext();
        Ingest.reExtract(app, s, new Ingest.Callback() {
            @Override public void onDone(final String note) {
                if (isFinishing() || isDestroyed()) return;
                reloadData();
                Toast.makeText(MainActivity.this, note, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmDelete(final Scrap s) {
        int imgs = Ingest.countImages(s);
        String msg = "이 스크랩" + (imgs > 0 ? "과 캐시된 사진 " + imgs + "장" : "") + "이 함께 지워집니다.";
        new AlertDialog.Builder(this)
                .setTitle("스크랩 삭제")
                .setMessage(msg)
                .setPositiveButton("삭제", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        db.deleteScrap(s.id);
                        ImageStore.deleteFiles(MainActivity.this, s.imageFiles);
                        reloadData();
                        Toast.makeText(MainActivity.this, "삭제했어요", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ============================================================ 메모·태그 편집
    private void showEditDialog(final Scrap s) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 4));

        box.addView(dialogLabel("한 줄 메모", 0));
        final EditText memoEdit = new EditText(this);
        memoEdit.setHint("메모 (선택)");
        memoEdit.setText(s.memo);
        memoEdit.setTextSize(14.5f);
        memoEdit.setTextColor(Ui.col(this, R.color.text));
        memoEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        memoEdit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
        memoEdit.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        memoEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        memoEdit.setMaxLines(4);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(this, 6);
        box.addView(memoEdit, mlp);

        box.addView(dialogLabel("태그 (쉼표로 구분)", 14));
        final EditText tagEdit = new EditText(this);
        tagEdit.setHint("예: 아이디어, 레퍼런스");
        tagEdit.setText(s.tags);
        tagEdit.setTextSize(14.5f);
        tagEdit.setTextColor(Ui.col(this, R.color.text));
        tagEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        tagEdit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
        tagEdit.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        tagEdit.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 6);
        box.addView(tagEdit, tlp);

        if (!tagCounts.isEmpty()) {
            box.addView(dialogLabel("최근 태그", 14));
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            int added = 0;
            for (final String tag : tagCounts.keySet()) {
                if (added++ >= 10) break;
                final TextView chip = Ui.tagChip(this, "#" + tag, containsTag(s.tagList(), tag));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.rightMargin = Ui.dp(this, 6);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        List<String> cur = Scrap.splitTags(tagEdit.getText().toString());
                        boolean has = false;
                        for (int i = 0; i < cur.size(); i++) {
                            if (cur.get(i).equalsIgnoreCase(tag)) {
                                cur.remove(i);
                                has = true;
                                break;
                            }
                        }
                        if (!has) cur.add(tag);
                        tagEdit.setText(Scrap.joinTags(cur));
                        applyChipStyle(chip, !has, tag);
                    }
                });
                chips.addView(chip, clp);
            }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(chips);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(this, 6);
            box.addView(hs, hlp);
        }

        new AlertDialog.Builder(this)
                .setTitle("메모 · 태그")
                .setView(box)
                .setPositiveButton("저장", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String memo = memoEdit.getText().toString().trim();
                        String tags = Scrap.normalizeTags(tagEdit.getText().toString());
                        db.updateMemoTags(s.id, memo, tags);
                        reloadData();
                        Toast.makeText(MainActivity.this, "저장했어요", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private boolean containsTag(List<String> list, String tag) {
        for (String t : list) if (t.equalsIgnoreCase(tag)) return true;
        return false;
    }

    private void applyChipStyle(TextView chip, boolean selected, String tag) {
        chip.setText("#" + tag);
        chip.setTextColor(selected ? Ui.col(this, R.color.on_accent) : Ui.col(this, R.color.accent));
        chip.setTypeface(selected
                ? android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                : android.graphics.Typeface.DEFAULT);
        int fill = selected ? Ui.col(this, R.color.accent) : Ui.col(this, R.color.accent_soft);
        chip.setBackground(Ui.pressedBg(this, Ui.rounded(fill, Ui.dp(this, 7))));
    }

    private TextView dialogLabel(String text, int topDp) {
        TextView tv = Ui.tv(this, text, 12f, Ui.col(this, R.color.text_dim), true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, topDp);
        tv.setLayoutParams(lp);
        return tv;
    }

    // ============================================================ 북마크 편집 시트 (폴더 트리)
    private void showBookmarkDialog(final Scrap s, long initialSelected) {
        final long[] selected = {initialSelected};
        final LinearLayout treeContainer = new LinearLayout(this);
        treeContainer.setOrientation(LinearLayout.VERTICAL);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));

        box.addView(Ui.tv(this, "이 글을 담을 북마크 폴더를 고르세요", 12.5f, Ui.col(this, R.color.text_dim), false));

        final ScrollView treeScroll = new ScrollView(this);
        treeScroll.setVerticalScrollBarEnabled(false);
        treeScroll.addView(treeContainer);
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = Ui.dp(this, 8);
        treeScroll.setLayoutParams(tslp);
        box.addView(treeScroll);

        // 새 폴더 추가 줄
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText newFolderEdit = new EditText(this);
        newFolderEdit.setHint("새 폴더 이름 (최상위에 만들어요)");
        newFolderEdit.setTextSize(13.5f);
        newFolderEdit.setTextColor(Ui.col(this, R.color.text));
        newFolderEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        newFolderEdit.setSingleLine(true);
        newFolderEdit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 9)));
        newFolderEdit.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
        addRow.addView(newFolderEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView addBtn = Ui.tv(this, "추가", 13.5f, Ui.col(this, R.color.accent), true);
        addBtn.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        addBtn.setBackground(Ui.pressedBg(this, Ui.rounded(0, Ui.dp(this, 9))));
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.leftMargin = Ui.dp(this, 6);
        addRow.addView(addBtn, ablp);
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arlp.topMargin = Ui.dp(this, 10);
        box.addView(addRow, arlp);

        final Map<Long, List<Db.Folder>> childMap = new LinkedHashMap<>();
        for (Db.Folder f : db.getFolders()) {
            List<Db.Folder> kids = childMap.get(f.parentId);
            if (kids == null) {
                kids = new ArrayList<>();
                childMap.put(f.parentId, kids);
            }
            kids.add(f);
        }
        final Set<Long> allFolderIds = new HashSet<>();
        for (Db.Folder f : db.getFolders()) allFolderIds.add(f.id);
        int rows = allFolderIds.size() + 1;
        treeScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(this, Math.min(Math.max(rows, 1), 6) * 46 + 4)));
        rebuildBookmarkTree(treeContainer, childMap, selected);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("북마크")
                .setView(box)
                .setPositiveButton("저장", null)
                .setNegativeButton(s.bookmarked ? "북마크 해제" : "", null)
                .setNeutralButton("취소", null)
                .create();
        dialog.show();
        if (!s.bookmarked) {
            Button neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) neg.setVisibility(View.GONE);
        }

        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = newFolderEdit.getText().toString().trim();
                long nid = db.createFolder(name, 0);
                if (nid == -2) {
                    Toast.makeText(MainActivity.this, "폴더 이름을 입력해 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (nid == -1) {
                    Toast.makeText(MainActivity.this, "같은 이름의 폴더가 이미 있어요", Toast.LENGTH_SHORT).show();
                    return;
                }
                newFolderEdit.setText("");
                hideKeyboard(newFolderEdit);
                childMap.clear();
                for (Db.Folder f : db.getFolders()) {
                    List<Db.Folder> kids = childMap.get(f.parentId);
                    if (kids == null) {
                        kids = new ArrayList<>();
                        childMap.put(f.parentId, kids);
                    }
                    kids.add(f);
                }
                selected[0] = nid;
                rebuildBookmarkTree(treeContainer, childMap, selected);
                Toast.makeText(MainActivity.this, "‘" + name + "’ 폴더를 만들었어요", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                db.setBookmark(s.id, true, selected[0]);
                s.bookmarked = true;
                s.folderId = selected[0];
                dialog.dismiss();
                String where = selected[0] > 0 ? folderNameOf(selected[0]) : "북마크";
                Toast.makeText(MainActivity.this, "‘" + where + "’에 북마크했어요", Toast.LENGTH_SHORT).show();
                reloadData();
            }
        });
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                db.setBookmark(s.id, false, 0);
                s.bookmarked = false;
                s.folderId = 0;
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "북마크를 해제했어요", Toast.LENGTH_SHORT).show();
                reloadData();
            }
        });
    }

    private void rebuildBookmarkTree(LinearLayout container, final Map<Long, List<Db.Folder>> childMap,
                                     final long[] selected) {
        container.removeAllViews();
        final LinearLayout rootRow = Ui.folderRow(this, 0, "북마크 최상위", selected[0] == 0, true, false);
        if (selected[0] != 0) rootRow.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
        rootRow.setClickable(true);
        rootRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                selected[0] = 0;
                rebuildBookmarkTree(container, childMap, selected);
            }
        });
        container.addView(rootRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addBookmarkTreeRows(container, childMap, 0, 1, selected);
    }

    private void addBookmarkTreeRows(final LinearLayout container, final Map<Long, List<Db.Folder>> childMap,
                                     long parentId, int depth, final long[] selected) {
        List<Db.Folder> kids = childMap.get(parentId);
        if (kids == null) return;
        for (final Db.Folder f : kids) {
            boolean sel = selected[0] == f.id;
            final LinearLayout row = Ui.folderRow(this, depth, f.name, sel, true, false);
            if (!sel) row.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selected[0] = f.id;
                    rebuildBookmarkTree(container, childMap, selected);
                }
            });
            container.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addBookmarkTreeRows(container, childMap, f.id, depth + 1, selected);
        }
    }

    private String folderNameOf(long id) {
        Db.Folder f = folderById.get(id);
        return f == null ? "북마크" : f.name;
    }

    // ============================================================ 폴더 추가/이름변경/이동/삭제
    private void showAddFolderDialog(final long parentId) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 4));
        if (parentId > 0) {
            TextView sub = Ui.tv(this, "‘" + folderNameOf(parentId) + "’ 폴더 아래에 만들어요", 12.5f,
                    Ui.col(this, R.color.text_dim), false);
            box.addView(sub);
        }
        final EditText edit = new EditText(this);
        edit.setHint("폴더 이름");
        edit.setTextSize(15f);
        edit.setTextColor(Ui.col(this, R.color.text));
        edit.setHintTextColor(Ui.col(this, R.color.text_faint));
        edit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
        edit.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
        edit.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        box.addView(edit, lp);
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("새 폴더")
                .setView(box)
                .setPositiveButton("추가", null)
                .setNegativeButton("취소", null)
                .create();
        dialog.show();
        edit.requestFocus();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = edit.getText().toString().trim();
                long id = db.createFolder(name, parentId);
                if (id == -2) {
                    Toast.makeText(MainActivity.this, "폴더 이름을 입력해 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (id == -1) {
                    Toast.makeText(MainActivity.this, "같은 이름의 폴더가 이미 있어요", Toast.LENGTH_SHORT).show();
                    return;
                }
                hideKeyboard(edit);
                dialog.dismiss();
                reloadData();
                Toast.makeText(MainActivity.this, "‘" + name + "’ 폴더를 만들었어요", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showFolderMenu(final Db.Folder f, View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 11, 1, "이름 변경");
        popup.getMenu().add(0, 12, 2, "이동");
        popup.getMenu().add(0, 13, 3, "폴더 삭제");
        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(android.view.MenuItem item) {
                switch (item.getItemId()) {
                    case 11: showRenameFolderDialog(f); return true;
                    case 12: showMoveFolderDialog(f); return true;
                    case 13: showDeleteFolderDialog(f); return true;
                }
                return false;
            }
        });
        popup.show();
    }

    private void showRenameFolderDialog(final Db.Folder f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 4));
        final EditText edit = new EditText(this);
        edit.setText(f.name);
        edit.setTextSize(15f);
        edit.setTextColor(Ui.col(this, R.color.text));
        edit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
        edit.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
        edit.setSingleLine(true);
        box.addView(edit);
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("폴더 이름 변경")
                .setView(box)
                .setPositiveButton("저장", null)
                .setNegativeButton("취소", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = edit.getText().toString().trim();
                if (name.isEmpty()) {
                    Toast.makeText(MainActivity.this, "폴더 이름을 입력해 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = db.renameFolder(f.id, name);
                if (!ok) {
                    Toast.makeText(MainActivity.this, "같은 이름의 폴더가 이미 있어요", Toast.LENGTH_SHORT).show();
                    return;
                }
                hideKeyboard(edit);
                dialog.dismiss();
                reloadData();
                Toast.makeText(MainActivity.this, "이름을 바꿨어요", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showMoveFolderDialog(final Db.Folder f) {
        final long[] selected = {f.parentId};
        final Set<Long> excluded = db.getDescendantIds(f.id);
        final Map<Long, List<Db.Folder>> childMap = new LinkedHashMap<>();
        for (Db.Folder x : db.getFolders()) {
            List<Db.Folder> kids = childMap.get(x.parentId);
            if (kids == null) {
                kids = new ArrayList<>();
                childMap.put(x.parentId, kids);
            }
            kids.add(x);
        }
        final LinearLayout tree = new LinearLayout(this);
        tree.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(tree);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
        box.addView(Ui.tv(this, "‘" + f.name + "’ 폴더를 옮길 위치를 고르세요", 12.5f,
                Ui.col(this, R.color.text_dim), false));
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 300));
        svlp.topMargin = Ui.dp(this, 8);
        box.addView(sv, svlp);
        fillMoveRows(tree, childMap, excluded, selected, 0, 0);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("폴더 이동")
                .setView(box)
                .setPositiveButton("이동", null)
                .setNegativeButton("취소", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean ok = db.moveFolder(f.id, selected[0]);
                if (!ok) {
                    Toast.makeText(MainActivity.this, "같은 이름의 폴더가 있거나 이동할 수 없어요",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                reloadData();
                Toast.makeText(MainActivity.this, "폴더를 옮겼어요", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void fillMoveRows(final LinearLayout container, final Map<Long, List<Db.Folder>> childMap,
                              final Set<Long> excluded, final long[] selected, long parentId, int depth) {
        if (parentId == 0) {
            boolean sel = selected[0] == 0;
            final LinearLayout rootRow = Ui.folderRow(this, 0, "북마크 최상위", sel, true, false);
            if (!sel) rootRow.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
            rootRow.setClickable(true);
            rootRow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selected[0] = 0;
                    container.removeAllViews();
                    fillMoveRows(container, childMap, excluded, selected, 0, 0);
                }
            });
            container.addView(rootRow);
        }
        List<Db.Folder> kids = childMap.get(parentId);
        if (kids == null) return;
        for (final Db.Folder x : kids) {
            if (excluded.contains(x.id)) continue;
            boolean sel = selected[0] == x.id;
            final LinearLayout row = Ui.folderRow(this, depth + 1, x.name, sel, true, false);
            if (!sel) row.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selected[0] = x.id;
                    container.removeAllViews();
                    fillMoveRows(container, childMap, excluded, selected, 0, 0);
                }
            });
            container.addView(row);
            fillMoveRows(container, childMap, excluded, selected, x.id, depth + 1);
        }
    }

    private void showDeleteFolderDialog(final Db.Folder f) {
        final Set<Long> desc = db.getDescendantIds(f.id);
        int subFolders = desc.size() - 1;
        int postCount = 0;
        for (Scrap s : allScraps) {
            if (s.bookmarked && desc.contains(s.folderId)) postCount++;
        }
        String title = "‘" + f.name + "’ 폴더" + (subFolders > 0 ? "와 하위 폴더 " + subFolders + "개" : "") + "를 삭제할까요?";
        String msg = "폴더 안의 글 " + postCount + "개는 지워지지 않고 북마크 최상위(미분류)로 옮겨져요.";
        new AlertDialog.Builder(this)
                .setTitle("폴더 삭제")
                .setMessage(title + "\n\n" + msg)
                .setPositiveButton("삭제", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        long parent = f.parentId;
                        db.deleteFolderTree(f.id);
                        if (desc.contains(bookmarkFolderId)) {
                            bookmarkFolderId = folderById.containsKey(parent) ? parent : 0;
                        }
                        reloadData();
                        Toast.makeText(MainActivity.this, "폴더를 삭제했어요 · 글은 그대로 남아 있어요",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ============================================================ 링크 붙여넣기
    private String readClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) return null;
            CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            return cs == null ? null : cs.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void showAddLinkDialog() {
        String clip = readClipboardText();
        String prefill = "";
        if (clip != null) {
            List<String> us = ShareParser.findUrls(clip);
            if (!us.isEmpty()) {
                prefill = us.get(0);
            } else {
                String t = clip.trim();
                if (t.matches("(?i)^(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$")) {
                    prefill = "https://" + t;
                }
            }
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 4));

        box.addView(dialogLabel("링크 주소", 0));
        final EditText urlEdit = new EditText(this);
        urlEdit.setHint("https://...");
        urlEdit.setText(prefill);
        urlEdit.setTextSize(14.5f);
        urlEdit.setTextColor(Ui.col(this, R.color.text));
        urlEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        urlEdit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
        urlEdit.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        urlEdit.setSingleLine(true);
        urlEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = Ui.dp(this, 6);
        box.addView(urlEdit, ulp);

        box.addView(dialogLabel("한 줄 메모", 14));
        final EditText memoEdit = new EditText(this);
        memoEdit.setHint("메모 (선택)");
        memoEdit.setTextSize(14.5f);
        memoEdit.setTextColor(Ui.col(this, R.color.text));
        memoEdit.setHintTextColor(Ui.col(this, R.color.text_faint));
        memoEdit.setBackground(Ui.rounded(Ui.col(this, R.color.surface_alt), Ui.dp(this, 10)));
        memoEdit.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        memoEdit.setSingleLine(true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(this, 6);
        box.addView(memoEdit, mlp);

        if (!prefill.isEmpty()) {
            TextView hint = Ui.tv(this, "클립보드의 링크를 채워 뒀어요", 12f, Ui.col(this, R.color.text_faint), false);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(this, 10);
            box.addView(hint, hlp);
        }

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("링크 붙여넣기")
                .setView(box)
                .setPositiveButton("저장", null)
                .setNegativeButton("취소", null)
                .create();
        dialog.show();
        if (prefill.isEmpty()) {
            urlEdit.requestFocus();
            urlEdit.postDelayed(new Runnable() {
                @Override public void run() { showKeyboard(urlEdit); }
            }, 120);
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = urlEdit.getText().toString().trim();
                if (u.isEmpty()) {
                    Toast.makeText(MainActivity.this, "링크 주소를 입력해 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!u.contains("://")) u = "https://" + u;
                if (u.startsWith("http://")) {
                    Toast.makeText(MainActivity.this, "https:// 주소를 넣어 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!u.startsWith("https://")) {
                    Toast.makeText(MainActivity.this, "링크 주소를 확인해 주세요", Toast.LENGTH_SHORT).show();
                    return;
                }
                String norm = ShareParser.normalizeUrl(u);
                Scrap dup = db.findByNormUrl(norm);
                if (dup != null) {
                    Toast.makeText(MainActivity.this,
                            "이미 저장한 링크예요 (" + Ui.fmtShort(dup.savedAt) + ")", Toast.LENGTH_SHORT).show();
                    return;
                }
                final Scrap s = new Scrap();
                s.url = u;
                s.normUrl = norm;
                s.platform = Platform.detect(u);
                s.handle = Platform.handleFromUrl(u);
                s.savedAt = System.currentTimeMillis();
                s.status = "loading";
                s.memo = memoEdit.getText().toString().trim();
                s.sharedText = "";
                db.insert(s);
                hideKeyboard(urlEdit);
                dialog.dismiss();
                if (bottomTab != 0) {
                    bottomTab = 0;
                    bookmarkFolderId = 0;
                    renderLimit = PAGE_SIZE;
                    updateBottomNav();
                    updateChrome();
                }
                reloadData();
                feedScroll.scrollTo(0, 0);
                Toast.makeText(MainActivity.this, "저장했어요 · 내용을 가져오는 중…", Toast.LENGTH_SHORT).show();
                final Context app = getApplicationContext();
                Ingest.runExtraction(app, s, null, new Ingest.Callback() {
                    @Override public void onDone(final String note) {
                        if (isFinishing() || isDestroyed()) return;
                        reloadData();
                        Toast.makeText(MainActivity.this, note, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    // ============================================================ 설정 (로그인 관리 · 백업)
    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 20), Ui.dp(this, 8));

        box.addView(settingsSection("인앱 로그인"));
        TextView loginDesc = Ui.tv(this,
                "인스타·페북·스레드에 한 번 로그인해 두면 카드의 원문이 앱 안에서 바로 열려요.", 12.5f,
                Ui.col(this, R.color.text_dim), false);
        loginDesc.setLineSpacing(Ui.dp(this, 2), 1f);
        LinearLayout.LayoutParams ldlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ldlp.bottomMargin = Ui.dp(this, 4);
        box.addView(loginDesc, ldlp);

        final AlertDialog[] holder = new AlertDialog[1];
        box.addView(settingsRow(R.drawable.ic_instagram, "인스타그램 로그인", "instagram.com",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        openLoginWeb("https://www.instagram.com/accounts/login/", "인스타그램 로그인");
                    }
                }));
        box.addView(settingsRow(R.drawable.ic_facebook, "페이스북 로그인", "facebook.com",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        openLoginWeb("https://m.facebook.com/login.php", "페이스북 로그인");
                    }
                }));
        box.addView(settingsRow(R.drawable.ic_threads, "스레드 로그인", "threads.net",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        openLoginWeb("https://www.threads.net/login", "스레드 로그인");
                    }
                }));
        box.addView(settingsRow(R.drawable.ic_delete, "로그인 세션 초기화", "저장된 쿠키·웹사이트 데이터 삭제",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("로그인 세션 초기화")
                                .setMessage("저장된 로그인 쿠키와 웹사이트 데이터를 모두 지울까요?\n인스타·페북·스레드에 다시 로그인해야 해요.")
                                .setPositiveButton("초기화", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d, int w) {
                                        clearWebSession();
                                        Toast.makeText(MainActivity.this, "로그인 세션을 초기화했어요",
                                                Toast.LENGTH_SHORT).show();
                                    }
                                })
                                .setNegativeButton("취소", null)
                                .show();
                    }
                }));

        box.addView(Ui.space(this, 10));
        box.addView(settingsSection("백업 · 복원"));
        box.addView(settingsRow(R.drawable.ic_backup, "JSON으로 내보내기", "글·사진·좋아요·북마크 폴더 전체 백업",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        startExport();
                    }
                }));
        box.addView(settingsRow(R.drawable.ic_upload, "JSON에서 가져오기", "백업 파일 합치기 (중복 링크는 건너뜀)",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        startImport();
                    }
                }));

        box.addView(Ui.space(this, 12));
        TextView about = Ui.tv(this, "DK moa 1.0.1 · 모든 데이터는 이 기기에만 저장돼요.",
                12f, Ui.col(this, R.color.text_faint), false);
        box.addView(about);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("설정")
                .setView(sv)
                .setPositiveButton("닫기", null)
                .create();
        holder[0] = dialog;
        dialog.show();
    }

    private TextView settingsSection(String title) {
        TextView tv = Ui.tv(this, title, 12f, Ui.col(this, R.color.text_dim), true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        lp.bottomMargin = Ui.dp(this, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View settingsRow(int iconRes, String title, String sub, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 2), Ui.dp(this, 11), Ui.dp(this, 2), Ui.dp(this, 11));
        row.setBackground(Ui.pressedBg(this, new ColorDrawable(0)));
        row.setClickable(true);
        row.setOnClickListener(l);

        ImageView ic = new ImageView(this);
        ic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        ic.setImageResource(iconRes);
        ic.setImageTintList(ColorStateList.valueOf(Ui.col(this, R.color.text_dim)));
        row.addView(ic);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(this, 12);
        TextView t = Ui.tv(this, title, 14.5f, Ui.col(this, R.color.text), true);
        col.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.tv(this, sub, 12f, Ui.col(this, R.color.text_dim), false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(this, 2);
            col.addView(s, slp);
        }
        row.addView(col, clp);

        ImageView chev = new ImageView(this);
        chev.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14)));
        chev.setImageResource(R.drawable.ic_chevron_right);
        chev.setImageTintList(ColorStateList.valueOf(Ui.col(this, R.color.text_faint)));
        row.addView(chev);
        return row;
    }

    private void openLoginWeb(String url, String title) {
        Intent i = new Intent(this, WebViewActivity.class);
        i.putExtra(WebViewActivity.EXTRA_URL, url);
        i.putExtra(WebViewActivity.EXTRA_TITLE, title);
        startActivity(i);
    }

    private void clearWebSession() {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.removeSessionCookies(null);
            cm.flush();
            WebStorage.getInstance().deleteAllData();
            WebViewDatabase wdb = WebViewDatabase.getInstance(this);
            wdb.clearFormData();
            wdb.clearHttpAuthUsernamePassword();
            WebView wv = new WebView(this);
            wv.clearCache(true);
            wv.destroy();
        } catch (Exception ignore) {
        }
    }

    private void startExport() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "DK-moa-backup-" + Ui.fmtFileStamp() + ".json");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (Exception e) {
            Toast.makeText(this, "파일 저장 화면을 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    private void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/json", "text/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            Toast.makeText(this, "파일 선택 화면을 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final Context app = getApplicationContext();
        if (requestCode == REQ_EXPORT) {
            Bg.IO.execute(new Runnable() {
                @Override public void run() {
                    try {
                        OutputStream os = getContentResolver().openOutputStream(uri, "wt");
                        if (os == null) throw new java.io.IOException("파일을 열 수 없어요");
                        Backup.ExportResult r = Backup.exportJson(app, os);
                        os.flush();
                        os.close();
                        final int n = r.count, m = r.images;
                        Bg.ui(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MainActivity.this,
                                        "백업 저장 완료 · 글 " + n + "개 · 사진 " + m + "장", Toast.LENGTH_LONG).show();
                            }
                        });
                    } catch (final Exception e) {
                        Bg.ui(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MainActivity.this,
                                        "내보내기 실패: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }
            });
        } else if (requestCode == REQ_IMPORT) {
            Bg.IO.execute(new Runnable() {
                @Override public void run() {
                    try {
                        InputStream is = getContentResolver().openInputStream(uri);
                        if (is == null) throw new java.io.IOException("파일을 열 수 없어요");
                        final Backup.ImportResult r = Backup.importJson(app, is);
                        is.close();
                        Bg.ui(new Runnable() {
                            @Override public void run() {
                                reloadData();
                                if (r.error != null) {
                                    Toast.makeText(MainActivity.this,
                                            "가져오기 실패: " + r.error, Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(MainActivity.this,
                                            "가져오기 완료 · " + r.imported + "개 추가"
                                                    + (r.skipped > 0 ? " · 중복 " + r.skipped + "개 건너뜀" : "")
                                                    + (r.foldersCreated > 0 ? " · 폴더 " + r.foldersCreated + "개 생성" : ""),
                                            Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    } catch (final Exception e) {
                        Bg.ui(new Runnable() {
                            @Override public void run() {
                                Toast.makeText(MainActivity.this,
                                        "가져오기 실패: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }
            });
        }
    }

    // ============================================================ 유틸
    private void showKeyboard(View v) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
        } catch (Exception ignore) {
        }
    }

    private void hideKeyboard(View v) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v != null && v.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
            }
        } catch (Exception ignore) {
        }
    }

    @Override
    public void onBackPressed() {
        if (bottomTab == 2 && bookmarkFolderId != 0) {
            goParentFolder();
            return;
        }
        if (searchOpen) {
            toggleSearch();
            return;
        }
        super.onBackPressed();
    }
}
