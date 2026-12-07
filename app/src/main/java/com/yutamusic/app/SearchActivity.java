package com.yutamusic.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SearchActivity extends Activity {
 private final int BG=0xfff5f6fa,INK=0xff151923,MUTED=0xff818897,BLUE=0xff315efb;
 private LinearLayout results;private EditText query;private TextView status;private final ExecutorService worker=Executors.newFixedThreadPool(3);
 private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
 private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(Color.WHITE);getWindow().getDecorView().setSystemUiVisibility(0x00002000|0x00000010);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(22),dp(20),dp(12));root.setBackgroundColor(BG);
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);TextView back=label("‹",36,INK,false);top.addView(back,new LinearLayout.LayoutParams(dp(42),dp(48)));back.setOnClickListener(v->finish());top.addView(label("Search music",25,INK,true));root.addView(top);
  TextView sub=label("Find tracks, artists and new sounds.",13,0xff858c9a,false);sub.setPadding(0,dp(4),0,dp(18));root.addView(sub);
  LinearLayout box=new LinearLayout(this);box.setGravity(Gravity.CENTER_VERTICAL);box.setPadding(dp(14),0,dp(8),0);box.setBackground(bg(Color.WHITE,16));
  TextView searchIcon=label("⌕",24,MUTED,false);box.addView(searchIcon);query=new EditText(this);query.setSingleLine(true);query.setHint("Track, artist or mood");query.setTextColor(INK);query.setHintTextColor(0xffa2a8b3);query.setTextSize(14);query.setBackgroundColor(Color.TRANSPARENT);query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);box.addView(query,new LinearLayout.LayoutParams(0,dp(54),1));
  Button go=new Button(this);go.setText("GO");go.setTextSize(11);go.setTypeface(Typeface.DEFAULT,Typeface.BOLD);go.setTextColor(Color.WHITE);go.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));box.addView(go,new LinearLayout.LayoutParams(dp(60),dp(42)));root.addView(box);
  status=label("TRENDING ON AUDIUS",10,BLUE,true);status.setPadding(0,dp(20),0,dp(10));root.addView(status);
  ScrollView scroll=new ScrollView(this);results=new LinearLayout(this);results.setOrientation(1);scroll.addView(results);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  go.setOnClickListener(v->search());query.setOnEditorActionListener((v,a,e)->{search();return true;});setContentView(root);loadTrending();
 }
 private void loadTrending(){worker.execute(()->{try{List<AudiusApi.Track> tracks=AudiusApi.trending(this);runOnUiThread(()->showTracks(tracks,"TRENDING ON AUDIUS"));}catch(Exception e){runOnUiThread(()->status.setText("Could not load trending. Search after checking your connection."));}});}
 private void search(){String q=query.getText().toString().trim();if(q.isEmpty()){query.setError("Enter a track or artist");return;}status.setText("SEARCH RESULTS");results.removeAllViews();results.addView(label("Searching Audius…",13,MUTED,false));worker.execute(()->{try{List<AudiusApi.Track> tracks=AudiusApi.search(this,q);runOnUiThread(()->showTracks(tracks,"RESULTS FOR “"+q.toUpperCase()+"”"));}catch(Exception e){runOnUiThread(()->{results.removeAllViews();results.addView(label("Could not load music. "+e.getMessage(),13,MUTED,false));});}});}
 private void showTracks(List<AudiusApi.Track> tracks,String heading){results.removeAllViews();status.setText(heading);if(tracks.isEmpty()){results.addView(label("No tracks found. Try another search.",14,MUTED,false));return;}int index=0;for(AudiusApi.Track t:tracks){LinearLayout card=new LinearLayout(this);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(10),dp(9),dp(10),dp(9));card.setBackground(bg(Color.WHITE,15));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(72));cp.bottomMargin=dp(8);results.addView(card,cp);
  ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackground(bg(0xffeaf0ff,12));card.addView(cover,new LinearLayout.LayoutParams(dp(54),dp(54)));loadCover(t.artwork,cover);
  LinearLayout names=new LinearLayout(this);names.setOrientation(1);names.setPadding(dp(11),0,dp(8),0);TextView title=label(t.title,13,INK,true);title.setMaxLines(1);names.addView(title);TextView artist=label(t.artist,11,MUTED,false);artist.setMaxLines(1);names.addView(artist);card.addView(names,new LinearLayout.LayoutParams(0,-2,1));
  TextView play=label("▶",16,BLUE,true);play.setGravity(Gravity.CENTER);card.addView(play,new LinearLayout.LayoutParams(dp(36),dp(48)));android.view.View.OnClickListener listener=v->{MusicPlaybackService.play(this,t.streamUrl(),t.title,t.artist);Toast.makeText(this,"Playing "+t.title,Toast.LENGTH_SHORT).show();};card.setOnClickListener(listener);play.setOnClickListener(listener);index++;}}
 private void loadCover(String src,ImageView target){if(src==null||src.isEmpty())return;worker.execute(()->{try{HttpURLConnection c=(HttpURLConnection)new URL(src).openConnection();c.setConnectTimeout(7000);c.setReadTimeout(7000);InputStream in=c.getInputStream();android.graphics.Bitmap bm=android.graphics.BitmapFactory.decodeStream(in);in.close();c.disconnect();if(bm!=null)runOnUiThread(()->target.setImageBitmap(bm));}catch(Exception ignored){}});}
 @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
