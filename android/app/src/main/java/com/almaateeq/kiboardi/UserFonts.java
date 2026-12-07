package com.almaateeq.kiboardi;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * الخطوط التي يضيفها المستخدم من هاتفه (مثل فاطمة وقمرة).
 * تُحفظ داخل التطبيق على هاتفه وحده، ولا تكون في المستودع ولا في ملف التطبيق المنشور.
 */
final class UserFonts {
    static final int MAX = 3;
    private static final String KEY = "user_fonts";

    static File dir(Context c) { return new File(c.getFilesDir(), "fonts"); }

    /** كل عنصر: {اسم الملف، الاسم المعروض}. */
    static List<String[]> list(Context c) {
        ArrayList<String[]> out = new ArrayList<>();
        String raw = Prefs.of(c).getString(KEY, null);
        if (raw == null) {
            // النسخة 1.5 كانت تحفظ خطًا واحدًا باسم user.otf، وهو خط فاطمة
            if (new File(dir(c), "user.otf").exists()) {
                raw = "user.otf\tفاطمة";
                Prefs.of(c).edit().putString(KEY, raw).apply();
            } else raw = "";
        }
        for (String line : raw.split("\n")) {
            String[] p = line.split("\t");
            if (p.length == 2 && new File(dir(c), p[0]).exists()) out.add(p);
        }
        return out;
    }

    static void add(Context c, String file, String name) {
        List<String[]> all = list(c);
        for (int i = all.size() - 1; i >= 0; i--)
            if (all.get(i)[1].equals(name) || all.get(i)[0].equals(file)) all.remove(i);
        all.add(new String[]{file, name});
        while (all.size() > MAX) {
            new File(dir(c), all.get(0)[0]).delete();
            all.remove(0);
        }
        save(c, all);
    }

    static void clear(Context c) {
        for (String[] f : list(c)) new File(dir(c), f[0]).delete();
        save(c, new ArrayList<>());
        if ("u:".regionMatches(0, Prefs.of(c).getString("font", ""), 0, 2))
            Prefs.of(c).edit().putString("font", "tajawal").apply();
    }

    private static void save(Context c, List<String[]> all) {
        StringBuilder b = new StringBuilder();
        for (String[] f : all) b.append(f[0]).append('\t').append(f[1]).append('\n');
        Prefs.of(c).edit().putString(KEY, b.toString()).apply();
    }

    /** اسم عربي للخط من اسم ملفه. */
    static String nameFor(String fileName) {
        String s = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (s.contains("fatim")) return "فاطمة";
        if (s.contains("qomra")) return "قمرة";
        String base = fileName == null ? "خطي" : fileName.replaceAll("\\.(otf|ttf|OTF|TTF)$", "");
        base = base.replaceAll("(?i)[-_ ]?(bold|black|medium|regular|light|semibold|itf|arabic)", "").trim();
        if (base.isEmpty()) base = "خطي";
        return base.length() > 8 ? base.substring(0, 8) : base;
    }

    /** اسم ملف آمن داخل التطبيق. */
    static String fileFor(String name) {
        return "u_" + Integer.toHexString(name.hashCode()) + ".otf";
    }

    private UserFonts() {}
}
