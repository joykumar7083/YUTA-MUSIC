package com.yutamusic.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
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

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Store store;
    private LinearLayout root;
    private ImageView art, likeBtn, playBtn, shuffleBtn, repeatBtn;
    private TextView title, artist, posText, durText;
    private SeekBar seek;
    private boolean dragging = false;
    private String shownId = "";
    private boolean lastPlaying = false;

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

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        getWindow().setStatusBarColor(UI.BG);
        getWindow().setNavigationBarColor(UI.BG);

        root = UI.col(this);
        root.setBackgroundColor(UI.BG);
        UI.insets(root);

        LinearLayout body = UI.col(this);
        body.setPadding(dp(24), dp(8), dp(24), dp(16));
        root.addView(body, new LinearLayout.LayoutParams(-1, -1));

        LinearLayout top = UI.row(this);
        ImageView down = button(R.drawable.ic_down, UI.TEXT, 44, 8);
        down.setOnClickListener(v -> finish());
        top.addView(down);
        TextView label = UI.text(this, "Now playing", 13, UI.TEXT, true);
        label.setGravity(Gravity.CENTER);
        top.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(new View(this), new LinearLayout.LayoutParams(dp(44), dp(44)));
        body.addView(top);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int artSize = Math.min(dm.widthPixels - dp(48), (int) (dm.heightPixels * 0.38f));
        art = new ImageView(this);
        UI.round(art, 12);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(artSize, artSize);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        ap.topMargin = dp(20);
        ap.bottomMargin = dp(24);
        body.addView(art, ap);

        LinearLayout info = UI.row(this);
        LinearLayout names = UI.col(this);
        title = UI.line(this, "", 22, UI.TEXT, true);
        artist = UI.line(this, "", 15, UI.SUB, false);
        names.addView(title);
        names.addView(artist);
        info.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        likeBtn = button(R.drawable.ic_heart, UI.SUB, 44, 8);
        likeBtn.setOnClickListener(v -> {
            Track t = MusicPlaybackService.current();
            if (t != null) { store.toggleLike(t); tick(); }
        });
        info.addView(likeBtn);
        body.addView(info);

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
        body.addView(seek, sp);

        LinearLayout times = UI.row(this);
        posText = UI.text(this, "0:00", 12, UI.SUB, false);
        durText = UI.text(this, "0:00", 12, UI.SUB, false);
        times.addView(posText, new LinearLayout.LayoutParams(0, -2, 1));
        times.addView(durText);
        body.addView(times);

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
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(10);
        body.addView(controls, cp);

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
        ImageView queue = button(R.drawable.ic_queue, UI.SUB, 48, 12);
        queue.setOnClickListener(v -> showQueue());
        bottom.addView(timer);
        bottom.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        bottom.addView(queue);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(14);
        body.addView(bottom, bp);

        setContentView(root);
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
        setBackdrop(0xFF2A2650);
        Images.bind(art, t, 320, bmp -> setBackdrop(avg(bmp)));
    }

    private int avg(Bitmap b) {
        try {
            int c = Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
            return Color.rgb((int) (Color.red(c) * 0.55f), (int) (Color.green(c) * 0.55f), (int) (Color.blue(c) * 0.55f));
        } catch (Exception e) {
            return 0xFF2A2650;
        }
    }

    private void setBackdrop(int color) {
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{color, UI.BG}));
    }

    private void tick() {
        ExoPlayer p = MusicPlaybackService.player();
        Track t = MusicPlaybackService.current();
        if (p == null || t == null) { finish(); return; }
        if (!t.id.equals(shownId)) bindTrack(t);
        boolean playing = p.isPlaying();
        if (playing != lastPlaying || playBtn.getTag() == null) {
            lastPlaying = playing;
            playBtn.setTag("set");
            playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        long d = p.getDuration(), pos = p.getCurrentPosition();
        if (d > 0) {
            durText.setText(fmt(d));
            if (!dragging) {
                seek.setProgress((int) (pos * 1000 / d));
                posText.setText(fmt(pos));
            }
        }
        likeBtn.setImageResource(store.isLiked(t.id) ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
        likeBtn.setColorFilter(store.isLiked(t.id) ? UI.ACCENT : UI.SUB);
        shuffleBtn.setColorFilter(p.getShuffleModeEnabled() ? UI.ACCENT : UI.SUB);
        int m = p.getRepeatMode();
        repeatBtn.setImageResource(m == Player.REPEAT_MODE_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        repeatBtn.setColorFilter(m == Player.REPEAT_MODE_OFF ? UI.SUB : UI.ACCENT);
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
