package com.roland.musique;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lyrics search on LRCLIB, local cache, and LRC parsing. */
public class Lyrics {
    public static class Line {
        public final long time;
        public final String text;
        Line(long time, String text) { this.time = time; this.text = text; }
    }

    private static File file(Context c, long id) {
        File d = new File(c.getFilesDir(), "lyrics");
        d.mkdirs();
        return new File(d, id + ".lrc");
    }

    public static String load(Context c, long id) {
        File f = file(c, id);
        if (!f.exists()) return null;
        try { return read(new FileInputStream(f)); } catch (Exception e) { return null; }
    }

    public static boolean has(Context c, long id) { return file(c, id).exists(); }

    public static void save(Context c, long id, String text) {
        try {
            if (text == null || text.trim().length() == 0) { file(c, id).delete(); return; }
            FileOutputStream o = new FileOutputStream(file(c, id));
            o.write(text.getBytes("UTF-8"));
            o.close();
        } catch (Exception ignored) { }
    }

    static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    /** Removes the clutter that download sites add to titles. */
    static String tidy(String s) {
        return s.replaceAll("(?i)\\.(mp3|m4a|aac|wav|flac|ogg)$", "")
                .replaceAll("\\([^)]*\\)", " ")
                .replaceAll("\\[[^\\]]*\\]", " ")
                .replaceAll("\\{[^}]*\\}", " ")
                .replaceAll("(?i)\\b(feat|ft)\\b\\.?.*$", " ")
                .replaceAll("(?i)\\b(official|officiel|video|vidéo|audio|clip|lyrics|paroles|visualizer|hd|4k)\\b", " ")
                .replaceAll("(?i)(www\\.)?[a-z0-9-]+\\.(com|net|org|info|ng|tg|ci)\\b", " ")
                .replaceAll("\\|.*$", " ")
                .replace('_', ' ')
                .replaceAll("^\\s*\\d{1,3}\\s*[.\\-]\\s*", "")
                .replaceAll("\\s+", " ")
                .replaceAll("^[\\s\\-–]+|[\\s\\-–]+$", "");
    }

    /** Returns {title, artist}; artist may be empty. */
    static String[] guess(String title, String artist) {
        String t = tidy(title);
        String a = artist.equals("Artiste inconnu") ? "" : tidy(artist);
        int dash = t.indexOf(" - ");
        if (dash > 0) {
            String left = t.substring(0, dash).trim(), right = t.substring(dash + 3).trim();
            if (a.length() == 0) a = left;
            t = right;
        }
        a = a.split("\\s*[,;&/]\\s*")[0];
        return new String[]{t, a};
    }

    /** Result: lyrics text, or null if nothing reliable exists. Throws on network failure. */
    public static String search(Song s) throws Exception {
        String[] g = guess(s.title, s.artist);
        if (g[0].length() == 0) return null;
        long secs = s.duration / 1000;
        List<JSONObject> all = new ArrayList<JSONObject>();
        if (g[1].length() > 0) {
            collect(all, "track_name=" + enc(g[0]) + "&artist_name=" + enc(g[1]));
        }
        if (all.isEmpty()) collect(all, "q=" + enc((g[0] + " " + g[1]).trim()));
        return pick(all, g[0], g[1], secs);
    }

    private static String norm(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String pick(List<JSONObject> all, String title, String artist, final long secs) {
        List<JSONObject> good = new ArrayList<JSONObject>();
        String t = norm(title), a = norm(artist);
        for (JSONObject o : all) {
            String ot = norm(o.optString("trackName")), oa = norm(o.optString("artistName"));
            boolean sameTitle = t.length() > 0 && ot.length() > 0 && (ot.contains(t) || t.contains(ot));
            boolean sameArtist = a.length() > 0 && oa.length() > 0 && (oa.contains(a) || a.contains(oa));
            boolean sameLength = Math.abs(o.optDouble("duration", 0) - secs) <= 8;
            // The title must match, plus the artist or the length, to avoid showing another song's words.
            if (sameTitle && (sameArtist || sameLength) && text(o) != null) good.add(o);
        }
        if (good.isEmpty()) return null;
        Collections.sort(good, new Comparator<JSONObject>() {
            public int compare(JSONObject x, JSONObject y) { return Double.compare(score(x), score(y)); }
            private double score(JSONObject o) {
                double d = Math.abs(o.optDouble("duration", 0) - secs);
                boolean synced = !o.isNull("syncedLyrics") && d <= 8;
                return d - (synced ? 1000 : 0);
            }
        });
        JSONObject best = good.get(0);
        // Timings from a different cut of the song would drift, so fall back to plain text.
        if (Math.abs(best.optDouble("duration", 0) - secs) > 8 && !best.isNull("plainLyrics"))
            return best.optString("plainLyrics");
        return text(best);
    }

    private static String text(JSONObject o) {
        if (!o.isNull("syncedLyrics") && o.optString("syncedLyrics").length() > 0) return o.optString("syncedLyrics");
        if (!o.isNull("plainLyrics") && o.optString("plainLyrics").length() > 0) return o.optString("plainLyrics");
        return null;
    }

    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    private static void collect(List<JSONObject> out, String query) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://lrclib.net/api/search?" + query).openConnection();
        h.setConnectTimeout(12000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "RoSound/1.0 (personal Android player)");
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            JSONArray a = new JSONArray(read(h.getInputStream()));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } finally {
            h.disconnect();
        }
    }

    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");

    /** Synced lines sorted by time, or an empty list for plain text. */
    public static List<Line> parse(String lrc) {
        List<Line> out = new ArrayList<Line>();
        for (String raw : lrc.split("\n")) {
            Matcher m = STAMP.matcher(raw);
            List<Long> times = new ArrayList<Long>();
            int end = 0;
            while (m.find() && m.start() == end) {
                long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000;
                if (m.group(3) != null) ms += Long.parseLong((m.group(3) + "00").substring(0, 3));
                times.add(ms);
                end = m.end();
            }
            for (Long t : times) out.add(new Line(t, raw.substring(end).trim()));
        }
        Collections.sort(out, new Comparator<Line>() {
            public int compare(Line a, Line b) { return Long.valueOf(a.time).compareTo(b.time); }
        });
        return out;
    }
}
