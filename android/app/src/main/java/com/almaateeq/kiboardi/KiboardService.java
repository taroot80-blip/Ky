package com.almaateeq.kiboardi;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import com.almaateeq.kiboardi.Layouts.Key;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** خدمة لوحة المفاتيح: تستقبل اللمسات من KeyboardView وتكتب في التطبيق المفتوح. */
public final class KiboardService extends InputMethodService {
    private KeyboardView view;
    private Words words;
    private ClipStore clips;
    private ClipboardManager cm;
    private SpeechRecognizer recognizer;
    private boolean micOn;
    private CloudVoice cloud; // صوت Google الدقيق (النسخة الشخصية فقط)
    private final Runnable relisten = this::listenOnce;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean privateField, noSuggest, capSentences;
    private boolean autoSpaced;
    private long lastSpaceAt, seenForget;
    private final Runnable suggestTask = this::refreshSuggestions;

    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = () -> {
        if (!Prefs.get(this, Prefs.CLIPS)) return;
        try {
            ClipData d = cm.getPrimaryClip();
            // ما يعلّمه أندرويد أو التطبيق نصًا حساسًا (كلمات السر ورموز الدخول) لا يُحفظ في السجل
            if (d != null && d.getDescription() != null && d.getDescription().getExtras() != null
                    && d.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE", false)) return;
            if (d != null && d.getItemCount() > 0) {
                CharSequence t = d.getItemAt(0).coerceToText(this);
                if (t != null) clips.add(t.toString());
            }
        } catch (Exception ignored) {
        }
    };

    ClipStore clips() { return clips; }

    @Override
    public void onCreate() {
        super.onCreate();
        I18n.init(this);
        Prefs.migrate(this);
        words = Words.get(this);
        clips = new ClipStore(this);
        seenForget = Prefs.of(this).getLong("forget", 0);
        cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.addPrimaryClipChangedListener(clipListener);
        FloatService.startIfEnabled(this);
    }

    @Override
    public void onDestroy() {
        if (cm != null) cm.removePrimaryClipChangedListener(clipListener);
        if (cloud != null) { cloud.stop(); cloud = null; }
        destroyRecognizer();
        hand.close();
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        bg.shutdown();
        words.save();
        super.onDestroy();
    }

    private boolean locked;

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this);
        locked = false;
        return wrap(view);
    }

    @Override
    public boolean onEvaluateFullscreenMode() { return false; }

    /** طلب إظهار اللوحة: من النتوء العائم أو من زر «رجوع إلى الكتابة» في الإعدادات. */
    static final String SHOW_REQ = "show_req";

    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        long req = Prefs.of(this).getLong(SHOW_REQ, 0);
        if (req == 0) return;
        if (System.currentTimeMillis() - req < 10000 && attribute != null
                && (attribute.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_NULL) {
            Prefs.of(this).edit().putLong(SHOW_REQ, 0).apply();
            if (Build.VERSION.SDK_INT >= 28) h.postDelayed(() -> { try { requestShowSelf(0); } catch (Exception ignored) {} }, 120);
        } else if (System.currentTimeMillis() - req >= 10000) {
            Prefs.of(this).edit().putLong(SHOW_REQ, 0).apply();
        }
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        lastEditAt = SystemClock.uptimeMillis();
        selEnd = info.initialSelEnd;
        undoFrom = lastGlide = null;
        dropComposing();
        watchOutside();
        // انتهت التجربة دون شراء: تظهر بطاقة الشراء مكان الحروف، مع زر للانتقال إلى لوحة أخرى
        if (!Unlock.active(this)) { if (!locked) { locked = true; setInputView(Paywall.keyboardCard(this)); } return; }
        if (locked) { locked = false; view = new KeyboardView(this); setInputView(wrap(view)); }
        if (!restarting) FloatService.startIfEnabled(this);
        if (view == null) return;
        long f = Prefs.of(this).getLong("forget", 0);
        if (f != seenForget) { seenForget = f; words.forgetAll(); }
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        int var = info.inputType & InputType.TYPE_MASK_VARIATION;
        int flags = info.inputType & InputType.TYPE_MASK_FLAGS;
        privateField = cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
        noSuggest = privateField || (flags & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
                || var == InputType.TYPE_TEXT_VARIATION_URI || var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        rawField = cls != InputType.TYPE_CLASS_TEXT && cls != InputType.TYPE_NULL
                || cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_URI || var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        pendShape = 0;
        askDir = false;
        webField = cls == InputType.TYPE_CLASS_TEXT && var == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
        fieldId = info.packageName + ":" + info.fieldId;
        fieldRtl = DIRS.get(fieldId);
        if (fieldRtl == null && Brackets.firstRtl(info.hintText)) fieldRtl = true; // تلميح الحقل عربي، فواجهة التطبيق من اليمين
        capSentences = (flags & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0;
        view.resetTouches();
        if (!restarting) view.dropMove();
        view.numericOnly = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME;
        view.arabic = Prefs.arabic(this);
        view.extra = Prefs.of(this).getInt("extra", Prefs.get(this, Prefs.TASHKEEL) ? 1 : 0);
        if (view.extra > 2) view.extra = 0; // صف الأرقام صار ثابتًا فوق اللوحة
        view.digitsArabic = digitsArabic(view.arabic);
        view.menuOpen = false;
        view.fontMenu = false;
        view.themeMenu = false;
        view.refreshApps();
        view.refreshUserFont();
        String font = Prefs.of(this).getString("font", "tajawal");
        if ("user".equals(font)) font = "u:user.otf"; // من النسخة 1.5
        view.setFont(font);
        view.tall = Prefs.get(this, Prefs.TALL);
        view.scale = Prefs.of(this).getFloat("scale", 1f);
        view.symbols = false;
        view.shapes = false;
        view.moreSymbols = false;
        view.mode = KeyboardView.MODE_KEYS;
        view.setTheme(Theme.current(this));
        if (!restarting) view.folded = false;
        view.enterLabel = enterLabel(info);
        view.rebuild();
        updateShift();
        refreshSuggestions();
        if (!restarting) { view.playIntro(); view.coach(); }
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        super.onFinishInputView(finishing);
        if (view != null) view.holdMic = false;
        stopListening();
        hideBoardAd();
        if (speaking) stopSpeak(); // لا تبقى القراءة بعد إغلاق اللوحة
        words.save();
        Review.save(this);
    }

    private String enterLabel(EditorInfo info) {
        if ((info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) return null;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return null;
        switch (info.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_GO: return I18n.t("انتقال", "Go");
            case EditorInfo.IME_ACTION_SEARCH: return I18n.t("بحث", "Search");
            case EditorInfo.IME_ACTION_SEND: return I18n.t("إرسال", "Send");
            case EditorInfo.IME_ACTION_NEXT: return I18n.t("التالي", "Next");
            case EditorInfo.IME_ACTION_DONE: return I18n.t("تم", "Done");
            case EditorInfo.IME_ACTION_PREVIOUS: return I18n.t("السابق", "Back");
            default: return null;
        }
    }

    @Override
    public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        lastEditAt = SystemClock.uptimeMillis();
        selEnd = ne;
        // أي كتابة بعد القوس، باقتراح أو صوت أو لصق، قد تقلب اتجاه السطر
        if (pendShape != 0 && !pendSettled && ns == ne) { InputConnection c = getCurrentInputConnection(); if (c != null) settleBracket(c); }
        h.removeCallbacks(suggestTask);
        h.postDelayed(suggestTask, 60);
    }

    // ———————————————————— ردود الفعل ————————————————————

    void feedback(View v) {
        if (Prefs.get(this, Prefs.VIBRATE))
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        if (Prefs.get(this, Prefs.SOUND)) {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.5f);
        }
    }

    // ———————————————————— المفاتيح ————————————————————

    void onKey(Key k, String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        switch (k.code) {
            case Layouts.SPACE: space(ic); return;
            case Layouts.ENTER: enter(ic); return;
            case Layouts.SYM: view.symbols = true; view.shapes = true; view.moreSymbols = false; view.rebuild(); return;
            case Layouts.SHAPES: view.symbols = true; view.shapes = true; view.moreSymbols = false; view.rebuild(); return;
            case Layouts.MORE: view.moreSymbols = !view.moreSymbols; view.rebuild(); return;
            case Layouts.ABC:
                if (view.mode == KeyboardView.MODE_HAND) { view.symbols = false; closeHand(); return; }
                toLetters();
                view.rebuild();
                refreshSuggestions();
                return;
            case Layouts.LANG:
                setLanguage(!view.arabic, true);
                return;
            case Layouts.EMOJI:
                view.closeMenu();
                if (view.mode == KeyboardView.MODE_EMOJI) { toLetters(); view.rebuild(); refreshSuggestions(); return; }
                toLetters();
                view.openMode(KeyboardView.MODE_EMOJI);
                return;
            case Layouts.SWITCH: onLongSpace(); return;
            case Layouts.PHRASE: onPhrase(text); return;
            case Layouts.HOST: return; // الخانة الفارغة لا تكتب شيئًا
            case Layouts.CLEAR:
                clips.clear(); view.clipPage = 0; view.rebuild(); view.flash(I18n.t("مُسحت الحافظة", "Clipboard cleared")); return;
            case KeyboardView.CLIP: ic.commitText(text, 1); view.flash(I18n.t("لُصق ✓", "Pasted ✓")); return;
            default: break;
        }
        if (text == null) return;
        onText(text);
        // زر ‎@.com‎ في صفحة الأشكال يكتب ثم يعيد لوحة الحروف (العربية أو الإنجليزية)
        if ("@.com".equals(text) && view.symbols && view.shapes) {
            view.symbols = false; view.shapes = false; view.moreSymbols = false; view.rebuild();
            refreshSuggestions();
        }
    }

    /** عبارة من صف العبارات: تُفصل عن الكلمة التي قبلها بمسافة. */
    void onPhrase(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || TextUtils.isEmpty(s)) return;
        CharSequence b = ic.getTextBeforeCursor(1, 0);
        boolean sp = b != null && b.length() == 1 && Words.isWordChar(b.charAt(0)) && !"﴾".equals(s);
        undoFrom = null;
        autoSpaced = false;
        ic.commitText((sp ? " " : "") + s, 1);
    }

    /** زر التطبيقات: يشغّل التطبيق المختار مباشرة. */
    void launchApp(String pkg) {
        if (view.listening) stopListening();
        words.save();
        if (!Apps.launch(this, pkg)) view.flash(I18n.t("تعذّر فتح التطبيق؛ اضغط الزر مطوّلًا لتغييره", "Couldn’t open the app; hold the button to change it"));
    }

    void chooseApps() {
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_FROM_KB, true).putExtra(MainActivity.EXTRA_APPS, true));
    }

    /** يفتح الإعدادات على خانة العبارة لتبديلها. */
    void editPhrase(int i) {
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_FROM_KB, true).putExtra(MainActivity.EXTRA_PHRASE, i));
    }

    /** كتابة حرف أو رمز أو علامة تشكيل. */
    void onText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        undoFrom = null;
        final char shape = text.length() == 1 && Brackets.is(text.charAt(0)) ? text.charAt(0) : 0;
        if (shape != 0 && !rawField && (view.arabic || ic.getTextBeforeCursor(1, 0) != null)) text = bracket(ic, shape);
        String[] done = null;
        boolean punct = text.length() == 1 && ".,،؛;:!?؟)".indexOf(text.charAt(0)) >= 0;
        if (punct) {
            done = currentWords(ic);
            if (autoSpaced) {
                CharSequence before = ic.getTextBeforeCursor(1, 0);
                if (before != null && " ".contentEquals(before)) ic.deleteSurroundingText(1, 0);
            }
        }
        ic.commitText(text, 1);
        if (done != null) afterWord(done, text);
        if (shape == 0) settleBracket(ic); else if (!rawField) askDirection(ic);
        autoSpaced = false;
        if (view.shift == 1) { view.shift = 0; view.invalidate(); }
        if (punct) updateShift();
        if (view.symbols && !view.shapes && view.mode == KeyboardView.MODE_KEYS && !view.numericOnly && "'".equals(text)) {
            view.symbols = false; view.rebuild();
        }
    }

    // ———————————————————— الأقواس ————————————————————

    /** حقل يُحفظ فيه القوس كما هو على الزر: كلمة السر والرابط والبريد والأرقام. */
    private boolean rawField;
    /** آخر قوس كُتب ولم يُكتب قرينه بعد: شكله على الزر، وهل ثبت شكله بعد أول حرف يليه. */
    private char pendShape;
    private boolean pendSettled, pendOpen;
    private int pendAt; // موضعه في فقرته، فلا يُمس قوس آخر

    /** اتجاه السطر الخالي من الحروف في هذا الحقل كما يرسمه التطبيق نفسه؛ null ما لم يُعرف. */
    private Boolean fieldRtl;
    private static final java.util.Map<String, Boolean> DIRS = new java.util.HashMap<>();
    private String fieldId;
    private boolean webField, askDir;

    /** اتجاه الفقرة التي لا حرف فيها بعد: ما عُرف من التطبيق، وإلا فلوحة عربية أو هاتف واجهته من اليمين. */
    private boolean rtlDefault() {
        if (fieldRtl != null) return fieldRtl;
        return view.arabic || TextUtils.getLayoutDirectionFromLocale(java.util.Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL;
    }

    /** سطر من علامات فقط: يُسأل التطبيق عن اتجاهه، فقد تكون لغته غير لغة الهاتف. */
    private void askDirection(InputConnection ic) {
        if (!Brackets.neutral(line(ic))) return;
        askDir = true;
        try { ic.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE); } catch (Exception e) { askDir = false; }
    }

    private String line(InputConnection ic) {
        return Brackets.tailPara(str(ic.getTextBeforeCursor(4000, 0))) + Brackets.headPara(str(ic.getTextAfterCursor(300, 0)));
    }

    @Override
    public void onUpdateCursorAnchorInfo(CursorAnchorInfo info) {
        super.onUpdateCursorAnchorInfo(info);
        InputConnection ic = getCurrentInputConnection();
        if (!askDir || info == null || ic == null) return;
        askDir = false;
        int fl = info.getInsertionMarkerFlags();
        boolean rtl = (fl & CursorAnchorInfo.FLAG_IS_RTL) != 0;
        // صفحات الويب وبعض التطبيقات لا تذكر الاتجاه، فلا يُفهم سكوتها أنه من اليسار
        if (!rtl && (webField || fl == 0)) return;
        if (!Brackets.neutral(line(ic))) return;
        boolean was = rtlDefault();
        fieldRtl = rtl;
        DIRS.put(fieldId, rtl);
        String before = Brackets.tailPara(str(ic.getTextBeforeCursor(4000, 0)));
        if (was == rtl || pendShape == 0 || before.length() != pendAt + 1) return;
        char c = before.charAt(pendAt);
        if (!Brackets.is(c) || Brackets.shown(before, pendAt, rtl) == pendShape) return;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(1, 0);
        ic.commitText(String.valueOf(Brackets.mirror(c)), 1);
        ic.endBatchEdit();
    }

    private static String str(CharSequence c) { return c == null ? "" : c.toString(); }

    /** الحرف الذي يظهر بشكل الزر في موضع المؤشر، ومعه يُضبط القوس الأول إن كان هذا قرينه. */
    private String bracket(InputConnection ic, char shape) {
        CharSequence sel = ic.getSelectedText(0);
        String before = Brackets.tailPara(str(ic.getTextBeforeCursor(4000, 0)));
        String after = Brackets.headPara(str(ic.getTextAfterCursor(300, 0)));
        // قوسان يحيطان بكلام: يُكتبان فتحًا ثم إغلاقًا، فيحيطان به في الاتجاهين
        if (pendShape != 0 && Brackets.pairs(shape) && shape == Brackets.mirror(pendShape) && (sel == null || sel.length() == 0)) {
            int at = lastOf(before, shape);
            if (pendOpen && at >= 0 && Math.abs(at - pendAt) <= 3 && before.length() - at <= 200) {
                char o = Brackets.open(shape);
                pendShape = 0;
                if (before.charAt(at) != o) {
                    ic.beginBatchEdit();
                    ic.deleteSurroundingText(before.length() - at, 0);
                    ic.commitText(o + before.substring(at + 1), 1);
                    ic.endBatchEdit();
                }
                return String.valueOf(Brackets.mirror(o));
            }
        }
        pendShape = shape;
        pendSettled = false;
        pendAt = before.length();
        pendOpen = before.isEmpty() || !Words.isWordChar(before.charAt(before.length() - 1)) && !Character.isDigit(before.charAt(before.length() - 1));
        return String.valueOf(Brackets.pick(before, shape, after, rtlDefault()));
    }

    /** آخر موضع للقوس بأيٍّ من شكليه. */
    private static int lastOf(String s, char b) { return Math.max(s.lastIndexOf(b), s.lastIndexOf(Brackets.mirror(b))); }

    /** أول حرف بعد القوس قد يقلب اتجاه السطر، فيُعاد القوس إلى الشكل الذي ضُغط. */
    private void settleBracket(InputConnection ic) {
        if (pendShape == 0 || pendSettled || rawField) return;
        String before = Brackets.tailPara(str(ic.getTextBeforeCursor(4000, 0)));
        int at = lastOf(before, pendShape);
        if (at < 0 || Math.abs(at - pendAt) > 3) { pendShape = 0; return; }
        if (!Brackets.anyStrong(before.substring(at + 1))) return;
        pendSettled = true;
        String after = Brackets.headPara(str(ic.getTextAfterCursor(300, 0)));
        if (Brackets.shown(before + after, at, rtlDefault()) == pendShape) return;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(before.length() - at, 0);
        ic.commitText(Brackets.mirror(before.charAt(at)) + before.substring(at + 1), 1);
        ic.endBatchEdit();
    }

    private void space(InputConnection ic) {
        long now = SystemClock.uptimeMillis();
        CharSequence before = ic.getTextBeforeCursor(2, 0);
        // مسافتان متتاليتان تصيران نقطة ومسافة
        if (now - lastSpaceAt < 450 && before != null && before.length() == 2 && before.charAt(1) == ' '
                && Words.isWordChar(before.charAt(0))) {
            ic.deleteSurroundingText(1, 0);
            ic.commitText(". ", 1);
            lastSpaceAt = 0;
            autoSpaced = false;
            updateShift();
            return;
        }
        String[] w = currentWords(ic);
        undoFrom = null;
        String full = privateField ? null : Shortcuts.find(this, w[0]);
        if (full != null) {
            // اختصار: تُكتب عبارته كاملة، والمسح مباشرة بعدها يعيد ما كُتب
            ic.beginBatchEdit();
            ic.deleteSurroundingText(w[0].length(), 0);
            ic.commitText(full + " ", 1);
            ic.endBatchEdit();
            setUndo(w[0], full, false);
        } else {
            ic.commitText(" ", 1);
            afterWord(w, " ");
        }
        lastSpaceAt = now;
        autoSpaced = false;
        if (view.symbols && !view.numericOnly) { view.symbols = false; view.shapes = false; view.rebuild(); }
        updateShift();
    }

    private void enter(InputConnection ic) {
        learnLastWord(ic);
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei == null ? EditorInfo.IME_ACTION_NONE : ei.imeOptions & EditorInfo.IME_MASK_ACTION;
        if (view.enterLabel != null && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action);
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
        autoSpaced = false;
        pendShape = 0;
        updateShift();
    }

    void deleteOnce(boolean word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        autoSpaced = false;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) { ic.commitText("", 1); return; }
        if (!word && undoLast(ic)) return;
        if (word) {
            CharSequence b = ic.getTextBeforeCursor(48, 0);
            if (b == null || b.length() == 0) return;
            int i = b.length();
            while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
            while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
            int n = b.length() - i;
            ic.deleteSurroundingText(n == 0 ? 1 : n, 0);
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
        if (view.shift == 0) updateShift();
    }

    /** لا شيء قبل المؤشر ولا تحديد: الضغط المطوّل على المسح يبدأ نقل الزر بدل المسح. */
    boolean nothingToDelete() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return true;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) return false;
        CharSequence b = ic.getTextBeforeCursor(1, 0);
        return b == null || b.length() == 0;
    }

    void moveCursor(int dir) {
        sendDownUpKeyEvents(dir > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
    }

    /** يختار ما يظهر في الصف فوق الحروف، ويحفظه. */
    void setExtra(int e) {
        if (!view.arabic && (e == 1 || e == 2)) { view.flash(I18n.t("الحركات والهمزات في اللوحة العربية", "Diacritics and hamzas are on the Arabic keyboard")); return; }
        view.extra = e;
        Prefs.of(this).edit().putInt("extra", e).putBoolean(Prefs.TASHKEEL, e == 1).apply();
        view.rebuild();
    }

    /** اختيار الألوان من اللوحة نفسها: يثبت الشكل المختار ويوقف التبديل التلقائي. */
    void setThemeId(String id) {
        Prefs.of(this).edit().putString("theme", id).putBoolean(Prefs.AUTO_NIGHT, false).apply();
        view.setTheme(Theme.byId(id));
        view.flash(I18n.name(Theme.byId(id).name));
    }

    void setFont(String id) {
        Prefs.of(this).edit().putString("font", id).apply();
        view.setFont(id);
    }

    void saveScale(float s) { Prefs.of(this).edit().putFloat("scale", s).apply(); }

    /** زر اللغة في أسفل الشاشة (من أندرويد) يبدّل بين عربي وإنجليزي داخل كيبوردي نفسه. */
    @Override
    protected void onCurrentInputMethodSubtypeChanged(InputMethodSubtype st) {
        super.onCurrentInputMethodSubtypeChanged(st);
        if (view == null || st == null) return;
        String tag = st.getLanguageTag();
        if (tag == null || tag.isEmpty()) tag = st.getLocale();
        boolean ar = tag == null || !tag.startsWith("en");
        if (ar != view.arabic) setLanguage(ar, false);
    }

    /** السحب على العمود الأيمن أو الأيسر، وزر السهم في صف الحركات. */
    void swipeLanguage() { setLanguage(!view.arabic, true); }

    /** واجهة الحروف دائمًا، لا الأشكال ولا السبورة ولا الوجوه. */
    private void toLetters() {
        view.symbols = false; view.shapes = false; view.moreSymbols = false; view.numericOnly = false;
        if (view.mode == KeyboardView.MODE_HAND) { view.clearInk(); lastHand = null; handWrote = false; }
        view.mode = KeyboardView.MODE_KEYS;
    }

    private void setLanguage(boolean ar, boolean syncSystem) {
        view.arabic = ar;
        view.digitsArabic = digitsArabic(ar);
        toLetters();
        Prefs.setArabic(this, ar);
        view.shift = 0;
        view.rebuild();
        updateShift();
        refreshSuggestions();
        if (syncSystem) syncSubtype(ar);
    }

    /** يجعل لغة أندرويد المعروضة توافق لغة اللوحة، فلا يقفز زر النظام إلى لوحة أخرى قبل وقته. */
    private void syncSubtype(boolean ar) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm == null) return;
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (!info.getPackageName().equals(getPackageName())) continue;
                for (int i = 0; i < info.getSubtypeCount(); i++) {
                    InputMethodSubtype st = info.getSubtypeAt(i);
                    String tag = st.getLanguageTag();
                    if (tag == null || tag.isEmpty()) tag = st.getLocale();
                    boolean isEn = tag != null && tag.startsWith("en");
                    if (isEn != ar) { switchInputMethod(info.getId(), st); return; }
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** الأرقام في الصف العلوي: لكل لغة اختيارها، والضغط المطوّل على أي رقم يقلبها. */
    private boolean digitsArabic(boolean arabicBoard) {
        return Caps.digitsArabic(this, arabicBoard);
    }

    void flipDigits(boolean say) {
        boolean now = !view.digitsArabic;
        view.digitsArabic = now;
        Prefs.of(this).edit().putBoolean(view.arabic ? "dig_ar" : "dig_en", now).apply();
        view.rebuild();
        if (say) view.flash(now ? I18n.t("الأرقام عربية ١٢٣", "Arabic digits ١٢٣") : I18n.t("الأرقام إنجليزية 123", "English digits 123"));
    }

    /** النصف السفلي من مفتاح النقطة: يُنزل اللوحة ويخفيها. */
    void hideKeyboard() { requestHideSelf(0); }

    void onLongSpace() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    void onClipPin(int i) {
        boolean on = clips.togglePin(i);
        view.rebuild();
        view.flash(on ? I18n.t("ثُبّت النص ✓", "Text pinned ✓") : I18n.t("أُلغي التثبيت", "Unpinned"));
    }

    void onClipDelete(int i) {
        clips.remove(i);
        view.rebuild();
        view.flash(I18n.t("حُذف من الحافظة", "Deleted from the clipboard"));
    }

    /** بعد فك التثبيت: حرف كبير في أول الجملة وصغير في غيره. */
    void shiftUnlocked() { updateShift(); }

    private void updateShift() {
        if (view == null || view.arabic || view.shift == 2) return;
        InputConnection ic = getCurrentInputConnection();
        int caps = 0;
        if (ic != null && capSentences) {
            EditorInfo ei = getCurrentInputEditorInfo();
            caps = ic.getCursorCapsMode(ei == null ? 0 : ei.inputType);
        }
        int want = caps != 0 ? 1 : 0;
        if (view.shift != want) { view.shift = want; view.invalidate(); }
    }

    // ———————————————————— الاقتراحات والتعلّم ————————————————————

    /** الكلمة الجارية والكلمة التي قبلها. */
    private String[] currentWords(InputConnection ic) {
        CharSequence b = ic.getTextBeforeCursor(80, 0);
        if (b == null) return new String[]{"", "", ""};
        String s = b.toString();
        int i = s.length();
        while (i > 0 && Words.isWordChar(s.charAt(i - 1))) i--;
        String cur = s.substring(i);
        int j = i;
        while (j > 0 && s.charAt(j - 1) == ' ') j--;
        int k = j;
        while (k > 0 && Words.isWordChar(s.charAt(k - 1))) k--;
        String prev = j < i && j > k ? s.substring(k, j) : "";
        String prev2 = "";
        if (!prev.isEmpty()) {
            int a = k;
            while (a > 0 && s.charAt(a - 1) == ' ') a--;
            int b2 = a;
            while (b2 > 0 && Words.isWordChar(s.charAt(b2 - 1))) b2--;
            if (a < k && a > b2) prev2 = s.substring(b2, a);
        }
        return new String[]{cur, prev, prev2};
    }

    private void refreshSuggestions() {
        if (view == null) return;
        InputConnection ic = getCurrentInputConnection();
        if (view.mode == KeyboardView.MODE_HAND) return; // الشريط يعرض بدائل الكتابة اليدوية
        if (ic == null || noSuggest || view.mode != KeyboardView.MODE_KEYS || view.numericOnly) {
            view.setSuggestions(Collections.emptyList());
            return;
        }
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) { view.setSuggestions(Collections.emptyList()); return; }
        // بعد الكتابة بالسحب يبقى الشريط على بدائل الكلمة نفسها
        if (lastGlide != null) {
            if (endsWith(ic, lastGlide + " ")) return;
            lastGlide = null;
        }
        String[] w = currentWords(ic);
        boolean ar = w[0].isEmpty() ? view.arabic : Words.isArabic(w[0]);
        // الحساب في الخلفية، فلا تتأخر الكتابة؛ ولا تُعرض إلا نتيجة آخر طلب
        final int seq = ++suggestSeq;
        final String a = stripMarks(w[0]), b = stripMarks(w[1]), c = stripMarks(w[2]);
        run(() -> {
            if (seq != suggestSeq) return;
            List<String> r = words.suggest(a, b, c, ar);
            h.post(() -> { if (seq == suggestSeq && view != null && view.mode == KeyboardView.MODE_KEYS) view.setSuggestions(r); });
        });
    }

    private final java.util.concurrent.ExecutorService bg = java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile int suggestSeq;

    private void run(Runnable r) {
        try { bg.execute(r); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    private static boolean endsWith(InputConnection ic, String s) {
        CharSequence b = ic.getTextBeforeCursor(s.length(), 0);
        return b != null && s.contentEquals(b);
    }

    // ———————————————————— التصحيح التلقائي ————————————————————

    /** ما صُحّح آخر مرة: المسح مباشرة بعده يعيد undoFrom. */
    private String undoFrom, undoTo;
    private boolean undoTrust;

    private void setUndo(String from, String to, boolean trust) { undoFrom = from; undoTo = to; undoTrust = trust; }

    private boolean undoLast(InputConnection ic) {
        if (lastGlide != null) {
            // المسح بعد كلمة مكتوبة بالسحب يمسحها كاملة
            String g = lastGlide + " ";
            lastGlide = null;
            if (endsWith(ic, g)) { ic.deleteSurroundingText(g.length(), 0); return true; }
        }
        if (undoFrom == null) return false;
        String from = undoFrom, to = undoTo + " ";
        undoFrom = null;
        if (!endsWith(ic, to)) return false;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(to.length(), 0);
        ic.commitText(from + " ", 1);
        ic.endBatchEdit();
        if (undoTrust && canLearn()) words.trust(from); // أصرّ عليها، فلا تُصحّح مرة أخرى
        view.flash(I18n.t("أُعيدت «", "Restored “") + from + "»");
        return true;
    }

    /**
     * بعد انتهاء كلمة (sep ما كُتب بعدها): تُصحّح إن كان فيها خطأ واضح، ثم تُتعلّم.
     * الحساب في الخلفية، فإن سبق الكاتب وبدأ كلمة أخرى صُححت السابقة وبقي ما كتبه.
     */
    private void afterWord(String[] w, String sep) {
        Review.word();
        final String typed = w[0], word = stripMarks(typed), prev = stripMarks(w[1]), prev2 = stripMarks(w[2]);
        if (word.length() < 2 || privateField || noSuggest) return;
        final boolean fixOn = Prefs.get(this, Prefs.AUTOFIX) && word.equals(typed);
        run(() -> {
            final String fix = fixOn ? words.correct(word, prev, prev2) : null;
            h.post(() -> {
                boolean fixed = fix != null && applyFix(typed, fix, sep);
                if (canLearn()) words.learn(prev2, prev, fixed ? fix : word);
            });
        });
    }

    private boolean applyFix(String typed, String fix, String sep) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || privateField) return false;
        String mark = typed + sep;
        CharSequence cs = ic.getTextBeforeCursor(mark.length() + 14, 0);
        if (cs == null) return false;
        String b = cs.toString();
        int i = b.lastIndexOf(mark);
        if (i < 0 || i > 0 && Words.isWordChar(b.charAt(i - 1))) return false;
        String tail = b.substring(i + mark.length());
        for (int k = 0; k < tail.length(); k++) if (!Words.isWordChar(tail.charAt(k)) && tail.charAt(k) != ' ') return false;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(b.length() - i, 0);
        ic.commitText(fix + sep + tail, 1);
        ic.endBatchEdit();
        if (" ".equals(sep) && tail.isEmpty()) setUndo(typed, fix, true);
        view.flash(I18n.t("صُحّحت: ", "Corrected: ") + fix);
        return true;
    }

    // ———————————————————— الكتابة بالسحب المتصل ————————————————————

    private String lastGlide;

    void onGlide(float[] xs, float[] ys, int n, java.util.Map<Character, float[]> keys, float kw, boolean cap) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String[] w = currentWords(ic);
        // ما قبل السحبة: إن كانت كلمة غير مفصولة فهي السابقة
        final String prev = stripMarks(w[0].isEmpty() ? w[1] : w[0]), prev2 = stripMarks(w[0].isEmpty() ? w[2] : w[1]);
        final boolean ar = view.arabic, learnIt = canLearn();
        run(() -> {
            List<String> r = words.glide(xs, ys, n, keys, kw, prev, prev2, ar);
            h.post(() -> {
                InputConnection c = getCurrentInputConnection();
                if (c == null || view == null) return;
                if (r.isEmpty()) { view.flash(I18n.t("لم أتعرّف على الكلمة، اسحب على حروفها مرة أخرى", "I didn’t recognise the word; swipe over its letters again")); return; }
                if (cap) for (int i = 0; i < r.size(); i++) r.set(i, Character.toUpperCase(r.get(i).charAt(0)) + r.get(i).substring(1));
                CharSequence b = c.getTextBeforeCursor(1, 0);
                boolean sp = b != null && b.length() == 1 && Words.isWordChar(b.charAt(0));
                undoFrom = null;
                c.commitText((sp ? " " : "") + r.get(0) + " ", 1);
                settleBracket(c);
                lastGlide = r.get(0);
                autoSpaced = true;
                suggestSeq++;
                view.setSuggestions(new ArrayList<>(r.subList(1, r.size())));
                if (view.shift == 1) view.shift = 0;
                if (learnIt) words.learn(prev2, prev, r.get(0));
                updateShift();
            });
        });
    }

    // ———————————————————— تحريك المؤشر بالسحب على صف الحروف ————————————————————

    private int selEnd = -1, curBase, curPos, curFrom, curMax, curSteps;
    private String curText;
    private boolean curRtl;

    void cursorStart() {
        InputConnection ic = getCurrentInputConnection();
        curText = null;
        curSteps = 0;
        pendShape = 0;
        if (ic == null) return;
        ic.finishComposingText();
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0 && selEnd >= 0) ic.setSelection(selEnd, selEnd);
        CharSequence b = ic.getTextBeforeCursor(4000, 0), a = ic.getTextAfterCursor(4000, 0);
        if (b == null || a == null || selEnd < b.length()) return;
        curText = b.toString() + a;
        curBase = selEnd - b.length();
        curPos = curFrom = b.length();
        // لا يتحرك في الفراغ بعد آخر العبارة
        curMax = curText.length();
        while (curMax > 0 && Character.isWhitespace(curText.charAt(curMax - 1))) curMax--;
        int s = curText.lastIndexOf('\n', Math.max(0, curPos - 1)) + 1, e = curText.indexOf('\n', curPos);
        String par = curText.substring(Math.min(s, curPos), e < 0 ? curText.length() : e);
        curRtl = view.arabic;
        for (int i = 0; i < par.length(); i++) {
            char ch = par.charAt(i);
            if (Character.isLetter(ch)) { curRtl = Words.isArabic(String.valueOf(ch)); break; }
        }
    }

    /** steps: عدد الخطوات منذ بداية السحب، موجبة إلى اليمين. المؤشر يتبع اتجاه الإصبع على الشاشة. */
    void cursorBy(int steps) {
        int d = steps - curSteps;
        curSteps = steps;
        InputConnection ic = getCurrentInputConnection();
        if (d == 0 || ic == null) return;
        if (curText == null) {
            // التطبيق لا يعطي موضع المؤشر: أسهم الاتجاه، ولا نخرج عن النص
            CharSequence b = ic.getTextBeforeCursor(1, 0), a = ic.getTextAfterCursor(40, 0);
            boolean fwd = d > 0 != view.arabic;
            if (fwd ? a == null || a.toString().trim().isEmpty() : b == null || b.length() == 0) return;
            for (int i = Math.abs(d); i > 0; i--) moveCursor(d > 0 ? 1 : -1);
            return;
        }
        int p = curPos, dir = d > 0 != curRtl ? 1 : -1;
        for (int i = Math.abs(d); i > 0; i--) {
            if (dir > 0 ? p >= curMax : p <= 0) break;
            p += dir;
            // الرموز المركبة من وحدتين لا يقف المؤشر في وسطها
            if (p > 0 && p < curText.length() && Character.isLowSurrogate(curText.charAt(p))) p += dir;
        }
        if (p == curPos) return;
        curPos = p;
        ic.setSelection(curBase + p, curBase + p);
    }

    /** صار السحب كتابة كلمة: يعود المؤشر إلى مكانه. */
    void cursorCancel() {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null && curText != null && curPos != curFrom) ic.setSelection(curBase + curFrom, curBase + curFrom);
        curText = null;
    }

    void cursorEnd() { curText = null; undoFrom = null; refreshSuggestions(); }

    // ———————————————————— إخفاء اللوحة عند الضغط خارج الكتابة ————————————————————

    private long lastEditAt, outsideAt;
    private boolean watching;
    private final Runnable outsideCheck = () -> {
        // لم يتغير نص ولا مؤشر ولا حقل منذ الضغطة: كانت في مساحة لا كتابة فيها
        if (isInputViewShown() && lastEditAt < outsideAt && !(view != null && view.listening)) requestHideSelf(0);
    };

    /** نافذة اللوحة تُبلَّغ بكل ضغطة خارجها (دون موضعها ولا محتواها). */
    private void watchOutside() {
        if (watching || getWindow() == null) return;
        android.view.Window win = getWindow().getWindow();
        if (win == null || win.getCallback() == null) return;
        watching = true;
        win.addFlags(android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        final android.view.Window.Callback old = win.getCallback();
        win.setCallback((android.view.Window.Callback) java.lang.reflect.Proxy.newProxyInstance(getClassLoader(),
                new Class<?>[]{android.view.Window.Callback.class}, (proxy, m, args) -> {
                    if ("dispatchTouchEvent".equals(m.getName()) && args != null && args[0] instanceof android.view.MotionEvent
                            && ((android.view.MotionEvent) args[0]).getActionMasked() == android.view.MotionEvent.ACTION_OUTSIDE) onOutside();
                    try { return m.invoke(old, args); }
                    catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
                }));
    }

    private void onOutside() {
        if (!Prefs.get(this, Prefs.OUTSIDE)) return;
        outsideAt = SystemClock.uptimeMillis();
        h.removeCallbacks(outsideCheck);
        h.postDelayed(outsideCheck, 450);
    }

    /** ضغطة داخل حقل الكتابة نفسه، ولو لم يتحرك المؤشر. */
    @Override
    @SuppressWarnings("deprecation")
    public void onViewClicked(boolean focusChanged) {
        super.onViewClicked(focusChanged);
        lastEditAt = SystemClock.uptimeMillis();
    }

    private static String stripMarks(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'ً' && c <= 'ْ' || c == 'ـ' || c == 'ٰ') continue;
            b.append(c);
        }
        return b.toString();
    }

    void onSuggestion(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        undoFrom = null;
        if (lastGlide != null && endsWith(ic, lastGlide + " ")) {
            // بديل من بدائل السحب: يحل محل الكلمة المكتوبة
            ic.beginBatchEdit();
            ic.deleteSurroundingText(lastGlide.length() + 1, 0);
            ic.commitText(word + " ", 1);
            ic.endBatchEdit();
            autoSpaced = true;
            lastGlide = null;
            refreshSuggestions();
            return;
        }
        String[] w = currentWords(ic);
        ic.beginBatchEdit();
        if (!w[0].isEmpty()) ic.deleteSurroundingText(w[0].length(), 0);
        ic.commitText(word + " ", 1);
        ic.endBatchEdit();
        if (canLearn()) words.learn(stripMarks(w[2]), stripMarks(w[1]), stripMarks(word));
        autoSpaced = true;
        if (view.shift == 1) view.shift = 0;
        updateShift();
    }

    private boolean canLearn() { return !privateField && !noSuggest && Prefs.get(this, Prefs.LEARN); }

    private void learnLastWord(InputConnection ic) {
        if (!canLearn()) return;
        String[] w = currentWords(ic);
        String word = stripMarks(w[0]);
        if (word.length() >= 2) words.learn(stripMarks(w[2]), stripMarks(w[1]), word);
    }

    // ———————————————————— شريط الأدوات ————————————————————

    // ———————————————— قراءة النص بالصوت ————————————————
    private TextToSpeech tts;
    private boolean ttsReady, speaking;
    private String pendingSpeak;

    boolean isSpeaking() { return speaking; }

    private long lastStopTap;

    /** يوقف القراءة فورًا. */
    void stopSpeak() {
        if (tts != null) tts.stop();
        speaking = false;
        pendingSpeak = null;
        if (view != null) { view.flash(I18n.t("توقفت القراءة", "Reading stopped")); view.invalidate(); }
    }

    /**
     * زر «اقرأ»: لا تبدأ القراءة إلا بلمسة منك. وأثناء القراءة يوقفها الضغط على «اقرأ» مرتين متتاليتين،
     * واللمسة الواحدة تذكّرك بذلك فقط حتى لا تتوقف القراءة خطأً.
     */
    void toggleSpeak() {
        if (speaking) {
            long now = SystemClock.uptimeMillis();
            if (now - lastStopTap < 450) { lastStopTap = 0; stopSpeak(); }
            else { lastStopTap = now; if (view != null) view.flash(I18n.t("اضغط «اقرأ» مرتين لإيقاف القراءة", "Tap “Read” twice to stop reading")); }
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        String text;
        if (sel != null && sel.length() > 0) text = sel.toString();
        else {
            CharSequence b = ic.getTextBeforeCursor(4000, 0), a = ic.getTextAfterCursor(4000, 0);
            text = (b == null ? "" : b.toString()) + (a == null ? "" : a.toString());
        }
        text = text.trim();
        if (text.isEmpty()) { if (view != null) view.flash(I18n.t("لا يوجد نص لقراءته", "There is no text to read")); return; }
        if (tts == null) {
            pendingSpeak = text;
            tts = new TextToSpeech(this, st -> {
                ttsReady = st == TextToSpeech.SUCCESS;
                if (!ttsReady) { if (view != null) view.flash(I18n.t("القراءة بالصوت غير متاحة على هذا الهاتف", "Reading aloud isn’t available on this phone")); return; }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { speaking = true; post(); }
                    @Override public void onDone(String id) { speaking = false; post(); }
                    @Override public void onError(String id) { speaking = false; post(); }
                    private void post() { new Handler(Looper.getMainLooper()).post(() -> { if (view != null) view.invalidate(); }); }
                });
                if (pendingSpeak != null) { speakNow(pendingSpeak); pendingSpeak = null; }
            });
        } else if (ttsReady) speakNow(text);
    }

    private void speakNow(String text) {
        boolean ar = false;
        for (int i = 0; i < text.length() && i < 200; i++) {
            char c = text.charAt(i);
            if (c >= '\u0600' && c <= '\u06FF') { ar = true; break; }
        }
        java.util.Locale loc = ar ? new java.util.Locale("ar") : java.util.Locale.US;
        int r = tts.setLanguage(loc);
        if (ar && (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)) {
            if (view != null) view.flash(I18n.t("ثبّت الصوت العربي من إعدادات «تحويل النص إلى كلام» في الهاتف", "Install the Arabic voice from your phone’s text-to-speech settings"));
            try {
                Intent i = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) { }
            return;
        }
        speaking = true;
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kiboardi");
        if (view != null) view.flash(I18n.t("يقرأ النص… اضغط «اقرأ» مرتين لإيقافه", "Reading… tap “Read” twice to stop"));
    }

    void onTool(int t, boolean longPress) {
        InputConnection ic = getCurrentInputConnection();
        switch (t) {
            case KeyboardView.T_MIC:
                if (view.listening) stopListening(); else startListening();
                return;
            case KeyboardView.T_UNDO: ctrlKey(KeyEvent.KEYCODE_Z, false); return;
            case KeyboardView.T_REDO: ctrlKey(KeyEvent.KEYCODE_Z, true); return;
            case KeyboardView.T_COPY:
                if (ic == null) return;
                CharSequence sel = ic.getSelectedText(0);
                if (sel == null || sel.length() == 0) { view.flash(I18n.t("حدّد نصًا أولًا، أو اضغط زر التحديد", "Select some text first, or tap the select button")); return; }
                if (longPress) {
                    ic.performContextMenuAction(android.R.id.cut);
                    view.flash(I18n.t("قُصّ ✓", "Cut ✓"));
                } else {
                    ic.performContextMenuAction(android.R.id.copy);
                    view.flash(I18n.t("نُسخ ✓  (اضغط مطوّلًا للقص)", "Copied ✓  (hold to cut)"));
                }
                return;
            case KeyboardView.T_PASTE:
                if (longPress || view.mode == KeyboardView.MODE_CLIPS) {
                    // الضغط المطوّل على اللصق يفتح سجل الحافظة (كان له زر مستقل صار للكتابة اليدوية)
                    if (view.mode == KeyboardView.MODE_CLIPS) { view.mode = KeyboardView.MODE_KEYS; view.rebuild(); refreshSuggestions(); }
                    else if (!Prefs.get(this, Prefs.CLIPS)) view.flash(I18n.t("سجل الحافظة مطفأ من الإعدادات", "Clipboard history is off in the settings"));
                    else { view.clipPage = 0; view.openMode(KeyboardView.MODE_CLIPS); }
                    return;
                }
                if (ic == null) return;
                ic.performContextMenuAction(android.R.id.paste);
                return;
            case KeyboardView.T_SELECT:
                if (ic == null) return;
                ic.performContextMenuAction(android.R.id.selectAll);
                view.flash(I18n.t("حُدّد النص كله", "All text selected"));
                return;
            case KeyboardView.T_HAND:
                if (view.mode == KeyboardView.MODE_HAND) { closeHand(); return; }
                if (view.listening) stopListening();
                view.symbols = false; view.shapes = false;
                view.clearInk();
                view.setSuggestions(Collections.emptyList());
                view.openMode(KeyboardView.MODE_HAND);
                hand.prepare(view.arabic, handCb);
                if (hand.isReady()) view.flash(I18n.t("اكتب كلمة بإصبعك على السبورة", "Write a word on the board with your finger"));
                return;
            case KeyboardView.T_TASHKEEL:
                if (!view.arabic) { view.flash(I18n.t("التشكيل في اللوحة العربية", "Diacritics are on the Arabic keyboard")); return; }
                setExtra(view.extra == 1 ? 0 : 1);
                return;
            case KeyboardView.T_FOLD:
                view.toggleFold();
                return;
            case KeyboardView.T_SETTINGS:
                // من الترس: الإعدادات تعرض زر «رجوع إلى الكتابة» يعيدك إلى التطبيق واللوحة مفتوحة
                Intent i = new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(MainActivity.EXTRA_FROM_KB, true);
                startActivity(i);
                return;
            default: break;
        }
    }

    // ———————————————————— الكتابة بخط اليد ————————————————————

    private final Hand hand = new Hand();
    private String lastHand; // آخر كلمة كُتبت من السبورة، لتُستبدل إن اختير بديلها
    private final Hand.Callback handCb = new Hand.Callback() {
        @Override public void onStatus(String msg) { if (view != null) view.flash(msg); }
        @Override public void onResult(List<String> c) {
            if (view == null || view.mode != KeyboardView.MODE_HAND) return;
            if (c.isEmpty()) { view.flash(I18n.t("لم أتعرّف على الكتابة، اكتب مرة أخرى", "I didn’t recognise the writing; try again")); return; }
            commitHand(c.get(0));
            view.setSuggestions(c.size() > 1 ? new ArrayList<>(c.subList(1, c.size())) : Collections.emptyList());
        }
    };

    void recognizeInk(List<List<float[]>> strokes, float w, float hgt) {
        InputConnection ic = getCurrentInputConnection();
        CharSequence b = ic == null ? null : ic.getTextBeforeCursor(20, 0);
        hand.recognize(strokes, w, hgt, b == null ? "" : b.toString(), handCb);
    }

    private void commitHand(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(1, 0);
        boolean needSpace = before != null && before.length() == 1 && !Character.isWhitespace(before.charAt(0));
        String t = (needSpace ? " " : "") + word;
        ic.commitText(t, 1);
        lastHand = t;
        handWrote = true;
    }

    /** لمس بديل في الشريط: يحل محل آخر كلمة كتبتها السبورة. */
    void onHandPick(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.beginBatchEdit();
        if (lastHand != null) {
            CharSequence b = ic.getTextBeforeCursor(lastHand.length(), 0);
            if (b != null && lastHand.contentEquals(b)) {
                ic.deleteSurroundingText(lastHand.length(), 0);
                lastHand = lastHand.startsWith(" ") ? " " + word : word;
                ic.commitText(lastHand, 1);
                ic.endBatchEdit();
                view.setSuggestions(Collections.emptyList());
                return;
            }
        }
        commitHand(word);
        ic.endBatchEdit();
        view.setSuggestions(Collections.emptyList());
    }

    private void closeHand() {
        android.graphics.RectF br = new android.graphics.RectF(view.boardRect());
        boolean wrote = handWrote;
        handWrote = false;
        view.clearInk();
        view.mode = KeyboardView.MODE_KEYS;
        view.rebuild();
        lastHand = null;
        refreshSuggestions();
        if (wrote) showBoardAd(br);
    }

    // ———————————————————— إعلان السبورة (لايت فقط) ————————————————————

    private boolean handWrote;
    private android.widget.FrameLayout inputRoot, adLayer, adBox;
    private static long lastBoardAd;
    private static final long BOARD_AD_GAP = 2 * 60_000L; // لا يتكرر أكثر من مرة كل دقيقتين
    private final Runnable hideAd = this::hideBoardAd;

    private View wrap(KeyboardView v) {
        hideBoardAd();
        inputRoot = new android.widget.FrameLayout(this);
        inputRoot.addView(v, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return inputRoot;
    }

    /** بعد الانصراف عن السبورة يظهر إعلان في البقعة نفسها، ويُغلق بزر ✕ أو وحده بعد ثوانٍ. */
    private void showBoardAd(android.graphics.RectF r) {
        if (!Flavor.ADS || !BuildConfig.BOARD_AD || !Unlock.showAds(this) || inputRoot == null || adLayer != null) return;
        if (r.width() < 50 || r.height() < 50) return;
        long now = SystemClock.uptimeMillis();
        if (lastBoardAd != 0 && now - lastBoardAd < BOARD_AD_GAP) return;
        float d = getResources().getDisplayMetrics().density;
        android.widget.FrameLayout layer = new android.widget.FrameLayout(this);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xF21A120B);
        bg.setCornerRadius(14 * d);
        bg.setStroke((int) (1.5f * d), 0xFFF2B632);
        layer.setBackground(bg);
        layer.setClickable(true); // اللمس داخل البقعة لا يصل إلى الحروف تحتها
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        int padTop = (int) (26 * d);
        android.widget.FrameLayout.LayoutParams blp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        blp.topMargin = padTop;
        layer.addView(box, blp);
        android.widget.TextView close = new android.widget.TextView(this);
        close.setText(I18n.t("✕  متابعة الكتابة", "✕  Continue writing"));
        close.setTextColor(0xFF1A120B);
        close.setTextSize(13);
        close.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable cb = new android.graphics.drawable.GradientDrawable();
        cb.setColor(0xFFF2B632);
        cb.setCornerRadius(12 * d);
        close.setBackground(cb);
        close.setPadding((int) (10 * d), 0, (int) (10 * d), 0);
        close.setOnClickListener(x -> hideBoardAd());
        android.widget.FrameLayout.LayoutParams clp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (24 * d), Gravity.TOP | Gravity.RIGHT);
        clp.topMargin = (int) (2 * d);
        clp.rightMargin = (int) (6 * d);
        layer.addView(close, clp);
        int wDp = (int) (r.width() / d) - 8, hDp = (int) ((r.height() - padTop) / d) - 4;
        if (!Ads.board(this, box, wDp, Math.max(50, hDp))) return;
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams((int) r.width(), (int) r.height());
        lp.leftMargin = (int) r.left;
        lp.topMargin = (int) r.top;
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        inputRoot.addView(layer, lp);
        adLayer = layer;
        adBox = box;
        lastBoardAd = now;
        layer.setAlpha(0f);
        layer.animate().alpha(1f).setDuration(220).start();
        h.removeCallbacks(hideAd);
        h.postDelayed(hideAd, 12_000);
    }

    private void hideBoardAd() {
        h.removeCallbacks(hideAd);
        if (adLayer == null) return;
        if (adBox != null) Ads.release(adBox);
        if (adLayer.getParent() instanceof ViewGroup) ((ViewGroup) adLayer.getParent()).removeView(adLayer);
        adLayer = null;
        adBox = null;
    }

    /** التراجع والإعادة: Ctrl+Z وCtrl+Shift+Z، وتفهمهما حقول الكتابة في أندرويد والمتصفحات. */
    private void ctrlKey(int code, boolean withShift) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (withShift) meta |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta));
    }

    // ———————————————————— الكتابة بالصوت ————————————————————

    /** يبدأ التسجيل، بالضغط المستمر أو مثبّتًا بضغطتين. */
    void micStart() { if (!view.listening) startListening(); }

    private void startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view.flash(I18n.t("اسمح للوحة باستخدام المايك أولًا", "Allow the keyboard to use the microphone first"));
            Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_ASK_MIC, true);
            startActivity(i);
            return;
        }
        if (CloudVoice.available() && !Prefs.get(this, Prefs.FAST_VOICE) && startCloud()) return;
        startFreeVoice();
    }

    /** الصوت المجاني من خدمة الهاتف (الأصل، والاحتياط إن تعذّر صوت Google). */
    private void startFreeVoice() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            if (!switchToVoiceIme()) view.flash(I18n.t("لا توجد خدمة تعرّف على الكلام في الهاتف", "This phone has no speech recognition service"));
            return;
        }
        // ضغطة جديدة قبل أن تنتهي السابقة: نثبّت ما كُتب منها ونبدأ من جديد، فلا يحل الجديد محله
        if (recognizer != null) { commitPartialIfAny(); destroyRecognizer(); }
        micOn = true;
        freeFails = 0;
        services = recognitionServices();
        svcIdx = 0;
        langIdx = 0;
        listenOnce();
    }

    // خدمات التعرّف على الكلام في الهاتف، وخدمة Google أولًا لأنها الأدق بالعربية
    private List<ComponentName> services = new ArrayList<>();
    private int svcIdx, langIdx, freeFails;
    private boolean readySeen;
    /** آخر نص جزئي ظهر؛ يُكتب إن انتهت الجولة بلا نتيجة نهائية (بعض الخدمات لا تعيدها بعد الإيقاف). */
    private String lastPartial;

    /** الكلام يظهر في الحقل نفسه كلمةً كلمة أثناء النطق، ثم يثبت عند اكتمال الجملة. */
    private boolean composing;

    private void showLive(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence b = composing ? null : ic.getTextBeforeCursor(1, 0);
        if (!composing) liveSpace = b != null && b.length() == 1 && !Character.isWhitespace(b.charAt(0));
        composing = true;
        ic.setComposingText((liveSpace ? " " : "") + s, 1);
    }
    private boolean liveSpace;

    private void dropComposing() { composing = false; lastPartial = null; }

    private void commitPartialIfAny() {
        String p = lastPartial;
        lastPartial = null;
        if (p != null && !p.trim().isEmpty()) commitSpoken(p.trim());
    }
    private static final String[][] LANGS = {{"ar-KW", "ar-SA", "ar"}, {"en-US", "en"}};

    private List<ComponentName> recognitionServices() {
        List<ComponentName> out = new ArrayList<>();
        try {
            List<ResolveInfo> l = getPackageManager().queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0);
            String[] prefer = {"com.google.android.googlequicksearchbox", "com.google.android.tts"};
            for (String pkg : prefer)
                for (ResolveInfo r : l)
                    if (r.serviceInfo != null && pkg.equals(r.serviceInfo.packageName))
                        out.add(new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name));
            for (ResolveInfo r : l) {
                if (r.serviceInfo == null) continue;
                ComponentName c = new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name);
                if (!out.contains(c)) out.add(c);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** الخدمة الحالية لا تعمل: ننتقل إلى التالية، وإن نفدت الخدمات نخبر المستخدم بالسبب. */
    private void nextServiceOr(int error) {
        destroyRecognizer();
        freeFails = 0;
        if (svcIdx + 1 < services.size()) {
            svcIdx++;
            view.setListening(true, "");
            h.postDelayed(relisten, 200);
            return;
        }
        micOn = false;
        view.setListening(false, null);
        String msg;
        switch (error) {
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: msg = I18n.t("الكتابة بالصوت تحتاج إنترنت", "Voice typing needs an internet connection"); break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: msg = I18n.t("اسمح لتطبيق Google باستخدام المايك من إعدادات الهاتف", "Allow the Google app to use the microphone in your phone’s settings"); break;
            case 12: case 13: msg = I18n.t("ثبّت العربية في «التعرّف على الكلام» من إعدادات Google", "Install Arabic under speech recognition in Google’s settings"); break;
            default: msg = I18n.t("تعذّر التعرف على الكلام (رمز ", "Speech recognition failed (code ") + error + ")"; break;
        }
        view.flash(msg);
    }

    /** صوت Google Cloud عبر وسيط الموقع: يسمع ويكتب حتى يُضغط الإيقاف. */
    private boolean startCloud() {
        final CloudVoice[] self = new CloudVoice[1];
        self[0] = new CloudVoice(view.arabic ? "ar-KW" : "en-US", new CloudVoice.Listener() {
            @Override public void onStatus(String text) {
                if (cloud == self[0] && view != null) view.setListening(true, text);
            }
            @Override public void onText(String text) {
                commitSpoken(text); // حتى بعد الإيقاف: ما قيل قبل الضغط يُكتب
            }
            @Override public void onNotice(String text) {
                if (view != null) view.flash(text);
            }
            @Override public void onFail(String reason) {
                if (cloud != self[0]) {
                    // بعد الإيقاف: لا نفتح المايك من جديد، لكن نخبره لماذا لم يُكتب ما قاله
                    if (view != null) view.flash("auth".equals(reason) ? I18n.t("رمز صوت Google غير صالح", "The Google voice key is not valid") : I18n.t("لم يُكتب الكلام: تعذّر الاتصال (", "Your speech wasn’t typed: connection failed (") + reason + ")");
                    return;
                }
                cloud = null;
                if (view != null) view.flash("mic".equals(reason) ? I18n.t("المايك محجوز لتطبيق آخر، فجرّبتُ الصوت المجاني", "Another app is using the microphone, so I tried the free voice")
                        : "empty".equals(reason) ? I18n.t("لم يرجع نص من صوت Google، فأكملتُ بالصوت المجاني", "Google voice returned no text, so I continued with the free voice")
                        : I18n.t("تعذّر صوت Google (", "Google voice failed (") + reason + I18n.t(")، فأكملتُ بالصوت المجاني", "), so I continued with the free voice"));
                startFreeVoice();
            }
        });
        cloud = self[0];
        if (!cloud.start()) { cloud = null; return false; }
        return true;
    }

    /**
     * جولة استماع واحدة. ما دام المايك مفتوحًا تبدأ جولة جديدة بعد كل جملة أو سكتة،
     * فيبقى يسمع ويكتب حتى يضغط المستخدم زر الإيقاف.
     */
    private void listenOnce() {
        if (!micOn) return;
        readySeen = false;
        lastPartial = null;
        if (recognizer != null) { listen(); return; }
        ComponentName comp = svcIdx < services.size() ? services.get(svcIdx) : null;
        try {
            recognizer = comp != null ? SpeechRecognizer.createSpeechRecognizer(this, comp)
                    : SpeechRecognizer.createSpeechRecognizer(this);
        } catch (Exception e) {
            nextServiceOr(SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { readySeen = true; if (micOn) view.setListening(true, I18n.t("🎙 أسمعك… تكلّم", "🎙 Listening… speak")); }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float v) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onError(int error) {
                commitPartialIfAny(); // ما ظهر جزئيًا قبل الخطأ أو الإيقاف لا يضيع
                if (!micOn) { destroyRecognizer(); view.setListening(false, null); return; }
                // اللغة غير مثبتة في الخدمة: نجرب صيغة أخرى للعربية، ثم خدمة أخرى
                if (error == 12 || error == 13) {
                    String[] ls = LANGS[view.arabic ? 0 : 1];
                    if (langIdx + 1 < ls.length) { langIdx++; destroyRecognizer(); h.postDelayed(relisten, 150); }
                    else { langIdx = 0; nextServiceOr(error); }
                    return;
                }
                // السكتة أو عدم فهم كلمة لا يوقف المايك: نعود للاستماع مباشرة
                if (readySeen && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                    freeFails = 0;
                    h.postDelayed(relisten, 50);
                    return;
                }
                // أخطاء سريعة متكررة قبل أن يبدأ السماع: كانت تُعاد بصمت فيبقى المايك يومض بلا كتابة
                if (++freeFails < 3 && (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT
                        || error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                    destroyRecognizer();
                    h.postDelayed(relisten, 400);
                    return;
                }
                if (error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && error != SpeechRecognizer.ERROR_NETWORK
                        && error != SpeechRecognizer.ERROR_NETWORK_TIMEOUT) { nextServiceOr(error); return; }
                micOn = false;
                view.setListening(false, null);
                String msg;
                switch (error) {
                    case SpeechRecognizer.ERROR_NO_MATCH:
                    case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: msg = I18n.t("لم أسمع كلامًا، جرّب مرة أخرى", "I didn’t hear anything; try again"); break;
                    case SpeechRecognizer.ERROR_NETWORK:
                    case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: msg = I18n.t("الكتابة بالصوت تحتاج إنترنت", "Voice typing needs an internet connection"); break;
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: msg = I18n.t("اسمح باستخدام المايك من الإعدادات", "Allow the microphone in the settings"); break;
                    default: msg = I18n.t("تعذّر التعرف على الكلام", "Speech recognition failed"); break;
                }
                view.flash(msg);
                destroyRecognizer();
            }
            @Override public void onResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty() && !TextUtils.isEmpty(r.get(0))) { lastPartial = null; commitSpoken(r.get(0)); }
                else commitPartialIfAny();
                freeFails = 0;
                // المتعرّف نفسه يبدأ الجملة التالية فورًا؛ كان يُغلق ويُنشأ من جديد فتضيع بداية الكلام
                if (micOn) { view.setListening(true, ""); h.post(relisten); }
                else { destroyRecognizer(); view.setListening(false, null); }
            }
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty() && !TextUtils.isEmpty(r.get(0))) {
                    if (!micOn && lastPartial == null) return;
                    lastPartial = r.get(0);
                    showLive(lastPartial);
                    view.setListening(micOn, micOn ? I18n.t("🎙 أكتب ما تقول… المس هنا للإيقاف", "🎙 Typing what you say… tap here to stop") : null);
                }
            }
            @Override public void onEvent(int t, Bundle b) {}
        });
        listen();
    }

    private void listen() {
        Intent in = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        in.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        String[] ls = LANGS[view.arabic ? 0 : 1];
        String lang = ls[Math.min(langIdx, ls.length - 1)];
        in.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        in.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        in.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        in.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        // مهلة أطول للسكوت قبل أن تُعدّ الجملة منتهية (تحترمها بعض خدمات الكلام)
        // كان هنا «أقل طول 15 ثانية»، فبعض الخدمات لا تعيد النص إلا بعد 15 ثانية أو لا تعيده أبدًا
        in.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L);
        in.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L);
        view.setListening(true, "");
        try {
            recognizer.startListening(in);
        } catch (Exception e) {
            nextServiceOr(SpeechRecognizer.ERROR_CLIENT);
        }
    }

    private void commitSpoken(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || TextUtils.isEmpty(s)) return;
        if (composing) {
            // يحل النص النهائي محل ما ظهر أثناء الكلام
            composing = false;
            ic.commitText((liveSpace ? " " : "") + s + " ", 1);
            return;
        }
        CharSequence before = ic.getTextBeforeCursor(1, 0);
        boolean needSpace = before != null && before.length() == 1 && !Character.isWhitespace(before.charAt(0));
        ic.commitText((needSpace ? " " : "") + s + " ", 1);
    }

    void stopListening() {
        if (cloud != null) { cloud.stop(); cloud = null; }
        micOn = false;
        h.removeCallbacks(relisten);
        if (recognizer != null) {
            final SpeechRecognizer r = recognizer;
            r.stopListening();
            // بعض خدمات الكلام لا تعيد شيئًا بعد الإيقاف: نكتب ما ظهر جزئيًا ونغلقها
            h.postDelayed(() -> { if (recognizer == r && !micOn) { commitPartialIfAny(); destroyRecognizer(); } }, 1500);
        }
        if (view != null && view.listening) view.setListening(false, null);
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try { recognizer.destroy(); } catch (Exception ignored) {}
            recognizer = null;
        }
    }

    /** إن لم تتوفر خدمة التعرف داخل اللوحة، ننتقل إلى لوحة الكتابة الصوتية في الهاتف. */
    private boolean switchToVoiceIme() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return false;
        for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
            for (InputMethodSubtype st : imm.getEnabledInputMethodSubtypeList(info, true)) {
                if ("voice".equals(st.getMode())) {
                    switchInputMethod(info.getId(), st);
                    return true;
                }
            }
        }
        return false;
    }
}
