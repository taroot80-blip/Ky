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
        words = new Words(this);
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
        capSentences = (flags & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0;
        view.resetTouches();
        view.numericOnly = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME;
        view.arabic = Prefs.arabic(this);
        view.extra = Prefs.of(this).getInt("extra", Prefs.get(this, Prefs.TASHKEEL) ? 1 : 0);
        if (view.extra > 2) view.extra = 0; // صف الأرقام صار ثابتًا فوق اللوحة
        view.digitsArabic = digitsArabic(view.arabic);
        view.menuOpen = false;
        view.fontMenu = false;
        view.themeMenu = false;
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
        if (!restarting) view.playIntro();
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        super.onFinishInputView(finishing);
        stopListening();
        hideBoardAd();
        if (speaking) stopSpeak(); // لا تبقى القراءة بعد إغلاق اللوحة
        words.save();
    }

    private String enterLabel(EditorInfo info) {
        if ((info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) return null;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return null;
        switch (info.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_GO: return "انتقال";
            case EditorInfo.IME_ACTION_SEARCH: return "بحث";
            case EditorInfo.IME_ACTION_SEND: return "إرسال";
            case EditorInfo.IME_ACTION_NEXT: return "التالي";
            case EditorInfo.IME_ACTION_DONE: return "تم";
            case EditorInfo.IME_ACTION_PREVIOUS: return "السابق";
            default: return null;
        }
    }

    @Override
    public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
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
            case Layouts.SYM: view.symbols = true; view.shapes = false; view.moreSymbols = false; view.rebuild(); return;
            case Layouts.SHAPES: view.symbols = true; view.shapes = true; view.moreSymbols = false; view.rebuild(); return;
            case Layouts.MORE: view.moreSymbols = !view.moreSymbols; view.rebuild(); return;
            case Layouts.ABC:
                if (view.mode == KeyboardView.MODE_HAND) { view.symbols = false; closeHand(); return; }
                view.symbols = false; view.shapes = false; view.moreSymbols = false; view.mode = KeyboardView.MODE_KEYS; view.rebuild();
                refreshSuggestions();
                return;
            case Layouts.LANG:
                setLanguage(!view.arabic, true);
                return;
            case Layouts.EMOJI: view.openMode(KeyboardView.MODE_EMOJI); return;
            case Layouts.SWITCH: onLongSpace(); return;
            case Layouts.HOST: return; // الخانة الفارغة لا تكتب شيئًا
            case Layouts.CLEAR:
                clips.clear(); view.clipPage = 0; view.rebuild(); view.flash("مُسحت الحافظة"); return;
            case KeyboardView.CLIP: ic.commitText(text, 1); view.flash("لُصق ✓"); return;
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

    /** كتابة حرف أو رمز أو علامة تشكيل. */
    void onText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        boolean punct = text.length() == 1 && ".,،؛;:!?؟)".indexOf(text.charAt(0)) >= 0;
        if (punct) {
            learnLastWord(ic);
            if (autoSpaced) {
                CharSequence before = ic.getTextBeforeCursor(1, 0);
                if (before != null && " ".contentEquals(before)) ic.deleteSurroundingText(1, 0);
            }
        }
        ic.commitText(text, 1);
        autoSpaced = false;
        if (view.shift == 1) { view.shift = 0; view.invalidate(); }
        if (punct) updateShift();
        if (view.symbols && !view.shapes && view.mode == KeyboardView.MODE_KEYS && !view.numericOnly && "'".equals(text)) {
            view.symbols = false; view.rebuild();
        }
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
        learnLastWord(ic);
        ic.commitText(" ", 1);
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
        updateShift();
    }

    void deleteOnce(boolean word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        autoSpaced = false;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) { ic.commitText("", 1); return; }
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
        if (!view.arabic && (e == 1 || e == 2)) { view.flash("الحركات والهمزات في اللوحة العربية"); return; }
        view.extra = e;
        Prefs.of(this).edit().putInt("extra", e).putBoolean(Prefs.TASHKEEL, e == 1).apply();
        view.rebuild();
    }

    /** اختيار الألوان من اللوحة نفسها: يثبت الشكل المختار ويوقف التبديل التلقائي. */
    void setThemeId(String id) {
        Prefs.of(this).edit().putString("theme", id).putBoolean(Prefs.AUTO_NIGHT, false).apply();
        view.setTheme(Theme.byId(id));
        view.flash(Theme.byId(id).name);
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

    private void setLanguage(boolean ar, boolean syncSystem) {
        view.arabic = ar;
        view.digitsArabic = digitsArabic(ar);
        if (view.mode == KeyboardView.MODE_HAND) { view.clearInk(); hand.prepare(ar, handCb); }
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
        return Prefs.of(this).getBoolean(arabicBoard ? "dig_ar" : "dig_en", arabicBoard);
    }

    void flipDigits() {
        boolean now = !view.digitsArabic;
        view.digitsArabic = now;
        Prefs.of(this).edit().putBoolean(view.arabic ? "dig_ar" : "dig_en", now).apply();
        view.invalidate();
        view.flash(now ? "الأرقام عربية ١٢٣" : "الأرقام إنجليزية 123");
    }

    /** النصف السفلي من مفتاح النقطة: يُنزل اللوحة ويخفيها. */
    void hideKeyboard() { requestHideSelf(0); }

    void onLongSpace() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    void onClipDelete(int i) {
        clips.remove(i);
        view.rebuild();
        view.flash("حُذف من الحافظة");
    }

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
        String[] w = currentWords(ic);
        boolean ar = w[0].isEmpty() ? view.arabic : Words.isArabic(w[0]);
        // بداية جملة: لا كلمة قبلها، أو قبلها علامة نهاية جملة
        List<String> s = words.suggest(stripMarks(w[0]), stripMarks(w[1]), stripMarks(w[2]), ar);
        view.setSuggestions(s);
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
        if (view != null) { view.flash("توقفت القراءة"); view.invalidate(); }
    }

    /**
     * زر «اقرأ»: لا تبدأ القراءة إلا بلمسة منك. وأثناء القراءة يوقفها الضغط على «اقرأ» مرتين متتاليتين،
     * واللمسة الواحدة تذكّرك بذلك فقط حتى لا تتوقف القراءة خطأً.
     */
    void toggleSpeak() {
        if (speaking) {
            long now = SystemClock.uptimeMillis();
            if (now - lastStopTap < 450) { lastStopTap = 0; stopSpeak(); }
            else { lastStopTap = now; if (view != null) view.flash("اضغط «اقرأ» مرتين لإيقاف القراءة"); }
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
        if (text.isEmpty()) { if (view != null) view.flash("لا يوجد نص لقراءته"); return; }
        if (tts == null) {
            pendingSpeak = text;
            tts = new TextToSpeech(this, st -> {
                ttsReady = st == TextToSpeech.SUCCESS;
                if (!ttsReady) { if (view != null) view.flash("القراءة بالصوت غير متاحة على هذا الهاتف"); return; }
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
            if (view != null) view.flash("ثبّت الصوت العربي من إعدادات «تحويل النص إلى كلام» في الهاتف");
            try {
                Intent i = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) { }
            return;
        }
        speaking = true;
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kiboardi");
        if (view != null) view.flash("يقرأ النص… اضغط «اقرأ» مرتين لإيقافه");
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
                if (sel == null || sel.length() == 0) { view.flash("حدّد نصًا أولًا، أو اضغط زر التحديد"); return; }
                if (longPress) {
                    ic.performContextMenuAction(android.R.id.cut);
                    view.flash("قُصّ ✓");
                } else {
                    ic.performContextMenuAction(android.R.id.copy);
                    view.flash("نُسخ ✓  (اضغط مطوّلًا للقص)");
                }
                return;
            case KeyboardView.T_PASTE:
                if (longPress || view.mode == KeyboardView.MODE_CLIPS) {
                    // الضغط المطوّل على اللصق يفتح سجل الحافظة (كان له زر مستقل صار للكتابة اليدوية)
                    if (view.mode == KeyboardView.MODE_CLIPS) { view.mode = KeyboardView.MODE_KEYS; view.rebuild(); refreshSuggestions(); }
                    else if (!Prefs.get(this, Prefs.CLIPS)) view.flash("سجل الحافظة مطفأ من الإعدادات");
                    else { view.clipPage = 0; view.openMode(KeyboardView.MODE_CLIPS); }
                    return;
                }
                if (ic == null) return;
                ic.performContextMenuAction(android.R.id.paste);
                return;
            case KeyboardView.T_SELECT:
                if (ic == null) return;
                ic.performContextMenuAction(android.R.id.selectAll);
                view.flash("حُدّد النص كله");
                return;
            case KeyboardView.T_HAND:
                if (view.mode == KeyboardView.MODE_HAND) { closeHand(); return; }
                if (view.listening) stopListening();
                view.symbols = false; view.shapes = false;
                view.clearInk();
                view.setSuggestions(Collections.emptyList());
                view.openMode(KeyboardView.MODE_HAND);
                hand.prepare(view.arabic, handCb);
                if (hand.isReady()) view.flash("اكتب كلمة بإصبعك على السبورة");
                return;
            case KeyboardView.T_TASHKEEL:
                if (!view.arabic) { view.flash("التشكيل في اللوحة العربية"); return; }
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
            if (c.isEmpty()) { view.flash("لم أتعرّف على الكتابة، اكتب مرة أخرى"); return; }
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
        close.setText("✕  متابعة الكتابة");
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

    private void startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view.flash("اسمح للوحة باستخدام المايك أولًا");
            Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_ASK_MIC, true);
            startActivity(i);
            return;
        }
        if (CloudVoice.available() && startCloud()) return;
        startFreeVoice();
    }

    /** الصوت المجاني من خدمة الهاتف (الأصل، والاحتياط إن تعذّر صوت Google). */
    private void startFreeVoice() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            if (!switchToVoiceIme()) view.flash("لا توجد خدمة تعرّف على الكلام في الهاتف");
            return;
        }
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
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: msg = "الكتابة بالصوت تحتاج إنترنت"; break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: msg = "اسمح لتطبيق Google باستخدام المايك من إعدادات الهاتف"; break;
            case 12: case 13: msg = "ثبّت العربية في «التعرّف على الكلام» من إعدادات Google"; break;
            default: msg = "تعذّر التعرف على الكلام (رمز " + error + ")"; break;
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
                    if (view != null) view.flash("auth".equals(reason) ? "رمز صوت Google غير صالح" : "لم يُكتب الكلام: تعذّر الاتصال (" + reason + ")");
                    return;
                }
                cloud = null;
                if (view != null) view.flash("mic".equals(reason) ? "المايك محجوز لتطبيق آخر، فجرّبتُ الصوت المجاني"
                        : "empty".equals(reason) ? "لم يرجع نص من صوت Google، فأكملتُ بالصوت المجاني"
                        : "تعذّر صوت Google (" + reason + ")، فأكملتُ بالصوت المجاني");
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
        destroyRecognizer();
        readySeen = false;
        lastPartial = null;
        ComponentName comp = svcIdx < services.size() ? services.get(svcIdx) : null;
        try {
            recognizer = comp != null ? SpeechRecognizer.createSpeechRecognizer(this, comp)
                    : SpeechRecognizer.createSpeechRecognizer(this);
        } catch (Exception e) {
            nextServiceOr(SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { readySeen = true; view.setListening(true, "🎙 أسمعك… تكلّم"); }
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
                    destroyRecognizer();
                    h.postDelayed(relisten, 150);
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
                    case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: msg = "لم أسمع كلامًا، جرّب مرة أخرى"; break;
                    case SpeechRecognizer.ERROR_NETWORK:
                    case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: msg = "الكتابة بالصوت تحتاج إنترنت"; break;
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: msg = "اسمح باستخدام المايك من الإعدادات"; break;
                    default: msg = "تعذّر التعرف على الكلام"; break;
                }
                view.flash(msg);
                destroyRecognizer();
            }
            @Override public void onResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty() && !TextUtils.isEmpty(r.get(0))) { lastPartial = null; commitSpoken(r.get(0)); }
                else commitPartialIfAny();
                freeFails = 0;
                destroyRecognizer();
                if (micOn) { view.setListening(true, ""); h.postDelayed(relisten, 100); }
                else view.setListening(false, null);
            }
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty() && !TextUtils.isEmpty(r.get(0))) { lastPartial = r.get(0); view.setListening(true, r.get(0)); }
            }
            @Override public void onEvent(int t, Bundle b) {}
        });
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
        in.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
        in.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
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
