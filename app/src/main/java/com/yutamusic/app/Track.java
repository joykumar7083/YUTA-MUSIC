package com.yutamusic.app;

import org.json.JSONObject;

public final class Track {
    public final String id, title, artist, artwork, uri;
    public final boolean local;
    public boolean downloadable = true;

    public Track(String id, String title, String artist, String artwork, String uri, boolean local) {
        this.id = id == null ? "" : id;
        this.title = title == null || title.isEmpty() ? "Untitled" : title;
        this.artist = artist == null || artist.isEmpty() || "<unknown>".equals(artist) ? "Unknown artist" : artist;
        this.artwork = artwork == null ? "" : artwork;
        this.uri = uri == null ? "" : uri;
        this.local = local;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title);
            o.put("artist", artist);
            o.put("artwork", artwork);
            o.put("uri", uri);
            o.put("local", local);
            o.put("dl", downloadable);
        } catch (Exception ignored) {}
        return o;
    }

    public static Track fromJson(JSONObject o) {
        Track t = new Track(o.optString("id", ""), o.optString("title", "Untitled"),
                o.optString("artist", "Unknown artist"), o.optString("artwork", ""),
                o.optString("uri", ""), o.optBoolean("local", false));
        t.downloadable = o.optBoolean("dl", true);
        return t;
    }
}
