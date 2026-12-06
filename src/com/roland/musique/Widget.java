package com.roland.musique;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class Widget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        PlayerService s = PlayerService.get();
        update(c, s == null ? null : s.current(), s != null && s.isPlaying());
    }

    static void update(Context c, Song song, boolean playing) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.w_title, song == null ? "RoSound" : song.title);
        v.setTextViewText(R.id.w_artist, song == null ? "Touchez pour ouvrir" : song.artist);
        v.setImageViewResource(R.id.w_play, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        PendingIntent open = PendingIntent.getActivity(c, 10, new Intent(c, MainActivity.class), 0x04000000);
        v.setOnClickPendingIntent(R.id.w_root, open);
        // When the player is not running, the buttons open the app: Android blocks background starts.
        boolean alive = PlayerService.get() != null;
        v.setOnClickPendingIntent(R.id.w_prev, alive ? send(c, PlayerService.PREV, 11) : open);
        v.setOnClickPendingIntent(R.id.w_play, alive ? send(c, PlayerService.TOGGLE, 12) : open);
        v.setOnClickPendingIntent(R.id.w_next, alive ? send(c, PlayerService.NEXT, 13) : open);
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, Widget.class), v);
    }

    private static PendingIntent send(Context c, String action, int code) {
        return PendingIntent.getService(c, code, new Intent(c, PlayerService.class).setAction(action), 0x04000000);
    }
}
