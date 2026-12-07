package com.almaateeq.kiboardi;

import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/** صفوف المفاتيح لكل لغة، وما يظهر عند الضغط المطوّل على كل حرف. */
final class Layouts {
    static final int SHIFT = -1, DEL = -2, ENTER = -3, SYM = -4, LANG = -5, SPACE = -6,
            ABC = -7, MORE = -8, EMOJI = -9, SWITCH = -20, PREV = -10, NEXT = -11, CLEAR = -12, CAT = -13;

    static final class Key {
        final String label;   // ما يُرسم
        final String text;    // ما يُكتب (null للمفاتيح الوظيفية)
        final int code;
        final float w;        // العرض بوحدة المفتاح
        String[] alts;
        int arg;              // رقم الفئة في لوحة الوجوه
        final RectF r = new RectF();
        long releasedAt;      // لتلاشي الوهج بعد الرفع
        boolean down;
        boolean split;        // مفتاح النقطة: نصفه العلوي نقطة، والسفلي يُخفي اللوحة

        Key(String label, String text, int code, float w) {
            this.label = label; this.text = text; this.code = code; this.w = w;
        }
        boolean isLetter() { return code == 0 && text != null; }
    }

    static Key k(String s) { return new Key(s, s, 0, 1f); }
    static Key k(String s, String... alts) { Key x = new Key(s, s, 0, 1f); x.alts = alts; return x; }
    static Key f(String label, int code, float w) { return new Key(label, null, code, w); }

    /**
     * ترتيب لوحة ويندوز العربية (Arabic 101): ض…د في الصف الأول، وش…ط في الثاني، و«لا» زر مستقل،
     * والذال في أول الصف الثالث. أول ما يظهر بالضغط المطوّل هو حرف Shift في ويندوز، ثم الرقم، ثم بقية الأشكال.
     */
    static List<List<Key>> arabic() {
        List<List<Key>> rows = new ArrayList<>();
        // ترتيب الحروف كما في الصورة التي أرسلها: ثلاثة صفوف بعرض الشاشة كاملًا.
        // كل حرف يحمل معه رمز Shift في ويندوز، والأرقام على الصف الأول بالترتيب.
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
        b.add(k("ي", "]", "ئ", "ى", "ی"));
        b.add(k("ب", "[", "پ"));
        b.add(k("ل", "لأ", "لا", "لإ", "لآ"));
        b.add(k("ا", "أ", "إ", "آ", "ء", "ٱ"));
        b.add(k("ت", "\u0640"));
        b.add(k("ن", "،"));
        b.add(k("م", "/"));
        b.add(k("ك", ":", "گ", "ک"));
        rows.add(b);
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
        c.add(k("ى", "آ", "ئ", "ي"));
        c.add(f("", DEL, 1f));
        rows.add(c);
        List<Key> s = new ArrayList<>();
        // زر تبديل اللوحة في موضع كرة أندرويد، وزر اللغة بعد المسافة
        s.add(f("?123", SYM, 1.5f));
        s.add(f("", SWITCH, 1f));
        // زر اللغة يمين المسافة قريبًا من الوسط، فيبعد عن كرة أندرويد يسارًا وعن سهم الإخفاء يمينًا
        s.add(k("،", "؛", "؟", "!", ",", ":", "\""));
        s.add(f("العربية", SPACE, 4f));
        s.add(f("", LANG, 1.5f));
        Key dot = k(".", "؟", "!", "…", ":", "'", "\"", "-");
        s.add(new Key(dot.label, dot.text, 0, 1.5f));
        s.get(s.size() - 1).alts = dot.alts;
        s.get(s.size() - 1).split = true;
        s.add(f("", ENTER, 1.5f));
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
        List<Key> s = new ArrayList<>();
        s.add(f("?123", SYM, 1.5f));
        s.add(f("", SWITCH, 1f)); // تبديل لوحة المفاتيح تحت كرة أندرويد تمامًا
        s.add(f("English", SPACE, 3f));
        s.add(f("", LANG, 1.5f));
        Key dot = k(".", ",", "?", "!", "'", "\"", ":", ";", "-");
        s.add(new Key(dot.label, dot.text, 0, 1.5f));
        s.get(s.size() - 1).alts = dot.alts;
        s.get(s.size() - 1).split = true;
        s.add(f("", ENTER, 1.5f));
        rows.add(s);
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
        c.add(f(more ? "?123" : "=\\<", MORE, 1.5f));
        String[] r3 = more ? new String[]{"%", "©", "®", "™", "✓", "[", "]"}
                : new String[]{"*", "\"", "'", ":", "؛", "!", "؟"};
        for (String s : r3) c.add(k(s));
        c.add(f("", DEL, 1.5f));
        rows.add(c);
        List<Key> s = new ArrayList<>();
        s.add(f(arabic ? "أبج" : "ABC", ABC, 1.5f));
        s.add(k(arabic ? "،" : ",", "<", ">", "_"));
        s.add(f(arabic ? "العربية" : "English", SPACE, 3.5f));
        s.add(f("", LANG, 1.5f));
        s.add(k(".", "…", "?", "!"));
        s.add(f("", ENTER, 1.5f));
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
