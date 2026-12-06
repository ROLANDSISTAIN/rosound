package com.roland.musique;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Very large buttons, screen kept on. */
public class CarActivity extends Activity {
    private final Handler h = new Handler();
    private TextView title, artist;
    private ImageButton play;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.init(this);
        PlayerService.ensure(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout l = Ui.box(this, true);
        l.setBackgroundColor(Ui.BG);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        title = Ui.text(this, "", 32, Ui.TEXT);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(3);
        artist = Ui.text(this, "", 22, Ui.SOFT);
        artist.setGravity(Gravity.CENTER);
        l.addView(title);
        l.addView(artist);
        play = Ui.button(this, R.drawable.ic_play, 190, "Lecture ou pause", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().toggle(); }
        });
        play.setBackground(Ui.round(this, Ui.PANEL, 95));
        int pad = Ui.dp(this, 36);
        play.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) play.getLayoutParams();
        p.setMargins(0, Ui.dp(this, 30), 0, Ui.dp(this, 30));
        l.addView(play);
        LinearLayout r = Ui.box(this, false);
        r.setGravity(Gravity.CENTER);
        r.addView(Ui.button(this, R.drawable.ic_prev, 150, "Précédent", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().previous(); }
        }));
        r.addView(Ui.button(this, R.drawable.ic_next, 150, "Suivant", new View.OnClickListener() {
            public void onClick(View v) { if (PlayerService.get() != null) PlayerService.get().next(true); }
        }));
        l.addView(r);
        TextView quit = Ui.chip(this, "Quitter le mode voiture", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        quit.setTextSize(18);
        l.addView(quit);
        setContentView(l);
    }

    private final Runnable refresh = new Runnable() {
        public void run() {
            PlayerService p = PlayerService.get();
            Song s = p == null ? null : p.current();
            if (s != null) {
                title.setText(s.title);
                artist.setText(s.artist);
                play.setImageResource(p.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
            }
            h.postDelayed(this, 400);
        }
    };

    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { h.removeCallbacks(refresh); super.onPause(); }
}
