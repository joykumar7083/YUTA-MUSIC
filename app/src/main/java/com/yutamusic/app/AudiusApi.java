package com.yutamusic.app;

import android.content.Context;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class AudiusApi {
    public static final String BASE = "https://api.audius.co/v1";
    private AudiusApi() {}

    public static String streamUrl(String id) {
        return BASE + "/tracks/" + Uri.encode(id) + "/stream?app_name=YUTA_MUSIC";
    }

    private static JSONObject get(Context c, String path) throws Exception {
        Uri.Builder b = Uri.parse(BASE + path).buildUpon();
        String key = SecurePrefs.getApiKey(c);
        if (key.isEmpty()) b.appendQueryParameter("app_name", "YUTA_MUSIC");
        HttpURLConnection con = (HttpURLConnection) new URL(b.build().toString()).openConnection();
        con.setRequestMethod("GET");
        con.setConnectTimeout(12000);
        con.setReadTimeout(18000);
        con.setRequestProperty("Accept", "application/json");
        if (!key.isEmpty()) con.setRequestProperty("x-api-key", key);
        int code = con.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? con.getInputStream() : con.getErrorStream();
        StringBuilder out = new StringBuilder();
        if (stream != null) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) out.append(line);
            reader.close();
        }
        con.disconnect();
        if (code < 200 || code >= 300) throw new Exception("Audius API error (" + code + ")");
        return new JSONObject(out.toString());
    }

    public static List<Track> search(Context c, String query) throws Exception {
        String q = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        return parse(get(c, "/tracks/search?query=" + q + "&limit=25").optJSONArray("data"));
    }

    public static List<Track> trending(Context c) throws Exception {
        return parse(get(c, "/tracks/trending?time=week&limit=20").optJSONArray("data"));
    }

    private static String firstNonEmpty(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            String v = o.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private static List<Track> parse(JSONArray a) {
        List<Track> list = new ArrayList<>();
        if (a == null) return list;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", "");
            if (id.isEmpty()) continue;
            JSONObject user = o.optJSONObject("user");
            String artist = user == null ? "Unknown artist" : firstNonEmpty(user, "name", "handle");
            String art = firstNonEmpty(o.optJSONObject("artwork"), "480x480", "150x150", "1000x1000");
            Track tr = new Track(id, o.optString("title", "Untitled"), artist, art, streamUrl(id), false);
            JSONObject dl = o.optJSONObject("download");
            tr.downloadable = o.optBoolean("is_downloadable", false) || (dl != null && dl.optBoolean("is_downloadable", false));
            list.add(tr);
        }
        return list;
    }
}
