package com.almaateeq.kiboardi;

import android.app.Activity;
import android.view.ViewGroup;

/** لا إعلانات في هذه النسخة. */
final class Ads {
    static void start(Activity a, Runnable onReady) {}
    static void banner(Activity a, ViewGroup box) {}
    static void rewarded(Activity a, Runnable onReward, Runnable onFail) { onReward.run(); }
    private Ads() {}
}
