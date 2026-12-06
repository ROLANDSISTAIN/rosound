package com.roland.musique;

import java.io.ByteArrayOutputStream;

/** Cuts an MP3 on frame boundaries, without re-encoding. */
public class Mp3Cut {
    private static final int[] V1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0};
    private static final int[] V2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0};
    private static final int[] RATE = {44100, 48000, 32000, 0};

    public static byte[] cut(byte[] f, long fromMs, long toMs) {
        int p = 0;
        if (f.length > 10 && f[0] == 'I' && f[1] == 'D' && f[2] == '3')
            p = 10 + ((f[6] & 0x7F) << 21 | (f[7] & 0x7F) << 14 | (f[8] & 0x7F) << 7 | (f[9] & 0x7F));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        double ms = 0;
        boolean first = true;
        while (p >= 0 && p + 4 <= f.length && ms < toMs) {
            int b1 = f[p + 1] & 0xFF, b2 = f[p + 2] & 0xFF;
            int ver = b1 >> 3 & 3, layer = b1 >> 1 & 3;
            if ((f[p] & 0xFF) != 0xFF || (b1 & 0xE0) != 0xE0 || ver == 1 || layer != 1) { p++; continue; }
            int kbps = (ver == 3 ? V1 : V2)[b2 >> 4];
            int rate = RATE[b2 >> 2 & 3] >> (ver == 3 ? 0 : ver == 2 ? 1 : 2);
            if (kbps == 0 || rate == 0) { p++; continue; }
            int samples = ver == 3 ? 1152 : 576;
            int len = samples / 8 * kbps * 1000 / rate + (b2 >> 1 & 1);
            if (p + len > f.length) break;
            boolean header = first && isInfo(f, p, len);
            first = false;
            if (!header) {
                if (ms >= fromMs) out.write(f, p, len);
                ms += samples * 1000.0 / rate;
            }
            p += len;
        }
        return out.toByteArray();
    }

    /** The Xing/Info frame states the length of the whole song, so it must not be copied. */
    private static boolean isInfo(byte[] f, int p, int len) {
        for (int i = p + 4; i < p + Math.min(len, 48) - 3; i++)
            if ((f[i] == 'X' && f[i + 1] == 'i' && f[i + 2] == 'n' && f[i + 3] == 'g')
                    || (f[i] == 'I' && f[i + 1] == 'n' && f[i + 2] == 'f' && f[i + 3] == 'o')) return true;
        return false;
    }
}
