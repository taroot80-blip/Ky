package com.almaateeq.kiboardi;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

/**
 * «النتوء»: زر صغير عائم على حافة الشاشة يظهر حين تكون لوحة أخرى غير كيبوردي هي النشطة.
 * لمسه يفتح قائمة لوحات المفاتيح لتعود إلى كيبوردي، وسحبه يغيّر موضعه.
 */
public final class FloatService extends Service {
    static final String PREF = "float_tab";
    private static final String CHANNEL = "float";

    private WindowManager wm;
    private View sensor, tab;
    private WindowManager.LayoutParams tp;
    private ContentObserver observer;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean imeVisible, imeSeen;
    private int imeBottom;
    private float dp;

    /** يشغّل النتوء إن كان مفعّلًا ومسموحًا بالظهور فوق التطبيقات. */
    static void startIfEnabled(Context c) {
        if (!Prefs.of(c).getBoolean(PREF, false) || !Settings.canDrawOverlays(c) || !Unlock.active(c)) return;
        try {
            Intent i = new Intent(c, FloatService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) {
            // قد يمنع أندرويد التشغيل من الخلفية؛ يعمل حين يُفتح التطبيق أو تُستعمل اللوحة
        }
    }

    static void stop(Context c) { c.stopService(new Intent(c, FloatService.class)); }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        I18n.init(this);
        dp = getResources().getDisplayMetrics().density;
        goForeground();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        addSensor();
        addTab();
        observer = new ContentObserver(h) {
            @Override public void onChange(boolean self) { update(); }
        };
        getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, observer);
        update();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public void onDestroy() {
        if (observer != null) getContentResolver().unregisterContentObserver(observer);
        try { if (sensor != null) wm.removeView(sensor); } catch (Exception ignored) {}
        try { if (tab != null) wm.removeView(tab); } catch (Exception ignored) {}
        super.onDestroy();
    }

    private void goForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, I18n.t("زر الرجوع إلى كيبوردي", "Back to Kiboardi button"), NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification n = b.setSmallIcon(R.drawable.ic_fg)
                .setContentTitle(I18n.t("كيبوردي", "Kiboardi"))
                .setContentText(I18n.t("النتوء يعيدك إلى كيبوردي حين تستعمل لوحة أخرى", "The edge tab takes you back to Kiboardi while you use another keyboard"))
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7, n);
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    /** نافذة شفافة لا تُلمس، تعرف منها هل لوحة المفاتيح ظاهرة وكم ارتفاعها. */
    private void addSensor() {
        sensor = new View(this);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.alpha = 0f;
        sensor.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                imeVisible = in.isVisible(WindowInsets.Type.ime());
                imeBottom = in.getInsets(WindowInsets.Type.ime()).bottom;
                if (imeVisible) imeSeen = true;
                update();
            }
            return in;
        });
        try { wm.addView(sensor, p); } catch (Exception e) { sensor = null; }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void addTab() {
        tab = new TabView(this);
        tp = new WindowManager.LayoutParams((int) (36 * dp), (int) (34 * dp), overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        tp.gravity = Gravity.BOTTOM | Gravity.END;
        tp.x = 0;
        tp.y = Prefs.of(this).getInt("float_y", (int) (getResources().getDisplayMetrics().heightPixels * 0.4f));
        tab.setOnTouchListener(new View.OnTouchListener() {
            float downRaw;
            int downY;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRaw = e.getRawY();
                        downY = tp.y;
                        moved = false;
                        v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - downRaw;
                        if (Math.abs(dy) > 8 * dp) moved = true;
                        if (moved) {
                            tp.y = Math.max(0, (int) (downY - dy));
                            try { wm.updateViewLayout(tab, tp); } catch (Exception ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        if (moved) Prefs.of(FloatService.this).edit().putInt("float_y", tp.y).apply();
                        else tapped();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        return true;
                    default:
                        return false;
                }
            }
        });
        tab.setVisibility(View.GONE);
        try { wm.addView(tab, tp); } catch (Exception e) { tab = null; }
    }

    private long lastTap;
    private final Runnable singleTap = this::openPicker;

    /** لمسة واحدة: الرجوع إلى كيبوردي. لمستان متتاليتان: إعدادات كيبوردي واختياراتها. */
    private void tapped() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastTap < 320) {
            h.removeCallbacks(singleTap);
            lastTap = 0;
            Intent i = new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_FROM_KB, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try { startActivity(i); } catch (Exception ignored) {}
            return;
        }
        lastTap = now;
        h.postDelayed(singleTap, 330);
    }

    /** هل كيبوردي مفعّلة في إعدادات لوحات المفاتيح في أندرويد؟ */
    private boolean imeEnabled() {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm == null) return true;
            for (android.view.inputmethod.InputMethodInfo i : imm.getEnabledInputMethodList())
                if (getPackageName().equals(i.getPackageName())) return true;
            return false;
        } catch (Exception e) { return true; }
    }

    private void openPicker() {
        // كيبوردي مطفأة (مثلًا بعد إعادة التثبيت): تُفتح صفحة تفعيل لوحات المفاتيح مباشرة
        if (!imeEnabled()) {
            Intent s = new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try {
                startActivity(s);
                android.widget.Toast.makeText(this, I18n.t("فعّل «كيبوردي» من هنا، ثم اضغط النتوء مرة أخرى", "Turn on “Kiboardi” (كيبوردي) here, then tap the edge tab again"), android.widget.Toast.LENGTH_LONG).show();
            } catch (Exception ignored) {}
            return;
        }
        // الرجوع المباشر إلى كيبوردي؛ وإلا يُفتح تطبيق كيبوردي وتظهر فيه قائمة اختيار اللوحة
        // بعد الانتقال تُظهر كيبوردي نفسها فورًا في الحقل المفتوح، ولو كانت اللوحة مخفية
        Prefs.of(this).edit().putLong(KiboardService.SHOW_REQ, System.currentTimeMillis()).apply();
        if (Flavor.switchDirect(this)) { h.postDelayed(this::update, 300); return; }
        Intent i = new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_SWITCH, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try { startActivity(i); } catch (Exception ignored) {}
    }

    /** يظهر النتوء إذا كانت اللوحة النشطة غير كيبوردي (ومع ظهور لوحة المفاتيح متى أمكن معرفته). */
    private void update() {
        if (tab == null) return;
        String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        boolean ours = cur != null && cur.startsWith(getPackageName() + "/");
        // ظاهر دائمًا ما دامت اللوحة النشطة غير كيبوردي
        boolean show = !ours;
        if (show) {
            int saved = Prefs.of(this).getInt("float_y", (int) (getResources().getDisplayMetrics().heightPixels * 0.4f));
            int want = imeVisible ? Math.max(saved, imeBottom + (int) (10 * dp)) : saved;
            if (tp.y != want) {
                tp.y = want;
                try { wm.updateViewLayout(tab, tp); } catch (Exception ignored) {}
            }
        }
        int vis = show ? View.VISIBLE : View.GONE;
        if (tab.getVisibility() != vis) {
            tab.setVisibility(vis);
            if (show) {
                tab.setTranslationX(30 * dp);
                tab.animate().translationX(0).setDuration(260).start();
            }
        }
    }

    /** النتوء نفسه: لسان ملتصق بحافة الشاشة عليه لوحة مفاتيح ذهبية. */
    private static final class TabView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float d;

        TabView(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), rad = 12 * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x80000000);
            r.set(2 * d, 3 * d, w + rad, hh);
            c.drawRoundRect(r, rad, rad, p);
            p.setColor(0xF01A120B);
            r.set(0, 0, w + rad, hh - 3 * d);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * d);
            p.setColor(0xFFF2B632);
            c.drawRoundRect(r, rad, rad, p);
            // لوحة مفاتيح صغيرة
            float cx = w / 2f + 2 * d, cy = (hh - 3 * d) / 2f, kw = 17 * d, kh = 11 * d;
            r.set(cx - kw / 2, cy - kh / 2, cx + kw / 2, cy + kh / 2);
            c.drawRoundRect(r, 3 * d, 3 * d, p);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) c.drawCircle(r.left + 3.2f * d + i * 3.5f * d, cy - 2f * d, d, p);
            c.drawRect(cx - 4 * d, cy + 1.6f * d, cx + 4 * d, cy + 2.8f * d, p);
        }
    }
}
