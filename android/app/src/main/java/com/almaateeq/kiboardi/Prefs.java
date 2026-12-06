package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.SharedPreferences;

/** إعدادات اللوحة المحفوظة على الهاتف. */
final class Prefs {
    static final String VIBRATE = "vibrate", SOUND = "sound", TASHKEEL = "tashkeel", LEARN = "learn",
            CLIPS = "clips", TALL = "tall", AUTO_NIGHT = "auto_night", LANG = "lang", INTRO = "intro";

    static SharedPreferences of(Context c) { return c.getSharedPreferences("kiboardi", Context.MODE_PRIVATE); }

    static boolean get(Context c, String key) {
        boolean def = !SOUND.equals(key) && !TALL.equals(key) && !AUTO_NIGHT.equals(key);
        return of(c).getBoolean(key, def);
    }

    static void set(Context c, String key, boolean v) { of(c).edit().putBoolean(key, v).apply(); }

    static boolean arabic(Context c) { return !"en".equals(of(c).getString(LANG, "ar")); }

    static void setArabic(Context c, boolean ar) { of(c).edit().putString(LANG, ar ? "ar" : "en").apply(); }

    private Prefs() {}
}
