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
        swapCorner(p);
        if (p.getBoolean("mig340", false)) return;
        SharedPreferences.Editor e = p.edit().putBoolean("mig340", true);
        if ("iphone".equals(p.getString("layout_ar", "iphone"))) e.remove("layout_ar");
        e.apply();
    }

    /** 3.7.0: زر الأشكال صار في الركن والوجوه يمينه، حتى في ترتيب محفوظ قبلها. */
    private static void swapCorner(SharedPreferences p) {
        if (p.getBoolean("mig370", false)) return;
        SharedPreferences.Editor e = p.edit().putBoolean("mig370", true);
        for (java.util.Map.Entry<String, ?> x : p.getAll().entrySet())
            if (x.getKey().startsWith("plan_order_") && x.getValue() instanceof String) e.putString(x.getKey(), swapCorner((String) x.getValue()));
        e.apply();
    }

    static String swapCorner(String plan) {
        int cut = plan.lastIndexOf('\u0003') + 1;
        String[] t = plan.substring(cut).split("\u0001", -1);
        int face = -1, sym = -1;
        for (int i = 0; i < t.length; i++) {
            if (t[i].startsWith("\u0005" + Layouts.EMOJI + ":") || t[i].startsWith("\u0005" + Layouts.SWITCH + ":")) face = i;
            if (t[i].startsWith("\u0005" + Layouts.SYM + ":")) sym = i;
        }
        if (face < 0 || sym < face) return plan;
        String x = t[face]; t[face] = t[sym]; t[sym] = x;
        return plan.substring(0, cut) + String.join("\u0001", t);
    }

    private Prefs() {}
}
