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
}
