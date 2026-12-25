package com.almaateeq.kiboardi;

import android.content.Context;

/** صف العبارات فوق صفحة الأشكال: عشر خانات، ولكل خانة أن يبدّلها المستخدم بما يشاء. */
final class Phrases {
    static final String EDIT = "✎";
    static final int N = 10;
    // {ما يُرسم، ما يُكتب، بدائل الضغط المطوّل…} والخانة الأولى أقصى اليمين
    private static final String[][] BASE = {
            {"صلى الله عليه وآله", "(صلى الله عليه وآله وسلم)", "صلى الله عليه وآله وسلم", "اللهم صل على محمد وآل محمد"},
            {"(ص)", "(ص)", "(صلى الله عليه وآله)"},
            {"(ع)", "(ع)", "(عليه السلام)", "(عليها السلام)", "(عليهم السلام)"},
            {"(عج)", "(عج)", "(عجل الله تعالى فرجه الشريف)"},
            {"(رض)", "(رض)", "(رضوان الله عليه)", "(رحمه الله)"},
            {"(قده)", "(قده)", "(قدس سره)", "(دام ظله)"},
            {"جل جلاله", "ﷻ", "(جل جلاله)", "(عز وجل)"},
            {"بسم الله", "﷽", "بسم الله الرحمن الرحيم"},
            {"﴿", "﴿"},
            {"﴾", "﴾"}};

    private static String key(int i) { return "phrase_" + i; }

    static String text(Context c, int i) { return Prefs.of(c).getString(key(i), BASE[i][1]); }

    static boolean custom(Context c, int i) { return Prefs.of(c).contains(key(i)); }

    static void set(Context c, int i, String t) { Prefs.of(c).edit().putString(key(i), t).apply(); }

    static void reset(Context c, int i) { Prefs.of(c).edit().remove(key(i)).apply(); }

    static java.util.List<Layouts.Key> row(Context c) {
        java.util.List<Layouts.Key> r = new java.util.ArrayList<>();
        for (int i = N - 1; i >= 0; i--) { // الصف يُبنى من اليسار، والأولى يمينًا
            boolean own = custom(c, i);
            Layouts.Key k = new Layouts.Key(own ? text(c, i) : BASE[i][0], text(c, i), Layouts.PHRASE, i == 0 ? 1.75f : 1f);
            k.arg = i;
            int n = own ? 0 : BASE[i].length - 2;
            k.alts = new String[n + 1];
            if (n > 0) System.arraycopy(BASE[i], 2, k.alts, 0, n);
            k.alts[n] = EDIT;
            r.add(k);
        }
        return r;
    }

    private Phrases() {}
}
