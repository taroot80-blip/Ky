package com.almaateeq.kiboardi;

import android.content.Context;
import java.util.LinkedHashMap;
import java.util.Map;

/** اختصارات المستخدم: كلمة قصيرة تصير عبارة كاملة عند المسافة. */
final class Shortcuts {
    private static final String KEY = "shortcuts", ROW = "\u001E", COL = "\u001F";

    static LinkedHashMap<String, String> all(Context c) {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        String raw = Prefs.of(c).getString(KEY, "سل" + COL + "السلام عليكم ورحمة الله وبركاته");
        for (String r : raw.split(ROW)) {
            int i = r.indexOf(COL);
            if (i > 0) m.put(r.substring(0, i), r.substring(i + 1));
        }
        return m;
    }

    static String find(Context c, String word) { return word.isEmpty() ? null : all(c).get(word); }

    static void put(Context c, String word, String text) {
        LinkedHashMap<String, String> m = all(c);
        m.put(word, text);
        save(c, m);
    }

    static void remove(Context c, String word) {
        LinkedHashMap<String, String> m = all(c);
        m.remove(word);
        save(c, m);
    }

    private static void save(Context c, Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (b.length() > 0) b.append(ROW);
            b.append(e.getKey()).append(COL).append(e.getValue());
        }
        Prefs.of(c).edit().putString(KEY, b.toString()).apply();
    }

    private Shortcuts() {}
}
