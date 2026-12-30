package com.almaateeq.kiboardi;

import android.content.Context;
import com.almaateeq.kiboardi.Layouts.Key;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * ما على كل خانة بعد نقل الأزرار بين اللوحتين والصفوف. لكل خانة هوية ثابتة:
 * a:ض حرف في اللوحة العربية، وe:q في الإنجليزية، وd:0 رقم فوق العربية، وD:0 فوق الإنجليزية، وt:0 حركة، وh:0 همزة.
 * ترتيب الحروف داخل اللوحة الواحدة يبقى محفوظًا وحده كما كان، وهذا فوقه.
 */
final class Caps {
    static final String AR = "a:", EN = "e:", DIG_AR = "d:", DIG_EN = "D:", MARK = "t:", HAMZA = "h:";
    /** زر اللغة: مكان التطويل آخر صف الحركات، وهو ثابت لا يُنقل. */
    static final String LANG_ID = MARK + (Layouts.TASHKEEL.length - 1);

    private final Context c;
    private final String pref;
    private final Map<String, Key> letters = new HashMap<>();
    /** الخانة ← ما نُقل إليها. ما لم يُنقل لا يُذكر. */
    private final Map<String, String> moves = new HashMap<>();

    Caps(Context c, String layoutAr, String layoutEn) {
        this.c = c;
        pref = "moves_" + layoutAr + "_" + layoutEn;
        collect(Layouts.arabic(layoutAr), AR);
        collect(Layouts.english(layoutEn), EN);
        load(Prefs.of(c).getString(pref, ""));
    }

    private void collect(List<List<Key>> rows, String kind) {
        for (List<Key> r : rows) for (Key k : r) if (k.slot && k.isLetter()) letters.put(kind + k.label, k);
    }

    private static boolean index(String id, String kind, int n) {
        if (!id.startsWith(kind)) return false;
        try { int i = Integer.parseInt(id.substring(2)); return i >= 0 && i < n; }
        catch (NumberFormatException e) { return false; }
    }

    /** خانة موجودة يُنقل منها وإليها. */
    boolean known(String id) {
        return letters.containsKey(id) || index(id, DIG_AR, 10) || index(id, DIG_EN, 10)
                || index(id, MARK, Layouts.TASHKEEL.length) && !LANG_ID.equals(id) || index(id, HAMZA, Layouts.HAMZA.length);
    }

    /** يقرأ المحفوظ، ولا يقبله إلا تبادلًا تامًا فلا يضيع زر. */
    private void load(String s) {
        if (s.isEmpty()) return;
        for (String e : s.split("\u0002")) {
            int i = e.indexOf('\u0001');
            if (i < 0 || !known(e.substring(0, i)) || !known(e.substring(i + 1))) { moves.clear(); return; }
            moves.put(e.substring(0, i), e.substring(i + 1));
        }
        if (!new HashSet<>(moves.values()).equals(moves.keySet())) moves.clear();
    }

    private String at(String home) { String m = moves.get(home); return m == null ? home : m; }

    boolean moved(String home) { return moves.containsKey(home); }

    /** يبادل ما على خانتين ويحفظه. */
    void swap(String a, String b) {
        String x = at(a), y = at(b);
        put(a, y);
        put(b, x);
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : moves.entrySet())
            s.append(s.length() > 0 ? "\u0002" : "").append(e.getKey()).append('\u0001').append(e.getValue());
        Prefs.of(c).edit().putString(pref, s.toString()).apply();
    }

    private void put(String home, String content) { if (home.equals(content)) moves.remove(home); else moves.put(home, content); }

    /** الأرقام فوق كل لوحة عربية أو إنجليزية حسب اختيار المستخدم لها. */
    static boolean digitsArabic(Context c, boolean arabicBoard) {
        return Prefs.of(c).getBoolean(arabicBoard ? "dig_ar" : "dig_en", arabicBoard);
    }

    /** زر جديد لهذه الخانة بما عليها الآن. */
    Key key(String home) {
        String id = at(home);
        int n = letters.containsKey(id) ? 0 : Integer.parseInt(id.substring(2));
        String s;
        String[] alts = null;
        if (id.startsWith(DIG_AR) || id.startsWith(DIG_EN)) {
            boolean ar = digitsArabic(c, id.startsWith(DIG_AR));
            s = (ar ? Layouts.DIGITS_AR : Layouts.DIGITS_EN)[n];
            alts = new String[]{(ar ? Layouts.DIGITS_EN : Layouts.DIGITS_AR)[n]};
        } else if (id.startsWith(MARK)) s = Layouts.TASHKEEL[n];
        else if (id.startsWith(HAMZA)) s = Layouts.HAMZA[n];
        else {
            Key k = letters.get(id);
            s = k.label;
            alts = home.substring(0, 2).equals(id.substring(0, 2)) ? k.alts : away(k, id.startsWith(EN) && !home.startsWith(DIG_EN));
        }
        Key out = new Key(s, s, 0, 1f);
        out.alts = alts;
        out.home = home;
        out.slot = true;
        return out;
    }

    /** بدائل حرف خرج من لوحته: بلا رمز الأنماط، ومعها الحرف الكبير إن كان إنجليزيًا خارج لوحته. */
    private static String[] away(Key k, boolean upper) {
        java.util.ArrayList<String> a = new java.util.ArrayList<>();
        if (upper && !k.label.toUpperCase().equals(k.label)) a.add(k.label.toUpperCase());
        if (k.alts != null) for (String x : k.alts) if (!Layouts.LAYOUT_KEY.equals(x)) a.add(x);
        return a.isEmpty() ? null : a.toArray(new String[0]);
    }
}
