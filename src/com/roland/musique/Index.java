package com.roland.musique;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Thin A to Z strip on the right edge; slide a finger along it to jump in the list. */
public class Index extends View {
    public static final String LETTERS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    public interface Listener { void touch(char letter); void release(); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;

    public Index(Context c) {
        super(c);
        p.setColor(Ui.SOFT);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
    }

    public void listener(Listener l) { listener = l; }

    @Override protected void onDraw(Canvas c) {
        float h = getHeight() / (float) LETTERS.length();
        p.setTextSize(Math.min(h * 0.78f, 11 * getResources().getDisplayMetrics().scaledDensity));
        float off = (p.descent() + p.ascent()) / 2f;
        for (int i = 0; i < LETTERS.length(); i++)
            c.drawText(String.valueOf(LETTERS.charAt(i)), getWidth() / 2f, h * i + h / 2f - off, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            int i = (int) (e.getY() / (getHeight() / (float) LETTERS.length()));
            i = Math.max(0, Math.min(LETTERS.length() - 1, i));
            if (listener != null) listener.touch(LETTERS.charAt(i));
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (listener != null) listener.release();
            return true;
        }
        return false;
    }
}
