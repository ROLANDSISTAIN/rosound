package com.roland.musique;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The black arm of the turntable: lowered onto the record while playing, lifted away when paused. */
public class Tonearm extends View {
    private static final float REST = -55f;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean on;
    private float cx, cy, r, px, py, tx, ty;

    public Tonearm(Context c) {
        super(c);
        p.setStrokeCap(Paint.Cap.ROUND);
        setRotation(REST);
    }

    public void set(boolean playing) {
        if (playing == on) return;
        on = playing;
        animate().rotation(on ? 0f : REST).setDuration(500).start();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        cx = w / 2f;
        cy = h / 2f;
        r = 0.78f * Math.min(w, h) / 2f;          // same size as the record
        px = cx + r;
        py = cy - 1.05f * r;
        tx = cx + 0.5f * r;
        ty = cy - 0.65f * r;
        setPivotX(px);
        setPivotY(py);
        if (!on) setRotation(REST);
    }

    private void bar(Canvas c, float x1, float y1, float x2, float y2, float width) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width + 4);
        p.setColor(0xFF7A55A0);
        c.drawLine(x1, y1, x2, y2, p);
        p.setStrokeWidth(width);
        p.setColor(0xFF0B0B0B);
        c.drawLine(x1, y1, x2, y2, p);
    }

    @Override protected void onDraw(Canvas c) {
        float dx = tx - px, dy = ty - py, l = (float) Math.sqrt(dx * dx + dy * dy);
        float ux = dx / l, uy = dy / l;
        bar(c, px, py, px - ux * 0.28f * r, py - uy * 0.28f * r, 0.11f * r);   // counterweight
        bar(c, px, py, tx, ty, 0.045f * r);                                      // arm
        bar(c, tx - ux * 0.02f * r, ty - uy * 0.02f * r, tx + ux * 0.1f * r, ty + uy * 0.1f * r, 0.085f * r); // head
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0B0B0B);
        c.drawCircle(px, py, 0.13f * r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(0xFF7A55A0);
        c.drawCircle(px, py, 0.13f * r, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.ACCENT);
        c.drawCircle(px, py, 0.04f * r, p);
    }
}
