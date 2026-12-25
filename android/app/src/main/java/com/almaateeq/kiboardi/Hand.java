package com.almaateeq.kiboardi;

import android.os.Handler;
import android.os.Looper;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.vision.digitalink.DigitalInkRecognition;
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel;
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier;
import com.google.mlkit.vision.digitalink.DigitalInkRecognizer;
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions;
import com.google.mlkit.vision.digitalink.Ink;
import com.google.mlkit.vision.digitalink.RecognitionCandidate;
import com.google.mlkit.vision.digitalink.RecognitionContext;
import com.google.mlkit.vision.digitalink.WritingArea;
import java.util.ArrayList;
import java.util.List;

/**
 * الكتابة بخط اليد: يحوّل ما يُرسم بالإصبع على السبورة إلى نص بنموذج Google (ML Kit) يعمل داخل الهاتف.
 * يُنزَّل نموذج كل لغة مرة واحدة (بضعة ميغابايت) ثم يعمل بلا إنترنت.
 */
final class Hand {
    interface Callback {
        void onStatus(String msg);
        void onResult(List<String> candidates);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private String lang;
    private DigitalInkRecognitionModel model;
    private DigitalInkRecognizer recognizer;
    private boolean ready, downloading;

    /** يجهّز نموذج اللغة، وينزّله إن لم يكن في الهاتف. */
    void prepare(boolean arabic, Callback cb) {
        String tag = arabic ? "ar" : "en-US";
        if (tag.equals(lang) && (ready || downloading)) return;
        close();
        lang = tag;
        ready = false;
        DigitalInkRecognitionModelIdentifier id;
        try {
            id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag);
        } catch (MlKitException e) {
            id = null;
        }
        if (id == null) { cb.onStatus(I18n.t("الكتابة اليدوية غير متاحة لهذه اللغة", "Handwriting isn’t available for this language")); return; }
        final DigitalInkRecognitionModel m = DigitalInkRecognitionModel.builder(id).build();
        model = m;
        final RemoteModelManager mm = RemoteModelManager.getInstance();
        downloading = true;
        mm.isModelDownloaded(m).addOnSuccessListener(has -> {
            if (model != m) return;
            if (Boolean.TRUE.equals(has)) { open(m); return; }
            cb.onStatus(I18n.t("أنزّل نموذج الكتابة اليدوية مرة واحدة… (يحتاج إنترنت)", "Downloading the handwriting model, once only… (needs internet)"));
            mm.download(m, new DownloadConditions.Builder().build())
                    .addOnSuccessListener(v -> {
                        if (model != m) return;
                        open(m);
                        cb.onStatus(I18n.t("جاهز ✓ اكتب كلمة على السبورة", "Ready ✓ write a word on the board"));
                    })
                    .addOnFailureListener(e -> {
                        if (model != m) return;
                        downloading = false;
                        cb.onStatus(I18n.t("تعذّر تنزيل نموذج الكتابة اليدوية، تأكد من الإنترنت", "Couldn’t download the handwriting model; check your connection"));
                    });
        }).addOnFailureListener(e -> {
            if (model != m) return;
            downloading = false;
            cb.onStatus(I18n.t("تعذّر تجهيز الكتابة اليدوية", "Couldn’t prepare handwriting"));
        });
    }

    private void open(DigitalInkRecognitionModel m) {
        recognizer = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(m).build());
        ready = true;
        downloading = false;
    }

    boolean isReady() { return ready && recognizer != null; }

    /**
     * يتعرّف على الخطوط. كل خط قائمة نقاط {x, y, وقت} بالنسبة لزاوية السبورة.
     * preContext: آخر ما كُتب قبل المؤشر، يحسّن التعرّف.
     */
    void recognize(List<List<float[]>> strokes, float w, float h, String preContext, Callback cb) {
        if (!isReady()) {
            cb.onStatus(downloading ? I18n.t("نموذج الكتابة اليدوية ما زال يتنزّل…", "The handwriting model is still downloading…") : I18n.t("الكتابة اليدوية غير جاهزة بعد", "Handwriting isn’t ready yet"));
            return;
        }
        Ink.Builder ib = Ink.builder();
        for (List<float[]> s : strokes) {
            if (s.isEmpty()) continue;
            Ink.Stroke.Builder sb = Ink.Stroke.builder();
            for (float[] p : s) sb.addPoint(Ink.Point.create(p[0], p[1], (long) p[2]));
            ib.addStroke(sb.build());
        }
        Ink ink = ib.build();
        RecognitionContext ctx = RecognitionContext.builder()
                .setPreContext(preContext == null ? "" : preContext)
                .setWritingArea(new WritingArea(w, h))
                .build();
        recognizer.recognize(ink, ctx).addOnSuccessListener(r -> {
            List<String> out = new ArrayList<>();
            for (RecognitionCandidate c : r.getCandidates()) {
                String t = c.getText();
                if (t != null && !t.trim().isEmpty() && !out.contains(t.trim())) out.add(t.trim());
                if (out.size() >= 5) break;
            }
            main.post(() -> cb.onResult(out));
        }).addOnFailureListener(e -> main.post(() -> cb.onStatus(I18n.t("لم أتعرّف على الكتابة، اكتب مرة أخرى", "I didn’t recognise the writing; try again"))));
    }

    void close() {
        if (recognizer != null) { try { recognizer.close(); } catch (Exception ignored) {} recognizer = null; }
        ready = false;
        downloading = false;
        model = null;
    }
}
