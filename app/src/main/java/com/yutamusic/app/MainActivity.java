package com.yutamusic.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int BG=0xfff5f6fa, INK=0xff151923, MUTED=0xff818897, BLUE=0xff315efb, LINE=0xffe9ebf1;
    private LinearLayout content, homeTracks, localTracks, favoriteTracks;
    private TextView miniTitle, miniArtist, status;
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private List<AudiusApi.Track> trending=new ArrayList<>();
    private List<OfflineLibrary.Song> local=new ArrayList<>();
    private final Set<String> favorites=new HashSet<>();
    private String currentTitle="Choose something to play", currentArtist="YUTA MUSIC";
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private GradientDrawable stroke(int color,int radius,int border){GradientDrawable d=shape(color,radius);d.setStroke(dp(1),border);return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void space(LinearLayout p,int h){View v=new View(this);p.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void section(LinearLayout p,String title,String action,Runnable click){LinearLayout r=row();TextView a=text(title,20,INK,true);r.addView(a,new LinearLayout.LayoutParams(0,-2,1));TextView b=text(action,12,BLUE,true);r.addView(b);if(click!=null)b.setOnClickListener(v->click.run());p.addView(r);space(p,12);}
    @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(Color.WHITE);getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        favorites.addAll(getPreferences(0).getStringSet("favorites",new HashSet<>()));
        LinearLayout root=column();root.setBackgroundColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);content=column();content.setPadding(dp(20),dp(16),dp(20),dp(24));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(buildMiniPlayer());
        root.addView(buildBottomNav());
        setContentView(root);renderHome();loadTrending();requestAudioPermissionIfNeeded();
    }
    private View buildMiniPlayer(){LinearLayout wrap=column();wrap.setPadding(dp(14),dp(10),dp(14),dp(10));wrap.setBackgroundColor(Color.WHITE);View line=new View(this);line.setBackgroundColor(LINE);wrap.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout r=row();r.setPadding(0,dp(8),0,dp(3));TextView art=text("♫",24,BLUE,true);art.setGravity(Gravity.CENTER);art.setBackground(shape(0xffeaf0ff,13));r.addView(art,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout names=column();names.setPadding(dp(11),0,0,0);miniTitle=text(currentTitle,13,INK,true);miniArtist=text(currentArtist,11,MUTED,false);names.addView(miniTitle);names.addView(miniArtist);r.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        TextView play=text("▶",19,BLUE,true);play.setGravity(Gravity.CENTER);r.addView(play,new LinearLayout.LayoutParams(dp(44),dp(44)));play.setOnClickListener(v->MusicPlaybackService.toggle(this));r.setOnClickListener(v->openPlayer());wrap.addView(r);return wrap;}
    private View buildBottomNav(){LinearLayout nav=row();nav.setBackgroundColor(Color.WHITE);nav.setPadding(dp(10),dp(8),dp(10),dp(8));String[] labels={"⌂\nHome","⌕\nSearch","♫\nLibrary","♡\nLiked"};for(int i=0;i<labels.length;i++){final int tab=i;TextView item=text(labels[i],12,i==0?BLUE:MUTED,true);item.setGravity(Gravity.CENTER);nav.addView(item,new LinearLayout.LayoutParams(0,dp(48),1));item.setOnClickListener(v->{if(tab==0)renderHome();else if(tab==1)startActivity(new Intent(this,SearchActivity.class));else if(tab==2)renderLibrary();else renderFavorites();});}return nav;}
    private void renderHome(){content.removeAllViews();
        LinearLayout head=row();LinearLayout brand=column();brand.addView(text("YUTA MUSIC",11,BLUE,true));brand.addView(text("Good music, good mood.",23,INK,true));head.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView settings=text("⚙",21,INK,true);settings.setGravity(Gravity.CENTER);settings.setBackground(stroke(Color.WHITE,16,LINE));head.addView(settings,new LinearLayout.LayoutParams(dp(46),dp(46)));settings.setOnClickListener(v->startActivity(new Intent(this,SettingsActivity.class)));content.addView(head);
        space(content,20);LinearLayout search=row();search.setPadding(dp(16),0,dp(14),0);search.setBackground(stroke(Color.WHITE,16,LINE));TextView icon=text("⌕",24,MUTED,false);search.addView(icon);TextView hint=text("Songs, artists, albums...",14,MUTED,false);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,dp(52),1);hp.leftMargin=dp(10);search.addView(hint,hp);TextView go=text("SEARCH",10,BLUE,true);search.addView(go);content.addView(search);search.setOnClickListener(v->startActivity(new Intent(this,SearchActivity.class)));
        space(content,22);LinearLayout hero=column();hero.setPadding(dp(20),dp(19),dp(18),dp(18));GradientDrawable gd=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff253f9f,0xff5478f6,0xffa5b9ff});gd.setCornerRadius(dp(24));hero.setBackground(gd);
        hero.addView(text("YOUR DAILY SOUNDTRACK",10,0xffe4eaff,true));space(hero,8);hero.addView(text("Find your\nnext favourite.",26,Color.WHITE,true));space(hero,7);hero.addView(text("Fresh independent music, picked from Audius.",12,0xffe7edff,false));space(hero,15);
        TextView discover=text("EXPLORE MUSIC   →",11,0xff233d99,true);discover.setGravity(Gravity.CENTER);discover.setPadding(dp(15),dp(11),dp(15),dp(11));discover.setBackground(shape(Color.WHITE,30));hero.addView(discover,new LinearLayout.LayoutParams(-2,-2));discover.setOnClickListener(v->startActivity(new Intent(this,SearchActivity.class)));content.addView(hero);
        space(content,25);section(content,"Trending now","SEE ALL",()->startActivity(new Intent(this,SearchActivity.class)));
        homeTracks=column();content.addView(homeTracks);if(trending.isEmpty()){status=text("Loading tracks from Audius…",13,MUTED,false);homeTracks.addView(status);}else showTrending();
        space(content,25);section(content,"Your offline library","OPEN",()->renderLibrary());TextView offlineHint=text("Play music stored on your phone, even without internet.",12,MUTED,false);content.addView(offlineHint);
        space(content,14);Button scan=button("SCAN MY MUSIC",false);content.addView(scan);scan.setOnClickListener(v->requestAudioPermission());
        space(content,20);section(content,"Made for your collection","LIKED SONGS",()->renderFavorites());TextView favHint=text(favorites.size()+" songs saved to your favourites",12,MUTED,false);content.addView(favHint);
    }
    private Button button(String label,boolean primary){Button b=new Button(this);b.setText(label);b.setTextSize(11);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setAllCaps(false);b.setTextColor(primary?Color.WHITE:BLUE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?BLUE:0xffeaf0ff));return b;}
    private void loadTrending(){io.execute(()->{try{List<AudiusApi.Track> list=AudiusApi.trending(this);runOnUiThread(()->{trending=list;if(homeTracks!=null&&homeTracks.getParent()!=null){homeTracks.removeAllViews();showTrending();}});}catch(Exception e){runOnUiThread(()->{if(homeTracks!=null){homeTracks.removeAllViews();homeTracks.addView(text("Could not load trending. Check internet or API key in Settings.",12,MUTED,false));}});}});}
    private void showTrending(){if(homeTracks==null)return;homeTracks.removeAllViews();int count=Math.min(12,trending.size());if(count==0){homeTracks.addView(text("No tracks available right now.",13,MUTED,false));return;}for(int i=0;i<count;i++)addTrackRow(homeTracks,trending.get(i),i);}
    private void addTrackRow(LinearLayout parent,AudiusApi.Track track,int index){LinearLayout item=row();item.setPadding(dp(9),dp(8),dp(9),dp(8));item.setBackground(stroke(Color.WHITE,16,0xffedf0f5));LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,dp(70));ip.bottomMargin=dp(8);parent.addView(item,ip);
        ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackground(shape(0xffe8edfa,12));item.addView(cover,new LinearLayout.LayoutParams(dp(52),dp(52)));loadCover(track.artwork,cover);
        LinearLayout names=column();names.setPadding(dp(11),0,dp(6),0);names.addView(text(track.title,13,INK,true));TextView artist=text(track.artist,11,MUTED,false);artist.setMaxLines(1);names.addView(artist);item.addView(names,new LinearLayout.LayoutParams(0,-2,1));
        TextView like=text(favorites.contains(track.id)?"♥":"♡",20,favorites.contains(track.id)?0xffef476f:MUTED,true);item.addView(like,new LinearLayout.LayoutParams(dp(30),dp(40)));like.setOnClickListener(v->{if(favorites.contains(track.id))favorites.remove(track.id);else favorites.add(track.id);getPreferences(0).edit().putStringSet("favorites",new HashSet<>(favorites)).apply();like.setText(favorites.contains(track.id)?"♥":"♡");like.setTextColor(favorites.contains(track.id)?0xffef476f:MUTED);});
        TextView play=text("▶",15,BLUE,true);play.setGravity(Gravity.CENTER);item.addView(play,new LinearLayout.LayoutParams(dp(32),dp(40)));View.OnClickListener listener=v->{currentTitle=track.title;currentArtist=track.artist;miniTitle.setText(currentTitle);miniArtist.setText(currentArtist);MusicPlaybackService.play(this,track.streamUrl(),track.title,track.artist);};item.setOnClickListener(listener);play.setOnClickListener(listener);
    }
    private void loadCover(String src,ImageView target){if(src==null||src.isEmpty())return;io.execute(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(src).openConnection();c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setInstanceFollowRedirects(true);InputStream in=c.getInputStream();android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeStream(in);in.close();c.disconnect();if(bitmap!=null)runOnUiThread(()->target.setImageBitmap(bitmap));}catch(Exception ignored){}});}
    private void renderLibrary(){content.removeAllViews();content.addView(text("Your Library",26,INK,true));space(content,5);content.addView(text("All music saved on this device",13,MUTED,false));space(content,16);localTracks=column();content.addView(localTracks);if(local.isEmpty()){localTracks.addView(text("Tap scan to find songs stored on your phone.",13,MUTED,false));Button b=button("SCAN DEVICE",true);localTracks.addView(b);b.setOnClickListener(v->requestAudioPermission());}else showLocal();}
    private void showLocal(){localTracks.removeAllViews();for(OfflineLibrary.Song s:local){LinearLayout r=row();r.setPadding(dp(10),dp(9),dp(10),dp(9));r.setBackground(stroke(Color.WHITE,14,LINE));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(64));p.bottomMargin=dp(7);localTracks.addView(r,p);TextView art=text("♫",20,BLUE,true);art.setGravity(Gravity.CENTER);r.addView(art,new LinearLayout.LayoutParams(dp(42),dp(42)));LinearLayout n=column();n.setPadding(dp(10),0,0,0);n.addView(text(s.title,13,INK,true));n.addView(text(s.artist,11,MUTED,false));r.addView(n,new LinearLayout.LayoutParams(0,-2,1));r.setOnClickListener(v->{currentTitle=s.title;currentArtist=s.artist;miniTitle.setText(currentTitle);miniArtist.setText(currentArtist);MusicPlaybackService.play(this,s.uri,s.title,s.artist);});}}
    private void renderFavorites(){content.removeAllViews();content.addView(text("Liked Songs",26,INK,true));space(content,6);content.addView(text("Your personal collection",13,MUTED,false));space(content,16);favoriteTracks=column();content.addView(favoriteTracks);boolean found=false;for(AudiusApi.Track t:trending)if(favorites.contains(t.id)){addTrackRow(favoriteTracks,t,0);found=true;}if(!found)favoriteTracks.addView(text("Like tracks from Trending to see them here.",13,MUTED,false));}
    private void requestAudioPermissionIfNeeded(){String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;if(checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED)loadLocal();}
    private void requestAudioPermission(){String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{p},101);else loadLocal();}
    private void loadLocal(){io.execute(()->{List<OfflineLibrary.Song> found=OfflineLibrary.scan(this);runOnUiThread(()->{local=found;if(localTracks!=null)showLocal();if(status!=null)status.setText(found.size()+" tracks on this device");});});}
    private void openPlayer(){Toast.makeText(this,"Playback controls are available in the mini player and notification.",Toast.LENGTH_SHORT).show();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==101&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)loadLocal();}
    private void enableOverlay(){if(!Settings.canDrawOverlays(this)){startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));return;}startService(new Intent(this,FloatingPlayerService.class));Toast.makeText(this,"Floating player enabled",Toast.LENGTH_SHORT).show();}
    @Override protected void onDestroy(){io.shutdownNow();super.onDestroy();}
}
