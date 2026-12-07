package com.roland.musique;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.media.audiofx.Equalizer;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Now playing, with synced lyrics. */
public class PlayerActivity extends Base {
    private final Handler h = new Handler();
    private TextView title, artist, pos, dur, fav, sleep;
    private Disc disc;
    private Tonearm arm;
    private Pager stage;
    private boolean spinOn, scrubbing;
    private long lastFrame, lastSeek;
    private float turned;
    private int startMs, targetMs;
    private TextView dots;
    private SeekBar bar;
    private ImageButton play, shuffle, repeat;
    private ScrollView scroll;
    private LinearLayout words;
    private final List<TextView> views = new ArrayList<TextView>();
    private List<Lyrics.Line> lines = new ArrayList<Lyrics.Line>();
    private long shown = -1, searching = -1;
    private int active = -1;
    private boolean dragging;
    private long touched;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.init(this);
        PlayerService.ensure(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = Ui.box(this, true);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));

        LinearLayout head = Ui.box(this, false);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout t = Ui.box(this, true);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        title = Ui.text(this, "", 18, Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(3);
        artist = Ui.line(this, "", 14, Ui.SOFT);
        t.addView(title);
        t.addView(artist);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(head);
        swipe(head);

        words = Ui.box(this, true);
        words.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 60));
        scroll = new ScrollView(this) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
                touched = System.currentTimeMillis();     // let the user read freely
                return super.dispatchTouchEvent(e);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(words);

        disc = new Disc(this);
        FrameLayout discPage = new FrameLayout(this);
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(-1, -1);
        dp.gravity = Gravity.CENTER;
        discPage.addView(disc, dp);
        arm = new Tonearm(this);
        discPage.addView(arm, new FrameLayout.LayoutParams(-1, -1));
        // Turning the record by hand moves the song: one full turn = 15 seconds.
        disc.scrub(new Disc.Scrub() {
            public void start() {
                PlayerService p = PlayerService.get();
                if (p == null) return;
                scrubbing = true;
                dragging = true;
                turned = 0;
                startMs = p.position();
                targetMs = startMs;
            }
            public void turn(float deg) {
                PlayerService p = PlayerService.get();
                if (p == null || !scrubbing) return;
                disc.setRotation(disc.getRotation() + deg);
                turned += deg;
                targetMs = (int) Math.max(0, Math.min(p.duration() - 300, startMs + turned / 360f * 15000f));
                pos.setText(Ui.time(targetMs));
                bar.setProgress(targetMs);
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastSeek > 120) { lastSeek = now; p.seek(targetMs); }
            }
            public void end() {
                PlayerService p = PlayerService.get();
                if (p != null && scrubbing) p.seek(targetMs);
                scrubbing = false;
                dragging = false;
            }
        });
        stage = new Pager(this);
        stage.pages(discPage, scroll);
        stage.listener(new Pager.Listener() {
            public void onPage(int n) {
                dots.setText(n == 0 ? "●  ○" : "○  ●");
                if (n == 1) scroll.post(new Runnable() {
                    public void run() {
                        if (active >= 0 && active < views.size())
                            scroll.scrollTo(0, Math.max(0, views.get(active).getTop() + words.getTop() - scroll.getHeight() / 3));
                    }
                });
            }
        });
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        dots = Ui.text(this, "●  ○", 12, Ui.ACCENT);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        dots.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stage.show(stage.page() == 0 ? 1 : 0); }
        });
        root.addView(dots, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = Ui.box(this, false);
        fav = Ui.chip(this, "♡", new View.OnClickListener() {
            public void onClick(View v) { Song s = song(); if (s != null) { Store.toggleFav(s.id); labels(); } }
        });
        chips.addView(fav);
        chips.addView(Ui.chip(this, "Paroles", new View.OnClickListener() {
            public void onClick(View v) { lyricsMenu(); }
        }));
        chips.addView(Ui.chip(this, "File d'attente", new View.OnClickListener() {
            public void onClick(View v) { showQueue(); }
        }));
        sleep = Ui.chip(this, "Minuterie", new View.OnClickListener() {
            public void onClick(View v) { sleepMenu(); }
        });
        chips.addView(sleep);
        chips.addView(Ui.chip(this, "Égaliseur", new View.OnClickListener() {
            public void onClick(View v) { equalizer(); }
        }));
        chips.addView(Ui.chip(this, "Vitesse", new View.OnClickListener() {
            public void onClick(View v) { speedMenu(); }
        }));
        chips.addView(Ui.chip(this, "Fondu", new View.OnClickListener() {
            public void onClick(View v) { fadeMenu(); }
        }));
        chips.addView(Ui.chip(this, "Partager", new View.OnClickListener() {
            public void onClick(View v) { shareMenu(); }
        }));
        chips.addView(Ui.chip(this, "Sonnerie", new View.OnClickListener() {
            public void onClick(View v) {
                Song s = song();
                if (s != null) startActivity(new Intent(PlayerActivity.this, RingtoneActivity.class).putExtra("id", s.id));
            }
        }));
        chips.addView(Ui.chip(this, "Modifier infos", new View.OnClickListener() {
            public void onClick(View v) { edit(); }
        }));
        hs.addView(chips);
        root.addView(hs);

        bar = new SeekBar(this);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) pos.setText(Ui.time(p)); }
            public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (PlayerService.get() != null) PlayerService.get().seek(s.getProgress());
            }
        });
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 36)));
        LinearLayout times = Ui.box(this, false);
        pos = Ui.text(this, "0:00", 12, Ui.SOFT);
        dur = Ui.text(this, "0:00", 12, Ui.SOFT);
        dur.setGravity(Gravity.RIGHT);
        times.addView(pos, new LinearLayout.LayoutParams(0, -2, 1));
        times.addView(dur, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(times);

        LinearLayout c = Ui.box(this, false);
        c.setGravity(Gravity.CENTER);
        // One button, like repeat: its symbol shows the current order.
        shuffle = Ui.button(this, R.drawable.ic_order, 54, "Ordre de lecture", new View.OnClickListener() {
            public void onClick(View v) {
                if (PlayerService.get() == null) return;
                PlayerService.get().toggleShuffle();
                labels();
                toast(Store.bool("shuffle", false) ? "Lecture aléatoire" : "Lecture dans l'ordre");
            }
        });
        c.addView(shuffle);
        c.addView(Ui.button(this, R.drawable.ic_prev, 54, "Précédent", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().previous(); }
        }));
        play = Ui.button(this, R.drawable.ic_play, 70, "Lecture ou pause", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().toggle(); }
        });
        c.addView(play);
        c.addView(Ui.button(this, R.drawable.ic_next, 54, "Suivant", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().next(true); }
        }));
        repeat = Ui.button(this, R.drawable.ic_repeat, 54, "Répéter", new View.OnClickListener() {
            public void onClick(View v) { Store.put("repeat", (Store.num("repeat", 0) + 1) % 3);
                labels();
                int r = Store.num("repeat", 0);
                toast(r == 2 ? "Répéter ce titre" : r == 1 ? "Répéter tout" : "Répétition désactivée");
            }
        });
        c.addView(repeat);
        root.addView(c);
        setContentView(root);
    }

    /** The record turns with the music, drawn once per screen refresh. */
    private final Runnable frame = new Runnable() {
        public void run() {
            long now = android.os.SystemClock.uptimeMillis();
            if (spinOn && !scrubbing && lastFrame > 0)
                disc.setRotation((disc.getRotation() + 360f * (now - lastFrame) / 9000f) % 360f);
            lastFrame = now;
            disc.postOnAnimation(this);
        }
    };

    private Song song() {
        PlayerService p = PlayerService.get();
        return p == null ? null : p.current();
    }

    private void toggled(TextView v, boolean on) {
        v.setTextColor(on ? Ui.BG : Ui.TEXT);
        v.setBackground(Ui.round(this, on ? Ui.ACCENT : Ui.PANEL, 20));
    }

    private void labels() {
        Song s = song();
        boolean f = s != null && Store.isFav(s.id);
        fav.setText(f ? "♥ Favori" : "♡ Favori");
        toggled(fav, f);
        boolean random = Store.bool("shuffle", false);
        shuffle.setImageResource(random ? R.drawable.ic_shuffle : R.drawable.ic_order);
        shuffle.setContentDescription(random ? "Lecture aléatoire" : "Lecture dans l'ordre");
        mode(shuffle, true);
        int r = Store.num("repeat", 0);
        repeat.setImageResource(r == 2 ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        repeat.setContentDescription(r == 2 ? "Répéter ce titre" : r == 1 ? "Répéter tout" : "Répétition désactivée");
        mode(repeat, r > 0);
    }

    /** Gold on a pill when active, faded white when off. */
    private void mode(ImageButton b, boolean on) {
        b.setColorFilter(on ? Ui.ACCENT : 0xFFFFFFFF);
        b.setImageAlpha(on ? 255 : 110);
        b.setBackground(on ? Ui.round(this, Ui.PANEL, 27) : null);
        int pad = Ui.dp(this, 12);
        b.setPadding(pad, pad, pad, pad);
    }

    // ---- lyrics ------------------------------------------------------------

    private void showLyrics(Song s) {
        words.removeAllViews();
        views.clear();
        active = -1;
        scroll.scrollTo(0, 0);
        String text = Lyrics.load(this, s.id);
        if (text == null) {
            lines = new ArrayList<Lyrics.Line>();
            message(searching == s.id ? "Recherche des paroles…" : "Pas encore de paroles.");
            return;
        }
        lines = Lyrics.parse(text);
        if (lines.isEmpty()) {
            words.addView(centered(text, 17, Ui.TEXT));
            return;
        }
        for (final Lyrics.Line l : lines) {
            TextView v = centered(l.text.length() == 0 ? "♪" : l.text, 18, Ui.SOFT);
            v.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { if (PlayerService.get() != null) PlayerService.get().seek((int) l.time); }
            });
            views.add(v);
            words.addView(v);
        }
    }

    private TextView centered(String s, int sp, int color) {
        TextView v = Ui.text(this, s, sp, color);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        return v;
    }

    private void message(String s) {
        words.removeAllViews();
        words.addView(centered(s, 16, Ui.SOFT));
    }

    private void search(final Song s) {
        if (searching == s.id) return;
        searching = s.id;
        message("Recherche des paroles…");
        new Thread(new Runnable() {
            public void run() {
                String found = null;
                boolean failed = false;
                try { found = Lyrics.search(s); } catch (Exception e) { failed = true; }
                final String text = found;
                final boolean error = failed;
                h.post(new Runnable() {
                    public void run() {
                        if (searching == s.id) searching = -1;
                        if (text != null) Lyrics.save(PlayerActivity.this, s.id, text);
                        if (isDestroyed() || shown != s.id) return;
                        if (text != null) showLyrics(s);
                        else if (Lyrics.has(PlayerActivity.this, s.id)) {
                            showLyrics(s);
                            toast(error ? "Pas de connexion" : "Rien trouvé, anciennes paroles gardées");
                        } else message(error ? "Pas de connexion. Touchez « Paroles » pour réessayer."
                                : "Paroles introuvables.\nTouchez « Paroles » pour les coller, ou corrigez le titre avec « Modifier infos ».");
                    }
                });
            }
        }).start();
    }

    private void lyricsMenu() {
        final Song s = song();
        if (s == null) return;
        Ui.choose(this, "Paroles", new String[]{"Chercher sur Internet", "Écrire ou coller à la main", "Supprimer"},
                new Ui.Pick() {
                    public void at(int i) {
                        if (i == 0) search(s);
                        else if (i == 1) {
                            String old = Lyrics.load(PlayerActivity.this, s.id);
                            Ui.ask(PlayerActivity.this, s.title, old == null ? "" : old, true, new Ui.Text() {
                                public void done(String v) { Lyrics.save(PlayerActivity.this, s.id, v); shown = -1; }
                            });
                        } else {
                            Lyrics.save(PlayerActivity.this, s.id, null);
                            if (shown == s.id) showLyrics(s);
                        }
                    }
                });
    }

    // ---- tools --------------------------------------------------------------

    /** Slide the cover or title sideways to change song. */
    private void swipe(View area) {
        final android.view.GestureDetector g = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent e) { return true; }
            @Override public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                PlayerService p = PlayerService.get();
                if (a == null || p == null) return false;
                float dx = b.getX() - a.getX();
                if (Math.abs(dx) < Ui.dp(PlayerActivity.this, 60) || Math.abs(dx) < Math.abs(b.getY() - a.getY())) return false;
                if (dx < 0) p.next(true);
                else { p.seek(0); p.previous(); }
                return true;
            }
        });
        area.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) { return g.onTouchEvent(e); }
        });
    }

    private void shareMenu() {
        final Song s = song();
        if (s == null) return;
        Ui.choose(this, "Partager", new String[]{"La chanson", "Quelques paroles en image"}, new Ui.Pick() {
            public void at(int i) {
                if (i == 0) Tools.share(PlayerActivity.this, java.util.Collections.singletonList(s));
                else pickLines(s);
            }
        });
    }

    private void pickLines(final Song s) {
        String text = Lyrics.load(this, s.id);
        final List<String> all = new ArrayList<String>();
        if (text != null) {
            for (Lyrics.Line l : Lyrics.parse(text)) if (l.text.length() > 0) all.add(l.text);
            if (all.isEmpty()) for (String l : text.split("\n")) if (l.trim().length() > 0) all.add(l.trim());
        }
        if (all.isEmpty()) { toast("Pas encore de paroles pour ce titre"); return; }
        final boolean[] on = new boolean[all.size()];
        new AlertDialog.Builder(this).setTitle("Cochez 1 à 4 lignes")
                .setMultiChoiceItems(all.toArray(new String[0]), on, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int i, boolean checked) { on[i] = checked; }
                })
                .setPositiveButton("Créer l'image", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        final StringBuilder b = new StringBuilder();
                        int n = 0;
                        for (int i = 0; i < on.length; i++) if (on[i]) { b.append(all.get(i)).append('\n'); n++; }
                        if (n == 0 || n > 4) { toast("Choisissez entre 1 et 4 lignes"); return; }
                        final Runnable make = new Runnable() {
                            public void run() {
                                try { Tools.shareCard(PlayerActivity.this, s, b.toString().trim()); }
                                catch (Exception e) { toast("Image impossible à créer"); }
                            }
                        };
                        if (android.os.Build.VERSION.SDK_INT < 29)
                            withAccess(new ArrayList<android.net.Uri>(), false, make);
                        else make.run();
                    }
                })
                .setNegativeButton("Annuler", null).show();
    }

    private void showQueue() {
        final PlayerService p = PlayerService.get();
        if (p == null || p.queue().isEmpty()) return;
        String[] names = new String[p.queue().size()];
        for (int i = 0; i < names.length; i++) {
            Song s = Library.get(p.queue().get(i));
            names[i] = (i == p.index() ? "▶ " : "") + (s == null ? "(fichier absent)" : s.title);
        }
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("File d'attente (appui long : retirer)")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface x, int i) { p.jump(i); }
                }).create();
        d.show();
        d.getListView().setSelection(p.index());
        d.getListView().setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> a, View v, int i, long id) {
                if (i == p.index()) return true;
                p.removeAt(i);
                d.dismiss();
                showQueue();
                return true;
            }
        });
    }

    private void sleepMenu() {
        final int[] m = {0, 10, 15, 30, 45, 60, 90};
        Ui.choose(this, "Arrêter la musique", new String[]{"Désactiver", "10 min", "15 min", "30 min", "45 min",
                "1 h", "1 h 30", "À la fin du titre"}, new Ui.Pick() {
            public void at(int i) {
                if (PlayerService.get() != null) PlayerService.get().sleep(i < m.length ? m[i] : 0, i == m.length);
            }
        });
    }

    private void speedMenu() {
        final int[] v = {50, 75, 90, 100, 110, 125, 150, 200};
        String[] names = new String[v.length];
        for (int i = 0; i < v.length; i++)
            names[i] = "x " + (v[i] / 100f) + (v[i] == Store.num("speed", 100) ? "  ✓" : "");
        Ui.choose(this, "Vitesse de lecture", names, new Ui.Pick() {
            public void at(int i) {
                Store.put("speed", v[i]);
                if (PlayerService.get() != null) PlayerService.get().applySpeed();
            }
        });
    }

    private void fadeMenu() {
        final int[] v = {0, 2, 4, 6, 10};
        String[] names = new String[v.length];
        for (int i = 0; i < v.length; i++)
            names[i] = (v[i] == 0 ? "Aucun" : v[i] + " secondes") + (v[i] == Store.num("fade", 0) ? "  ✓" : "");
        Ui.choose(this, "Fondu enchaîné", names, new Ui.Pick() {
            public void at(int i) { Store.put("fade", v[i]); }
        });
    }

    private void equalizer() {
        final PlayerService p = PlayerService.get();
        final Equalizer eq = p == null ? null : p.equalizer();
        if (eq == null) { toast("Lancez une chanson d'abord (égaliseur indisponible sinon)"); return; }
        LinearLayout l = Ui.box(this, true);
        l.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        final short[] range = eq.getBandLevelRange();
        final List<SeekBar> bars = new ArrayList<SeekBar>();
        for (short i = 0; i < eq.getNumberOfBands(); i++) {
            final short band = i;
            int hz = eq.getCenterFreq(band) / 1000;
            l.addView(Ui.text(this, hz >= 1000 ? (hz / 1000f) + " kHz" : hz + " Hz", 12, Ui.SOFT));
            SeekBar s = new SeekBar(this);
            s.setMax(range[1] - range[0]);
            s.setProgress(Store.num("eq" + band, 0) - range[0]);
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar x, int v, boolean user) {
                    if (!user) return;
                    Store.put("eq" + band, v + range[0]);
                    Store.put("eq", true);
                    p.applyEq();
                }
                public void onStartTrackingTouch(SeekBar x) { }
                public void onStopTrackingTouch(SeekBar x) { }
            });
            bars.add(s);
            l.addView(s);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        new AlertDialog.Builder(this).setTitle("Égaliseur").setView(sv)
                .setPositiveButton("Fermer", null)
                .setNegativeButton("Désactiver", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Store.put("eq", false);
                        for (int i = 0; i < bars.size(); i++) Store.put("eq" + i, 0);
                        p.applyEq();
                    }
                }).show();
    }

    private long coverFor = -1;

    private void edit() {
        final Song s = song();
        if (s == null) return;
        Ui.choose(this, "Modifier", new String[]{"Titre", "Artiste", "Album", "Pochette (image)"}, new Ui.Pick() {
            public void at(final int i) {
                if (i == 3) {
                    coverFor = s.id;
                    startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 5);
                    return;
                }
                Ui.ask(PlayerActivity.this, i == 0 ? "Titre" : i == 1 ? "Artiste" : "Album",
                        i == 0 ? s.title : i == 1 ? s.artist : s.album, false, new Ui.Text() {
                    public void done(String v) {
                        if (v.length() == 0) return;
                        if (i == 0) s.title = v; else if (i == 1) s.artist = v; else s.album = v;
                        Store.saveEdit(s.id, s.title, s.artist, s.album, Store.cover(s.id));
                        shown = -1;
                    }
                });
            }
        });
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != 5) { super.onActivityResult(code, result, data); return; }
        Song s = Library.get(coverFor);
        if (code != 5 || result != RESULT_OK || data == null || s == null) return;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            Bitmap b = BitmapFactory.decodeStream(getContentResolver().openInputStream(data.getData()), null, o);
            File f = new File(getFilesDir(), "cover_" + s.id + ".jpg");
            FileOutputStream out = new FileOutputStream(f);
            b.compress(Bitmap.CompressFormat.JPEG, 90, out);
            out.close();
            Store.saveEdit(s.id, s.title, s.artist, s.album, f.getAbsolutePath());
            Ui.forget();
            shown = -1;
        } catch (Exception e) {
            toast("Image illisible");
        }
    }

    // ---- refresh -------------------------------------------------------------

    private final Runnable refresh = new Runnable() {
        public void run() {
            PlayerService p = PlayerService.get();
            Song s = song();
            if (s != null) {
                if (s.id != shown) {
                    shown = s.id;
                    title.setText(s.title);
                    artist.setText(s.artist);
                    disc.setCover(Ui.art(PlayerActivity.this, s, 600));
                    labels();
                    showLyrics(s);
                    if (!Lyrics.has(PlayerActivity.this, s.id)) search(s);
                }
                play.setImageResource(p.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
                spinOn = p.isPlaying();
                arm.set(p.isPlaying());
                bar.setMax(p.duration());
                dur.setText(Ui.time(p.duration()));
                if (!dragging) {
                    bar.setProgress(p.position());
                    pos.setText(Ui.time(p.position()));
                }
                String left = p.sleepLabel();
                sleep.setText(left == null ? "Minuterie" : "Arrêt : " + left);
                highlight(p.position());
            }
            h.postDelayed(this, 250);
        }
    };

    private void highlight(int at) {
        if (views.isEmpty()) return;
        int now = -1;
        for (int i = 0; i < lines.size() && lines.get(i).time <= at + 200; i++) now = i;
        if (now == active || now >= views.size()) return;
        if (active >= 0 && active < views.size()) {
            views.get(active).setTextColor(Ui.SOFT);
            views.get(active).setTypeface(Typeface.DEFAULT);
        }
        active = now;
        if (now < 0) return;
        TextView v = views.get(now);
        v.setTextColor(Ui.ACCENT);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        if (System.currentTimeMillis() - touched > 4000)
            scroll.smoothScrollTo(0, Math.max(0, v.getTop() + words.getTop() - scroll.getHeight() / 3));
    }

    @Override protected void onResume() { super.onResume(); h.post(refresh); lastFrame = 0; disc.postOnAnimation(frame); }
    @Override protected void onPause() { h.removeCallbacks(refresh); disc.removeCallbacks(frame); super.onPause(); }
}
