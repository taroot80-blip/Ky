package com.almaateeq.kiboardi;

import android.app.Activity;

/** لا شراء داخلي في هذه النسخة: المزايا كلها مفتوحة. */
final class Billing {
    static void start(Activity a, Runnable onChange) {}
    static void refresh(Activity a, boolean tell) {}
    static void buy(Activity a) {}
    static String price() { return ""; }
    private Billing() {}
}
