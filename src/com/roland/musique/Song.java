package com.roland.musique;

import android.content.ContentUris;
import android.net.Uri;
import android.provider.MediaStore;

public class Song {
    public long id, albumId, duration, added, size;
    public String title, artist, album, path;
    public Uri uri() { return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id); }
    public String folder() {
        if (path == null) return "?";
        int a = path.lastIndexOf('/');
        if (a <= 0) return "?";
        return path.substring(path.lastIndexOf('/', a - 1) + 1, a);
    }
}
