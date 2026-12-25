package com.almaateeq.kiboardi;

import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/** صفوف المفاتيح لكل لغة، وما يظهر عند الضغط المطوّل على كل حرف. */
final class Layouts {
    static final int SHIFT = -1, DEL = -2, ENTER = -3, SYM = -4, LANG = -5, SPACE = -6,
            ABC = -7, MORE = -8, EMOJI = -9, SWITCH = -20, PREV = -10, NEXT = -11, CLEAR = -12, CAT = -13,
            HOST = -21, // خانة فارغة تستضيف الحرف المنقول
            PHRASE = -23, // عبارة من صف العبارات فوق الأشكال
            SHAPES = -22; // زر الأشكال: يفتح صفحة الرموز التي اختارها المستخدم

    /** علامة الريال السعودي المعتمدة (يونيكود U+20C1)، وتُرسم على الزر بخطها المرفق. */
    static final String RIYAL = "\u20C1";

    /** زر الوجوه في الركن الأيسر؛ وتبديل اللوحات بالضغط المطوّل على المسافة. */
    static final String FACE = "😊";

    static final class Key {
        final String label;   // ما يُرسم
        final String text;    // ما يُكتب (null للمفاتيح الوظيفية)
        final int code;
        float w;              // العرض بوحدة المفتاح (يتغير حين ينتقل الزر إلى خانة بعرض آخر)
        String[] alts;
        int arg;              // رقم الفئة في لوحة الوجوه
        final RectF r = new RectF();
        long releasedAt;      // لتلاشي الوهج بعد الرفع
        boolean down;
        boolean split;        // (قديم) مفتاح النقطة المقسوم
        boolean slot;         // خانة يُنقل إليها الحرف: الحروف الثلاثة الصفوف، والخانة الفارغة
        float fromDx, fromDy; // انزلاق الحرف إلى مكانه الجديد بعد التبديل
        long movedAt;

        Key(String label, String text, int code, float w) {
            this.label = label; this.text = text; this.code = code; this.w = w;
        }
        boolean isLetter() { return code == 0 && text != null; }
    }

    static Key k(String s) { return new Key(s, s, 0, 1f); }
    static Key k(String s, String... alts) { Key x = new Key(s, s, 0, 1f); x.alts = alts; return x; }
    static Key f(String label, int code, float w) { return new Key(label, null, code, w); }

    /** الخانة الفارغة (مكان النقطة سابقًا): لا تكتب شيئًا، ويُنقل إليها الحرف ثم يُنقل منها. */
    static Key host(float w) { return new Key("", null, HOST, w); }

    /**
     * الترتيب الافتراضي كما في صورة المستخدم: عشرة أزرار متساوية في كل صف من صفوف الحروف،
     * والمسح آخر الصف الثالث. أول ما يظهر بالضغط المطوّل هو حرف Shift في ويندوز، ثم الرقم، ثم بقية الأشكال.
     */
    static List<List<Key>> arabic() {
        List<List<Key>> rows = new ArrayList<>();
        List<Key> a = new ArrayList<>();
        a.add(k("ض", "\u064E", "١", "1"));
        a.add(k("ص", "\u064B", "٢", "2"));
        a.add(k("ق", "\u064C", "٣", "3", "ڨ"));
        a.add(k("ف", "لإ", "٤", "4", "ڤ"));
        a.add(k("غ", "إ", "٥", "5"));
        a.add(k("ع", "‘", "٦", "6"));
        a.add(k("ه", "÷", "٧", "7", "ة", "ھ"));
        a.add(k("خ", "×", "٨", "8"));
        a.add(k("ح", "؛", "٩", "9"));
        a.add(k("ج", "<", "٠", "0", "چ"));
        rows.add(a);
        List<Key> b = new ArrayList<>();
        b.add(k("ش", "\u0650"));
        b.add(k("س", "\u064D"));
        b.add(k("ي", "ى", "ئ", "]"));
        b.add(k("ب", "[", "پ"));
        b.add(k("ل", "لأ", "لا", "لإ", "لآ"));
        b.add(k("ا", "أ", "إ", "آ", "ء", "ٱ"));
        b.add(k("ت", "\u0640"));
        b.add(k("ن", "،"));
        b.add(k("م", "/"));
        b.add(k("ك", ":", "گ", "ک"));
        rows.add(b);
        // حرف ى بلا زر مستقل: مكانه الضغط المطوّل على ي
        List<Key> c = new ArrayList<>();
        c.add(k("ظ", "؟"));
        c.add(k("ط", "\""));
        c.add(k("ذ", "\u0651"));
        c.add(k("د", ">", "=", "+"));
        c.add(k("ز", ".", "ژ"));
        c.add(k("ر", "{"));
        c.add(k("و", ",", "ؤ"));
        c.add(k("ث", "\u064F"));
        c.add(k("ة", "’", "ه", "ء"));
        c.add(f("", DEL, 1f));
        rows.add(c);
        rows.add(bottom(true));
        return rows;
    }

    /** الصف الأخير في لوحة الحروف. اللغة تتبدّل بالسحب على المسافة، ومكان زرها القديم ‎.com‎. */
    private static List<Key> bottom(boolean ar) {
        List<Key> s = new ArrayList<>();
        s.add(f(FACE, EMOJI, 1.1f));
        s.add(f(ar ? "#؟" : "#?", SYM, 1.15f));
        s.add(ar ? k("،", "؛", "؟", "!", ",", ":", "\"") : k(",", "?", "!", "'", "\"", ":", ";", "-"));
        s.get(2).w = 0.9f;
        s.add(f("", SPACE, 3.2f));
        Key com = k(".com", "@");
        com.w = 1.2f;
        s.add(com);
        // النصف الأعلى نقطة (والضغط المطوّل «:»)، والنصف الأسفل يُنزل اللوحة
        Key dot = k(".", ":");
        dot.split = true;
        s.add(dot);
        s.add(f("", ENTER, 1.45f));
        return s;
    }

    /**
     * الأقواس وما يشبهها يعكسها النص العربي عند عرضها، فيُكتب المقابل
     * ليظهر في النص الشكل نفسه المرسوم على الزر.
     */
    static String mirror(String s) {
        if (s == null || s.length() != 1) return s;
        String m = "()[]{}<>«»";
        int i = m.indexOf(s.charAt(0));
        return i < 0 ? s : String.valueOf(m.charAt(i ^ 1));
    }

    // ———————————————— أنماط ترتيب الحروف ————————————————
    static final String LAYOUT_KEY = "⌨"; // يظهر في الضغط المطوّل على ل وk ليفتح الأنماط
    static final String[] AR_IDS = {"main", "iphone", "windows", "android", "abc"};
    static final String[] AR_NAMES = {"كيبوردي", "آيفون", "ويندوز", "أندرويد", "أبجدي"};
    static final String[] EN_IDS = {"qwerty", "azerty", "qwertz", "dvorak", "colemak", "abc"};
    static final String[] EN_NAMES = {"QWERTY", "AZERTY", "QWERTZ", "Dvorak", "Colemak", "ABC"};

    private static String[][] arPreset(String id) {
        switch (id) {
            case "iphone": return new String[][]{
                    {"ض", "ص", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"},
                    {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك"},
                    {"ظ", "ط", "ذ", "د", "ز", "ر", "و", "ة", "ث"}};
            case "windows": return new String[][]{
                    {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"},
                    {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"},
                    {"ذ", "ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ"}};
            case "android": return new String[][]{
                    {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"},
                    {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"},
                    {"ذ", "ء", "ؤ", "ر", "ى", "ة", "و", "ز", "ظ", "د"}};
            case "abc": return new String[][]{
                    {"ا", "ب", "ت", "ث", "ج", "ح", "خ", "د", "ذ", "ر"},
                    {"ز", "س", "ش", "ص", "ض", "ط", "ظ", "ع", "غ", "ف"},
                    {"ق", "ك", "ل", "م", "ن", "ه", "و", "ي", "ة", "ئ"}};
            default: return null;
        }
    }

    private static String[][] enPreset(String id) {
        switch (id) {
            case "azerty": return new String[][]{{"a", "z", "e", "r", "t", "y", "u", "i", "o", "p"},
                    {"q", "s", "d", "f", "g", "h", "j", "k", "l", "m"}, {"w", "x", "c", "v", "b", "n"}};
            case "qwertz": return new String[][]{{"q", "w", "e", "r", "t", "z", "u", "i", "o", "p"},
                    {"a", "s", "d", "f", "g", "h", "j", "k", "l"}, {"y", "x", "c", "v", "b", "n", "m"}};
            case "dvorak": return new String[][]{{"p", "y", "f", "g", "c", "r", "l"},
                    {"a", "o", "e", "u", "i", "d", "h", "t", "n", "s"}, {"q", "j", "k", "x", "b", "m", "w", "v", "z"}};
            case "colemak": return new String[][]{{"q", "w", "f", "p", "g", "j", "l", "u", "y"},
                    {"a", "r", "s", "t", "d", "h", "n", "e", "i", "o"}, {"z", "x", "c", "v", "b", "k", "m"}};
            case "abc": return new String[][]{{"a", "b", "c", "d", "e", "f", "g", "h", "i"},
                    {"j", "k", "l", "m", "n", "o", "p", "q", "r"}, {"s", "t", "u", "v", "w", "x", "y", "z"}};
            default: return null;
        }
    }

    /** أشكال الضغط المطوّل للحروف التي لا تظهر مستقلة في الترتيب الأساسي. */
    private static String[] extraAlts(String l) {
        switch (l) {
            case "ء": return new String[]{"أ", "إ", "ؤ", "ئ"};
            case "ؤ": return new String[]{"ء", "و"};
            case "ئ": return new String[]{"ء", "ى", "ي"};
            case "لا": return new String[]{"لأ", "لإ", "لآ"};
            default: return null;
        }
    }

    private static List<List<Key>> fromPreset(List<List<Key>> base, String[][] p, boolean ar) {
        java.util.Map<String, String[]> alts = new java.util.HashMap<>();
        for (int i = 0; i < 3; i++) for (Key x : base.get(i)) if (x.isLetter()) alts.put(x.label, x.alts);
        List<List<Key>> rows = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            List<Key> r = new ArrayList<>();
            if (!ar && i == 2) r.add(f("", SHIFT, 1.5f));
            for (String l : p[i]) {
                Key x = k(l);
                x.alts = alts.containsKey(l) ? alts.get(l) : extraAlts(l);
                r.add(x);
            }
            if (!ar && i == 1 && r.size() == 9) r.add(k("@"));
            if (i == 2) r.add(f("", DEL, ar ? 1f : 1.5f));
            rows.add(r);
        }
        rows.add(base.get(3));
        return rows;
    }

    /** يضيف رمز الأنماط ⌨ إلى آخر أشكال الحرف (ل في العربية وk في الإنجليزية). */
    private static List<List<Key>> withLayoutKey(List<List<Key>> rows, String label) {
        for (int i = 0; i < 3; i++) for (Key x : rows.get(i)) if (label.equals(x.label)) {
            int n = x.alts == null ? 0 : x.alts.length;
            String[] a = new String[n + 1];
            if (n > 0) System.arraycopy(x.alts, 0, a, 0, n);
            a[n] = LAYOUT_KEY;
            x.alts = a;
        }
        return rows;
    }

    static List<List<Key>> arabic(String id) {
        String[][] p = arPreset(id);
        return slots(withLayoutKey(p == null ? arabic() : fromPreset(arabic(), p, true), "ل"));
    }

    static List<List<Key>> english(String id) {
        String[][] p = enPreset(id);
        return slots(withLayoutKey(p == null ? english() : fromPreset(english(), p, false), "k"));
    }

    /** يعلّم الخانات التي يتبادل فيها النقل: حروف الصفوف الثلاثة، والخانة الفارغة، وزر الأشكال، وزرا المسح والإدخال. */
    private static List<List<Key>> slots(List<List<Key>> rows) {
        for (int i = 0; i < rows.size(); i++)
            for (Key x : rows.get(i))
                if ((i < 3 && x.isLetter()) || x.code == HOST || x.code == SHAPES || x.code == DEL || x.code == ENTER) x.slot = true;
        return rows;
    }

    /** صفحة الأشكال: الرموز التي حدّدها المستخدم من صورتيه، بلا أرقام لأن صفها ثابت فوق الحروف. */
    static List<List<Key>> shapes(boolean arabic) {
        List<List<Key>> rows = new ArrayList<>();
        String[][] r = {
                {"@", "#", "$", "%", "&", "*", "-", "+", "(", ")"},
                {"~", "`", "|", "÷", "×", "{", "}", "[", "]", "="},
                {"^", "_", "\\", "<", ">", "!", "\"", "'", ":", ";"}};
        for (int i = 0; i < 3; i++) {
            List<Key> row = new ArrayList<>();
            for (String x : r[i]) row.add(k(x));
            if (i == 2) row.add(f("", DEL, 1.5f));
            rows.add(row);
        }
        // بقية الرموز بالضغط المطوّل على أقربها
        alt(rows.get(0), "@", "©", "®", "™");
        alt(rows.get(0), "$", RIYAL, "﷼", "£", "€", "¥");
        alt(rows.get(0), "*", "•", "✓", "¶");
        alt(rows.get(0), "+", "√", "π", "∆");
        alt(rows.get(0), "-", "–", "—", "…");
        alt(rows.get(2), "^", "°");
        alt(rows.get(2), "\"", "«", "»");
        alt(rows.get(2), ";", "؛");
        List<Key> s = new ArrayList<>();
        s.add(f(FACE, EMOJI, 1.1f));
        s.add(f(arabic ? "أبج" : "ABC", ABC, 1.15f));
        s.add(f("=\\<", MORE, 1.15f));
        s.add(k("/"));
        s.add(k("؟", "?"));
        s.add(f("", SPACE, 2.5f));
        s.add(k(".", ":"));
        s.add(new Key("@.com", "@.com", 0, 1.2f));
        s.add(f("", ENTER, 1.4f));
        rows.add(s);
        return rows;
    }

    /** علامة تشكيل مفردة تُعرض على تطويل حتى تظهر. */
    static String show(String s) {
        if (s != null && s.length() == 1) {
            char ch = s.charAt(0);
            if (ch >= '\u064B' && ch <= '\u0655') return "ـ" + s;
            if (ch == '\u0640') return "ـــ";
        }
        return s;
    }

    static List<List<Key>> english() {
        List<List<Key>> rows = new ArrayList<>();
        String[] r1 = {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"};
        List<Key> a = new ArrayList<>();
        for (int i = 0; i < r1.length; i++) a.add(k(r1[i], String.valueOf((i + 1) % 10)));
        alt(a, "e", "3", "é", "è", "ê", "ë");
        alt(a, "u", "7", "ü", "ú", "ù", "û");
        alt(a, "i", "8", "í", "ì", "î", "ï");
        alt(a, "o", "9", "ö", "ó", "ò", "ô");
        rows.add(a);
        List<Key> b = new ArrayList<>();
        for (String s : new String[]{"a", "s", "d", "f", "g", "h", "j", "k", "l"}) b.add(k(s));
        alt(b, "a", "@", "á", "à", "â", "ä");
        alt(b, "s", "#", "ß");
        alt(b, "d", "$");
        alt(b, "f", "%");
        alt(b, "g", "&");
        alt(b, "h", "-");
        alt(b, "j", "+");
        alt(b, "k", "(");
        alt(b, "l", ")");
        b.add(k("@")); // الصف الثاني تسعة أحرف، فالخانة العاشرة لـ@، و‎.com‎ في الصف الأخير
        rows.add(b);
        List<Key> c = new ArrayList<>();
        c.add(f("", SHIFT, 1.5f));
        for (String s : new String[]{"z", "x", "c", "v", "b", "n", "m"}) c.add(k(s));
        alt(c, "z", "*");
        alt(c, "x", "\"");
        alt(c, "c", "'", "ç");
        alt(c, "v", ":");
        alt(c, "b", ";");
        alt(c, "n", "!", "ñ");
        alt(c, "m", "?");
        c.add(f("", DEL, 1.5f));
        rows.add(c);
        rows.add(bottom(false));
        return rows;
    }

    static List<List<Key>> symbols(boolean more, boolean arabic) {
        List<List<Key>> rows = new ArrayList<>();
        List<Key> a = new ArrayList<>();
        if (!more) {
            String[] w = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
            String[] h = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠"};
            for (int i = 0; i < 10; i++) a.add(arabic ? k(h[i], w[i]) : k(w[i], h[i]));
        } else {
            for (String s : new String[]{"~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"}) a.add(k(s));
        }
        rows.add(a);
        List<Key> b = new ArrayList<>();
        String[] r2 = more ? new String[]{"£", "€", "¥", "﷼", "^", "°", "=", "{", "}", "\\"}
                : new String[]{"@", "#", "$", "%", "&", "-", "+", "(", ")", "/"};
        for (String s : r2) b.add(k(s));
        rows.add(b);
        List<Key> c = new ArrayList<>();
        c.add(f(more ? (arabic ? "#؟" : "#?") : "=\\<", MORE, 1.5f));
        String[] r3 = more ? new String[]{RIYAL, "©", "®", "™", "✓", "[", "]"}
                : new String[]{"*", "\"", "'", ":", "؛", "!", "؟"};
        for (String s : r3) c.add(k(s));
        alt(c, RIYAL, "ريال", "ر.س", "د.ك");
        c.add(f("", DEL, 1.5f));
        rows.add(c);
        List<Key> s = new ArrayList<>();
        s.add(f(FACE, EMOJI, 1.25f));
        s.add(f(arabic ? "أبج" : "ABC", ABC, 1.25f));
        s.add(k(arabic ? "،" : ",", "<", ">", "_"));
        s.add(f("", SPACE, more ? 2.75f : 3.75f));
        if (more) s.add(k("_", "-", "–", "—")); // الشرطة السفلية مكان زر اللغة القديم
        s.add(k(".", "…", "?", "!"));
        s.add(f("", ENTER, 1.75f));
        rows.add(s);
        return rows;
    }

    /** علامات التشكيل كما تُكتب بعد الحرف، والعلامة الأخيرة هي التطويل. */
    static final String[] TASHKEEL = {"َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ْ", "ّ", "ـ"};
    /** الهمزات على الألف والياء والواو، والهمزة المفردة، وهمزة الوصل، والهمزة فوق الحرف. */
    static final String[] HAMZA = {"أ", "إ", "آ", "ء", "ئ", "ؤ", "ٱ", "\u0654"};
    static final String[] DIGITS_AR = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠"};
    static final String[] DIGITS_EN = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    static final String[] TASHKEEL_NAMES = {"فتحة", "تنوين فتح", "ضمة", "تنوين ضم", "كسرة", "تنوين كسر", "سكون", "شدة", "تطويل"};

    static final String[] EMOJI_CATS = {"😀", "❤️", "🌿", "⭐"};
    static final String[][] EMOJIS = {
        ("😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😜 🤪 😝 🤗 🤭 🤫 🤔 🤐 🤨 😐 "
        + "😑 😶 😏 😒 🙄 😬 😮‍💨 🤥 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 "
        + "😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠").split(" "),
        ("❤️ 🧡 💛 💚 💙 💜 🤎 🖤 🤍 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 👍 👎 👌 ✌️ 🤞 🤝 🙏 👏 🙌 👐 🤲 💪 ✋ 🤚 "
        + "👋 🤙 👆 👇 👈 👉 ☝️ ✍️ 💯 ✅ ❌ ⭕ ❗ ❓ 💬 👀").split(" "),
        ("🌿 🌱 🌴 🌵 🌷 🌹 🌸 🌺 🌻 🌼 🍀 🍁 🍂 🌙 ⭐ 🌟 ☀️ ⛅ 🌧️ ⛈️ ❄️ 🌊 🔥 💧 🐪 🐎 🐑 🐄 🐓 🕊️ 🐟 🐈 "
        + "🍎 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥕 🌽 🍞 🧀 🍗 🍖 🍔 🍕 🍚 🍛 🍲 🥗 🍰 🎂 🍫 🍬 ☕ 🍵").split(" "),
        ("⭐ 🕌 🕋 📿 📖 📚 ✏️ 📝 📌 📎 🔍 💡 📱 💻 ⌚ 📷 🎁 🎉 🎊 🏆 🥇 ⚽ 🏀 🚗 ✈️ 🏠 🏫 🕰️ ⏰ 📅 💰 🔑 "
        + "🔒 🔔 📢 🎤 🎧 🎵 ⚠️ 🚫 ♻️ 🔴 🟢 🔵 🟡 ⬆️ ⬇️ ⬅️ ➡️ 🔝 🆗 🆕 🇰🇼 🇸🇦").split(" ")
    };

    private static void alt(List<Key> row, String label, String... alts) {
        for (Key x : row) if (label.equals(x.label)) { x.alts = alts; return; }
    }

    private Layouts() {}
}
