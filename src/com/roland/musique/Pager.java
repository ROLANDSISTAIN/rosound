package com.roland.musique;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Two pages that follow the finger, then settle with a short animation. */
public class Pager extends FrameLayout {
    public interface Listener { void onPage(int page); }

    private View first, second;
    private int page;
    private Listener listener;
    private float downX, downY, startPos;
    private boolean dragging;
    private VelocityTracker tracker;
    private ValueAnimator anim;
    private final int slop;

    public Pager(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    public void pages(View a, View b) {
        first = a;
        second = b;
        addView(a, new LayoutParams(-1, -1));
        addView(b, new LayoutParams(-1, -1));
    }

    public void listener(Listener l) { listener = l; }
    public int page() { return page; }

    private void place(float pos) {
        first.setTranslationX(pos);
        second.setTranslationX(pos + getWidth());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!dragging && (anim == null || !anim.isRunning())) place(page == 0 ? 0 : -getWidth());
    }

    public void show(int n) { go(n); }

    private void go(final int n) {
        if (anim != null) anim.cancel();
        final boolean[] stopped = {false};
        anim = ValueAnimator.ofFloat(first.getTranslationX(), n == 0 ? 0 : -getWidth());
        anim.setDuration(260);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) { place((Float) a.getAnimatedValue()); }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(Animator a) { stopped[0] = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (stopped[0]) return;
                page = n;
                if (listener != null) listener.onPage(n);
            }
        });
        anim.start();
    }

    private void track(MotionEvent e) {
        if (tracker == null) tracker = VelocityTracker.obtain();
        tracker.addMovement(e);
    }

    private boolean horizontal(MotionEvent e) {
        float dx = e.getX() - downX, dy = e.getY() - downY;
        return Math.abs(dx) > slop && Math.abs(dx) > 1.5f * Math.abs(dy);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragging = false;
            if (anim != null) anim.cancel();
            startPos = first.getTranslationX();
            if (tracker != null) tracker.recycle();
            tracker = null;
            track(e);
        } else if (a == MotionEvent.ACTION_MOVE) {
            track(e);
            if (horizontal(e)) { dragging = true; return true; }
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            startPos = first.getTranslationX();
            if (tracker != null) tracker.recycle();
            tracker = null;
            track(e);
            return true;
        }
        track(e);
        if (a == MotionEvent.ACTION_MOVE) {
            if (!dragging && horizontal(e)) {
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (dragging) place(Math.max(-getWidth(), Math.min(0, startPos + e.getX() - downX)));
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (dragging) {
                tracker.computeCurrentVelocity(1000);
                float vx = tracker.getXVelocity();
                int n = first.getTranslationX() < -getWidth() / 2f ? 1 : 0;
                if (vx < -900) n = 1; else if (vx > 900) n = 0;
                dragging = false;
                go(n);
            }
            if (tracker != null) tracker.recycle();
            tracker = null;
        }
        return true;
    }
}
