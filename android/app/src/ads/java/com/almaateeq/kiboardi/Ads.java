package com.almaateeq.kiboardi;

import android.app.Activity;
import android.view.ViewGroup;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

/**
 * إعلانات AdMob في شاشة الإعدادات فقط: بانر سفلي وإعلان مكافأة.
 * التصنيف الأقصى G، ونافذة الموافقة (UMP) لمستخدمي أوروبا.
 * معرّفات الاختبار تعمل حتى تُوضع المعرّفات الحقيقية في build.gradle (ADMOB_*).
 */
final class Ads {
    private static boolean started;
    private static RewardedAd rewarded;
    private static boolean loading;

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
        new Thread(() -> MobileAds.initialize(a, s -> a.runOnUiThread(() -> {
            onReady.run();
            loadRewarded(a);
        }))).start();
    }

    static void banner(Activity a, ViewGroup box) {
        if (a.isFinishing()) return;
        AdView v = new AdView(a);
        v.setAdUnitId(BuildConfig.ADMOB_BANNER);
        int w = (int) (a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density);
        v.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(a, w));
        box.removeAllViews();
        box.addView(v);
        v.loadAd(new AdRequest.Builder().build());
    }

    private static void loadRewarded(Activity a) {
        if (loading || rewarded != null) return;
        loading = true;
        RewardedAd.load(a, BuildConfig.ADMOB_REWARDED, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override public void onAdLoaded(RewardedAd ad) { rewarded = ad; loading = false; }
            @Override public void onAdFailedToLoad(LoadAdError e) { rewarded = null; loading = false; }
        });
    }

    static void rewarded(Activity a, Runnable onReward, Runnable onFail) {
        RewardedAd ad = rewarded;
        if (ad == null) { onFail.run(); loadRewarded(a); return; }
        rewarded = null;
        ad.setFullScreenContentCallback(new com.google.android.gms.ads.FullScreenContentCallback() {
            @Override public void onAdDismissedFullScreenContent() { loadRewarded(a); }
        });
        ad.show(a, item -> onReward.run());
    }

    private Ads() {}
}
