package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** بطاقة تظهر مكان الحروف بعد انتهاء التجربة: شراء النسخة الكاملة، أو الانتقال إلى لوحة أخرى. */
final class Paywall {
    static View keyboardCard(InputMethodService s) {
        float dp = s.getResources().getDisplayMetrics().density;
        Typeface bold;
        try { bold = Typeface.createFromAsset(s.getAssets(), "fonts/tajawal-700.ttf"); }
        catch (Exception e) { bold = Typeface.DEFAULT_BOLD; }
        LinearLayout box = new LinearLayout(s);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        int p = (int) (18 * dp);
        box.setPadding(p, p, p, p);
        box.setMinimumHeight((int) (230 * dp));
        box.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2A1D12, 0xFF1A120B, 0xFF0B0805}));
        TextView t = new TextView(s);
        t.setText(I18n.t("انتهت التجربة المجانية لكيبوردي (", "Your free trial of Kiboardi has ended (") + Unlock.TRIAL_DAYS + I18n.t(" أيام)\nاشترِ النسخة الكاملة مرة واحدة لتعود اللوحة دائمًا وبلا إعلانات", " days)\nBuy the full version once to bring the keyboard back permanently, with no ads"));
        t.setTextColor(0xFFFFF3DC);
        t.setTextSize(16);
        t.setTypeface(bold);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(4 * dp, 1f);
        box.addView(t);
        box.addView(btn(s, I18n.t("اشترِ النسخة الكاملة", "Buy the full version"), 0xFFF2B632, 0xFF1A120B, bold, dp, v -> {
            Intent i = new Intent(s, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            s.startActivity(i);
        }));
        box.addView(btn(s, I18n.t("انتقل إلى لوحة أخرى", "Switch to another keyboard"), 0xFF3D2C1B, 0xFFFFF3DC, bold, dp, v -> {
            if (!s.switchToPreviousInputMethod()) {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) s.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showInputMethodPicker();
            }
        }));
        return box;
    }

    private static TextView btn(Context c, String s, int bg, int fg, Typeface tf, float dp, View.OnClickListener l) {
        TextView b = new TextView(c);
        b.setText(s);
        b.setTextColor(fg);
        b.setTextSize(16);
        b.setTypeface(tf);
        b.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(14 * dp);
        b.setBackground(d);
        b.setMinHeight((int) (50 * dp));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (10 * dp);
        b.setLayoutParams(lp);
        return b;
    }

    private Paywall() {}
}
