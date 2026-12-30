package com.almaateeq.kiboardi;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import com.almaateeq.kiboardi.Layouts.Key;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** لوحة المفاتيح كلها مرسومة في عنصر واحد: الأدوات، والاقتراحات، والتشكيل، والمفاتيح. */
@SuppressLint("ViewConstructor")
final class KeyboardView extends View {
    static final int MODE_KEYS = 0, MODE_EMOJI = 1, MODE_CLIPS = 2, MODE_HAND = 3;
    // الخانة 6 كانت زر الحافظة، وصارت الكتابة اليدوية (والحافظة بالضغط المطوّل على زر اللصق)
    static final int T_MIC = 0, T_UNDO = 1, T_REDO = 2, T_COPY = 3, T_PASTE = 4, T_SELECT = 5,
            T_HAND = 6, T_TASHKEEL = 7, T_SETTINGS = 8, T_FOLD = 9, TOOLS = 10;
    static final int CLIP = -14;

    // الألوان: البصمة الداكنة الدافئة مع الذهبي
    Theme th = Theme.GOLD_NIGHT;

    /** لون النص فوق لون معيّن: داكن على الفاتح، وأبيض على الداكن. */
    private static int onColor(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return (r * 299 + g * 587 + b * 114) / 1000 > 150 ? 0xFF1A120B : 0xFFFFFFFF;
    }

    /** الأيقونة المفعّلة في الشريط: ذهبي يظهر على الشريطين الداكن والأخضر. */
    private int barActive() { return th.id.startsWith("tasweeq") ? 0xFFE7C27A : th.accent; }

    private static int blend(int a, int b) {
        return 0xFF000000 | ((((a >> 16) & 255) + ((b >> 16) & 255)) / 2 << 16)
                | ((((a >> 8) & 255) + ((b >> 8) & 255)) / 2 << 8) | (((a & 255) + (b & 255)) / 2);
    }

    private final KiboardService svc;
    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Typeface bold, medium, riyal;
    // الخط الرابع «فاطمة» يضيفه المستخدم من هاتفه، فلا يكون داخل التطبيق المنشور
    private static final String[] BASE_IDS = {"tajawal", "cairo", "naskh", "markazi"};
    private static final String[] BASE_NAMES = {"تجوال", "القاهرة", "النسخ", "المركزي"};
    private final Typeface[] basePreview = new Typeface[BASE_IDS.length];
    String[] FONT_IDS = BASE_IDS, FONT_NAMES = BASE_NAMES;
    private Typeface[] fontPreview = basePreview;
    String fontId = "tajawal";
    boolean fontMenu;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final PathInterpolator easeOut = new PathInterpolator(0.23f, 1f, 0.32f, 1f);

    // الحالة
    int mode = MODE_KEYS;
    boolean shapes; // صفحة الأشكال (مع symbols)
    boolean arabic = true, symbols, moreSymbols, tall, listening, numericOnly, folded, menuOpen;
    /** الصف فوق الحروف: 0 بلا، 1 الحركات، 2 الهمزات. وصف الأرقام ثابت تحته دائمًا. */
    int extra = 1;
    /** صف الأرقام الثابت: عربية ١٢٣ أو إنجليزية 123، ويقلبها الضغط المطوّل على أي رقم. */
    boolean digitsArabic = true;
    static final String[] MENU = {"الحركات", "الهمزات", "بلا شريط", "خ", "واجهة", "اقرأ"};
    static final int[] MENU_EXTRA = {1, 2, 0, -1, -2, -3}; // -1 الخط، -2 الألوان، -3 قراءة النص بالصوت
    boolean themeMenu, layoutMenu;
    String layoutAr = "main", layoutEn = "qwerty";
    /** ترتيب أزرار الشريط العلوي: الخانة i تعرض الأداة toolOrder[i]. */
    int[] toolOrder = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};
    // نقل حرف أو زر: ضغط 3 ثوانٍ يختاره، و3 ضغطات على مكانه الجديد تبدّلهما
    // ما يُنقل يُعرف بهوية خانته، فيبقى مختارًا بعد تبديل اللغة ويُوضع في اللوحة الأخرى
    private Key moveSrc, tapKey;
    private String moveId, tapId;
    private Caps caps;
    private Key[] digKeys = new Key[0], markKeys = new Key[0];
    private int moveTool = -1, tapTool = -1, tapCount;
    private long tapAt;
    private final float[] toolFromDx = new float[TOOLS];
    private final long[] toolMovedAt = new long[TOOLS];
    static final long MOVE_HOLD = 3000, SLIDE_MS = 280;
    int shift; // 0 بلا، 1 حرف واحد، 2 تثبيت
    String enterLabel; // null يعني سهم السطر الجديد
    String micText = "";
    private final RectF speakRect = new RectF();
    private List<String> suggestions = Collections.emptyList();
    private String status;
    private long statusAt;
    int emojiCat, emojiPage, clipPage;
    float scale = 1f;
    static final float MIN_SCALE = 0.7f, MAX_SCALE = 1.4f;

    private List<List<Key>> rows = new ArrayList<>();
    private final RectF[] toolRects = new RectF[TOOLS];
    private final RectF[] tashRects = new RectF[10];
    private final RectF[] digRects = new RectF[10];
    private int pressedDig = -1;
    // سبورة الكتابة اليدوية: كل خط نقاطه (x، y، الزمن)
    private final RectF boardRect = new RectF();
    RectF boardRect() { return boardRect; }
    final List<List<float[]>> strokes = new ArrayList<>();
    private List<float[]> curStroke;
    private int boardPtr = -1;
    private final Runnable handRun = this::recognizeNow;
    static final long HAND_PAUSE = 750;
    private final RectF dotsRect = new RectF(), layRect = new RectF(), appRect = new RectF();
    /** تطبيقات الزر المقابل للنقاط، وأيقوناتها. */
    private List<String> apps = new ArrayList<>();
    private final java.util.HashMap<String, Bitmap> appIcons = new java.util.HashMap<>();
    private boolean appMenu;
    private final RectF[] suggRects = new RectF[3];
    private final RectF stripRect = new RectF(), keysRect = new RectF();
    private int pressedTool = -1, pressedTash = -1, pressedSugg = -1;
    private float toolbarH, stripH, tashH, digH, rowH, pad, bottomInset;
    private Bitmap bg;
    private float introT = 1f, panelT = 1f;
    private long lastShiftTap;

    private static final class Ptr {
        int region; // 0 مفاتيح، 1 أدوات، 2 اقتراحات، 3 تشكيل
        Key key;
        Key hold; // رقم أو حركة تحت الإصبع
        boolean edge, lang, flipped; // بدأ على عمود طرفي، وصار سحبه الآن تبديلًا للغة
        float edgeW;
        float downX, downY, lastX, rawDownY, startScale;
        boolean resizing;
        boolean longFired, moved;
        String[] alts;
        RectF[] altRects;
        int altSel;
        int repeats;
        Runnable longRun, repeatRun, moveRun;
        float curX, curY;
        // السحب على الحروف: يحرك المؤشر داخل الصف، ويكتب كلمة إن انتقل بين الصفوف
        boolean mic, micWasOn; // لمسة على زر المايك، وهل كان يسجّل قبلها
        int glide, gn;
        long t0;
        float gStart;
        Key first;
        float[] gx = new float[64], gy = new float[64];

        void track(float x, float y) {
            if (gn == gx.length) { gx = java.util.Arrays.copyOf(gx, gn * 2); gy = java.util.Arrays.copyOf(gy, gn * 2); }
            gx[gn] = x; gy[gn++] = y;
        }
    }

    private static final int G_CURSOR = 1, G_WORD = 2;
    /** بعد هذه المدة من تحريك المؤشر لا يتحول السحب إلى كتابة، وإن انحرف الإصبع إلى صف آخر. */
    private static final long GLIDE_LOCK = 700;

    private final SparseArray<Ptr> ptrs = new SparseArray<>();
    private Ptr popupOwner;

    KeyboardView(KiboardService s) {
        super(s);
        svc = s;
        dp = getResources().getDisplayMetrics().density;
        for (int i = 0; i < BASE_IDS.length; i++) basePreview[i] = load(BASE_IDS[i] + "-700", Typeface.DEFAULT_BOLD);
        refreshUserFont();
        bold = fontPreview[0];
        medium = load("tajawal-500", Typeface.DEFAULT);
        riyal = load("riyal", Typeface.DEFAULT);
        for (int i = 0; i < TOOLS; i++) toolRects[i] = new RectF();
        for (int i = 0; i < tashRects.length; i++) tashRects[i] = new RectF();
        for (int i = 0; i < digRects.length; i++) digRects[i] = new RectF();
        for (int i = 0; i < 3; i++) suggRects[i] = new RectF();
        stroke.setStyle(Paint.Style.STROKE);
        icon.setStyle(Paint.Style.STROKE);
        icon.setStrokeCap(Paint.Cap.ROUND);
        icon.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        setHapticFeedbackEnabled(true);
        rebuild();
    }

    // ———————————————————— البناء والقياس ————————————————————

    void rebuild() {
        if (mode == MODE_EMOJI) rows = emojiRows();
        else if (mode == MODE_CLIPS) rows = clipRows();
        else if (mode == MODE_HAND) rows = handRows();
        else if (symbols && shapes && !moreSymbols && !numericOnly) rows = Layouts.shapes(arabic);
        else if (symbols || numericOnly) rows = Layouts.symbols(moreSymbols, arabic);
        else {
            android.content.SharedPreferences sp = Prefs.of(getContext());
            layoutAr = sp.getString("layout_ar", "main");
            layoutEn = sp.getString("layout_en", "qwerty");
            rows = arabic ? Layouts.arabic(layoutAr) : Layouts.english(layoutEn);
            if (!applySavedPlan()) applySavedOrder();
            caps = new Caps(getContext(), layoutAr, layoutEn);
            applyCaps();
        }
        digKeys = markKeys = new Key[0];
        if (showDigits()) digKeys = capRow(arabic ? Caps.DIG_AR : Caps.DIG_EN, 10);
        if (showTashkeel()) markKeys = capRow(extra == 2 ? Caps.HAMZA : Caps.MARK, extra == 2 ? Layouts.HAMZA.length : Layouts.TASHKEEL.length);
        if (showPhrases()) rows.add(0, Phrases.row(getContext()));
        loadToolOrder();
        keepMove();
        requestLayout();
        layoutAll();
        invalidate();
    }

    /** يضع على كل حرف ما نُقل إليه من اللوحة الأخرى أو من الأرقام والحركات. */
    private void applyCaps() {
        String kind = arabic ? Caps.AR : Caps.EN;
        for (List<Key> r : rows) for (int i = 0; i < r.size(); i++) {
            Key k = r.get(i);
            if (!k.slot || !k.isLetter()) continue;
            k.home = kind + k.label;
            if (!caps.moved(k.home)) continue;
            Key n = caps.key(k.home);
            n.w = k.w;
            r.set(i, n);
        }
    }

    private Key[] capRow(String kind, int n) {
        Key[] out = new Key[n];
        for (int i = 0; i < n; i++) out[i] = caps.key(kind + i);
        return out;
    }

    /** بعد إعادة البناء (تبديل اللغة أو الصف) يبقى المختار للنقل مختارًا، إلا المسح والإدخال فهما للوحتهما. */
    private void keepMove() {
        moveSrc = null; tapKey = null; tapId = null;
        if (moveId == null) return;
        if (mode != MODE_KEYS || symbols || numericOnly || moveId.startsWith("x:") || !caps.known(moveId)) { moveId = null; return; }
        for (List<Key> r : rows) for (Key k : r) if (moveId.equals(k.home)) moveSrc = k;
        if (moveSrc != null && findHost() == null) addHost();
    }

    private boolean moving() { return moveId != null; }

    void dropMove() { moveId = null; moveSrc = null; tapKey = null; tapId = null; }

    private boolean showTashkeel() {
        return (extra == 1 || extra == 2) && mode == MODE_KEYS && !symbols && !numericOnly && arabic;
    }

    /** صف الأرقام ثابت فوق الحروف في العربية والإنجليزية. */
    private boolean showDigits() {
        return mode == MODE_KEYS && !symbols && !numericOnly;
    }

    /** صف العبارات فوق صفحتي الأشكال، في مكان صف الأرقام وبارتفاعه. */
    private boolean showPhrases() { return mode == MODE_KEYS && symbols && !numericOnly; }


    private float totalHeight() {
        toolbarH = 44 * dp;
        stripH = 30 * dp;
        tashH = 36 * dp;
        digH = 34 * dp;
        rowH = (tall ? 60 : 53) * dp * scale;
        pad = 6 * dp;
        if (folded) return toolbarH + bottomInset;
        return toolbarH + stripH + (showTashkeel() ? tashH : 0) + (showDigits() || showPhrases() ? digH : 0) + 4 * rowH + pad + bottomInset;
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        float b;
        // شريط أندرويد أسفل اللوحة (الكرة الأرضية وسهم الإخفاء) يُترك له مكانه حتى لا يغطي المفاتيح
        if (Build.VERSION.SDK_INT >= 30)
            // نصف ارتفاع الشريط يكفي لإبعاد المفاتيح عن الكرة الأرضية وسهم الإخفاء دون رفعها كثيرًا
            // اللوحة تنزل إلى أسفل الشاشة، فيقع زر تبديل اللوحة تحت كرة أندرويد تمامًا
            b = 0;
        else b = in.getSystemWindowInsetBottom();
        if (b != bottomInset) { bottomInset = b; requestLayout(); }
        return in;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), (int) totalHeight());
    }

    @Override
    protected void onSizeChanged(int w, int hh, int ow, int oh) {
        bg = null;
        layoutAll();
    }

    /** منتصفا أول زرين من اليمين في الصف الذي تحت شريط الكلمات مباشرة. */
    private float[] topCenters(float W) {
        if (!showTashkeel() && (showDigits() || showPhrases())) {
            float right = W - 2 * dp, avail = right - IN_L;
            float a = 1f, b = 1f, sum = 10f;
            if (showPhrases() && rows.get(0).get(0).code == Layouts.PHRASE) {
                List<Key> r = rows.get(0);
                sum = 0;
                for (Key k : r) sum += k.w;
                a = r.get(r.size() - 1).w;
                b = r.get(r.size() - 2).w;
            }
            float u = avail / sum;
            return new float[]{right - a * u / 2, right - a * u - b * u / 2};
        }
        float cw = (W - IN_L) / (markKeys.length > 0 ? markKeys.length : Layouts.TASHKEEL.length);
        return new float[]{W - cw / 2, W - 1.5f * cw};
    }

    /** المسافة من الحافة اليسرى: 2dp كما كانت، و3.5dp إزاحة إلى الداخل. */
    private float IN_L = 0;

    private void layoutAll() {
        float W = getWidth();
        IN_L = 5.5f * dp;
        if (W <= 0) return;
        totalHeight();
        float y = 0;
        float tw = W / TOOLS;
        for (int i = 0; i < TOOLS; i++) toolRects[i].set(i * tw, y, (i + 1) * tw, y + toolbarH);
        y += toolbarH;
        stripRect.set(0, y, W, y + stripH);
        // كل نقاط ثلاث فوق منتصف الزر الذي تحتها: الملونة فوق الأول من اليمين، ونقاط القائمة فوق الثاني
        float[] cxs = topCenters(W);
        float hw = Math.min(13 * dp, (cxs[0] - cxs[1]) / 2f - dp);
        layRect.set(cxs[0] - hw, y, cxs[0] + hw, y + stripH);
        dotsRect.set(cxs[1] - hw, y, cxs[1] + hw, y + stripH);
        // زر التطبيقات في الجهة المقابلة للنقاط الثلاث
        appRect.set(IN_L, y, IN_L + 34 * dp, y + stripH);
        float right = dotsRect.left, l0 = appRect.right, sw = (right - l0) / 3f;
        // الاقتراح الأول في الوسط، والثاني يمينه، والثالث يساره
        suggRects[0].set(l0 + sw, y, l0 + 2 * sw, y + stripH);
        suggRects[1].set(l0 + 2 * sw, y, right, y + stripH);
        suggRects[2].set(l0, y, l0 + sw, y + stripH);
        y += stripH;
        if (showTashkeel()) {
            int n = markKeys.length;
            float cw = (W - IN_L) / n;
            for (int i = 0; i < n; i++) {
                // من اليمين إلى اليسار كترتيب الحركات المعتاد
                float x1 = W - (i + 1) * cw;
                tashRects[i].set(x1, y, x1 + cw, y + tashH);
                markKeys[i].r.set(tashRects[i]);
            }
            y += tashH;
        }
        if (showDigits()) {
            // صف الأرقام الثابت، من اليمين كما كان صف الأرقام في القائمة
            float cw = (W - IN_L - 2 * dp) / 10f;
            for (int i = 0; i < 10; i++) {
                // العربية من اليمين ١٢٣، والإنجليزية من اليسار 123
                float x1 = digitsArabic ? W - 2 * dp - (i + 1) * cw : IN_L + i * cw;
                digRects[i].set(x1, y, x1 + cw, y + digH);
                digKeys[i].r.set(digRects[i]);
            }
            y += digH;
        }
        keysRect.set(0, y, W, y + 4 * rowH + (showPhrases() ? digH : 0) + pad);
        // السبورة تملأ مكان صفوف الحروف الثلاثة في وسط اللوحة
        boardRect.set(IN_L + 4 * dp, y + pad * 0.5f + 3 * dp, W - 6 * dp, y + pad * 0.5f + 3 * rowH - 2 * dp);
        float maxU = 0;
        for (List<Key> r : rows) {
            float u = 0;
            for (Key k : r) u += k.w;
            if (r.get(0).code == Layouts.PHRASE) continue; // صف العبارات يملأ العرض وحده
            maxU = Math.max(maxU, u);
        }
        // الأزرار اليسرى تنزاح إلى الداخل قليلًا (نحو نصف ملّي) عن حافة الهاتف
        float avail = W - IN_L - 2 * dp;
        float unit = avail / Math.max(1, maxU);
        float gx = 1.5f * dp, gy = 4.5f * dp; // فراغ أضيق بين المفاتيح فتعرض
        float ry = y + pad * 0.5f;
        // صفوف الحروف العربية تملأ عرض الشاشة كله، وبقية الصفوف كما هي
        boolean fill = mode == MODE_KEYS && !numericOnly && (arabic || symbols);
        int ri = 0;
        for (List<Key> r : rows) {
            float u = 0;
            for (Key k : r) u += k.w;
            boolean last = ++ri == rows.size() && mode == MODE_KEYS && !symbols && !numericOnly;
            boolean phrases = r.get(0).code == Layouts.PHRASE;
            // بطاقات الحافظة اثنتان في الصف تملآن العرض ليُقرأ نصهما
            boolean letterRow = fill || last || phrases || mode == MODE_CLIPS;
            float rh = phrases ? digH : rowH, vg = phrases ? 2.5f * dp : gy;
            float rowUnit = letterRow ? avail / u : unit;
            float x = letterRow ? IN_L : IN_L + (maxU - u) * unit / 2f;
            for (Key k : r) {
                k.r.set(x + gx, ry + vg, x + k.w * rowUnit - gx, ry + rh - vg);
                x += k.w * rowUnit;
            }
            ry += rh;
        }
    }

    // ———————————————————— الألواح الخاصة ————————————————————

    private List<List<Key>> emojiRows() {
        String[] all = Layouts.EMOJIS[emojiCat];
        int per = 24, pages = (all.length + per - 1) / per;
        if (emojiPage >= pages) emojiPage = 0;
        List<List<Key>> out = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            List<Key> row = new ArrayList<>();
            for (int c = 0; c < 8; c++) {
                int i = emojiPage * per + r * 8 + c;
                row.add(i < all.length ? new Key(all[i], all[i], 0, 1f) : new Key("", null, 1, 1f));
            }
            out.add(row);
        }
        List<Key> nav = new ArrayList<>();
        nav.add(Layouts.f(arabic ? "أبج" : "ABC", Layouts.ABC, 1.5f));
        nav.add(Layouts.f(Layouts.FACE, Layouts.EMOJI, 1f));
        for (int i = 0; i < Layouts.EMOJI_CATS.length; i++) {
            Key c = Layouts.f(Layouts.EMOJI_CATS[i], Layouts.CAT, 1f);
            c.arg = i;
            nav.add(c);
        }
        nav.add(Layouts.f("‹", Layouts.PREV, 1f));
        nav.add(Layouts.f("›", Layouts.NEXT, 1f));
        nav.add(Layouts.f("", Layouts.DEL, 1.5f));
        out.add(nav);
        return out;
    }

    private List<List<Key>> clipRows() {
        List<String> clips = svc.clips().all();
        int per = 6, pages = Math.max(1, (clips.size() + per - 1) / per);
        if (clipPage >= pages) clipPage = 0;
        List<List<Key>> out = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            List<Key> row = new ArrayList<>();
            for (int c = 0; c < 2; c++) {
                int i = clipPage * per + r * 2 + c;
                if (i < clips.size()) {
                    Key k = new Key(clips.get(i), clips.get(i), CLIP, 1f);
                    k.arg = i;
                    row.add(k);
                } else row.add(new Key("", null, 1, 1f));
            }
            out.add(row);
        }
        List<Key> nav = new ArrayList<>();
        nav.add(Layouts.f(arabic ? "أبج" : "ABC", Layouts.ABC, 1.5f));
        nav.add(Layouts.f(Layouts.FACE, Layouts.EMOJI, 1f));
        nav.add(Layouts.f("‹", Layouts.PREV, 1f));
        nav.add(Layouts.f((clipPage + 1) + " / " + pages, 1, 1.5f));
        nav.add(Layouts.f("›", Layouts.NEXT, 1f));
        nav.add(Layouts.f(I18n.t("مسح الكل", "Clear all"), Layouts.CLEAR, 2f));
        nav.add(Layouts.f("", Layouts.DEL, 1.5f));
        out.add(nav);
        return out;
    }

    /** لوحة الكتابة اليدوية: السبورة مكان الحروف، وتحتها صف المسافة والحذف والإدخال. */
    private List<List<Key>> handRows() {
        List<List<Key>> out = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            List<Key> row = new ArrayList<>();
            row.add(new Key("", null, 1, 1f)); // خانة فارغة: السبورة مرسومة فوقها
            out.add(row);
        }
        List<Key> nav = new ArrayList<>();
        nav.add(Layouts.f(arabic ? "أبج" : "ABC", Layouts.ABC, 1.25f));
        nav.add(Layouts.f(Layouts.FACE, Layouts.EMOJI, 1.25f));
        nav.add(Layouts.f("", Layouts.SPACE, 4.25f));
        nav.add(Layouts.f("", Layouts.DEL, 1.25f));
        nav.add(Layouts.f("", Layouts.ENTER, 2f));
        out.add(nav);
        return out;
    }

    // ———————————————————— الكتابة اليدوية ————————————————————

    boolean hasInk() { return !strokes.isEmpty() || curStroke != null; }

    void clearInk() {
        h.removeCallbacks(handRun);
        strokes.clear();
        curStroke = null;
        boardPtr = -1;
        invalidate();
    }

    private void recognizeNow() {
        if (strokes.isEmpty() || curStroke != null) return;
        List<List<float[]>> copy = new ArrayList<>(strokes);
        strokes.clear();
        invalidate();
        svc.recognizeInk(copy, boardRect.width(), boardRect.height());
    }

    void closeMenu() { menuOpen = fontMenu = themeMenu = layoutMenu = appMenu = false; }

    void openMode(int m) {
        mode = m;
        panelT = 0f;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f).setDuration(220);
        a.setInterpolator(easeOut);
        a.addUpdateListener(v -> { panelT = (float) v.getAnimatedValue(); invalidate(); });
        a.start();
        rebuild();
    }

    // ———————————————————— ما يغيّره الخادم ————————————————————

    /** الخطوط الثابتة، ثم ما أضافه المستخدم من هاتفه (فاطمة، قمرة…). */
    void refreshUserFont() {
        List<String> ids = new ArrayList<>(java.util.Arrays.asList(BASE_IDS));
        List<String> names = new ArrayList<>(java.util.Arrays.asList(BASE_NAMES));
        List<Typeface> tfs = new ArrayList<>(java.util.Arrays.asList(basePreview));
        for (String[] f : UserFonts.list(svc)) {
            try {
                Typeface t = Typeface.createFromFile(new java.io.File(UserFonts.dir(svc), f[0]));
                if (t == null) continue;
                ids.add("u:" + f[0]);
                names.add(f[1]);
                tfs.add(t);
            } catch (Exception ignored) {
            }
        }
        FONT_IDS = ids.toArray(new String[0]);
        FONT_NAMES = names.toArray(new String[0]);
        fontPreview = tfs.toArray(new Typeface[0]);
    }

    private Typeface load(String name, Typeface fallback) {
        try { return Typeface.createFromAsset(svc.getAssets(), "fonts/" + name + ".ttf"); }
        catch (Exception e) { return fallback; }
    }

    /** خط الحروف: تجوال أو القاهرة أو النسخ. */
    void setFont(String id) {
        int i = java.util.Arrays.asList(FONT_IDS).indexOf(id);
        if (i < 0) { i = 0; id = FONT_IDS[0]; }
        fontId = id;
        bold = fontPreview[i];
        medium = id.startsWith("u:") ? fontPreview[i] : load(id + "-500", Typeface.DEFAULT);
        invalidate();
    }

    private int chipCount() {
        if (appMenu) return apps.size() + 1; // التطبيقات ثم ✎
        if (layoutMenu) return (arabic ? Layouts.AR_IDS : Layouts.EN_IDS).length;
        return themeMenu ? Theme.ALL.length : fontMenu ? FONT_IDS.length : MENU.length;
    }

    /** خانات القائمة تبدأ من اليمين بجوار النقاط الثلاث. */
    private RectF chip(int i, int n) {
        float right = dotsRect.left, mw = (right - appRect.right) / n, x1 = right - (i + 1) * mw;
        return new RectF(x1, stripRect.top, x1 + mw, stripRect.bottom);
    }

    private int chipAt(float x, float y) {
        int n = chipCount();
        for (int i = 0; i < n; i++) if (chip(i, n).contains(x, y)) return i;
        return -1;
    }

    /** يقرأ تطبيقات الزر وأيقوناتها من جديد عند فتح اللوحة. */
    void refreshApps() {
        apps = Apps.list(getContext());
        appMenu = false;
        appIcons.keySet().retainAll(apps);
        for (String p : apps) if (!appIcons.containsKey(p)) {
            Bitmap b = Apps.icon(getContext(), p, Math.round(25 * dp));
            if (b != null) appIcons.put(p, b);
        }
        invalidate();
    }

    /** أيقونة التطبيق، أو أول حرف من اسمه إن تعذّرت. */
    private void drawApp(Canvas c, String pkg, float cx, float cy) {
        Bitmap b = appIcons.get(pkg);
        float h = 12.5f * dp;
        if (b != null) { c.drawBitmap(b, cx - h, cy - h, null); return; }
        fill.setColor(th.accent);
        c.drawRoundRect(cx - h, cy - h, cx + h, cy + h, 7 * dp, 7 * dp, fill);
        text.setTypeface(bold);
        text.setTextSize(14 * dp);
        text.setColor(onColor(th.accent));
        c.drawText(Apps.label(getContext(), pkg).substring(0, 1).toUpperCase(), cx, baseline(cy), text);
    }

    private void drawAppButton(Canvas c) {
        boolean on = menuOpen && appMenu;
        float cx = appRect.centerX(), cy = appRect.centerY();
        if (on || pressedSugg == -5) {
            fill.setColor(Theme.a(th.accent, on ? 0x45 : 0x66));
            c.drawRoundRect(appRect.left + dp, appRect.top + dp, appRect.right - dp, appRect.bottom - dp, 8 * dp, 8 * dp, fill);
        }
        if (!apps.isEmpty()) { drawApp(c, apps.get(0), cx, cy); return; }
        // لم يُختر تطبيق بعد: أربعة مربعات آخرها علامة إضافة
        stroke.setColor(th.accent);
        stroke.setStrokeWidth(1.7f * dp);
        float g = 5.5f * dp, q = 3.6f * dp;
        for (int i = 0; i < 3; i++) {
            float x = cx + (i % 2 == 0 ? -g : g), y = cy + (i < 2 ? -g : g);
            c.drawRoundRect(x - q, y - q, x + q, y + q, 1.6f * dp, 1.6f * dp, stroke);
        }
        c.drawLine(cx + g - q, cy + g, cx + g + q, cy + g, stroke);
        c.drawLine(cx + g, cy + g - q, cx + g, cy + g + q, stroke);
    }

    void setTheme(Theme t) {
        if (t == th) return;
        th = t;
        bg = null;
        invalidate();
    }

    void toggleFold() {
        folded = !folded;
        resetTouches();
        requestLayout();
        invalidate();
    }

    void setSuggestions(List<String> s) { suggestions = s; invalidate(); }

    void flash(String msg) {
        status = msg;
        statusAt = SystemClock.uptimeMillis();
        invalidate();
        h.postDelayed(this::invalidate, 1700);
    }

    void setListening(boolean on, String partial) {
        listening = on;
        micText = partial == null ? "" : partial;
        invalidate();
    }

    void playIntro() {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f).setDuration(900);
        a.setInterpolator(easeOut);
        a.addUpdateListener(v -> { introT = (float) v.getAnimatedValue(); invalidate(); });
        a.start();
    }

    // ———————————————————— الرسم ————————————————————

    private void ensureBg() {
        if (bg != null || getWidth() <= 0 || getHeight() <= 0) return;
        bg = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bg);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, getHeight(),
                new int[]{th.bg1, th.bg2, th.bg3}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, getWidth(), getHeight(), p);
        // نقش هندسي خافت: نجمة ثمانية من مربعين متقاطعين
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        p.setColor(th.pattern);
        float cell = 56 * dp, s = cell * 0.3f;
        for (float y = cell / 2; y < getHeight() + cell; y += cell) {
            for (float x = cell / 2; x < getWidth() + cell; x += cell) {
                c.drawRect(x - s, y - s, x + s, y + s, p);
                c.save();
                c.rotate(45, x, y);
                c.drawRect(x - s, y - s, x + s, y + s, p);
                c.restore();
                c.drawCircle(x, y, s * 0.35f, p);
            }
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        ensureBg();
        if (bg != null) c.drawBitmap(bg, 0, 0, null);
        long now = SystemClock.uptimeMillis();
        boolean animating = false;

        drawToolbar(c);
        if (folded) { if (introT < 1f) postInvalidateOnAnimation(); return; }
        drawStrip(c, now);
        if (listening) animating = true;
        if (showTashkeel()) drawTashkeel(c);
        if (showDigits()) drawDigits(c);

        float scale = 0.95f + 0.05f * panelT;
        int save = c.save();
        if (mode != MODE_KEYS && panelT < 1f) {
            c.scale(scale, scale, keysRect.centerX(), keysRect.top);
        }
        for (List<Key> r : rows) for (Key k : r) {
            int sv = c.save();
            float tm = (now - k.movedAt) / (float) SLIDE_MS;
            if (tm < 1f) {
                float e = 1f - easeOut.getInterpolation(tm);
                c.translate(k.fromDx * e, k.fromDy * e);
                animating = true;
            }
            if (k == moveSrc) {
                // الحرف المختار للنقل: يخفت لونه وينبض
                float ph = (float) (0.5 + 0.5 * Math.sin(now / 160.0));
                c.saveLayerAlpha(k.r.left - 4 * dp, k.r.top - 4 * dp, k.r.right + 4 * dp, k.r.bottom + 6 * dp, (int) (70 + 70 * ph));
                animating = true;
            }
            animating |= drawKey(c, k, now);
            c.restoreToCount(sv);
        }
        if (mode == MODE_HAND) drawBoard(c);
        if (mode == MODE_CLIPS && svc.clips().all().isEmpty()) {
            text.setTypeface(medium);
            text.setTextSize(16 * dp);
            text.setColor(th.textDim);
            c.drawText(I18n.t("انسخ نصًا وسيظهر هنا لتلصقه متى شئت", "Copy some text and it will appear here, ready to paste"), keysRect.centerX(), keysRect.top + rowH * 1.6f, text);
        }
        c.restoreToCount(save);

        // فقاعة الحرف المضغوط
        if (ptrs.size() == 1) {
            Ptr p = ptrs.valueAt(0);
            if (p.region == 0 && !p.lang && p.glide == 0 && p.key != null && p.alts == null && p.key.isLetter() && !p.key.split && mode == MODE_KEYS) drawPreview(c, p.key);
        }
        if (popupOwner != null && popupOwner.alts != null) drawAlts(c, popupOwner);
        drawTrail(c);
        for (int i = 0; i < ptrs.size(); i++) if (ptrs.valueAt(i).lang) drawLangHint(c, ptrs.valueAt(i));
        drawCoach(c);

        // خط الليزر الذهبي عند فتح اللوحة
        if (introT < 1f) {
            float W = getWidth();
            float x = W * (1f - introT);
            Paint l = new Paint(Paint.ANTI_ALIAS_FLAG);
            l.setShader(new LinearGradient(x - W * 0.35f, 0, x + 40 * dp, 0,
                    new int[]{Theme.a(th.accent, 0), th.accent, th.dark ? 0xFFFFF3DC : th.accent}, new float[]{0f, 0.85f, 1f}, Shader.TileMode.CLAMP));
            l.setStrokeWidth(2.5f * dp);
            c.drawLine(Math.max(0, x - W * 0.35f), dp, Math.min(W, x + 40 * dp), dp, l);
            l.setShader(null);
            l.setColor(Theme.a(th.accent, (int) (120 * (1 - introT))));
            c.drawCircle(x + 40 * dp, dp * 1.5f, 5 * dp, l);
        }
        if (animating) postInvalidateOnAnimation();
    }

    /** أثر الإصبع المضيء أثناء الكتابة بالسحب المتصل. */
    private void drawTrail(Canvas c) {
        for (int i = 0; i < ptrs.size(); i++) {
            Ptr p = ptrs.valueAt(i);
            if (p.glide != G_WORD || p.gn < 2) continue;
            Path t = new Path();
            int from = Math.max(0, p.gn - 60);
            t.moveTo(p.gx[from], p.gy[from]);
            for (int j = from + 1; j < p.gn; j++) t.lineTo(p.gx[j], p.gy[j]);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(Theme.a(th.accent, 0x44));
            stroke.setStrokeWidth(13 * dp);
            c.drawPath(t, stroke);
            stroke.setColor(Theme.a(th.accent, 0xE0));
            stroke.setStrokeWidth(4 * dp);
            c.drawPath(t, stroke);
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }
    }

    // ———————————————————— تعريف بمكان تبديل اللغة ————————————————————

    private long coachAt;
    private static final long COACH = 3200;

    /** في أول 3 مرات بعد التحديث: سهم على الجانبين يبيّن أن تبديل اللغة صار بالسحب هناك. */
    void coach() {
        android.content.SharedPreferences sp = Prefs.of(getContext());
        int n = sp.getInt("coach_swipe", 0);
        if (n >= 3 || numericOnly) { coachAt = 0; return; }
        sp.edit().putInt("coach_swipe", n + 1).apply();
        coachAt = SystemClock.uptimeMillis();
        invalidate();
    }

    private void coachDone() { Prefs.of(getContext()).edit().putInt("coach_swipe", 3).apply(); coachAt = 0; }

    private void drawCoach(Canvas c) {
        if (coachAt == 0) return;
        long t = SystemClock.uptimeMillis() - coachAt;
        if (t > COACH || mode != MODE_KEYS || symbols || moving()) { coachAt = 0; return; }
        float f = (t % 1000) / 1000f, top = keysRect.top - rowH * 0.25f, bot = keysRect.top + rowH * 1.6f;
        float y = bot + (top - bot) * Math.min(1, f * 1.3f), a = 9 * dp;
        for (float x : new float[]{getWidth() * 0.05f, getWidth() * 0.95f}) {
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(Theme.a(th.accent, 0xE0));
            stroke.setStrokeWidth(4 * dp);
            c.drawLine(x, bot, x, y, stroke);
            c.drawLine(x, y, x - a, y + a, stroke);
            c.drawLine(x, y, x + a, y + a, stroke);
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }
        pill(c, I18n.t("اسحب من هنا لتبديل اللغة", "Swipe here to switch language"), getWidth() / 2f, keysRect.top + rowH, 17);
        postInvalidateOnAnimation();
    }

    private void pill(Canvas c, String s, float cx, float cy, float size) {
        text.setTypeface(bold);
        text.setTextSize(size * dp);
        float w = text.measureText(s) + 30 * dp, hh = 42 * dp;
        fill.setColor(th.popup);
        c.drawRoundRect(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2, hh / 2, hh / 2, fill);
        stroke.setStrokeWidth(1.6f * dp);
        stroke.setColor(th.accent);
        c.drawRoundRect(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2, hh / 2, hh / 2, stroke);
        text.setColor(th.text);
        c.drawText(s, cx, baseline(cy), text);
    }

    private static String langName(boolean ar) { return ar ? "العربية" : "English"; }

    /** أثناء السحب على العمود الطرفي: سهم مع الإصبع، واسم اللغة التي ينقلك إليها رفعه. */
    private void drawLangHint(Canvas c, Ptr p) {
        float d = p.curY > p.downY ? 1 : -1;
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(Theme.a(th.accent, 0xE0));
        stroke.setStrokeWidth(4 * dp);
        float a = 9 * dp;
        c.drawLine(p.downX, p.downY, p.curX, p.curY, stroke);
        c.drawLine(p.curX, p.curY, p.curX - a, p.curY - d * a, stroke);
        c.drawLine(p.curX, p.curY, p.curX + a, p.curY - d * a, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        text.setTypeface(bold);
        text.setTextSize(18 * dp);
        String s = langName(!arabic);
        float w = text.measureText(s) + 30 * dp, hh = 42 * dp;
        float cx = p.downX < getWidth() / 2f ? p.downX + 34 * dp + w / 2 : p.downX - 34 * dp - w / 2;
        float cy = Math.max(hh / 2 + 2 * dp, Math.min(getHeight() - hh / 2 - 2 * dp, (p.downY + p.curY) / 2));
        fill.setColor(th.popup);
        c.drawRoundRect(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2, hh / 2, hh / 2, fill);
        stroke.setStrokeWidth(1.6f * dp);
        stroke.setColor(th.accent);
        c.drawRoundRect(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2, hh / 2, hh / 2, stroke);
        text.setColor(th.text);
        c.drawText(s, cx, baseline(cy), text);
    }

    /** سهمان متعاكسان إلى أعلى وأسفل: علامة تبديل اللغة. */
    private void drawUpDown(Canvas c, float cx, float cy, float h, float w, int col) {
        icon.setColor(col);
        icon.setStyle(Paint.Style.STROKE);
        icon.setPathEffect(null);
        icon.setStrokeWidth(w);
        float g = h * 0.24f, a = h * 0.24f, t = cy - h / 2, b = cy + h / 2;
        c.drawLine(cx - g, b, cx - g, t, icon);
        c.drawLine(cx - g, t, cx - g - a, t + a, icon);
        c.drawLine(cx - g, t, cx - g + a, t + a, icon);
        c.drawLine(cx + g, t, cx + g, b, icon);
        c.drawLine(cx + g, b, cx + g - a, b - a, icon);
        c.drawLine(cx + g, b, cx + g + a, b - a, icon);
    }

    /** خانة المختار للنقل تنبض، والمكان الذي يُضغط عليه يُضاء. */
    private int moveGlow(Key k, long now, int normal) {
        if (moving() && moveId.equals(k.home)) return Theme.a(th.accent, (int) (60 + 120 * (0.5 + 0.5 * Math.sin(now / 160.0))));
        if (moving() && k.home.equals(tapId)) return Theme.a(th.accent, 0x70);
        return normal;
    }

    /** ما على رقم أو حركة أو حرف منقول إلى صفهما. */
    private void drawCap(Canvas c, String s, RectF k, float size, int col) {
        if (isMark(s)) { drawMark(c, s, k); return; }
        text.setTypeface(bold);
        fitText(s, size * ts(), k.width() - 3 * dp);
        text.setColor(col);
        c.drawText(s, k.centerX(), baseline(k.centerY()), text);
    }

    private static boolean isMark(String s) { return s.length() == 1 && s.charAt(0) >= '\u064B' && s.charAt(0) <= '\u0655'; }

    private void drawToolbar(Canvas c) {
        fill.setShader(new LinearGradient(0, 0, 0, toolbarH, th.bar1, th.bar2, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, getWidth(), toolbarH, fill);
        fill.setShader(null);
        fill.setColor(Theme.a(th.accent, 0x40));
        c.drawRect(0, toolbarH - dp, getWidth(), toolbarH, fill);
        long now = SystemClock.uptimeMillis();
        boolean anim = false;
        for (int s = 0; s < TOOLS; s++) {
            int i = toolOrder[s];
            RectF r0 = toolRects[s];
            float off = 0;
            float tm = (now - toolMovedAt[i]) / (float) SLIDE_MS;
            if (tm < 1f) { off = toolFromDx[i] * (1f - easeOut.getInterpolation(tm)); anim = true; }
            RectF r = new RectF(r0.left + off, r0.top, r0.right + off, r0.bottom);
            boolean active = (i == T_TASHKEEL && extra == 1 && arabic) || (i == T_MIC && listening)
                    || (i == T_HAND && mode == MODE_HAND) || (i == T_PASTE && mode == MODE_CLIPS);
            if (i == moveTool) {
                // الزر المختار للنقل: حلقة نابضة ولون خافت
                float ph = (float) (0.5 + 0.5 * Math.sin(now / 160.0));
                stroke.setStrokeWidth(2 * dp);
                stroke.setColor(Theme.a(th.accent, (int) (120 + 120 * ph)));
                c.drawCircle(r.centerX(), r.centerY(), Math.min(r.width(), r.height()) * 0.44f, stroke);
                anim = true;
            } else if (i == pressedTool || active || (moveTool >= 0 && i == tapTool)) {
                fill.setColor(Theme.a(th.barIcon, i == pressedTool || i == tapTool ? 0x40 : 0x22));
                c.drawCircle(r.centerX(), r.centerY(), Math.min(r.width(), r.height()) * 0.42f, fill);
            }
            if (i == T_MIC && CloudVoice.available()) {
                // نسخة VIP: هالة ذهبية متوهجة حول المايك أثناء الاستماع، ونجمة ذهبية صغيرة دائمًا
                float rad = Math.min(r.width(), r.height()) * 0.42f;
                if (listening) {
                    float ph = (float) (0.5 + 0.5 * Math.sin(now / 220.0));
                    fill.setColor(Theme.a(0xFFF2B632, (int) (40 + 60 * ph)));
                    c.drawCircle(r.centerX(), r.centerY(), rad * (1.05f + 0.25f * ph), fill);
                    stroke.setStrokeWidth(1.6f * dp);
                    stroke.setColor(Theme.a(0xFFFFD36E, (int) (140 + 110 * ph)));
                    c.drawCircle(r.centerX(), r.centerY(), rad * (0.95f + 0.12f * ph), stroke);
                    anim = true;
                }
                fill.setColor(0xFFF2B632);
                c.drawCircle(r.centerX() + rad * 0.72f, r.centerY() - rad * 0.72f, 3.2f * dp, fill);
            }
            int col = i == T_MIC && CloudVoice.available() ? 0xFFF2B632 : (i == T_MIC || active ? barActive() : th.barIcon);
            if (i == moveTool) col = Theme.a(col, 0x70);
            drawToolIcon(c, i, r.centerX(), r.centerY(), 22 * dp, col);
        }
        if (anim) postInvalidateOnAnimation();
    }

    private void drawStrip(Canvas c, long now) {
        float y = stripRect.centerY();
        if (listening) {
            float t = (now % 1200) / 1200f;
            float pulse = (float) (0.5 + 0.5 * Math.sin(t * Math.PI * 2));
            float cx = getWidth() - 26 * dp;
            fill.setColor(Theme.a(th.accent, (int) (90 * (1 - t))));
            c.drawCircle(cx, y, 7 * dp + 12 * dp * t, fill);
            fill.setColor(th.accent);
            c.drawCircle(cx, y, (5 + 2 * pulse) * dp, fill);
            text.setTypeface(medium);
            text.setTextSize(15 * dp);
            text.setColor(th.text);
            String s = micText.isEmpty() ? I18n.t("تكلّم الآن… المس هنا للإيقاف", "Speak now… tap here to stop") : micText;
            if (holdMic) s = s.replace(I18n.t("المس هنا للإيقاف", "tap here to stop"), I18n.t("ارفع إصبعك للإيقاف", "lift your finger to stop"));
            s = TextUtils.ellipsize(s, text, getWidth() - 70 * dp, TextUtils.TruncateAt.START).toString();
            c.drawText(s, getWidth() / 2f, baseline(y), text);
            return;
        }
        drawDots(c);
        drawLayDots(c);
        drawAppButton(c);
        if (svc.isSpeaking() && !menuOpen && (status == null || now - statusAt >= 1600)) {
            // زر «اقرأ» ظاهر أثناء القراءة: المس مرتين للإيقاف
            float ph = (float) (0.5 + 0.5 * Math.sin(now / 200.0));
            float w = Math.min(getWidth() - 120 * dp, 250 * dp), h = stripRect.height() * 0.74f;
            speakRect.set(getWidth() / 2f - w / 2, y - h / 2, getWidth() / 2f + w / 2, y + h / 2);
            fill.setColor(Theme.a(th.accent, (int) (40 + 40 * ph)));
            c.drawRoundRect(speakRect, h / 2, h / 2, fill);
            stroke.setStrokeWidth(1.4f * dp);
            stroke.setColor(th.accent);
            c.drawRoundRect(speakRect, h / 2, h / 2, stroke);
            text.setTypeface(bold);
            text.setTextSize(14 * dp);
            text.setColor(th.text);
            c.drawText(I18n.t("🔊 اقرأ · المس مرتين للإيقاف", "🔊 Read · tap twice to stop"), speakRect.centerX(), baseline(y), text);
            postInvalidateOnAnimation();
            return;
        }
        speakRect.setEmpty();
        if (moving() && !menuOpen && (status == null || now - statusAt >= 1600)) {
            String tip = I18n.t("المس المكان الجديد 3 مرات، وبدّل اللغة إن شئت · المس هنا للإلغاء", "Tap the new place 3 times; you can switch language · tap here to cancel");
            text.setTypeface(bold);
            text.setColor(th.accent);
            fitText(tip, 14, dotsRect.left - appRect.right - 12 * dp);
            c.drawText(tip, (appRect.right + dotsRect.left) / 2f, baseline(y), text);
            return;
        }
        if (status != null && now - statusAt < 1600) {
            text.setTypeface(bold);
            text.setTextSize(15 * dp);
            text.setColor(th.accent);
            fitText(status, 15, dotsRect.left - appRect.right - 12 * dp);
            c.drawText(status, (appRect.right + dotsRect.left) / 2f, baseline(y), text);
            return;
        }
        if (mode == MODE_HAND && suggestions.isEmpty()) {
            text.setTypeface(medium);
            text.setTextSize(14 * dp);
            text.setColor(th.textDim);
            String tip = arabic ? I18n.t("اكتب بإصبعك، وتتحول كتابتك إلى نص", "Write with your finger and it turns into text") : "Write with your finger on the board";
            fitText(tip, 14, dotsRect.left - appRect.right - 12 * dp);
            c.drawText(tip, (appRect.right + dotsRect.left) / 2f, baseline(y), text);
            return;
        }
        if (mode == MODE_EMOJI || mode == MODE_CLIPS) {
            text.setTypeface(medium);
            text.setTextSize(14 * dp);
            text.setColor(th.textDim);
            String tip = mode == MODE_CLIPS ? I18n.t("المس النص للصقه، والدبوس لتثبيته، ومطوّلًا لحذفه", "Tap text to paste it, the pin to keep it, or hold to delete it") : I18n.t("الوجوه والرموز", "Emoji and symbols");
            fitText(tip, 14, dotsRect.left - appRect.right - 12 * dp);
            c.drawText(tip, (appRect.right + dotsRect.left) / 2f, baseline(y), text);
            return;
        }
        if (menuOpen && themeMenu) {
            // كل خانة تُرسم بألوان شكلها، فيرى المستخدم الشكل قبل اختياره
            for (int i = 0; i < Theme.ALL.length; i++) {
                Theme t = Theme.ALL[i];
                RectF r = chip(i, Theme.ALL.length);
                RectF k = new RectF(r.left + 3 * dp, r.top + 3 * dp, r.right - 3 * dp, r.bottom - 3 * dp);
                fill.setShader(new LinearGradient(0, k.top, 0, k.bottom, t.bar2, t.key, Shader.TileMode.CLAMP));
                c.drawRoundRect(k, 9 * dp, 9 * dp, fill);
                fill.setShader(null);
                boolean on = t == th;
                stroke.setColor(on ? th.accent : Theme.a(t.border, 0xB0));
                stroke.setStrokeWidth((on ? 2.5f : 1f) * dp);
                c.drawRoundRect(k, 9 * dp, 9 * dp, stroke);
                text.setTypeface(bold);
                fitText(I18n.name(t.name), 12.5f, k.width() - 8 * dp);
                text.setColor(t.text);
                c.drawText(I18n.name(t.name), k.centerX(), baseline(k.centerY()), text);
            }
            return;
        }
        if (menuOpen && appMenu) {
            int n = chipCount();
            for (int i = 0; i < n; i++) {
                RectF r = chip(i, n);
                fill.setColor(pressedSugg == 10 + i ? Theme.a(th.accent, 0x60) : Theme.a(th.func, 0xE6));
                c.drawRoundRect(r.left + 2 * dp, r.top + dp, r.right - 2 * dp, r.bottom - dp, 9 * dp, 9 * dp, fill);
                if (i < apps.size()) { drawApp(c, apps.get(i), r.centerX(), r.centerY()); continue; }
                text.setTypeface(Typeface.DEFAULT);
                text.setTextSize(17 * dp);
                text.setColor(th.accent);
                c.drawText(Phrases.EDIT, r.centerX(), baseline(r.centerY()), text);
            }
            return;
        }
        if (menuOpen) {
            int n = chipCount();
            for (int i = 0; i < n; i++) {
                RectF r = chip(i, n);
                boolean on = layoutMenu ? (arabic ? Layouts.AR_IDS[i].equals(layoutAr) : Layouts.EN_IDS[i].equals(layoutEn))
                        : fontMenu ? FONT_IDS[i].equals(fontId) : (MENU_EXTRA[i] == extra || (MENU_EXTRA[i] == -3 && svc.isSpeaking()));
                fill.setColor(on ? th.accent : (pressedSugg == 10 + i ? Theme.a(th.accent, 0x50) : Theme.a(th.func, 0xE6)));
                c.drawRoundRect(r.left + 3 * dp, r.top + 3 * dp, r.right - 3 * dp, r.bottom - 3 * dp, 9 * dp, 9 * dp, fill);
                // كل خط يُكتب اسمه بخطه نفسه
                text.setTypeface(fontMenu && !layoutMenu ? fontPreview[i] : bold);
                String lbl = I18n.name(layoutMenu ? (arabic ? Layouts.AR_NAMES : Layouts.EN_NAMES)[i] : fontMenu ? FONT_NAMES[i] : MENU[i]);
                if (!layoutMenu && !fontMenu && !themeMenu && MENU_EXTRA[i] == -3 && svc.isSpeaking()) lbl = I18n.t("اقرأ ×٢ إيقاف", "Read ×2 to stop");
                // اسم الخيار يُصغَّر حتى يتسع داخل خانته
                fitText(lbl, layoutMenu ? 13 : fontMenu ? 15 : (MENU_EXTRA[i] == -1 ? 17 : 12.5f), r.width() - 12 * dp);
                text.setColor(on ? onColor(th.accent) : (!layoutMenu && MENU_EXTRA[i] < 0 && !fontMenu ? th.accent : th.text));
                c.drawText(lbl, r.centerX(), baseline(r.centerY()), text);
            }
            return;
        }
        for (int i = 0; i < 3 && i < suggestions.size(); i++) {
            RectF r = suggRects[i];
            if (i == pressedSugg) {
                fill.setColor(Theme.a(th.accent, 0x40));
                c.drawRoundRect(r.left + 3 * dp, r.top + 2 * dp, r.right - 3 * dp, r.bottom - 2 * dp, 9 * dp, 9 * dp, fill);
            }
            text.setTypeface(i == 0 ? bold : medium);
            text.setTextSize(16 * dp);
            text.setColor(i == 0 ? th.text : th.textDim);
            String s = TextUtils.ellipsize(suggestions.get(i), text, r.width() - 12 * dp, TextUtils.TruncateAt.END).toString();
            c.drawText(s, r.centerX(), baseline(r.centerY()), text);
        }
        fill.setColor(Theme.a(th.accent, 0x33));
        for (int i = 0; i < 3; i++) {
            float x = i == 0 ? dotsRect.left : suggRects[i == 1 ? 0 : 1].left;
            c.drawRect(x - dp * 0.5f, stripRect.top + 7 * dp, x + dp * 0.5f, stripRect.bottom - 7 * dp, fill);
        }
    }

    /** يضبط حجم الخط ليتسع النص في العرض المتاح، دون أن يكبر عن الحجم الأصلي. */
    private void fitText(String s, float maxSp, float maxW) {
        text.setTextSize(maxSp * dp);
        float w = text.measureText(s);
        if (w > maxW && w > 0) text.setTextSize(Math.max(8.5f * dp, maxSp * dp * maxW / w));
    }

    /** نص في وسط زره: يُقسم سطرين إن طال، ثم يُصغَّر حتى يتسع. */
    private void drawFit(Canvas c, String s, float cx, float cy, float maxSp, float maxW) {
        s = s.replace('\n', ' ').trim();
        text.setTextSize(maxSp * dp);
        int cut = -1;
        if (text.measureText(s) > maxW)
            for (int i = s.indexOf(' '); i >= 0; i = s.indexOf(' ', i + 1))
                if (cut < 0 || Math.abs(i - s.length() / 2) < Math.abs(cut - s.length() / 2)) cut = i;
        String a = cut < 0 ? s : s.substring(0, cut), b = cut < 0 ? "" : s.substring(cut + 1);
        float w = Math.max(text.measureText(a), text.measureText(b)), z = w > maxW ? maxW / w : 1f;
        float size = Math.max(7.5f * dp, maxSp * dp * z);
        text.setTextSize(size);
        a = TextUtils.ellipsize(a, text, maxW + dp, TextUtils.TruncateAt.END).toString();
        if (cut < 0) { c.drawText(a, cx, baseline(cy), text); return; }
        b = TextUtils.ellipsize(b, text, maxW + dp, TextUtils.TruncateAt.END).toString();
        c.drawText(a, cx, baseline(cy - size * 0.56f), text);
        c.drawText(b, cx, baseline(cy + size * 0.56f), text);
    }

    /** ثلاث نقاط عمودية بألوان الواجهات (ذهبي على بني، أبيض، أخضر) تفتح أنماط ترتيب الحروف. */
    private void drawLayDots(Canvas c) {
        boolean on = menuOpen && layoutMenu;
        fill.setColor(Theme.a(th.accent, pressedSugg == -4 ? 0x66 : (on ? 0x45 : 0x22)));
        c.drawRoundRect(layRect.left + 1 * dp, layRect.top + 2 * dp, layRect.right - 1 * dp, layRect.bottom - 2 * dp, 8 * dp, 8 * dp, fill);
        int[] col = {0xFFF2B632, 0xFFFFFFFF, 0xFF1F7A4D}, ring = {0xFF6B4A1E, 0x55000000, 0xFFC7E3D3};
        float r = 3.1f * dp;
        for (int i = 0; i < 3; i++) {
            float cy = layRect.centerY() + (i - 1) * 8 * dp;
            fill.setColor(ring[i]);
            c.drawCircle(layRect.centerX(), cy, r + 1.3f * dp, fill);
            fill.setColor(col[i]);
            c.drawCircle(layRect.centerX(), cy, r, fill);
        }
    }

    /** نقاط عمودية بارزة تفتح القائمة. */
    private void drawDots(Canvas c) {
        fill.setColor(Theme.a(th.accent, pressedSugg == -2 ? 0x66 : (menuOpen && !appMenu ? 0x45 : 0x22)));
        c.drawRoundRect(dotsRect.left + 1 * dp, dotsRect.top + 2 * dp, dotsRect.right - 1 * dp, dotsRect.bottom - 2 * dp, 8 * dp, 8 * dp, fill);
        fill.setColor(menuOpen && !appMenu ? th.accent : th.text);
        for (int i = -1; i <= 1; i++) c.drawCircle(dotsRect.centerX(), dotsRect.centerY() + i * 6.5f * dp, 2.5f * dp, fill);
    }

    private void drawTashkeel(Canvas c) {
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < markKeys.length; i++) {
            Key m = markKeys[i];
            RectF r = tashRects[i];
            boolean lang = Caps.LANG_ID.equals(m.home);
            // المربع أصغر قليلًا، قريب من حجم أزرار الحروف
            float kw = Math.min(r.width() - (lang ? 3 : 5) * dp, getWidth() / (lang ? 10f : 12f)), kx = r.centerX();
            RectF k = new RectF(kx - kw / 2f, r.top + 3.5f * dp, kx + kw / 2f, r.bottom - 3.5f * dp);
            fill.setColor(moveGlow(m, now, i == pressedTash ? Theme.a(th.accent, 0x66) : lang ? Theme.a(th.accent, 0x30) : Theme.a(th.func, 0xD9)));
            c.drawRoundRect(k, 9 * dp, 9 * dp, fill);
            stroke.setColor(lang ? Theme.a(th.accent, 0xC0) : Theme.a(th.border, 0x80));
            stroke.setStrokeWidth(dp);
            c.drawRoundRect(k, 9 * dp, 9 * dp, stroke);
            if (lang) {
                // زر اللغة: لمسة تبدّل اللغة، والضغط المطوّل يكتب التطويل
                drawUpDown(c, k.left + k.width() * 0.27f, k.centerY(), 14 * dp, 1.7f * dp, th.accent);
                text.setTypeface(bold);
                text.setTextSize(12.5f * dp);
                text.setColor(th.text);
                c.drawText("EN", k.left + k.width() * 0.68f, baseline(k.centerY()), text);
                continue;
            }
            drawCap(c, m.label, k, 17, extra == 1 && !Character.isLetterOrDigit(m.label.charAt(0)) ? th.mark : th.text);
        }
        if (moving()) postInvalidateOnAnimation();
    }

    /**
     * الحركة مرسومة بخطوط واضحة لا تتغير بتغيّر الخط، ومعها خط ممتد نحيف يبيّن موضع الحرف.
     * mark فارغة = التطويل وحده.
     */
    private void drawMark(Canvas c, String mark, RectF k) {
        fill.setColor(Theme.a(th.mark, 0xB0));
        float lw = k.width() * 0.66f, lh = 1.4f * dp, cx = k.centerX(), cy = k.centerY();
        char m = mark == null ? 0 : mark.charAt(0);
        boolean below = m == '\u0650' || m == '\u064D';
        float ly = mark == null ? cy : below ? cy - 6 * dp : cy + 7.5f * dp; // خط الموضع
        c.drawRoundRect(cx - lw / 2, ly - lh / 2, cx + lw / 2, ly + lh / 2, lh / 2, lh / 2, fill);
        if (mark == null) return;
        icon.setColor(th.mark);
        icon.setStyle(Paint.Style.STROKE);
        icon.setPathEffect(null);
        icon.setStrokeWidth(2.3f * dp);
        float y = below ? cy + 3.5f * dp : cy - 3.5f * dp, u = dp;
        Path p = new Path();
        switch (m) {
            case '\u064E': case '\u0650': // فتحة وكسرة
                c.drawLine(cx - 6 * u, y + 2.2f * u, cx + 6 * u, y - 2.2f * u, icon);
                return;
            case '\u064B': case '\u064D': // تنوينهما
                for (int i = -1; i <= 1; i += 2) c.drawLine(cx - 6 * u, y + (2.2f + i * 2.5f) * u, cx + 6 * u, y + (-2.2f + i * 2.5f) * u, icon);
                return;
            case '\u0652': // سكون
                c.drawCircle(cx, y, 3.8f * u, icon);
                return;
            case '\u0651': // شدة
                p.moveTo(cx + 6.5f * u, y - 3.5f * u);
                p.cubicTo(cx + 6.5f * u, y + 4.5f * u, cx + 0.5f * u, y + 4.5f * u, cx + 0.5f * u, y - 2 * u);
                p.cubicTo(cx + 0.5f * u, y + 4.5f * u, cx - 6 * u, y + 5 * u, cx - 6 * u, y - 1.5f * u);
                c.drawPath(p, icon);
                return;
            case '\u064F': // ضمة
                damma(p, cx, y, u);
                c.drawPath(p, icon);
                return;
            case '\u064C': // تنوين ضم
                icon.setStrokeWidth(2 * dp);
                damma(p, cx + 4 * u, y, u);
                damma(p, cx - 4.5f * u, y, u);
                c.drawPath(p, icon);
                return;
            default:
                text.setTypeface(bold);
                text.setTextSize(20 * dp);
                text.setColor(th.mark);
                c.drawText("\u0640" + mark, cx, baseline(cy), text);
        }
    }

    /** واو صغيرة: رأس مستدير وذيل إلى اليسار. */
    private static void damma(Path p, float cx, float y, float u) {
        p.moveTo(cx + 3 * u, y - 1.5f * u);
        p.cubicTo(cx + 2.5f * u, y - 6 * u, cx - 3 * u, y - 5.5f * u, cx - 2 * u, y - 2 * u);
        p.cubicTo(cx - 1 * u, y - 0.2f * u, cx + 2 * u, y - 0.3f * u, cx + 3 * u, y - 1.5f * u);
        p.cubicTo(cx + 3.2f * u, y + 2 * u, cx - 0.5f * u, y + 4 * u, cx - 4 * u, y + 4 * u);
    }

    /** صف الأرقام الثابت: ضغطة تكتب الرقم، وضغطة مطوّلة تقلب الأرقام بين العربية والإنجليزية. */
    private void drawDigits(Canvas c) {
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < digKeys.length; i++) {
            RectF r = digRects[i];
            RectF k = new RectF(r.left + 1.5f * dp, r.top + 3 * dp, r.right - 1.5f * dp, r.bottom - 3 * dp);
            fill.setColor(moveGlow(digKeys[i], now, i == pressedDig ? Theme.a(th.accent, 0x66) : Theme.a(th.func, 0xC0)));
            c.drawRoundRect(k, 8 * dp, 8 * dp, fill);
            stroke.setColor(Theme.a(th.border, 0x70));
            stroke.setStrokeWidth(dp);
            c.drawRoundRect(k, 8 * dp, 8 * dp, stroke);
            drawCap(c, digKeys[i].label, k, 17, th.text);
            // علامة صغيرة على الطرفين: من هنا يُسحب إلى أعلى أو أسفل لتبديل اللغة
            boolean left = r.left < getWidth() * 0.08f, right = r.right > getWidth() * 0.92f;
            if (left || right) drawUpDown(c, left ? k.left + 8 * dp : k.right - 8 * dp, k.centerY(), 9 * dp, 1.2f * dp, Theme.a(th.accent, 0xD0));
        }
        if (moving()) postInvalidateOnAnimation();
    }

    /** سبورة الكتابة اليدوية في وسط اللوحة. */
    private void drawBoard(Canvas c) {
        RectF b = boardRect;
        fill.setColor(Theme.a(th.dark ? 0xFF000000 : 0xFFFFFFFF, th.dark ? 0x55 : 0x99));
        c.drawRoundRect(b, 14 * dp, 14 * dp, fill);
        stroke.setStrokeWidth(1.5f * dp);
        stroke.setColor(Theme.a(th.accent, 0xB0));
        c.drawRoundRect(b, 14 * dp, 14 * dp, stroke);
        // خط أساس خافت يساعد على الكتابة المستقيمة
        fill.setColor(Theme.a(th.accent, 0x30));
        float base = b.top + b.height() * 0.68f;
        c.drawRect(b.left + 16 * dp, base, b.right - 16 * dp, base + dp, fill);
        if (!hasInk()) {
            text.setTypeface(medium);
            text.setTextSize(15 * dp);
            text.setColor(Theme.a(th.text, 0x70));
            c.drawText(arabic ? I18n.t("✍ اكتب هنا كلمة كلمة", "✍ Write here, word by word") : "✍ Write a word here", b.centerX(), baseline(b.centerY() - 10 * dp), text);
        }
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStrokeWidth(4.2f * dp);
        ink.setColor(th.dark ? 0xFFF2B632 : th.accent);
        c.save();
        c.clipRect(b);
        for (List<float[]> st : strokes) drawStroke(c, st, ink);
        if (curStroke != null) drawStroke(c, curStroke, ink);
        c.restore();
    }

    private void drawStroke(Canvas c, List<float[]> st, Paint ink) {
        if (st.isEmpty()) return;
        Path p = new Path();
        float[] f = st.get(0);
        p.moveTo(boardRect.left + f[0], boardRect.top + f[1]);
        if (st.size() == 1) p.lineTo(boardRect.left + f[0] + 0.5f, boardRect.top + f[1]);
        for (int i = 1; i < st.size(); i++) {
            float[] q = st.get(i);
            p.lineTo(boardRect.left + q[0], boardRect.top + q[1]);
        }
        c.drawPath(p, ink);
    }

    /** الخانة الفارغة: إطار متقطع خافت، ينبض حين يُختار حرف للنقل فيُعرف أنها مكان متاح. */
    private void drawHost(Canvas c, Key k, long now) {
        RectF r = k.r;
        boolean active = moving();
        float ph = active ? (float) (0.5 + 0.5 * Math.sin(now / 160.0)) : 0f;
        stroke.setStrokeWidth((active ? 1.6f : 1.1f) * dp);
        stroke.setColor(Theme.a(active ? th.accent : th.border, active ? (int) (110 + 120 * ph) : 0x55));
        stroke.setPathEffect(new DashPathEffect(new float[]{5 * dp, 4 * dp}, 0));
        c.drawRoundRect(r.left + dp, r.top + dp, r.right - dp, r.bottom - dp, 9 * dp, 9 * dp, stroke);
        stroke.setPathEffect(null);
        if (k.down || k == tapKey) {
            fill.setColor(Theme.a(th.accent, 0x40));
            c.drawRoundRect(r, 9 * dp, 9 * dp, fill);
        }
    }

    /** يرسم المفتاح، ويعيد true إن كان وهجه ما زال يتلاشى. */
    private boolean drawKey(Canvas c, Key k, long now) {
        if (k.code == 1 && k.text == null && k.label.isEmpty()) return false; // خانة فارغة
        if (k.code == Layouts.HOST) { drawHost(c, k, now); return moving(); }
        boolean emojiCell = mode == MODE_EMOJI && k.code == 0;
        float glow = k.down ? 1f : Math.max(0f, 1f - (now - k.releasedAt) / 160f);
        float rad = 9 * dp;
        RectF r = k.r;
        if (!emojiCell && k.code != 1) {
            boolean enter = k.code == Layouts.ENTER;
            boolean func = k.code < 0 && k.code != Layouts.SPACE && !enter;
            float lift = k.down ? 0.6f * dp : 2f * dp;
            fill.setColor(th.shadow);
            c.drawRoundRect(r.left, r.top + lift, r.right, r.bottom + lift, rad, rad, fill);
            int base = enter ? th.enter : (func ? th.func : th.key);
            if (k.code == Layouts.CAT && k.arg == emojiCat) base = th.keyOn;
            if (k.code == Layouts.SHIFT && shift > 0) base = th.keyOn;
            if (k.code == Layouts.LANG || k.code == Layouts.EMOJI && mode == MODE_EMOJI) base = th.keyOn;
            fill.setColor(base);
            float dy = k.down ? 1.2f * dp : 0;
            c.drawRoundRect(r.left, r.top + dy, r.right, r.bottom + dy, rad, rad, fill);
            if (glow > 0 && !enter) {
                fill.setColor(Theme.a(th.accent, (int) (70 * glow)));
                c.drawRoundRect(r.left, r.top + dy, r.right, r.bottom + dy, rad, rad, fill);
            }
            stroke.setStrokeWidth(dp);
            stroke.setColor(Theme.a(k.code == Layouts.LANG ? th.accent : th.border, (int) (90 + 150 * glow)));
            c.drawRoundRect(r.left + dp * 0.5f, r.top + dy + dp * 0.5f, r.right - dp * 0.5f, r.bottom + dy - dp * 0.5f, rad, rad, stroke);
            drawKeyFace(c, k, dy, enter);
        } else if (emojiCell) {
            if (glow > 0) {
                fill.setColor(Theme.a(th.accent, (int) (70 * glow)));
                c.drawRoundRect(r, rad, rad, fill);
            }
            text.setTypeface(Typeface.DEFAULT);
            text.setTextSize(27 * dp);
            text.setColor(Color.WHITE);
            c.drawText(k.label, r.centerX(), baseline(r.centerY()), text);
        } else {
            text.setTypeface(medium);
            text.setTextSize(14 * dp);
            text.setColor(th.textDim);
            c.drawText(k.label, r.centerX(), baseline(r.centerY()), text);
        }
        return glow > 0 && !k.down;
    }

    private void drawKeyFace(Canvas c, Key k, float dy, boolean enter) {
        RectF r = k.r;
        float cx = r.centerX(), cy = r.centerY() + dy;
        int col = enter ? th.enterText : th.text;
        if (k.split) {
            // النقطة في النصف العلوي، وسهم إخفاء اللوحة في النصف السفلي
            float hq = r.height() / 4f;
            text.setTypeface(bold);
            text.setTextSize(19 * dp * ts());
            text.setColor(col);
            c.drawText(k.label, cx, baseline(cy - hq), text);
            fill.setColor(Theme.a(th.border, 0x70));
            c.drawRect(r.left + 8 * dp, cy - 0.5f * dp, r.right - 8 * dp, cy + 0.5f * dp, fill);
            icon.setColor(Theme.a(col, 0xCC));
            icon.setStyle(Paint.Style.STROKE);
            icon.setStrokeWidth(2 * dp);
            icon.setPathEffect(null);
            float w = 6 * dp, yy = cy + hq;
            c.drawLine(cx - w, yy - w / 2, cx, yy + w / 2, icon);
            c.drawLine(cx, yy + w / 2, cx + w, yy - w / 2, icon);
            return;
        }
        switch (k.code) {
            case Layouts.DEL: drawKeyIcon(c, 0, cx, cy, col); return;
            case Layouts.SHIFT: drawKeyIcon(c, 1, cx, cy, shift > 0 ? th.accent : col); return;
            case Layouts.EMOJI:
                text.setTypeface(Typeface.DEFAULT);
                text.setTextSize(23 * dp);
                text.setColor(Color.WHITE);
                c.drawText(k.label, cx, baseline(cy), text);
                return;
            case Layouts.LANG:
                // اسم اللغة في الأعلى، وتحته كرة أرضية بخطوط نحيفة
                text.setTypeface(bold);
                text.setTextSize((arabic ? 15 : 14) * dp);
                text.setColor(th.accent);
                c.drawText(arabic ? "EN" : "عربي", cx, baseline(cy - 8 * dp), text);
                drawKeyIcon(c, 6, cx, cy + 10 * dp, th.accent);
                return;
            case Layouts.PHRASE:
                boolean orn = "﴿".equals(k.label) || "﴾".equals(k.label);
                text.setTypeface(orn ? basePreview[2] : bold); // أقواس الآيات من خط النسخ
                text.setColor(th.mark);
                drawFit(c, k.label, cx, cy, k.label.length() > 6 ? 12 : 15, r.width() - 5 * dp);
                return;
            case Layouts.ENTER:
                if (enterLabel == null) { drawKeyIcon(c, 3, cx, cy, col); return; }
                text.setTypeface(bold);
                fitText(enterLabel, 15, r.width() - 10 * dp);
                text.setColor(col);
                c.drawText(enterLabel, cx, baseline(cy), text);
                return;
            case Layouts.SPACE:
                drawSpace(c, r, cx, cy);
                return;
            case CLIP:
                text.setTypeface(medium);
                text.setTextSize(14 * dp);
                text.setColor(th.text);
                String s = k.label.replace('\n', ' ').trim();
                boolean pin = svc.clips().pinned(k.arg);
                drawPin(c, r.left + 17 * dp, cy, pin);
                cx += 12 * dp;
                s = TextUtils.ellipsize(s, text, r.width() - 46 * dp, TextUtils.TruncateAt.END).toString();
                c.drawText(s, cx, baseline(cy), text);
                return;
            default: break;
        }
        String label = k.label;
        if (k.isLetter() && isMark(label)) { drawMark(c, label, new RectF(r.left, r.top + dy, r.right, r.bottom + dy)); return; }
        if (k.isLetter() && label.length() == 1 && shift > 0 && !arabic) label = label.toUpperCase();
        boolean letter = k.code == 0;
        text.setTypeface(Layouts.RIYAL.equals(label) ? riyal : letter ? bold : medium);
        boolean emoji = k.code == Layouts.EMOJI || k.code == Layouts.CAT;
        if (emoji) text.setTypeface(Typeface.DEFAULT);
        float size = (letter ? (label.length() > 1 ? 15 : 19) : (emoji ? 19 : 14)) * ts();
        if (k.code == Layouts.CLEAR) size = 14;
        text.setTextSize(size * dp);
        if (Layouts.RIYAL.equals(label)) text.setTextSize(24 * ts() * dp);
        if (letter && label.length() == 1 && k.w < 0.9f && mode == MODE_KEYS && !symbols) fitText(label, size, r.width() - 3 * dp);
        // النص الطويل (مثل ‎@.com‎ والأشكال) يصغر ليتسع داخل زره ولا يتجاوزه
        if (!emoji && label.length() > 1) fitText(label, size, r.width() - 10 * dp);
        text.setColor(emoji ? Color.WHITE : (k.code == Layouts.CAT && k.arg == emojiCat ? th.accent : col));
        c.drawText(label, cx, baseline(cy) + (letter && arabic ? 1.5f * dp : 0), text);
        // في العربية يظهر حرف Shift في ويندوز صغيرًا في الزاوية، كما على مفاتيح الحاسوب
        if (k.alts != null && k.alts.length > 0 && (arabic || Character.isDigit(k.alts[0].charAt(0))) && mode == MODE_KEYS && !symbols
                && !",".equals(k.label) && !"،".equals(k.label)) {
            text.setTypeface(medium);
            text.setTextSize(9.5f * dp);
            text.setColor(Theme.a(th.text, 0x80));
            if (Layouts.RIYAL.equals(k.alts[0])) text.setTypeface(riyal);
            c.drawText(Layouts.show(k.alts[0]), r.right - 7 * dp, r.top + dy + 12 * dp, text);
        }
    }

    /** المسافة: اسم اللغة الحالية. والتبديل من العمود الأيمن أو الأيسر، بعيدًا عن حافة الهاتف السفلى. */
    private void drawSpace(Canvas c, RectF r, float cx, float cy) {
        text.setTypeface(medium);
        text.setColor(Theme.a(th.text, 0xB0));
        fitText(langName(arabic), 14, r.width() - 16 * dp);
        c.drawText(langName(arabic), cx, baseline(BuildConfig.BOARD_AD ? cy - 5 * dp : cy), text);
        if (!BuildConfig.BOARD_AD) return;
        // الملف المثبَّت مباشرة: اسم النسخة ورقمها ظاهران، فتُعرف النسخة المستعملة من اللوحة نفسها
        text.setColor(Theme.a(th.accent, 0xE0));
        String v = (Flavor.ADS ? "Lite " : CloudVoice.available() ? "VIP " : "") + BuildConfig.VERSION_NAME;
        fitText(v, 10, r.width() - 12 * dp);
        c.drawText(v, cx, baseline(cy + 11 * dp), text);
    }

    private void drawPreview(Canvas c, Key k) {
        float w = Math.max(k.r.width() * 1.25f, 46 * dp), hh = rowH * 1.15f;
        float cx = Math.max(w / 2 + 2 * dp, Math.min(getWidth() - w / 2 - 2 * dp, k.r.centerX()));
        float top = k.r.top - hh - 4 * dp;
        RectF b = new RectF(cx - w / 2, top, cx + w / 2, top + hh);
        fill.setColor(th.shadow);
        c.drawRoundRect(b.left, b.top + 3 * dp, b.right, b.bottom + 3 * dp, 12 * dp, 12 * dp, fill);
        fill.setColor(th.popup);
        c.drawRoundRect(b, 12 * dp, 12 * dp, fill);
        stroke.setColor(th.accent);
        stroke.setStrokeWidth(1.5f * dp);
        c.drawRoundRect(b, 12 * dp, 12 * dp, stroke);
        String label = Layouts.show(shift > 0 && !arabic && k.label.length() == 1 ? k.label.toUpperCase() : k.label);
        text.setTypeface(Layouts.RIYAL.equals(label) ? riyal : bold);
        text.setTextSize(28 * dp * ts());
        text.setColor(th.text);
        c.drawText(label, b.centerX(), baseline(b.centerY()), text);
    }

    private void drawAlts(Canvas c, Ptr p) {
        RectF first = p.altRects[0], last = p.altRects[p.altRects.length - 1];
        RectF box = new RectF(Math.min(first.left, last.left) - 4 * dp, first.top - 4 * dp,
                Math.max(first.right, last.right) + 4 * dp, first.bottom + 4 * dp);
        fill.setColor(th.shadow);
        c.drawRoundRect(box.left, box.top + 4 * dp, box.right, box.bottom + 4 * dp, 14 * dp, 14 * dp, fill);
        fill.setColor(th.popup);
        c.drawRoundRect(box, 14 * dp, 14 * dp, fill);
        stroke.setColor(th.accent);
        stroke.setStrokeWidth(1.5f * dp);
        c.drawRoundRect(box, 14 * dp, 14 * dp, stroke);
        for (int i = 0; i < p.alts.length; i++) {
            RectF r = p.altRects[i];
            if (i == p.altSel) {
                fill.setColor(th.accent);
                c.drawRoundRect(r, 10 * dp, 10 * dp, fill);
            }
            String s = Layouts.show(shift > 0 && !arabic ? p.alts[i].toUpperCase() : p.alts[i]);
            text.setTypeface(Layouts.RIYAL.equals(s) ? riyal : bold);
            text.setTextSize((s.length() > 1 ? 17 : 21) * dp * ts());
            text.setColor(i == p.altSel ? onColor(th.accent) : th.text);
            if (s.length() > 5) { drawFit(c, s, r.centerX(), r.centerY(), 14, r.width() - 6 * dp); continue; }
            c.drawText(s, r.centerX(), baseline(r.centerY()), text);
        }
    }

    /** دبوس التثبيت: ممتلئ للمثبت، ومفرغ لغيره. */
    private void drawPin(Canvas c, float cx, float cy, boolean on) {
        beginIcon(c, cx, cy, 20 * dp, on ? th.accent : Theme.a(th.text, 0x80));
        Path p = new Path();
        p.moveTo(8, 3); p.lineTo(16, 3); p.lineTo(15, 5); p.lineTo(15, 10); p.lineTo(18, 14); p.lineTo(6, 14); p.lineTo(9, 10); p.lineTo(9, 5); p.close();
        if (on) icon.setStyle(Paint.Style.FILL_AND_STROKE);
        c.drawPath(p, icon);
        icon.setStyle(Paint.Style.STROKE);
        c.drawLine(12, 14, 12, 21, icon);
        c.restore();
    }

    private float baseline(float cy) {
        Paint.FontMetrics fm = text.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    // ———————————————————— الأيقونات (شبكة 24×24) ————————————————————

    private void beginIcon(Canvas c, float cx, float cy, float size, int col) {
        c.save();
        c.translate(cx - size / 2, cy - size / 2);
        c.scale(size / 24f, size / 24f);
        icon.setColor(col);
        icon.setStrokeWidth(2f);
        icon.setStyle(Paint.Style.STROKE);
        icon.setPathEffect(null);
    }

    private void drawToolIcon(Canvas c, int t, float cx, float cy, float size, int col) {
        if (t == T_TASHKEEL) {
            text.setTypeface(bold);
            text.setTextSize(21 * dp);
            text.setColor(col);
            c.drawText("حَ", cx, baseline(cy) + 2 * dp, text);
            return;
        }
        beginIcon(c, cx, cy, size, col);
        Path p = new Path();
        switch (t) {
            case T_MIC:
                c.drawRoundRect(9, 2.5f, 15, 14, 3, 3, icon);
                p.addArc(new RectF(5, 4, 19, 17.5f), 10, 160);
                c.drawPath(p, icon);
                c.drawLine(12, 17.5f, 12, 21, icon);
                c.drawLine(8.5f, 21, 15.5f, 21, icon);
                break;
            case T_REDO:
                c.scale(-1, 1, 12, 12);
                // fall through: السهم نفسه معكوسًا
            case T_UNDO:
                p.moveTo(4, 9);
                p.lineTo(14, 9);
                p.arcTo(new RectF(9.5f, 9, 19.5f, 19), -90, 180);
                p.lineTo(10, 19);
                c.drawPath(p, icon);
                c.drawLine(8, 5, 4, 9, icon);
                c.drawLine(4, 9, 8, 13, icon);
                break;
            case T_COPY:
                c.drawRoundRect(4, 4, 15, 15, 2.5f, 2.5f, icon);
                icon.setStyle(Paint.Style.FILL);
                icon.setColor(blend(th.bar1, th.bar2));
                c.drawRoundRect(9, 9, 20, 20, 2.5f, 2.5f, icon);
                icon.setStyle(Paint.Style.STROKE);
                icon.setColor(col);
                c.drawRoundRect(9, 9, 20, 20, 2.5f, 2.5f, icon);
                break;
            case T_HAND:
                // قلم يكتب خطًا متموجًا: الكتابة اليدوية
                p.moveTo(3, 19.5f);
                p.cubicTo(5.5f, 15, 7.5f, 22, 10, 18.5f);
                c.drawPath(p, icon);
                Path pen = new Path();
                pen.moveTo(13, 16); pen.lineTo(20.5f, 8.5f); pen.lineTo(17.5f, 5.5f); pen.lineTo(10, 13); pen.close();
                c.drawPath(pen, icon);
                c.drawLine(10, 13, 9.2f, 16.8f, icon);
                c.drawLine(9.2f, 16.8f, 13, 16, icon);
                c.drawLine(16, 7, 19, 10, icon);
                break;
            case T_PASTE:
                c.drawRoundRect(5, 5, 19, 21.5f, 2.5f, 2.5f, icon);
                icon.setStyle(Paint.Style.FILL);
                icon.setColor(blend(th.bar1, th.bar2));
                c.drawRoundRect(8.5f, 2.5f, 15.5f, 7, 1.5f, 1.5f, icon);
                icon.setStyle(Paint.Style.STROKE);
                icon.setColor(col);
                c.drawRoundRect(8.5f, 2.5f, 15.5f, 7, 1.5f, 1.5f, icon);
                c.drawLine(12, 10.5f, 12, 18, icon);
                c.drawLine(9, 15, 12, 18, icon);
                c.drawLine(15, 15, 12, 18, icon);
                break;
            case T_SELECT:
                icon.setPathEffect(new DashPathEffect(new float[]{2.5f, 2.2f}, 0));
                c.drawRoundRect(3.5f, 4.5f, 20.5f, 19.5f, 2, 2, icon);
                icon.setPathEffect(null);
                icon.setStyle(Paint.Style.FILL);
                c.drawRoundRect(8, 9, 16, 15, 1.5f, 1.5f, icon);
                break;
            case T_FOLD:
                // سهمان متعاكسان: السحب إلى الأعلى يكبّر اللوحة، وإلى الأسفل يصغّرها، والضغطة تطويها وتفردها
                p.moveTo(5.5f, 9.5f); p.lineTo(12, 3.5f); p.lineTo(18.5f, 9.5f);
                p.moveTo(5.5f, 14.5f); p.lineTo(12, 20.5f); p.lineTo(18.5f, 14.5f);
                c.drawPath(p, icon);
                break;
            case T_SETTINGS:
                c.drawCircle(12, 12, 3, icon);
                c.drawCircle(12, 12, 6.8f, icon);
                icon.setStrokeWidth(2.6f);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    c.drawLine((float) (12 + 7 * Math.cos(a)), (float) (12 + 7 * Math.sin(a)),
                            (float) (12 + 9.6 * Math.cos(a)), (float) (12 + 9.6 * Math.sin(a)), icon);
                }
                break;
            default: break;
        }
        c.restore();
    }

    /** 0 حذف، 1 حروف كبيرة، 2 تبديل اللغة، 3 سطر جديد */
    private void drawKeyIcon(Canvas c, int which, float cx, float cy, int col) {
        beginIcon(c, cx, cy, (which == 4 ? 15 : which == 6 ? 18 : which == 5 ? 27 : 24) * dp, col);
        if (which == 4) icon.setStrokeWidth(2.6f);
        if (which == 6) { icon.setStrokeWidth(1.4f); which = 4; } // كرة أرضية بخطوط نحيفة
        Path p = new Path();
        switch (which) {
            case 0:
                p.moveTo(8, 5); p.lineTo(20.5f, 5); p.lineTo(20.5f, 19); p.lineTo(8, 19); p.lineTo(2.5f, 12); p.close();
                c.drawPath(p, icon);
                c.drawLine(11, 9, 17, 15, icon);
                c.drawLine(17, 9, 11, 15, icon);
                break;
            case 1:
                p.moveTo(12, 3.5f); p.lineTo(3.5f, 12); p.lineTo(8, 12); p.lineTo(8, 19); p.lineTo(16, 19); p.lineTo(16, 12);
                p.lineTo(20.5f, 12); p.close();
                if (shift > 0) { icon.setStyle(Paint.Style.FILL_AND_STROKE); }
                c.drawPath(p, icon);
                icon.setStyle(Paint.Style.STROKE);
                if (shift == 2) c.drawLine(8, 22, 16, 22, icon);
                break;
            case 2:
            case 4:
                c.drawCircle(12, 12, 8.5f, icon);
                c.drawOval(new RectF(8, 3.5f, 16, 20.5f), icon);
                c.drawLine(3.5f, 12, 20.5f, 12, icon);
                c.drawLine(5, 7.5f, 19, 7.5f, icon);
                c.drawLine(5, 16.5f, 19, 16.5f, icon);
                break;
            case 5:
                // لوحة مفاتيح: إطار، وصفا أزرار، ومسافة
                icon.setStrokeWidth(1.7f);
                c.drawRoundRect(1.2f, 5f, 22.8f, 19f, 2.6f, 2.6f, icon);
                icon.setStyle(Paint.Style.FILL);
                for (int q = 0; q < 5; q++) c.drawRoundRect(3.6f + q * 3.6f, 7.4f, 6f + q * 3.6f, 9.6f, 0.6f, 0.6f, icon);
                for (int q = 0; q < 5; q++) c.drawRoundRect(3.6f + q * 3.6f, 11f, 6f + q * 3.6f, 13.2f, 0.6f, 0.6f, icon);
                c.drawRoundRect(6.6f, 14.6f, 17.4f, 16.8f, 0.8f, 0.8f, icon);
                icon.setStyle(Paint.Style.STROKE);
                break;
            case 3:
                p.moveTo(19.5f, 5); p.lineTo(19.5f, 13.5f); p.lineTo(5, 13.5f);
                c.drawPath(p, icon);
                c.drawLine(9, 9.5f, 5, 13.5f, icon);
                c.drawLine(5, 13.5f, 9, 17.5f, icon);
                break;
            default: break;
        }
        c.restore();
    }

    // ———————————————————— اللمس ————————————————————

    private Key keyAt(float x, float y) {
        Key best = null;
        float bestD = Float.MAX_VALUE;
        for (List<Key> r : rows) {
            for (Key k : r) {
                if (k.code == 1 && k.text == null) continue;
                float top = k.r.top - 4.5f * dp, bot = k.r.bottom + 4.5f * dp;
                if (y < top || y > bot) continue;
                float dx = x < k.r.left ? k.r.left - x : (x > k.r.right ? x - k.r.right : 0);
                if (dx < bestD) { bestD = dx; best = k; }
            }
        }
        return bestD <= 8 * dp ? best : null;
    }

    private int indexIn(RectF[] rs, float x, float y) {
        for (int i = 0; i < rs.length; i++) if (rs[i].contains(x, y)) return i;
        return -1;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                down(e.getPointerId(idx), e.getX(idx), e.getY(idx), rawY(e, idx));
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) move(e.getPointerId(i), e.getX(i), e.getY(i), rawY(e, i));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                up(e.getPointerId(idx), e.getX(idx), e.getY(idx), false);
                break;
            case MotionEvent.ACTION_CANCEL:
                for (int i = ptrs.size() - 1; i >= 0; i--) up(ptrs.keyAt(i), 0, 0, true);
                break;
            default: break;
        }
        return true;
    }

    private static float rawY(MotionEvent e, int i) {
        return Build.VERSION.SDK_INT >= 29 ? e.getRawY(i) : e.getRawY();
    }

    /** حجم الحروف يتبع ارتفاع اللوحة بدرجة أخف. */
    private float ts() { return 0.6f + 0.4f * scale; }

    private void down(int id, float x, float y, float rawY) {
        coachAt = 0;
        for (int i = 0; i < ptrs.size(); i++) if (ptrs.valueAt(i).glide != 0) return; // إصبع ثانية أثناء السحب لا تكتب
        // لمسة جديدة تُنهي المفتاح السابق فورًا، فتبقى الكتابة السريعة بإصبعين صحيحة
        for (int i = ptrs.size() - 1; i >= 0; i--) {
            Ptr o = ptrs.valueAt(i);
            if (!moving() && o.region == 0 && o.key != null && o.key.isLetter() && !o.key.split && o.alts == null && !o.longFired) {
                fire(o.key);
                release(o);
                ptrs.removeAt(i);
            }
        }
        Ptr p = new Ptr();
        p.downX = p.lastX = p.curX = x;
        p.downY = p.curY = y;
        p.t0 = SystemClock.uptimeMillis();
        if (folded && y >= toolbarH) return;
        ptrs.put(id, p);
        if (y < toolbarH) {
            p.region = 1;
            pressedTool = slotTool(indexIn(toolRects, x, y));
            svc.feedback(this);
            p.rawDownY = rawY;
            p.startScale = scale;
            if (moveTool >= 0) { invalidate(); return; }
            if (pressedTool == T_MIC) {
                // المايك: يسجّل ما دام الإصبع عليه. وضغطتان تثبّتان التسجيل، وضغطة واحدة توقفه
                p.mic = true;
                p.micWasOn = listening;
                if (!listening) {
                    p.longRun = () -> { p.longFired = true; holdMic = true; svc.micStart(); invalidate(); };
                    h.postDelayed(p.longRun, 200);
                }
            } else if (pressedTool >= 0) {
                p.moveRun = () -> startToolMove(p);
                h.postDelayed(p.moveRun, MOVE_HOLD);
            }
            if (pressedTool == T_COPY || pressedTool == T_PASTE) {
                // النسخ مطوّلًا يقص، واللصق مطوّلًا يفتح سجل الحافظة
                final int t = pressedTool;
                p.longRun = () -> { p.longFired = true; svc.onTool(t, true); pressedTool = -1; invalidate(); };
                h.postDelayed(p.longRun, 450);
            }
        } else if (y < stripRect.bottom) {
            p.region = 2;
            if (listening) pressedSugg = -1;
            else if (appRect.contains(x, y)) {
                pressedSugg = -5;
                svc.feedback(this);
                p.longRun = () -> {
                    // الضغط المطوّل: بقية التطبيقات المفضّلة وعلامة التغيير
                    p.longFired = true;
                    pressedSugg = -1;
                    if (apps.isEmpty()) { svc.chooseApps(); return; }
                    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    menuOpen = appMenu = true;
                    fontMenu = themeMenu = layoutMenu = false;
                    invalidate();
                };
                h.postDelayed(p.longRun, 450);
            }
            else if (dotsRect.contains(x, y)) pressedSugg = -2;
            else if (layRect.contains(x, y)) pressedSugg = -4;
            else if (menuOpen) { int m = chipAt(x, y); pressedSugg = m < 0 ? -1 : 10 + m; }
            else pressedSugg = indexIn(suggRects, x, y);
        } else if (showTashkeel() && y < tashRects[0].bottom) {
            p.region = 3;
            pressedTash = indexIn(tashRects, x, y);
            svc.feedback(this);
            if (pressedTash >= 0 && pressedTash < markKeys.length) {
                p.hold = markKeys[pressedTash];
                if (Caps.LANG_ID.equals(p.hold.home)) {
                    p.longRun = () -> { if (!stillHolding(p)) return; p.longFired = true; pressedTash = -1; svc.onText("\u0640"); invalidate(); };
                    h.postDelayed(p.longRun, 400);
                } else if (!moving()) holdRuns(p);
                startEdge(p, atSide(tashRects[pressedTash]), tashRects[pressedTash].width());
            }
        } else if (showDigits() && y < digRects[0].bottom) {
            p.region = 4;
            pressedDig = indexIn(digRects, x, y);
            svc.feedback(this);
            if (pressedDig >= 0) {
                p.hold = digKeys[pressedDig];
                startEdge(p, atSide(digRects[pressedDig]), digRects[pressedDig].width());
                if (!moving()) holdRuns(p);
            }
        } else if (mode == MODE_HAND && boardRect.contains(x, y)) {
            p.region = 5;
            if (boardPtr < 0) {
                boardPtr = id;
                h.removeCallbacks(handRun);
                curStroke = new ArrayList<>();
                curStroke.add(new float[]{x - boardRect.left, y - boardRect.top, SystemClock.uptimeMillis()});
            }
        } else {
            p.region = 0;
            Key k = keyAt(x, y);
            if (moving()) {
                // في وضع النقل لا يُكتب شيء: الضغطات تختار المكان الجديد
                p.key = k;
                if (k != null) k.down = true;
                svc.feedback(this);
            } else press(p, k);
            if (k != null) startEdge(p, edgeKey(k), k.r.width());
        }
        invalidate();
    }

    /** ضغط الرقم أو الحركة مطوّلًا: الرقم يقلب الأرقام، والحرف المنقول يعرض أشكاله، و3 ثوانٍ تبدأ النقل. */
    private void holdRuns(Ptr p) {
        boolean digit = p.hold.label.length() == 1 && Character.isDigit(p.hold.label.charAt(0));
        if (digit && p.region == 4) p.longRun = () -> { p.longFired = p.flipped = true; pressedDig = -1; svc.flipDigits(true); };
        else if (p.hold.alts != null) p.longRun = () -> longPress(p);
        if (p.longRun != null) h.postDelayed(p.longRun, 450);
        p.moveRun = () -> startMove(p);
        h.postDelayed(p.moveRun, MOVE_HOLD);
    }

    // ———————————————————— تبديل اللغة بالسحب على العمود الأيمن أو الأيسر ————————————————————

    /** عمودا اليمين وعمودا اليسار: ما كان وسطه في خُمس اللوحة الأول أو الأخير. */
    private boolean atSide(RectF r) {
        float c = r.centerX() / getWidth();
        return c < 0.21f || c > 0.79f;
    }

    /** زر يبدأ منه سحب تبديل اللغة: حرف أو رمز على أحد الجانبين، في الصفوف الثلاثة فوق المسافة. */
    private boolean edgeKey(Key k) {
        if (mode != MODE_KEYS || numericOnly || !k.isLetter() && k.code != Layouts.SHIFT && k.code != Layouts.MORE && !(symbols && k.code == 0)) return false;
        int i = rowOf(k);
        return i >= 0 && i < rows.size() - 1 && atSide(k.r);
    }

    private void startEdge(Ptr p, boolean on, float w) {
        p.edge = on;
        p.edgeW = Math.min(w, getWidth() / 10f);
        if (on && p.gn == 0) p.track(p.downX, p.downY);
    }

    /**
     * سحب إلى أعلى أو أسفل، لا كلمة. الإبهام يرسم قوسًا، فيُسمح بميل نحو 30 درجة،
     * ويضيق المسموح كلما طال السحب لأن الكلمات تبتعد عن عمودها.
     */
    private boolean vertical(Ptr p, float y) {
        float dev = 0, span = 0;
        for (int i = 0; i < p.gn; i++) {
            dev = Math.max(dev, Math.abs(p.gx[i] - p.downX));
            span = Math.max(span, Math.abs(p.gy[i] - p.downY));
        }
        if (Math.abs(y - p.downY) < 0.75f * span) return false; // رجع الإصبع: ليس سحبًا واحدًا
        return dev <= Math.max(Math.max(0.35f * p.edgeW, 0.6f * Math.min(span, 1.1f * rowH)), 0.52f * span);
    }

    /** يعيد true ما دام السحب عموديًا على الجانب، ومعه p.lang: هل يكفي طوله للتبديل. */
    private boolean edgeMove(Ptr p, float y) {
        float dy = Math.abs(y - p.downY);
        p.lang = false;
        if (dy < Math.min(10 * dp, 0.2f * rowH) || !vertical(p, y)) return false;
        cancelLong(p);
        p.lang = dy >= 0.62f * rowH;
        return true;
    }

    private void edgeSwitch(Ptr p, float y) {
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        svc.swipeLanguage();
        coachDone();
        slideIn(0, y > p.downY ? -1 : 1);
    }

    // ———————————————————— نقل الحروف والأزرار ————————————————————

    private int slotTool(int slot) { return slot >= 0 && slot < TOOLS ? toolOrder[slot] : -1; }

    /** خانة نقل: الحروف والخانة الفارغة (مكان النقطة). */
    private boolean target(Key k) {
        return k != null && k.slot && mode == MODE_KEYS && !symbols && !numericOnly && rowOf(k) >= 0;
    }

    /** ما يُختار للنقل: الحروف فقط، أما الخانة الفارغة فتستضيف ولا تُنقل. */
    private boolean movable(Key k) { return target(k) && k.code != Layouts.HOST; }

    private int rowOf(Key k) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(k)) return i;
        return -1;
    }

    private boolean stillHolding(Ptr p) {
        return Math.hypot(p.curX - p.downX, p.curY - p.downY) < 14 * dp && !p.resizing && !p.moved;
    }

    private void startMove(Ptr p) {
        Key k = p.region == 0 ? p.key : p.hold;
        if (k == null || p.region == 0 && !movable(k) || !stillHolding(p)) return;
        if (k.code == Layouts.DEL) {
            if (!svc.nothingToDelete()) return;
            if (p.repeatRun != null) h.removeCallbacks(p.repeatRun);
        }
        p.longFired = true;
        p.alts = null;
        if (popupOwner == p) popupOwner = null;
        pressedDig = pressedTash = -1;
        if (p.flipped) { p.flipped = false; svc.flipDigits(false); } // صار الضغط نقلًا، فتعود الأرقام كما كانت
        moveId = idOf(k); tapId = null; tapKey = null; tapCount = 0;
        moveSrc = p.region == 0 ? k : null;
        if (moveSrc != null && !wide(k)) showHost();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        String nm = keyName(k.home != null ? caps.key(k.home) : k);
        flash(wide(k) ? I18n.t("اضغط 3 مرات على الحرف، فينتقل هو وجاره إلى مكان «", "Tap a letter 3 times and this key moves with its neighbour to the place of “") + nm + I18n.t("»، أو المسه للإلغاء", "”, or tap it to cancel")
                : I18n.t("اخترت «", "Picked “") + nm + I18n.t("»: المس مكانه الجديد 3 مرات، ولو في اللغة الأخرى", "”: tap its new place 3 times, even in the other language"));
        invalidate();
    }

    private static String idOf(Key k) { return k.home != null ? k.home : "x:" + k.code; }

    private void cancelMove() {
        dropMove();
        hideHost();
        flash(I18n.t("أُلغي النقل", "Move cancelled"));
        invalidate();
    }

    private void startToolMove(Ptr p) {
        if (pressedTool < 0 || !stillHolding(p)) return;
        p.longFired = true;
        moveTool = pressedTool; tapTool = -1; tapCount = 0;
        pressedTool = -1;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        flash(I18n.t("اضغط 3 مرات على الزر الذي تريد مكانه، أو المسه هو للإلغاء", "Tap the button whose place you want 3 times, or tap this one to cancel"));
        invalidate();
    }

    private boolean thirdTap(boolean same) {
        long now = SystemClock.uptimeMillis();
        tapCount = same && now - tapAt < 800 ? tapCount + 1 : 1;
        tapAt = now;
        return tapCount >= 3;
    }

    private void moveTap(Key t) {
        if (t == null) return;
        String id = idOf(t);
        if (Caps.LANG_ID.equals(id)) { svc.swipeLanguage(); slideIn(0, 1); return; } // زر اللغة ثابت، ويبقى المختار مختارًا
        boolean row = t.home != null && !t.home.startsWith(Caps.AR) && !t.home.startsWith(Caps.EN); // رقم أو حركة أو همزة
        if (id.equals(moveId) || !row && !target(t)) { cancelMove(); return; }
        boolean host = t.code == Layouts.HOST;
        if (moveSrc == null || row) { crossTap(t, id); return; }
        String name = host ? I18n.t("الخانة الفارغة", "Empty slot") : "«" + keyName(t) + "»";
        boolean done = thirdTap(t == tapKey);
        tapKey = t;
        if (!done) { flash(name + "  " + tapCount + I18n.t(" من 3", " of 3")); return; }
        moveId = null;
        Key a = moveSrc;
        moveSrc = null; tapKey = null;
        if (!host) hideHost();
        Key pair = swapKeys(a, t);
        // عاد الحرف من الخانة إلى الصفوف، فبقيت فارغة بجوار المسافة: تختفي
        if (host || a.code == Layouts.HOST) { hideHost(); saveOrder(); }
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        if (pair != null) {
            Key w = wide(a) ? a : t, l = w == a ? t : a;
            flash(I18n.t("انتقل «", "Moved “") + l.label + I18n.t("» و«", "” and “") + pair.label + I18n.t("» معًا إلى مكان «", "” together to the place of “") + keyName(w) + "»");
        } else flash(host ? I18n.t("نُقل «", "Moved “") + keyName(a) + I18n.t("» إلى الخانة الفارغة، وصار مكانه فارغًا", "” to the empty slot; its old place is now empty")
                : I18n.t("تبادل «", "Swapped “") + keyName(a) + I18n.t("» و«", "” and “") + keyName(t) + I18n.t("» مكانيهما", "”"));
    }

    /** المكان الجديد في صف آخر أو في اللوحة الأخرى: يتبادل ما على الخانتين. */
    private void crossTap(Key t, String id) {
        if (t.home == null || moveId.startsWith("x:")) {
            tapId = null;
            flash(I18n.t("المسح والإدخال والخانة الفارغة لحروف لوحتها فقط", "Delete, Enter and the empty slot only swap with letters of their own board"));
            return;
        }
        boolean done = thirdTap(id.equals(tapId));
        tapId = id;
        if (!done) { flash("«" + keyName(t) + "»  " + tapCount + I18n.t(" من 3", " of 3")); invalidate(); return; }
        String from = moveId;
        String a = keyName(caps.key(from)), b = keyName(t);
        caps.swap(from, id);
        dropMove();
        rebuild();
        long now = SystemClock.uptimeMillis();
        for (List<Key> r : rows) for (Key k : r) if (from.equals(k.home) || id.equals(k.home)) k.releasedAt = now + 300;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        // خانة مخفية الآن: يُذكر أين تظهر
        boolean noMarks = !(showTashkeel() && extra != 2), noHamza = !(showTashkeel() && extra == 2);
        String mark = noMarks && from.startsWith(Caps.MARK) ? I18n.t("، والحركات من النقاط الثلاث", "; the diacritics row opens from the three dots")
                : noHamza && from.startsWith(Caps.HAMZA) ? I18n.t("، والهمزات من النقاط الثلاث", "; the hamza row opens from the three dots") : "";
        flash(I18n.t("تبادل «", "Swapped “") + a + I18n.t("» و«", "” and “") + b + I18n.t("» مكانيهما", "”") + mark);
    }

    private void toolTap(int t) {
        if (t < 0) return;
        if (t == moveTool) { moveTool = -1; tapTool = -1; flash(I18n.t("أُلغي النقل", "Move cancelled")); return; }
        boolean done = thirdTap(t == tapTool);
        tapTool = t;
        if (!done) { flash(I18n.t("الزر  ", "Button  ") + tapCount + I18n.t(" من 3", " of 3")); return; }
        int a = moveTool, sa = -1, sb = -1;
        moveTool = -1; tapTool = -1;
        for (int i = 0; i < TOOLS; i++) { if (toolOrder[i] == a) sa = i; if (toolOrder[i] == t) sb = i; }
        if (sa < 0 || sb < 0) return;
        toolOrder[sa] = t; toolOrder[sb] = a;
        long now = SystemClock.uptimeMillis();
        // الزر a صار في الخانة sb فيبدأ انزلاقه من sa، والزر t بالعكس
        toolFromDx[a] = toolRects[sa].left - toolRects[sb].left;
        toolFromDx[t] = toolRects[sb].left - toolRects[sa].left;
        toolMovedAt[a] = toolMovedAt[t] = now;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < TOOLS; i++) b.append(i > 0 ? "," : "").append(toolOrder[i]);
        Prefs.of(getContext()).edit().putString("tools_order", b.toString()).apply();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        flash(I18n.t("تبادل الزران مكانيهما", "The two buttons swapped places"));
        invalidate();
    }

    /** عرض الخانة الفارغة: صغيرة، ويؤخذ من جيرانها في الصف الأخير دون المسافة. */
    private static final float HOST_W = 0.65f;

    private Key findHost() {
        for (List<Key> r : rows) for (Key k : r) if (k.code == Layouts.HOST) return k;
        return null;
    }

    /** يضيف الخانة بعد المسافة؛ عرض المسافة وعرض الصف كله ثابتان. */
    private void addHost() {
        List<Key> r = rows.get(rows.size() - 1);
        int at = -1;
        for (int i = 0; i < r.size(); i++) if (r.get(i).code == Layouts.SPACE) at = i;
        if (at < 0) return;
        stretch(r, -HOST_W);
        Key k = Layouts.host(HOST_W);
        k.slot = true;
        r.add(at + 1, k);
    }

    /** يوزع الزيادة أو النقص على أزرار الصف بنسبة عرضها، إلا المسافة والخانة الفارغة. */
    private static void stretch(List<Key> r, float by) {
        float sum = 0;
        for (Key k : r) if (k.code != Layouts.SPACE && k.code != Layouts.HOST) sum += k.w;
        if (sum <= 0) return;
        for (Key k : r) if (k.code != Layouts.SPACE && k.code != Layouts.HOST) k.w *= (sum + by) / sum;
    }

    /** تظهر الخانة عند اختيار حرف للنقل، إن لم تكن على اللوحة خانة فارغة من نقل سابق. */
    private void showHost() {
        if (findHost() != null) return;
        glideTo(this::addHost);
    }

    /** تختفي إن بقيت فارغة في الصف الأخير، ويعود لجيرانها عرضهم. */
    private void hideHost() {
        Key k = findHost();
        List<Key> r = rows.get(rows.size() - 1);
        if (k == null || !r.contains(k)) return;
        glideTo(() -> { r.remove(k); stretch(r, k.w); });
    }

    /** ينفّذ تغييرًا في الصفوف، وتنزلق الأزرار من أماكنها السابقة إلى الجديدة. */
    private void glideTo(Runnable change) {
        java.util.Map<Key, float[]> old = new java.util.HashMap<>();
        for (List<Key> r : rows) for (Key k : r) old.put(k, new float[]{k.r.left, k.r.top});
        change.run();
        layoutAll();
        long now = SystemClock.uptimeMillis();
        for (List<Key> r : rows) for (Key k : r) {
            float[] o = old.get(k);
            if (o == null || Math.abs(o[0] - k.r.left) + Math.abs(o[1] - k.r.top) < 0.5f) continue;
            k.fromDx = o[0] - k.r.left; k.fromDy = o[1] - k.r.top; k.movedAt = now;
        }
        invalidate();
    }

    private static boolean wide(Key k) { return k.code == Layouts.DEL || k.code == Layouts.ENTER; }

    private static String keyName(Key k) {
        switch (k.code) {
            case Layouts.DEL: return I18n.t("المسح", "Delete");
            case Layouts.ENTER: return I18n.t("الإدخال", "Enter");
            case Layouts.SHAPES: return I18n.t("الأشكال", "Shapes");
            case Layouts.HOST: return I18n.t("الخانة الفارغة", "Empty slot");
            default: return Layouts.show(k.label);
        }
    }

    /** جار الحرف الذي ينتقل معه إلى مكان زر عريض: الذي على يساره، وإلا الذي على يمينه. */
    private Key partner(Key l) {
        int rl = rowOf(l);
        if (rl < 0) return null;
        List<Key> r = rows.get(rl);
        int i = r.indexOf(l);
        for (int j : new int[]{i - 1, i + 1}) {
            if (j < 0 || j >= r.size()) continue;
            Key c = r.get(j);
            if (c.slot && c.isLetter()) return c;
        }
        return null;
    }

    /**
     * يبادل زرين، وكل خانة تحتفظ بعرضها. زر المسح أو الإدخال يتبادل مع حرفين معًا:
     * الحرف المختار وجاره. يعيد الجار إن انتقل حرفان.
     */
    private Key swapKeys(Key a, Key b) {
        if (rowOf(a) < 0 || rowOf(b) < 0) return null;
        java.util.Map<Key, float[]> old = new java.util.HashMap<>();
        for (List<Key> r : rows) for (Key k : r) old.put(k, new float[]{k.r.left, k.r.top});
        Key w = wide(a) && !wide(b) ? a : wide(b) && !wide(a) ? b : null;
        Key l = w == null ? null : (w == a ? b : a);
        Key pr = l != null && l.isLetter() ? partner(l) : null;
        if (pr == null) {
            int ra = rowOf(a), rb = rowOf(b);
            List<Key> la = rows.get(ra), lb = rows.get(rb);
            int ia = la.indexOf(a), ib = lb.indexOf(b);
            la.set(ia, b);
            lb.set(ib, a);
            float t = a.w; a.w = b.w; b.w = t;
        } else {
            List<Key> lr = rows.get(rowOf(l));
            int il = lr.indexOf(l), ip = lr.indexOf(pr);
            Key first = il < ip ? l : pr, second = il < ip ? pr : l;
            float half = Math.max(1f, w.w / 2f), sum = first.w + second.w;
            List<List<Key>> out = new ArrayList<>();
            for (List<Key> r : rows) {
                List<Key> n = new ArrayList<>();
                for (Key k : r) {
                    if (k == w) { n.add(first); n.add(second); }
                    else if (k == first) n.add(w);
                    else if (k != second) n.add(k);
                }
                out.add(n);
            }
            for (int i = 0; i < rows.size(); i++) { rows.get(i).clear(); rows.get(i).addAll(out.get(i)); }
            first.w = half; second.w = half; w.w = sum;
        }
        layoutAll();
        long now = SystemClock.uptimeMillis();
        for (List<Key> r : rows) for (Key k : r) {
            float[] o = old.get(k);
            if (o == null || Math.abs(o[0] - k.r.left) + Math.abs(o[1] - k.r.top) < 0.5f) continue;
            k.fromDx = o[0] - k.r.left; k.fromDy = o[1] - k.r.top; k.movedAt = now;
        }
        saveOrder();
        invalidate();
        return pr;
    }

    private String orderKey() { return arabic ? "order_ar_" + layoutAr : "order_en_" + layoutEn; }

    private static final String HOST_MARK = "\u0002";

    private List<Key> letterSlots() {
        List<Key> out = new ArrayList<>();
        for (List<Key> r : rows) for (Key k : r) if (target(k)) out.add(k);
        return out;
    }

    private static String slotLabel(Key k) {
        if (k.code == Layouts.HOST) return HOST_MARK;
        return k.code != 0 ? "\u0006" + k.code : k.home != null ? k.home.substring(2) : k.label;
    }

    /** هوية كل زر في الصف لحفظ الترتيب: الخانات باسمها، والأزرار الثابتة برمزها واسمها. */
    private static String planId(Key k) { return k.slot ? slotLabel(k) : "\u0005" + k.code + ":" + k.label; }

    /** يحفظ الصفوف كلها بترتيبها وعرض كل خانة، فيبقى انتقال المسح والإدخال مع الحرفين. */
    private void saveOrder() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) b.append('\u0003');
            List<Key> r = rows.get(i);
            for (int j = 0; j < r.size(); j++) {
                if (j > 0) b.append('\u0001');
                b.append(planId(r.get(j))).append('\u0004').append(r.get(j).w);
            }
        }
        Prefs.of(getContext()).edit().putString("plan_" + orderKey(), b.toString()).remove(orderKey()).apply();
    }

    private boolean applySavedPlan() {
        String saved = Prefs.of(getContext()).getString("plan_" + orderKey(), null);
        if (saved == null || saved.isEmpty()) return false;
        // ترتيب فيه حرف نُقل إلى الخانة الصغيرة؛ وإن لم يطابق الترتيبُ اللوحةَ تُزال الخانة
        boolean withHost = saved.contains(HOST_MARK) && findHost() == null;
        if (withHost) addHost();
        boolean ok = applyPlan(saved);
        if (!ok && withHost) {
            List<Key> r = rows.get(rows.size() - 1);
            Key k = findHost();
            if (r.remove(k)) stretch(r, k.w);
        }
        return ok;
    }

    private boolean applyPlan(String saved) {
        java.util.Map<String, Key> byId = new java.util.HashMap<>();
        int total = 0;
        for (List<Key> r : rows) for (Key k : r) { if (byId.put(planId(k), k) != null) return false; total++; }
        String[] rs = saved.split("\u0003", -1);
        if (rs.length != rows.size()) return false;
        List<List<Key>> out = new ArrayList<>();
        List<float[]> widths = new ArrayList<>();
        java.util.Set<Key> used = new java.util.HashSet<>();
        try {
            for (String rowS : rs) {
                List<Key> n = new ArrayList<>();
                if (!rowS.isEmpty()) for (String tok : rowS.split("\u0001")) {
                    int c = tok.lastIndexOf('\u0004');
                    if (c < 0) return false;
                    String id = tok.substring(0, c);
                    if ("@.com".equals(id) && !byId.containsKey(id)) continue; // زر ‎@.com‎ القديم صار مدموجًا في زر الأشكال
                    // ترتيب محفوظ قبل أن يحل زر الوجوه محل زر تبديل اللوحات
                    if (id.startsWith("\u0005" + Layouts.SWITCH + ":")) id = "\u0005" + Layouts.EMOJI + ":" + Layouts.FACE;
                    Key k = byId.get(id);
                    if (k == null || !used.add(k)) return false;
                    widths.add(new float[]{Float.parseFloat(tok.substring(c + 1))});
                    n.add(k);
                }
                out.add(n);
            }
        } catch (NumberFormatException e) {
            return false;
        }
        if (used.size() != total) return false;
        int wi = 0;
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).clear();
            rows.get(i).addAll(out.get(i));
            for (Key k : rows.get(i)) {
                float base = k.w, w = widths.get(wi++)[0];
                // زر ‎@.com‎ صار عرضه زرًا ونصفًا؛ الترتيب المحفوظ قبل ذلك يحمل عرضه القديم
                k.w = ("@.com".equals(k.label) && base > w && w <= 1.5f) ? base : w;
            }
        }
        return true;
    }

    /** يعيد ترتيب الحروف كما حفظها المستخدم لهذا النمط، إن طابقت حروفه حروف النمط. */
    private void applySavedOrder() {
        String saved = Prefs.of(getContext()).getString(orderKey(), null);
        if (saved == null || saved.isEmpty()) return;
        String[] labels = saved.split("\u0001");
        List<Key> slots = new ArrayList<>();
        for (Key k : letterSlots()) if (k.isLetter() || k.code == Layouts.HOST) slots.add(k);
        // ترتيب محفوظ قبل الخانة الفارغة: الخانة تبقى في مكانها آخر الخانات
        if (labels.length == slots.size() - 1 && !saved.contains(HOST_MARK)) {
            labels = java.util.Arrays.copyOf(labels, labels.length + 1);
            labels[labels.length - 1] = HOST_MARK;
        }
        if (labels.length != slots.size()) return;
        java.util.Map<String, Key> byLabel = new java.util.HashMap<>();
        for (Key k : slots) byLabel.put(slotLabel(k), k);
        for (String l : labels) if (!byLabel.containsKey(l)) return;
        int n = 0;
        for (List<Key> r : rows)
            for (int j = 0; j < r.size(); j++) {
                Key k = r.get(j);
                if (k.slot && (k.isLetter() || k.code == Layouts.HOST)) r.set(j, byLabel.get(labels[n++]));
            }
    }

    private void loadToolOrder() {
        String s = Prefs.of(getContext()).getString("tools_order", null);
        int[] def = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};
        toolOrder = def;
        if (s == null) return;
        String[] parts = s.split(",");
        if (parts.length != TOOLS) return;
        int[] o = new int[TOOLS];
        boolean[] seen = new boolean[TOOLS];
        try {
            for (int i = 0; i < TOOLS; i++) {
                o[i] = Integer.parseInt(parts[i]);
                if (o[i] < 0 || o[i] >= TOOLS || seen[o[i]]) return;
                seen[o[i]] = true;
            }
        } catch (NumberFormatException e) { return; }
        toolOrder = o;
    }

    /** يحفظ نمط الترتيب المختار للغة الحالية ويعيد بناء اللوحة. */
    private void chooseLayout(int i) {
        String id = (arabic ? Layouts.AR_IDS : Layouts.EN_IDS)[i];
        Prefs.of(getContext()).edit().putString(arabic ? "layout_ar" : "layout_en", id).apply();
        rebuild();
        flash(I18n.t("ترتيب ", "Layout: ") + I18n.name((arabic ? Layouts.AR_NAMES : Layouts.EN_NAMES)[i]));
    }

    private void press(Ptr p, Key k) {
        p.key = p.first = k;
        if (k == null) return;
        p.track(p.downX, p.downY);
        k.down = true;
        svc.feedback(this);
        if (k.code == Layouts.DEL && mode == MODE_HAND && hasInk()) { clearInk(); return; } // يمسح ما على السبورة أولًا
        if (k.code == Layouts.DEL) {
            svc.deleteOnce(false);
            p.repeatRun = new Runnable() {
                @Override public void run() {
                    p.repeats++;
                    svc.deleteOnce(p.repeats > 14);
                    h.postDelayed(this, p.repeats > 14 ? 140 : 55);
                }
            };
            h.postDelayed(p.repeatRun, 420);
            // النقل من زر المسح: ضغط مطوّل والحقل فارغ (حتى لا يُخلط بالمسح المتواصل)
            if (movable(k)) {
                p.moveRun = () -> startMove(p);
                h.postDelayed(p.moveRun, MOVE_HOLD);
            }
            return;
        }
        // زر اللغة وزر الوجوه بلا ضغط مطوّل، فلا تُفتح الإعدادات خطأً؛ للإعدادات زر الترس
        boolean hasLong = ((k.alts != null && k.alts.length > 0) && !(k.split && p.downY > k.r.centerY()))
                || k.code == Layouts.SPACE || k.code == CLIP || k.code == Layouts.SHAPES;
        if (hasLong) {
            p.longRun = () -> longPress(p);
            h.postDelayed(p.longRun, k.code == Layouts.SPACE ? 550 : 330);
        }
        if (movable(k)) {
            p.moveRun = () -> startMove(p);
            h.postDelayed(p.moveRun, MOVE_HOLD);
        }
    }

    private void longPress(Ptr p) {
        Key k = p.region == 0 ? p.key : p.hold;
        if (k == null || p.moved || p.region != 0 && !stillHolding(p)) return;
        p.longFired = true;
        if (k.code == Layouts.SPACE) { svc.onLongSpace(); release(p); return; }
        if (k.code == Layouts.LANG || k.code == Layouts.EMOJI) { svc.onTool(T_SETTINGS, false); release(p); return; }
        if (k.code == CLIP) { svc.onClipDelete(k.arg); release(p); return; }
        if (k.code == Layouts.SHAPES) { // الضغط المطوّل على زر الأشكال يكتب ‎@.com‎
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            return; // يُكتب عند رفع الإصبع، إلا إن صار الضغط نقلًا للزر (3 ثوانٍ)
        }
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        p.alts = k.alts;
        float cw = Math.max(k.r.width(), 40 * dp), ch = Math.min(rowH - 6 * dp, 50 * dp);
        int n = k.alts.length;
        // العبارات الطويلة تأخذ خانات أعرض من الحروف
        float[] ws = new float[n];
        float total = 0;
        for (int i = 0; i < n; i++) total += ws[i] = k.alts[i].length() > 5 ? 98 * dp : cw;
        float room = getWidth() - 8 * dp;
        if (total > room) { for (int i = 0; i < n; i++) ws[i] *= room / total; total = room; }
        // في العربية تبدأ الأشكال من اليمين فوق الحرف نفسه، وتمتد يسارًا
        float left = arabic ? k.r.centerX() + ws[0] / 2 - total : k.r.centerX() - ws[0] / 2;
        if (!arabic && left + total > getWidth() - 4 * dp) left = k.r.right - total;
        left = Math.max(4 * dp, Math.min(getWidth() - 4 * dp - total, left));
        float top = Math.max(2 * dp, k.r.top - ch - 10 * dp);
        p.altRects = new RectF[n];
        float at = arabic ? left + total : left;
        for (int i = 0; i < n; i++) {
            if (arabic) at -= ws[i];
            p.altRects[i] = new RectF(at, top, at + ws[i], top + ch);
            if (!arabic) at += ws[i];
        }
        p.altSel = 0;
        // أقرب بديل إلى الإصبع يكون المختار أولًا
        for (int i = 0; i < n; i++) if (p.altRects[i].left <= p.lastX && p.lastX <= p.altRects[i].right) p.altSel = i;
        popupOwner = p;
        invalidate();
    }

    private void move(int id, float x, float y, float rawY) {
        Ptr p = ptrs.get(id);
        if (p == null) return;
        p.curX = x; p.curY = y;
        if (p.moveRun != null && Math.hypot(x - p.downX, y - p.downY) > 14 * dp) { h.removeCallbacks(p.moveRun); p.moveRun = null; }
        // فُتحت أشكال الحرف لأن الإصبع تمهّل، ثم سُحب بعيدًا عنها إلى أعلى أو أسفل: المراد اللغة
        if (p.alts != null && p.edge && p.region == 0 && !moving()) {
            p.track(x, y);
            float dy = y - p.downY;
            if ((dy > 0.62f * rowH || dy < -1.9f * rowH) && vertical(p, y)) {
                p.alts = null;
                if (popupOwner == p) popupOwner = null;
                p.longFired = false;
            }
        }
        if (p.alts != null) {
            for (int i = 0; i < p.altRects.length; i++) {
                RectF r = p.altRects[i];
                if (x >= r.left - 6 * dp && x <= r.right + 6 * dp) { if (p.altSel != i) { p.altSel = i; invalidate(); } break; }
            }
            return;
        }
        boolean tracked = false;
        if (p.edge && !p.longFired && p.glide != G_CURSOR) {
            p.track(x, y);
            tracked = true;
            boolean was = p.lang;
            if (edgeMove(p, y)) {
                p.glide = 0;
                if (p.key != null) { p.key.down = false; p.key = p.lang || moving() ? null : keyAt(x, y); }
                pressedDig = pressedTash = -1;
                p.lastX = x;
                invalidate();
                return;
            }
            if (was) invalidate();
        }
        if (p.region == 0 && moving()) return;
        if (p.region == 5) {
            if (id == boardPtr && curStroke != null) {
                float lx = Math.max(boardRect.left, Math.min(boardRect.right, x)) - boardRect.left;
                float ly = Math.max(boardRect.top, Math.min(boardRect.bottom, y)) - boardRect.top;
                float[] last = curStroke.get(curStroke.size() - 1);
                if (Math.hypot(lx - last[0], ly - last[1]) >= 1.5f * dp) {
                    curStroke.add(new float[]{lx, ly, SystemClock.uptimeMillis()});
                    invalidate();
                }
            }
            return;
        }
        if (p.region == 4) {
            if (indexIn(digRects, x, y) != pressedDig && pressedDig != -1) { pressedDig = -1; cancelLong(p); invalidate(); }
            return;
        }
        if (p.region == 1 && pressedTool == T_FOLD && !folded) {
            // سحب السهم: إلى الأعلى تكبر اللوحة وحروفها، وإلى الأسفل تصغر
            float dy = rawY - p.rawDownY;
            if (!p.resizing && Math.abs(dy) > 10 * dp) p.resizing = true;
            if (p.resizing) {
                float base = 53 * dp * (tall ? 60f / 53f : 1f);
                float ns = Math.max(MIN_SCALE, Math.min(MAX_SCALE, p.startScale - dy / (4 * base)));
                if (Math.abs(ns - scale) > 0.005f) {
                    scale = ns;
                    status = I18n.t("الارتفاع ", "Height ") + Math.round(scale * 100) + I18n.t("٪", "%");
                    statusAt = SystemClock.uptimeMillis();
                    requestLayout();
                    invalidate();
                }
            }
            return;
        }
        if (p.region == 1) {
            int t = slotTool(indexIn(toolRects, x, y));
            if (t != pressedTool && pressedTool != -1) { pressedTool = -1; cancelLong(p); invalidate(); }
            return;
        }
        if (p.region != 0 || p.key == null && p.glide == 0 && !p.edge) { p.lastX = x; return; }
        Key k = p.glide != 0 || p.key == null ? p.first : p.key;
        if (k == null) return;
        if (k.code == Layouts.SPACE) {
            // السحب على المسافة كان يبدّل اللغة، ويتعارض مع بحث Google أسفل الشاشة: يُذكّر بالمكان الجديد
            if (!p.moved && Math.abs(x - p.downX) > 30 * dp && Math.abs(x - p.downX) > Math.abs(y - p.downY)) {
                p.moved = true;
                cancelLong(p);
                flash(I18n.t("تبديل اللغة: اسحب إلى أعلى أو أسفل على طرف اللوحة", "To switch language, swipe up or down at the side of the keyboard"));
            }
            return;
        }
        if (k.code == Layouts.DEL) return;
        p.lastX = x;
        Key under = keyAt(x, y);
        if (p.first != null && p.first.isLetter() && mode == MODE_KEYS && !p.longFired) {
            if (!tracked) p.track(x, y);
            if (glideMove(p, x, y)) {
                if (under != p.key) {
                    if (p.key != null) { p.key.down = false; p.key.releasedAt = SystemClock.uptimeMillis(); }
                    p.key = under;
                    if (under != null) under.down = true;
                }
                invalidate();
                return;
            }
        }
        if (under != k && !p.longFired && mode == MODE_KEYS && Math.hypot(x - p.downX, y - p.downY) > 12 * dp) {
            // انزلاق إلى مفتاح مجاور: يُعتمد ما تحت الإصبع عند الرفع
            cancelLong(p);
            k.down = false;
            k.releasedAt = SystemClock.uptimeMillis();
            p.key = under;
            if (under != null) {
                under.down = true;
                if (under.alts != null && under.alts.length > 0) {
                    p.longRun = () -> longPress(p);
                    h.postDelayed(p.longRun, 330);
                }
            }
            invalidate();
        }
    }

    /** التسجيل جارٍ لأن الإصبع على المايك. */
    boolean holdMic;
    private long micTapAt;

    private int slotOf(int tool) {
        for (int i = 0; i < TOOLS; i++) if (toolOrder[i] == tool) return i;
        return 0;
    }

    /** رفع الإصبع بعد الضغط المستمر: ينتهي التسجيل، وما قيل قبله يُكتب. */
    void endHold() {
        if (!holdMic) return;
        holdMic = false;
        svc.stopListening();
        invalidate();
    }

    /** لمسة قصيرة: توقف التسجيل المثبّت، أو تثبّته إن كانت الثانية من ضغطتين متتاليتين. */
    private void micTap(boolean wasOn) {
        long now = SystemClock.uptimeMillis();
        if (wasOn) { micTapAt = 0; svc.stopListening(); return; }
        if (now - micTapAt < 500) { micTapAt = 0; svc.micStart(); return; }
        micTapAt = now;
        flash(I18n.t("اضغط باستمرار لتسجّل، أو ضغطتين للتسجيل المستمر", "Hold to record, or double-tap to keep recording"));
    }

    /** يقرر معنى السحب على الحروف ويتابعه؛ يعيد false ما دام ضغطًا عاديًا. */
    private boolean glideMove(Ptr p, float x, float y) {
        float dx = x - p.downX, dy = y - p.downY;
        if (p.glide == G_WORD) return true;
        float lettersBottom = rows.get(rows.size() - 1).get(0).r.top;
        boolean crossed = (y < p.first.r.top - 0.3f * rowH || y > p.first.r.bottom + 0.3f * rowH)
                && y > keysRect.top && y < lettersBottom && p.downY < lettersBottom;
        boolean canWord = !symbols && !numericOnly && Prefs.get(getContext(), Prefs.GLIDE);
        if (canWord && crossed && (p.glide == 0 || SystemClock.uptimeMillis() - p.t0 < GLIDE_LOCK)) {
            if (p.glide == G_CURSOR) svc.cursorCancel();
            p.glide = G_WORD;
            cancelLong(p);
            return true;
        }
        if (p.glide == 0 && Math.abs(dx) > 0.9f * p.first.r.width() && Math.abs(dx) > 1.3f * Math.abs(dy)) {
            p.glide = G_CURSOR;
            p.gStart = x;
            cancelLong(p);
            svc.cursorStart();
        }
        if (p.glide != G_CURSOR) return false;
        svc.cursorBy(Math.round((x - p.gStart) / (11 * dp)));
        return true;
    }

    /** مراكز الحروف كما هي الآن على اللوحة، لمعرفة الكلمة من مسار الإصبع. */
    private java.util.Map<Character, float[]> letterCenters() {
        java.util.Map<Character, float[]> m = new java.util.HashMap<>();
        for (List<Key> r : rows) for (Key k : r) if (k.isLetter() && k.text.length() == 1) {
            m.put(k.text.charAt(0), new float[]{k.r.centerX(), k.r.centerY()});
        }
        return m;
    }

    /** بعد تبديل اللغة تنزلق الحروف الجديدة من جهة السحب. */
    private void slideIn(int dir, int down) {
        long now = SystemClock.uptimeMillis();
        for (List<Key> r : rows) for (Key k : r) { k.fromDx = dir * getWidth() * 0.22f; k.fromDy = down * rowH * 0.7f; k.movedAt = now; }
        invalidate();
    }

    private void up(int id, float x, float y, boolean cancel) {
        Ptr p = ptrs.get(id);
        if (p == null) return;
        ptrs.remove(id);
        cancelLong(p);
        if (p.repeatRun != null) h.removeCallbacks(p.repeatRun);
        if (!cancel) {
            if (p.lang) {
                pressedDig = pressedTash = -1;
                edgeSwitch(p, y);
            } else if (p.region != 0 && p.alts != null) {
                pickAlt(p, p.hold);
                pressedTash = pressedDig = -1;
            } else if (p.glide == G_CURSOR) {
                refreshAfterCursor();
            } else if (p.glide == G_WORD) {
                float len = 0;
                for (int i = 1; i < p.gn; i++) len += Math.hypot(p.gx[i] - p.gx[i - 1], p.gy[i] - p.gy[i - 1]);
                Key last = keyAt(x, y);
                // سحبة قصيرة إلى الحرف المجاور: تصحيح للمسة، لا كلمة
                if (len < 1.5f * p.first.r.width()) { if (last != null && last.isLetter()) fire(last); }
                else svc.onGlide(p.gx, p.gy, p.gn, letterCenters(), p.first.r.width(), shift > 0 && !arabic);
            } else if (p.mic) {
                if (holdMic) endHold();
                else if (toolRects[slotOf(T_MIC)].contains(x, y)) micTap(p.micWasOn);
                pressedTool = -1;
            } else if (p.region == 1 && p.resizing) {
                svc.saveScale(scale);
            } else if (p.region == 1) {
                int t = slotTool(indexIn(toolRects, x, y));
                if (moveTool >= 0 && !p.longFired) toolTap(t);
                else if (t >= 0 && t == pressedTool && !p.longFired) svc.onTool(t, false);
                pressedTool = -1;
            } else if (p.region == 2) {
                if (p.longFired) { /* فُتحت قائمة التطبيقات */ }
                else if (listening) svc.stopListening();
                else if (moving() && !menuOpen && pressedSugg > -2 && x > appRect.right && x < dotsRect.left) cancelMove();
                else if (pressedSugg == -5) {
                    if (appRect.contains(x, y)) {
                        if (menuOpen && appMenu) menuOpen = appMenu = false;
                        else if (apps.isEmpty()) svc.chooseApps();
                        else svc.launchApp(apps.get(0));
                    }
                } else if (menuOpen && appMenu && pressedSugg >= 10) {
                    int m = chipAt(x, y);
                    if (10 + m == pressedSugg) {
                        menuOpen = appMenu = false;
                        if (m < apps.size()) svc.launchApp(apps.get(m)); else svc.chooseApps();
                    }
                } else {
                    appMenu = false;
                    if (pressedSugg == -4 && layRect.contains(x, y)) {
                        // أنماط الترتيب: ويندوز، آيفون، أندرويد، أبجدي، وللإنجليزية QWERTY وغيرها
                        boolean open = !(menuOpen && layoutMenu);
                        menuOpen = layoutMenu = open;
                        fontMenu = themeMenu = false;
                    } else if (pressedSugg == -2 && dotsRect.contains(x, y)) {
                        menuOpen = !menuOpen;
                        fontMenu = themeMenu = layoutMenu = false;
                    } else if (!menuOpen && svc.isSpeaking() && speakRect.contains(x, y)) {
                        svc.toggleSpeak();
                    } else if (menuOpen) {
                        int m = chipAt(x, y);
                        if (m >= 0 && 10 + m == pressedSugg) {
                            if (layoutMenu) { menuOpen = layoutMenu = false; chooseLayout(m); }
                            else if (themeMenu) { menuOpen = themeMenu = false; svc.setThemeId(Theme.ALL[m].id); }
                            else if (MENU_EXTRA[m] == -3) { if (!svc.isSpeaking()) menuOpen = false; svc.toggleSpeak(); if (!svc.isSpeaking()) menuOpen = false; }
                            else if (fontMenu) { menuOpen = fontMenu = false; svc.setFont(FONT_IDS[m]); }
                            else if (MENU_EXTRA[m] == -1) fontMenu = true;
                            else if (MENU_EXTRA[m] == -2) themeMenu = true;
                            else { menuOpen = false; svc.setExtra(MENU_EXTRA[m]); }
                        }
                    } else {
                        int s = indexIn(suggRects, x, y);
                        if (s >= 0 && s == pressedSugg && s < suggestions.size()) {
                            if (mode == MODE_HAND) svc.onHandPick(suggestions.get(s));
                            else svc.onSuggestion(suggestions.get(s));
                        }
                    }
                }
                pressedSugg = -1;
            } else if (p.region == 3) {
                int t = indexIn(tashRects, x, y);
                if (!p.longFired && t >= 0 && t == pressedTash && t < markKeys.length) capTap(markKeys[t]);
                pressedTash = -1;
            } else if (p.region == 4) {
                int t = indexIn(digRects, x, y);
                if (!p.longFired && t >= 0 && t == pressedDig && t < digKeys.length) capTap(digKeys[t]);
                pressedDig = -1;
            } else if (p.region == 5) {
                if (id == boardPtr && curStroke != null) {
                    strokes.add(curStroke);
                    curStroke = null;
                    boardPtr = -1;
                    // بعد توقف قصير عن الكتابة تتحول الكلمة إلى نص
                    h.removeCallbacks(handRun);
                    h.postDelayed(handRun, HAND_PAUSE);
                }
            } else if (p.key != null && moving() && !p.longFired) {
                moveTap(keyAt(x, y) == p.key ? p.key : null);
            } else if (p.key != null) {
                if (p.alts != null) pickAlt(p, p.key);
                else if (p.longFired && !p.moved && p.key.code == Layouts.SHAPES && moveSrc != p.key) {
                    svc.onText("@.com");
                } else if (!p.longFired && !p.moved && p.key.code != Layouts.DEL) {
                    if (p.key.split && p.downY > p.key.r.centerY()) svc.hideKeyboard();
                    else if (p.key.code == CLIP && x < p.key.r.left + 34 * dp) svc.onClipPin(p.key.arg);
                    else fire(p.key);
                }
            }
        } else {
            pressedTool = pressedSugg = pressedTash = pressedDig = -1;
            if (p.region == 5 && id == boardPtr) { curStroke = null; boardPtr = -1; }
            if (p.glide == G_CURSOR) svc.cursorEnd();
            if (p.mic) endHold();
        }
        release(p);
        if (popupOwner == p) popupOwner = null;
        invalidate();
    }

    private void refreshAfterCursor() { svc.cursorEnd(); }

    private void pickAlt(Ptr p, Key k) {
        String s = p.alts[p.altSel];
        if (Layouts.LAYOUT_KEY.equals(s)) {
            // رمز ⌨ يفتح أنماط ترتيب الحروف في شريط الاقتراحات
            menuOpen = layoutMenu = true;
            fontMenu = themeMenu = false;
        } else if (k.code == Layouts.PHRASE) {
            if (Phrases.EDIT.equals(s)) svc.editPhrase(k.arg); else svc.onPhrase(s);
        } else svc.onText(shift > 0 && !arabic ? s.toUpperCase() : s);
    }

    /** لمسة على رقم أو حركة أو همزة، أو على حرف نُقل إلى صفها. */
    private void capTap(Key k) {
        if (moving()) moveTap(k);
        else if (Caps.LANG_ID.equals(k.home)) { svc.swipeLanguage(); slideIn(0, 1); }
        else svc.onText(shift > 0 && !arabic ? k.text.toUpperCase() : k.text);
    }

    private void fire(Key k) {
        if (k.code == Layouts.SHIFT) {
            long now = SystemClock.uptimeMillis();
            // ضغطتان متتاليتان تثبّتان الحروف الكبيرة، أيًّا كانت حال السهم قبلهما
            // (في أول الجملة يكون مفعّلًا تلقائيًا، فكانت الضغطتان تعيدانه حرفًا واحدًا)
            if (shift == 2) {
                shift = 0;
                lastShiftTap = 0;
                svc.shiftUnlocked(); // ضغطة واحدة: عودة إلى القواعد المعتادة
            } else if (now - lastShiftTap < 450) {
                shift = 2;
                lastShiftTap = 0;
            } else {
                shift = shift == 0 ? 1 : 0;
                lastShiftTap = now;
            }
            invalidate();
            return;
        }
        if (k.code == Layouts.PREV || k.code == Layouts.NEXT) {
            int d = k.code == Layouts.NEXT ? 1 : -1;
            if (mode == MODE_EMOJI) {
                int pages = (Layouts.EMOJIS[emojiCat].length + 23) / 24;
                emojiPage = (emojiPage + d + pages) % pages;
            } else {
                int pages = Math.max(1, (svc.clips().all().size() + 5) / 6);
                clipPage = (clipPage + d + pages) % pages;
            }
            rebuild();
            return;
        }
        if (k.code == Layouts.CAT) { emojiCat = k.arg; emojiPage = 0; rebuild(); return; }
        if (k.code == 1 || k.code == Layouts.HOST) return;
        svc.onKey(k, k.text != null && k.text.length() == 1 && shift > 0 && !arabic ? k.text.toUpperCase() : k.text);
    }

    private void cancelLong(Ptr p) {
        if (p.longRun != null) { h.removeCallbacks(p.longRun); p.longRun = null; }
        if (p.moveRun != null) { h.removeCallbacks(p.moveRun); p.moveRun = null; }
    }

    private void release(Ptr p) {
        if (p.key != null) {
            p.key.down = false;
            p.key.releasedAt = SystemClock.uptimeMillis();
        }
        if (p.repeatRun != null) h.removeCallbacks(p.repeatRun);
        cancelLong(p);
    }

    void resetTouches() {
        // كتابة الكلام قد تجعل التطبيق يعيد فتح الحقل: الإصبع على المايك لا يُنسى، وإلا لم يتوقف برفعه
        for (int i = ptrs.size() - 1; i >= 0; i--) {
            if (holdMic && ptrs.valueAt(i).mic) continue;
            release(ptrs.valueAt(i));
            ptrs.removeAt(i);
        }
        popupOwner = null;
        pressedTool = pressedSugg = pressedTash = pressedDig = -1;
        curStroke = null;
        boardPtr = -1;
    }
}
