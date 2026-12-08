package com.roland.musique;

import android.Manifest;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.net.Uri;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Base {
    private static final String[] TABS = {"TITRES", "PLAYLISTS", "ARTISTES", "ALBUMS", "DOSSIERS"};
    private static final String[] SORTS = {"Titre", "Artiste", "Album", "Dossier", "Date d'ajout"};

    /** A row is either a song or a group (artist, album, folder, playlist). */
    private static class Row {
        Song song;
        String name, sub;
        List<Song> content;
        String playlist;
    }

    private final List<Row> rows = new ArrayList<Row>();
    private final List<Song> visible = new ArrayList<Song>();
    private final Handler h = new Handler();
    private final ExecutorService art = Executors.newSingleThreadExecutor();
    private int tab = 0;
    private Row open;                        // group being browsed
    private String query = "";
    private LinearLayout tabs, mini, playBar;
    private HorizontalScrollView tabScroll;
    private TextView header, miniTitle, miniArtist, status;
    private ImageView miniArt;
    private ImageButton miniPlay;
    private EditText search;
    private ListView list;
    private Index index;
    private TextView bubble;
    private int[] letterAt = new int[Index.LETTERS.length()];
    private Adapter adapter;
    private long shown = -1;
    private final Set<Long> picked = new LinkedHashSet<Long>();
    private boolean picking;
    private LinearLayout selection;
    private TextView count;
    private volatile boolean fetching;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.init(this);
        build();
        String read = Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(read) == PackageManager.PERMISSION_GRANTED) reload();
        else requestPermissions(Build.VERSION.SDK_INT >= 33
                ? new String[]{read, "android.permission.POST_NOTIFICATIONS"} : new String[]{read}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        if (code != 1) { super.onRequestPermissionsResult(code, p, g); return; }
        reload();
        if (Library.songs.isEmpty()) header.setText("Autorisez l'accès à la musique, puis rouvrez l'application.");
    }

    private void reload() {
        Library.load(this);
        if (!Library.songs.isEmpty()) PlayerService.ensure(this);
        show();
    }

    private void build() {
        LinearLayout root = Ui.box(this, true);
        root.setBackgroundColor(Ui.BG);

        LinearLayout top = Ui.box(this, false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 4));
        TextView name = Ui.text(this, "RoSound", 24, Ui.ACCENT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton rand = Ui.button(this, R.drawable.ic_shuffle, 46, "Lecture aléatoire", new View.OnClickListener() {
            public void onClick(View v) {
                if (Library.songs.isEmpty()) return;
                Store.put("shuffle", true);
                PlayerService.play(MainActivity.this, Library.songs, (int) (Math.random() * Library.songs.size()));
            }
        });
        rand.setColorFilter(Ui.ACCENT);
        top.addView(rand);
        top.addView(Ui.chip(this, "Menu", new View.OnClickListener() {
            public void onClick(View v) { menu(); }
        }));
        root.addView(top);

        search = new EditText(this);
        search.setHint("Rechercher un titre, un artiste…");
        search.setHintTextColor(Ui.SOFT);
        search.setTextColor(Ui.TEXT);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackground(Ui.round(this, Ui.PANEL, 22));
        search.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { query = s.toString(); show(); }
            public void afterTextChanged(Editable s) { }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        root.addView(search, sp);
        root.setFocusableInTouchMode(true);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        tabScroll = hs;
        hs.setHorizontalScrollBarEnabled(false);
        tabs = Ui.box(this, false);
        tabs.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), 0);
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            tabs.addView(Ui.chip(this, TABS[i], new View.OnClickListener() {
                public void onClick(View v) { tab = n; open = null; show(); }
            }));
        }
        hs.addView(tabs);
        root.addView(hs);

        header = Ui.text(this, "", 13, Ui.SOFT);
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        root.addView(header);
        status = Ui.text(this, "", 13, Ui.ACCENT);
        status.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 4));
        status.setVisibility(View.GONE);
        root.addView(status);
        playBar = Ui.box(this, false);
        playBar.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 2));
        playBar.addView(Ui.chip(this, "▶  Tout lire", new View.OnClickListener() {
            public void onClick(View v) { playAll(false); }
        }));
        TextView rnd = Ui.chip(this, "Lecture aléatoire", new View.OnClickListener() {
            public void onClick(View v) { playAll(true); }
        });
        rnd.setTextColor(Ui.BG);
        rnd.setBackground(Ui.round(this, Ui.ACCENT, 20));
        playBar.addView(rnd);
        playBar.setVisibility(View.GONE);
        root.addView(playBar);

        selection = Ui.box(this, true);
        count = Ui.text(this, "", 14, Ui.ACCENT);
        count.setPadding(Ui.dp(this, 16), 0, 0, 0);
        selection.addView(count);
        HorizontalScrollView ss = new HorizontalScrollView(this);
        LinearLayout actions = Ui.box(this, false);
        String[] names = {"Tout cocher", "Playlist", "Supprimer", "File d'attente", "Partager", "Annuler"};
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            actions.addView(Ui.chip(this, names[i], new View.OnClickListener() {
                public void onClick(View v) { selectionAction(n); }
            }));
        }
        ss.addView(actions);
        selection.addView(ss);
        selection.setVisibility(View.GONE);

        list = new ListView(this);
        list.setDivider(null);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            public void onScrollStateChanged(android.widget.AbsListView v, int state) { }
            public void onScroll(android.widget.AbsListView v, int first, int visible, int total) {
                // Android calls this as soon as it is set, before the index exists.
                if (index != null && index.getVisibility() == View.VISIBLE && first >= 0 && first < rows.size())
                    index.current(letter(rows.get(first)));
            }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                Row r = rows.get(pos);
                if (picking) {
                    if (r.song != null) {
                        if (!picked.remove(r.song.id)) picked.add(r.song.id);
                        marked();
                    } else { open = r; show(); }
                } else if (r.song != null) {
                    PlayerService p = PlayerService.get();
                    if (p != null && p.current() != null && p.current().id == r.song.id) {
                        if (!p.isPlaying()) p.resume();
                        startActivity(new Intent(MainActivity.this, PlayerActivity.class));
                    } else PlayerService.play(MainActivity.this, visible, visible.indexOf(r.song));
                }
                else { open = r; show(); }
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) {
                if (picking) return true;
                Row r = rows.get(pos);
                if (r.song != null) startSelection(r.song); else options(r);
                return true;
            }
        });
        // Slide sideways on the list to move between the tabs (finger to the left = next tab).
        final android.view.GestureDetector swipe = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                if (a == null || b == null || picking || open != null) return false;
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.abs(dx) < Ui.dp(MainActivity.this, 80) || Math.abs(dx) < 2 * Math.abs(dy)) return false;
                int next = Math.max(0, Math.min(TABS.length - 1, tab + (dx < 0 ? 1 : -1)));
                if (next == tab) return true;
                final int goTo = next;
                final float w = list.getWidth() * (dx < 0 ? 1 : -1);
                list.animate().translationX(-w).alpha(0.25f).setDuration(110)
                        .withEndAction(new Runnable() {
                            public void run() {
                                tab = goTo;
                                show();
                                list.setTranslationX(w);
                                list.animate().translationX(0).alpha(1f).setDuration(150).start();
                            }
                        }).start();
                return true;
            }
        });
        list.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) { swipe.onTouchEvent(e); return false; }
        });
        FrameLayout box = new FrameLayout(this);
        box.addView(list, new FrameLayout.LayoutParams(-1, -1));
        index = new Index(this);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(Ui.dp(this, 20), -1);
        ip.gravity = Gravity.RIGHT;
        ip.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        box.addView(index, ip);
        bubble = Ui.text(this, "", 34, Ui.BG);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setBackground(Ui.round(this, Ui.ACCENT, 20));
        bubble.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(Ui.dp(this, 80), Ui.dp(this, 80));
        bp.gravity = Gravity.CENTER;
        box.addView(bubble, bp);
        index.listener(new Index.Listener() {
            public void touch(char c) {
                int k = Index.LETTERS.indexOf(c);
                if (k >= 0) list.setSelectionFromTop(letterAt[k], 0);
                bubble.setText(String.valueOf(c));
                bubble.setVisibility(View.VISIBLE);
            }
            public void release() {
                h.postDelayed(new Runnable() { public void run() { bubble.setVisibility(View.GONE); } }, 450);
            }
        });
        root.addView(box, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(selection);

        mini = Ui.box(this, false);
        mini.setBackgroundColor(Ui.PANEL);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mini.addView(miniArt, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        LinearLayout txt = Ui.box(this, true);
        txt.setPadding(Ui.dp(this, 10), 0, 0, 0);
        miniTitle = Ui.line(this, "", 15, Ui.TEXT);
        miniArtist = Ui.line(this, "", 12, Ui.SOFT);
        txt.addView(miniTitle);
        txt.addView(miniArtist);
        mini.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        mini.addView(Ui.button(this, R.drawable.ic_prev, 46, "Précédent", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().previous(); }
        }));
        miniPlay = Ui.button(this, R.drawable.ic_play, 52, "Lecture ou pause", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().toggle(); }
        });
        mini.addView(miniPlay);
        mini.addView(Ui.button(this, R.drawable.ic_next, 46, "Suivant", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().next(true); }
        }));
        mini.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(MainActivity.this, PlayerActivity.class)); }
        });
        mini.setVisibility(View.GONE);
        root.addView(mini);
        setContentView(root);
        root.requestFocus();
    }

    // ---- content ----------------------------------------------------------

    private static boolean match(String q, String... values) {
        if (q.length() == 0) return true;
        for (String v : values) if (v.toLowerCase(Locale.getDefault()).contains(q)) return true;
        return false;
    }

    private void sort(List<Song> l) {
        final int by = Store.num("sort", 0);
        Collections.sort(l, new Comparator<Song>() {
            public int compare(Song a, Song b) {
                if (by == 4) return Long.valueOf(b.added).compareTo(a.added);
                int r = by == 1 ? fold(a.artist).compareTo(fold(b.artist))
                        : by == 2 ? fold(a.album).compareTo(fold(b.album))
                        : by == 3 ? fold(a.folder()).compareTo(fold(b.folder())) : 0;
                return r != 0 ? r : fold(a.title).compareTo(fold(b.title));
            }
        });
    }

    private Row group(String name, List<Song> content, String playlist) {
        Row r = new Row();
        r.name = name;
        r.content = content;
        r.playlist = playlist;
        r.sub = content.size() + (content.size() > 1 ? " chansons" : " chanson");
        return r;
    }

    private List<Row> playlistRows() {
        List<Row> out = new ArrayList<Row>();
        out.add(group("♥ Favoris", Library.fromIds(Store.ids("fav")), null));
        List<Song> recent = new ArrayList<Song>(Library.songs);
        Collections.sort(recent, new Comparator<Song>() {
            public int compare(Song a, Song b) { return Long.valueOf(b.added).compareTo(a.added); }
        });
        out.add(group("Récemment ajoutés", new ArrayList<Song>(recent.subList(0, Math.min(50, recent.size()))), null));
        final org.json.JSONObject plays = Store.allPlays();
        List<Song> most = new ArrayList<Song>();
        for (Song s : Library.songs) if (plays.optInt("" + s.id) > 0) most.add(s);
        Collections.sort(most, new Comparator<Song>() {
            public int compare(Song a, Song b) { return plays.optInt("" + b.id) - plays.optInt("" + a.id); }
        });
        out.add(group("Les plus écoutés", new ArrayList<Song>(most.subList(0, Math.min(50, most.size()))), null));
        for (String n : Store.playlists()) out.add(group(n, Library.fromIds(Store.playlist(n)), n));
        return out;
    }

    private void show() {
        for (int i = 0; i < tabs.getChildCount(); i++) {
            TextView t = (TextView) tabs.getChildAt(i);
            t.setTextColor(i == tab ? Ui.BG : Ui.TEXT);
            t.setBackground(Ui.round(this, i == tab ? Ui.ACCENT : Ui.PANEL, 20));
        }
        final View chosen = tabs.getChildAt(tab);
        tabScroll.post(new Runnable() {
            public void run() { tabScroll.smoothScrollTo(Math.max(0, chosen.getLeft() - Ui.dp(MainActivity.this, 40)), 0); }
        });
        rows.clear();
        visible.clear();
        String q = query.toLowerCase(Locale.getDefault()).trim();
        if (tab == 0 || open != null) {
            List<Song> src = new ArrayList<Song>(open != null ? open.content : Library.songs);
            if (open == null) sort(src);
            for (Song s : src) {
                if (!match(q, s.title, s.artist, s.album)) continue;
                Row r = new Row();
                r.song = s;
                r.name = s.title;
                r.sub = s.artist + "  •  " + Ui.time(s.duration);
                rows.add(r);
                visible.add(s);
            }
            header.setText((open != null ? "‹ " + open.name + "  •  " : "") + visible.size() + " chansons"
                    + (open == null ? "  •  tri : " + SORTS[Store.num("sort", 0)] : "  (retour pour revenir)"));
        } else if (tab == 1) {
            for (Row r : playlistRows()) if (match(q, r.name)) rows.add(r);
            header.setText("Appui long sur une playlist pour la renommer ou la supprimer");
        } else {
            Map<String, List<Song>> g = new LinkedHashMap<String, List<Song>>();
            List<Song> src = new ArrayList<Song>(Library.songs);
            Collections.sort(src, new Comparator<Song>() {
                public int compare(Song a, Song b) { return fold(key(a)).compareTo(fold(key(b))); }
            });
            for (Song s : src) {
                if (!g.containsKey(key(s))) g.put(key(s), new ArrayList<Song>());
                g.get(key(s)).add(s);
            }
            for (Map.Entry<String, List<Song>> e : g.entrySet())
                if (match(q, e.getKey())) rows.add(group(e.getKey(), e.getValue(), null));
            header.setText(rows.size() + " " + TABS[tab].toLowerCase(Locale.getDefault()));
        }
        playBar.setVisibility(open != null && !picking ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
        refreshIndex();
    }

    /** Lower case without accents, so "Élan" sits with the E's. */
    private static String fold(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private char letter(Row r) {
        int by = Store.num("sort", 0);
        String s = r.song == null ? r.name : by == 1 ? r.song.artist : by == 2 ? r.song.album
                : by == 3 ? r.song.folder() : r.song.title;
        s = fold(s.trim());
        char c = s.length() == 0 ? '#' : Character.toUpperCase(s.charAt(0));
        return c >= 'A' && c <= 'Z' ? c : '#';
    }

    private void refreshIndex() {
        boolean useful = open == null && (tab >= 2 || tab == 0 && Store.num("sort", 0) != 4);
        if (!useful || rows.size() < 20) { index.setVisibility(View.GONE); return; }
        java.util.Arrays.fill(letterAt, -1);
        for (int i = 0; i < rows.size(); i++) {
            int k = Index.LETTERS.indexOf(letter(rows.get(i)));
            if (k >= 0 && letterAt[k] < 0) letterAt[k] = i;
        }
        StringBuilder present = new StringBuilder();
        for (int k = 0; k < letterAt.length; k++) if (letterAt[k] >= 0) present.append(Index.LETTERS.charAt(k));
        index.letters(present.toString());
        index.current(letter(rows.get(0)));
        index.setVisibility(View.VISIBLE);
    }

    private String key(Song s) { return tab == 2 ? s.artist : tab == 3 ? s.album : s.folder(); }

    @Override public void onBackPressed() {
        if (open != null) { open = null; show(); }
        else if (picking) endSelection();
        else if (query.length() > 0) search.setText("");
        else moveTaskToBack(true);
    }

    private class Holder { ImageView art; TextView title, sub, more; long id; }

    private class Adapter extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View v, ViewGroup parent) {
            final Holder k;
            if (v == null) {
                MainActivity c = MainActivity.this;
                LinearLayout l = Ui.box(c, false);
                l.setGravity(Gravity.CENTER_VERTICAL);
                l.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 20), Ui.dp(c, 6));
                k = new Holder();
                k.art = new ImageView(c);
                k.art.setBackground(Ui.round(c, Ui.PANEL, 10));
                k.art.setClipToOutline(true);
                l.addView(k.art, new LinearLayout.LayoutParams(Ui.dp(c, 50), Ui.dp(c, 50)));
                LinearLayout t = Ui.box(c, true);
                t.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 6), 0);
                k.title = Ui.line(c, "", 16, Ui.TEXT);
                k.sub = Ui.line(c, "", 12, Ui.SOFT);
                t.addView(k.title);
                t.addView(k.sub);
                l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                k.more = Ui.text(c, "⋮", 24, Ui.SOFT);
                k.more.setGravity(Gravity.CENTER);
                k.more.setFocusable(false);
                l.addView(k.more, new LinearLayout.LayoutParams(Ui.dp(c, 34), Ui.dp(c, 56)));
                l.setTag(k);
                v = l;
            } else k = (Holder) v.getTag();
            final Row r = rows.get(i);
            boolean ticked = picking && r.song != null && picked.contains(r.song.id);
            k.title.setText(ticked ? "✓ " + r.name : r.name);
            v.setBackgroundColor(ticked ? Ui.PANEL : 0);
            k.sub.setText(r.sub);
            PlayerService p = PlayerService.get();
            boolean now = r.song != null && p != null && p.current() != null && p.current().id == r.song.id;
            k.title.setTextColor(now ? Ui.ACCENT : Ui.TEXT);
            k.more.setVisibility(!picking && (r.song != null || r.playlist != null) ? View.VISIBLE : View.INVISIBLE);
            k.more.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { options(r); }
            });
            final Song s = r.song != null ? r.song : r.content.isEmpty() ? null : r.content.get(0);
            k.id = s == null ? -1 : s.id;
            Bitmap bmp = s == null ? null : Ui.cached(s.id, 128);
            if (bmp != null) picture(k.art, bmp);
            else {
                picture(k.art, null);
                if (s != null) art.execute(new Runnable() {
                    public void run() {
                        if (k.id != s.id) return;
                        final Bitmap found = Ui.art(MainActivity.this, s, 128);
                        if (found != null) h.post(new Runnable() {
                            public void run() { if (k.id == s.id) picture(k.art, found); }
                        });
                    }
                });
            }
            return v;
        }
    }

    private void picture(ImageView v, Bitmap b) {
        if (b != null) {
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setPadding(0, 0, 0, 0);
            v.setImageBitmap(b);
        } else {
            v.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Ui.dp(this, 10);
            v.setPadding(p, p, p, p);
            v.setImageResource(R.drawable.ic_note);
        }
    }

    // ---- actions ----------------------------------------------------------

    private void options(final Row r) {
        if (r.song == null) {
            if (r.playlist == null) return;
            Ui.choose(this, r.playlist, new String[]{"Renommer", "Supprimer la playlist"}, new Ui.Pick() {
                public void at(int i) {
                    if (i == 0) Ui.ask(MainActivity.this, "Nouveau nom", r.playlist, false, new Ui.Text() {
                        public void done(String n) {
                            if (n.length() == 0 || n.equals(r.playlist)) return;
                            if (Store.playlists().contains(n)) { toast("Ce nom existe déjà"); return; }
                            Store.savePlaylist(n, Store.playlist(r.playlist));
                            Store.savePlaylist(r.playlist, null);
                            show();
                        }
                    });
                    else { Store.savePlaylist(r.playlist, null); show(); }
                }
            });
            return;
        }
        final Song s = r.song;
        final String inPlaylist = open == null ? null : open.playlist;
        List<String> items = new ArrayList<String>();
        Collections.addAll(items, "Lire ensuite", "Ajouter à la file d'attente",
                Store.isFav(s.id) ? "Retirer des favoris" : "Ajouter aux favoris", "Ajouter à une playlist",
                "Sélectionner plusieurs", "Partager", "Créer une sonnerie");
        items.add("Supprimer la chanson");
        if (inPlaylist != null) items.add("Retirer de cette playlist");
        Ui.choose(this, s.title, items.toArray(new String[0]), new Ui.Pick() {
            public void at(int i) {
                PlayerService p = PlayerService.get();
                if (i == 0 && p != null) { p.playNext(s.id); toast("Sera lu ensuite"); }
                else if (i == 1 && p != null) { p.addToQueue(s.id); toast("Ajouté à la file"); }
                else if (i == 2) { Store.toggleFav(s.id); toast("Favoris mis à jour"); }
                else if (i == 3) addToPlaylist(s);
                else if (i == 4) startSelection(s);
                else if (i == 5) Tools.share(MainActivity.this, Collections.singletonList(s));
                else if (i == 6) startActivity(new Intent(MainActivity.this, RingtoneActivity.class).putExtra("id", s.id));
                else if (i == 7) confirmDelete(Collections.singletonList(s));
                else if (i == 8) {
                    List<Long> ids = Store.playlist(inPlaylist);
                    ids.remove(Long.valueOf(s.id));
                    Store.savePlaylist(inPlaylist, ids);
                    open.content.remove(s);
                    show();
                }
            }
        });
    }

    private void addToPlaylist(final Song s) {
        final List<String> names = Store.playlists();
        final List<String> items = new ArrayList<String>(names);
        items.add("+ Nouvelle playlist");
        Ui.choose(this, "Ajouter à…", items.toArray(new String[0]), new Ui.Pick() {
            public void at(int i) {
                if (i < names.size()) add(names.get(i), s);
                else Ui.ask(MainActivity.this, "Nom de la playlist", "", false, new Ui.Text() {
                    public void done(String n) { if (n.length() > 0) add(n, s); }
                });
            }
        });
    }

    private void add(String name, Song s) {
        List<Long> ids = Store.playlist(name);
        if (!ids.contains(s.id)) ids.add(s.id);
        Store.savePlaylist(name, ids);
        toast("Ajouté à " + name);
        if (open == null) show();
    }

    private void menu() {
        Ui.choose(this, "Menu", new String[]{
                fetching ? "Arrêter la recherche des paroles" : "Chercher toutes les paroles",
                "Trier les titres",
                "Nouvelle playlist",
                "Actualiser la bibliothèque",
                "Chercher les pochettes manquantes",
                "Nettoyer les titres",
                "Trouver les doublons"}, new Ui.Pick() {
            public void at(int i) {
                if (i == 0) {
                    if (fetching) fetching = false; else fetchAll();
                } else if (i == 1) {
                    Ui.choose(MainActivity.this, "Trier par", SORTS, new Ui.Pick() {
                        public void at(int n) { Store.put("sort", n); tab = 0; open = null; show(); }
                    });
                } else if (i == 2) {
                    Ui.ask(MainActivity.this, "Nom de la playlist", "", false, new Ui.Text() {
                        public void done(String n) {
                            if (n.length() == 0 || Store.playlists().contains(n)) return;
                            Store.savePlaylist(n, new ArrayList<Long>());
                            tab = 1; open = null; show();
                        }
                    });
                } else if (i == 3) {
                    Ui.forget();
                    open = null;
                    reload();
                }
                else if (i == 4) fetchCovers();
                else if (i == 5) cleanTitles();
                else if (i == 6) findDuplicates();
            }
        });
    }

    private void fetchAll() {
        final List<Song> todo = new ArrayList<Song>();
        for (Song s : Library.songs) if (!Lyrics.has(this, s.id)) todo.add(s);
        if (busy()) return;
        if (todo.isEmpty()) { toast("Toutes vos chansons ont déjà des paroles"); return; }
        fetching = true;
        status.setVisibility(View.VISIBLE);
        status.setText("Recherche des paroles…");
        new Thread(new Runnable() {
            public void run() {
                int found = 0, done = 0, failures = 0;
                for (Song s : todo) {
                    if (!fetching || isDestroyed()) break;
                    try {
                        String t = Lyrics.search(s);
                        // Never overwrite words typed in meanwhile.
                        if (t != null && !Lyrics.has(MainActivity.this, s.id)) {
                            Lyrics.save(MainActivity.this, s.id, t);
                            found++;
                        }
                        failures = 0;
                    } catch (Exception e) {
                        if (++failures >= 5) break;
                    }
                    done++;
                    progress("Paroles : " + done + "/" + todo.size() + " cherchées, " + found + " trouvées (gardez l'appli ouverte)");
                    try { Thread.sleep(300); } catch (InterruptedException ignored) { }
                }
                progress((failures >= 5 ? "Recherche arrêtée (problème de connexion). " : "Recherche terminée. ")
                        + found + " paroles ajoutées.");
                fetching = false;
            }
        }).start();
    }

    private void progress(final String s) {
        h.post(new Runnable() { public void run() { status.setText(s); } });
    }

    // ---- selection ----------------------------------------------------------

    /** Plays what is shown (a playlist, an artist, an album…), in order or shuffled. */
    private void playAll(boolean random) {
        if (visible.isEmpty()) { toast("Aucune chanson ici"); return; }
        Store.put("shuffle", random);
        PlayerService.play(this, visible, random ? (int) (Math.random() * visible.size()) : 0);
    }

    private void startSelection(Song first) {
        picking = true;
        picked.clear();
        if (first != null) picked.add(first.id);
        if (tab == 1 && open == null || tab > 1 && open == null) tab = 0;
        selection.setVisibility(View.VISIBLE);
        show();
        marked();
    }

    private void marked() {
        if (picked.isEmpty()) { endSelection(); return; }   // nothing left ticked: back to normal
        count.setText(picked.size() + " sélectionné(s)");
        adapter.notifyDataSetChanged();
    }

    private void endSelection() {
        picking = false;
        picked.clear();
        selection.setVisibility(View.GONE);
        show();
    }

    private void selectionAction(int n) {
        if (n == 0) {
            for (Song s : visible) picked.add(s.id);
            marked();
            return;
        }
        if (n == 5) { endSelection(); return; }
        final List<Song> songs = Library.fromIds(new ArrayList<Long>(picked));
        if (songs.isEmpty()) { toast("Cochez au moins un titre"); return; }
        if (n == 1) {
            final List<String> names = Store.playlists();
            List<String> items = new ArrayList<String>(names);
            items.add("+ Nouvelle playlist");
            Ui.choose(this, "Ajouter à…", items.toArray(new String[0]), new Ui.Pick() {
                public void at(int i) {
                    if (i < names.size()) addAll(names.get(i), songs);
                    else Ui.ask(MainActivity.this, "Nom de la playlist", "", false, new Ui.Text() {
                        public void done(String name) { if (name.length() > 0) addAll(name, songs); }
                    });
                }
            });
        } else if (n == 2) {
            confirmDelete(songs);
        } else if (n == 3) {
            PlayerService p = PlayerService.get();
            if (p != null) for (Song s : songs) p.addToQueue(s.id);
            toast(songs.size() + " titres ajoutés à la file");
            endSelection();
        } else Tools.share(this, songs);
    }

    private void confirmDelete(final List<Song> songs) {
        String what = songs.size() == 1 ? "« " + songs.get(0).title + " »" : songs.size() + " chansons";
        new AlertDialog.Builder(this)
                .setTitle("Supprimer ?")
                .setMessage(what + " seront supprimées définitivement du téléphone.")
                .setPositiveButton("Supprimer", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { delete(songs); }
                })
                .setNegativeButton("Annuler", null).show();
    }

    private void addAll(String name, List<Song> songs) {
        List<Long> ids = Store.playlist(name);
        for (Song s : songs) if (!ids.contains(s.id)) ids.add(s.id);
        Store.savePlaylist(name, ids);
        toast(songs.size() + " titres dans " + name);
        open = null;
        endSelection();
    }

    // ---- library tools --------------------------------------------------------

    private boolean busy() {
        if (!working) return false;
        toast("Une autre opération est en cours");
        return true;
    }

    private volatile boolean working;

    private void fetchCovers() {
        if (busy() || fetching) return;
        working = true;
        status.setVisibility(View.VISIBLE);
        final List<Song> all = new ArrayList<Song>(Library.songs);
        new Thread(new Runnable() {
            public void run() {
                int found = 0, done = 0, failures = 0;
                for (Song s : all) {
                    if (isDestroyed() || failures >= 5) break;
                    done++;
                    if (Ui.art(MainActivity.this, s, 128) != null) continue;
                    progress("Pochettes : " + done + "/" + all.size() + ", " + found + " ajoutées (gardez l'appli ouverte)");
                    try {
                        if (Tools.fetchCover(MainActivity.this, s)) found++;
                        failures = 0;
                    } catch (Exception e) {
                        failures++;
                    }
                    // The catalogue limits how often it can be asked.
                    try { Thread.sleep(3100); } catch (InterruptedException ignored) { }
                }
                progress((failures >= 5 ? "Pochettes : arrêt (connexion ou limite). " : "Pochettes : terminé. ") + found + " ajoutées.");
                working = false;
                h.post(new Runnable() { public void run() { Ui.forget(); shown = -1; adapter.notifyDataSetChanged(); } });
            }
        }).start();
    }

    private interface Chosen { void these(List<Integer> indexes); }

    private void tick(String title, String[] items, boolean all, String ok, final Chosen then) {
        final boolean[] on = new boolean[items.length];
        java.util.Arrays.fill(on, all);
        new AlertDialog.Builder(this).setTitle(title)
                .setMultiChoiceItems(items, on, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int i, boolean checked) { on[i] = checked; }
                })
                .setPositiveButton(ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        List<Integer> out = new ArrayList<Integer>();
                        for (int i = 0; i < on.length; i++) if (on[i]) out.add(i);
                        then.these(out);
                    }
                })
                .setNegativeButton("Annuler", null).show();
    }

    private void cleanTitles() {
        final List<Song> changes = new ArrayList<Song>();
        List<String> shownItems = new ArrayList<String>();
        for (Song s : Library.songs) {
            String t = Clean.title(s.title);
            if (!t.equals(s.title)) {
                changes.add(s);
                shownItems.add(s.title + "\n→ " + t);
            }
        }
        if (changes.isEmpty()) { toast("Aucun titre à nettoyer"); return; }
        tick(changes.size() + " titres à nettoyer", shownItems.toArray(new String[0]), true, "Nettoyer", new Chosen() {
            public void these(List<Integer> picks) {
                for (int i : picks) Store.setTitle(changes.get(i).id, Clean.title(changes.get(i).title));
                open = null;
                reload();
                toast(picks.size() + " titres nettoyés");
            }
        });
    }

    /** The copy to keep: one with a known length, no "(1)" or "copy" in its name, then the biggest file. */
    private static int keeper(List<Song> group) {
        int best = 0, bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < group.size(); i++) {
            Song s = group.get(i);
            String p = s.path == null ? "" : s.path;
            String name = p.substring(p.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            int score = name.length() + (name.matches(".*\\(\\d+\\).*|.*cop(y|ie).*") ? 1000 : 0)
                    + (s.duration <= 0 ? 5000 : 0);
            if (score < bestScore || score == bestScore && s.size > group.get(best).size) { bestScore = score; best = i; }
        }
        return best;
    }

    private void findDuplicates() {
        final List<List<Song>> groups = Tools.duplicates(Library.songs);
        if (groups.isEmpty()) { toast("Aucun doublon trouvé"); return; }
        final List<Song> flat = new ArrayList<Song>();
        List<String> items = new ArrayList<String>();
        List<Boolean> ticks = new ArrayList<Boolean>();
        int g = 0;
        for (List<Song> l : groups) {
            g++;
            int keep = keeper(l);
            for (int i = 0; i < l.size(); i++) {
                Song s = l.get(i);
                flat.add(s);
                items.add("[" + g + "] " + s.title + (i == keep ? "   (gardée)" : "") + "\n" + s.folder() + "  •  "
                        + (s.duration <= 0 ? "durée inconnue" : Ui.time(s.duration)) + "  •  "
                        + android.text.format.Formatter.formatShortFileSize(this, s.size));
                ticks.add(i != keep);
            }
        }
        final boolean[] on = new boolean[flat.size()];
        for (int i = 0; i < on.length; i++) on[i] = ticks.get(i);
        new AlertDialog.Builder(this).setTitle(groups.size() + " doublons : les copies cochées seront supprimées")
                .setMultiChoiceItems(items.toArray(new String[0]), on, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int i, boolean checked) { on[i] = checked; }
                })
                .setPositiveButton("Supprimer", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        final List<Song> gone = new ArrayList<Song>();
                        for (int i = 0; i < on.length; i++) if (on[i]) gone.add(flat.get(i));
                        if (gone.isEmpty()) return;
                        for (List<Song> l : groups) if (gone.containsAll(l)) {
                            toast("Gardez au moins une copie de « " + l.get(0).title + " »");
                            return;
                        }
                        confirmDelete(gone);
                    }
                })
                .setNegativeButton("Annuler", null).show();
    }

    private void delete(final List<Song> gone) {
        List<Uri> uris = new ArrayList<Uri>();
        for (Song x : gone) uris.add(x.uri());
        deleteFiles(uris, new Runnable() {
            public void run() {
                List<Long> ids = new ArrayList<Long>();
                for (Song x : gone) ids.add(x.id);
                if (PlayerService.get() != null) PlayerService.get().forget(ids);
                open = null;
                if (picking) endSelection();
                reload();
                toast(gone.size() == 1 ? "Chanson supprimée" : gone.size() + " chansons supprimées");
            }
        });
    }

    // ---- mini player ------------------------------------------------------

    private final Runnable refresh = new Runnable() {
        public void run() {
            PlayerService p = PlayerService.get();
            Song s = p == null ? null : p.current();
            mini.setVisibility(s == null ? View.GONE : View.VISIBLE);
            if (s != null) {
                miniPlay.setImageResource(p.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
                if (s.id != shown) {
                    shown = s.id;
                    miniTitle.setText(s.title);
                    miniArtist.setText(s.artist);
                    picture(miniArt, Ui.art(MainActivity.this, s, 128));
                    adapter.notifyDataSetChanged();
                }
            }
            h.postDelayed(this, 400);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        shown = -1;
        if (!Library.songs.isEmpty()) { PlayerService.ensure(this); show(); Fetcher.all(this); }
        h.post(refresh);
    }

    @Override protected void onPause() {
        h.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        fetching = false;
        art.shutdownNow();
        super.onDestroy();
    }
}
