package com.roland.musique;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One signature colour (plum) with a gold accent, plus small view helpers. */
public class Ui {
    public static final int BG = 0xFF4C1D63, PANEL = 0xFF5C2976, ACCENT = 0xFFFFC857, TEXT = 0xFFFFFFFF, SOFT = 0xFFD9C4E5;

    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static TextView line(Context c, String s, int sp, int color) {
        TextView t = text(c, s, sp, color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static TextView chip(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 13, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        t.setBackground(round(c, PANEL, 20));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
        t.setLayoutParams(p);
        return t;
    }

    static GradientDrawable round(Context c, int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    static LinearLayout box(Context c, boolean vertical) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        return l;
    }

    static ImageButton button(Context c, int icon, int size, String label, View.OnClickListener l) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(icon);
        b.setBackgroundColor(0);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
        b.setContentDescription(label);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        b.setOnClickListener(l);
        return b;
    }

    static String time(long ms) {
        long s = ms / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final java.util.Set<String> none = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    static Bitmap cached(long id, int size) { return cache.get(id + ":" + size); }

    static void forget() { cache.evictAll(); none.clear(); }

    /** Cover chosen by the user, else the picture embedded in the file; null if neither. */
    static Bitmap art(Context c, Song s, int size) {
        String key = s.id + ":" + size;
        Bitmap b = cache.get(key);
        if (b != null || none.contains(key)) return b;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            byte[] raw = null;
            String own = Store.cover(s.id);
            if (own == null) {
                r.setDataSource(c, s.uri());
                raw = r.getEmbeddedPicture();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            if (own != null) BitmapFactory.decodeFile(own, o);
            else if (raw != null) BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= size) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            if (own != null) b = BitmapFactory.decodeFile(own, o);
            else if (raw != null) b = BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        } catch (Throwable ignored) {
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
        if (b != null) cache.put(key, b); else none.add(key);
        return b;
    }

    interface Text { void done(String value); }

    static void ask(Context c, String title, String initial, boolean multi, final Text then) {
        final EditText e = new EditText(c);
        e.setText(initial);
        e.setTextColor(TEXT);
        if (multi) { e.setMinLines(6); e.setMaxLines(12); e.setGravity(Gravity.TOP); }
        else e.setSingleLine(true);
        new AlertDialog.Builder(c).setTitle(title).setView(e)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { then.done(e.getText().toString().trim()); }
                })
                .setNegativeButton("Annuler", null).show();
    }

    interface Pick { void at(int i); }

    /** A panel that rises from the bottom of the screen. */
    static void choose(Context c, String title, String[] items, final Pick then) {
        final android.app.Dialog d = new android.app.Dialog(c);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = box(c, true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        float r = dp(c, 22);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(0, dp(c, 10), 0, dp(c, 10));
        View grip = new View(c);
        grip.setBackground(round(c, 0x66FFFFFF, 3));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 5));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(grip, gp);
        TextView t = line(c, title, 14, ACCENT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(c, 22), dp(c, 12), dp(c, 22), dp(c, 6));
        box.addView(t);
        final int max = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.6f);
        android.widget.ScrollView sv = new android.widget.ScrollView(c) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        LinearLayout list = box(c, true);
        for (int i = 0; i < items.length; i++) {
            final int n = i;
            boolean danger = items[i].startsWith("Supprimer");
            TextView row = text(c, items[i], 16, danger ? 0xFFFF8A80 : TEXT);
            row.setPadding(dp(c, 22), dp(c, 14), dp(c, 22), dp(c, 14));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); then.at(n); }
            });
            list.addView(row);
        }
        sv.addView(list);
        box.addView(sv);
        d.setContentView(box);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setLayout(-1, -2);
        w.setGravity(Gravity.BOTTOM);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        d.show();
    }
}
