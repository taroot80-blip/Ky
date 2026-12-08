package com.almaateeq.kiboardi;

import android.content.Context;

/** النسخة المجانية للتوزيع الشخصي: كما كانت، مع الرجوع بلمسة عبر إمكانية الوصول. */
final class Flavor {
    static final boolean SALE = false;
    static final boolean ADS = false;
    static final String PRO_ID = "com.almaateeq.kiboardi.pro";
    static final boolean HAS_ACCESS = true;
    static final String CONTACT = "taroot80@gmail.com";
    static final String PRIVACY = "";

    static boolean switchDirect(Context c) { return SwitchAccess.switchToKiboardi(c); }

    static boolean accessEnabled() { return SwitchAccess.enabled(); }

    private Flavor() {}
}
