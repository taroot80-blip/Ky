package com.almaateeq.kiboardi;

import android.Manifest;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Layout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/** شاشة التهيئة والإعدادات: ثلاث خطوات للتشغيل، ثم مفاتيح الخيارات وحقل للتجربة. */
public final class MainActivity extends Activity {
    static final String EXTRA_ASK_MIC = "ask_mic";
    static final String EXTRA_SWITCH = "switch_ime";
    /** فُتحت الإعدادات من ترس اللوحة أو من النتوء: يظهر زر «رجوع إلى الكتابة». */
    static final String EXTRA_FROM_KB = "from_kb";
    /** رقم خانة العبارة المطلوب تبديلها. */
    static final String EXTRA_PHRASE = "phrase";
    static final String EXTRA_APPS = "apps";
    private boolean fromKb;
    private TextView backBar;
    /** فُتح التطبيق من النتوء: تظهر قائمة اللوحات، وبعد اختيار كيبوردي يعود المستخدم إلى ما كان فيه. */
    private int switchStage;
    private static final int GOLD = 0xFFF2B632, INK = 0xFF1A120B, RED = 0xFFEF4444;
    // ألوان الشاشة: ليلية داكنة، أو نهارية بلون ورق البردي. CREAM لون النص، وACC لون العناوين، وSEC الأزرار الثانوية
    private static final String LOOK = "ui_look";
    private boolean day;
    private int CREAM = 0xFFFFF3DC, ACC = GOLD, SEC = 0xFF3D2C1B, GREEN = 0xFF22C55E;

    private void pickLook() {
        String v = Prefs.of(this).getString(LOOK, "auto");
        day = "day".equals(v) || "auto".equals(v) && (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (!day) return;
        CREAM = 0xFF2A1F16; ACC = 0xFF7A4F0C; SEC = 0xFFE6D5B3; GREEN = 0xFF3F5F22;
    }

    /** لون النص مخففًا، ويبقى مقروءًا على الورق الفاتح. */
    private int dim(int alpha) { return Theme.a(CREAM, day ? Math.min(255, alpha + 0x38) : alpha); }

    private float dp;
    private Typeface bold, medium;
    private LinearLayout root;
    private TextView[] stepState = new TextView[3];
    private int animIndex;
    private final Swatch[] swatches = new Swatch[4];
    private static final int PICK_FONT = 11, SAVE_WORDS = 12, OPEN_WORDS = 13, PICK_OWNER = 14;
    private TextView fontBtn;

    private String fontLabel() {
        List<String[]> fs = UserFonts.list(this);
        if (fs.isEmpty()) return I18n.t("أضف خطًا من هاتفك: فاطمة أو قمرة (ملف otf أو ttf)", "Add a font from your phone: Fatimah or Qomra (otf or ttf file)");
        StringBuilder b = new StringBuilder("✓ ");
        for (int i = 0; i < fs.size(); i++) b.append(i == 0 ? "" : I18n.t("، ", ", ")).append(fs.get(i)[1]);
        return b.append(I18n.t(" — المس لإضافة خط آخر", " — tap to add another font")).toString();
    }

    /** ينسخ ملف الخط إلى داخل التطبيق ويتحقق أنه خط صالح، ثم يجعله خط الحروف. */
    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == PICK_OWNER) {
            if (result == RESULT_OK && data != null) ownerPicked(data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME));
            return;
        }
        if ((code == SAVE_WORDS || code == OPEN_WORDS) && result == RESULT_OK && data != null && data.getData() != null) {
            wordsFile(code == SAVE_WORDS, data.getData());
            return;
        }
        if (code != PICK_FONT || result != RESULT_OK || data == null || data.getData() == null) return;
        String display = null;
        try (android.database.Cursor cur = getContentResolver().query(data.getData(),
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) display = cur.getString(0);
        } catch (Exception ignored) {
        }
        String name = UserFonts.nameFor(display);
        String file = UserFonts.fileFor(name);
        java.io.File dir = UserFonts.dir(this);
        java.io.File tmp = new java.io.File(dir, "pick.tmp");
        try {
            dir.mkdirs();
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData());
                 java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            Typeface test = Typeface.createFromFile(tmp);
            if (test == null || test == Typeface.DEFAULT) throw new IllegalArgumentException();
            java.io.File dest = new java.io.File(dir, file);
            dest.delete();
            if (!tmp.renameTo(dest)) throw new java.io.IOException();
            UserFonts.add(this, file, name);
            Prefs.of(this).edit().putString("font", "u:" + file).apply();
            fontBtn.setText(fontLabel());
            Toast.makeText(this, I18n.t("أُضيف خط «", "Added the font “") + name + I18n.t("» وصار خط الحروف ✓", "” and set it as the key font ✓"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            tmp.delete();
            Toast.makeText(this, I18n.t("هذا الملف ليس خطًا صالحًا. اختر ملف otf أو ttf", "This file is not a valid font. Choose an otf or ttf file"), Toast.LENGTH_LONG).show();
        }
    }
    private final PathInterpolator easeOut = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        I18n.init(this);
        Prefs.migrate(this);
        pickLook();
        InAppUpdates.attach(this);
        dp = getResources().getDisplayMetrics().density;
        try {
            bold = Typeface.createFromAsset(getAssets(), "fonts/tajawal-700.ttf");
            medium = Typeface.createFromAsset(getAssets(), "fonts/tajawal-500.ttf");
        } catch (Exception e) {
            bold = Typeface.DEFAULT_BOLD;
            medium = Typeface.DEFAULT;
        }
        fromKb = getIntent().getBooleanExtra(EXTRA_FROM_KB, false);
        build();
        backGesture();
        if (getIntent().getBooleanExtra(EXTRA_ASK_MIC, false)) askMic();
        if (getIntent().getBooleanExtra(EXTRA_SWITCH, false)) switchStage = 1;
        if (b == null) phraseFrom(getIntent());
        FloatService.startIfEnabled(this);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra(EXTRA_ASK_MIC, false)) askMic();
        if (i.getBooleanExtra(EXTRA_SWITCH, false)) { switchStage = 1; if (hasWindowFocus()) onWindowFocusChanged(true); }
        fromKb = i.getBooleanExtra(EXTRA_FROM_KB, false);
        phraseFrom(i);
    }

    /** قائمة تطبيقات الهاتف: المس حتى خمسة، والرقم بجوار كل منها ترتيبه، والأول على الزر. */
    private void appsDialog() {
        new Thread(() -> {
            final java.util.List<String[]> all = Apps.installed(this);
            runOnUiThread(() -> { if (!isFinishing()) showApps(all); });
        }).start();
    }

    private void showApps(java.util.List<String[]> all) {
        final java.util.List<String> fav = Apps.list(this);
        final java.util.Set<String> have = new java.util.HashSet<>();
        for (String[] a : all) have.add(a[0]);
        fav.retainAll(have); // ما حُذف من الهاتف يخرج من القائمة
        final int px = (int) (34 * dp), pad = (int) (12 * dp);
        final java.util.HashMap<String, android.graphics.Bitmap> icons = new java.util.HashMap<>();
        final android.widget.BaseAdapter ad = new android.widget.BaseAdapter() {
            @Override public int getCount() { return all.size(); }
            @Override public Object getItem(int i) { return all.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                TextView t = old instanceof TextView ? (TextView) old : text("", 16, medium, CREAM);
                String[] a = all.get(i);
                int n = fav.indexOf(a[0]);
                t.setText(n < 0 ? a[1] : (n + 1) + "  ✓  " + a[1]);
                t.setTextColor(n < 0 ? CREAM : ACC);
                t.setTypeface(n < 0 ? medium : bold);
                t.setPadding(pad, pad / 2, pad, pad / 2);
                t.setGravity(Gravity.CENTER_VERTICAL);
                t.setMinHeight((int) (52 * dp));
                t.setLayoutDirection(I18n.en ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
                if (!icons.containsKey(a[0])) icons.put(a[0], Apps.icon(MainActivity.this, a[0], px));
                android.graphics.drawable.BitmapDrawable d = new android.graphics.drawable.BitmapDrawable(getResources(), icons.get(a[0]));
                d.setBounds(0, 0, px, px);
                t.setCompoundDrawablesRelative(d, null, null, null);
                t.setCompoundDrawablePadding(pad);
                return t;
            }
        };
        android.widget.ListView lv = new android.widget.ListView(this);
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, i, id) -> {
            String pkg = all.get(i)[0];
            if (!fav.remove(pkg)) {
                if (fav.size() >= Apps.MAX) { Toast.makeText(this, I18n.t("خمسة تطبيقات على الأكثر؛ المس واحدًا منها لإزالته", "Five apps at most; tap one of them to remove it"), Toast.LENGTH_SHORT).show(); return; }
                fav.add(pkg);
            }
            ad.notifyDataSetChanged();
        });
        dialog(I18n.t("اختر حتى 5 تطبيقات، والأول يظهر على الزر", "Choose up to 5 apps; the first appears on the button")).setView(lv)
                .setPositiveButton(I18n.t("احفظ", "Save"), (d, k) -> { Apps.save(this, fav); if (fromKb) backToTyping(); })
                .setNegativeButton(I18n.t("إلغاء", "Cancel"), null).show();
    }

    private void phraseFrom(Intent i) {
        if (i.getBooleanExtra(EXTRA_APPS, false)) appsDialog();
        int n = i.getIntExtra(EXTRA_PHRASE, -1);
        if (n >= 0 && n < Phrases.N) phraseForm(n);
    }

    private void phrasesDialog() {
        String[] rows = new String[Phrases.N];
        for (int i = 0; i < rows.length; i++) rows[i] = (i + 1) + ".  " + Phrases.text(this, i);
        dialog(I18n.t("عبارات صفحة الأشكال: المس الخانة لتبديلها", "Phrases on the shapes page: tap a slot to change it"))
                .setItems(rows, (d, i) -> phraseForm(i)).setNegativeButton(I18n.t("إغلاق", "Close"), null).show();
    }

    private void phraseForm(int i) {
        EditText e = field(I18n.t("رمز أو عبارة", "Symbol or phrase"), Phrases.text(this, i));
        dialog(I18n.t("الخانة ", "Slot ") + (i + 1) + I18n.t(" من اليمين", " from the right")).setView(form(e))
                .setPositiveButton(I18n.t("احفظ", "Save"), (d, k) -> {
                    String t = e.getText().toString().trim();
                    if (t.isEmpty()) { Toast.makeText(this, I18n.t("الخانة لا تبقى فارغة", "The slot can’t be left empty"), Toast.LENGTH_SHORT).show(); return; }
                    if (!t.equals(Phrases.text(this, i))) Phrases.set(this, i, t);
                    Toast.makeText(this, I18n.t("حُفظت العبارة ✓", "Phrase saved ✓"), Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(I18n.t("أعد الأصل", "Restore original"), (d, k) -> Phrases.reset(this, i))
                .setNegativeButton(I18n.t("إلغاء", "Cancel"), null).show();
    }

    /** يرجع إلى التطبيق الذي كنت تكتب فيه، واللوحة تظهر من جديد. */
    private void backToTyping() {
        Prefs.of(this).edit().putLong(KiboardService.SHOW_REQ, System.currentTimeMillis()).apply();
        fromKb = false;
        finishAndRemoveTask();
    }

    /** في أندرويد 16 لا يُستدعى onBackPressed، فيُسجَّل الرجوع بطريقته الجديدة. */
    private void backGesture() {
        if (android.os.Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::backToTyping);
    }

    /** أيقونات شريطي الهاتف توافق الخلفية، والمحتوى لا يختفي تحتهما ولا تحت لوحة المفاتيح. */
    @SuppressWarnings("deprecation")
    private void systemBars(View frame) {
        int c = day ? 0xFFF8F1E1 : 0xFF0B0805;
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(day ? 0xFFE6D5B3 : c);
        if (day) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        frame.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets b = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout()
                    | android.view.WindowInsets.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return in;
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        backToTyping();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // المفتاح أولًا: يستمع إلى لوحة الإعلانات ما دامت الشاشة ظاهرة
        if (Flavor.ADS && bannerBox != null && Unlock.showAds(this)) Ads.live(this, bannerBox);
        // بعد استعمال حقيقي فقط، ولا يقاطع من جاء لأمر محدد (إذن المايك، أو تبديل اللوحة، أو عبارة)
        Intent in = getIntent();
        if (Flavor.SALE && switchStage == 0 && !in.getBooleanExtra(EXTRA_ASK_MIC, false)
                && !in.getBooleanExtra(EXTRA_APPS, false) && in.getIntExtra(EXTRA_PHRASE, -1) < 0) Review.maybeAsk(this);
        refreshSteps();
        if (accBtn != null) accBtn.setText(accLabel());
        refreshFree();
        // بعد الرجوع من إذن «الظهور فوق التطبيقات»
        if (tabSwitch != null) {
            boolean on = Prefs.of(this).getBoolean(FloatService.PREF, false) && android.provider.Settings.canDrawOverlays(this);
            tabSwitch.setChecked(on);
            if (on) FloatService.startIfEnabled(this);
        }
    }

    @Override
    protected void onPause() {
        Ads.stop();
        super.onPause();
    }

    private Switch tabSwitch;

    /** خيار النتوء: زر عائم صغير يعيدك إلى كيبوردي حين تنتقل إلى لوحة أخرى. */
    private void floatTabRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight((int) (52 * dp));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(I18n.t("النتوء: زر الرجوع إلى كيبوردي", "Edge tab: the way back to Kiboardi"), 16, bold, CREAM));
        texts.addView(text(I18n.t("لسان صغير على حافة الشاشة يظهر حين تستعمل لوحة أخرى؛ المسه مرة لتظهر كيبوردي، ومرتين لهذه الإعدادات، واسحبه لتغيّر موضعه", "A small tab on the edge of the screen that appears while you use another keyboard. Tap once to show Kiboardi, twice for these settings, and drag it to move it"), 13, medium, dim(0x99)));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabSwitch = new Switch(this);
        int[][] states = {{android.R.attr.state_checked}, {}};
        tabSwitch.setThumbTintList(new ColorStateList(states, new int[]{day ? 0xFFB07A10 : GOLD, day ? 0xFF9A8763 : 0xFFB8A88C}));
        tabSwitch.setTrackTintList(new ColorStateList(states, new int[]{0x99F2B632, dim(0x55)}));
        tabSwitch.setChecked(Prefs.of(this).getBoolean(FloatService.PREF, false) && android.provider.Settings.canDrawOverlays(this));
        tabSwitch.setOnCheckedChangeListener((b, on) -> {
            Prefs.of(this).edit().putBoolean(FloatService.PREF, on).apply();
            if (!on) { FloatService.stop(this); return; }
            if (!android.provider.Settings.canDrawOverlays(this)) {
                if (Flavor.SALE) { overlayDisclosure(); return; }
                Toast.makeText(this, I18n.t("اسمح لكيبوردي بالظهور فوق التطبيقات ثم ارجع", "Allow Kiboardi to display over other apps, then come back"), Toast.LENGTH_LONG).show();
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName())));
            } else FloatService.startIfEnabled(this);
        });
        row.addView(tabSwitch);
        row.setOnClickListener(v -> tabSwitch.toggle());
        parent.addView(row);
        if (!Flavor.HAS_ACCESS) return;
        accBtn = button("", SEC, CREAM);
        accBtn.setText(accLabel());
        accBtn.setOnClickListener(v -> {
            Toast.makeText(this, I18n.t("اختر «رجوع كيبوردي» من التطبيقات المثبّتة وشغّله", "Choose “رجوع كيبوردي” from the installed apps and turn it on"), Toast.LENGTH_LONG).show();
            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (6 * dp);
        parent.addView(accBtn, lp);
    }

    private TextView accBtn;

    /** إفصاح واضح قبل طلب إذن «الظهور فوق التطبيقات»، كما تطلب سياسة Google Play. */
    private void overlayDisclosure() {
        dialog(I18n.t("إذن الظهور فوق التطبيقات", "Display over other apps"))
                .setMessage(I18n.t("يحتاج «النتوء» إلى هذا الإذن ليعرض زرًا صغيرًا على حافة الشاشة حين تستعمل لوحة مفاتيح أخرى، ", "The edge tab needs this permission to show a small button on the edge of the screen while you use another keyboard, ")
                        + I18n.t("فتلمسه لتعود إلى كيبوردي.\n\n", "so you can tap it to return to Kiboardi.\n\n")
                        + I18n.t("لا يقرأ هذا الإذن ما على الشاشة ولا ما تكتبه، ولا يجمع أي بيانات. ", "This permission does not read your screen or what you type, and collects no data. ")
                        + I18n.t("ويبقى في شريط الإشعارات إشعار صغير ما دام النتوء يعمل. وتستطيع إيقافه متى شئت من هذا الخيار.", "A small notification stays in the notification bar while the tab is running. You can turn it off at any time from this option."))
                .setPositiveButton(I18n.t("متابعة إلى الإذن", "Continue to permission"), (d, w) -> startActivity(new Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName()))))
                .setNegativeButton(I18n.t("ليس الآن", "Not now"), (d, w) -> {
                    Prefs.of(this).edit().putBoolean(FloatService.PREF, false).apply();
                    if (tabSwitch != null) tabSwitch.setChecked(false);
                })
                .setNeutralButton(I18n.t("↩ الكيبورد", "↩ Keyboard"), (d, w) -> {
                    Prefs.of(this).edit().putBoolean(FloatService.PREF, false).apply();
                    if (tabSwitch != null) tabSwitch.setChecked(false);
                    backToTyping();
                })
                .setOnCancelListener(d -> {
                    Prefs.of(this).edit().putBoolean(FloatService.PREF, false).apply();
                    if (tabSwitch != null) tabSwitch.setChecked(false);
                })
                .show();
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }

    private String accLabel() {
        return Flavor.accessEnabled() ? I18n.t("✓ الرجوع بلمسة على النتوء يعمل", "✓ One-tap return from the edge tab is on")
                : I18n.t("فعّل الرجوع بلمسة: «رجوع كيبوردي» في إمكانية الوصول", "Turn on one-tap return: “رجوع كيبوردي” in Accessibility");
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (!f) return;
        refreshSteps();
        if (switchStage == 1) {
            switchStage = 2;
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        } else if (switchStage == 2) {
            // أُغلقت القائمة: إن صارت كيبوردي هي اللوحة نرجع إلى التطبيق السابق، وإلا نبقى في الإعدادات
            switchStage = 0;
            String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (cur != null && cur.startsWith(getPackageName() + "/")) {
                Prefs.of(this).edit().putLong(KiboardService.SHOW_REQ, System.currentTimeMillis()).apply();
                moveTaskToBack(true);
            }
            else Toast.makeText(this, I18n.t("لم تُختر كيبوردي. اضغط «اختر اللوحة» في الخطوة 2", "Kiboardi was not selected. Tap “Choose keyboard” in step 2"), Toast.LENGTH_LONG).show();
        }
    }

    private TextView buyBtn, trialText, freeTitle, restore;
    private android.widget.FrameLayout bannerBox;

    /** بطاقة النسخة المجانية: حالة التجربة، وزر الشراء من داخل التطبيق، واستعادة الشراء. */
    private void freeCard() {
        freeTitle = section(I18n.t("النسخة المجانية", "Free version"));
        LinearLayout c = card();
        trialText = text("", 15, medium, CREAM);
        c.addView(trialText);
        addCard(c);
        buyBtn = button("", GOLD, INK);
        buyBtn.setOnClickListener(v -> Billing.buy(this));
        add(buyBtn);
        restore = button(I18n.t("استعادة شراء سابق", "Restore a previous purchase"), SEC, CREAM);
        restore.setOnClickListener(v -> Billing.refresh(this, true));
        add(restore);
        refreshFree();
        Billing.start(this, this::refreshFree);
    }

    /** يحدّث نص التجربة وزر الشراء والبانر بعد أي تغيّر في حالة الشراء. */
    void refreshFree() {
        if (trialText == null) return;
        boolean owner = Unlock.owner(this);
        freeTitle.setText(owner ? I18n.t("كيبوردي", "Kiboardi") : I18n.t("النسخة المجانية", "Free version"));
        restore.setVisibility(owner ? View.GONE : View.VISIBLE);
        buyBtn.setVisibility(View.VISIBLE);
        if (owner) {
            // لا يرى المالك أي نص شراء أو تجربة أو إعلان
            trialText.setText(I18n.t("👑 أنت المالك. كل المزايا مفتوحة وبلا إعلانات", "👑 You are the owner. Every feature is open, with no ads"));
            buyBtn.setVisibility(View.GONE);
            if (bannerBox != null) { bannerBox.removeAllViews(); bannerBox.setVisibility(View.GONE); }
        } else if (Unlock.owned(this)) {
            trialText.setText(I18n.t("✓ النسخة الكاملة مفعّلة بلا إعلانات. شكرًا لدعمك", "✓ The full version is active, with no ads. Thank you for your support"));
            buyBtn.setVisibility(View.GONE);
            if (bannerBox != null) { bannerBox.removeAllViews(); bannerBox.setVisibility(View.GONE); }
        } else if (Unlock.inTrial(this)) {
            trialText.setText(I18n.t("تجربة مجانية كاملة: بقي ", "Full free trial: ") + Unlock.daysLeft(this) + I18n.t(" من ", " of ") + Unlock.TRIAL_DAYS
                    + I18n.t(" أيام. بعدها تتوقف اللوحة حتى تشتري النسخة الكاملة مرة واحدة، فتعمل دائمًا وتُرفع الإعلانات.", " days left. After that the keyboard stops until you buy the full version once; it then works permanently and the ads are removed."));
            buyBtn.setText(I18n.t("اشترِ النسخة الكاملة ", "Buy the full version ") + Billing.price() + I18n.t(" — بلا إعلانات", " — no ads"));
        } else {
            trialText.setText(I18n.t("انتهت التجربة المجانية. اشترِ النسخة الكاملة مرة واحدة لتعود اللوحة إلى العمل دائمًا وبلا إعلانات.", "The free trial has ended. Buy the full version once to bring the keyboard back permanently, with no ads."));
            buyBtn.setText(I18n.t("اشترِ النسخة الكاملة ", "Buy the full version ") + Billing.price());
        }
    }

    /** تعرّف المالك: يختار حسابه من حسابات Google على الهاتف نفسه؛ لا يُرسل البريد إلى أي مكان ولا يُحفظ. */
    private void pickOwner() {
        if (Unlock.owner(this)) { Unlock.setOwner(this, false); recreate(); return; }
        try {
            startActivityForResult(android.accounts.AccountManager.newChooseAccountIntent(null, null,
                    new String[]{"com.google"}, null, null, null, null), PICK_OWNER);
        } catch (Exception ignored) {
        }
    }

    private void ownerPicked(String email) {
        if (email == null || !email.trim().equalsIgnoreCase(Flavor.CONTACT)) return;
        Unlock.setOwner(this, true);
        Toast.makeText(this, I18n.t("👑 أنت المالك", "👑 You are the owner"), Toast.LENGTH_LONG).show();
        recreate();
    }

    /** لغة الواجهة: تلقائي (لغة الهاتف) أو العربية أو الإنجليزية. ولا علاقة لها بلغة الكتابة. */
    private void languageRow() {
        section(I18n.t("لغة الواجهة", "Interface language"));
        choices(new String[]{"auto", "ar", "en"}, new String[]{I18n.t("تلقائي", "Auto"), "العربية", "English"},
                I18n.choice(this), id -> I18n.set(this, id));
    }

    /** مظهر هذه الشاشة: تلقائي مع الهاتف، أو نهاري بلون البردي، أو ليلي. وشكل اللوحة نفسها يُختار من «الشكل». */
    private void lookRow() {
        section(I18n.t("مظهر هذه الشاشة", "Look of this screen"));
        choices(new String[]{"auto", "day", "night"}, new String[]{I18n.t("تلقائي", "Auto"), I18n.t("نهاري", "Day"), I18n.t("ليلي", "Night")},
                Prefs.of(this).getString(LOOK, "auto"), id -> Prefs.of(this).edit().putString(LOOK, id).apply());
    }

    private void choices(String[] ids, String[] names, String now, java.util.function.Consumer<String> save) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false); // الخط اللاتيني أعلى قليلًا، فلا ينزل بقية الأزرار عنه
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            boolean on = id.equals(now);
            TextView b = button(names[i], on ? GOLD : SEC, on ? INK : CREAM);
            b.setOnClickListener(v -> {
                if (id.equals(now)) return;
                save.accept(id);
                recreate();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            int m = (int) (4 * dp);
            lp.setMargins(m, 0, m, 0);
            row.addView(b, lp);
        }
        add(row);
    }

    // ———————————————————— البناء ————————————————————

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                day ? new int[]{0xFFF8F1E1, 0xFFF1E6CF, 0xFFE6D5B3} : new int[]{0xFF2A1D12, 0xFF1A120B, 0xFF0B0805});
        sv.setBackground(bg);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(I18n.en ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        int p = (int) (18 * dp);
        root.setPadding(p, (int) (28 * dp), p, (int) (40 * dp));
        sv.addView(root);
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackground(bg);
        systemBars(frame);
        // زر ثابت أعلى الشاشة: يخرج من الإعدادات إلى الكتابة مباشرة
        // ظاهر دائمًا، أيًّا كان طريق فتح الإعدادات
        backBar = button(I18n.t("↩  رجوع إلى الكيبورد", "↩  Back to the keyboard"), GOLD, INK);
        backBar.setOnClickListener(v -> backToTyping());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int bm = (int) (12 * dp);
        blp.setMargins(bm, (int) (12 * dp), bm, (int) (4 * dp));
        frame.addView(backBar, blp);
        frame.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (Flavor.ADS) {
            // البانر أسفل شاشة الإعدادات فقط، ولا إعلانات على اللوحة نفسها أبدًا
            bannerBox = new android.widget.FrameLayout(this);
            frame.addView(bannerBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            setContentView(frame);
            if (Unlock.showAds(this)) Ads.start(this, () -> { if (Unlock.showAds(this)) Ads.banner(this, bannerBox); });
        } else setContentView(frame);

        TextView title = text(CloudVoice.available() ? I18n.t("كيبوردي VIP", "Kiboardi VIP") : I18n.t("كيبوردي", "Kiboardi"), 34, bold, ACC);
        title.setGravity(Gravity.CENTER);
        add(title);
        LaserLine laser = new LaserLine(this);
        root.addView(laser, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (6 * dp)));
        TextView sub = text(I18n.t("لوحة مفاتيح عربية وإنجليزية فيها المايك، والتراجع والإعادة، والنسخ واللصق، وأزرار التشكيل، وحافظة لآخر ما نسخته، واقتراح الكلمات.", "An Arabic and English keyboard with a microphone, undo and redo, copy and paste, Arabic diacritics, a clipboard of what you copied last, and word suggestions."), 15, medium, dim(0xD9));
        sub.setGravity(Gravity.CENTER);
        add(sub);
        languageRow();
        lookRow();
        if (Flavor.ADS) freeCard();
        if (CloudVoice.available()) vipCard();

        section(I18n.t("التشغيل في ثلاث خطوات", "Get started in three steps"));
        step(0, I18n.t("فعّل كيبوردي", "Turn on Kiboardi"), I18n.t("افتح قائمة لوحات المفاتيح وشغّل «كيبوردي». سيظهر تحذير أندرويد المعتاد لكل لوحة مفاتيح؛ واللوحة لا ترسل ما تكتبه إلى أي مكان.", "Open the list of keyboards and turn on “Kiboardi” (كيبوردي). Android shows its usual warning for every keyboard; this one never sends what you type anywhere."),
                I18n.t("افتح الإعدادات", "Open settings"), v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        step(1, I18n.t("اجعلها اللوحة الحالية", "Make it your current keyboard"), I18n.t("اختر «كيبوردي» من القائمة لتكتب بها في كل التطبيقات.", "Choose “Kiboardi” (كيبوردي) from the list to type with it in every app."),
                I18n.t("اختر اللوحة", "Choose keyboard"), v -> {
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showInputMethodPicker();
                });
        step(2, I18n.t("اسمح بالمايك", "Allow the microphone"), I18n.t("للكتابة بالصوت بالعربية والإنجليزية. تمر عبر خدمة Google للتعرف على الكلام وتحتاج إنترنت.", "For voice typing in Arabic and English. It goes through Google’s speech recognition service and needs an internet connection."),
                I18n.t("اسمح بالمايك", "Allow the microphone"), v -> askMic());

        section(I18n.t("الشكل", "Appearance"));
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                Swatch sw = new Swatch(this, Theme.ALL[r * 2 + c]);
                swatches[r * 2 + c] = sw;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (118 * dp), 1f);
                int m = (int) (5 * dp);
                lp.setMargins(m, m, m, m);
                row.addView(sw, lp);
            }
            grid.addView(row);
        }
        addCard(grid);
        LinearLayout autoCard = card();
        toggle(autoCard, I18n.t("ليلي ونهاري تلقائيًا", "Automatic night and day"), I18n.t("يتبدّل الشكل المختار بين الليلي والنهاري مع وضع الهاتف", "The chosen look switches between night and day with your phone"), Prefs.AUTO_NIGHT);
        addCard(autoCard);
        fontBtn = button(fontLabel(), SEC, CREAM);
        fontBtn.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(pick, PICK_FONT); }
            catch (Exception e) { Toast.makeText(this, I18n.t("لم يُفتح مدير الملفات", "Couldn’t open the file manager"), Toast.LENGTH_SHORT).show(); }
        });
        add(fontBtn);
        TextView clearFonts = button(I18n.t("احذف الخطوط المضافة من الهاتف", "Delete the fonts added from the phone"), SEC, CREAM);
        clearFonts.setOnClickListener(v -> {
            UserFonts.clear(this);
            fontBtn.setText(fontLabel());
            Toast.makeText(this, I18n.t("حُذفت الخطوط المضافة", "Added fonts deleted"), Toast.LENGTH_SHORT).show();
        });
        add(clearFonts);

        section(I18n.t("الخيارات", "Options"));
        LinearLayout opts = card();
        toggle(opts, I18n.t("الاهتزاز عند الضغط", "Vibrate on key press"), null, Prefs.VIBRATE);
        toggle(opts, I18n.t("صوت الضغط", "Sound on key press"), null, Prefs.SOUND);
        toggle(opts, I18n.t("تصحيح تلقائي", "Autocorrect"), I18n.t("يصحّح الكلمة عند المسافة، والمسح مباشرة بعدها يعيد ما كتبته", "Corrects the word when you press space; pressing delete right after restores what you typed"), Prefs.AUTOFIX);
        toggle(opts, I18n.t("الكتابة بالسحب المتصل", "Swipe typing"), I18n.t("مرّر إصبعك على حروف الكلمة دون رفعه، منتقلًا بين الصفوف", "Slide your finger over the letters of a word without lifting it, moving between rows"), Prefs.GLIDE);
        toggle(opts, I18n.t("إخفاء اللوحة عند الضغط خارج الكتابة", "Hide the keyboard when tapping outside text"), I18n.t("الضغط أو التمرير في مساحة لا كتابة فيها يُنزل اللوحة", "Tapping or scrolling where there is nothing to type lowers the keyboard"), Prefs.OUTSIDE);
        if (CloudVoice.available())
            toggle(opts, I18n.t("صوت فوري بدل صوت Google الدقيق", "Instant voice instead of precise Google voice"), I18n.t("يظهر الكلام كلمة كلمة أثناء النطق، بلا علامات ترقيم", "Words appear one by one as you speak, without punctuation"), Prefs.FAST_VOICE);
        toggle(opts, I18n.t("تعلّم كلماتي", "Learn my words"), I18n.t("تُحفظ على هاتفك فقط، ولا تُحفظ في حقول كلمات المرور", "Kept on your phone only, and never saved in password fields"), Prefs.LEARN);
        toggle(opts, I18n.t("سجل الحافظة", "Clipboard history"), I18n.t("آخر 20 نصًا نسختها، وما تثبّته منها، بالضغط المطوّل على زر اللصق. لا تُحفظ فيه كلمات السر المنسوخة من تطبيقاتها", "The last 20 texts you copied, plus the ones you pin, by holding the paste button. Passwords copied from password apps are not saved"), Prefs.CLIPS);
        floatTabRow(opts);
        addCard(opts);
        TextView resetH = button(I18n.t("أعد ارتفاع اللوحة إلى أصله", "Reset the keyboard height"), SEC, CREAM);
        resetH.setOnClickListener(v -> {
            Prefs.of(this).edit().putFloat("scale", 1f).putBoolean(Prefs.TALL, false).apply();
            Toast.makeText(this, I18n.t("عاد الارتفاع إلى أصله", "Height reset"), Toast.LENGTH_SHORT).show();
        });
        add(resetH);
        TextView resetOrder = button(I18n.t("أعد ترتيب الحروف والأزرار إلى أصله", "Reset the order of letters and buttons"), SEC, CREAM);
        resetOrder.setOnClickListener(v -> {
            android.content.SharedPreferences.Editor ed = Prefs.of(this).edit();
            for (String k : Prefs.of(this).getAll().keySet()) if (k.startsWith("order_") || k.startsWith("plan_order_") || k.startsWith("moves_")) ed.remove(k);
            ed.remove("tools_order").apply();
            Toast.makeText(this, I18n.t("عاد ترتيب الحروف والأزرار إلى أصله", "Letters and buttons are back in their original order"), Toast.LENGTH_SHORT).show();
        });
        add(resetOrder);

        section(I18n.t("كلماتي واختصاراتي", "My words and shortcuts"));
        TextView sc = button(I18n.t("الاختصارات: كلمة قصيرة تكتب عبارة", "Shortcuts: a short word that types a phrase"), SEC, CREAM);
        sc.setOnClickListener(v -> shortcutsDialog());
        add(sc);
        TextView ap = button(I18n.t("زر التطبيقات: اختر ما يشغّله", "App button: choose what it opens"), SEC, CREAM);
        ap.setOnClickListener(v -> appsDialog());
        add(ap);
        TextView ph = button(I18n.t("عبارات صفحة الأشكال: صلى الله عليه وآله وسلم، (ع)، ﷽…", "Phrases on the shapes page: صلى الله عليه وآله وسلم، (ع)، ﷽…"), SEC, CREAM);
        ph.setOnClickListener(v -> phrasesDialog());
        add(ph);
        TextView lw = button(I18n.t("الكلمات التي تعلّمتها: عرض وحذف وإضافة", "Learned words: view, delete and add"), SEC, CREAM);
        lw.setOnClickListener(v -> wordsDialog());
        add(lw);
        TextView sv1 = button(I18n.t("احفظ كلماتي واختصاراتي في ملف", "Save my words and shortcuts to a file"), SEC, CREAM);
        sv1.setOnClickListener(v -> openFile(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .putExtra(Intent.EXTRA_TITLE, "kiboardi-words.txt"), SAVE_WORDS));
        add(sv1);
        TextView ld = button(I18n.t("استعد كلماتي من ملف", "Restore my words from a file"), SEC, CREAM);
        ld.setOnClickListener(v -> openFile(new Intent(Intent.ACTION_OPEN_DOCUMENT), OPEN_WORDS));
        add(ld);

        section(I18n.t("جرّب الكتابة", "Try typing"));
        EditText test = new EditText(this);
        test.setHint(I18n.t("اكتب هنا لتجربة اللوحة…", "Type here to try the keyboard…"));
        test.setTextColor(CREAM);
        test.setHintTextColor(dim(0x80));
        test.setTypeface(medium);
        test.setTextSize(17);
        test.setMinLines(3);
        test.setGravity(Gravity.TOP | Gravity.START);
        test.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        test.setBackground(cardBg());
        int tp = (int) (14 * dp);
        test.setPadding(tp, tp, tp, tp);
        addCard(test);

        section(I18n.t("شريط الأدوات", "Toolbar"));
        TextView help = text(I18n.t("🎤 المايك: اضغط باستمرار ليسجّل حتى ترفع إصبعك، أو ضغطتين ليبقى يسجّل وضغطة لإيقافه   ↶ تراجع   ↷ إعادة   ⧉ نسخ (مطوّلًا: قص)   📋 لصق   ⬚ تحديد الكل   🗒 الحافظة   حَ التشكيل   ⚙ الإعدادات   ↕ السهمان: اضغطهما لطيّ اللوحة وفردها، واسحبهما إلى الأعلى أو الأسفل لتكبيرها وتصغيرها\n", "🎤 Microphone: hold it to record until you lift your finger, or double-tap to keep recording and tap once to stop   ↶ Undo   ↷ Redo   ⧉ Copy (hold: cut)   📋 Paste   ⬚ Select all   🗒 Clipboard   حَ Diacritics   ⚙ Settings   ↕ Arrows: tap to fold and unfold the keyboard, or drag up and down to resize it\n")
                + I18n.t("لتبديل اللغة اسحب إلى أعلى أو أسفل على حروف الطرف الأيمن أو الأيسر، أو المس زر السهمين آخر صف الحركات؛ والضغط المطوّل عليه يكتب التطويل ـ. ", "To switch language, swipe up or down over the letters at the right or left side, or tap the two-arrow key at the end of the diacritics row; hold it to type the stretch mark ـ. ")
                + I18n.t("والنقاط الثلاث ⋯ في شريط الكلمات تختار ما يظهر فوق الحروف: الحركات، أو الهمزات (أ إ آ ء ئ ؤ ٱ)، أو الأرقام، أو بلا شريط، و«خ» لاختيار خط الحروف: تجوال أو القاهرة أو النسخ، أو المركزي، أو ما أضفته من هاتفك مثل فاطمة وقمرة. ", "The three dots ⋯ on the word strip choose what appears above the letters: diacritics, hamzas (أ إ آ ء ئ ؤ ٱ) or nothing, and “Font” picks the key font: Tajawal, Cairo, Naskh, Markazi, or one you added from your phone. ")
                + I18n.t("مرّر إصبعك أفقيًا على صف الحروف دون رفعه ليتحرك المؤشر داخل النص، وانتقل بين الصفوف من أول السحب لتكتب كلمة كاملة. ", "Slide your finger along a row of letters without lifting it to move the cursor inside the text, or move between rows from the start of the slide to type a whole word. ")
                + I18n.t("والأشكال #؟ في الركن الأيسر وبجوارها الوجوه 😊، ولتبديل لوحة المفاتيح اضغط على المسافة مطوّلًا. ", "Symbols #? are in the left corner with emoji 😊 beside them. To change keyboards, hold the space bar. ")
                + I18n.t("زر النقطة: الضغط المطوّل يكتب : ونصفه الأسفل يُنزل اللوحة. وزر .com: الضغط المطوّل يكتب @. ", "Dot key: hold it to type a colon, and its lower half hides the keyboard. The .com key: hold it to type @. ")
                + I18n.t("واضغط مطوّلًا على الحرف لترى أشكاله: ا ← أ إ آ، وي ← ى ئ، ول ← لا.", "Hold a letter to see its other forms: ا ← أ إ آ, ي ← ى ئ, and ل ← لا."), 14, medium, dim(0xD9));
        help.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
        help.setLineSpacing(4 * dp, 1f);
        LinearLayout hc = card();
        hc.addView(help);
        addCard(hc);

        TextView forget = button(I18n.t("امسح الكلمات التي تعلّمتها", "Erase the words it has learned"), RED, 0xFFFFFFFF);
        forget.setOnClickListener(v -> {
            // تحذف الملف، وتمسح اللوحة ما في ذاكرتها عند فتحها القادم
            Prefs.of(this).edit().putLong("forget", System.currentTimeMillis()).apply();
            Words.get(this).forgetAll();
            Toast.makeText(this, I18n.t("مُسحت الكلمات المحفوظة", "Learned words erased"), Toast.LENGTH_SHORT).show();
        });
        add(forget);

        if (Flavor.SALE) {
            section(I18n.t("التواصل", "Contact"));
            TextView contact = button(I18n.t("تواصل مع المطوّر", "Contact the developer"), GOLD, INK);
            contact.setOnClickListener(v -> {
                Intent mail = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + Flavor.CONTACT))
                        .putExtra(Intent.EXTRA_SUBJECT, I18n.t("كيبوردي — ", "Kiboardi — ") + versionName());
                try { startActivity(mail); }
                catch (Exception e) { Toast.makeText(this, Flavor.CONTACT, Toast.LENGTH_LONG).show(); }
            });
            add(contact);
            TextView rate = button(I18n.t("قيّم التطبيق على Google Play", "Rate the app on Google Play"), SEC, CREAM);
            rate.setOnClickListener(v -> Review.openStore(this));
            add(rate);
            TextView privacy = button(I18n.t("سياسة الخصوصية", "Privacy policy"), SEC, CREAM);
            privacy.setOnClickListener(v -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Flavor.PRIVACY))); }
                catch (Exception ignored) {}
            });
            add(privacy);
            if (Flavor.ADS) {
                // لمن في أوروبا: تغيير الموافقة على الإعلانات متى شاء. يظهر حيث تطلبه Google فقط
                TextView consent = button(I18n.t("خيارات الخصوصية في الإعلانات", "Ad privacy options"), SEC, CREAM);
                consent.setOnClickListener(v -> Ads.privacyForm(this));
                add(consent);
                consent.setVisibility(Ads.privacyRequired(this) ? View.VISIBLE : View.GONE);
                Ads.onPrivacy = () -> consent.setVisibility(Ads.privacyRequired(this) ? View.VISIBLE : View.GONE);
            }
        }

        aboutSection();

        TextView credit = text(I18n.t("قاموس الكلمات من مشروع wordfreq (رخصة CC BY-SA 4.0)، والخطوط تجوال والقاهرة ونوتو نسخ والمركزي Markazi Text، ورسم علامة الريال من Saudi Riyal Font (رخصة OFL).", "Word list from the wordfreq project (CC BY-SA 4.0). Fonts: Tajawal, Cairo, Noto Naskh and Markazi Text. The riyal sign is from Saudi Riyal Font (OFL)."), 12, medium, dim(0x80));
        credit.setGravity(Gravity.CENTER);
        add(credit);
    }

    private void openFile(Intent i, int code) {
        try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE).setType(code == SAVE_WORDS ? "text/plain" : "*/*"), code); }
        catch (Exception e) { Toast.makeText(this, I18n.t("لم يُفتح مدير الملفات", "Couldn’t open the file manager"), Toast.LENGTH_SHORT).show(); }
    }

    /** ملف واحد للكلمات المتعلَّمة والاختصارات: السطر الذي أوله s اختصار. */
    private void wordsFile(boolean save, android.net.Uri u) {
        try {
            if (save) {
                try (java.io.OutputStream o = getContentResolver().openOutputStream(u, "wt")) {
                    Words.get(this).write(o);
                    StringBuilder b = new StringBuilder();
                    for (java.util.Map.Entry<String, String> e : Shortcuts.all(this).entrySet())
                        b.append("s\t").append(e.getKey()).append('\t').append(e.getValue().replace("\n", "\\n")).append('\n');
                    o.write(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                Toast.makeText(this, I18n.t("حُفظت كلماتك واختصاراتك ✓", "Your words and shortcuts were saved ✓"), Toast.LENGTH_LONG).show();
                return;
            }
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    all.write(buf, 0, n);
                    if (all.size() > 8_000_000) throw new java.io.IOException();
                }
            }
            int words = Words.get(this).read(new java.io.ByteArrayInputStream(all.toByteArray())), cuts = 0;
            for (String l : all.toString("UTF-8").split("\n")) {
                String[] p = l.split("\t", 3);
                if (p.length == 3 && "s".equals(p[0]) && !p[1].isEmpty()) { Shortcuts.put(this, p[1], p[2].replace("\\n", "\n")); cuts++; }
            }
            Words.get(this).markDirty();
            Words.get(this).save();
            Toast.makeText(this, words + cuts == 0 ? I18n.t("ليس في هذا الملف كلمات من كيبوردي", "This file has no words from Kiboardi")
                    : I18n.t("استُعيدت ", "Restored words: ") + words + I18n.t(" كلمة و", ", shortcuts: ") + cuts + I18n.t(" اختصار ✓", " ✓"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, save ? I18n.t("تعذّر حفظ الملف", "Couldn’t save the file") : I18n.t("تعذّر فتح الملف", "Couldn’t open the file"), Toast.LENGTH_LONG).show();
        }
    }

    private EditText field(String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setTypeface(medium);
        e.setTextSize(16);
        e.setTextColor(CREAM);
        e.setHintTextColor(dim(0x99));
        e.setTextDirection(I18n.en ? View.TEXT_DIRECTION_FIRST_STRONG_LTR : View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        return e;
    }

    private LinearLayout form(View... vs) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * dp);
        l.setPadding(p, p / 2, p, 0);
        for (View v : vs) l.addView(v);
        return l;
    }

    private android.app.AlertDialog.Builder dialog(String title) {
        return new android.app.AlertDialog.Builder(this, day ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert : android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title);
    }

    private void shortcutsDialog() {
        final java.util.ArrayList<java.util.Map.Entry<String, String>> l = new java.util.ArrayList<>(Shortcuts.all(this).entrySet());
        String[] rows = new String[l.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = l.get(i).getKey() + "  ←  " + l.get(i).getValue();
        dialog(rows.length == 0 ? I18n.t("لا اختصارات بعد", "No shortcuts yet") : I18n.t("الاختصارات: المس اختصارًا لتعديله", "Shortcuts: tap one to edit it"))
                .setItems(rows, (d, i) -> shortcutForm(l.get(i).getKey(), l.get(i).getValue()))
                .setPositiveButton(I18n.t("أضف اختصارًا", "Add a shortcut"), (d, i) -> shortcutForm("", ""))
                .setNegativeButton(I18n.t("إغلاق", "Close"), null).show();
    }

    private void shortcutForm(String word, String full) {
        EditText a = field(I18n.t("الاختصار، مثل: سل", "Shortcut, for example: omw"), word), b = field(I18n.t("العبارة الكاملة", "The full phrase"), full);
        a.setSingleLine();
        android.app.AlertDialog.Builder x = dialog(word.isEmpty() ? I18n.t("اختصار جديد", "New shortcut") : I18n.t("تعديل الاختصار", "Edit shortcut")).setView(form(a, b))
                .setPositiveButton(I18n.t("احفظ", "Save"), (d, i) -> {
                    String w = a.getText().toString().trim(), t = b.getText().toString().trim();
                    boolean ok = !w.isEmpty() && !t.isEmpty();
                    // الاختصار كلمة واحدة من حروف، لأن اللوحة تتعرّف عليه عند المسافة
                    for (int k = 0; k < w.length(); k++) ok &= Words.isWordChar(w.charAt(k));
                    if (!ok) { Toast.makeText(this, I18n.t("اكتب اختصارًا من حروف فقط بلا مسافات، ومعه عبارته", "Use letters only, with no spaces, and enter its phrase"), Toast.LENGTH_LONG).show(); return; }
                    if (!word.isEmpty() && !word.equals(w)) Shortcuts.remove(this, word);
                    Shortcuts.put(this, w, t);
                    shortcutsDialog();
                }).setNegativeButton(I18n.t("إلغاء", "Cancel"), null);
        if (!word.isEmpty()) x.setNeutralButton(I18n.t("احذف", "Delete"), (d, i) -> { Shortcuts.remove(this, word); shortcutsDialog(); });
        x.show();
    }

    private void wordsDialog() {
        final java.util.List<String> l = Words.get(this).learnedWords();
        dialog(l.isEmpty() ? I18n.t("لم تتعلّم اللوحة كلمات بعد", "The keyboard hasn’t learned any words yet") : I18n.t("المس الكلمة لحذفها (", "Tap a word to delete it (") + l.size() + ")")
                .setItems(l.toArray(new String[0]), (d, i) -> dialog(I18n.t("حذف «", "Delete “") + l.get(i) + I18n.t("»؟", "”?"))
                        .setPositiveButton(I18n.t("احذف الكلمة", "Delete word"), (e, k) -> { Words.get(this).forget(l.get(i)); Words.get(this).save(); wordsDialog(); })
                        .setNegativeButton(I18n.t("إلغاء", "Cancel"), (e, k) -> wordsDialog()).show())
                .setPositiveButton(I18n.t("أضف كلمة", "Add a word"), (d, i) -> {
                    EditText a = field(I18n.t("كلمة أو اسم لا يُصحَّح", "A word or name that should not be corrected"), "");
                    a.setSingleLine();
                    dialog(I18n.t("إضافة كلمة", "Add a word")).setView(form(a)).setPositiveButton(I18n.t("أضف", "Add"), (e, k) -> {
                        Words.get(this).trust(a.getText().toString());
                        Words.get(this).save();
                        wordsDialog();
                    }).setNegativeButton(I18n.t("إلغاء", "Cancel"), null).show();
                })
                .setNegativeButton(I18n.t("إغلاق", "Close"), null).show();
    }

    private void step(int i, String title, String body, String action, View.OnClickListener l) {
        LinearLayout c = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView num = text(String.valueOf(i + 1), 18, bold, INK);
        num.setGravity(Gravity.CENTER);
        GradientDrawable nb = new GradientDrawable();
        nb.setShape(GradientDrawable.OVAL);
        nb.setColor(GOLD);
        num.setBackground(nb);
        head.addView(num, new LinearLayout.LayoutParams((int) (34 * dp), (int) (34 * dp)));
        TextView t = text(title, 19, bold, CREAM);
        t.setPadding((int) (10 * dp), 0, (int) (10 * dp), 0);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = text("", 14, bold, GREEN);
        stepState[i] = st;
        head.addView(st);
        c.addView(head);
        TextView b = text(body, 14, medium, dim(0xCC));
        b.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
        b.setPadding(0, (int) (8 * dp), 0, (int) (10 * dp));
        c.addView(b);
        TextView btn = button(action, GOLD, INK);
        btn.setOnClickListener(l);
        c.addView(btn);
        addCard(c);
    }

    private void refreshSteps() {
        if (stepState[0] == null) return;
        boolean enabled = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) for (InputMethodInfo i : imm.getEnabledInputMethodList())
            if (getPackageName().equals(i.getPackageName())) enabled = true;
        String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        boolean current = cur != null && cur.startsWith(getPackageName() + "/");
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        mark(0, enabled);
        mark(1, current);
        mark(2, mic);
    }

    private void mark(int i, boolean ok) {
        stepState[i].setText(ok ? I18n.t("✓ تم", "✓ Done") : I18n.t("لم يتم بعد", "Not done yet"));
        stepState[i].setTextColor(ok ? GREEN : dim(0x99));
    }

    private void askMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, I18n.t("المايك مسموح ✓", "The microphone is allowed ✓"), Toast.LENGTH_SHORT).show();
            return;
        }
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        refreshSteps();
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, I18n.t("تم. ارجع إلى الكتابة واضغط زر المايك", "Done. Go back to typing and use the microphone button"), Toast.LENGTH_LONG).show();
    }

    // ———————————————————— أدوات البناء ————————————————————

    /** بطاقة نسخة VIP: صوت Google الدقيق مفعّل */
    private void vipCard() {
        LinearLayout c = card();
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[]{0x55F2B632, 0x22F2B632});
        g.setCornerRadius(18 * dp);
        g.setStroke((int) (1.5f * dp), GOLD);
        c.setBackground(g);
        TextView t = text(I18n.t("👑  نسخة VIP", "👑  VIP version"), 20, bold, ACC);
        c.addView(t);
        c.addView(text(I18n.t("صوت Google الدقيق مفعّل: المايك يكتب جملة جملة بعلامات الترقيم، وإن تعذّر يكمل بالصوت المجاني تلقائيًّا.", "Precise Google voice is on: the microphone types sentence by sentence with punctuation, and carries on with the free voice if it fails."), 14, medium, dim(0xE6)));
        addCard(c);
    }

    /** «حول كيبوردي»: الميزات التي يتقدّم بها على لوحات المفاتيح الأخرى */
    private void aboutSection() {
        section(I18n.t("حول كيبوردي", "About Kiboardi"));
        LinearLayout c = card();
        TextView head = text((CloudVoice.available() ? I18n.t("كيبوردي VIP", "Kiboardi VIP") : I18n.t("كيبوردي", "Kiboardi")) + I18n.t(" · الإصدار ", " · Version ") + "\u2066" + versionName() + "\u2069", 18, bold, ACC);
        if (Flavor.ADS) head.setOnLongClickListener(v -> { pickOwner(); return true; });
        c.addView(head);
        c.addView(text(I18n.t("لوحة مفاتيح عربية صُمّمت للكاتب العربي أولًا، وفيها ما لا تجمعه لوحة أخرى:", "A keyboard designed for the Arabic writer first, with features no other keyboard brings together:"), 14, medium, dim(0xD9)));
        java.util.List<String[]> f = new java.util.ArrayList<>();
        if (CloudVoice.available())
            f.add(new String[]{"👑", I18n.t("صوت Google الدقيق", "Precise Google voice"), I18n.t("يكتب كلامك جملةً جملةً بعلامات الترقيم، وإن انقطع أكمل بالصوت المجاني تلقائيًّا.", "Types your speech sentence by sentence with punctuation, and carries on with the free voice if it is interrupted.")});
        f.add(new String[]{"🎙️", I18n.t("مايك لا يتوقف", "A microphone that keeps going"), I18n.t("يسجّل ما دام إصبعك عليه، وبضغطتين يبقى يسمع ويكتب حتى توقفه بضغطة، لا جملة واحدة ثم يسكت.", "It records while your finger is on it. Double-tap and it keeps listening and typing until you tap to stop, instead of going quiet after one sentence.")});
        f.add(new String[]{"✋", I18n.t("رتّب لوحتك بيدك", "Arrange the keyboard yourself"), I18n.t("اضغط أي حرف أو رقم أو حركة أو همزة 3 ثوانٍ ثم المس مكانه الجديد 3 مرات، ولو في اللوحة الأخرى، فيتبادلان ويُحفظ ترتيبك.", "Hold any letter, digit, diacritic or hamza for 3 seconds, then tap its new place 3 times, even on the other language’s keyboard. The two swap places and your order is saved.")});
        f.add(new String[]{"⌨️", I18n.t("كل أنماط الترتيب", "Every layout"), I18n.t("آيفون وويندوز وأندرويد والأبجدي للعربية، وQWERTY وAZERTY وQWERTZ وDvorak وColemak للإنجليزية.", "iPhone, Windows, Android and alphabetical for Arabic; QWERTY, AZERTY, QWERTZ, Dvorak and Colemak for English.")});
        f.add(new String[]{"ً", I18n.t("تشكيل وهمزات بلمسة", "One-tap diacritics and hamzas"), I18n.t("صف كامل للحركات والتنوين والشدة والسكون، وصف للهمزات أ إ آ ء ٱ.", "A full row for the vowel marks, tanween, shadda and sukun, and a row for the hamzas أ إ آ ء ٱ.")});
        f.add(new String[]{"🔊", I18n.t("يقرأ لك ما كتبت", "Reads your text to you"), I18n.t("«اقرأ» تنطق النص المحدد أو نص الحقل كله بصوت واضح.", "“Read” speaks the selected text, or the whole field, in a clear voice.")});
        f.add(new String[]{"🧠", I18n.t("اقتراحات تتعلّمك", "Suggestions that learn from you"), I18n.t("تتعلم كلماتك وتتطور معك، وتبقى على هاتفك وحده فلا تُرسل إلى أي مكان.", "They learn your words and grow with you, and stay on your phone only. Nothing is sent anywhere.")});
        f.add(new String[]{"📋", I18n.t("حافظة وأدوات تحرير", "Clipboard and editing tools"), I18n.t("آخر 20 نصًّا نسخته مع تثبيت ما تحتاجه، والتراجع والإعادة، والنسخ والقص واللصق وتحديد الكل في الشريط.", "The last 20 texts you copied, with pinning for what you need, plus undo, redo, copy, cut, paste and select all on the toolbar.")});
        f.add(new String[]{"🎨", I18n.t("خطوط وألوان عربية", "Arabic fonts and colours"), I18n.t("خطوط عربية جميلة تختارها للمفاتيح، وأربعة أشكال ذهبية وخضراء للنهار والليل.", "Beautiful Arabic fonts for the keys, and four looks in gold and green for day and night.")});
        f.add(new String[]{"✅", I18n.t("تصحيح يفهم العربية", "Correction that understands Arabic"), I18n.t("يصحّح الخطأ الواضح عند المسافة ويعرض أقرب الكلمات، ولا يغيّر الكلمات الموصولة بالسوابق واللواحق.", "It fixes clear mistakes when you press space and offers the closest words, without changing words joined to prefixes and suffixes.")});
        f.add(new String[]{"🚀", I18n.t("زر يشغّل تطبيقاتك", "A button that opens your apps"), I18n.t("أيقونة تطبيقك المفضّل في شريط الكلمات تفتحه بلمسة، والضغط المطوّل يعرض أربعة غيره.", "Your favourite app’s icon on the word strip opens it in one tap; hold it to show four more.")});
        f.add(new String[]{"⚡", I18n.t("اختصاراتك", "Your shortcuts"), I18n.t("كلمة قصيرة تختارها تكتب عبارة كاملة عند المسافة.", "A short word of your choice types a whole phrase when you press space.")});
        f.add(new String[]{"👆", I18n.t("تحكّم بالسحب", "Control by sliding"), I18n.t("مرّر إصبعك على صف الحروف فيتحرك المؤشر داخل النص، وبين الصفوف فتُكتب الكلمة كاملة، وعلى أحد الطرفين إلى أعلى أو أسفل فتتبدّل اللغة.", "Slide along a row of letters to move the cursor, between rows to type a whole word, and up or down at either side to switch language.")});
        for (String[] x : f) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, (int) (10 * dp), 0, 0);
            TextView ic = text(x[0], 20, bold, ACC);
            ic.setGravity(Gravity.CENTER);
            row.addView(ic, new LinearLayout.LayoutParams((int) (36 * dp), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(x[1], 16, bold, CREAM));
            col.addView(text(x[2], 13.5f, medium, dim(0xBF)));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(row);
        }
        TextView by = text(I18n.t("صُنع في الكويت بيد محمد علي المعاتيق", "Made in Kuwait by Mohammad Ali Almaateeq"), 13, medium, dim(0x99));
        by.setGravity(Gravity.CENTER);
        by.setPadding(0, (int) (14 * dp), 0, 0);
        c.addView(by);
        addCard(c);
    }

    private TextView text(String s, float sp, Typeface tf, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s, 17, bold, ACC);
        t.setPadding(0, (int) (22 * dp), 0, (int) (8 * dp));
        add(t);
        return t;
    }

    private GradientDrawable cardBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(day ? 0xFFFBF6EA : 0xBF140E09);
        g.setCornerRadius(16 * dp);
        g.setStroke((int) Math.max(1, dp), day ? 0xFFCDB58C : 0x66F2B632);
        return g;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(cardBg());
        int p = (int) (16 * dp);
        c.setPadding(p, p, p, p);
        return c;
    }

    @SuppressLint("ClickableViewAccessibility")
    private TextView button(String s, int bgColor, int fg) {
        TextView t = text(s, 16, bold, fg);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight((int) (50 * dp));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgColor);
        g.setCornerRadius(14 * dp);
        t.setBackground(g);
        t.setElevation(4 * dp);
        t.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(110).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(easeOut).start();
            return false;
        });
        return t;
    }

    private void toggle(LinearLayout parent, String title, String sub, String key) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight((int) (52 * dp));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 16, bold, CREAM));
        if (sub != null) texts.addView(text(sub, 13, medium, dim(0x99)));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(Prefs.get(this, key));
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{day ? 0xFFB07A10 : GOLD, day ? 0xFF9A8763 : 0xFFB8A88C}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{0x99F2B632, dim(0x55)}));
        sw.setOnCheckedChangeListener((b, on) -> Prefs.set(this, key, on));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        parent.addView(row);
    }

    private void add(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (8 * dp);
        root.addView(v, lp);
        enter(v);
    }

    private void addCard(View v) {
        // كل مربع يحمل في زاويته سهم رجوع إلى الكيبورد، على حافته العليا فلا يغطي شيئًا من محتواه
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        android.widget.FrameLayout.LayoutParams clp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = (int) (14 * dp);
        box.addView(v, clp);
        box.addView(backArrow(), backArrowLp());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (2 * dp);
        root.addView(box, lp);
        enter(box);
    }

    /** سهم دائري صغير: يخرج من الإعدادات ويرجع إلى الكتابة والكيبورد ظاهر. */
    private View backArrow() {
        TextView a = text("↩", 17, bold, INK);
        a.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(GOLD);
        g.setStroke((int) (2 * dp), 0xFF1A120B);
        a.setBackground(g);
        a.setContentDescription(I18n.t("رجوع إلى الكيبورد", "Back to the keyboard"));
        a.setOnClickListener(x -> backToTyping());
        a.setElevation(4 * dp);
        return a;
    }

    private android.widget.FrameLayout.LayoutParams backArrowLp() {
        int s = (int) (30 * dp);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(s, s, Gravity.TOP | (I18n.en ? Gravity.RIGHT : Gravity.LEFT));
        lp.leftMargin = lp.rightMargin = (int) (12 * dp);
        return lp;
    }

    /** دخول متتابع: كل بطاقة تنبثق بعد سابقتها بقليل. */
    private void enter(View v) {
        v.setAlpha(0f);
        v.setTranslationY(22 * dp);
        v.setScaleX(0.97f);
        v.setScaleY(0.97f);
        v.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f)
                .setStartDelay(60L * animIndex++).setDuration(420).setInterpolator(easeOut).start();
    }

    /** بطاقة معاينة لشكل اللوحة: الخلفية والشريط ومفاتيح مصغرة. */
    private final class Swatch extends View {
        private final Theme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();

        Swatch(Context c, Theme t) {
            super(c);
            this.t = t;
            setOnClickListener(v -> {
                Prefs.of(MainActivity.this).edit().putString("theme", t.id).apply();
                for (Swatch s : swatches) if (s != null) s.invalidate();
                v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90)
                        .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(easeOut).start()).start();
            });
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = 14 * dp;
            boolean sel = t.id.equals(Prefs.of(MainActivity.this).getString("theme", Theme.GOLD_NIGHT.id));
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h, new int[]{t.bg1, t.bg2, t.bg3}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            p.setShader(new LinearGradient(0, 0, 0, 22 * dp, t.bar1, t.bar2, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, 22 * dp, p);
            p.setShader(null);
            c.restore();
            p.setColor(t.barIcon);
            for (int i = 0; i < 5; i++) c.drawCircle(w * (i + 1) / 6f, 11 * dp, 2.6f * dp, p);
            float kw = (w - 16 * dp) / 6f, kh = 16 * dp, y0 = 32 * dp;
            for (int row = 0; row < 2; row++) {
                for (int i = 0; i < 6; i++) {
                    float x = 8 * dp + i * kw;
                    float y = y0 + row * (kh + 5 * dp);
                    boolean enter = row == 1 && i == 5;
                    p.setColor(t.shadow);
                    c.drawRoundRect(x + 2 * dp, y + 1.5f * dp, x + kw - 2 * dp, y + kh + 1.5f * dp, 4 * dp, 4 * dp, p);
                    p.setColor(enter ? t.enter : (row == 1 && i == 0 ? t.keyOn : t.key));
                    c.drawRoundRect(x + 2 * dp, y, x + kw - 2 * dp, y + kh, 4 * dp, 4 * dp, p);
                }
            }
            p.setTypeface(bold);
            p.setTextSize(14 * dp);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(t.text);
            c.drawText(I18n.name(t.name), w / 2, h - 12 * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sel ? 3 * dp : dp);
            p.setColor(sel ? GOLD : dim(0x40));
            r.inset(p.getStrokeWidth() / 2, p.getStrokeWidth() / 2);
            c.drawRoundRect(r, rad, rad, p);
            if (sel) {
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(w - 16 * dp, h - 17 * dp, 9 * dp, p);
                p.setColor(INK);
                p.setStrokeWidth(2 * dp);
                p.setStyle(Paint.Style.STROKE);
                c.drawLine(w - 20 * dp, h - 17 * dp, w - 17 * dp, h - 14 * dp, p);
                c.drawLine(w - 17 * dp, h - 14 * dp, w - 12 * dp, h - 20 * dp, p);
            }
        }
    }

    /** خط ليزر ذهبي يعبر تحت العنوان كل بضع ثوانٍ. */
    private static final class LaserLine extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float t;

        LaserLine(Context c) {
            super(c);
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1.6f).setDuration(3200);
            a.setRepeatCount(ValueAnimator.INFINITE);
            a.addUpdateListener(v -> { t = (float) v.getAnimatedValue(); invalidate(); });
            a.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), y = getHeight() / 2f;
            p.setShader(null);
            p.setColor(0x33F2B632);
            p.setStrokeWidth(getHeight() / 5f);
            c.drawLine(w * 0.2f, y, w * 0.8f, y, p);
            if (t > 1f) return;
            float x = w * (1f - t);
            p.setShader(new LinearGradient(x, 0, x + w * 0.3f, 0, new int[]{0xFFFFF3DC, 0xFFF2B632, 0x00F2B632},
                    null, Shader.TileMode.CLAMP));
            p.setStrokeWidth(getHeight() / 2.2f);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(x, y, Math.min(w, x + w * 0.3f), y, p);
        }
    }
}
