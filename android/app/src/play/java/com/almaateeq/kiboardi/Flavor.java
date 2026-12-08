package com.almaateeq.kiboardi;

import android.content.Context;

/**
 * نسخة البيع على Google Play: بلا خدمة إمكانية الوصول (يقصرها Google على أدوات ذوي الإعاقة)،
 * فلمسة النتوء تفتح قائمة اختيار لوحة المفاتيح؛ وفيها زر التواصل وسياسة الخصوصية.
 */
final class Flavor {
    static final boolean SALE = true;
    static final boolean ADS = false;
    static final String PRO_ID = "com.almaateeq.kiboardi.pro";
    static final boolean HAS_ACCESS = false;
    static final String CONTACT = "taroot80@gmail.com";
    static final String PRIVACY = "https://taroot80-blip.github.io/Dar-alemaam-alsadig/kiboardi/privacy.html";

    static boolean switchDirect(Context c) { return false; }

    static boolean accessEnabled() { return false; }

    private Flavor() {}
}
