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
    private static final int MAX_LEARNED = 6000, MAX_PAIRS = 12000, MAX_TRI = 12000;
    /** علامة بداية الجملة في أزواج الكلمات. */
    static final String START = "^";

    private static final class Dict {
        String[] word, norm;
        int[] freq;
    }

    private final Context ctx;
    private volatile Dict ar, en;
    private final HashMap<String, Integer> learned = new HashMap<>();
    private final HashMap<String, Integer> pairs = new HashMap<>();
    private final HashMap<String, Integer> tri = new HashMap<>();
    // ما يأتي بعد الكلمة (وبعد الكلمتين) في عبارات شائعة، يعمل من أول يوم قبل أن يتعلّم من كتابتك
    private volatile HashMap<String, HashMap<String, Integer>> baseNext = new HashMap<>();
    private boolean dirty;

    Words(Context c) {
        ctx = c.getApplicationContext();
        new Thread(() -> {
            loadLearned();
            ar = load("dict_ar.txt", true);
            en = load("dict_en.txt", false);
            HashMap<String, HashMap<String, Integer>> m = new HashMap<>();
            loadPhrases("phrases_ar.txt", true, m);
            loadPhrases("phrases_en.txt", false, m);
            baseNext = m;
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

    /** كل سطر عبارة: تُحسب منه الكلمة التالية بعد كل كلمة وبعد كل كلمتين. */
    private void loadPhrases(String asset, boolean arabic, HashMap<String, HashMap<String, Integer>> m) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] w = line.split("\\s+");
                for (int i = 0; i < w.length; i++) {
                    String one = i == 0 ? START : norm(w[i - 1], arabic);
                    m.computeIfAbsent(one, k -> new HashMap<>()).merge(w[i], 1, Integer::sum);
                    if (i >= 2) m.computeIfAbsent(norm(w[i - 2], arabic) + "\u0001" + one, k -> new HashMap<>()).merge(w[i], 1, Integer::sum);
                    else if (i == 1) m.computeIfAbsent(START + "\u0001" + one, k -> new HashMap<>()).merge(w[i], 1, Integer::sum);
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** الكلمة المتوقعة بعد ما كُتب: ما تعلّمه من كتابتك أولًا، ثم العبارات الشائعة. */
    private void nextWords(String prev, String prev2, boolean arabic, Map<String, Integer> score, int scale) {
        String p1 = prev == null || prev.isEmpty() ? START : prev;
        String p2 = prev2 == null || prev2.isEmpty() ? START : prev2;
        synchronized (this) {
            String th = p2 + "\u0001" + p1 + "\u0001";
            for (Map.Entry<String, Integer> e : tri.entrySet())
                if (e.getKey().startsWith(th)) score.merge(e.getKey().substring(th.length()), (400 + e.getValue() * 160) * scale, Integer::sum);
            String head = p1 + "\u0001";
            for (Map.Entry<String, Integer> e : pairs.entrySet())
                if (e.getKey().startsWith(head)) score.merge(e.getKey().substring(head.length()), (200 + e.getValue() * 100) * scale, Integer::sum);
        }
        HashMap<String, HashMap<String, Integer>> b = baseNext;
        String n1 = START.equals(p1) ? START : norm(p1, arabic);
        String n2 = START.equals(p2) ? START : norm(p2, arabic);
        HashMap<String, Integer> t3 = b.get(n2 + "\u0001" + n1);
        if (t3 != null) for (Map.Entry<String, Integer> e : t3.entrySet())
            if (isArabic(e.getKey()) == arabic) score.merge(e.getKey(), (150 + e.getValue() * 40) * scale, Integer::sum);
        HashMap<String, Integer> t2 = b.get(n1);
        if (t2 != null) for (Map.Entry<String, Integer> e : t2.entrySet())
            if (isArabic(e.getKey()) == arabic) score.merge(e.getKey(), (60 + e.getValue() * 20) * scale, Integer::sum);
    }

    /** أفضل ثلاث كلمات تبدأ بما كُتب، أو الكلمة المتوقعة التالية إن لم يُكتب شيء. */
    List<String> suggest(String prefix, String prev, String prev2, boolean arabic) {
        LinkedHashMap<String, Integer> score = new LinkedHashMap<>();
        if (prefix.isEmpty()) {
            nextWords(prev, prev2, arabic, score, 1);
            return top(score, null);
        }
        String np = norm(prefix, arabic);
        // الكلمات المتوقعة في هذا الموضع التي تبدأ بما كُتب تتقدّم على غيرها
        LinkedHashMap<String, Integer> ctxNext = new LinkedHashMap<>();
        nextWords(prev, prev2, arabic, ctxNext, 1);
        for (Map.Entry<String, Integer> e : ctxNext.entrySet())
            if (norm(e.getKey(), arabic).startsWith(np)) score.merge(e.getKey(), 700 + e.getValue(), Integer::sum);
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
        // كلمة فيها خطأ حرف واحد: نقترح الصحيحة إن لم تكفِ الاقتراحات
        if (d != null && score.size() < 3 && np.length() >= 3) fuzzy(d, np, arabic, score);
        return top(score, prefix);
    }

    private static final String AR_LETTERS = "ابتثجحخدذرزسشصضطظعغفقكلمنهويء";
    private static final String EN_LETTERS = "abcdefghijklmnopqrstuvwxyz";

    private void fuzzy(Dict d, String np, boolean arabic, Map<String, Integer> score) {
        String abc = arabic ? AR_LETTERS : EN_LETTERS;
        java.util.HashSet<String> vars = new java.util.HashSet<>();
        int n = np.length();
        for (int i = 0; i < n; i++) {
            vars.add(np.substring(0, i) + np.substring(i + 1));                       // حرف زائد
            if (i + 1 < n) vars.add(np.substring(0, i) + np.charAt(i + 1) + np.charAt(i) + np.substring(i + 2)); // حرفان مقلوبان
            for (int c = 0; c < abc.length(); c++) {
                char ch = abc.charAt(c);
                if (ch != np.charAt(i)) vars.add(np.substring(0, i) + ch + np.substring(i + 1)); // حرف خطأ
            }
        }
        for (int i = 0; i <= n; i++)
            for (int c = 0; c < abc.length(); c++) vars.add(np.substring(0, i) + abc.charAt(c) + np.substring(i)); // حرف ناقص
        vars.remove(np);
        for (String v : vars) {
            int i = Arrays.binarySearch(d.norm, v);
            if (i < 0) continue;
            while (i > 0 && d.norm[i - 1].equals(v)) i--;
            for (; i < d.norm.length && d.norm[i].equals(v); i++)
                score.merge(d.word[i], d.freq[i] - 250, Math::max);
        }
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

    synchronized void learn(String prev2, String prev, String word) {
        if (word == null || word.length() < 2) return;
        learned.merge(word, 1, Integer::sum);
        String p1 = prev == null || prev.isEmpty() ? START : prev;
        String p2 = prev2 == null || prev2.isEmpty() ? START : prev2;
        pairs.merge(p1 + "\u0001" + word, 1, Integer::sum);
        if (!START.equals(p1)) tri.merge(p2 + "\u0001" + p1 + "\u0001" + word, 1, Integer::sum);
        if (learned.size() > MAX_LEARNED) trim(learned);
        if (pairs.size() > MAX_PAIRS) trim(pairs);
        if (tri.size() > MAX_TRI) trim(tri);
        dirty = true;
    }

    synchronized void forgetAll() {
        learned.clear(); pairs.clear(); tri.clear(); dirty = true; save();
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
                else if (p.length == 5 && "t".equals(p[0])) tri.put(p[1] + "\u0001" + p[2] + "\u0001" + p[3], Integer.parseInt(p[4]));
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
            for (Map.Entry<String, Integer> e : tri.entrySet()) {
                String[] k = e.getKey().split("\u0001");
                if (k.length == 3) w.write("t\t" + k[0] + "\t" + k[1] + "\t" + k[2] + "\t" + e.getValue() + "\n");
            }
            dirty = false;
        } catch (Exception ignored) {
        }
    }

    synchronized int learnedCount() { return learned.size(); }
}
