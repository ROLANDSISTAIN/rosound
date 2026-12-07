package com.roland.musique;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** A to Z strip on the right edge: only the letters that exist, the current one lit. */
public class Index extends View {
    public static final String LETTERS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    public interface Listener { void touch(char letter); void release(); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private String present = "";
    private char current;
    private boolean touching;

    public Index(Context c) {
        super(c);
        p.setTextAlign(Paint.Align.CENTER);
    }

    public void listener(Listener l) { listener = l; }

    public void letters(String s) {
        present = s;
        invalidate();
    }

    public void current(char c) {
        if (touching || c == current) return;
        current = c;
        invalidate();
    }

    private float step() {
        float max = 25 * getResources().getDisplayMetrics().density;
        return present.length() == 0 ? max : Math.min(max, getHeight() / (float) present.length());
    }

    @Override protected void onDraw(Canvas c) {
        int n = present.length();
        if (n == 0) return;
        float step = step(), top = (getHeight() - step * n) / 2f;
        float sp = getResources().getDisplayMetrics().scaledDensity;
        for (int i = 0; i < n; i++) {
            boolean on = present.charAt(i) == current;
            p.setColor(on ? Ui.ACCENT : Ui.TEXT);
            p.setFakeBoldText(on);
            p.setTextSize(Math.min(step * 0.78f, (on ? 15 : 13) * sp));
            float off = (p.descent() + p.ascent()) / 2f;
            c.drawText(String.valueOf(present.charAt(i)), getWidth() / 2f, top + step * i + step / 2f - off, p);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked(), n = present.length();
        if (n == 0) return false;
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float step = step(), top = (getHeight() - step * n) / 2f;
            int i = Math.max(0, Math.min(n - 1, (int) ((e.getY() - top) / step)));
            touching = true;
            current = present.charAt(i);
            invalidate();
            if (listener != null) listener.touch(current);
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            touching = false;
            invalidate();
            if (listener != null) listener.release();
            return true;
        }
        return false;
    }
}
