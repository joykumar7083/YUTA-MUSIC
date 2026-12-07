package com.yutamusic.app;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private interface Loader { List<Track> load() throws Exception; }

    private static final String[] GENRES = {"Chill", "Lo-fi", "Electronic", "Hip-hop", "Pop", "Bangla", "Rock", "Jazz", "Ambient", "Acoustic"};
    private static final int[] GENRE_COLORS = {0xFF534AB7, 0xFF0F6E56, 0xFF185FA5, 0xFF993C1D, 0xFF993556, 0xFF854F0B, 0xFF791F1F, 0xFF3C3489, 0xFF085041, 0xFF633806};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private Store store;

    private LinearLayout rootView;
    private ScrollView scroll;
    private LinearLayout content;
    private FrameLayout pullBox;
    private ImageView pullIcon;
    private LinearLayout miniWrap, miniCard;
    private ImageView miniCover, miniPlay, miniLike;
    private TextView miniTitle, miniArtist;
    private ProgressBar miniProgress;
    private final ImageView[] navIcons = new ImageView[3];
    private final TextView[] navLabels = new TextView[3];

    private int tab = 0;
    private Runnable back = null;
    private Runnable reopen = null;
    private Runnable afterPermission = null;
    private String shownMiniId = "";
    private boolean lastPlaying = false;
    private float pullStart = -1;
    private boolean refreshing = false;

    private final List<Track> trending = new ArrayList<>();
    private final List<Track> chill = new ArrayList<>();
    private final List<Track> lofi = new ArrayList<>();
    private final List<Track> bangla = new ArrayList<>();
    private final List<Track> electronic = new ArrayList<>();
    private List<Track> local = new ArrayList<>();
    private boolean localScanned = false;

    private EditText searchBox;
    private LinearLayout searchResults;
    private int searchToken = 0;
    private Runnable debounce;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateMini();
            ui.postDelayed(this, 500);
        }
    };

    private int dp(float v) { return UI.dp(this, v); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        getWindow().setStatusBarColor(UI.BG);
        getWindow().setNavigationBarColor(UI.BG);

        rootView = UI.col(this);
        rootView.setBackgroundColor(UI.BG);
        UI.insets(rootView);

        pullBox = new FrameLayout(this);
        pullIcon = UI.icon(this, R.drawable.ic_refresh, UI.ACCENT, 6);
        pullIcon.setAlpha(0f);
        pullBox.addView(pullIcon, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        rootView.addView(pullBox, new LinearLayout.LayoutParams(-1, 0));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = UI.col(this);
        content.setPadding(dp(16), dp(14), dp(16), dp(20));
        scroll.addView(content);
        scroll.setOnTouchListener((v, e) -> { handlePull(e); return false; });
        rootView.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        rootView.addView(buildMini());
        rootView.addView(buildNav());
        setContentView(rootView);

        show(0);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 102);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        IslandService.onAppStart();
    }

    @Override protected void onStop() {
        IslandService.onAppStop();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        ui.post(ticker);
        if (store.islandEnabled()) {
            if (IslandService.canDraw(this)) IslandService.start(this);
            else if (!store.islandAsked()) { store.setIslandAsked(); askIslandPermission(); }
        }
    }

    @Override protected void onPause() {
        ui.removeCallbacks(ticker);
        super.onPause();
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (back != null) {
            Runnable b = back;
            back = null;
            b.run();
        } else if (tab != 0) {
            show(0);
        } else {
            super.onBackPressed();
        }
    }

    private void askIslandPermission() {
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Dynamic Island")
                .setMessage("Show a floating pill with playback controls when you leave the app. It needs the \"Display over other apps\" permission.")
                .setPositiveButton("Allow", (d, w) -> { try { startActivity(IslandService.permissionIntent(this)); } catch (Exception e) { toast("Open Settings > Apps > YUTA MUSIC > Display over other apps"); } })
                .setNegativeButton("Not now", null)
                .show();
    }

    // ---------- Pull to refresh ----------

    private void setPull(float px) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pullBox.getLayoutParams();
        lp.height = (int) px;
        pullBox.setLayoutParams(lp);
        pullIcon.setRotation(px * 3f);
        pullIcon.setAlpha(Math.min(1f, px / dp(48)));
    }

    private void collapsePull() {
        final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pullBox.getLayoutParams();
        ValueAnimator a = ValueAnimator.ofInt(lp.height, 0);
        a.setDuration(220);
        a.addUpdateListener(x -> { lp.height = (Integer) x.getAnimatedValue(); pullBox.setLayoutParams(lp); });
        a.start();
        pullIcon.animate().alpha(0f).setDuration(220).start();
    }

    private void handlePull(MotionEvent e) {
        boolean canPull = tab == 0 && back == null && !refreshing;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pullStart = canPull && scroll.getScrollY() == 0 ? e.getRawY() : -1;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!canPull) break;
                if (scroll.getScrollY() > 0) { pullStart = -1; break; }
                if (pullStart < 0) pullStart = e.getRawY();
                float d = (e.getRawY() - pullStart) * 0.5f;
                setPull(Math.max(0, Math.min(d, dp(90))));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pullStart >= 0 && canPull && pullBox.getLayoutParams().height >= dp(56)) refreshHome();
                else collapsePull();
                pullStart = -1;
                break;
            default:
                break;
        }
    }

    private void refreshHome() {
        if (refreshing) return;
        refreshing = true;
        trending.clear();
        chill.clear();
        lofi.clear();
        bangla.clear();
        electronic.clear();
        pullIcon.animate().rotationBy(720).setDuration(700).start();
        ui.postDelayed(() -> {
            refreshing = false;
            collapsePull();
            if (tab == 0 && back == null) show(0);
        }, 700);
    }

    // ---------- Chrome ----------

    private void show(int t) {
        tab = t;
        back = null;
        reopen = null;
        content.removeAllViews();
        scroll.scrollTo(0, 0);
        rootView.setBackground(t == 0
                ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2D2760, 0xFF171717, UI.BG})
                : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{UI.BG, UI.BG}));
        if (t == 0) renderHome();
        else if (t == 1) renderSearch();
        else renderLibrary();
        for (int i = 0; i < 3; i++) {
            int color = i == t ? UI.TEXT : UI.MUTED;
            navIcons[i].setColorFilter(color);
            navLabels[i].setTextColor(color);
        }
    }

    private View buildNav() {
        LinearLayout box = UI.col(this);
        View line = new View(this);
        line.setBackgroundColor(UI.LINE);
        box.addView(line, new LinearLayout.LayoutParams(-1, 1));
        LinearLayout nav = UI.row(this);
        nav.setBackgroundColor(0xF0121212);
        nav.setPadding(0, dp(8), 0, dp(8));
        int[] icons = {R.drawable.ic_home, R.drawable.ic_search, R.drawable.ic_library};
        String[] labels = {"Home", "Search", "Your Library"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = UI.col(this);
            item.setGravity(Gravity.CENTER);
            navIcons[i] = UI.icon(this, icons[i], UI.MUTED, 0);
            item.addView(navIcons[i], new LinearLayout.LayoutParams(dp(24), dp(24)));
            navLabels[i] = UI.text(this, labels[i], 11, UI.MUTED, false);
            navLabels[i].setPadding(0, dp(2), 0, 0);
            item.addView(navLabels[i]);
            item.setOnClickListener(v -> show(idx));
            nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        }
        box.addView(nav);
        return box;
    }

    private View buildMini() {
        miniWrap = UI.col(this);
        miniWrap.setPadding(dp(8), dp(6), dp(8), dp(6));
        miniWrap.setVisibility(View.GONE);

        miniCard = UI.col(this);
        miniCard.setBackground(UI.shape(this, UI.CARD2, 12));
        UI.round(miniCard, 12);
        LinearLayout r = UI.row(this);
        r.setPadding(dp(8), dp(8), dp(4), dp(8));
        miniCover = new ImageView(this);
        UI.round(miniCover, 8);
        r.addView(miniCover, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout names = UI.col(this);
        names.setPadding(dp(10), 0, dp(6), 0);
        miniTitle = UI.line(this, "", 14, UI.TEXT, true);
        miniArtist = UI.line(this, "", 12, 0xCCFFFFFF, false);
        names.addView(miniTitle);
        names.addView(miniArtist);
        r.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        miniLike = UI.icon(this, R.drawable.ic_heart, UI.SUB, 10);
        miniLike.setOnClickListener(v -> {
            Track t = MusicPlaybackService.current();
            if (t != null) { store.toggleLike(t); updateMini(); }
        });
        r.addView(miniLike, new LinearLayout.LayoutParams(dp(44), dp(44)));
        miniPlay = UI.icon(this, R.drawable.ic_play, UI.TEXT, 8);
        miniPlay.setOnClickListener(v -> MusicPlaybackService.toggle(this));
        r.addView(miniPlay, new LinearLayout.LayoutParams(dp(44), dp(44)));
        miniCard.addView(r);
        miniProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProgress.setMax(1000);
        miniProgress.setProgressTintList(ColorStateList.valueOf(UI.TEXT));
        miniProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        miniCard.addView(miniProgress, new LinearLayout.LayoutParams(-1, dp(2)));
        miniCard.setOnClickListener(v -> startActivity(new Intent(this, NowPlayingActivity.class)));
        miniWrap.addView(miniCard);
        return miniWrap;
    }

    private void updateMini() {
        ExoPlayer p = MusicPlaybackService.player();
        Track t = MusicPlaybackService.current();
        if (p == null || t == null) {
            miniWrap.setVisibility(View.GONE);
            return;
        }
        miniWrap.setVisibility(View.VISIBLE);
        if (!t.id.equals(shownMiniId)) {
            shownMiniId = t.id;
            miniTitle.setText(t.title);
            miniArtist.setText(t.artist);
            miniCard.setBackground(UI.shape(this, UI.darken(Images.colorFor(t), 0.7f), 12));
            Images.bind(miniCover, t, 44, bmp -> miniCard.setBackground(UI.shape(this, Images.dominant(bmp, 0.55f), 12)));
            store.addRecent(t);
        }
        boolean playing = p.isPlaying();
        if (playing != lastPlaying || miniPlay.getTag() == null) {
            lastPlaying = playing;
            miniPlay.setTag("set");
            miniPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        boolean liked = store.isLiked(t.id);
        miniLike.setImageResource(liked ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
        miniLike.setColorFilter(liked ? UI.ACCENT : UI.TEXT);
        long d = p.getDuration(), pos = p.getCurrentPosition();
        miniProgress.setProgress(d > 0 ? (int) (pos * 1000 / d) : 0);
    }

    // ---------- Home ----------

    private void renderHome() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting = h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
        LinearLayout head = UI.row(this);
        head.addView(UI.text(this, greeting, 26, UI.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView refresh = UI.icon(this, R.drawable.ic_refresh, UI.TEXT, 8);
        refresh.setOnClickListener(v -> { if (!refreshing) { pullIcon.setAlpha(1f); refreshHome(); } });
        head.addView(refresh, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView avatar = UI.text(this, "Y", 15, UI.ON_ACCENT, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(UI.oval(UI.ACCENT));
        avatar.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(36), dp(36));
        ap.leftMargin = dp(6);
        head.addView(avatar, ap);
        content.addView(head);
        UI.space(content, 16);

        List<View> tiles = new ArrayList<>();
        tiles.add(quickTile("Liked songs", 0xFF534AB7, R.drawable.ic_heart_fill, this::openLiked));
        tiles.add(quickTile("Downloads", 0xFF185FA5, R.drawable.ic_download, this::openDownloads));
        tiles.add(quickTile("On this device", 0xFF0F6E56, R.drawable.ic_phone, this::openLocal));
        final List<Track> recent = store.recent();
        for (int i = 0; i < Math.min(3, recent.size()); i++) tiles.add(trackTile(recent, i));
        for (int i = 0; i < tiles.size(); i += 2) {
            LinearLayout r = UI.row(this);
            addTile(r, tiles.get(i), 0, 4);
            if (i + 1 < tiles.size()) addTile(r, tiles.get(i + 1), 4, 0);
            else r.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(56));
            rp.bottomMargin = dp(8);
            content.addView(r, rp);
        }

        final LinearLayout heroBox = UI.col(this);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = dp(10);
        content.addView(heroBox, hp);
        if (!trending.isEmpty()) buildHero(heroBox);

        if (!recent.isEmpty()) fillRow(section("Recently played"), recent);
        bindRow(section("Trending now"), trending, () -> AudiusApi.trending(this), () -> buildHero(heroBox));
        bindRow(section("Chill vibes"), chill, () -> AudiusApi.search(this, "chill"), null);
        bindRow(section("Lo-fi beats"), lofi, () -> AudiusApi.search(this, "lofi"), null);
        bindRow(section("Bangla"), bangla, () -> AudiusApi.search(this, "bangla"), null);
        bindRow(section("Electronic"), electronic, () -> AudiusApi.search(this, "electronic"), null);
    }

    private void buildHero(LinearLayout box) {
        box.removeAllViews();
        if (trending.isEmpty() || !box.isAttachedToWindow()) return;
        final Track t = trending.get(0);
        FrameLayout f = new FrameLayout(this);
        UI.round(f, 18);
        ImageView cover = new ImageView(this);
        Images.bind(cover, t, 360, null);
        f.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xE6000000}));
        f.addView(scrim, new FrameLayout.LayoutParams(-1, dp(130), Gravity.BOTTOM));
        LinearLayout txt = UI.col(this);
        txt.setPadding(dp(16), 0, dp(80), dp(16));
        txt.addView(UI.text(this, "TRENDING THIS WEEK", 11, 0xFFCECBF6, true));
        TextView title = UI.line(this, t.title, 21, UI.TEXT, true);
        title.setPadding(0, dp(2), 0, 0);
        txt.addView(title);
        txt.addView(UI.line(this, t.artist, 13, 0xCCFFFFFF, false));
        f.addView(txt, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        ImageView play = UI.icon(this, R.drawable.ic_play, UI.ON_ACCENT, 14);
        play.setBackground(UI.oval(UI.ACCENT));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.BOTTOM | Gravity.END);
        pl.setMargins(0, 0, dp(16), dp(16));
        f.addView(play, pl);
        f.setOnClickListener(v -> play(trending, 0));
        UI.press(f);
        box.addView(f, new LinearLayout.LayoutParams(-1, dp(210)));
    }

    private void addTile(LinearLayout row, View tile, int leftDp, int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        row.addView(tile, lp);
    }

    private View quickTile(String title, int color, int iconRes, Runnable action) {
        LinearLayout t = UI.row(this);
        t.setBackground(UI.shape(this, 0xCC2A2A2A, 8));
        UI.round(t, 8);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(color);
        box.addView(UI.icon(this, iconRes, UI.TEXT, 16), new FrameLayout.LayoutParams(-1, -1));
        t.addView(box, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView name = UI.line(this, title, 13, UI.TEXT, true);
        name.setPadding(dp(10), 0, dp(6), 0);
        t.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        t.setOnClickListener(v -> action.run());
        UI.press(t);
        return t;
    }

    private View trackTile(List<Track> list, int i) {
        Track tr = list.get(i);
        LinearLayout t = UI.row(this);
        t.setBackground(UI.shape(this, 0xCC2A2A2A, 8));
        UI.round(t, 8);
        t.addView(Images.cover(this, tr, 56, 0), new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView name = UI.line(this, tr.title, 13, UI.TEXT, true);
        name.setPadding(dp(10), 0, dp(6), 0);
        t.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        t.setOnClickListener(v -> play(list, i));
        UI.press(t);
        return t;
    }

    private LinearLayout section(String title) {
        TextView t = UI.text(this, title, 21, UI.TEXT, true);
        t.setPadding(0, dp(22), 0, dp(12));
        content.addView(t);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = UI.row(this);
        row.setGravity(Gravity.TOP);
        hs.addView(row);
        content.addView(hs);
        return row;
    }

    private void bindRow(final LinearLayout row, final List<Track> cache, final Loader loader, final Runnable after) {
        if (!cache.isEmpty()) {
            fillRow(row, cache);
            if (after != null) after.run();
            return;
        }
        row.addView(UI.text(this, "Loading\u2026", 13, UI.MUTED, false));
        io.execute(() -> {
            try {
                final List<Track> result = loader.load();
                runOnUiThread(() -> {
                    cache.clear();
                    cache.addAll(result);
                    if (row.isAttachedToWindow()) {
                        fillRow(row, cache);
                        if (after != null) after.run();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (row.isAttachedToWindow()) {
                        row.removeAllViews();
                        row.addView(UI.text(this, "Couldn't load music. Check your internet or API key in Settings.", 13, UI.MUTED, false));
                    }
                });
            }
        });
    }

    private void fillRow(LinearLayout row, final List<Track> list) {
        row.removeAllViews();
        if (list.isEmpty()) {
            row.addView(UI.text(this, "Nothing here right now.", 13, UI.MUTED, false));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            final Track t = list.get(i);
            LinearLayout card = UI.col(this);
            card.addView(Images.cover(this, t, 150, 12), new LinearLayout.LayoutParams(dp(150), dp(150)));
            TextView title = UI.line(this, t.title, 14, UI.TEXT, true);
            title.setPadding(0, dp(8), 0, 0);
            card.addView(title);
            card.addView(UI.line(this, t.artist, 12, UI.SUB, false));
            card.setOnClickListener(v -> play(list, idx));
            card.setOnLongClickListener(v -> { trackMenu(t, null); return true; });
            UI.press(card);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(150), -2);
            lp.rightMargin = dp(14);
            row.addView(card, lp);
        }
    }

    // ---------- Search ----------

    private void renderSearch() {
        content.addView(UI.text(this, "Search", 26, UI.TEXT, true));
        UI.space(content, 14);
        LinearLayout box = UI.row(this);
        box.setBackground(UI.shape(this, UI.CARD2, 12));
        box.setPadding(dp(12), 0, dp(12), 0);
        box.addView(UI.icon(this, R.drawable.ic_search, UI.SUB, 0), new LinearLayout.LayoutParams(dp(22), dp(22)));
        searchBox = new EditText(this);
        searchBox.setHint("Songs, artists, moods");
        searchBox.setHintTextColor(UI.MUTED);
        searchBox.setTextColor(UI.TEXT);
        searchBox.setTextSize(15);
        searchBox.setSingleLine(true);
        searchBox.setBackgroundColor(0);
        searchBox.setPadding(dp(10), 0, 0, 0);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setOnEditorActionListener((v, action, e) -> {
            if (debounce != null) ui.removeCallbacks(debounce);
            doSearch(searchBox.getText().toString(), true);
            return true;
        });
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (debounce != null) ui.removeCallbacks(debounce);
                final String q = s.toString().trim();
                if (q.isEmpty()) { searchToken++; showBrowse(); return; }
                debounce = () -> doSearch(q, false);
                ui.postDelayed(debounce, 400);
            }
        });
        box.addView(searchBox, new LinearLayout.LayoutParams(0, dp(50), 1));
        content.addView(box);
        UI.space(content, 16);
        searchResults = UI.col(this);
        content.addView(searchResults);
        showBrowse();
    }

    private void showBrowse() {
        searchResults.removeAllViews();
        final List<String> recents = store.searches();
        if (!recents.isEmpty()) {
            LinearLayout h = UI.row(this);
            h.addView(UI.text(this, "Recent searches", 16, UI.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            TextView clear = UI.text(this, "Clear", 13, UI.ACCENT, true);
            clear.setOnClickListener(v -> { store.clearSearches(); showBrowse(); });
            h.addView(clear);
            searchResults.addView(h);
            UI.space(searchResults, 8);
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = UI.row(this);
            for (final String q : recents) {
                TextView chip = UI.chip(this, q);
                chip.setOnClickListener(v -> searchBox.setText(q));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = dp(8);
                row.addView(chip, lp);
            }
            hs.addView(row);
            searchResults.addView(hs);
            UI.space(searchResults, 20);
        }
        TextView t = UI.text(this, "Browse all", 18, UI.TEXT, true);
        t.setPadding(0, 0, 0, dp(10));
        searchResults.addView(t);
        for (int i = 0; i < GENRES.length; i += 2) {
            LinearLayout r = UI.row(this);
            addGenre(r, i, 0, 4);
            addGenre(r, i + 1, 4, 0);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(88));
            rp.bottomMargin = dp(8);
            searchResults.addView(r, rp);
        }
    }

    private void addGenre(LinearLayout row, int i, int leftDp, int rightDp) {
        if (i >= GENRES.length) { row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1)); return; }
        final String name = GENRES[i];
        TextView g = UI.text(this, name, 17, UI.TEXT, true);
        g.setPadding(dp(14), dp(12), dp(8), 0);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{GENRE_COLORS[i], UI.darken(GENRE_COLORS[i], 0.6f)});
        bg.setCornerRadius(dp(12));
        g.setBackground(bg);
        g.setOnClickListener(v -> searchBox.setText(name));
        UI.press(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        row.addView(g, lp);
    }

    private void doSearch(String query, boolean fromIme) {
        final String q = query == null ? "" : query.trim();
        if (fromIme) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        }
        if (q.isEmpty()) { showBrowse(); return; }
        final int token = ++searchToken;
        searchResults.removeAllViews();
        searchResults.addView(UI.text(this, "Searching\u2026", 14, UI.MUTED, false));
        io.execute(() -> {
            try {
                final List<Track> result = AudiusApi.search(this, q);
                runOnUiThread(() -> {
                    if (token != searchToken || !searchResults.isAttachedToWindow()) return;
                    searchResults.removeAllViews();
                    if (result.isEmpty()) {
                        searchResults.addView(UI.text(this, "No tracks found. Try another search.", 14, UI.MUTED, false));
                    } else {
                        store.addSearch(q);
                        renderTrackList(searchResults, result, null);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (token != searchToken || !searchResults.isAttachedToWindow()) return;
                    searchResults.removeAllViews();
                    searchResults.addView(UI.text(this, "Couldn't load music. Check your internet or API key in Settings.", 14, UI.MUTED, false));
                });
            }
        });
    }

    // ---------- Library ----------

    private void renderLibrary() {
        LinearLayout head = UI.row(this);
        head.addView(UI.text(this, "Your Library", 26, UI.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView add = UI.icon(this, R.drawable.ic_add, UI.TEXT, 8);
        add.setOnClickListener(v -> promptNewPlaylist(null));
        head.addView(add, new LinearLayout.LayoutParams(dp(44), dp(44)));
        content.addView(head);
        UI.space(content, 12);

        content.addView(libraryRow("Liked songs", store.liked().size() + " songs", 0xFF534AB7, R.drawable.ic_heart_fill, this::openLiked, null));
        content.addView(libraryRow("Downloads", store.downloads().size() + " songs \u2022 works offline", 0xFF185FA5, R.drawable.ic_download, this::openDownloads, null));
        content.addView(libraryRow("Recently played", store.recent().size() + " songs", 0xFF993556, R.drawable.ic_note, this::openRecent, null));
        content.addView(libraryRow("On this device", localScanned ? local.size() + " songs" : "Music stored on your phone", 0xFF0F6E56, R.drawable.ic_phone, this::openLocal, null));
        content.addView(libraryRow("Dynamic Island", store.islandEnabled() ? "On \u2022 tap to turn off" : "Off \u2022 tap to turn on", 0xFF3C3489, R.drawable.ic_queue, this::toggleIsland, null));
        int i = 0;
        for (final String name : store.playlists()) {
            int color = GENRE_COLORS[(i++ + 2) % GENRE_COLORS.length];
            content.addView(libraryRow(name, store.playlist(name).size() + " songs", color, R.drawable.ic_queue, () -> openPlaylist(name), () -> confirmDelete(name)));
        }
    }

    private void toggleIsland() {
        boolean on = !store.islandEnabled();
        store.setIslandEnabled(on);
        if (on) {
            if (IslandService.canDraw(this)) IslandService.start(this);
            else askIslandPermission();
        } else {
            IslandService.stop(this);
        }
        show(2);
    }

    private View libraryRow(String title, String subtitle, int color, int iconRes, Runnable click, Runnable longClick) {
        LinearLayout r = UI.row(this);
        r.setPadding(0, dp(6), 0, dp(6));
        UI.tap(r);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(color);
        UI.round(box, 8);
        box.addView(UI.icon(this, iconRes, UI.TEXT, 14), new FrameLayout.LayoutParams(-1, -1));
        r.addView(box, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout names = UI.col(this);
        names.setPadding(dp(12), 0, 0, 0);
        names.addView(UI.line(this, title, 16, UI.TEXT, true));
        names.addView(UI.line(this, subtitle, 13, UI.SUB, false));
        r.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(v -> click.run());
        if (longClick != null) r.setOnLongClickListener(v -> { longClick.run(); return true; });
        return r;
    }

    private void confirmDelete(final String name) {
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Delete \"" + name + "\"?")
                .setPositiveButton("Delete", (d, w) -> { store.deletePlaylist(name); show(2); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptNewPlaylist(final Track toAdd) {
        final EditText input = new EditText(this);
        input.setHint("Playlist name");
        input.setSingleLine(true);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("New playlist")
                .setView(wrap)
                .setPositiveButton("Create", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (store.createPlaylist(name)) {
                        if (toAdd != null) {
                            store.addToPlaylist(name, toAdd);
                            toast("Added to " + name);
                        }
                        if (tab == 2 && back == null) show(2);
                    } else {
                        toast("Enter a name that isn't used yet");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openLiked() { openList("Liked songs", store.liked(), null, this::openLiked); }

    private void openRecent() { openList("Recently played", store.recent(), null, this::openRecent); }

    private void openDownloads() {
        List<Track> ok = new ArrayList<>();
        for (Track t : store.downloads()) if (Downloads.has(this, t.id)) ok.add(t);
        openList("Downloads", ok, null, this::openDownloads);
    }

    private void openPlaylist(final String name) { openList(name, store.playlist(name), name, () -> openPlaylist(name)); }

    private void openLocal() {
        withAudioPermission(() -> {
            if (localScanned) { openList("On this device", local, null, null); return; }
            toast("Looking for music on your phone\u2026");
            io.execute(() -> {
                List<Track> found = new ArrayList<>();
                for (OfflineLibrary.Song s : OfflineLibrary.scan(this)) found.add(new Track("local:" + s.uri, s.title, s.artist, "embedded:" + s.uri, s.uri, true));
                runOnUiThread(() -> {
                    local = found;
                    localScanned = true;
                    openList("On this device", local, null, null);
                });
            });
        });
    }

    private void openList(String title, final List<Track> tracks, final String playlistName, Runnable refresher) {
        tab = 2;
        back = () -> show(2);
        reopen = refresher;
        content.removeAllViews();
        scroll.scrollTo(0, 0);
        rootView.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{tracks.isEmpty() ? UI.BG : UI.darken(Images.colorFor(tracks.get(0)), 0.55f), UI.BG}));
        for (int i = 0; i < 3; i++) {
            navIcons[i].setColorFilter(i == 2 ? UI.TEXT : UI.MUTED);
            navLabels[i].setTextColor(i == 2 ? UI.TEXT : UI.MUTED);
        }
        ImageView backBtn = UI.icon(this, R.drawable.ic_back, UI.TEXT, 8);
        backBtn.setOnClickListener(v -> onBackPressed());
        content.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        UI.space(content, 6);
        if (!tracks.isEmpty()) {
            ImageView hc = Images.cover(this, tracks.get(0), 180, 14);
            hc.setElevation(dp(12));
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(180), dp(180));
            hp.gravity = Gravity.CENTER_HORIZONTAL;
            hp.bottomMargin = dp(18);
            content.addView(hc, hp);
        }
        content.addView(UI.text(this, title, 28, UI.TEXT, true));
        TextView sub = UI.text(this, tracks.size() + " songs", 13, UI.SUB, false);
        sub.setPadding(0, dp(4), 0, dp(14));
        content.addView(sub);
        if (tracks.isEmpty()) {
            String msg = playlistName != null ? "Add songs from the \u22EE menu on any track."
                    : "Downloads".equals(title) ? "Use \u22EE > Download on a track to save it for offline listening." : "Nothing here yet.";
            content.addView(UI.text(this, msg, 14, UI.MUTED, false));
            return;
        }
        LinearLayout actions = UI.row(this);
        ImageView shuffle = UI.icon(this, R.drawable.ic_shuffle, UI.SUB, 10);
        shuffle.setOnClickListener(v -> {
            List<Track> copy = new ArrayList<>(tracks);
            Collections.shuffle(copy);
            play(copy, 0);
        });
        actions.addView(shuffle, new LinearLayout.LayoutParams(dp(48), dp(48)));
        actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        ImageView playAll = UI.icon(this, R.drawable.ic_play, UI.ON_ACCENT, 14);
        playAll.setBackground(UI.oval(UI.ACCENT));
        playAll.setOnClickListener(v -> play(tracks, 0));
        actions.addView(playAll, new LinearLayout.LayoutParams(dp(56), dp(56)));
        content.addView(actions);
        UI.space(content, 8);
        renderTrackList(content, tracks, playlistName);
    }

    private void refreshDetail() {
        if (reopen == null) return;
        int y = scroll.getScrollY();
        reopen.run();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    // ---------- Tracks ----------

    private void play(List<Track> list, int index) {
        List<Track> q = new ArrayList<>();
        for (Track t : list) q.add(Downloads.resolve(this, t));
        MusicPlaybackService.playQueue(this, q, index);
    }

    private void renderTrackList(LinearLayout parent, List<Track> tracks, String playlistName) {
        for (int i = 0; i < tracks.size(); i++) parent.addView(trackRow(tracks, i, playlistName));
    }

    private View trackRow(final List<Track> list, final int i, final String playlistName) {
        final Track t = list.get(i);
        LinearLayout r = UI.row(this);
        r.setPadding(0, dp(6), 0, dp(6));
        UI.tap(r);
        r.addView(Images.cover(this, t, 52, 8), new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout names = UI.col(this);
        names.setPadding(dp(12), 0, dp(8), 0);
        Track cur = MusicPlaybackService.current();
        boolean isCur = cur != null && cur.id.equals(t.id);
        names.addView(UI.line(this, t.title, 15, isCur ? UI.ACCENT : UI.TEXT, true));
        names.addView(UI.line(this, t.artist, 13, UI.SUB, false));
        r.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        if (Downloads.has(this, t.id)) {
            r.addView(UI.icon(this, R.drawable.ic_downloaded, UI.ACCENT, 0), new LinearLayout.LayoutParams(dp(16), dp(16)));
        } else if (Downloads.isActive(t.id)) {
            r.addView(UI.icon(this, R.drawable.ic_download, UI.SUB, 0), new LinearLayout.LayoutParams(dp(16), dp(16)));
        }
        ImageView more = UI.icon(this, R.drawable.ic_more, UI.SUB, 10);
        more.setOnClickListener(v -> trackMenu(t, playlistName));
        r.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        r.setOnClickListener(v -> play(list, i));
        r.setOnLongClickListener(v -> { trackMenu(t, playlistName); return true; });
        return r;
    }

    private void trackMenu(final Track t, final String playlistName) {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add("Play next");
        acts.add(() -> { MusicPlaybackService.playNext(this, Downloads.resolve(this, t)); toast("Will play next"); });
        labels.add("Add to queue");
        acts.add(() -> { MusicPlaybackService.addToQueue(this, Downloads.resolve(this, t)); toast("Added to queue"); });
        labels.add(store.isLiked(t.id) ? "Remove from Liked songs" : "Add to Liked songs");
        acts.add(() -> { store.toggleLike(t); refreshDetail(); });
        labels.add("Add to playlist");
        acts.add(() -> addToPlaylistDialog(t));
        if (Downloads.has(this, t.id)) {
            labels.add("Remove download");
            acts.add(() -> { Downloads.delete(this, t.id); toast("Download removed"); refreshDetail(); });
        } else if (!t.local) {
            labels.add("Download for offline");
            acts.add(() -> Downloads.start(this, t, this::refreshDetail));
        }
        if (playlistName != null) {
            labels.add("Remove from this playlist");
            acts.add(() -> { store.removeFromPlaylist(playlistName, t.id); refreshDetail(); });
        }
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(t.title)
                .setItems(labels.toArray(new String[0]), (d, which) -> acts.get(which).run())
                .show();
    }

    private void addToPlaylistDialog(final Track t) {
        final List<String> names = store.playlists();
        String[] arr = new String[names.size() + 1];
        for (int i = 0; i < names.size(); i++) arr[i] = names.get(i);
        arr[names.size()] = "+ New playlist";
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Add to playlist")
                .setItems(arr, (d, which) -> {
                    if (which == names.size()) {
                        promptNewPlaylist(t);
                    } else {
                        store.addToPlaylist(names.get(which), t);
                        toast("Added to " + names.get(which));
                    }
                })
                .show();
    }

    // ---------- Permissions ----------

    private void withAudioPermission(Runnable action) {
        String p = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) {
            action.run();
        } else {
            afterPermission = action;
            requestPermissions(new String[]{p}, 101);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == 101) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED && afterPermission != null) afterPermission.run();
            else Toast.makeText(this, "Allow music access to see songs on your phone", Toast.LENGTH_LONG).show();
            afterPermission = null;
        }
    }
}
