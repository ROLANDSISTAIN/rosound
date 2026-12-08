package com.roland.musique;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.audiofx.Equalizer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Owns playback so music keeps going with the screen off. */
public class PlayerService extends Service {
    public static final String TOGGLE = "rosound.TOGGLE", NEXT = "rosound.NEXT", PREV = "rosound.PREV", LOAD = "rosound.LOAD";
    private static PlayerService me;
    /** Request made before the service existed. */
    private static List<Long> pendingQueue;
    private static int pendingIndex;

    private final List<Long> queue = new ArrayList<Long>();
    private List<Long> ordered;               // original order while shuffled
    private int index = -1;
    private MediaPlayer player, fading;
    private boolean prepared, playing, counted, resumeAfterFocus;
    private int startAt, errors;
    private long sleepAt;
    private boolean sleepAfterSong;
    private float volume = 1f;
    private Equalizer eq;
    private MediaSession session;
    private AudioManager audio;
    private final Handler h = new Handler();

    public static PlayerService get() { return me; }

    public static void play(Context c, List<Song> list, int at) {
        List<Long> ids = new ArrayList<Long>();
        for (Song s : list) ids.add(s.id);
        if (ids.isEmpty()) return;
        if (me != null) me.setQueue(ids, at);
        else {
            pendingQueue = ids;
            pendingIndex = at;
            c.startService(new Intent(c, PlayerService.class));
        }
    }

    public static void ensure(Context c) {
        if (me == null) c.startService(new Intent(c, PlayerService.class).setAction(LOAD));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        me = this;
        Store.init(this);
        if (Library.songs.isEmpty()) Library.load(this);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        session = new MediaSession(this, "RoSound");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { next(true); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long pos) { seek((int) pos); }
            @Override public void onStop() { pause(); }
        });
        session.setActive(true);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        // Resume where the user stopped.
        queue.addAll(Store.ids("queue"));
        index = Store.num("index", -1);
        List<Long> saved = Store.ids("ordered");
        if (!saved.isEmpty()) ordered = saved;
        if (index >= queue.size()) index = queue.isEmpty() ? -1 : 0;
        startAt = Store.num("position", 0);
        h.post(tick);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (pendingQueue != null) {
            List<Long> q = pendingQueue;
            pendingQueue = null;
            setQueue(q, pendingIndex);
        } else if (TOGGLE.equals(a)) toggle();
        else if (NEXT.equals(a)) next(true);
        else if (PREV.equals(a)) previous();
        else updateAll();
        return START_NOT_STICKY;
    }

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }   // headphones unplugged
    };

    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            if (change == AudioManager.AUDIOFOCUS_LOSS) { resumeAfterFocus = false; pause(); }
            else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                boolean was = playing;
                pause();
                resumeAfterFocus = was;
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) setVolume(0.25f);
            else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                setVolume(1f);
                if (resumeAfterFocus) { resumeAfterFocus = false; resume(); }
            }
        }
    };

    private void setVolume(float v) {
        volume = v;
        if (player != null) player.setVolume(v, v);
    }

    // ---- queue -----------------------------------------------------------

    public Song current() {
        return index >= 0 && index < queue.size() ? Library.get(queue.get(index)) : null;
    }
    public List<Long> queue() { return queue; }
    public int index() { return index; }
    public boolean isPlaying() { return playing; }

    public void setQueue(List<Long> ids, int at) {
        queue.clear();
        queue.addAll(ids);
        ordered = null;
        index = Math.max(0, Math.min(at, ids.size() - 1));
        if (Store.bool("shuffle", false)) shuffle(true);
        errors = 0;
        open(true, 0, false);
    }

    private void shuffle(boolean on) {
        if (queue.isEmpty()) return;
        long cur = queue.get(Math.max(index, 0));
        if (on) {
            ordered = new ArrayList<Long>(queue);
            queue.remove(Math.max(index, 0));
            Collections.shuffle(queue);
            queue.add(0, cur);
            index = 0;
        } else if (ordered != null) {
            queue.clear();
            queue.addAll(ordered);
            ordered = null;
            index = Math.max(0, queue.indexOf(cur));
        }
        saveQueue();
    }

    public void toggleShuffle() {
        boolean on = !Store.bool("shuffle", false);
        Store.put("shuffle", on);
        shuffle(on);
    }

    public void playNext(long id) { insert(index + 1, id); }
    public void addToQueue(long id) { insert(queue.size(), id); }

    private void insert(int at, long id) {
        queue.add(Math.max(0, Math.min(at, queue.size())), id);
        if (ordered != null) ordered.add(id);
        if (index < 0) index = 0;
        saveQueue();
    }

    public void jump(int at) {
        index = at;
        open(true, 0, false);
    }

    public void removeAt(int at) {
        if (at < 0 || at >= queue.size() || at == index) return;
        Long id = queue.remove(at);
        if (ordered != null) ordered.remove(id);
        if (at < index) index--;
        saveQueue();
    }

    /** Drops deleted files from the queue. */
    public void forget(java.util.Collection<Long> gone) {
        if (queue.isEmpty()) return;
        Long cur = index >= 0 && index < queue.size() ? queue.get(index) : null;
        boolean lost = cur != null && gone.contains(cur);
        queue.removeAll(gone);
        if (ordered != null) ordered.removeAll(gone);
        if (lost) {
            index = queue.isEmpty() ? -1 : Math.min(index, queue.size() - 1);
            open(false, 0, false);
        } else {
            index = cur == null ? -1 : queue.indexOf(cur);
            saveQueue();
        }
    }

    private void saveQueue() {
        Store.putIds("queue", queue);
        Store.putIds("ordered", ordered == null ? new ArrayList<Long>() : ordered);
        Store.put("index", index);
    }

    // ---- playback --------------------------------------------------------

    private void open(final boolean autoplay, int position, boolean crossfade) {
        Song s = current();
        if (crossfade && player != null && playing) {
            release(fading);
            fading = player;
        } else {
            release(player);
            release(fading);
            fading = null;
        }
        player = null;
        prepared = false;
        counted = false;
        startAt = position;
        Store.put("position", position);
        if (eq != null) { eq.release(); eq = null; }
        saveQueue();
        if (s == null) { playing = false; updateAll(); return; }
        Fetcher.now(this, s);          // get the lyrics now, so they are there offline later
        final MediaPlayer p = new MediaPlayer();
        player = p;
        playing = autoplay && requestFocus();
        try {
            p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            p.setDataSource(this, s.uri());
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    if (mp != player) return;
                    prepared = true;
                    errors = 0;
                    applyEq();
                    if (startAt > 0) mp.seekTo(startAt);
                    float v = fading != null ? 0f : volume;
                    mp.setVolume(v, v);
                    if (playing) start();
                    updateAll();
                }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) { if (mp == player) finished(); }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    if (mp == player) failed();
                    return true;
                }
            });
            p.prepareAsync();
        } catch (Exception e) {
            failed();
        }
        updateAll();
    }

    private void failed() {
        Toast.makeText(this, "Impossible de lire ce fichier", Toast.LENGTH_SHORT).show();
        if (++errors < 4 && errors < queue.size()) next(false);
        else { release(player); player = null; prepared = false; playing = false; updateAll(); }
    }

    private static void release(MediaPlayer p) {
        if (p != null) try { p.release(); } catch (Exception ignored) { }
    }

    private void start() {
        player.start();
        applySpeed();
    }

    private void finished() {
        if (sleepAfterSong) { sleepAfterSong = false; pause(); seek(0); return; }
        if (Store.num("repeat", 0) == 2) { seek(0); start(); updateAll(); return; }
        next(false);
    }

    private boolean requestFocus() {
        return audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    public void toggle() { if (playing) pause(); else resume(); }

    public void resume() {
        if (player == null) {
            if (current() != null) open(true, startAt, false);
            return;
        }
        if (!requestFocus()) return;
        playing = true;
        if (prepared) { player.setVolume(volume, volume); start(); }
        updateAll();
    }

    public void pause() {
        resumeAfterFocus = false;
        playing = false;
        release(fading);
        fading = null;
        if (player != null && prepared) {
            if (player.isPlaying()) player.pause();
            player.setVolume(volume, volume);
            Store.put("position", player.getCurrentPosition());
        }
        updateAll();
    }

    public void next(boolean byUser) { advance(byUser, false); }

    private void advance(boolean byUser, boolean crossfade) {
        if (queue.isEmpty()) return;
        if (index + 1 >= queue.size()) {
            if (!byUser && Store.num("repeat", 0) == 0) { index = 0; open(false, 0, false); return; }
            index = 0;
        } else index++;
        open(true, 0, crossfade);
    }

    public void previous() {
        if (queue.isEmpty()) return;
        if (position() > 4000) { seek(0); return; }
        index = index > 0 ? index - 1 : queue.size() - 1;
        open(true, 0, false);
    }

    public int position() {
        return player != null && prepared ? player.getCurrentPosition() : startAt;
    }
    public int duration() {
        if (player != null && prepared) return player.getDuration();
        Song s = current();
        return s == null ? 0 : (int) s.duration;
    }
    public void seek(int ms) {
        if (player != null && prepared) player.seekTo(ms); else startAt = ms;
        Store.put("position", ms);
        updateSession();
    }

    // ---- speed, equalizer, sleep timer -----------------------------------

    public float speed() { return Store.num("speed", 100) / 100f; }

    public void applySpeed() {
        // Setting a speed on a paused player starts it, so only touch it while playing.
        if (player != null && prepared && playing) {
            try { player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed())); }
            catch (Exception ignored) { }
        }
        updateSession();
    }

    public Equalizer equalizer() { applyEq(); return eq; }

    public void applyEq() {
        if (player == null || !prepared) return;
        try {
            if (eq == null) eq = new Equalizer(0, player.getAudioSessionId());
            boolean on = Store.bool("eq", false);
            if (on) for (short b = 0; b < eq.getNumberOfBands(); b++)
                eq.setBandLevel(b, (short) Store.num("eq" + b, 0));
            eq.setEnabled(on);
        } catch (Exception e) {
            eq = null;
        }
    }

    public void sleep(int minutes, boolean afterSong) {
        sleepAfterSong = afterSong;
        sleepAt = minutes > 0 ? SystemClock.elapsedRealtime() + minutes * 60000L : 0;
    }
    public String sleepLabel() {
        if (sleepAfterSong) return "fin du titre";
        if (sleepAt == 0) return null;
        return ((sleepAt - SystemClock.elapsedRealtime()) / 60000 + 1) + " min";
    }

    private final Runnable tick = new Runnable() {
        int n;
        @Override public void run() {
            if (sleepAt > 0 && SystemClock.elapsedRealtime() >= sleepAt) { sleepAt = 0; pause(); }
            if (player != null && prepared && playing) {
                int pos = player.getCurrentPosition(), dur = player.getDuration();
                Song s = current();
                if (!counted && s != null && pos > Math.min(30000, dur / 2)) {
                    counted = true;
                    Store.countPlay(s.id);
                }
                int fade = Store.num("fade", 0) * 1000;
                if (fading != null) {
                    float k = fade <= 0 ? 1f : Math.min(1f, pos / (float) fade);
                    player.setVolume(volume * k, volume * k);
                    try { fading.setVolume(volume * (1 - k), volume * (1 - k)); } catch (Exception ignored) { }
                    if (k >= 1f) { release(fading); fading = null; }
                } else if (fade > 0 && dur > fade * 3 && dur - pos <= fade && !sleepAfterSong
                        && Store.num("repeat", 0) != 2 && queue.size() > 1
                        && (index + 1 < queue.size() || Store.num("repeat", 0) == 1)) {
                    player.setOnCompletionListener(null);
                    advance(false, true);
                }
                if (++n % 25 == 0) Store.put("position", pos);
            }
            h.postDelayed(this, 200);
        }
    };

    // ---- notification, lock screen, widget -------------------------------

    private void updateSession() {
        PlaybackState.Builder b = new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_SEEK_TO)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(),
                        playing ? speed() : 0f);
        session.setPlaybackState(b.build());
    }

    private void updateAll() {
        Song s = current();
        updateSession();
        Widget.update(this, s, playing);
        if (s == null) return;
        Bitmap art = Ui.art(this, s, 512);
        MediaMetadata.Builder m = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, s.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
        if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(m.build());
        try {
            startForeground(1, notification(s, art));
        } catch (Exception ignored) {
            // Android may refuse a background start; playback itself is unaffected.
        }
    }

    private PendingIntent action(String a, int code) {
        return PendingIntent.getService(this, code, new Intent(this, PlayerService.class).setAction(a), 0x04000000);
    }

    @SuppressWarnings("deprecation")
    private Notification notification(Song s, Bitmap art) {
        Notification.Builder b = new Notification.Builder(this);
        if (Build.VERSION.SDK_INT >= 26) {
            // Compiled against API 23, so the channel API is reached by reflection.
            try {
                Class<?> c = Class.forName("android.app.NotificationChannel");
                Object ch = c.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance("player", "Lecture", 2);
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                NotificationManager.class.getMethod("createNotificationChannel", c).invoke(nm, ch);
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, "player");
            } catch (Exception ignored) { }
        }
        b.setSmallIcon(R.drawable.ic_note)
                .setContentTitle(s.title)
                .setContentText(s.artist)
                .setLargeIcon(art)
                .setColor(Ui.BG)
                .setOngoing(playing)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, PlayerActivity.class), 0x04000000))
                .addAction(R.drawable.ic_prev, "Précédent", action(PREV, 1))
                .addAction(playing ? R.drawable.ic_pause : R.drawable.ic_play, "Lecture/Pause", action(TOGGLE, 2))
                .addAction(R.drawable.ic_next, "Suivant", action(NEXT, 3))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        unregisterReceiver(noisy);
        release(player);
        release(fading);
        if (eq != null) eq.release();
        session.release();
        me = null;
        super.onDestroy();
    }
}
