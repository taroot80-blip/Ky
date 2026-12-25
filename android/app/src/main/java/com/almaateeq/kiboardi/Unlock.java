package com.almaateeq.kiboardi;

import android.content.Context;

/**
 * النسخة المجانية ذات الإعلانات: تجربة كاملة 3 أيام مع الإعلانات في الإعدادات،
 * ثم تتوقف اللوحة حتى الشراء من داخل التطبيق، والشراء يفتحها دائمًا ويرفع الإعلانات.
 * وفي النسختين الأخريين: مفتوحة دائمًا وبلا إعلانات.
 */
final class Unlock {
    static final int TRIAL_DAYS = 3;
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final String START = "trial_start", OWNED = "full_owned";

    private static long start(Context c) {
        long s = Prefs.of(c).getLong(START, 0);
        if (s == 0) { s = System.currentTimeMillis(); Prefs.of(c).edit().putLong(START, s).apply(); }
        return s;
    }

    static boolean owned(Context c) { return !Flavor.ADS || owner(c) || Prefs.of(c).getBoolean(OWNED, false); }

    /** المالك (حساب المطوّر): لا يرى نصوص الشراء ولا الإعلانات. */
    static boolean owner(Context c) { return Prefs.of(c).getBoolean("owner", false); }

    static void setOwner(Context c, boolean v) { Prefs.of(c).edit().putBoolean("owner", v).apply(); }

    static void setOwned(Context c, boolean v) { Prefs.of(c).edit().putBoolean(OWNED, v).apply(); }

    static boolean inTrial(Context c) { return System.currentTimeMillis() - start(c) < TRIAL_DAYS * DAY; }

    /** هل تعمل اللوحة ومزاياها الآن؟ */
    static boolean active(Context c) { return owned(c) || inTrial(c); }

    /** الإعلانات تظهر ما دام لم يشترِ. */
    static boolean showAds(Context c) { return Flavor.ADS && !owned(c); }

    /** الأيام المتبقية من التجربة (مقرّبة إلى الأعلى). */
    static long daysLeft(Context c) {
        long ms = start(c) + TRIAL_DAYS * DAY - System.currentTimeMillis();
        return ms <= 0 ? 0 : (ms + DAY - 1) / DAY;
    }

    private Unlock() {}
}
