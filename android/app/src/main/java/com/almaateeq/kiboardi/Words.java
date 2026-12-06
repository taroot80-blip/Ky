package com.almaateeq.kiboardi;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * التنبؤ بالكلمات: قاموس ثابت لكل لغة، مع الكلمات التي يتعلّمها من كتابة المستخدم.
 * كل ما يُتعلَّم يبقى في ملف داخل الهاتف ولا يُرسل إلى أي مكان.
 */
final class Words {
    private static final int MAX_LEARNED = 6000, MAX_PAIRS = 12000;

    private static final class Dict {
        String[] word, norm;
        int[] freq;
    }

    private final Context ctx;
    private volatile Dict ar, en;
    private final HashMap<String, Integer> learned = new HashMap<>();
    private final HashMap<String, Integer> pairs = new HashMap<>();
    private boolean dirty;

    Words(Context c) {
        ctx = c.getApplicationContext();
        new Thread(() -> {
            loadLearned();
            ar = load("dict_ar.txt", true);
            en = load("dict_en.txt", false);
        }, "kiboardi-dict").start();
    }

    /** توحيد الكتابة للمطابقة فقط: الهمزات والتاء المربوطة والياء والتشكيل. */
    static String norm(String s, boolean arabic) {
        if (!arabic) return s.toLowerCase();
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 'ً' && ch <= 'ْ' || ch == 'ـ' || ch == 'ٰ') continue;
            switch (ch) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': ch = 'ا'; break;
                case 'ى': case 'ی': ch = 'ي'; break;
                case 'ة': ch = 'ه'; break;
                case 'ؤ': ch = 'و'; break;
                case 'ئ': ch = 'ي'; break;
                default: break;
            }
            b.append(ch);
        }
        return b.toString();
    }

    static boolean isWordChar(char ch) {
        return Character.isLetter(ch) || ch >= 'ً' && ch <= 'ْ' || ch == 'ـ' || ch == 'ٰ' || ch == '\'';
    }

    static boolean isArabic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '؀' && ch <= 'ۿ') return true;
        }
        return false;
    }

    private Dict load(String asset, boolean arabic) {
        ArrayList<String[]> rows = new ArrayList<>(60000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String w = line.substring(0, t);
                rows.add(new String[]{w, norm(w, arabic), line.substring(t + 1)});
            }
        } catch (Exception e) {
            return null;
        }
        Collections.sort(rows, (a, b) -> a[1].compareTo(b[1]));
        Dict d = new Dict();
        int n = rows.size();
        d.word = new String[n]; d.norm = new String[n]; d.freq = new int[n];
        for (int i = 0; i < n; i++) {
            String[] x = rows.get(i);
            d.word[i] = x[0]; d.norm[i] = x[1];
            try { d.freq[i] = Integer.parseInt(x[2].trim()); } catch (NumberFormatException e) { d.freq[i] = 0; }
        }
        return d;
    }

    /** أفضل ثلاث كلمات تبدأ بما كُتب، أو الكلمة المتوقعة التالية إن لم يُكتب شيء. */
    List<String> suggest(String prefix, String prev, boolean arabic) {
        LinkedHashMap<String, Integer> score = new LinkedHashMap<>();
        if (prefix.isEmpty()) {
            if (prev == null || prev.isEmpty()) return Collections.emptyList();
            String head = prev + "\u0001";
            synchronized (this) {
                for (Map.Entry<String, Integer> e : pairs.entrySet())
                    if (e.getKey().startsWith(head)) score.put(e.getKey().substring(head.length()), e.getValue() * 100);
            }
            return top(score, null);
        }
        String np = norm(prefix, arabic);
        synchronized (this) {
            for (Map.Entry<String, Integer> e : learned.entrySet()) {
                String w = e.getKey();
                if (isArabic(w) != arabic || w.length() < prefix.length()) continue;
                if (norm(w, arabic).startsWith(np)) score.put(w, 900 + e.getValue() * 60);
            }
            if (prev != null && !prev.isEmpty()) {
                String head = prev + "\u0001";
                for (Map.Entry<String, Integer> e : pairs.entrySet()) {
                    if (!e.getKey().startsWith(head)) continue;
                    String w = e.getKey().substring(head.length());
                    if (norm(w, arabic).startsWith(np)) score.merge(w, 600 + e.getValue() * 120, Integer::sum);
                }
            }
        }
        Dict d = arabic ? ar : en;
        if (d != null) {
            int i = Arrays.binarySearch(d.norm, np);
            if (i < 0) i = -i - 1;
            int seen = 0;
            for (; i < d.norm.length && d.norm[i].startsWith(np) && seen < 25000; i++, seen++) {
                Integer old = score.get(d.word[i]);
                int s = d.freq[i] + (d.norm[i].length() == np.length() ? 120 : 0);
                if (old == null || old < s) score.put(d.word[i], old == null ? s : old + s / 4);
            }
        }
        return top(score, prefix);
    }

    private static List<String> top(Map<String, Integer> score, String typed) {
        ArrayList<Map.Entry<String, Integer>> list = new ArrayList<>(score.entrySet());
        Collections.sort(list, (a, b) -> b.getValue() - a.getValue());
        ArrayList<String> out = new ArrayList<>(3);
        for (Map.Entry<String, Integer> e : list) {
            if (typed != null && e.getKey().equals(typed) && list.size() > 3) continue;
            out.add(e.getKey());
            if (out.size() == 3) break;
        }
        return out;
    }

    synchronized void learn(String prev, String word) {
        if (word == null || word.length() < 2) return;
        learned.merge(word, 1, Integer::sum);
        if (prev != null && prev.length() >= 1) pairs.merge(prev + "\u0001" + word, 1, Integer::sum);
        if (learned.size() > MAX_LEARNED) trim(learned);
        if (pairs.size() > MAX_PAIRS) trim(pairs);
        dirty = true;
    }

    synchronized void forgetAll() {
        learned.clear(); pairs.clear(); dirty = true; save();
    }

    private static void trim(HashMap<String, Integer> m) {
        m.values().removeIf(v -> v <= 1);
    }

    private File file() { return new File(ctx.getFilesDir(), "learned.txt"); }

    private synchronized void loadLearned() {
        File f = file();
        if (!f.exists()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length == 3 && "w".equals(p[0])) learned.put(p[1], Integer.parseInt(p[2]));
                else if (p.length == 4 && "p".equals(p[0])) pairs.put(p[1] + "\u0001" + p[2], Integer.parseInt(p[3]));
            }
        } catch (Exception ignored) {
        }
    }

    synchronized void save() {
        if (!dirty) return;
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file()), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, Integer> e : learned.entrySet())
                w.write("w\t" + e.getKey() + "\t" + e.getValue() + "\n");
            for (Map.Entry<String, Integer> e : pairs.entrySet()) {
                String[] k = e.getKey().split("\u0001");
                if (k.length == 2) w.write("p\t" + k[0] + "\t" + k[1] + "\t" + e.getValue() + "\n");
            }
            dirty = false;
        } catch (Exception ignored) {
        }
    }

    synchronized int learnedCount() { return learned.size(); }
}
