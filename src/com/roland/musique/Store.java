package com.roland.musique;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Everything the app remembers: favourites, playlists, counts, tag corrections, settings. */
public class Store {
    private static SharedPreferences p;
    public static void init(Context c) {
        if (p == null) p = c.getApplicationContext().getSharedPreferences("rosound", 0);
    }
    public static boolean bool(String k, boolean d) { return p.getBoolean(k, d); }
    public static void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    public static int num(String k, int d) { return p.getInt(k, d); }
    public static void put(String k, int v) { p.edit().putInt(k, v).apply(); }
    public static String str(String k, String d) { return p.getString(k, d); }
    public static void put(String k, String v) { p.edit().putString(k, v).apply(); }

    public static List<Long> ids(String key) {
        List<Long> out = new ArrayList<Long>();
        try {
            JSONArray a = new JSONArray(str(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getLong(i));
        } catch (Exception ignored) { }
        return out;
    }
    public static void putIds(String key, List<Long> ids) { put(key, new JSONArray(ids).toString()); }

    public static boolean isFav(long id) { return ids("fav").contains(id); }
    public static void toggleFav(long id) {
        List<Long> f = ids("fav");
        if (!f.remove(Long.valueOf(id))) f.add(id);
        putIds("fav", f);
    }

    private static JSONObject obj(String key) {
        try { return new JSONObject(str(key, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    public static List<String> playlists() {
        List<String> out = new ArrayList<String>();
        Iterator<String> it = obj("playlists").keys();
        while (it.hasNext()) out.add(it.next());
        java.util.Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }
    public static List<Long> playlist(String name) {
        List<Long> out = new ArrayList<Long>();
        JSONArray a = obj("playlists").optJSONArray(name);
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.optLong(i));
        return out;
    }
    public static void savePlaylist(String name, List<Long> ids) {
        try {
            JSONObject o = obj("playlists");
            if (ids == null) o.remove(name); else o.put(name, new JSONArray(ids));
            put("playlists", o.toString());
        } catch (Exception ignored) { }
    }

    public static int plays(long id) { return obj("plays").optInt("" + id, 0); }
    public static JSONObject allPlays() { return obj("plays"); }
    public static void countPlay(long id) {
        try {
            JSONObject o = obj("plays");
            o.put("" + id, o.optInt("" + id, 0) + 1);
            put("plays", o.toString());
        } catch (Exception ignored) { }
    }

    public static JSONObject allEdits() { return obj("edits"); }
    public static void saveEdit(long id, String title, String artist, String album, String cover) {
        try {
            JSONObject o = obj("edits");
            JSONObject e = new JSONObject();
            e.put("title", title);
            e.put("artist", artist);
            e.put("album", album);
            if (cover != null) e.put("cover", cover);
            o.put("" + id, e);
            put("edits", o.toString());
        } catch (Exception ignored) { }
    }
    public static void setCover(long id, String path) {
        try {
            JSONObject o = obj("edits");
            JSONObject e = o.optJSONObject("" + id);
            if (e == null) e = new JSONObject();
            e.put("cover", path);
            o.put("" + id, e);
            put("edits", o.toString());
        } catch (Exception ignored) { }
    }
    public static void setTitle(long id, String title) {
        try {
            JSONObject o = obj("edits");
            JSONObject e = o.optJSONObject("" + id);
            if (e == null) e = new JSONObject();
            e.put("title", title);
            o.put("" + id, e);
            put("edits", o.toString());
        } catch (Exception ignored) { }
    }
    public static String cover(long id) {
        JSONObject e = obj("edits").optJSONObject("" + id);
        return e == null ? null : e.optString("cover", null);
    }
}
