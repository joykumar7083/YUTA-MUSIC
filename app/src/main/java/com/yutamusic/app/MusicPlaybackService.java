package com.yutamusic.app;

import android.content.Intent;import android.net.Uri;import androidx.annotation.Nullable;import androidx.media3.common.MediaItem;import androidx.media3.common.MediaMetadata;import androidx.media3.datasource.DefaultHttpDataSource;import androidx.media3.exoplayer.ExoPlayer;import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;import androidx.media3.session.MediaSession;import androidx.media3.session.MediaSessionService;import java.util.HashMap;import java.util.Map;

public class MusicPlaybackService extends MediaSessionService {
 private ExoPlayer player;
 private MediaSession session;
 public static final String ACTION_PLAY="com.yutamusic.app.PLAY",ACTION_TOGGLE="com.yutamusic.app.TOGGLE",ACTION_STOP="com.yutamusic.app.STOP";
 public static final String EXTRA_URI="uri",EXTRA_TITLE="title",EXTRA_ARTIST="artist";
 public static void play(android.content.Context c,String uri,String title,String artist){Intent i=new Intent(c,MusicPlaybackService.class).setAction(ACTION_PLAY).putExtra(EXTRA_URI,uri).putExtra(EXTRA_TITLE,title).putExtra(EXTRA_ARTIST,artist);if(android.os.Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);}
 public static void toggle(android.content.Context c){Intent i=new Intent(c,MusicPlaybackService.class).setAction(ACTION_TOGGLE);if(android.os.Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);}
 @Override public void onCreate(){super.onCreate();Map<String,String> headers=new HashMap<>();String apiKey=SecurePrefs.getApiKey(this);if(!apiKey.isEmpty())headers.put("x-api-key",apiKey);DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setUserAgent("YUTA-MUSIC/1.0 Android").setConnectTimeoutMs(15000).setReadTimeoutMs(20000).setDefaultRequestProperties(headers);player=new ExoPlayer.Builder(this).setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(http)).build();session=new MediaSession.Builder(this,player).build();}
 @Override public int onStartCommand(Intent intent,int flags,int startId){if(intent!=null){String action=intent.getAction();if(ACTION_PLAY.equals(action)){String uri=intent.getStringExtra(EXTRA_URI);if(uri!=null){MediaMetadata metadata=new MediaMetadata.Builder().setTitle(intent.getStringExtra(EXTRA_TITLE)).setArtist(intent.getStringExtra(EXTRA_ARTIST)).build();MediaItem item=new MediaItem.Builder().setUri(Uri.parse(uri)).setMediaMetadata(metadata).build();player.setMediaItem(item);player.prepare();player.play();}}else if(ACTION_TOGGLE.equals(action)){if(player.isPlaying())player.pause();else player.play();}else if(ACTION_STOP.equals(action)){player.stop();stopSelf();}}return START_STICKY;}
 @Nullable @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo){return session;}
 @Override public void onDestroy(){if(session!=null){session.release();session=null;}if(player!=null){player.release();player=null;}super.onDestroy();}
}
