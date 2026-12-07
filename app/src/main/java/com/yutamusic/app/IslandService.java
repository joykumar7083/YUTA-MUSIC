package com.yutamusic.app;

import android.animation.ValueAnimator;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.content.res.ColorStateList;
import androidx.media3.exoplayer.ExoPlayer;

/** Dynamic Island style pill: shows while music plays and the app is in the background. */
public class IslandService extends Service {
    private static int sVisible = 0;

    public static void onAppStart() { sVisible++; }
    public static void onAppStop() { if (sVisible > 0) sVisible--; }

    public static boolean canDraw(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    public static void start(Context c) {
        if (!canDraw(c)) return;
        try { c.startService(new Intent(c, IslandService.class)); } catch (Exception ignored) {}
    }

    public static void stop(Context c) { c.stopService(new Intent(c, IslandService.class)); }

    public static Intent permissionIntent(Context c) {
        return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName()));
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private FrameLayout host, pill;
    private GradientDrawable pillBg;
    private FrameLayout.LayoutParams pillLp;
    private LinearLayout compact, expanded;
    private ImageView cCover, eCover, playBtn;
    private TextView eTitle, eArtist;
    private ProgressBar prog;
    private final View[] barsC = new View[3], barsE = new View[3];
    private ValueAnimator eq;
    private boolean attached = false, isExpanded = false, lastPlaying = false;
    private String shownId = "";

    private final Runnable collapse = () -> animateTo(false);
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            update();
            ui.postDelayed(this, 500);
        }
    };

    private int dp(float v) { return UI.dp(this, v); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        build();
        ui.post(poll);
    }

    @Override public int onStartCommand(Intent i, int f, int id) { return START_STICKY; }

    @Override public void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (eq != null) eq.cancel();
        if (attached) { try { wm.removeView(host); } catch (Exception ignored) {} attached = false; }
        super.onDestroy();
    }

    private LinearLayout bars(View[] out) {
        LinearLayout l = UI.row(this);
        l.setGravity(Gravity.BOTTOM);
        for (int i = 0; i < 3; i++) {
            View b = new View(this);
            b.setBackground(UI.shape(this, UI.ACCENT, 2));
            b.setPivotY(dp(14));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(3), dp(14));
            lp.rightMargin = dp(2);
            l.addView(b, lp);
            out[i] = b;
        }
        return l;
    }

    private ImageView ctl(int res, int tint, int box, float pad) {
        ImageView v = UI.icon(this, res, tint, pad);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(box), dp(box)));
        return v;
    }

    private void build() {
        host = new FrameLayout(this);
        pill = new FrameLayout(this);
        pillBg = UI.shape(this, 0xFF000000, 18);
        pill.setBackground(pillBg);
        pill.setElevation(dp(10));

        compact = UI.row(this);
        compact.setPadding(dp(6), 0, dp(14), 0);
        cCover = new ImageView(this);
        UI.round(cCover, 12);
        compact.addView(cCover, new LinearLayout.LayoutParams(dp(24), dp(24)));
        compact.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        compact.addView(bars(barsC), new LinearLayout.LayoutParams(-2, dp(14)));
        pill.addView(compact, new FrameLayout.LayoutParams(-1, -1));

        expanded = UI.col(this);
        expanded.setPadding(dp(16), dp(14), dp(16), dp(12));
        expanded.setAlpha(0f);
        expanded.setVisibility(View.GONE);
        LinearLayout top = UI.row(this);
        eCover = new ImageView(this);
        UI.round(eCover, 12);
        top.addView(eCover, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout names = UI.col(this);
        names.setPadding(dp(12), 0, dp(8), 0);
        eTitle = UI.line(this, "", 15, UI.TEXT, true);
        eArtist = UI.line(this, "", 13, UI.SUB, false);
        names.addView(eTitle);
        names.addView(eArtist);
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(bars(barsE), new LinearLayout.LayoutParams(-2, dp(14)));
        top.setOnClickListener(v -> openApp());
        expanded.addView(top);

        LinearLayout controls = UI.row(this);
        controls.setGravity(Gravity.CENTER);
        ImageView prev = ctl(R.drawable.ic_prev, UI.TEXT, 44, 10);
        playBtn = ctl(R.drawable.ic_pause, UI.TEXT, 48, 10);
        ImageView next = ctl(R.drawable.ic_next, UI.TEXT, 44, 10);
        prev.setOnClickListener(v -> { ExoPlayer p = MusicPlaybackService.player(); if (p != null) p.seekToPrevious(); keepOpen(); });
        playBtn.setOnClickListener(v -> { MusicPlaybackService.toggle(this); keepOpen(); });
        next.setOnClickListener(v -> { ExoPlayer p = MusicPlaybackService.player(); if (p != null) p.seekToNext(); keepOpen(); });
        controls.addView(prev);
        controls.addView(playBtn);
        controls.addView(next);
        expanded.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prog.setMax(1000);
        prog.setProgressTintList(ColorStateList.valueOf(UI.TEXT));
        prog.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, dp(3));
        pp.topMargin = dp(4);
        expanded.addView(prog, pp);
        pill.addView(expanded, new FrameLayout.LayoutParams(-1, -1));

        compact.setOnClickListener(v -> { animateTo(true); keepOpen(); });
        compact.setOnLongClickListener(v -> { openApp(); return true; });

        pillLp = new FrameLayout.LayoutParams(dp(168), dp(36));
        host.addView(pill, pillLp);

        eq = ValueAnimator.ofFloat(0f, (float) (2 * Math.PI));
        eq.setDuration(900);
        eq.setRepeatCount(ValueAnimator.INFINITE);
        eq.setInterpolator(new LinearInterpolator());
        eq.addUpdateListener(a -> {
            float p = (Float) a.getAnimatedValue();
            for (int k = 0; k < 3; k++) {
                float s = 0.3f + 0.7f * Math.abs((float) Math.sin(p + k * 1.1f));
                barsC[k].setScaleY(s);
                barsE[k].setScaleY(s);
            }
        });
    }

    private void keepOpen() {
        ui.removeCallbacks(collapse);
        ui.postDelayed(collapse, 5000);
    }

    private void openApp() {
        Intent i = new Intent(this, NowPlayingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (Exception ignored) {}
        animateTo(false);
    }

    private void animateTo(final boolean expand) {
        if (expand == isExpanded) return;
        isExpanded = expand;
        final int fromW = pillLp.width, fromH = pillLp.height;
        final int toW = dp(expand ? 340 : 168), toH = dp(expand ? 150 : 36);
        if (expand) expanded.setVisibility(View.VISIBLE);
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(300);
        va.setInterpolator(new DecelerateInterpolator(1.6f));
        va.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            pillLp.width = (int) (fromW + (toW - fromW) * f);
            pillLp.height = (int) (fromH + (toH - fromH) * f);
            pill.setLayoutParams(pillLp);
            pillBg.setCornerRadius(dp(expand ? 18 + 12 * f : 30 - 12 * f));
            compact.setAlpha(expand ? 1f - f : f);
            expanded.setAlpha(expand ? f : 1f - f);
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (!expand) expanded.setVisibility(View.GONE);
            }
        });
        va.start();
    }

    private void attach() {
        if (attached) return;
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(8);
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try {
            wm.addView(host, lp);
            attached = true;
        } catch (Exception e) {
            stopSelf();
        }
    }

    private void update() {
        ExoPlayer p = MusicPlaybackService.player();
        Track t = MusicPlaybackService.current();
        boolean show = p != null && t != null && sVisible == 0
                && Store.get(this).islandEnabled() && canDraw(this);
        if (!show) {
            if (attached && host.getVisibility() != View.GONE) {
                ui.removeCallbacks(collapse);
                host.setVisibility(View.GONE);
                if (isExpanded) { isExpanded = false; pillLp.width = dp(168); pillLp.height = dp(36); pill.setLayoutParams(pillLp); expanded.setVisibility(View.GONE); compact.setAlpha(1f); }
                if (eq.isRunning()) eq.cancel();
            }
            return;
        }
        attach();
        if (!attached) return;
        if (host.getVisibility() != View.VISIBLE) host.setVisibility(View.VISIBLE);

        if (!t.id.equals(shownId)) {
            boolean first = shownId.isEmpty();
            shownId = t.id;
            Images.bind(cCover, t, 24, null);
            Images.bind(eCover, t, 52, null);
            eTitle.setText(t.title);
            eArtist.setText(t.artist);
            if (!first) { animateTo(true); keepOpen(); }
        }
        boolean playing = p.isPlaying();
        if (playing != lastPlaying || playBtn.getTag() == null) {
            lastPlaying = playing;
            playBtn.setTag("set");
            playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        if (playing && !eq.isRunning()) eq.start();
        else if (!playing && eq.isRunning()) {
            eq.cancel();
            for (int k = 0; k < 3; k++) { barsC[k].setScaleY(0.3f); barsE[k].setScaleY(0.3f); }
        }
        if (isExpanded) {
            long d = p.getDuration(), pos = p.getCurrentPosition();
            prog.setProgress(d > 0 ? (int) (pos * 1000 / d) : 0);
        }
    }
}
