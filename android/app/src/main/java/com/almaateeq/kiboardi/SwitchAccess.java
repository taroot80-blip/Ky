package com.almaateeq.kiboardi;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

/**
 * خدمة «رجوع كيبوردي» في إمكانية الوصول. لا تقرأ الشاشة ولا ما يُكتب؛
 * عملها الوحيد أن تجعل كيبوردي لوحة المفاتيح الحالية حين يُلمس النتوء.
 */
public final class SwitchAccess extends AccessibilityService {
    private static SwitchAccess instance;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}

    static boolean enabled() { return instance != null; }

    static String imeId(Context c) {
        return new ComponentName(c, KiboardService.class).flattenToShortString();
    }

    /** يعيد كيبوردي مباشرة إن أمكن، ويُرجع false إن لم يتيسر ذلك. */
    static boolean switchToKiboardi(Context c) {
        String id = imeId(c);
        if (instance != null && Build.VERSION.SDK_INT >= 30) {
            try {
                if (instance.getSoftKeyboardController().switchToInputMethod(id)) return true;
            } catch (Exception ignored) {
            }
        }
        // طريق ثانٍ لمن منح التطبيق إذن الإعدادات الآمنة من الحاسوب (adb)
        if (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED) {
            try {
                return Settings.Secure.putString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD, id);
            } catch (Exception ignored) {
            }
        }
        return false;
    }
}
