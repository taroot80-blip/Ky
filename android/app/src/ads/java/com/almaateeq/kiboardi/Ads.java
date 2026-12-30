package com.almaateeq.kiboardi;

import android.app.Activity;
import android.content.SharedPreferences;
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
 * بانر AdMob في شاشة الإعدادات، وإعلان في مكان السبورة بعد الكتابة بخط اليد (لغير المشترين).
 * التصنيف الأقصى G، ونافذة الموافقة (UMP) لمستخدمي أوروبا.
 * معرّفات الاختبار تعمل حتى تُوضع المعرّفات الحقيقية في build.gradle.
 */
final class Ads {
    private static boolean started;

    // مفتاح الإعلانات عن بُعد: لوحة almaateeq.com/ads (جدول ad_switches في Supabase).
    // يُقرأ صفّا «all» و«kiboardi»؛ وإن تعذّر الاتصال يُعمل بآخر قيمة محفوظة (أول مرة: تعمل).
    private static final String SB = "https://ckounswwbsfbvtwczoqn.supabase.co/rest/v1/ad_switches?select=app_id,enabled,banner&app_id=in.(all,kiboardi)";
    private static final String KEY = "sb_publishable_5reApMleeJ9PPRSdmAD0MQ_kNlNuECa";

    static boolean remoteOn(Activity a) {
        return a.getSharedPreferences("ads_switch", 0).getBoolean("on", true);
    }

    private static void refreshSwitch(Activity a, Runnable after) {
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(SB).openConnection();
                c.setConnectTimeout(6000); c.setReadTimeout(6000);
                c.setRequestProperty("apikey", KEY);
                c.setRequestProperty("Authorization", "Bearer " + KEY);
                if (c.getResponseCode() == 200) {
                    java.io.InputStream in = c.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[4096]; int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    org.json.JSONArray arr = new org.json.JSONArray(bo.toString("UTF-8"));
                    boolean on = true;
                    for (int i = 0; i < arr.length(); i++) {
                        org.json.JSONObject o = arr.getJSONObject(i);
                        if (!o.optBoolean("enabled", true)) on = false;
                        if ("kiboardi".equals(o.optString("app_id")) && !o.optBoolean("banner", true)) on = false;
                    }
                    a.getSharedPreferences("ads_switch", 0).edit().putBoolean("on", on).apply();
                }
                c.disconnect();
            } catch (Exception ignored) { /* بلا اتصال: تبقى آخر قيمة */ }
            a.runOnUiThread(after);
        }).start();
    }

    static void start(Activity a, Runnable onReady) {
        refreshSwitch(a, () -> { if (remoteOn(a)) startAds(a, onReady); });
    }

    private static void startAds(Activity a, Runnable onReady) {
        ConsentInformation ci = UserMessagingPlatform.getConsentInformation(a);
        ci.requestConsentInfoUpdate(a, new ConsentRequestParameters.Builder().build(),
                () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(a, e -> {
                    if (onPrivacy != null) onPrivacy.run();
                    if (ci.canRequestAds()) init(a, onReady);
                }),
                e -> { if (ci.canRequestAds()) init(a, onReady); });
        if (ci.canRequestAds()) init(a, onReady);
    }

    /** يُنادى حين تُعرف حاجة المستخدم إلى زر تغيير الموافقة (أوروبا وما يشبهها). */
    static Runnable onPrivacy;

    static boolean privacyRequired(Activity a) {
        return UserMessagingPlatform.getConsentInformation(a).getPrivacyOptionsRequirementStatus()
                == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
    }

    /** نافذة Google لتغيير الموافقة على الإعلانات بعد اختيارها أول مرة. */
    static void privacyForm(Activity a) {
        UserMessagingPlatform.showPrivacyOptionsForm(a, e -> {
            if (e != null) android.widget.Toast.makeText(a, I18n.t("تعذّر فتح النافذة، تأكد من الإنترنت", "Couldn’t open the form; check your connection"), android.widget.Toast.LENGTH_LONG).show();
        });
    }

    private static void init(Activity a, Runnable onReady) {
        if (started) { a.runOnUiThread(onReady); return; }
        started = true;
        MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G).build());
        new Thread(() -> MobileAds.initialize(a, s -> a.runOnUiThread(onReady))).start();
    }

    static void banner(Activity a, ViewGroup box) {
        if (a.isFinishing() || box.getChildCount() > 0 || !remoteOn(a)) return;
        AdView v = new AdView(a);
        v.setAdUnitId(BuildConfig.ADMOB_BANNER);
        int w = (int) (a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density);
        v.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(a, w));
        box.addView(v);
        v.loadAd(new AdRequest.Builder().build());
    }

    // الاستماع المباشر: ما دامت شاشة الإعدادات ظاهرة يُقرأ المفتاح كل 3 ثوانٍ،
    // فيُرفع البانر أو يعود خلال ثوانٍ من تبديله في اللوحة.
    private static final long LIVE_MS = 3000;
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static Runnable live;
    private static volatile boolean fetching;

    static void live(Activity a, ViewGroup box) {
        stop();
        live = new Runnable() {
            @Override public void run() {
                if (live != this || a.isFinishing()) return;
                if (!fetching) {
                    fetching = true;
                    refreshSwitch(a, () -> {
                        fetching = false;
                        if (live == null || !Unlock.showAds(a)) return;
                        if (!remoteOn(a)) { box.removeAllViews(); box.setVisibility(android.view.View.GONE); }
                        else if (box.getChildCount() == 0) {
                            box.setVisibility(android.view.View.VISIBLE);
                            if (started) banner(a, box); else startAds(a, () -> banner(a, box));
                        }
                    });
                }
                MAIN.postDelayed(this, LIVE_MS);
            }
        };
        MAIN.post(live);
    }

    static void stop() {
        if (live != null) MAIN.removeCallbacks(live);
        live = null;
    }

    /**
     * إعلان في مكان السبورة حين ينصرف المستخدم عنها بعد الكتابة بخط اليد.
     * لا يُطلب إلا بعد موافقة الإعلانات (تُجمع في شاشة الإعدادات) وما دام المفتاح عن بُعد مفتوحًا.
     */
    static boolean board(android.content.Context c, ViewGroup box, int wDp, int hDp) {
        if (!c.getSharedPreferences("ads_switch", 0).getBoolean("on", true)) return false;
        try {
            if (!UserMessagingPlatform.getConsentInformation(c).canRequestAds()) return false;
            if (!started) {
                started = true;
                MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                        .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G).build());
                final android.content.Context app = c.getApplicationContext();
                new Thread(() -> MobileAds.initialize(app, s -> {})).start();
            }
            AdView v = new AdView(c);
            v.setAdUnitId(BuildConfig.ADMOB_BANNER);
            v.setAdSize(AdSize.getInlineAdaptiveBannerAdSize(wDp, hDp));
            box.addView(v, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
            v.loadAd(new AdRequest.Builder().build());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static void release(ViewGroup box) {
        for (int i = 0; i < box.getChildCount(); i++)
            if (box.getChildAt(i) instanceof AdView) ((AdView) box.getChildAt(i)).destroy();
        box.removeAllViews();
    }

    private Ads() {}
}
