package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** آخر 20 نصًا نُسخت، محفوظة على الهاتف فقط. */
final class ClipStore {
    private static final int MAX = 20;
    private static final String SEP = "\u001E";
    private final SharedPreferences sp;
    private final ArrayList<String> items = new ArrayList<>();

    ClipStore(Context c) {
        sp = c.getSharedPreferences("kiboardi_clips", Context.MODE_PRIVATE);
        String raw = sp.getString("items", "");
        if (!raw.isEmpty()) for (String s : raw.split(SEP)) if (!s.isEmpty()) items.add(s);
    }

    List<String> all() { return items; }

    void add(String s) {
        if (s == null) return;
        s = s.length() > 2000 ? s.substring(0, 2000) : s;
        if (s.trim().isEmpty()) return;
        items.remove(s);
        items.add(0, s);
        while (items.size() > MAX) items.remove(items.size() - 1);
        save();
    }

    void remove(int i) { if (i >= 0 && i < items.size()) { items.remove(i); save(); } }

    void clear() { items.clear(); save(); }

    private void save() { sp.edit().putString("items", String.join(SEP, items)).apply(); }
}
