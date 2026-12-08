package com.roland.musique;

import java.util.Locale;

/** Gentle title cleaning: removes download clutter, keeps (Remix), (feat. …), (Live)… */
public class Clean {
    private static final String JUNK = "(official|officiel|video|vidéo|audio|clip|lyrics?|paroles|visuali[sz]er|download|"
            + "\\bmp3\\b|\\bhd\\b|\\b4k\\b|\\b\\d{2,3}\\s?k(bps)?\\b|\\.(com|net|org|info|ng|tg|ci)\\b|www\\.)";
    private static final String SITE = "(?i)\\b(www\\.)?[a-z0-9-]*[a-z][a-z0-9-]*\\.(com|net|org|info|ng|tg|ci)(\\.[a-z]{2})?\\b";

    public static String title(String s) {
        String out = s.replaceAll("(?i)\\.(mp3|m4a|aac|wav|flac|ogg)$", "")
                .replaceAll("(?iu)\\s*[\\(\\[\\{][^\\)\\]\\}]*" + JUNK + "[^\\)\\]\\}]*[\\)\\]\\}]", "")
                .replaceAll("(?iu)\\s*[-–|]\\s*(official\\s+)?(music\\s+|lyrics?\\s+)?(video|audio|clip)(\\s+officiel)?\\s*$", "")
                .replaceAll(SITE, "")
                .replaceAll("[\\(\\[\\{]\\s*[\\)\\]\\}]", "");
        if (out.length() - out.replace("_", "").length() > out.length() - out.replace(" ", "").length()) out = out.replace('_', ' ');
        out = out.replaceAll("^\\s*\\d{1,3}\\s*(\\.|-)\\s+", "")
                .replaceAll("\\s+", " ")
                .replaceAll("^[\\s\\-–|_]+|[\\s\\-–|_]+$", "");
        return out.length() == 0 ? s : out;
    }

    static String key(String s) {
        return java.text.Normalizer.normalize(title(s), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
