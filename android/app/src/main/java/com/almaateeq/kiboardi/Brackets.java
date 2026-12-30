package com.almaateeq.kiboardi;

import android.icu.text.Bidi;

/**
 * الأقواس في النص المختلط: النص العربي يعكس شكل القوس عند عرضه، والإنجليزي لا يعكسه.
 * فيُختار الحرف الذي يظهر في مكانه بالشكل المرسوم على الزر، أيًّا كانت لغة اللوحة.
 */
final class Brackets {
    private static final String ALL = "()[]{}«»<>";
    /** ما يُعامل زوجًا يحيط بالكلام. علامتا أكبر وأصغر ليستا منه. */
    private static final int PAIRS = 8;

    static boolean is(char c) { return ALL.indexOf(c) >= 0; }

    static boolean pairs(char c) { int i = ALL.indexOf(c); return i >= 0 && i < PAIRS; }

    static char mirror(char c) { int i = ALL.indexOf(c); return i < 0 ? c : ALL.charAt(i ^ 1); }

    /** القوس الذي يفتح من هذا الزوج. */
    static char open(char c) { return ALL.charAt(ALL.indexOf(c) & ~1); }

    /** الشكل الظاهر على الشاشة للحرف في الموضع at. */
    static char shown(String par, int at, boolean rtlDefault) {
        Bidi b = new Bidi();
        b.setPara(par, rtlDefault ? Bidi.LEVEL_DEFAULT_RTL : Bidi.LEVEL_DEFAULT_LTR, null);
        return (b.getLevelAt(at) & 1) == 1 ? mirror(par.charAt(at)) : par.charAt(at);
    }

    /** الحرف الذي يُكتب ليظهر الشكل shape بين before وafter في الفقرة نفسها. */
    static char pick(String before, char shape, String after, boolean rtlDefault) {
        if (shown(before + shape + after, before.length(), rtlDefault) == shape) return shape;
        return mirror(shape);
    }

    static boolean strong(char c) {
        byte d = Character.getDirectionality(c);
        return d == Character.DIRECTIONALITY_LEFT_TO_RIGHT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC;
    }

    static boolean anyStrong(String s) {
        for (int i = 0; i < s.length(); i++) if (strong(s.charAt(i))) return true;
        return false;
    }

    /** سطر فيه علامات فقط: لا حرف ولا رقم يحدد له اتجاهًا. */
    static boolean neutral(String s) {
        if (s.isEmpty() || anyStrong(s)) return false;
        for (int i = 0; i < s.length(); i++) if (Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    /** أول حرف في النص عربي (أو من لغة تُكتب من اليمين). */
    static boolean firstRtl(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++)
            if (strong(s.charAt(i))) return Character.getDirectionality(s.charAt(i)) != Character.DIRECTIONALITY_LEFT_TO_RIGHT;
        return false;
    }

    /** ما بعد آخر سطر جديد. */
    static String tailPara(String s) { return s.substring(s.lastIndexOf('\n') + 1); }

    /** ما قبل أول سطر جديد. */
    static String headPara(String s) { int i = s.indexOf('\n'); return i < 0 ? s : s.substring(0, i); }

    private Brackets() {}
}
