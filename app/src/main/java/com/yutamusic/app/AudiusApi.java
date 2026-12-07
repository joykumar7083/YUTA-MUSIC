package com.yutamusic.app;

import android.content.Context;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class AudiusApi {
 public static final String BASE="https://api.audius.co/v1";
 public static final class Track {
  public final String id,title,artist,artwork,permalink;
  public final int duration;
  public Track(JSONObject o){id=o.optString("id","");title=o.optString("title","Untitled track");JSONObject u=o.optJSONObject("user");artist=u==null?"Unknown artist":u.optString("name",u.optString("handle","Unknown artist"));JSONObject a=o.optJSONObject("artwork");artwork=a==null?"":a.optString("150x150",a.optString("480x480",""));permalink=o.optString("permalink","");duration=o.optInt("duration",0);}
  public String streamUrl(){return BASE+"/tracks/"+Uri.encode(id)+"/stream?app_name=YUTA_MUSIC";}
 }
 private AudiusApi(){}
 private static JSONObject get(Context c,String path) throws Exception {
  Uri.Builder b=Uri.parse(BASE+path).buildUpon();
  String key=SecurePrefs.getApiKey(c); if(key.isEmpty())b.appendQueryParameter("app_name","YUTA_MUSIC");
  URL url=new URL(b.build().toString());HttpURLConnection con=(HttpURLConnection)url.openConnection();con.setRequestMethod("GET");con.setConnectTimeout(12000);con.setReadTimeout(18000);con.setRequestProperty("Accept","application/json");if(!key.isEmpty())con.setRequestProperty("x-api-key",key);
  int code=con.getResponseCode();java.io.InputStream stream=code>=200&&code<300?con.getInputStream():con.getErrorStream();BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();String line;while((line=reader.readLine())!=null)out.append(line);reader.close();con.disconnect();if(code<200||code>=300)throw new Exception("Audius API error ("+code+"): "+out);return new JSONObject(out.toString());
 }
 public static List<Track> search(Context c,String query) throws Exception {String q=URLEncoder.encode(query,StandardCharsets.UTF_8.name());JSONObject json=get(c,"/tracks/search?query="+q+"&limit=25");return parse(json.optJSONArray("data"));}
 public static List<Track> trending(Context c) throws Exception {JSONObject json=get(c,"/tracks/trending?time=week&limit=20");return parse(json.optJSONArray("data"));}
 private static List<Track> parse(JSONArray a){List<Track> list=new ArrayList<>();if(a==null)return list;for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&!o.optString("id","").isEmpty())list.add(new Track(o));}return list;}
}
