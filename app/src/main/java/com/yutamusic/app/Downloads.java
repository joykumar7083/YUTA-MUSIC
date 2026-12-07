package com.yutamusic.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Saves Audius tracks (only ones the artist allows) into app storage for offline playback. */
public final class Downloads {
    private static final String CHANNEL = "yuta_downloads";
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> ACTIVE = Collections.synchronizedSet(new HashSet<String>());

    private Downloads() {}

    public static boolean isActive(String id) { return ACTIVE.contains(id); }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "downloads");
        d.mkdirs();
        return d;
    }

    private static File fileOf(String uri) {
        try {
            String p = Uri.parse(uri).getPath();
            return p == null ? null : new File(p);
        } catch (Exception e) {
            return null;
        }
    }

    private static String safe(String id) { return id.replaceAll("[^A-Za-z0-9_-]", "_"); }

    public static boolean has(Context c, String id) {
        Track t = Store.get(c).downloaded(id);
        if (t == null) return false;
        File f = fileOf(t.uri);
        return f != null && f.exists();
    }

    /** If the track is downloaded, return the offline copy so it plays without internet. */
    public static Track resolve(Context c, Track t) {
        if (t.local) return t;
        Track d = Store.get(c).downloaded(t.id);
        if (d != null && has(c, t.id)) return d;
        return t;
    }

    public static void toast(final Context c, final String msg) {
        MAIN.post(() -> Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_SHORT).show());
    }

    public static void delete(Context c, String id) {
        Track t = Store.get(c).downloaded(id);
        if (t != null) {
            File f = fileOf(t.uri);
            if (f != null) f.delete();
            if (t.artwork.startsWith("file:")) {
                File a = fileOf(t.artwork);
                if (a != null) a.delete();
            }
        }
        Store.get(c).removeDownload(id);
    }

    public static void start(final Context ctx, final Track t, final Runnable onChange) {
        final Context c = ctx.getApplicationContext();
        if (t.local) { toast(c, "This song is already on your phone"); return; }
        if (!t.downloadable) { toast(c, "The artist hasn't allowed downloads for this track"); return; }
        if (has(c, t.id)) { toast(c, "Already downloaded"); return; }
        if (!ACTIVE.add(t.id)) { toast(c, "Already downloading"); return; }
        toast(c, "Downloading \u201C" + t.title + "\u201D");
        if (onChange != null) MAIN.post(onChange);
        POOL.execute(() -> {
            final int nid = 4000 + (t.id.hashCode() & 0xffff);
            File tmp = null;
            try {
                File d = dir(c);
                String name = safe(t.id);
                tmp = new File(d, name + ".part");
                File out = new File(d, name + ".mp3");
                HttpURLConnection con = (HttpURLConnection) new URL(AudiusApi.streamUrl(t.id)).openConnection();
                con.setConnectTimeout(15000);
                con.setReadTimeout(20000);
                con.setInstanceFollowRedirects(true);
                String key = SecurePrefs.getApiKey(c);
                if (!key.isEmpty()) con.setRequestProperty("x-api-key", key);
                int code = con.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                long total = con.getContentLengthLong();
                long done = 0;
                int lastPct = -1;
                try (InputStream in = con.getInputStream(); OutputStream os = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        os.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            int pct = (int) (done * 100 / total);
                            if (pct != lastPct && pct % 5 == 0) {
                                lastPct = pct;
                                notify(c, nid, t.title, "Downloading\u2026 " + pct + "%", pct, true);
                            }
                        }
                    }
                } finally {
                    con.disconnect();
                }
                if (out.exists()) out.delete();
                if (!tmp.renameTo(out)) throw new IOException("Couldn't save file");

                String cover = t.artwork;
                if (cover.startsWith("http")) {
                    try {
                        File img = new File(d, name + ".jpg");
                        HttpURLConnection cc = (HttpURLConnection) new URL(cover).openConnection();
                        cc.setConnectTimeout(8000);
                        cc.setReadTimeout(10000);
                        try (InputStream in = cc.getInputStream(); OutputStream os = new FileOutputStream(img)) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                        } finally {
                            cc.disconnect();
                        }
                        cover = Uri.fromFile(img).toString();
                    } catch (Exception ignored) {}
                }
                Track saved = new Track(t.id, t.title, t.artist, cover, Uri.fromFile(out).toString(), true);
                Store.get(c).addDownload(saved);
                notify(c, nid, t.title, "Downloaded", -1, false);
                toast(c, "Downloaded \u201C" + t.title + "\u201D");
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                notify(c, nid, t.title, "Download failed", -1, false);
                toast(c, "Download failed. Check your internet and try again.");
            } finally {
                ACTIVE.remove(t.id);
                if (onChange != null) MAIN.post(onChange);
            }
        });
    }

    private static void notify(Context c, int id, String title, String text, int progress, boolean ongoing) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW));
                b = new Notification.Builder(c, CHANNEL);
            } else {
                b = new Notification.Builder(c);
            }
            b.setSmallIcon(R.drawable.ic_download).setContentTitle(title).setContentText(text)
                    .setOngoing(ongoing).setOnlyAlertOnce(true);
            if (progress >= 0) b.setProgress(100, progress, false);
            nm.notify(id, b.build());
        } catch (Exception ignored) {}
    }
}
