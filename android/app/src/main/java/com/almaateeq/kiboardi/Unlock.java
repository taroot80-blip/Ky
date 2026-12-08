package com.almaateeq.kiboardi;

import android.content.Context;

/**
 * مزايا النسخة الكاملة في النسخة المجانية ذات الإعلانات: أشكال «تسويق»، والنتوء، والخطوط المضافة.
 * تُفتح 24 ساعة بمشاهدة إعلان مكافأة؛ وفي النسختين الأخريين مفتوحة دائمًا.
 */
final class Unlock {
    static final long DAY = 24L * 60 * 60 * 1000;
    private static final String KEY = "unlock_until";

    static boolean active(Context c) {
        return !Flavor.ADS || System.currentTimeMillis() < Prefs.of(c).getLong(KEY, 0);
    }

    static void grantDay(Context c) {
        Prefs.of(c).edit().putLong(KEY, System.currentTimeMillis() + DAY).apply();
    }

    /** ساعات متبقية من الفتح (للعرض). */
    static long hoursLeft(Context c) {
        long ms = Prefs.of(c).getLong(KEY, 0) - System.currentTimeMillis();
        return ms <= 0 ? 0 : (ms + 3_599_999) / 3_600_000;
    }

    static boolean themeLocked(Context c, Theme t) {
        return Flavor.ADS && t.id.startsWith("tasweeq") && !active(c);
    }

    private Unlock() {}
}
