package com.almaateeq.kiboardi;

import android.content.Context;

/**
 * * النسخة المجانية على Google Play: مثل نسخة البيع بلا إمكانية الوصول،
 * تجربة 3 أيام ببانر أسفل الإعدادات، ثم شراء داخلي يفتحها دائمًا ويرفع الإعلانات. لا إعلانات على اللوحة نفسها.
 */
final class Flavor {
    static final boolean SALE = true;
    static final boolean ADS = true;
    static final String PRO_ID = "com.almaateeq.kiboardi.pro";
    static final boolean HAS_ACCESS = false;
    static final String CONTACT = "taroot80@gmail.com";
    static final String PRIVACY = "https://taroot80-blip.github.io/Dar-alemaam-alsadig/kiboardi-free/privacy.html";

    static boolean switchDirect(Context c) { return false; }

    static boolean accessEnabled() { return false; }

    private Flavor() {}
}
