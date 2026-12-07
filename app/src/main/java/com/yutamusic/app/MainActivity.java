package com.yutamusic.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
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

    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout miniWrap;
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

    private final List<Track> trending = new ArrayList<>();
    private final List<Track> chill = new ArrayList<>();
    private final List<Track> lofi = new ArrayList<>();
    private List<Track> local = new ArrayList<>();
    private boolean localScanned = false;

    private EditText searchBox;
    private LinearLayout searchResults;
    private int searchToken = 0;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateMini();
            ui.postDelayed(this, 500);
        }
    };

    private int dp(float v) { return UI.dp(this, v); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        getWindow().setStatusBarColor(UI.BG);
        getWindow().setNavigationBarColor(UI.BG);

        LinearLayout root = UI.col(this);
        root.setBackgroundColor(UI.BG);
        UI.insets(root);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = UI.col(this);
        content.setPadding(dp(16), dp(14), dp(16), dp(20));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(buildMini());
        root.addView(buildNav());
        setContentView(root);

        show(0);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 102);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        ui.post(ticker);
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

    private void show(int t) {
        tab = t;
        back = null;
        reopen = null;
        content.removeAllViews();
        scroll.scrollTo(0, 0);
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

        LinearLayout card = UI.col(this);
        card.setBackgroundColor(UI.CARD2);
        UI.round(card, 8);
        LinearLayout r = UI.row(this);
        r.setPadding(dp(8), dp(8), dp(4), dp(8));
        miniCover = new ImageView(this);
        UI.round(miniCover, 6);
        r.addView(miniCover, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout names = UI.col(this);
        names.setPadding(dp(10), 0, dp(6), 0);
        miniTitle = UI.line(this, "", 14, UI.TEXT, true);
        miniArtist = UI.line(this, "", 12, UI.SUB, false);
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
        card.addView(r);
        miniProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProgress.setMax(1000);
        miniProgress.setProgressTintList(ColorStateList.valueOf(UI.TEXT));
        miniProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        card.addView(miniProgress, new LinearLayout.LayoutParams(-1, dp(2)));
        card.setOnClickListener(v -> startActivity(new Intent(this, NowPlayingActivity.class)));
        miniWrap.addView(card);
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
            Images.bind(miniCover, t, 44, null);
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
        miniLike.setColorFilter(liked ? UI.ACCENT : UI.SUB);
        long d = p.getDuration(), pos = p.getCurrentPosition();
        miniProgress.setProgress(d > 0 ? (int) (pos * 1000 / d) : 0);
    }

    // ---------- Home ----------

    private void renderHome() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting = h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
        LinearLayout head = UI.row(this);
        head.addView(UI.text(this, greeting, 24, UI.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView avatar = UI.text(this, "Y", 15, UI.ON_ACCENT, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(UI.oval(UI.ACCENT));
        avatar.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        head.addView(avatar, new LinearLayout.LayoutParams(dp(36), dp(36)));
        content.addView(head);
        UI.space(content, 16);

        List<View> tiles = new ArrayList<>();
        tiles.add(quickTile("Liked songs", 0xFF534AB7, R.drawable.ic_heart_fill, this::openLiked));
        tiles.add(quickTile("On this device", 0xFF0F6E56, R.drawable.ic_phone, this::openLocal));
        final List<Track> recent = store.recent();
        for (int i = 0; i < Math.min(4, recent.size()); i++) tiles.add(trackTile(recent, i));
        for (int i = 0; i < tiles.size(); i += 2) {
            LinearLayout r = UI.row(this);
            addTile(r, tiles.get(i), 0, 4);
            if (i + 1 < tiles.size()) addTile(r, tiles.get(i + 1), 4, 0);
            else r.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(56));
            rp.bottomMargin = dp(8);
            content.addView(r, rp);
        }

        bindRow(section("Trending now"), trending, () -> AudiusApi.trending(this));
        bindRow(section("Chill vibes"), chill, () -> AudiusApi.search(this, "chill"));
        bindRow(section("Lo-fi beats"), lofi, () -> AudiusApi.search(this, "lofi"));
    }

    private void addTile(LinearLayout row, View tile, int leftDp, int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        row.addView(tile, lp);
    }

    private View quickTile(String title, int color, int iconRes, Runnable action) {
        LinearLayout t = UI.row(this);
        t.setBackground(UI.shape(this, UI.CARD2, 6));
        UI.round(t, 6);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(color);
        ImageView ic = UI.icon(this, iconRes, UI.TEXT, 16);
        box.addView(ic, new FrameLayout.LayoutParams(-1, -1));
        t.addView(box, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView name = UI.line(this, title, 13, UI.TEXT, true);
        name.setPadding(dp(10), 0, dp(6), 0);
        t.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private View trackTile(List<Track> list, int i) {
        Track tr = list.get(i);
        LinearLayout t = UI.row(this);
        t.setBackground(UI.shape(this, UI.CARD2, 6));
        UI.round(t, 6);
        ImageView cover = Images.cover(this, tr, 56, 0);
        t.addView(cover, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView name = UI.line(this, tr.title, 13, UI.TEXT, true);
        name.setPadding(dp(10), 0, dp(6), 0);
        t.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        t.setOnClickListener(v -> play(list, i));
        return t;
    }

    private LinearLayout section(String title) {
        TextView t = UI.text(this, title, 20, UI.TEXT, true);
        t.setPadding(0, dp(18), 0, dp(10));
        content.addView(t);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = UI.row(this);
        row.setGravity(Gravity.TOP);
        hs.addView(row);
        content.addView(hs);
        return row;
    }

    private void bindRow(final LinearLayout row, final List<Track> cache, final Loader loader) {
        if (!cache.isEmpty()) { fillRow(row, cache); return; }
        row.addView(UI.text(this, "Loading\u2026", 13, UI.MUTED, false));
        io.execute(() -> {
            try {
                final List<Track> result = loader.load();
                runOnUiThread(() -> {
                    cache.clear();
                    cache.addAll(result);
                    if (row.isAttachedToWindow()) fillRow(row, cache);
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

    private void fillRow(LinearLayout row, List<Track> list) {
        row.removeAllViews();
        if (list.isEmpty()) {
            row.addView(UI.text(this, "Nothing here right now.", 13, UI.MUTED, false));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            Track t = list.get(i);
            LinearLayout card = UI.col(this);
            card.addView(Images.cover(this, t, 140, 8), new LinearLayout.LayoutParams(dp(140), dp(140)));
            TextView title = UI.line(this, t.title, 14, UI.TEXT, true);
            title.setPadding(0, dp(8), 0, 0);
            card.addView(title);
            card.addView(UI.line(this, t.artist, 12, UI.SUB, false));
            card.setOnClickListener(v -> play(list, idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(140), -2);
            lp.rightMargin = dp(12);
            row.addView(card, lp);
        }
    }

    // ---------- Search ----------

    private void renderSearch() {
        content.addView(UI.text(this, "Search", 24, UI.TEXT, true));
        UI.space(content, 14);
        LinearLayout box = UI.row(this);
        box.setBackground(UI.shape(this, UI.CARD2, 8));
        box.setPadding(dp(10), 0, dp(10), 0);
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
            doSearch(searchBox.getText().toString());
            return true;
        });
        box.addView(searchBox, new LinearLayout.LayoutParams(0, dp(48), 1));
        content.addView(box);
        UI.space(content, 16);
        searchResults = UI.col(this);
        content.addView(searchResults);
        showBrowse();
    }

    private void showBrowse() {
        searchResults.removeAllViews();
        TextView t = UI.text(this, "Browse all", 18, UI.TEXT, true);
        t.setPadding(0, 0, 0, dp(10));
        searchResults.addView(t);
        for (int i = 0; i < GENRES.length; i += 2) {
            LinearLayout r = UI.row(this);
            addGenre(r, i, 0, 4);
            addGenre(r, i + 1, 4, 0);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(84));
            rp.bottomMargin = dp(8);
            searchResults.addView(r, rp);
        }
    }

    private void addGenre(LinearLayout row, int i, int leftDp, int rightDp) {
        if (i >= GENRES.length) { row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1)); return; }
        final String name = GENRES[i];
        TextView g = UI.text(this, name, 16, UI.TEXT, true);
        g.setPadding(dp(12), dp(10), dp(8), 0);
        g.setBackground(UI.shape(this, GENRE_COLORS[i], 8));
        g.setOnClickListener(v -> { searchBox.setText(name); doSearch(name); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        row.addView(g, lp);
    }

    private void doSearch(String query) {
        final String q = query == null ? "" : query.trim();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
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
                    if (result.isEmpty()) searchResults.addView(UI.text(this, "No tracks found. Try another search.", 14, UI.MUTED, false));
                    else renderTrackList(searchResults, result, null);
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
        head.addView(UI.text(this, "Your Library", 24, UI.TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView add = UI.icon(this, R.drawable.ic_add, UI.TEXT, 8);
        add.setOnClickListener(v -> promptNewPlaylist(null));
        head.addView(add, new LinearLayout.LayoutParams(dp(44), dp(44)));
        content.addView(head);
        UI.space(content, 12);

        content.addView(libraryRow("Liked songs", store.liked().size() + " songs", 0xFF534AB7, R.drawable.ic_heart_fill, this::openLiked, null));
        content.addView(libraryRow("On this device", localScanned ? local.size() + " songs" : "Music stored on your phone", 0xFF0F6E56, R.drawable.ic_phone, this::openLocal, null));
        int i = 0;
        for (final String name : store.playlists()) {
            int color = GENRE_COLORS[(i++ + 2) % GENRE_COLORS.length];
            content.addView(libraryRow(name, store.playlist(name).size() + " songs", color, R.drawable.ic_queue, () -> openPlaylist(name), () -> confirmDelete(name)));
        }
    }

    private View libraryRow(String title, String subtitle, int color, int iconRes, Runnable click, Runnable longClick) {
        LinearLayout r = UI.row(this);
        r.setPadding(0, dp(6), 0, dp(6));
        UI.tap(r);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(color);
        UI.round(box, 6);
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
                            Toast.makeText(this, "Added to " + name, Toast.LENGTH_SHORT).show();
                        }
                        if (tab == 2 && back == null) show(2);
                    } else {
                        Toast.makeText(this, "Enter a name that isn't used yet", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openLiked() { openList("Liked songs", store.liked(), null, this::openLiked); }

    private void openPlaylist(final String name) { openList(name, store.playlist(name), name, () -> openPlaylist(name)); }

    private void openLocal() {
        withAudioPermission(() -> {
            if (localScanned) { openList("On this device", local, null, null); return; }
            Toast.makeText(this, "Looking for music on your phone\u2026", Toast.LENGTH_SHORT).show();
            io.execute(() -> {
                List<Track> found = new ArrayList<>();
                for (OfflineLibrary.Song s : OfflineLibrary.scan(this)) found.add(new Track("local:" + s.uri, s.title, s.artist, "", s.uri, true));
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
        for (int i = 0; i < 3; i++) {
            navIcons[i].setColorFilter(i == 2 ? UI.TEXT : UI.MUTED);
            navLabels[i].setTextColor(i == 2 ? UI.TEXT : UI.MUTED);
        }
        ImageView backBtn = UI.icon(this, R.drawable.ic_back, UI.TEXT, 8);
        backBtn.setOnClickListener(v -> onBackPressed());
        content.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        UI.space(content, 6);
        content.addView(UI.text(this, title, 28, UI.TEXT, true));
        TextView sub = UI.text(this, tracks.size() + " songs", 13, UI.SUB, false);
        sub.setPadding(0, dp(4), 0, dp(14));
        content.addView(sub);
        if (tracks.isEmpty()) {
            content.addView(UI.text(this, playlistName != null ? "Add songs from the \u22EE menu on any track." : "Nothing here yet.", 14, UI.MUTED, false));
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
        MusicPlaybackService.playQueue(this, new ArrayList<>(list), index);
    }

    private void renderTrackList(LinearLayout parent, List<Track> tracks, String playlistName) {
        for (int i = 0; i < tracks.size(); i++) parent.addView(trackRow(tracks, i, playlistName));
    }

    private View trackRow(final List<Track> list, final int i, final String playlistName) {
        final Track t = list.get(i);
        LinearLayout r = UI.row(this);
        r.setPadding(0, dp(6), 0, dp(6));
        UI.tap(r);
        r.addView(Images.cover(this, t, 48, 6), new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout names = UI.col(this);
        names.setPadding(dp(12), 0, dp(8), 0);
        Track cur = MusicPlaybackService.current();
        boolean isCur = cur != null && cur.id.equals(t.id);
        names.addView(UI.line(this, t.title, 15, isCur ? UI.ACCENT : UI.TEXT, true));
        names.addView(UI.line(this, t.artist, 13, UI.SUB, false));
        r.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView more = UI.icon(this, R.drawable.ic_more, UI.SUB, 10);
        more.setOnClickListener(v -> trackMenu(t, playlistName));
        r.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        r.setOnClickListener(v -> play(list, i));
        return r;
    }

    private void trackMenu(final Track t, final String playlistName) {
        final List<String> items = new ArrayList<>();
        items.add(store.isLiked(t.id) ? "Remove from Liked songs" : "Add to Liked songs");
        items.add("Add to playlist");
        items.add("Add to queue");
        if (playlistName != null) items.add("Remove from this playlist");
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(t.title)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which == 0) {
                        store.toggleLike(t);
                        refreshDetail();
                    } else if (which == 1) {
                        addToPlaylistDialog(t);
                    } else if (which == 2) {
                        MusicPlaybackService.addToQueue(this, t);
                        Toast.makeText(this, "Added to queue", Toast.LENGTH_SHORT).show();
                    } else {
                        store.removeFromPlaylist(playlistName, t.id);
                        refreshDetail();
                    }
                })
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
                        Toast.makeText(this, "Added to " + names.get(which), Toast.LENGTH_SHORT).show();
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
