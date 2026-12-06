package com.roland.musique;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class Tools {

    static byte[] bytes(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        try {
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        } finally {
            in.close();
        }
        return b.toByteArray();
    }

    private static void write(Context c, Uri uri, byte[] data) throws Exception {
        OutputStream o = c.getContentResolver().openOutputStream(uri, "rwt");
        try { o.write(data); } finally { o.close(); }
    }

    // ---- lyrics inside the file ------------------------------------------

    /** Keeps a copy of the original until the new file is read back correctly. */
    static void embed(Context c, Song s, String lyrics) throws Exception {
        byte[] old = bytes(c.getContentResolver().openInputStream(s.uri()));
        byte[] now = Tags.withLyrics(old, lyrics);
        File backup = new File(c.getFilesDir(), "secours_" + s.id + ".bin");
        // A leftover copy means an earlier write was interrupted: never overwrite that original.
        if (backup.exists()) throw new Exception("une copie de secours existe déjà pour ce titre");
        FileOutputStream b = new FileOutputStream(backup);
        b.write(old);
        b.close();
        try {
            write(c, s.uri(), now);
            if (!java.util.Arrays.equals(bytes(c.getContentResolver().openInputStream(s.uri())), now))
                throw new Exception("écriture incomplète");
        } catch (Exception e) {
            write(c, s.uri(), old);   // if this also fails, the backup stays on disk
            backup.delete();
            throw e;
        }
        backup.delete();
    }

    // ---- covers -----------------------------------------------------------

    /** Looks up the cover on the iTunes catalogue; returns false when no safe match exists. */
    static boolean fetchCover(Context c, Song s) throws Exception {
        String[] g = Lyrics.guess(s.title, s.artist);
        String title = Clean.key(g[0]), artist = Clean.key(g[1]);
        // Without an artist, a same-named song by someone else is too likely.
        if (title.length() == 0 || artist.length() == 0) return false;
        JSONArray a = new JSONObject(new String(get("https://itunes.apple.com/search?media=music&entity=song&limit=10&term="
                + URLEncoder.encode(g[0] + " " + g[1], "UTF-8")), "UTF-8")).getJSONArray("results");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String t = Clean.key(o.optString("trackName")), n = Clean.key(o.optString("artistName"));
            String url = o.optString("artworkUrl100");
            if (url.length() == 0 || t.length() == 0 || n.length() == 0) continue;
            if (!(t.contains(title) || title.contains(t)) || !(n.contains(artist) || artist.contains(n))) continue;
            byte[] img = get(url.replace("100x100", "600x600"));
            if (BitmapFactory.decodeByteArray(img, 0, img.length) == null) continue;
            File f = new File(c.getFilesDir(), "cover_" + s.id + ".jpg");
            FileOutputStream out = new FileOutputStream(f);
            out.write(img);
            out.close();
            Store.setCover(s.id, f.getAbsolutePath());
            return true;
        }
        return false;
    }

    private static byte[] get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(12000);
        h.setReadTimeout(20000);
        try {
            if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
            return bytes(h.getInputStream());
        } finally {
            h.disconnect();
        }
    }

    // ---- duplicates -------------------------------------------------------

    static List<List<Song>> duplicates(List<Song> songs) {
        Map<String, List<List<Song>>> byName = new java.util.LinkedHashMap<String, List<List<Song>>>();
        for (Song s : songs) {
            String k = Clean.key(s.title) + "|" + Clean.key(s.artist);
            if (Clean.key(s.title).length() == 0) continue;
            if (!byName.containsKey(k)) byName.put(k, new ArrayList<List<Song>>());
            List<Song> home = null;
            for (List<Song> g : byName.get(k)) if (Math.abs(g.get(0).duration - s.duration) <= 3000) home = g;
            if (home == null) { home = new ArrayList<Song>(); byName.get(k).add(home); }
            home.add(s);
        }
        List<List<Song>> out = new ArrayList<List<Song>>();
        for (List<List<Song>> l : byName.values()) for (List<Song> g : l) if (g.size() > 1) out.add(g);
        return out;
    }

    // ---- sharing ----------------------------------------------------------

    static void share(Context c, List<Song> songs) {
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (Song s : songs) uris.add(s.uri());
        if (uris.isEmpty()) return;
        Intent i = new Intent(uris.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        i.setType("audio/*");
        if (uris.size() == 1) i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        send(c, i, uris);
    }

    private static void send(Context c, Intent i, List<Uri> uris) {
        android.content.ClipData clip = android.content.ClipData.newRawUri("", uris.get(0));
        for (int n = 1; n < uris.size(); n++) clip.addItem(new android.content.ClipData.Item(uris.get(n)));
        i.setClipData(clip);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.startActivity(Intent.createChooser(i, "Partager"));
    }

    /** A 9:16 picture with the chosen lines, ready for a status. */
    static void shareCard(Context c, Song s, String words) throws Exception {
        Bitmap b = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888);
        Canvas v = new Canvas(b);
        v.drawColor(Ui.BG);
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setColor(Ui.TEXT);
        float size = 72;
        StaticLayout l;
        do {
            p.setTextSize(size);
            l = new StaticLayout(words, p, 900, Layout.Alignment.ALIGN_CENTER, 1.25f, 0, false);
            size -= 4;
        } while (l.getHeight() > 1300 && size > 28);
        v.save();
        v.translate(90, Math.max(120, (1700 - l.getHeight()) / 2));
        l.draw(v);
        v.restore();
        Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        small.setColor(Ui.ACCENT);
        small.setTextSize(40);
        small.setTextAlign(Paint.Align.CENTER);
        v.drawText(android.text.TextUtils.ellipsize(s.title + " — " + s.artist, new TextPaint(small), 960,
                android.text.TextUtils.TruncateAt.END).toString(), 540, 1750, small);
        small.setTextSize(30);
        v.drawText("RoSound", 540, 1820, small);

        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, "RoSound_" + System.currentTimeMillis() + ".png");
        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        Uri uri = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
        OutputStream o = c.getContentResolver().openOutputStream(uri);
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        o.close();
        Intent i = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri);
        send(c, i, java.util.Collections.singletonList(uri));
    }

    // ---- backup -----------------------------------------------------------

    /** Songs are matched on another phone by file name and length, since ids differ. */
    private static String fingerprint(Song s) {
        String name = s.path == null ? s.title : s.path.substring(s.path.lastIndexOf('/') + 1);
        return name + "|" + (s.duration / 1000);
    }

    static void backup(Context c, Uri to) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "RoSound");
        JSONObject songs = new JSONObject();
        for (Song s : Library.all()) songs.put("" + s.id, fingerprint(s));
        root.put("songs", songs);
        root.put("fav", new JSONArray(Store.ids("fav")));
        JSONObject lists = new JSONObject();
        for (String n : Store.playlists()) lists.put(n, new JSONArray(Store.playlist(n)));
        root.put("playlists", lists);
        root.put("plays", Store.allPlays());
        JSONObject edits = Store.allEdits();
        JSONObject covers = new JSONObject(), words = new JSONObject();
        Iterator<String> it = edits.keys();
        while (it.hasNext()) {
            String id = it.next();
            String path = edits.getJSONObject(id).optString("cover", null);
            if (path != null && new File(path).exists())
                covers.put(id, Base64.encodeToString(bytes(new FileInputStream(path)), Base64.NO_WRAP));
        }
        root.put("edits", edits);
        root.put("covers", covers);
        for (Song s : Library.all()) {
            String t = Lyrics.load(c, s.id);
            if (t != null) words.put("" + s.id, t);
        }
        root.put("lyrics", words);
        write(c, to, root.toString().getBytes("UTF-8"));
    }

    /** Merges a backup into what is already there. Returns the number of songs recognised. */
    static int restore(Context c, Uri from) throws Exception {
        JSONObject root = new JSONObject(new String(bytes(c.getContentResolver().openInputStream(from)), "UTF-8"));
        if (!"RoSound".equals(root.optString("app"))) throw new Exception("ce n'est pas une sauvegarde RoSound");
        Map<String, Long> here = new HashMap<String, Long>();
        for (Song s : Library.all()) here.put(fingerprint(s), s.id);
        Map<String, Long> map = new HashMap<String, Long>();
        JSONObject songs = root.getJSONObject("songs");
        Iterator<String> it = songs.keys();
        while (it.hasNext()) {
            String old = it.next();
            Long now = here.get(songs.getString(old));
            if (now != null) map.put(old, now);
        }
        merge("fav", root.getJSONArray("fav"), map);
        JSONObject lists = root.getJSONObject("playlists");
        it = lists.keys();
        while (it.hasNext()) {
            String n = it.next();
            List<Long> ids = Store.playlist(n);
            JSONArray a = lists.getJSONArray(n);
            for (int i = 0; i < a.length(); i++) {
                Long now = map.get("" + a.getLong(i));
                if (now != null && !ids.contains(now)) ids.add(now);
            }
            Store.savePlaylist(n, ids);
        }
        JSONObject plays = root.getJSONObject("plays"), mine = Store.allPlays();
        JSONObject edits = root.getJSONObject("edits"), myEdits = Store.allEdits();
        JSONObject covers = root.getJSONObject("covers"), words = root.getJSONObject("lyrics");
        for (Map.Entry<String, Long> e : map.entrySet()) {
            String old = e.getKey();
            long now = e.getValue();
            if (plays.has(old)) mine.put("" + now, Math.max(plays.getInt(old), mine.optInt("" + now)));
            if (edits.has(old)) {
                JSONObject o = edits.getJSONObject(old);
                o.remove("cover");
                if (covers.has(old)) {
                    File f = new File(c.getFilesDir(), "cover_" + now + ".jpg");
                    FileOutputStream out = new FileOutputStream(f);
                    out.write(Base64.decode(covers.getString(old), Base64.NO_WRAP));
                    out.close();
                    o.put("cover", f.getAbsolutePath());
                }
                myEdits.put("" + now, o);
            }
            if (words.has(old)) Lyrics.save(c, now, words.getString(old));
        }
        Store.put("plays", mine.toString());
        Store.put("edits", myEdits.toString());
        return map.size();
    }

    private static void merge(String key, JSONArray a, Map<String, Long> map) throws Exception {
        List<Long> ids = Store.ids(key);
        for (int i = 0; i < a.length(); i++) {
            Long now = map.get("" + a.getLong(i));
            if (now != null && !ids.contains(now)) ids.add(now);
        }
        Store.putIds(key, ids);
    }
}
