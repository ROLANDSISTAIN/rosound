package com.roland.musique;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** A vinyl record with the cover in its middle label. The view itself is what spins. */
public class Disc extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap cover;
    private BitmapShader shader;

    public interface Scrub { void start(); void turn(float degrees); void end(); }
    private Scrub scrub;
    private boolean down;
    private float last;

    public Disc(Context c) { super(c); }

    public void scrub(Scrub s) { scrub = s; }

    private float angle(MotionEvent e) {
        float r = getWidth() / 2f;
        // The view itself is rotated, so add its rotation to get the angle on the screen.
        return (float) Math.toDegrees(Math.atan2(e.getY() - r, e.getX() - r)) + getRotation();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            float r = getWidth() / 2f, dx = e.getX() - r, dy = e.getY() - r;
            if (scrub == null || dx * dx + dy * dy > r * r) return false;   // outside the record: let the page slide
            down = true;
            last = angle(e);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            scrub.start();
            return true;
        }
        if (!down) return false;
        if (a == MotionEvent.ACTION_MOVE) {
            float now = angle(e), d = now - last;
            while (d > 180) d -= 360;
            while (d < -180) d += 360;
            last = now;
            scrub.turn(d);
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            down = false;
            scrub.end();
        }
        return true;
    }

    public void setCover(Bitmap b) {
        cover = b;
        shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int s = Math.round(0.78f * Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h)));
        setMeasuredDimension(s, s);
    }

    @Override protected void onDraw(Canvas c) {
        float r = getWidth() / 2f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xFF1B0A26);
        c.drawCircle(r, r, r, p);
        // fine grooves
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, r / 160f));
        p.setColor(0xFF2E1740);
        for (float g = 0.66f; g < 0.97f; g += 0.045f) c.drawCircle(r, r, r * g, p);
        // golden edge
        p.setStrokeWidth(Math.max(2f, r / 60f));
        p.setColor(Ui.ACCENT);
        c.drawCircle(r, r, r * 0.985f, p);

        float lab = r * 0.62f;
        p.setStyle(Paint.Style.FILL);
        if (shader != null) {
            Matrix m = new Matrix();
            float k = Math.max(2 * lab / cover.getWidth(), 2 * lab / cover.getHeight());
            m.postScale(k, k);
            m.postTranslate(r - cover.getWidth() * k / 2f, r - cover.getHeight() * k / 2f);
            shader.setLocalMatrix(m);
            p.setShader(shader);
            c.drawCircle(r, r, lab, p);
            p.setShader(null);
        } else {
            p.setColor(Ui.PANEL);
            c.drawCircle(r, r, lab, p);
            p.setColor(Ui.ACCENT);
            // simple note: head and stem
            c.drawCircle(r - lab * 0.15f, r + lab * 0.25f, lab * 0.18f, p);
            c.drawRect(r - lab * 0.0f, r - lab * 0.4f, r + lab * 0.07f, r + lab * 0.25f, p);
            c.drawRect(r, r - lab * 0.4f, r + lab * 0.3f, r - lab * 0.27f, p);
        }
        // centre hole
        p.setColor(0xFF1B0A26);
        c.drawCircle(r, r, r * 0.075f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, r / 70f));
        p.setColor(Ui.ACCENT);
        c.drawCircle(r, r, r * 0.075f, p);
    }
}
