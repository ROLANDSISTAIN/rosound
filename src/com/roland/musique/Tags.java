package com.roland.musique;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Writes lyrics into an MP3 (ID3v2 USLT frame). Refuses anything it cannot rewrite safely. */
public class Tags {
    public static byte[] withLyrics(byte[] file, String lyrics) throws IOException {
        if (file.length < 128) throw new IOException("fichier trop court");
        int version = 3, audio = 0;
        ByteArrayOutputStream frames = new ByteArrayOutputStream();
        if (file[0] == 'I' && file[1] == 'D' && file[2] == '3') {
            version = file[3];
            if (version != 3 && version != 4) throw new IOException("ancienne étiquette ID3");
            if (file[5] != 0) throw new IOException("étiquette ID3 particulière");
            int end = 10 + safe(file, 6);
            if (end > file.length) throw new IOException("étiquette abîmée");
            audio = end;
            int p = 10;
            while (p + 10 <= end && file[p] != 0) {
                int size = version == 4 ? safe(file, p + 4) : plain(file, p + 4);
                if (size < 0 || size > end - p - 10) throw new IOException("étiquette abîmée");
                boolean old = file[p] == 'U' && file[p + 1] == 'S' && file[p + 2] == 'L' && file[p + 3] == 'T';
                if (!old) frames.write(file, p, 10 + size);
                p += 10 + size;
            }
        }
        // Only touch real MP3 data: after the tag (and any padding) an MPEG frame sync must appear.
        int s = audio;
        while (s < file.length - 1 && file[s] == 0 && s - audio < 65536) s++;
        if (s >= file.length - 1 || (file[s] & 0xFF) != 0xFF || (file[s + 1] & 0xE0) != 0xE0
                || (file[s + 1] & 0x06) != 0x02) throw new IOException("ce n'est pas un vrai MP3");

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String enc = version == 4 ? "UTF-8" : "UTF-16";
        body.write(version == 4 ? 3 : 1);
        body.write("und".getBytes("US-ASCII"));
        body.write("".getBytes("UTF-8"));
        if (version == 4) body.write(0);
        else body.write(new byte[]{(byte) 0xFF, (byte) 0xFE, 0, 0});
        body.write(lyrics.getBytes(enc));

        frames.write("USLT".getBytes("US-ASCII"));
        frames.write(size(body.size(), version == 4));
        frames.write(0);
        frames.write(0);
        body.writeTo(frames);

        ByteArrayOutputStream out = new ByteArrayOutputStream(file.length + body.size() + 64);
        out.write(new byte[]{'I', 'D', '3', (byte) version, 0, 0});
        out.write(size(frames.size(), true));
        frames.writeTo(out);
        out.write(file, audio, file.length - audio);
        return out.toByteArray();
    }

    private static int safe(byte[] b, int p) {
        return (b[p] & 0x7F) << 21 | (b[p + 1] & 0x7F) << 14 | (b[p + 2] & 0x7F) << 7 | (b[p + 3] & 0x7F);
    }
    private static int plain(byte[] b, int p) {
        return (b[p] & 0xFF) << 24 | (b[p + 1] & 0xFF) << 16 | (b[p + 2] & 0xFF) << 8 | (b[p + 3] & 0xFF);
    }
    private static byte[] size(int n, boolean syncsafe) {
        int k = syncsafe ? 7 : 8, m = syncsafe ? 0x7F : 0xFF;
        return new byte[]{(byte) (n >> 3 * k & m), (byte) (n >> 2 * k & m), (byte) (n >> k & m), (byte) (n & m)};
    }
}
