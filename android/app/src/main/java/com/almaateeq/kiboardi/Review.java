package com.almaateeq.kiboardi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

/**
 * طلب التقييم بنافذة Google Play نفسها، بلا أي تلميح إلى عدد النجوم.
 * لا يظهر إلا بعد استعمال ناجح: 300 كلمة كُتبت باللوحة ويومان من أول استعمال، ثم لا يتكرر قبل 60 يومًا.
 * يُعدّ عدد الكلمات فقط، ولا يُحفظ شيء من نصها.
 */
final class Review {
    private static final int WORDS = 300;
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static int fresh;

    static void word() { fresh++; }

    static void save(Context c) {
        if (fresh == 0) return;
        SharedPreferences p = Prefs.of(c);
        SharedPreferences.Editor e = p.edit().putInt("typed", Math.min(p.getInt("typed", 0) + fresh, 1000000));
        if (p.getLong("typed_from", 0) == 0) e.putLong("typed_from", System.currentTimeMillis());
        e.apply();
        fresh = 0;
    }

    static boolean due(Context c, long now) {
        SharedPreferences p = Prefs.of(c);
        long from = p.getLong("typed_from", 0);
        return p.getInt("typed", 0) >= WORDS && from > 0 && now - from >= 2 * DAY
                && now - p.getLong("review_at", 0) >= 60 * DAY;
    }

    static void maybeAsk(Activity a) {
        if (Unlock.owner(a) || !Unlock.active(a) || !due(a, System.currentTimeMillis())) return;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (a.isFinishing() || a.isDestroyed() || !a.hasWindowFocus() || !due(a, System.currentTimeMillis())) return;
            try {
                ReviewManager m = ReviewManagerFactory.create(a);
                m.requestReviewFlow().addOnSuccessListener(info -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    Prefs.of(a).edit().putLong("review_at", System.currentTimeMillis()).apply();
                    m.launchReviewFlow(a, info);
                });
            } catch (Throwable ignored) {
            }
        }, 1500);
    }

    /** صفحة التطبيق في المتجر، لمن أراد التقييم أو التعليق بنفسه. */
    static void openStore(Activity a) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + a.getPackageName())));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + a.getPackageName())));
            } catch (Exception ignored) {
            }
        }
    }

    private Review() {}
}
