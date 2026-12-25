package com.almaateeq.kiboardi;

import android.content.Context;
import java.util.Locale;

/** لغة الواجهة (الإعدادات ورسائل اللوحة): كل نص بالعربية والإنجليزية معًا. ولا علاقة لها بلغة الكتابة. */
final class I18n {
    private static final String KEY = "ui_lang";
    static boolean en;

    /** من كان يستعمل اللوحة قبل هذه النسخة تبقى واجهته عربية كما اعتادها، والمستخدم الجديد يتبع لغة هاتفه. */
    static void init(Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        if (!p.contains(KEY)) p.edit().putString(KEY, p.getAll().isEmpty() ? "auto" : "ar").apply();
        String v = choice(c);
        en = "en".equals(v) || "auto".equals(v) && !"ar".equals(Locale.getDefault().getLanguage());
    }

    static String choice(Context c) { return Prefs.of(c).getString(KEY, "auto"); }

    static void set(Context c, String v) { Prefs.of(c).edit().putString(KEY, v).apply(); init(c); }

    static String t(String ar, String english) { return en ? english : ar; }

    /** أسماء القوائم الثابتة: الأشكال والخطوط وأنماط الترتيب. */
    static String name(String ar) {
        if (!en) return ar;
        switch (ar) {
            case "تجوال": return "Tajawal";
            case "القاهرة": return "Cairo";
            case "النسخ": return "Naskh";
            case "المركزي": return "Markazi";
            case "فاطمة": return "Fatimah";
            case "قمرة": return "Qomra";
            case "الحركات": return "Diacritics";
            case "الهمزات": return "Hamzas";
            case "بلا شريط": return "No row";
            case "خ": return "Font";
            case "واجهة": return "Look";
            case "اقرأ": return "Read";
            case "كيبوردي": return "Kiboardi";
            case "آيفون": return "iPhone";
            case "ويندوز": return "Windows";
            case "أندرويد": return "Android";
            case "أبجدي": return "Alphabetical";
            case "ذهبي ليلي": return "Gold night";
            case "ذهبي نهاري": return "Gold day";
            case "تسويق نهاري": return "Green day";
            case "تسويق ليلي": return "Green night";
            default: return ar;
        }
    }

    private I18n() {}
}
