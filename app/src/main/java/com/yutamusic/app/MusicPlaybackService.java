package com.yutamusic.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MusicPlaybackService extends MediaSessionService {
    public static final String ACTION_PLAY_QUEUE = "com.yutamusic.app.PLAY_QUEUE";
    public static final String ACTION_STOP = "com.yutamusic.app.STOP";

    private static ExoPlayer sPlayer;
    private static final List<Track> sQueue = new ArrayList<>();
    private static int sStart = 0;
    private MediaSession session;

    public static ExoPlayer player() { return sPlayer; }

    public static List<Track> queue() { return new ArrayList<>(sQueue); }

    public static Track current() {
        ExoPlayer p = sPlayer;
        if (p == null) return null;
        int i = p.getCurrentMediaItemIndex();
        return i >= 0 && i < sQueue.size() ? sQueue.get(i) : null;
    }

    public static void playQueue(Context c, List<Track> tracks, int index) {
        if (tracks == null || tracks.isEmpty()) return;
        sQueue.clear();
        sQueue.addAll(tracks);
        sStart = Math.max(0, Math.min(index, tracks.size() - 1));
        start(c, ACTION_PLAY_QUEUE);
    }

    public static void toggle(Context c) {
        ExoPlayer p = sPlayer;
        if (p == null) return;
        if (p.isPlaying()) p.pause(); else p.play();
    }

    public static void pause() {
        if (sPlayer != null) sPlayer.pause();
    }

    public static void addToQueue(Context c, Track t) {
        if (sPlayer == null || sQueue.isEmpty()) {
            playQueue(c, Collections.singletonList(t), 0);
            return;
        }
        sQueue.add(t);
        sPlayer.addMediaItem(item(t));
    }

    public static void playNext(Context c, Track t) {
        if (sPlayer == null || sQueue.isEmpty()) {
            playQueue(c, Collections.singletonList(t), 0);
            return;
        }
        int at = Math.max(0, Math.min(sPlayer.getCurrentMediaItemIndex() + 1, sQueue.size()));
        sQueue.add(at, t);
        sPlayer.addMediaItem(at, item(t));
    }

    private static void start(Context c, String action) {
        Intent i = new Intent(c, MusicPlaybackService.class).setAction(action);
        try {
            c.startService(i);
        } catch (Exception e) {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        }
    }

    private static MediaItem item(Track t) {
        MediaMetadata.Builder mb = new MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist);
        if (!t.artwork.isEmpty()) mb.setArtworkUri(Uri.parse(t.artwork));
        return new MediaItem.Builder().setMediaId(t.id).setUri(t.uri).setMediaMetadata(mb.build()).build();
    }

    @Override public void onCreate() {
        super.onCreate();
        Map<String, String> headers = new HashMap<>();
        String apiKey = SecurePrefs.getApiKey(this);
        if (!apiKey.isEmpty()) headers.put("x-api-key", apiKey);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("YUTA-MUSIC/1.0 Android")
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(headers);
        DefaultDataSource.Factory data = new DefaultDataSource.Factory(this, http);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build();
        final ExoPlayer p = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(data))
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        p.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException error) {
                Toast.makeText(getApplicationContext(), "Couldn't play this track", Toast.LENGTH_SHORT).show();
                if (p.hasNextMediaItem()) { p.seekToNextMediaItem(); p.prepare(); p.play(); }
            }
        });
        sPlayer = p;
        session = new MediaSession.Builder(this, p).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        int result = super.onStartCommand(intent, flags, startId);
        if (intent != null && sPlayer != null) {
            String action = intent.getAction();
            if (ACTION_PLAY_QUEUE.equals(action) && !sQueue.isEmpty()) {
                List<MediaItem> items = new ArrayList<>();
                for (Track t : sQueue) items.add(item(t));
                sPlayer.setMediaItems(items, sStart, 0);
                sPlayer.prepare();
                sPlayer.play();
            } else if (ACTION_STOP.equals(action)) {
                sPlayer.stop();
                stopSelf();
            }
        }
        return result;
    }

    @Nullable @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Override public void onDestroy() {
        if (session != null) { session.release(); session = null; }
        if (sPlayer != null) { sPlayer.release(); sPlayer = null; }
        super.onDestroy();
    }
}
