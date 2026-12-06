package com.roland.musique;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.Toast;
import java.util.Collection;
import java.util.List;

/** Asks Android for the right to change or delete audio files. */
public class Base extends Activity {
    private static final int ACCESS = 90;
    private Runnable pending;

    protected void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    /**
     * Runs then() once access is granted. On Android 11+ a delete request is carried out by the
     * system itself, so then() only has to refresh.
     */
    protected void withAccess(List<Uri> files, boolean delete, Runnable then) {
        pending = then;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                PendingIntent p = (PendingIntent) MediaStore.class.getMethod(
                        delete ? "createDeleteRequest" : "createWriteRequest", ContentResolver.class, Collection.class)
                        .invoke(null, getContentResolver(), files);
                startIntentSenderForResult(p.getIntentSender(), ACCESS, null, 0, 0, 0);
            } catch (Exception e) {
                toast("Android a refusé la demande");
            }
        } else if (Build.VERSION.SDK_INT == 29) {
            toast("Cette fonction n'est pas disponible sur Android 10");
        } else if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, ACCESS);
        } else then.run();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        if (code == ACCESS && pending != null && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) pending.run();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code == ACCESS && result == RESULT_OK && pending != null) pending.run();
    }
}
