package com.almaateeq.kiboardi;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.inputmethod.InputMethodManager;

/** شاشة شفافة لا تُرى: تفتح قائمة لوحات المفاتيح من النتوء ثم تُغلق نفسها. */
public final class PickActivity extends Activity {
    private boolean shown;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        h.postDelayed(this::finish, 15000);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && !shown) {
            shown = true;
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
            else finish();
        } else if (!focus && shown) {
            // ظهرت القائمة فوقها؛ تُغلق بعد لحظة
            h.postDelayed(this::finish, 400);
        } else if (focus) {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
