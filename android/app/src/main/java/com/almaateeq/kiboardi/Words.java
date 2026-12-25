package com.almaateeq.kiboardi;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
    /** كلمة ليست في المعجم لا تُقترح إلا بعد أن تُكتب هذا العدد من المرات، فلا يتعلّم الخطأ من مرة واحدة. */
    static final int TRUST = 3;

    private static final class Dict {
        String[] word, norm;
        int[] freq;
    }

    private static Words instance;

    /** نسخة واحدة للوحة وشاشة الإعدادات، فلا يمسح أحدهما ما حفظه الآخر. */
    static synchronized Words get(Context c) {
        if (instance == null) instance = new Words(c);
        return instance;
    }

    private final Context ctx;
    private volatile Dict ar, en;
    private final HashMap<String, Integer> learned = new HashMap<>();
    private final HashMap<String, Integer> pairs = new HashMap<>();
    private final HashMap<String, Integer> tri = new HashMap<>();
    // ما يأتي بعد الكلمة (وبعد الكلمتين) في عبارات شائعة، يعمل من أول يوم قبل أن يتعلّم من كتابتك
    private volatile HashMap<String, HashMap<String, Integer>> baseNext = new HashMap<>();
    /** إحصاء ما يأتي بعد كل كلمة عربية: «كلمة:وزن كلمة:وزن …». */
    private volatile HashMap<String, String> statNext = new HashMap<>();
    /** كلمات ملف العبارات معروفة أيضًا، وفيها أسماء ليست في المعجم. */
    private final java.util.Set<String> phraseWords = Collections.synchronizedSet(new HashSet<>());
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
            loadStat("next_ar.txt");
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

    /** رسوم خاطئة للفظ الجلالة وردت في المعجم: لا تُقترح أبدًا. */
    private static final java.util.Set<String> WRONG = new HashSet<>(Arrays.asList(
            "اللة", "ألله", "إلله", "آلله", "أللة", "إللة", "لللة", "للة", "واللة", "باللة", "وألله", "بألله", "فاللة", "تاللة", "عبداللة"));

    private Dict load(String asset, boolean arabic) {
        ArrayList<String[]> rows = new ArrayList<>(60000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String w = line.substring(0, t);
                if (WRONG.contains(w)) continue;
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
                for (String x : w) phraseWords.add(norm(x, arabic));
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

    private void loadStat(String asset) {
        HashMap<String, String> m = new HashMap<>(20000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) m.put(line.substring(0, t), line.substring(t + 1));
            }
        } catch (Exception ignored) {
        }
        statNext = m;
    }

    // ———————————————————— هل الكلمة معروفة؟ ————————————————————

    private static boolean has(Dict d, String n) { return d != null && Arrays.binarySearch(d.norm, n) >= 0; }

    private static final String[] PRE = {"وال", "فال", "بال", "كال", "ولل", "لل", "ال", "وس", "فس", "وب", "ول", "وي", "فل", "و", "ف", "ب", "ل", "ك", "س"};
    private static final String[] SUF = {"كما", "هما", "تها", "ته", "تك", "تي", "تهم", "تنا", "وها", "وه", "ها", "هم", "هن", "كم", "نا", "ني", "ين", "ون", "ات", "ان", "ه", "ك", "ي", "ا", "ت"};

    /** في المعجم كما هي، أو بعد نزع سابقة أو لاحقة عربية (وبمدرستهم ← مدرسة)، فلا تُعدّ خطأً. */
    private boolean inDict(String n, boolean arabic) {
        Dict d = arabic ? ar : en;
        if (d == null) return true; // قبل تحميل المعجم لا نحكم على شيء
        if (has(d, n) || phraseWords.contains(n)) return true;
        if (!arabic) return n.endsWith("'s") && has(d, n.substring(0, n.length() - 2));
        if (stemKnown(d, n, 260)) return true;
        for (String p : PRE)
            if (n.startsWith(p) && n.length() - p.length() >= 3) {
                String s = n.substring(p.length());
                if (freqOf(d, s) >= 260 || stemKnown(d, s, 300)) return true;
            }
        return false;
    }

    /** الجذع بعد نزع اللاحقة. يُشترط أن يكون شائعًا، وإلا عُدّ كل خطأ كلمةً صحيحة. */
    private boolean stemKnown(Dict d, String n, int min) {
        for (String x : SUF)
            if (n.endsWith(x) && n.length() - x.length() >= 3) {
                String s = n.substring(0, n.length() - x.length());
                if (freqOf(d, s) >= min || x.charAt(0) == 'ت' && freqOf(d, s + "ه") >= min) return true;
            }
        return false;
    }

    private static int freqOf(Dict d, String n) {
        int i = Arrays.binarySearch(d.norm, n);
        if (i < 0) return -1;
        while (i > 0 && d.norm[i - 1].equals(n)) i--;
        int f = 0;
        for (; i < d.norm.length && d.norm[i].equals(n); i++) f = Math.max(f, d.freq[i]);
        return f;
    }

    private synchronized int uses(String w) { Integer n = learned.get(w); return n == null ? 0 : n; }

    /** كلمة نعرفها: من المعجم، أو كتبها المستخدم مرارًا، أو أضافها بنفسه. */
    boolean known(String word) {
        boolean a = isArabic(word);
        return uses(word) >= TRUST || inDict(norm(word, a), a);
    }

    // ———————————————————— الكلمة التالية ————————————————————

    /** الكلمة المتوقعة بعد ما كُتب: ما تعلّمه من كتابتك أولًا، ثم العبارات الشائعة، ثم الإحصاء. */
    private void nextWords(String prev, String prev2, boolean arabic, Map<String, Integer> score) {
        String p1 = prev == null || prev.isEmpty() ? START : prev;
        String p2 = prev2 == null || prev2.isEmpty() ? START : prev2;
        synchronized (this) {
            String th = p2 + "\u0001" + p1 + "\u0001";
            for (Map.Entry<String, Integer> e : tri.entrySet())
                if (e.getKey().startsWith(th)) mine(score, e.getKey().substring(th.length()), 400 + e.getValue() * 160, arabic);
            String head = p1 + "\u0001";
            for (Map.Entry<String, Integer> e : pairs.entrySet())
                if (e.getKey().startsWith(head)) mine(score, e.getKey().substring(head.length()), 200 + e.getValue() * 100, arabic);
        }
        HashMap<String, HashMap<String, Integer>> b = baseNext;
        String n1 = START.equals(p1) ? START : norm(p1, arabic);
        String n2 = START.equals(p2) ? START : norm(p2, arabic);
        HashMap<String, Integer> t3 = b.get(n2 + "\u0001" + n1);
        if (t3 != null) for (Map.Entry<String, Integer> e : t3.entrySet())
            if (isArabic(e.getKey()) == arabic) score.merge(e.getKey(), 150 + e.getValue() * 40, Integer::sum);
        HashMap<String, Integer> t2 = b.get(n1);
        if (t2 != null) for (Map.Entry<String, Integer> e : t2.entrySet())
            if (isArabic(e.getKey()) == arabic) score.merge(e.getKey(), 60 + e.getValue() * 20, Integer::sum);
        if (!arabic) return;
        String st = statNext.get(n1);
        if (st == null) return;
        for (String x : st.split(" ")) {
            int c = x.lastIndexOf(':');
            if (c > 0) score.merge(x.substring(0, c), 20 + Math.min(180, Integer.parseInt(x.substring(c + 1)) / 2), Integer::sum);
        }
    }

    /** ما تعلّمه من كتابتك يُقترح إن كان كلمة معروفة، لا خطأً كُتب مرة. */
    private void mine(Map<String, Integer> score, String w, int s, boolean arabic) {
        if (isArabic(w) == arabic && known(w)) score.merge(w, s, Integer::sum);
    }

    // ———————————————————— الاقتراحات ————————————————————

    /** أفضل ثلاث كلمات تبدأ بما كُتب، أو أقرب الكلمات إن كان فيه خطأ، أو الكلمة التالية إن لم يُكتب شيء. */
    List<String> suggest(String prefix, String prev, String prev2, boolean arabic) {
        LinkedHashMap<String, Integer> score = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> next = new LinkedHashMap<>();
        nextWords(prev, prev2, arabic, next);
        if (prefix.isEmpty()) return top(next, null);
        String np = norm(prefix, arabic);
        if (np.isEmpty()) return new ArrayList<>();
        // الكلمات المتوقعة في هذا الموضع التي تبدأ بما كُتب تتقدّم على غيرها
        for (Map.Entry<String, Integer> e : next.entrySet())
            if (norm(e.getKey(), arabic).startsWith(np)) score.merge(e.getKey(), 700 + e.getValue(), Integer::sum);
        synchronized (this) {
            for (Map.Entry<String, Integer> e : learned.entrySet()) {
                String w = e.getKey();
                if (isArabic(w) != arabic || w.length() < prefix.length() || !norm(w, arabic).startsWith(np)) continue;
                if (known(w)) score.merge(w, 640 + Math.min(20, e.getValue()) * 40, Math::max);
            }
        }
        Dict d = arabic ? ar : en;
        if (d == null) return top(score, prefix);
        int i = Arrays.binarySearch(d.norm, np);
        if (i < 0) i = -i - 1;
        while (i > 0 && d.norm[i - 1].equals(np)) i--;
        for (; i < d.norm.length && d.norm[i].startsWith(np); i++) {
            Integer old = score.get(d.word[i]);
            int s = d.freq[i] + (d.norm[i].length() == np.length() ? 120 : 0);
            if (old == null || old < s) score.put(d.word[i], old == null ? s : old + s / 4);
            else score.put(d.word[i], old + s / 4);
        }
        // ما كُتب ليس كلمة معروفة: البدائل القريبة تظهر مع ما يكمله، وتتقدّم حين لا يكمله شيء
        boolean direct = has(d, np) || uses(prefix) >= TRUST;
        if (np.length() >= 3 && (!direct || score.size() < 3)) {
            boolean dead = score.isEmpty();
            List<Fix> near = fixes(d, np, arabic, 1.05f, next);
            // الكلفة الأعلى (خطآن) لا تُحسب إلا إن لم يوجد بديل بخطأ واحد
            if (dead && near.isEmpty()) near = fixes(d, np, arabic, 2.1f, next);
            for (Fix f : near) {
                int s = f.score(np);
                score.merge(f.word, dead ? s : s - 150, Math::max);
            }
        }
        return top(score, prefix);
    }

    private static final class Fix {
        String word; float cost; int freq, ctx; boolean whole;
        int score(String np) { return (int) (freq + ctx - cost * 260 + (whole ? 90 : 0)); }
    }

    // حروف يكثر الخلط بينها نطقًا أو رسمًا، وصفوف اللوحة لمعرفة الحروف المتجاورة
    private static final String[] ALIKE = {"ضظ", "ظذ", "ذز", "ذد", "ضد", "صس", "ثس", "ثت", "تط", "قغ", "قك", "هح", "حخ", "جح", "جخ", "عغ", "ءا", "اع", "يء", "وء", "سش", "صض", "طظ", "فق", "رز", "دذ", "بت", "نت", "ae", "ei", "ou", "iy", "ck", "sz", "kq"};
    private static final String[] AR_ROWS = {"ضصقفغعهخحج", "شسيبلاتنمك", "ظطذدزروثه"}, EN_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};

    private static float swapCost(char a, char b, boolean arabic) {
        if (a == b) return 0;
        for (String s : ALIKE) if (s.indexOf(a) >= 0 && s.indexOf(b) >= 0) return 0.6f;
        String[] rows = arabic ? AR_ROWS : EN_ROWS;
        int ra = -1, ca = 0, rb = -1, cb = 0;
        for (int r = 0; r < 3; r++) {
            int x = rows[r].indexOf(a), y = rows[r].indexOf(b);
            if (x >= 0) { ra = r; ca = x; }
            if (y >= 0) { rb = r; cb = y; }
        }
        if (ra >= 0 && rb >= 0 && Math.abs(ra - rb) <= 1 && Math.abs(ca - cb) <= 1) return 0.75f;
        return 1f;
    }

    /**
     * أقرب كلمات المعجم إلى ما كُتب: حرف خطأ أو ناقص أو زائد أو حرفان مقلوبان.
     * الكلمة الأطول تُقبل أيضًا، فيظهر البديل قبل أن تكتمل الكلمة.
     */
    private List<Fix> fixes(Dict d, String np, boolean arabic, float max, Map<String, Integer> next) {
        int n = np.length();
        if (n <= 4) max = Math.min(max, 1.05f);
        ArrayList<Fix> out = new ArrayList<>();
        float[][] sub = new float[n][128];
        // كلفة كل حرف تُحسب مرة، فالمرور على المعجم كله سريع
        for (float[] r : sub) Arrays.fill(r, -1f);
        float[] pp = new float[n + 1], p = new float[n + 1], c = new float[n + 1], t;
        for (int k = 0; k < d.norm.length; k++) {
            String w = d.norm[k];
            int m = w.length();
            if (m < n - 2 || m > n + 6) continue;
            for (int i = 0; i <= n; i++) p[i] = i;
            float best = Float.MAX_VALUE; // أقل كلفة حين ينتهي ما كُتب عند حرف من الكلمة
            float bestTail = 0;
            boolean cut = false;
            for (int j = 1; j <= m; j++) {
                char wc = w.charAt(j - 1);
                c[0] = j;
                float low = c[0];
                for (int i = 1; i <= n; i++) {
                    char tc = np.charAt(i - 1);
                    float s;
                    int h = wc & 127;
                    if (tc == wc) s = 0; else { s = sub[i - 1][h]; if (s < 0) s = sub[i - 1][h] = swapCost(tc, wc, arabic); }
                    float del = i > 1 && np.charAt(i - 2) == tc ? 0.5f : 1f; // حرف مكرر زائد
                    float v = Math.min(p[i - 1] + s, Math.min(p[i] + 0.9f, c[i - 1] + del));
                    if (i > 1 && j > 1 && tc == w.charAt(j - 2) && np.charAt(i - 2) == wc) v = Math.min(v, pp[i - 2] + 0.7f);
                    c[i] = v;
                    if (v < low) low = v;
                }
                if (j == m || j >= n - 1) {
                    float tail = (m - j) * 0.12f;
                    if (c[n] + tail < best + bestTail) { best = c[n]; bestTail = tail; }
                }
                t = pp; pp = p; p = c; c = t;
                if (low > max) { cut = true; break; }
            }
            if (cut && best > max || best > max) continue;
            Fix f = new Fix();
            f.word = d.word[k]; f.freq = d.freq[k]; f.whole = bestTail == 0;
            f.cost = best + bestTail + (np.charAt(0) != w.charAt(0) ? 0.35f : 0);
            Integer x = next.get(f.word);
            f.ctx = x == null ? 0 : Math.min(300, 120 + x / 3);
            out.add(f);
        }
        Collections.sort(out, (a, b) -> b.score(np) - a.score(np));
        return out.size() > 8 ? new ArrayList<>(out.subList(0, 8)) : out;
    }

    /**
     * التصحيح التلقائي عند المسافة: يعيد الكلمة الصحيحة، أو null إن كانت المكتوبة معروفة
     * أو لم يكن البديل واضحًا.
     */
    String correct(String word, String prev, String prev2) {
        boolean arabic = isArabic(word);
        String np = norm(word, arabic);
        Dict d = arabic ? ar : en;
        if (d == null || np.length() < 3 || known(word)) return null;
        if (!arabic && Character.isUpperCase(word.charAt(0))) return null; // أسماء
        LinkedHashMap<String, Integer> next = new LinkedHashMap<>();
        nextWords(prev, prev2, arabic, next);
        Fix a = null, b = null;
        for (Fix f : fixes(d, np, arabic, 1.05f, next)) {
            if (!f.whole) continue;
            if (a == null) a = f;
            else if (b == null && !norm(f.word, arabic).equals(norm(a.word, arabic))) b = f;
        }
        if (a == null || a.freq + a.ctx < 300 || a.cost > (np.length() < 5 ? 0.8f : 1.05f)) return null;
        if (b != null && a.score(np) - b.score(np) < 40) return null; // بديلان متقاربان: الاختيار للكاتب
        return a.word;
    }

    // ———————————————————— الكتابة بالسحب المتصل ————————————————————

    private static final int PTS = 24;

    private static float[] resample(float[] xs, float[] ys, int n) {
        float len = 0;
        for (int i = 1; i < n; i++) len += Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
        float[] out = new float[PTS * 2];
        float step = len / (PTS - 1), acc = 0, want = 0;
        int o = 0;
        for (int i = 1; i < n && o < PTS; i++) {
            float s = (float) Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
            while (o < PTS && s > 0 && want <= acc + s) {
                float f = (want - acc) / s;
                out[2 * o] = xs[i - 1] + f * (xs[i] - xs[i - 1]);
                out[2 * o + 1] = ys[i - 1] + f * (ys[i] - ys[i - 1]);
                o++; want += step;
            }
            acc += s;
        }
        for (; o < PTS; o++) { out[2 * o] = xs[n - 1]; out[2 * o + 1] = ys[n - 1]; }
        return out;
    }

    /** أقرب كلمات المعجم إلى مسار الإصبع. keys: مركز كل حرف {x, y}، وkw عرض المفتاح. */
    List<String> glide(float[] xs, float[] ys, int n, Map<Character, float[]> keys, float kw, String prev, String prev2, boolean arabic) {
        Dict d = arabic ? ar : en;
        if (d == null || n < 2) return new ArrayList<>();
        float[] path = resample(xs, ys, n);
        float plen = 0;
        for (int i = 1; i < n; i++) plen += Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
        LinkedHashMap<String, Integer> next = new LinkedHashMap<>();
        nextWords(prev, prev2, arabic, next);
        HashMap<String, Integer> mineUses;
        synchronized (this) { mineUses = new HashMap<>(learned); }
        ArrayList<Object[]> best = new ArrayList<>();
        float[] tx = new float[32], ty = new float[32];
        ArrayList<String> extra = new ArrayList<>();
        for (Map.Entry<String, Integer> e : mineUses.entrySet())
            if (e.getValue() >= TRUST && isArabic(e.getKey()) == arabic && !has(d, norm(e.getKey(), arabic))) extra.add(e.getKey());
        int total = d.word.length + extra.size();
        for (int k = 0; k < total; k++) {
            boolean own = k >= d.word.length;
            String word = own ? extra.get(k - d.word.length) : d.word[k], w = own ? norm(word, arabic) : d.norm[k];
            if (w.length() < 2 || w.length() > 28) continue;
            // للحرف زره هو إن وُجد (ة غير ه)، وإلا زر أصله (أ ← ا)
            String raw = word.length() == w.length() ? word : w;
            float[] a = keyOf(keys, raw, w, 0), z = keyOf(keys, raw, w, w.length() - 1);
            if (a == null || z == null) continue;
            if (Math.hypot(a[0] - xs[0], a[1] - ys[0]) > 1.15f * kw || Math.hypot(z[0] - xs[n - 1], z[1] - ys[n - 1]) > 1.25f * kw) continue;
            int m = 0;
            float wl = 0;
            boolean bad = false;
            for (int i = 0; i < w.length(); i++) {
                char ch = w.charAt(i);
                float[] q = keyOf(keys, raw, w, i);
                if (q == null) { if (ch == 'ء' || ch == '\'') continue; bad = true; break; }
                if (m > 0 && tx[m - 1] == q[0] && ty[m - 1] == q[1]) continue;
                if (m > 0) wl += Math.hypot(q[0] - tx[m - 1], q[1] - ty[m - 1]);
                tx[m] = q[0]; ty[m++] = q[1];
            }
            if (bad || m < 2 || wl < plen * 0.6f - kw || wl > plen * 1.35f + kw) continue;
            float[] tpl = resample(tx, ty, m);
            float dist = 0;
            for (int i = 0; i < PTS; i++) dist += Math.hypot(tpl[2 * i] - path[2 * i], tpl[2 * i + 1] - path[2 * i + 1]);
            dist /= PTS * kw;
            if (dist > 1.1f) continue;
            Integer x = next.get(word), u = mineUses.get(word);
            float s = (own ? 420 : d.freq[k]) - dist * 620 + (x == null ? 0 : Math.min(160, 60 + x / 4)) + (u == null ? 0 : Math.min(120, u * 12));
            best.add(new Object[]{word, s});
        }
        Collections.sort(best, (p, q) -> Float.compare((Float) q[1], (Float) p[1]));
        ArrayList<String> out = new ArrayList<>();
        for (Object[] o : best) { if (!out.contains(o[0])) out.add((String) o[0]); if (out.size() == 4) break; }
        return out;
    }

    private static float[] keyOf(Map<Character, float[]> keys, String raw, String norm, int i) {
        float[] k = keys.get(raw.charAt(i));
        return k != null ? k : keys.get(norm.charAt(i));
    }

    // ———————————————————— التعلّم والحفظ ————————————————————

    private static List<String> top(Map<String, Integer> score, String typed) {
        ArrayList<Map.Entry<String, Integer>> list = new ArrayList<>(score.entrySet());
        Collections.sort(list, (a, b) -> b.getValue() - a.getValue());
        ArrayList<String> out = new ArrayList<>(3);
        for (Map.Entry<String, Integer> e : list) {
            if (typed != null && e.getKey().equals(typed) && list.size() > 3) continue;
            // رسم آخر نادر للكلمة نفسها (المدرسه) لا يأخذ خانة من بديل نافع
            boolean dup = typed != null && score.containsKey(typed) && !e.getKey().equals(typed)
                    && norm(typed, isArabic(typed)).equals(norm(e.getKey(), isArabic(typed))) && score.get(typed) - e.getValue() > 90;
            for (String o : out) dup |= norm(o, isArabic(o)).equals(norm(e.getKey(), isArabic(o))) && score.get(o) - e.getValue() > 90;
            if (dup) continue;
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

    /** كلمة أكّدها المستخدم بنفسه: أضافها من الإعدادات، أو أعادها بعد تصحيحها. */
    synchronized void trust(String word) {
        if (word == null || word.trim().length() < 2) return;
        learned.merge(word.trim(), TRUST, Integer::sum);
        dirty = true;
    }

    /** يحذف كلمة بعينها وكل ما ارتبط بها. */
    synchronized void forget(String word) {
        learned.remove(word);
        drop(pairs, word);
        drop(tri, word);
        dirty = true;
    }

    private static void drop(HashMap<String, Integer> m, String word) {
        m.keySet().removeIf(k -> new HashSet<>(Arrays.asList(k.split("\u0001"))).contains(word));
    }

    /** الكلمات المتعلَّمة، والتي ليست في المعجم أولًا لأن الأخطاء بينها، ثم الأكثر استعمالًا. */
    List<String> learnedWords() {
        ArrayList<Map.Entry<String, Integer>> l = new ArrayList<>();
        synchronized (this) { for (Map.Entry<String, Integer> e : learned.entrySet()) l.add(new java.util.AbstractMap.SimpleEntry<>(e)); }
        HashMap<String, Boolean> in = new HashMap<>();
        for (Map.Entry<String, Integer> e : l) { boolean a = isArabic(e.getKey()); in.put(e.getKey(), inDict(norm(e.getKey(), a), a)); }
        Collections.sort(l, (a, b) -> {
            boolean x = in.get(a.getKey()), y = in.get(b.getKey());
            return x != y ? (x ? 1 : -1) : b.getValue() - a.getValue();
        });
        ArrayList<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : l) out.add(e.getKey());
        return out;
    }

    synchronized void forgetAll() {
        learned.clear(); pairs.clear(); tri.clear(); dirty = true; save();
    }

    private static void trim(HashMap<String, Integer> m) {
        m.values().removeIf(v -> v <= 1);
    }

    private File file() { return new File(ctx.getFilesDir(), "learned.txt"); }

    private void loadLearned() {
        File f = file();
        if (!f.exists()) return;
        try (InputStream in = new FileInputStream(f)) { read(in); } catch (Exception ignored) { }
    }

    /** يضم الكلمات من ملف إلى الموجود؛ يعيد عدد الكلمات المقروءة. */
    synchronized int read(InputStream in) throws java.io.IOException {
        int n = 0;
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = r.readLine()) != null) {
            String[] p = line.split("\t");
            try {
                if (p.length == 3 && "w".equals(p[0])) { learned.merge(p[1], Integer.parseInt(p[2]), Math::max); n++; }
                else if (p.length == 4 && "p".equals(p[0])) pairs.merge(p[1] + "\u0001" + p[2], Integer.parseInt(p[3]), Math::max);
                else if (p.length == 5 && "t".equals(p[0])) tri.merge(p[1] + "\u0001" + p[2] + "\u0001" + p[3], Integer.parseInt(p[4]), Math::max);
            } catch (NumberFormatException ignored) {
            }
        }
        return n;
    }

    synchronized void write(OutputStream out) throws java.io.IOException {
        Writer w = new OutputStreamWriter(out, StandardCharsets.UTF_8);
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
        w.flush();
    }

    synchronized void markDirty() { dirty = true; }

    synchronized void save() {
        if (!dirty) return;
        // إلى ملف مؤقت ثم يُستبدل، فلا تضيع الكلمات إن انقطع الحفظ
        File tmp = new File(ctx.getFilesDir(), "learned.tmp");
        try {
            try (OutputStream o = new FileOutputStream(tmp)) { write(o); }
            if (tmp.renameTo(file())) dirty = false;
        } catch (Exception ignored) {
        }
    }

    synchronized int learnedCount() { return learned.size(); }
}
