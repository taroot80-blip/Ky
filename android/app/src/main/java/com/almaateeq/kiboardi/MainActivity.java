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
    private static final int GOLD = 0xFFF2B632, CREAM = 0xFFFFF3DC, INK = 0xFF1A120B, GREEN = 0xFF22C55E, RED = 0xFFEF4444;

    private float dp;
    private Typeface bold, medium;
    private LinearLayout root;
    private TextView[] stepState = new TextView[3];
    private int animIndex;
    private final Swatch[] swatches = new Swatch[4];
    private static final int PICK_FONT = 11, SAVE_WORDS = 12, OPEN_WORDS = 13;
    private TextView fontBtn;

    private String fontLabel() {
        List<String[]> fs = UserFonts.list(this);
        if (fs.isEmpty()) return "أضف خطًا من هاتفك: فاطمة أو قمرة (ملف otf أو ttf)";
        StringBuilder b = new StringBuilder("✓ ");
        for (int i = 0; i < fs.size(); i++) b.append(i == 0 ? "" : "، ").append(fs.get(i)[1]);
        return b.append(" — المس لإضافة خط آخر").toString();
    }

    /** ينسخ ملف الخط إلى داخل التطبيق ويتحقق أنه خط صالح، ثم يجعله خط الحروف. */
    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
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
            Toast.makeText(this, "أُضيف خط «" + name + "» وصار خط الحروف ✓", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            tmp.delete();
            Toast.makeText(this, "هذا الملف ليس خطًا صالحًا. اختر ملف otf أو ttf", Toast.LENGTH_LONG).show();
        }
    }
    private final PathInterpolator easeOut = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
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
                t.setTextColor(n < 0 ? CREAM : GOLD);
                t.setTypeface(n < 0 ? medium : bold);
                t.setPadding(pad, pad / 2, pad, pad / 2);
                t.setGravity(Gravity.CENTER_VERTICAL);
                t.setMinHeight((int) (52 * dp));
                t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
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
                if (fav.size() >= Apps.MAX) { Toast.makeText(this, "خمسة تطبيقات على الأكثر؛ المس واحدًا منها لإزالته", Toast.LENGTH_SHORT).show(); return; }
                fav.add(pkg);
            }
            ad.notifyDataSetChanged();
        });
        dialog("اختر حتى 5 تطبيقات، والأول يظهر على الزر").setView(lv)
                .setPositiveButton("احفظ", (d, k) -> { Apps.save(this, fav); if (fromKb) backToTyping(); })
                .setNegativeButton("إلغاء", null).show();
    }

    private void phraseFrom(Intent i) {
        if (i.getBooleanExtra(EXTRA_APPS, false)) appsDialog();
        int n = i.getIntExtra(EXTRA_PHRASE, -1);
        if (n >= 0 && n < Phrases.N) phraseForm(n);
    }

    private void phrasesDialog() {
        String[] rows = new String[Phrases.N];
        for (int i = 0; i < rows.length; i++) rows[i] = (i + 1) + ".  " + Phrases.text(this, i);
        dialog("عبارات صفحة الأشكال: المس الخانة لتبديلها")
                .setItems(rows, (d, i) -> phraseForm(i)).setNegativeButton("إغلاق", null).show();
    }

    private void phraseForm(int i) {
        EditText e = field("رمز أو عبارة", Phrases.text(this, i));
        dialog("الخانة " + (i + 1) + " من اليمين").setView(form(e))
                .setPositiveButton("احفظ", (d, k) -> {
                    String t = e.getText().toString().trim();
                    if (t.isEmpty()) { Toast.makeText(this, "الخانة لا تبقى فارغة", Toast.LENGTH_SHORT).show(); return; }
                    if (!t.equals(Phrases.text(this, i))) Phrases.set(this, i, t);
                    Toast.makeText(this, "حُفظت العبارة ✓", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("أعد الأصل", (d, k) -> Phrases.reset(this, i))
                .setNegativeButton("إلغاء", null).show();
    }

    /** يرجع إلى التطبيق الذي كنت تكتب فيه، واللوحة تظهر من جديد. */
    private void backToTyping() {
        Prefs.of(this).edit().putLong(KiboardService.SHOW_REQ, System.currentTimeMillis()).apply();
        fromKb = false;
        finishAndRemoveTask();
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
        texts.addView(text("النتوء: زر الرجوع إلى كيبوردي", 16, bold, CREAM));
        texts.addView(text("لسان صغير على حافة الشاشة يظهر حين تستعمل لوحة أخرى؛ المسه مرة لتظهر كيبوردي، ومرتين لهذه الإعدادات، واسحبه لتغيّر موضعه", 13, medium, 0x99FFF3DC));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabSwitch = new Switch(this);
        int[][] states = {{android.R.attr.state_checked}, {}};
        tabSwitch.setThumbTintList(new ColorStateList(states, new int[]{GOLD, 0xFFB8A88C}));
        tabSwitch.setTrackTintList(new ColorStateList(states, new int[]{0x99F2B632, 0x55FFF3DC}));
        tabSwitch.setChecked(Prefs.of(this).getBoolean(FloatService.PREF, false) && android.provider.Settings.canDrawOverlays(this));
        tabSwitch.setOnCheckedChangeListener((b, on) -> {
            Prefs.of(this).edit().putBoolean(FloatService.PREF, on).apply();
            if (!on) { FloatService.stop(this); return; }
            if (!android.provider.Settings.canDrawOverlays(this)) {
                if (Flavor.SALE) { overlayDisclosure(); return; }
                Toast.makeText(this, "اسمح لكيبوردي بالظهور فوق التطبيقات ثم ارجع", Toast.LENGTH_LONG).show();
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName())));
            } else FloatService.startIfEnabled(this);
        });
        row.addView(tabSwitch);
        row.setOnClickListener(v -> tabSwitch.toggle());
        parent.addView(row);
        if (!Flavor.HAS_ACCESS) return;
        accBtn = button("", 0xFF3D2C1B, CREAM);
        accBtn.setText(accLabel());
        accBtn.setOnClickListener(v -> {
            Toast.makeText(this, "اختر «رجوع كيبوردي» من التطبيقات المثبّتة وشغّله", Toast.LENGTH_LONG).show();
            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (6 * dp);
        parent.addView(accBtn, lp);
    }

    private TextView accBtn;

    /** إفصاح واضح قبل طلب إذن «الظهور فوق التطبيقات»، كما تطلب سياسة Google Play. */
    private void overlayDisclosure() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("إذن الظهور فوق التطبيقات")
                .setMessage("يحتاج «النتوء» إلى هذا الإذن ليعرض زرًا صغيرًا على حافة الشاشة حين تستعمل لوحة مفاتيح أخرى، "
                        + "فتلمسه لتعود إلى كيبوردي.\n\n"
                        + "لا يقرأ هذا الإذن ما على الشاشة ولا ما تكتبه، ولا يجمع أي بيانات. "
                        + "ويبقى في شريط الإشعارات إشعار صغير ما دام النتوء يعمل. وتستطيع إيقافه متى شئت من هذا الخيار.")
                .setPositiveButton("متابعة إلى الإذن", (d, w) -> startActivity(new Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("ليس الآن", (d, w) -> {
                    Prefs.of(this).edit().putBoolean(FloatService.PREF, false).apply();
                    if (tabSwitch != null) tabSwitch.setChecked(false);
                })
                .setNeutralButton("↩ الكيبورد", (d, w) -> {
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
        return Flavor.accessEnabled() ? "✓ الرجوع بلمسة على النتوء يعمل"
                : "فعّل الرجوع بلمسة: «رجوع كيبوردي» في إمكانية الوصول";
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
            else Toast.makeText(this, "لم تُختر كيبوردي. اضغط «اختر اللوحة» في الخطوة 2", Toast.LENGTH_LONG).show();
        }
    }

    private TextView buyBtn, trialText;
    private android.widget.FrameLayout bannerBox;

    /** بطاقة النسخة المجانية: حالة التجربة، وزر الشراء من داخل التطبيق، واستعادة الشراء. */
    private void freeCard() {
        section("النسخة المجانية");
        LinearLayout c = card();
        trialText = text("", 15, medium, CREAM);
        c.addView(trialText);
        addCard(c);
        buyBtn = button("", GOLD, INK);
        buyBtn.setOnClickListener(v -> Billing.buy(this));
        add(buyBtn);
        TextView restore = button("استعادة شراء سابق", 0xFF3D2C1B, CREAM);
        restore.setOnClickListener(v -> Billing.refresh(this, true));
        add(restore);
        refreshFree();
        Billing.start(this, this::refreshFree);
    }

    /** يحدّث نص التجربة وزر الشراء والبانر بعد أي تغيّر في حالة الشراء. */
    void refreshFree() {
        if (trialText == null) return;
        if (Unlock.owned(this)) {
            trialText.setText("✓ النسخة الكاملة مفعّلة بلا إعلانات. شكرًا لدعمك");
            buyBtn.setVisibility(View.GONE);
            if (bannerBox != null) { bannerBox.removeAllViews(); bannerBox.setVisibility(View.GONE); }
        } else if (Unlock.inTrial(this)) {
            trialText.setText("تجربة مجانية كاملة: بقي " + Unlock.daysLeft(this) + " من " + Unlock.TRIAL_DAYS
                    + " أيام. بعدها تتوقف اللوحة حتى تشتري النسخة الكاملة مرة واحدة، فتعمل دائمًا وتُرفع الإعلانات.");
            buyBtn.setText("اشترِ النسخة الكاملة " + Billing.price() + " — بلا إعلانات");
        } else {
            trialText.setText("انتهت التجربة المجانية. اشترِ النسخة الكاملة مرة واحدة لتعود اللوحة إلى العمل دائمًا وبلا إعلانات.");
            buyBtn.setText("اشترِ النسخة الكاملة " + Billing.price());
        }
    }

    // ———————————————————— البناء ————————————————————

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2A1D12, 0xFF1A120B, 0xFF0B0805});
        sv.setBackground(bg);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = (int) (18 * dp);
        root.setPadding(p, (int) (28 * dp), p, (int) (40 * dp));
        sv.addView(root);
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackground(bg);
        // زر ثابت أعلى الشاشة: يخرج من الإعدادات إلى الكتابة مباشرة
        // ظاهر دائمًا، أيًّا كان طريق فتح الإعدادات
        backBar = button("↩  رجوع إلى الكيبورد", GOLD, INK);
        backBar.setOnClickListener(v -> backToTyping());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int bm = (int) (12 * dp);
        blp.setMargins(bm, (int) (30 * dp), bm, (int) (4 * dp));
        frame.addView(backBar, blp);
        frame.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (Flavor.ADS) {
            // البانر أسفل شاشة الإعدادات فقط، ولا إعلانات على اللوحة نفسها أبدًا
            bannerBox = new android.widget.FrameLayout(this);
            frame.addView(bannerBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            setContentView(frame);
            if (Unlock.showAds(this)) Ads.start(this, () -> { if (Unlock.showAds(this)) Ads.banner(this, bannerBox); });
        } else setContentView(frame);

        TextView title = text(CloudVoice.available() ? "كيبوردي VIP" : "كيبوردي", 34, bold, GOLD);
        title.setGravity(Gravity.CENTER);
        add(title);
        LaserLine laser = new LaserLine(this);
        root.addView(laser, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (6 * dp)));
        TextView sub = text("لوحة مفاتيح عربية وإنجليزية فيها المايك، والتراجع والإعادة، والنسخ واللصق، وأزرار التشكيل، وحافظة لآخر ما نسخته، واقتراح الكلمات.", 15, medium, 0xD9FFF3DC);
        sub.setGravity(Gravity.CENTER);
        add(sub);
        if (Flavor.ADS) freeCard();
        if (CloudVoice.available()) vipCard();

        section("التشغيل في ثلاث خطوات");
        step(0, "فعّل كيبوردي", "افتح قائمة لوحات المفاتيح وشغّل «كيبوردي». سيظهر تحذير أندرويد المعتاد لكل لوحة مفاتيح؛ واللوحة لا ترسل ما تكتبه إلى أي مكان.",
                "افتح الإعدادات", v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        step(1, "اجعلها اللوحة الحالية", "اختر «كيبوردي» من القائمة لتكتب بها في كل التطبيقات.",
                "اختر اللوحة", v -> {
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showInputMethodPicker();
                });
        step(2, "اسمح بالمايك", "للكتابة بالصوت بالعربية والإنجليزية. تمر عبر خدمة Google للتعرف على الكلام وتحتاج إنترنت.",
                "اسمح بالمايك", v -> askMic());

        section("الشكل");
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
        toggle(autoCard, "ليلي ونهاري تلقائيًا", "يتبدّل الشكل المختار بين الليلي والنهاري مع وضع الهاتف", Prefs.AUTO_NIGHT);
        addCard(autoCard);
        fontBtn = button(fontLabel(), 0xFF3D2C1B, CREAM);
        fontBtn.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(pick, PICK_FONT); }
            catch (Exception e) { Toast.makeText(this, "لم يُفتح مدير الملفات", Toast.LENGTH_SHORT).show(); }
        });
        add(fontBtn);
        TextView clearFonts = button("احذف الخطوط المضافة من الهاتف", 0xFF3D2C1B, CREAM);
        clearFonts.setOnClickListener(v -> {
            UserFonts.clear(this);
            fontBtn.setText(fontLabel());
            Toast.makeText(this, "حُذفت الخطوط المضافة", Toast.LENGTH_SHORT).show();
        });
        add(clearFonts);

        section("الخيارات");
        LinearLayout opts = card();
        toggle(opts, "الاهتزاز عند الضغط", null, Prefs.VIBRATE);
        toggle(opts, "صوت الضغط", null, Prefs.SOUND);
        toggle(opts, "تصحيح تلقائي", "يصحّح الكلمة عند المسافة، والمسح مباشرة بعدها يعيد ما كتبته", Prefs.AUTOFIX);
        toggle(opts, "الكتابة بالسحب المتصل", "مرّر إصبعك على حروف الكلمة دون رفعه، منتقلًا بين الصفوف", Prefs.GLIDE);
        toggle(opts, "إخفاء اللوحة عند الضغط خارج الكتابة", "الضغط أو التمرير في مساحة لا كتابة فيها يُنزل اللوحة", Prefs.OUTSIDE);
        if (CloudVoice.available())
            toggle(opts, "صوت فوري بدل صوت Google الدقيق", "يظهر الكلام كلمة كلمة أثناء النطق، بلا علامات ترقيم", Prefs.FAST_VOICE);
        toggle(opts, "تعلّم كلماتي", "تُحفظ على هاتفك فقط، ولا تُحفظ في حقول كلمات المرور", Prefs.LEARN);
        toggle(opts, "سجل الحافظة", "آخر 20 نصًا نسختها، وما تثبّته منها، بالضغط المطوّل على زر اللصق. لا تُحفظ فيه كلمات السر المنسوخة من تطبيقاتها", Prefs.CLIPS);
        floatTabRow(opts);
        addCard(opts);
        TextView resetH = button("أعد ارتفاع اللوحة إلى أصله", 0xFF3D2C1B, CREAM);
        resetH.setOnClickListener(v -> {
            Prefs.of(this).edit().putFloat("scale", 1f).putBoolean(Prefs.TALL, false).apply();
            Toast.makeText(this, "عاد الارتفاع إلى أصله", Toast.LENGTH_SHORT).show();
        });
        add(resetH);
        TextView resetOrder = button("أعد ترتيب الحروف والأزرار إلى أصله", 0xFF3D2C1B, CREAM);
        resetOrder.setOnClickListener(v -> {
            android.content.SharedPreferences.Editor ed = Prefs.of(this).edit();
            for (String k : Prefs.of(this).getAll().keySet()) if (k.startsWith("order_") || k.startsWith("plan_order_")) ed.remove(k);
            ed.remove("tools_order").apply();
            Toast.makeText(this, "عاد ترتيب الحروف والأزرار إلى أصله", Toast.LENGTH_SHORT).show();
        });
        add(resetOrder);

        section("كلماتي واختصاراتي");
        TextView sc = button("الاختصارات: كلمة قصيرة تكتب عبارة", 0xFF3D2C1B, CREAM);
        sc.setOnClickListener(v -> shortcutsDialog());
        add(sc);
        TextView ap = button("زر التطبيقات: اختر ما يشغّله", 0xFF3D2C1B, CREAM);
        ap.setOnClickListener(v -> appsDialog());
        add(ap);
        TextView ph = button("عبارات صفحة الأشكال: صلى الله عليه وآله وسلم، (ع)، ﷽…", 0xFF3D2C1B, CREAM);
        ph.setOnClickListener(v -> phrasesDialog());
        add(ph);
        TextView lw = button("الكلمات التي تعلّمتها: عرض وحذف وإضافة", 0xFF3D2C1B, CREAM);
        lw.setOnClickListener(v -> wordsDialog());
        add(lw);
        TextView sv1 = button("احفظ كلماتي واختصاراتي في ملف", 0xFF3D2C1B, CREAM);
        sv1.setOnClickListener(v -> openFile(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .putExtra(Intent.EXTRA_TITLE, "kiboardi-words.txt"), SAVE_WORDS));
        add(sv1);
        TextView ld = button("استعد كلماتي من ملف", 0xFF3D2C1B, CREAM);
        ld.setOnClickListener(v -> openFile(new Intent(Intent.ACTION_OPEN_DOCUMENT), OPEN_WORDS));
        add(ld);

        section("جرّب الكتابة");
        EditText test = new EditText(this);
        test.setHint("اكتب هنا لتجربة اللوحة…");
        test.setTextColor(CREAM);
        test.setHintTextColor(0x80FFF3DC);
        test.setTypeface(medium);
        test.setTextSize(17);
        test.setMinLines(3);
        test.setGravity(Gravity.TOP | Gravity.START);
        test.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        test.setBackground(cardBg());
        int tp = (int) (14 * dp);
        test.setPadding(tp, tp, tp, tp);
        addCard(test);

        section("شريط الأدوات");
        TextView help = text("🎤 المايك: اضغط باستمرار ليسجّل حتى ترفع إصبعك، أو ضغطتين ليبقى يسجّل وضغطة لإيقافه   ↶ تراجع   ↷ إعادة   ⧉ نسخ (مطوّلًا: قص)   📋 لصق   ⬚ تحديد الكل   🗒 الحافظة   حَ التشكيل   ⚙ الإعدادات   ↕ السهمان: اضغطهما لطيّ اللوحة وفردها، واسحبهما إلى الأعلى أو الأسفل لتكبيرها وتصغيرها\n"
                + "اسحب على المسافة يمينًا أو يسارًا لتبديل اللغة؛ عليها كرة اللغة وEN أو عربي. "
                + "والنقاط الثلاث ⋯ في شريط الكلمات تختار ما يظهر فوق الحروف: الحركات، أو الهمزات (أ إ آ ء ئ ؤ ٱ)، أو الأرقام، أو بلا شريط، و«خ» لاختيار خط الحروف: تجوال أو القاهرة أو النسخ، أو المركزي، أو ما أضفته من هاتفك مثل فاطمة وقمرة. "
                + "مرّر إصبعك أفقيًا على صف الحروف دون رفعه ليتحرك المؤشر داخل النص، وانتقل بين الصفوف من أول السحب لتكتب كلمة كاملة. "
                + "والوجوه 😊 في الركن الأيسر، ولتبديل لوحة المفاتيح اضغط على المسافة مطوّلًا. "
                + "زر النقطة: الضغط المطوّل يكتب : ونصفه الأسفل يُنزل اللوحة. وزر .com: الضغط المطوّل يكتب @. "
                + "واضغط مطوّلًا على الحرف لترى أشكاله: ا ← أ إ آ، وي ← ى ئ، ول ← لا.", 14, medium, 0xD9FFF3DC);
        help.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
        help.setLineSpacing(4 * dp, 1f);
        LinearLayout hc = card();
        hc.addView(help);
        addCard(hc);

        TextView forget = button("امسح الكلمات التي تعلّمتها", RED, CREAM);
        forget.setOnClickListener(v -> {
            // تحذف الملف، وتمسح اللوحة ما في ذاكرتها عند فتحها القادم
            Prefs.of(this).edit().putLong("forget", System.currentTimeMillis()).apply();
            Words.get(this).forgetAll();
            Toast.makeText(this, "مُسحت الكلمات المحفوظة", Toast.LENGTH_SHORT).show();
        });
        add(forget);

        if (Flavor.SALE) {
            section("التواصل");
            TextView contact = button("تواصل مع المطوّر", GOLD, INK);
            contact.setOnClickListener(v -> {
                Intent mail = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + Flavor.CONTACT))
                        .putExtra(Intent.EXTRA_SUBJECT, "كيبوردي — " + versionName());
                try { startActivity(mail); }
                catch (Exception e) { Toast.makeText(this, Flavor.CONTACT, Toast.LENGTH_LONG).show(); }
            });
            add(contact);
            TextView privacy = button("سياسة الخصوصية", 0xFF3D2C1B, CREAM);
            privacy.setOnClickListener(v -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Flavor.PRIVACY))); }
                catch (Exception ignored) {}
            });
            add(privacy);
        }

        aboutSection();

        TextView credit = text("قاموس الكلمات من مشروع wordfreq (رخصة CC BY-SA 4.0)، والخطوط تجوال والقاهرة ونوتو نسخ والمركزي Markazi Text، ورسم علامة الريال من Saudi Riyal Font (رخصة OFL).", 12, medium, 0x80FFF3DC);
        credit.setGravity(Gravity.CENTER);
        add(credit);
    }

    private void openFile(Intent i, int code) {
        try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE).setType(code == SAVE_WORDS ? "text/plain" : "*/*"), code); }
        catch (Exception e) { Toast.makeText(this, "لم يُفتح مدير الملفات", Toast.LENGTH_SHORT).show(); }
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
                Toast.makeText(this, "حُفظت كلماتك واختصاراتك ✓", Toast.LENGTH_LONG).show();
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
            Toast.makeText(this, words + cuts == 0 ? "ليس في هذا الملف كلمات من كيبوردي"
                    : "استُعيدت " + words + " كلمة و" + cuts + " اختصار ✓", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, save ? "تعذّر حفظ الملف" : "تعذّر فتح الملف", Toast.LENGTH_LONG).show();
        }
    }

    private EditText field(String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setTypeface(medium);
        e.setTextSize(16);
        e.setTextColor(CREAM);
        e.setHintTextColor(0x99FFF3DC);
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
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
        return new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title);
    }

    private void shortcutsDialog() {
        final java.util.ArrayList<java.util.Map.Entry<String, String>> l = new java.util.ArrayList<>(Shortcuts.all(this).entrySet());
        String[] rows = new String[l.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = l.get(i).getKey() + "  ←  " + l.get(i).getValue();
        dialog(rows.length == 0 ? "لا اختصارات بعد" : "الاختصارات: المس اختصارًا لتعديله")
                .setItems(rows, (d, i) -> shortcutForm(l.get(i).getKey(), l.get(i).getValue()))
                .setPositiveButton("أضف اختصارًا", (d, i) -> shortcutForm("", ""))
                .setNegativeButton("إغلاق", null).show();
    }

    private void shortcutForm(String word, String full) {
        EditText a = field("الاختصار، مثل: سل", word), b = field("العبارة الكاملة", full);
        a.setSingleLine();
        android.app.AlertDialog.Builder x = dialog(word.isEmpty() ? "اختصار جديد" : "تعديل الاختصار").setView(form(a, b))
                .setPositiveButton("احفظ", (d, i) -> {
                    String w = a.getText().toString().trim(), t = b.getText().toString().trim();
                    boolean ok = !w.isEmpty() && !t.isEmpty();
                    // الاختصار كلمة واحدة من حروف، لأن اللوحة تتعرّف عليه عند المسافة
                    for (int k = 0; k < w.length(); k++) ok &= Words.isWordChar(w.charAt(k));
                    if (!ok) { Toast.makeText(this, "اكتب اختصارًا من حروف فقط بلا مسافات، ومعه عبارته", Toast.LENGTH_LONG).show(); return; }
                    if (!word.isEmpty() && !word.equals(w)) Shortcuts.remove(this, word);
                    Shortcuts.put(this, w, t);
                    shortcutsDialog();
                }).setNegativeButton("إلغاء", null);
        if (!word.isEmpty()) x.setNeutralButton("احذف", (d, i) -> { Shortcuts.remove(this, word); shortcutsDialog(); });
        x.show();
    }

    private void wordsDialog() {
        final java.util.List<String> l = Words.get(this).learnedWords();
        dialog(l.isEmpty() ? "لم تتعلّم اللوحة كلمات بعد" : "المس الكلمة لحذفها (" + l.size() + ")")
                .setItems(l.toArray(new String[0]), (d, i) -> dialog("حذف «" + l.get(i) + "»؟")
                        .setPositiveButton("احذف الكلمة", (e, k) -> { Words.get(this).forget(l.get(i)); Words.get(this).save(); wordsDialog(); })
                        .setNegativeButton("إلغاء", (e, k) -> wordsDialog()).show())
                .setPositiveButton("أضف كلمة", (d, i) -> {
                    EditText a = field("كلمة أو اسم لا يُصحَّح", "");
                    a.setSingleLine();
                    dialog("إضافة كلمة").setView(form(a)).setPositiveButton("أضف", (e, k) -> {
                        Words.get(this).trust(a.getText().toString());
                        Words.get(this).save();
                        wordsDialog();
                    }).setNegativeButton("إلغاء", null).show();
                })
                .setNegativeButton("إغلاق", null).show();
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
        TextView b = text(body, 14, medium, 0xCCFFF3DC);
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
        stepState[i].setText(ok ? "✓ تم" : "لم يتم بعد");
        stepState[i].setTextColor(ok ? GREEN : 0x99FFF3DC);
    }

    private void askMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "المايك مسموح ✓", Toast.LENGTH_SHORT).show();
            return;
        }
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        refreshSteps();
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, "تم. ارجع إلى الكتابة واضغط زر المايك", Toast.LENGTH_LONG).show();
    }

    // ———————————————————— أدوات البناء ————————————————————

    /** بطاقة نسخة VIP: صوت Google الدقيق مفعّل */
    private void vipCard() {
        LinearLayout c = card();
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[]{0x55F2B632, 0x22F2B632});
        g.setCornerRadius(18 * dp);
        g.setStroke((int) (1.5f * dp), GOLD);
        c.setBackground(g);
        TextView t = text("👑  نسخة VIP", 20, bold, GOLD);
        c.addView(t);
        c.addView(text("صوت Google الدقيق مفعّل: المايك يكتب جملة جملة بعلامات الترقيم، وإن تعذّر يكمل بالصوت المجاني تلقائيًّا.", 14, medium, 0xE6FFF3DC));
        addCard(c);
    }

    /** «حول كيبوردي»: الميزات التي يتقدّم بها على لوحات المفاتيح الأخرى */
    private void aboutSection() {
        section("حول كيبوردي");
        LinearLayout c = card();
        TextView head = text((CloudVoice.available() ? "كيبوردي VIP" : "كيبوردي") + " · الإصدار " + versionName(), 18, bold, GOLD);
        c.addView(head);
        c.addView(text("لوحة مفاتيح عربية صُمّمت للكاتب العربي أولًا، وفيها ما لا تجمعه لوحة أخرى:", 14, medium, 0xD9FFF3DC));
        java.util.List<String[]> f = new java.util.ArrayList<>();
        if (CloudVoice.available())
            f.add(new String[]{"👑", "صوت Google الدقيق", "يكتب كلامك جملةً جملةً بعلامات الترقيم، وإن انقطع أكمل بالصوت المجاني تلقائيًّا."});
        f.add(new String[]{"🎙️", "مايك لا يتوقف", "يسجّل ما دام إصبعك عليه، وبضغطتين يبقى يسمع ويكتب حتى توقفه بضغطة، لا جملة واحدة ثم يسكت."});
        f.add(new String[]{"✋", "رتّب لوحتك بيدك", "اضغط أي حرف أو زر 3 ثوانٍ ثم المس مكانه الجديد 3 مرات، فيتبادلان ويُحفظ ترتيبك."});
        f.add(new String[]{"⌨️", "كل أنماط الترتيب", "آيفون وويندوز وأندرويد والأبجدي للعربية، وQWERTY وAZERTY وQWERTZ وDvorak وColemak للإنجليزية."});
        f.add(new String[]{"ً", "تشكيل وهمزات بلمسة", "صف كامل للحركات والتنوين والشدة والسكون، وصف للهمزات أ إ آ ء ٱ."});
        f.add(new String[]{"🔊", "يقرأ لك ما كتبت", "«اقرأ» تنطق النص المحدد أو نص الحقل كله بصوت واضح."});
        f.add(new String[]{"🧠", "اقتراحات تتعلّمك", "تتعلم كلماتك وتتطور معك، وتبقى على هاتفك وحده فلا تُرسل إلى أي مكان."});
        f.add(new String[]{"📋", "حافظة وأدوات تحرير", "آخر 20 نصًّا نسخته مع تثبيت ما تحتاجه، والتراجع والإعادة، والنسخ والقص واللصق وتحديد الكل في الشريط."});
        f.add(new String[]{"🎨", "خطوط وألوان عربية", "خطوط عربية جميلة تختارها للمفاتيح، وأربعة أشكال ذهبية وخضراء للنهار والليل."});
        f.add(new String[]{"✅", "تصحيح يفهم العربية", "يصحّح الخطأ الواضح عند المسافة ويعرض أقرب الكلمات، ولا يغيّر الكلمات الموصولة بالسوابق واللواحق."});
        f.add(new String[]{"🚀", "زر يشغّل تطبيقاتك", "أيقونة تطبيقك المفضّل في شريط الكلمات تفتحه بلمسة، والضغط المطوّل يعرض أربعة غيره."});
        f.add(new String[]{"⚡", "اختصاراتك", "كلمة قصيرة تختارها تكتب عبارة كاملة عند المسافة."});
        f.add(new String[]{"👆", "تحكّم بالسحب", "مرّر إصبعك على صف الحروف فيتحرك المؤشر داخل النص، وبين الصفوف فتُكتب الكلمة كاملة، وعلى المسافة فتتبدّل اللغة."});
        for (String[] x : f) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, (int) (10 * dp), 0, 0);
            TextView ic = text(x[0], 20, bold, GOLD);
            ic.setGravity(Gravity.CENTER);
            row.addView(ic, new LinearLayout.LayoutParams((int) (36 * dp), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(x[1], 16, bold, CREAM));
            col.addView(text(x[2], 13.5f, medium, 0xBFFFF3DC));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(row);
        }
        TextView by = text("صُنع في الكويت بيد محمد علي المعاتيق", 13, medium, 0x99FFF3DC);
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

    private void section(String s) {
        TextView t = text(s, 17, bold, GOLD);
        t.setPadding(0, (int) (22 * dp), 0, (int) (8 * dp));
        add(t);
    }

    private GradientDrawable cardBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xBF140E09);
        g.setCornerRadius(16 * dp);
        g.setStroke((int) Math.max(1, dp), 0x66F2B632);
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
        if (sub != null) texts.addView(text(sub, 13, medium, 0x99FFF3DC));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(Prefs.get(this, key));
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{GOLD, 0xFFB8A88C}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{0x99F2B632, 0x55FFF3DC}));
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
        a.setContentDescription("رجوع إلى الكيبورد");
        a.setOnClickListener(x -> backToTyping());
        a.setElevation(4 * dp);
        return a;
    }

    private android.widget.FrameLayout.LayoutParams backArrowLp() {
        int s = (int) (30 * dp);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(s, s, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = (int) (12 * dp);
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
            c.drawText(t.name, w / 2, h - 12 * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sel ? 3 * dp : dp);
            p.setColor(sel ? GOLD : 0x40FFF3DC);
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
