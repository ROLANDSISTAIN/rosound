package com.roland.musique;

import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;

/** Choose a passage, listen to it, save it as a ringtone. */
public class RingtoneActivity extends Base {
    private Song song;
    private MediaPlayer player;
    private final Handler h = new Handler();
    private SeekBar from, to;
    private TextView label;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.init(this);
        if (Library.songs.isEmpty()) Library.load(this);
        song = Library.get(getIntent().getLongExtra("id", -1));
        if (song == null) { finish(); return; }
        LinearLayout l = Ui.box(this, true);
        l.setBackgroundColor(Ui.BG);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        TextView t = Ui.text(this, "Créer une sonnerie\n" + song.title, 20, Ui.ACCENT);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        label = Ui.text(this, "", 18, Ui.TEXT);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 10));
        l.addView(label);
        int max = (int) song.duration;
        l.addView(Ui.text(this, "Début", 13, Ui.SOFT));
        from = slider(l, max, 0);
        nudges(l, from);
        l.addView(Ui.text(this, "Fin", 13, Ui.SOFT));
        to = slider(l, max, Math.min(max, 30000));
        nudges(l, to);
        l.addView(Ui.chip(this, "▶ Écouter l'extrait", new View.OnClickListener() {
            public void onClick(View v) { preview(); }
        }));
        l.addView(Ui.chip(this, "Enregistrer la sonnerie", new View.OnClickListener() {
            public void onClick(View v) { save(); }
        }));
        setContentView(l);
        update();
        if (PlayerService.get() != null) PlayerService.get().pause();
    }

    private SeekBar slider(LinearLayout l, int max, int value) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int p, boolean user) { update(); }
            public void onStartTrackingTouch(SeekBar x) { }
            public void onStopTrackingTouch(SeekBar x) { }
        });
        l.addView(s, new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
        return s;
    }

    private void nudges(LinearLayout l, final SeekBar s) {
        LinearLayout r = Ui.box(this, false);
        r.setGravity(Gravity.CENTER);
        for (final int d : new int[]{-1000, 1000}) r.addView(Ui.chip(this, d < 0 ? "− 1 s" : "+ 1 s", new View.OnClickListener() {
            public void onClick(View v) { s.setProgress(s.getProgress() + d); }
        }));
        l.addView(r);
    }

    private void update() {
        if (from == null || to == null) return;
        int a = from.getProgress(), b = to.getProgress();
        label.setText(Ui.time(a) + "  →  " + Ui.time(b) + "   (" + Math.max(0, (b - a) / 1000) + " s)");
    }

    private boolean valid() {
        if (to.getProgress() - from.getProgress() >= 2000) return true;
        toast("La fin doit être au moins 2 secondes après le début");
        return false;
    }

    private void stop() {
        h.removeCallbacksAndMessages(null);
        if (player != null) { player.release(); player = null; }
    }

    private void preview() {
        stop();
        if (!valid()) return;
        final int a = from.getProgress(), b = to.getProgress();
        player = new MediaPlayer();
        try {
            player.setDataSource(this, song.uri());
            player.prepare();
            player.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() {
                public void onSeekComplete(MediaPlayer p) {
                    p.start();
                    h.postDelayed(new Runnable() { public void run() { stop(); } }, b - a);
                }
            });
            player.seekTo(a);
        } catch (Exception e) {
            toast("Lecture impossible");
        }
    }

    private void save() {
        if (!valid()) return;
        stop();
        if (Build.VERSION.SDK_INT < 29) withAccess(new ArrayList<Uri>(), false, new Runnable() {
            public void run() { export(); }
        });
        else export();
    }

    private void export() {
        File tmp = null;
        try {
            long a = from.getProgress(), b = to.getProgress();
            MediaExtractor x = new MediaExtractor();
            x.setDataSource(this, song.uri(), null);
            MediaFormat format = x.getTrackFormat(0);
            String mime = format.getString(MediaFormat.KEY_MIME);
            String ext, type;
            tmp = new File(getCacheDir(), "sonnerie.tmp");
            if (mime.equals("audio/mpeg")) {
                x.release();
                byte[] cut = Mp3Cut.cut(Tools.bytes(getContentResolver().openInputStream(song.uri())), a, b);
                if (cut.length == 0) throw new Exception("extrait vide");
                java.io.FileOutputStream o = new java.io.FileOutputStream(tmp);
                o.write(cut);
                o.close();
                ext = ".mp3";
                type = "audio/mpeg";
            } else if (mime.equals("audio/mp4a-latm")) {
                MediaMuxer m = new MediaMuxer(tmp.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                int track = m.addTrack(format);
                m.start();
                x.selectTrack(0);
                x.seekTo(a * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                ByteBuffer buf = ByteBuffer.allocate(1 << 18);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                long start = -1;
                int n;
                while ((n = x.readSampleData(buf, 0)) >= 0 && x.getSampleTime() <= b * 1000) {
                    if (start < 0) start = x.getSampleTime();
                    info.set(0, n, x.getSampleTime() - start, MediaCodec.BUFFER_FLAG_SYNC_FRAME);
                    m.writeSampleData(track, buf, info);
                    x.advance();
                }
                m.stop();
                m.release();
                x.release();
                ext = ".m4a";
                type = "audio/mp4";
            } else {
                x.release();
                toast("Ce format ne peut pas être découpé (MP3 ou M4A seulement)");
                return;
            }
            publish(tmp, ext, type);
        } catch (Exception e) {
            toast("Découpe impossible : " + e.getMessage());
        } finally {
            if (tmp != null) tmp.delete();
        }
    }

    private void publish(File tmp, String ext, String type) throws Exception {
        String name = (Clean.title(song.title).replaceAll("[^\\p{L}\\p{N} _-]", "") + " sonnerie "
                + System.currentTimeMillis() % 100000).trim();
        ContentValues v = new ContentValues();
        v.put("title", name);
        v.put("_display_name", name + ext);
        v.put("mime_type", type);
        v.put("is_ringtone", 1);
        v.put("is_music", 0);
        if (Build.VERSION.SDK_INT >= 29) v.put("relative_path", "Ringtones/");
        else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES);
            dir.mkdirs();
            v.put("_data", new File(dir, name + ext).getAbsolutePath());
        }
        final Uri uri = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
        OutputStream o = getContentResolver().openOutputStream(uri);
        o.write(Tools.bytes(new FileInputStream(tmp)));
        o.close();
        new AlertDialog.Builder(this).setTitle("Sonnerie enregistrée")
                .setMessage("Voulez-vous l'utiliser comme sonnerie du téléphone ?")
                .setPositiveButton("Oui", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { use(uri); }
                })
                .setNegativeButton("Non", null).show();
    }

    private Uri waiting;

    private void use(Uri uri) {
        if (!Settings.System.canWrite(this)) {
            waiting = uri;
            toast("Autorisez RoSound à modifier les paramètres, puis revenez");
            startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
        try {
            RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, uri);
            toast("C'est votre nouvelle sonnerie");
        } catch (Exception e) {
            toast("Choisissez-la dans les réglages de son du téléphone");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (waiting != null && Settings.System.canWrite(this)) {
            Uri u = waiting;
            waiting = null;
            use(u);
        }
    }

    @Override protected void onPause() { stop(); super.onPause(); }
}
