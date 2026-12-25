package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** آخر 20 نصًا نُسخت، والنصوص المثبتة قبلها، محفوظة على الهاتف فقط. */
final class ClipStore {
    private static final int MAX = 20;
    private static final String SEP = "\u001E", PIN = "\u0011";
    private final SharedPreferences sp;
    // المثبت يُحفظ وفي أوله علامة، ويبقى دائمًا قبل غيره
    private final ArrayList<String> pins = new ArrayList<>(), items = new ArrayList<>();

    ClipStore(Context c) {
        sp = c.getSharedPreferences("kiboardi_clips", Context.MODE_PRIVATE);
        String raw = sp.getString("items", "");
        if (!raw.isEmpty()) for (String s : raw.split(SEP)) {
            if (s.startsWith(PIN)) pins.add(s.substring(1));
            else if (!s.isEmpty()) items.add(s);
        }
    }

    List<String> all() {
        ArrayList<String> l = new ArrayList<>(pins);
        l.addAll(items);
        return l;
    }

    boolean pinned(int i) { return i < pins.size(); }

    void add(String s) {
        if (s == null) return;
        s = s.length() > 2000 ? s.substring(0, 2000) : s;
        if (s.trim().isEmpty() || pins.contains(s)) return;
        items.remove(s);
        items.add(0, s);
        while (items.size() > MAX) items.remove(items.size() - 1);
        save();
    }

    /** يثبت النص أو يفك تثبيته؛ يعيد true إن صار مثبتًا. */
    boolean togglePin(int i) {
        if (i < 0 || i >= pins.size() + items.size()) return false;
        boolean on = i >= pins.size();
        if (on) pins.add(items.remove(i - pins.size()));
        else items.add(0, pins.remove(i));
        save();
        return on;
    }

    void remove(int i) {
        if (i < 0 || i >= pins.size() + items.size()) return;
        if (i < pins.size()) pins.remove(i); else items.remove(i - pins.size());
        save();
    }

    /** يمسح السجل ويُبقي المثبت. */
    void clear() { items.clear(); save(); }

    private void save() {
        ArrayList<String> l = new ArrayList<>();
        for (String p : pins) l.add(PIN + p);
        l.addAll(items);
        sp.edit().putString("items", String.join(SEP, l)).apply();
    }
}
