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

        Key(String label, String text, int code, float w) {
            this.label = label; this.text = text; this.code = code; this.w = w;
        }
        boolean isLetter() { return code == 0 && text != null; }
    }

    static Key k(String s) { return new Key(s, s, 0, 1f); }
    static Key k(String s, String... alts) { Key x = new Key(s, s, 0, 1f); x.alts = alts; return x; }
    static Key f(String label, int code, float w) { return new Key(label, null, code, w); }

    static List<List<Key>> arabic() {
        List<List<Key>> rows = new ArrayList<>();
        String[] d = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠", "-"};
        String[] e = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "_"};
        String[] r1 = {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"};
        List<Key> a = new ArrayList<>();
        for (int i = 0; i < r1.length; i++) a.add(k(r1[i], d[i], e[i]));
        alt(a, "ه", "١", "1", "ة", "ھ");
        alt(a, "ج", "-", "_", "چ");
        alt(a, "ف", "٥", "5", "ڤ");
        alt(a, "ق", "٤", "4", "ڨ");
        rows.add(a);
        List<Key> b = new ArrayList<>();
        for (String s : new String[]{"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"}) b.add(k(s));
        alt(b, "ي", "ئ", "ى", "ی");
        alt(b, "ب", "پ");
        alt(b, "ل", "لا", "لأ", "لإ", "لآ");
        alt(b, "ا", "أ", "إ", "آ", "ء", "ٱ");
        alt(b, "ك", "گ", "ک");
        rows.add(b);
        List<Key> c = new ArrayList<>();
        for (String s : new String[]{"ذ", "ء", "ؤ", "ر", "ى", "ة", "و", "ز", "ظ", "د"}) c.add(k(s));
        alt(c, "ء", "أ", "إ", "ئ", "ؤ");
        alt(c, "ى", "ئ", "ي");
        alt(c, "ة", "ه");
        alt(c, "و", "ؤ");
        alt(c, "ز", "ژ");
        c.add(f("", DEL, 1f));
        rows.add(c);
        List<Key> s = new ArrayList<>();
        // زر اللغة بعد المسافة، بعيدًا عن كرة أندرويد في أسفل اليسار
        s.add(f("?123", SYM, 1.5f));
        s.add(f("", SWITCH, 1f)); // تبديل لوحة المفاتيح تحت كرة أندرويد تمامًا
        s.add(k("،", "؛", "؟", "!", ",", ":", "\""));
        s.add(f("العربية", SPACE, 3.5f));
        s.add(f("", LANG, 1.5f));
        s.add(k(".", "؟", "!", "…", ":", "'", "\"", "-"));
        s.add(f("", ENTER, 1.5f));
        rows.add(s);
        return rows;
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
        s.add(f("English", SPACE, 3.5f));
        s.add(f("", LANG, 1.5f));
        s.add(k(".", ",", "?", "!", "'", "\"", ":", ";", "-"));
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
