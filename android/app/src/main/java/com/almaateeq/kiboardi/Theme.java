package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.res.Configuration;

/** أربعة أشكال للوحة: الذهبي والتسويقي، لكل منهما ليلي ونهاري. */
final class Theme {
    final String id, name;
    final boolean dark;
    final int bg1, bg2, bg3, pattern;   // تدرج الخلفية والنقش
    final int bar1, bar2, barIcon;      // شريط الأدوات
    final int accent;                   // لون الإبراز: الوهج والمختار وزر اللغة
    final int key, func, keyOn, border, shadow;
    final int text, textDim;
    final int enter, enterText;
    final int popup;                    // فقاعة الحرف وقائمة البدائل
    final int mark;                     // لون علامات التشكيل

    private Theme(String id, String name, boolean dark, int bg1, int bg2, int bg3, int pattern,
                  int bar1, int bar2, int barIcon, int accent, int key, int func, int keyOn, int border, int shadow,
                  int text, int textDim, int enter, int enterText, int popup, int mark) {
        this.id = id; this.name = name; this.dark = dark;
        this.bg1 = bg1; this.bg2 = bg2; this.bg3 = bg3; this.pattern = pattern;
        this.bar1 = bar1; this.bar2 = bar2; this.barIcon = barIcon; this.accent = accent;
        this.key = key; this.func = func; this.keyOn = keyOn; this.border = border; this.shadow = shadow;
        this.text = text; this.textDim = textDim; this.enter = enter; this.enterText = enterText;
        this.popup = popup; this.mark = mark;
    }

    static final Theme GOLD_NIGHT = new Theme("gold_night", "ذهبي ليلي", true,
            0xFF2A1D12, 0xFF1A120B, 0xFF0B0805, 0x10F2B632,
            0xFF140E09, 0xFF1A120B, 0xFFFFF3DC, 0xFFF2B632,
            0xFF2A1D12, 0xFF3D2C1B, 0xFF5A4220, 0xFFF2B632, 0xA6000000,
            0xFFFFF3DC, 0xB3FFF3DC, 0xFFF2B632, 0xFF1A120B, 0xFF3D2C1B, 0xFFF2B632);

    static final Theme GOLD_DAY = new Theme("gold_day", "ذهبي نهاري", false,
            0xFFFFFBF2, 0xFFF8EEDB, 0xFFF1E2C3, 0x1AB8862A,
            0xFFFFF8EA, 0xFFFBF0DA, 0xFF3A2A14, 0xFFC8901E,
            0xFFFFFFFF, 0xFFF3E6C9, 0xFFF2D58C, 0xFFD9B565, 0x38A07A30,
            0xFF2A1D12, 0x992A1D12, 0xFFF2B632, 0xFF1A120B, 0xFFFFFFFF, 0xFFB07A10);

    static final Theme TASWEEQ_DAY = new Theme("tasweeq_day", "تسويق نهاري", false,
            0xFFF6F7F5, 0xFFF1F4F1, 0xFFE9EFEA, 0x1424553F,
            0xFF173A2B, 0xFF24553F, 0xFFFFFFFF, 0xFF24553F,
            0xFFFFFFFF, 0xFFE9F1EC, 0xFFDCEBE2, 0xFFC9D8CF, 0x2E173A2B,
            0xFF1D2622, 0xFF66736C, 0xFFC8963E, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF24553F);

    static final Theme TASWEEQ_NIGHT = new Theme("tasweeq_night", "تسويق ليلي", true,
            0xFF173A2B, 0xFF10291F, 0xFF0A1A13, 0x14DCEBE2,
            0xFF173A2B, 0xFF24553F, 0xFFEEF5F0, 0xFFC8963E,
            0xFF1C3A2D, 0xFF24553F, 0xFF2F6B4F, 0xFF3F7A5E, 0xA6000000,
            0xFFEEF5F0, 0xB3DCEBE2, 0xFFC8963E, 0xFFFFFFFF, 0xFF24553F, 0xFFE7C27A);

    static final Theme[] ALL = {GOLD_NIGHT, GOLD_DAY, TASWEEQ_NIGHT, TASWEEQ_DAY};

    static Theme byId(String id) {
        for (Theme t : ALL) if (t.id.equals(id)) return t;
        return GOLD_NIGHT;
    }

    /** الشكل المختار، ومع «التبديل التلقائي» يُؤخذ ليليّه أو نهاريّه حسب وضع الهاتف. */
    static Theme current(Context c) {
        Theme t = byId(Prefs.of(c).getString("theme", GOLD_NIGHT.id));
        if (Unlock.themeLocked(c, t)) t = t.dark ? GOLD_NIGHT : GOLD_DAY;
        if (!Prefs.get(c, Prefs.AUTO_NIGHT)) return t;
        boolean night = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        boolean gold = t.id.startsWith("gold");
        if (night) return gold ? GOLD_NIGHT : TASWEEQ_NIGHT;
        return gold ? GOLD_DAY : TASWEEQ_DAY;
    }

    static int a(int color, int alpha) { return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24); }
}
