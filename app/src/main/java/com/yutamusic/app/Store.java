package com.yutamusic.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.List;

public final class Store {
    private static Store instance;
    private final SharedPreferences sp;
    private final List<Track> liked;
    private final List<Track> downloads;

    public static synchronized Store get(Context c) {
        if (instance == null) instance = new Store(c.getApplicationContext());
        return instance;
    }

    private Store(Context c) {
        sp = c.getSharedPreferences("yuta_store", Context.MODE_PRIVATE);
        liked = readList("liked");
        downloads = readList("downloads");
    }

    private List<Track> readList(String key) {
        List<Track> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Track.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    private void writeList(String key, List<Track> list) {
        JSONArray a = new JSONArray();
        for (Track t : list) a.put(t.toJson());
        sp.edit().putString(key, a.toString()).apply();
    }

    public List<Track> liked() { return new ArrayList<>(liked); }

    public boolean isLiked(String id) {
        for (Track t : liked) if (t.id.equals(id)) return true;
        return false;
    }

    public boolean toggleLike(Track t) {
        for (int i = 0; i < liked.size(); i++) {
            if (liked.get(i).id.equals(t.id)) {
                liked.remove(i);
                writeList("liked", liked);
                return false;
            }
        }
        liked.add(0, t);
        writeList("liked", liked);
        return true;
    }

    public List<String> playlists() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString("pl_names", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    private void writeNames(List<String> names) {
        JSONArray a = new JSONArray();
        for (String n : names) a.put(n);
        sp.edit().putString("pl_names", a.toString()).apply();
    }

    public boolean createPlaylist(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return false;
        List<String> names = playlists();
        if (names.contains(n)) return false;
        names.add(n);
        writeNames(names);
        return true;
    }

    public List<Track> playlist(String name) { return readList("pl:" + name); }

    public void addToPlaylist(String name, Track t) {
        List<Track> l = playlist(name);
        for (Track x : l) if (x.id.equals(t.id)) return;
        l.add(t);
        writeList("pl:" + name, l);
    }

    public void removeFromPlaylist(String name, String trackId) {
        List<Track> l = playlist(name);
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(trackId)) { l.remove(i); break; }
        }
        writeList("pl:" + name, l);
    }

    public void deletePlaylist(String name) {
        List<String> names = playlists();
        names.remove(name);
        writeNames(names);
        sp.edit().remove("pl:" + name).apply();
    }

    public List<Track> recent() { return readList("recent"); }

    public void addRecent(Track t) {
        List<Track> l = readList("recent");
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(t.id)) { l.remove(i); break; }
        }
        l.add(0, t);
        while (l.size() > 12) l.remove(l.size() - 1);
        writeList("recent", l);
    }

    public List<Track> downloads() { return new ArrayList<>(downloads); }

    public Track downloaded(String id) {
        for (Track t : downloads) if (t.id.equals(id)) return t;
        return null;
    }

    public void addDownload(Track t) {
        for (int i = 0; i < downloads.size(); i++) if (downloads.get(i).id.equals(t.id)) { downloads.remove(i); break; }
        downloads.add(0, t);
        writeList("downloads", downloads);
    }

    public void removeDownload(String id) {
        for (int i = 0; i < downloads.size(); i++) if (downloads.get(i).id.equals(id)) { downloads.remove(i); break; }
        writeList("downloads", downloads);
    }

    public List<String> searches() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString("searches", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    public void addSearch(String q) {
        if (q == null || q.trim().isEmpty()) return;
        List<String> l = searches();
        l.remove(q);
        l.add(0, q);
        while (l.size() > 8) l.remove(l.size() - 1);
        JSONArray a = new JSONArray();
        for (String s : l) a.put(s);
        sp.edit().putString("searches", a.toString()).apply();
    }

    public void clearSearches() { sp.edit().remove("searches").apply(); }

    public boolean islandEnabled() { return sp.getBoolean("island_on", true); }
    public void setIslandEnabled(boolean v) { sp.edit().putBoolean("island_on", v).apply(); }
    public boolean islandAsked() { return sp.getBoolean("island_asked", false); }
    public void setIslandAsked() { sp.edit().putBoolean("island_asked", true).apply(); }
}
