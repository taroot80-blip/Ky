package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.SharedPreferences;

/** إعدادات اللوحة المحفوظة على الهاتف. */
final class Prefs {
    static final String VIBRATE = "vibrate", SOUND = "sound", TASHKEEL = "tashkeel", LEARN = "learn",
            CLIPS = "clips", TALL = "tall", AUTO_NIGHT = "auto_night", LANG = "lang", INTRO = "intro",
            AUTOFIX = "autofix", GLIDE = "glide", OUTSIDE = "outside", FAST_VOICE = "fast_voice";

    static SharedPreferences of(Context c) { return c.getSharedPreferences("kiboardi", Context.MODE_PRIVATE); }

    static boolean get(Context c, String key) {
        boolean def = !SOUND.equals(key) && !TALL.equals(key) && !AUTO_NIGHT.equals(key) && !FAST_VOICE.equals(key);
        return of(c).getBoolean(key, def);
    }

    static void set(Context c, String key, boolean v) { of(c).edit().putBoolean(key, v).apply(); }

    static boolean arabic(Context c) { return !"en".equals(of(c).getString(LANG, "ar")); }

    static void setArabic(Context c, boolean ar) { of(c).edit().putString(LANG, ar ? "ar" : "en").apply(); }

    /** الترتيب الافتراضي الجديد (3.4.0): يُطبَّق مرة واحدة على من كان على الافتراضي القديم. */
    static void migrate(Context c) {
        SharedPreferences p = of(c);
        if (p.getBoolean("mig340", false)) return;
        SharedPreferences.Editor e = p.edit().putBoolean("mig340", true);
        if ("iphone".equals(p.getString("layout_ar", "iphone"))) e.remove("layout_ar");
        e.apply();
    }

    private Prefs() {}
}
