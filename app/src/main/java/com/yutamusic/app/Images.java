package com.yutamusic.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Images {
    public interface Callback { void onLoaded(Bitmap bitmap); }

    private static final int[] PALETTE = {0xFF534AB7, 0xFF0F6E56, 0xFF993C1D, 0xFF185FA5, 0xFF993556, 0xFF854F0B, 0xFF3B6D11};
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(32 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Images() {}

    public static int colorFor(Track t) {
        return PALETTE[((t.title + t.artist).hashCode() & 0x7fffffff) % PALETTE.length];
    }

    /** Average colour of a bitmap, darkened by factor f (0..1). */
    public static int dominant(Bitmap b, float f) {
        try {
            int c = Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
            return Color.rgb((int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
        } catch (Exception e) {
            return 0xFF2A2650;
        }
    }

    /** Tiny upscaled bitmap = cheap, smooth blur look on every Android version. */
    public static Bitmap blurry(Bitmap b) {
        try { return Bitmap.createScaledBitmap(b, 16, 16, true); } catch (Exception e) { return b; }
    }

    public static ImageView cover(Context c, Track t, int sizeDp, float radiusDp) {
        ImageView v = new ImageView(c);
        UI.round(v, radiusDp);
        bind(v, t, sizeDp, null);
        return v;
    }

    public static void bind(ImageView v, Track t, int sizeDp, Callback cb) {
        Context c = v.getContext();
        v.setBackgroundColor(colorFor(t));
        int pad = UI.dp(c, sizeDp / 4f);
        v.setPadding(pad, pad, pad, pad);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageResource(R.drawable.ic_note);
        v.setColorFilter(0xCCFFFFFF);
        v.setTag(t.artwork);
        if (t.artwork.isEmpty()) return;
        load(c.getApplicationContext(), t.artwork, v, UI.dp(c, sizeDp), cb);
    }

    private static void show(ImageView v, Bitmap b) {
        v.setPadding(0, 0, 0, 0);
        v.clearColorFilter();
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setImageBitmap(b);
    }

    private static void load(final Context ctx, final String url, final ImageView v, final int px, final Callback cb) {
        final String key = url + "@" + px;
        Bitmap hit = CACHE.get(key);
        if (hit != null) {
            show(v, hit);
            if (cb != null) cb.onLoaded(hit);
            return;
        }
        POOL.execute(() -> {
            try {
                byte[] data = bytes(ctx, url);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                int sample = 1;
                while (o.outWidth / (sample * 2) >= px) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                final Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
                if (b == null) return;
                CACHE.put(key, b);
                MAIN.post(() -> {
                    if (url.equals(v.getTag())) {
                        show(v, b);
                        if (cb != null) cb.onLoaded(b);
                    }
                });
            } catch (Exception ignored) {}
        });
    }

    private static byte[] bytes(Context c, String url) throws Exception {
        if (url.startsWith("embedded:")) {
            String u = url.substring(9);
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                if (u.startsWith("content:") || u.startsWith("file:")) r.setDataSource(c, Uri.parse(u));
                else r.setDataSource(u);
                byte[] pic = r.getEmbeddedPicture();
                if (pic == null) throw new Exception("no embedded art");
                return pic;
            } finally {
                r.release();
            }
        }
        URLConnection con = new URL(url).openConnection();
        con.setConnectTimeout(8000);
        con.setReadTimeout(10000);
        if (con instanceof HttpURLConnection) ((HttpURLConnection) con).setInstanceFollowRedirects(true);
        try (InputStream in = con.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            if (con instanceof HttpURLConnection) ((HttpURLConnection) con).disconnect();
        }
    }
}
