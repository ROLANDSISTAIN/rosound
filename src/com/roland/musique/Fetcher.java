package com.roland.musique;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Fetches lyrics by itself so they are already on the phone when there is no connection.
 * Found lyrics are stored for good; a song with no match is not asked again for two weeks.
 */
public class Fetcher {
    private static final long TWO_WEEKS = 14L * 24 * 3600 * 1000;
    private static volatile boolean running;

    static boolean online(Context c, boolean wifiOnly) {
        try {
            ConnectivityManager m = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo n = m.getActiveNetworkInfo();
            if (n == null || !n.isConnected()) return false;
            return !wifiOnly || n.getType() == ConnectivityManager.TYPE_WIFI;
        } catch (Exception e) {
            return false;
        }
    }

    private static synchronized boolean missedRecently(long id) {
        try {
            long when = new JSONObject(Store.str("miss", "{}")).optLong("" + id, 0);
            return when > 0 && System.currentTimeMillis() - when < TWO_WEEKS;
        } catch (Exception e) {
            return false;
        }
    }

    private static synchronized void miss(long id) {
        try {
            JSONObject o = new JSONObject(Store.str("miss", "{}"));
            o.put("" + id, System.currentTimeMillis());
            Store.put("miss", o.toString());
        } catch (Exception ignored) { }
    }

    private static boolean one(Context c, Song s) throws Exception {
        String t = Lyrics.search(s);
        if (t == null) { miss(s.id); return false; }
        // Never overwrite words the user typed in the meantime.
        if (!Lyrics.has(c, s.id)) Lyrics.save(c, s.id, t);
        return true;
    }

    /** The song that just started: one request, on any network. */
    public static void now(final Context c, final Song s) {
        if (s == null || Lyrics.has(c, s.id) || missedRecently(s.id) || !online(c, false)) return;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try { one(app, s); } catch (Exception ignored) { }
            }
        }).start();
    }

    /** The whole library, in the background, on Wi-Fi only so mobile data is not used. */
    public static void all(final Context c) {
        if (running || !online(c, true)) return;
        running = true;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    List<Song> todo = new ArrayList<Song>();
                    for (Song s : Library.all())
                        if (!Library.isVoice(s) && !Lyrics.has(app, s.id) && !missedRecently(s.id)) todo.add(s);
                    int failures = 0;
                    for (Song s : todo) {
                        if (!online(app, true)) break;
                        if (Lyrics.has(app, s.id)) continue;
                        try {
                            one(app, s);
                            failures = 0;
                        } catch (Exception e) {
                            if (++failures >= 5) break;
                        }
                        try { Thread.sleep(400); } catch (InterruptedException ignored) { }
                    }
                } finally {
                    running = false;
                }
            }
        }).start();
    }
}
