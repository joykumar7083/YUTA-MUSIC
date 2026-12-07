package com.yutamusic.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.List;

public class NowPlayingActivity extends Activity {
    private static final Handler SLEEP = new Handler(Looper.getMainLooper());
    private static Runnable sleepTask;
    private static final float[] SPEEDS = {0.75f, 1f, 1.25f, 1.5f, 2f};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Store store;
    private FrameLayout root;
    private ImageView backdrop, art, likeBtn, playBtn, shuffleBtn, repeatBtn, dlBtn;
    private TextView title, artist, posText, durText, speedTxt;
    private SeekBar seek;
    private boolean dragging = false;
    private String shownId = "";
    private boolean lastPlaying = false, firstTick = true;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            ui.postDelayed(this, 400);
        }
    };

    private int dp(float v) { return UI.dp(this, v); }

    private static String fmt(long ms) {
        long s = Math.max(0, ms) / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    private ImageView button(int res, int tint, int boxDp, float padDp) {
        ImageView v = UI.icon(this, res, tint, padDp);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(boxDp), dp(boxDp)));
        return v;
    }

    private LinearLayout slot(View v) {
        LinearLayout l = UI.row(this);
        l.setGravity(Gravity.CENTER);
        l.addView(v);
        l.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return l;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(UI.BG);

        root = new FrameLayout(this);
        root.setBackgroundColor(UI.BG);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0.7f);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x33000000, 0x99121212, UI.BG}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout body = UI.col(this);
        UI.insets(body);
        LinearLayout inner = UI.col(this);
        inner.setPadding(dp(24), dp(8), dp(24), dp(16));
        body.addView(inner, new LinearLayout.LayoutParams(-1, -1));
        root.addView(body, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = UI.row(this);
        ImageView down = button(R.drawable.ic_down, UI.TEXT, 44, 8);
        down.setOnClickListener(v -> finish());
        top.addView(down);
        LinearLayout mid = UI.col(this);
        mid.setGravity(Gravity.CENTER);
        mid.addView(UI.text(this, "PLAYING FROM", 10, UI.SUB, true));
        mid.addView(UI.text(this, "YUTA MUSIC", 13, UI.TEXT, true));
        top.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(new View(this), new LinearLayout.LayoutParams(dp(44), dp(44)));
        inner.addView(top);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int artSize = Math.min(dm.widthPixels - dp(48), (int) (dm.heightPixels * 0.40f));
        art = new ImageView(this);
        UI.round(art, 16);
        art.setElevation(dp(24));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(artSize, artSize);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        ap.topMargin = dp(22);
        ap.bottomMargin = dp(26);
        inner.addView(art, ap);

        LinearLayout info = UI.row(this);
        LinearLayout names = UI.col(this);
        title = UI.line(this, "", 22, UI.TEXT, true);
        artist = UI.line(this, "", 15, UI.SUB, false);
        names.addView(title);
        names.addView(artist);
        info.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        likeBtn = button(R.drawable.ic_heart, UI.SUB, 48, 9);
        likeBtn.setOnClickListener(v -> {
            Track t = MusicPlaybackService.current();
            if (t == null) return;
            store.toggleLike(t);
            tick();
            likeBtn.animate().scaleX(1.3f).scaleY(1.3f).setDuration(120)
                    .withEndAction(() -> likeBtn.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start();
        });
        info.addView(likeBtn);
        inner.addView(info);

        seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setProgressTintList(ColorStateList.valueOf(UI.TEXT));
        seek.setThumbTintList(ColorStateList.valueOf(UI.TEXT));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                ExoPlayer p = MusicPlaybackService.player();
                if (fromUser && p != null && p.getDuration() > 0) posText.setText(fmt(p.getDuration() * progress / 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                ExoPlayer p = MusicPlaybackService.player();
                if (p != null && p.getDuration() > 0) p.seekTo(p.getDuration() * s.getProgress() / 1000);
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(36));
        sp.topMargin = dp(14);
        inner.addView(seek, sp);

        LinearLayout times = UI.row(this);
        posText = UI.text(this, "0:00", 12, UI.SUB, false);
        durText = UI.text(this, "0:00", 12, UI.SUB, false);
        times.addView(posText, new LinearLayout.LayoutParams(0, -2, 1));
        times.addView(durText);
        inner.addView(times);

        LinearLayout controls = UI.row(this);
        controls.setGravity(Gravity.CENTER);
        shuffleBtn = button(R.drawable.ic_shuffle, UI.SUB, 48, 12);
        ImageView prev = button(R.drawable.ic_prev, UI.TEXT, 56, 12);
        playBtn = button(R.drawable.ic_play, UI.BG, 72, 18);
        playBtn.setBackground(UI.oval(UI.TEXT));
        ImageView next = button(R.drawable.ic_next, UI.TEXT, 56, 12);
        repeatBtn = button(R.drawable.ic_repeat, UI.SUB, 48, 12);
        for (View v : new View[]{shuffleBtn, prev, playBtn, next, repeatBtn}) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            lp.leftMargin = dp(6);
            lp.rightMargin = dp(6);
            controls.addView(v);
            UI.press(v);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(10);
        inner.addView(controls, cp);

        shuffleBtn.setOnClickListener(v -> {
            ExoPlayer p = MusicPlaybackService.player();
            if (p != null) p.setShuffleModeEnabled(!p.getShuffleModeEnabled());
        });
        prev.setOnClickListener(v -> {
            ExoPlayer p = MusicPlaybackService.player();
            if (p != null) p.seekToPrevious();
        });
        playBtn.setOnClickListener(v -> MusicPlaybackService.toggle(this));
        next.setOnClickListener(v -> {
            ExoPlayer p = MusicPlaybackService.player();
            if (p != null) p.seekToNext();
        });
        repeatBtn.setOnClickListener(v -> {
            ExoPlayer p = MusicPlaybackService.player();
            if (p == null) return;
            int m = p.getRepeatMode();
            p.setRepeatMode(m == Player.REPEAT_MODE_OFF ? Player.REPEAT_MODE_ALL
                    : m == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        });

        LinearLayout bottom = UI.row(this);
        ImageView timer = button(R.drawable.ic_timer, UI.SUB, 48, 12);
        timer.setOnClickListener(v -> showSleepTimer());
        speedTxt = UI.text(this, "1x", 14, UI.SUB, true);
        speedTxt.setGravity(Gravity.CENTER);
        speedTxt.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        speedTxt.setOnClickListener(v -> cycleSpeed());
        dlBtn = button(R.drawable.ic_download, UI.SUB, 48, 12);
        dlBtn.setOnClickListener(v -> onDownloadClick());
        ImageView queue = button(R.drawable.ic_queue, UI.SUB, 48, 12);
        queue.setOnClickListener(v -> showQueue());
        bottom.addView(slot(timer));
        bottom.addView(slot(speedTxt));
        bottom.addView(slot(dlBtn));
        bottom.addView(slot(queue));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(14);
        inner.addView(bottom, bp);

        setContentView(root);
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
    }

    @Override protected void onPause() {
        ui.removeCallbacks(ticker);
        super.onPause();
    }

    private void bindTrack(Track t) {
        shownId = t.id;
        title.setText(t.title);
        artist.setText(t.artist);
        applyBackdrop(UI.darken(Images.colorFor(t), 0.6f), null);
        art.setAlpha(0f);
        art.animate().alpha(1f).setDuration(300).start();
        Images.bind(art, t, 360, bmp -> applyBackdrop(Images.dominant(bmp, 0.55f), bmp));
    }

    private void applyBackdrop(int color, Bitmap bmp) {
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{color, UI.BG}));
        if (bmp != null) backdrop.setImageBitmap(Images.blurry(bmp));
        else backdrop.setImageDrawable(null);
    }

    private void cycleSpeed() {
        ExoPlayer p = MusicPlaybackService.player();
        if (p == null) return;
        float cur = p.getPlaybackParameters().speed;
        int idx = 1;
        for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - cur) < 0.01f) idx = i;
        float next = SPEEDS[(idx + 1) % SPEEDS.length];
        p.setPlaybackSpeed(next);
        tick();
    }

    private void onDownloadClick() {
        final Track t = MusicPlaybackService.current();
        if (t == null) return;
        if (Downloads.has(this, t.id)) {
            new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setTitle("Remove download?")
                    .setMessage("\"" + t.title + "\" will be deleted from this phone. You can still stream it.")
                    .setPositiveButton("Remove", (d, w) -> { Downloads.delete(this, t.id); tick(); })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else if (!t.local) {
            Downloads.start(this, t, null);
        }
    }

    private void tick() {
        ExoPlayer p = MusicPlaybackService.player();
        Track t = MusicPlaybackService.current();
        if (p == null || t == null) { finish(); return; }
        if (!t.id.equals(shownId)) bindTrack(t);
        boolean playing = p.isPlaying();
        if (playing != lastPlaying || firstTick) {
            lastPlaying = playing;
            firstTick = false;
            playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
            float s = playing ? 1f : 0.88f;
            art.animate().scaleX(s).scaleY(s).setDuration(300).start();
        }
        long d = p.getDuration(), pos = p.getCurrentPosition();
        if (d > 0) {
            durText.setText(fmt(d));
            if (!dragging) {
                seek.setProgress((int) (pos * 1000 / d));
                posText.setText(fmt(pos));
            }
        }
        boolean liked = store.isLiked(t.id);
        likeBtn.setImageResource(liked ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
        likeBtn.setColorFilter(liked ? UI.ACCENT : UI.SUB);
        shuffleBtn.setColorFilter(p.getShuffleModeEnabled() ? UI.ACCENT : UI.SUB);
        int m = p.getRepeatMode();
        repeatBtn.setImageResource(m == Player.REPEAT_MODE_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        repeatBtn.setColorFilter(m == Player.REPEAT_MODE_OFF ? UI.SUB : UI.ACCENT);

        float sp = p.getPlaybackParameters().speed;
        speedTxt.setText((sp == (int) sp ? String.valueOf((int) sp) : String.valueOf(sp)) + "x");
        speedTxt.setTextColor(Math.abs(sp - 1f) < 0.01f ? UI.SUB : UI.ACCENT);

        boolean has = Downloads.has(this, t.id);
        if (has) {
            dlBtn.setVisibility(View.VISIBLE);
            dlBtn.setImageResource(R.drawable.ic_downloaded);
            dlBtn.setColorFilter(UI.ACCENT);
        } else if (t.local) {
            dlBtn.setVisibility(View.INVISIBLE);
        } else {
            dlBtn.setVisibility(View.VISIBLE);
            dlBtn.setImageResource(R.drawable.ic_download);
            dlBtn.setColorFilter(Downloads.isActive(t.id) ? UI.ACCENT : UI.SUB);
            dlBtn.setAlpha(!t.downloadable ? 0.35f : 1f);
        }
    }

    private void showQueue() {
        List<Track> q = MusicPlaybackService.queue();
        ExoPlayer p = MusicPlaybackService.player();
        if (q.isEmpty() || p == null) return;
        int cur = p.getCurrentMediaItemIndex();
        String[] items = new String[q.size()];
        for (int i = 0; i < q.size(); i++) items[i] = (i == cur ? "\u25B6  " : "      ") + q.get(i).title + " \u2022 " + q.get(i).artist;
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Up next")
                .setItems(items, (d, which) -> {
                    ExoPlayer pl = MusicPlaybackService.player();
                    if (pl != null) { pl.seekTo(which, 0); pl.play(); }
                })
                .show();
    }

    private void showSleepTimer() {
        final String[] labels = {"Off", "5 minutes", "15 minutes", "30 minutes", "60 minutes"};
        final int[] mins = {0, 5, 15, 30, 60};
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Sleep timer")
                .setItems(labels, (d, which) -> {
                    if (sleepTask != null) SLEEP.removeCallbacks(sleepTask);
                    sleepTask = null;
                    if (mins[which] > 0) {
                        sleepTask = MusicPlaybackService::pause;
                        SLEEP.postDelayed(sleepTask, mins[which] * 60000L);
                        Toast.makeText(this, "Music will pause in " + labels[which], Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Sleep timer off", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }
}
