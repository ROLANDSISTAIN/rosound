package com.roland.musique;

import android.content.Context;
import android.database.Cursor;
import android.provider.MediaStore;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class Library {
    public static final List<Song> songs = new ArrayList<Song>();
    private static final Map<Long, Song> byId = new HashMap<Long, Song>();

    public static synchronized void load(Context c) {
        Store.init(c);
        List<Song> found = new ArrayList<Song>();
        Map<Long, Song> map = new HashMap<Long, Song>();
        boolean hide = true;
        JSONObject edits = Store.allEdits();
        String[] cols = {"_id", "title", "artist", "album", "album_id", "duration", "_data", "date_added", "_size"};
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, null, null,
                    "title COLLATE NOCASE");
            while (cur != null && cur.moveToNext()) {
                Song s = new Song();
                s.id = cur.getLong(0);
                s.title = clean(cur.getString(1), "Sans titre");
                s.artist = clean(cur.getString(2), "Artiste inconnu");
                s.album = clean(cur.getString(3), "Album inconnu");
                s.albumId = cur.getLong(4);
                s.duration = cur.getLong(5);
                s.path = cur.getString(6);
                s.added = cur.getLong(7);
                s.size = cur.getLong(8);
                JSONObject e = edits.optJSONObject("" + s.id);
                if (e != null) {
                    s.title = e.optString("title", s.title);
                    s.artist = e.optString("artist", s.artist);
                    s.album = e.optString("album", s.album);
                }
                // Songs seen once stay reachable by id even if the filter hides them from lists.
                map.put(s.id, s);
                if (!hide || !isVoice(s)) found.add(s);
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        songs.clear();
        songs.addAll(found);
        byId.clear();
        byId.putAll(map);
    }

    private static String clean(String v, String fallback) {
        return v == null || v.trim().length() == 0 || v.equals("<unknown>") ? fallback : v;
    }

    static boolean isVoice(Song s) {
        String p = s.path == null ? "" : s.path.toLowerCase(Locale.ROOT);
        return p.contains("whatsapp") || p.contains("/recordings/") || p.contains("record/")
                || p.contains("recorder") || p.contains("/call") || p.contains("voice")
                || p.contains("/notifications/") || p.contains("/ringtones/") || p.contains("/alarms/")
                || (s.duration > 0 && s.duration < 30000);
    }

    /** Every audio file, including those hidden from lists. */
    public static synchronized List<Song> all() { return new ArrayList<Song>(byId.values()); }

    public static synchronized Song get(long id) { return byId.get(id); }

    public static synchronized List<Song> fromIds(List<Long> ids) {
        List<Song> out = new ArrayList<Song>();
        for (Long id : ids) {
            Song s = byId.get(id);
            if (s != null) out.add(s);
        }
        return out;
    }
}
