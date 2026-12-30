package com.almaateeq.kiboardi;

import android.app.Activity;
import android.view.ViewGroup;

/** لا إعلانات في هذه النسخة. */
final class Ads {
    static void start(Activity a, Runnable onReady) {}
    static void banner(Activity a, ViewGroup box) {}
    static void live(Activity a, ViewGroup box) {}
    static void stop() {}
    static boolean board(android.content.Context c, ViewGroup box, int wDp, int hDp) { return false; }
    static void release(ViewGroup box) {}
    static Runnable onPrivacy;
    static boolean privacyRequired(Activity a) { return false; }
    static void privacyForm(Activity a) {}
    private Ads() {}
}
