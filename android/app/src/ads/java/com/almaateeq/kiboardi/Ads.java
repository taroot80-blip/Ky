package com.almaateeq.kiboardi;

import android.app.Activity;
import android.view.ViewGroup;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

/**
 * بانر AdMob في شاشة الإعدادات فقط، ولا إعلانات على اللوحة نفسها.
 * التصنيف الأقصى G، ونافذة الموافقة (UMP) لمستخدمي أوروبا.
 * معرّفات الاختبار تعمل حتى تُوضع المعرّفات الحقيقية في build.gradle.
 */
final class Ads {
    private static boolean started;

    static void start(Activity a, Runnable onReady) {
        ConsentInformation ci = UserMessagingPlatform.getConsentInformation(a);
        ci.requestConsentInfoUpdate(a, new ConsentRequestParameters.Builder().build(),
                () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(a, e -> {
                    if (ci.canRequestAds()) init(a, onReady);
                }),
                e -> { if (ci.canRequestAds()) init(a, onReady); });
        if (ci.canRequestAds()) init(a, onReady);
    }

    private static void init(Activity a, Runnable onReady) {
        if (started) { a.runOnUiThread(onReady); return; }
        started = true;
        MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G).build());
        new Thread(() -> MobileAds.initialize(a, s -> a.runOnUiThread(onReady))).start();
    }

    static void banner(Activity a, ViewGroup box) {
        if (a.isFinishing() || box.getChildCount() > 0) return;
        AdView v = new AdView(a);
        v.setAdUnitId(BuildConfig.ADMOB_BANNER);
        int w = (int) (a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density);
        v.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(a, w));
        box.addView(v);
        v.loadAd(new AdRequest.Builder().build());
    }

    private Ads() {}
}
