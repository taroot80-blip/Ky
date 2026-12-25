package com.almaateeq.kiboardi;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * الكتابة بالصوت عبر Google Cloud (النسخة الشخصية فقط).
 * يسجّل الصوت باستمرار، ويقطعه عند كل سكتة قصيرة، ويرسل كل جملة إلى وسيط موقعك
 * almaateeq.com/api/stt، والوسيط وحده يحمل مفتاح Google. الجمل تُكتب بترتيبها.
 */
final class CloudVoice {
    interface Listener {
        void onStatus(String text);   // ما يظهر في شريط المايك
        void onText(String text);     // جملة جاهزة للكتابة
        void onFail(String reason);   // تعذّر الصوت السحابي: نرجع إلى المجاني
        void onNotice(String text);   // تنبيه قصير بعد الإيقاف
    }

    private static final String[] HOSTS = {
            "https://almaateeq.com/api/stt",
            "https://almaateeq-site.vercel.app/api/stt",
    };
    private static final int RATE = 16000;
    private static final int FRAME = 320;                 // 20 ملّي ثانية
    /** السكتة التي تنهي المقطع: كلما طال الكلام كفت سكتة أقصر، فيصل النص عبارةً عبارة. */
    private static int silenceEnd(int segMs) { return segMs < 2500 ? 600 : segMs < 5500 ? 340 : 200; }
    private static final int MAX_SEGMENT_MS = 9000;       // أطول قطعة تُرسل دفعة واحدة (كانت 25 ثانية فيتأخر النص أو لا يظهر)
    private static final int PREROLL_FRAMES = 15;         // 300 ملّي ثانية قبل بداية الكلام

    static boolean available() {
        return BuildConfig.CLOUD_TOKEN != null && !BuildConfig.CLOUD_TOKEN.isEmpty();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    // المقاطع تُرسل معًا ولا ينتظر أحدها الآخر، وتُكتب بترتيب نطقها
    private final ExecutorService sender = Executors.newFixedThreadPool(3);
    private int sent, wrote; // على الخيط الرئيسي وخيط التسجيل: sent للتسجيل فقط، وwrote للرئيسي فقط
    private final java.util.HashMap<Integer, String[]> ready = new java.util.HashMap<>();
    private final Listener listener;
    private final String lang;
    private volatile boolean running;
    private volatile boolean failed;
    private final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger();
    private Thread recorder;

    CloudVoice(String lang, Listener listener) {
        this.lang = lang;
        this.listener = listener;
    }

    @SuppressLint("MissingPermission") // يُتحقق من إذن المايك قبل الاستدعاء
    boolean start() {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return false;
        AudioRecord rec = open(MediaRecorder.AudioSource.VOICE_RECOGNITION, min);
        if (rec == null) rec = open(MediaRecorder.AudioSource.MIC, min);
        if (rec == null) return false;
        final AudioRecord r = rec;
        running = true;
        recorder = new Thread(() -> loop(r), "kiboardi-cloud-voice");
        recorder.start();
        // يُفتح الاتصال بالخادم مع بداية الاستماع، فلا ينتظره أول مقطع
        sender.execute(() -> warm(HOSTS[0]));
        status();
        return true;
    }

    @SuppressLint("MissingPermission")
    private static AudioRecord open(int source, int min) {
        try {
            AudioRecord rec = new AudioRecord(source, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 2 * 8));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); return null; }
            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) { rec.release(); return null; }
            return rec;
        } catch (Exception e) {
            return null;
        }
    }

    /** مستوى الصوت الآن (0..5) ليرى المستخدم أن المايك يسمعه فعلًا. */
    private volatile int level;
    private long lastLevelPost;
    private int emptyInRow;

    void stop() {
        // الجملة التي يُقال آخرها لحظة الضغط تُرسل أيضًا: كان المرسِل يُغلق قبلها فتضيع
        running = false;
    }

    private void loop(AudioRecord rec) {
        short[] frame = new short[FRAME];
        byte[] bytes = new byte[FRAME * 2];
        java.util.ArrayDeque<byte[]> preroll = new java.util.ArrayDeque<>();
        ByteArrayOutputStream seg = null;
        double noise = 150, peak = 0;
        int silentMs = 0, segMs = 0, voicedMs = 0, zeroMs = 0;
        try {
            // بعد رفع الإصبع نسمع ربع ثانية أخرى إن كان الكلام جاريًا، فلا تُقطع آخر كلمة
            int tail = 12;
            while (running || (seg != null && !failed && tail-- > 0)) {
                int n = rec.read(frame, 0, FRAME);
                if (n <= 0) continue;
                double sum = 0;
                for (int i = 0; i < n; i++) {
                    sum += (double) frame[i] * frame[i];
                    bytes[2 * i] = (byte) (frame[i] & 0xff);
                    bytes[2 * i + 1] = (byte) ((frame[i] >> 8) & 0xff);
                }
                double rms = Math.sqrt(sum / n);
                // ضجيج الغرفة يُتعلّم دائمًا: ينزل سريعًا مع الهدوء ويصعد ببطء، حتى أثناء الكلام،
                // فلا يبقى كل شيء «كلامًا» حين يرفع الهاتف حساسية المايك، ولا تنتهي الجملة أبدًا
                if (rms < noise) noise = noise * 0.7 + rms * 0.3; else noise += (rms - noise) * 0.003;
                boolean voiced = rms > Math.max(150, noise * 2.2);
                // المايك يعطي صمتًا تامًا: تطبيق آخر يحجزه، فلا فائدة من الانتظار
                if (rms < 1) { zeroMs += 20; if (zeroMs >= 3000) { failNow("mic"); break; } } else zeroMs = 0;
                int lv = rms < 60 ? 0 : (int) Math.min(5, Math.log(rms / 60) / Math.log(2.2) + 1);
                level = lv;
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastLevelPost > 250) { lastLevelPost = now; status(); }
                byte[] copy = java.util.Arrays.copyOf(bytes, n * 2);

                if (seg == null) {
                    preroll.addLast(copy);
                    if (preroll.size() > PREROLL_FRAMES) preroll.removeFirst();
                    if (voiced) {
                        seg = new ByteArrayOutputStream(RATE * 2 * 6);
                        for (byte[] p : preroll) seg.write(p, 0, p.length);
                        preroll.clear();
                        silentMs = 0; segMs = 0; voicedMs = 0; peak = rms;
                    }
                    continue;
                }
                seg.write(copy, 0, copy.length);
                segMs += 20;
                if (rms > peak) peak = rms;
                // السكتة نسبةً إلى علوّ الكلام نفسه أيضًا، لا إلى حدّ ثابت فقط
                boolean speaking = voiced && rms > peak * 0.12;
                if (speaking) { silentMs = 0; voicedMs += 20; } else silentMs += 20;
                if (silentMs >= silenceEnd(segMs) || segMs >= MAX_SEGMENT_MS) {
                    if (voicedMs >= 200) send(seg.toByteArray()); // نتجاهل النقرات والأصوات العابرة
                    seg = null;
                }
            }
            if (seg != null && voicedMs >= 120) send(seg.toByteArray());
        } finally {
            try { rec.stop(); } catch (Exception ignored) {}
            rec.release();
            // المرسِل يُغلق بعد آخر جملة، وما أُرسل يكمل كتابته
            sender.shutdown();
        }
    }

    private void send(byte[] pcm) {
        if (failed) return;
        pending.incrementAndGet();
        status();
        final int no = sent++;
        try {
            sender.execute(() -> {
                String text = null, err = null;
                for (String host : HOSTS) {
                    try {
                        text = post(host, pcm);
                        err = null;
                        break;
                    } catch (Exception e) {
                        err = e.getMessage();
                        if (e instanceof AuthException) break; // الرمز خطأ: لا فائدة من الخادم الآخر
                    }
                }
                final String[] r = {text, err};
                main.post(() -> {
                    pending.decrementAndGet();
                    ready.put(no, r);
                    String[] x;
                    while (!failed && (x = ready.remove(wrote)) != null) { wrote++; deliver(x[0], x[1]); }
                    status();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            pending.decrementAndGet();
        }
    }

    /** نتيجة مقطع حان دوره في الكتابة. */
    private void deliver(String t, String e) {
        if (e != null) {
            failed = true;
            running = false;
            // ما وصل من المقاطع بعده يُكتب ولا يضيع
            java.util.ArrayList<Integer> rest = new java.util.ArrayList<>(ready.keySet());
            java.util.Collections.sort(rest);
            for (int k : rest) { String[] x = ready.get(k); if (x[0] != null && !x[0].isEmpty()) listener.onText(x[0]); }
            ready.clear();
            listener.onFail(e);
        } else if (t != null && !t.isEmpty()) {
            emptyInRow = 0;
            listener.onText(t);
        } else if (!running) {
            if (wrote == 1) listener.onNotice(I18n.t("لم يُفهم الكلام، أعد الجملة بصوت أوضح", "I didn’t catch that; say it again more clearly"));
        } else if (++emptyInRow >= 3) {
            // مقاطع متتالية لم يرجع لها نص: نكمل بالصوت المجاني بدل الوميض بلا كتابة
            failed = true;
            running = false;
            listener.onFail("empty");
        }
    }

    /** طلب خفيف يفتح الاتصال المؤمَّن مسبقًا (الخادم يرفض GET فورًا فلا يُستهلك شيء من Google). */
    private static void warm(String host) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(host).openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.getResponseCode();
            drain(c.getErrorStream());
        } catch (Exception ignored) {
        }
    }

    private static void drain(InputStream in) throws java.io.IOException {
        if (in == null) return;
        byte[] b = new byte[1024];
        while (in.read(b) > 0) { }
        in.close();
    }

    private void failNow(String why) {
        main.post(() -> {
            if (failed) return;
            failed = true;
            running = false;
            listener.onFail(why);
        });
    }

    private void status() {
        main.post(() -> {
            if (failed) return;
            String bars = "▮▮▮▮▮".substring(0, level) + "▯▯▯▯▯".substring(level);
            if (pending.get() > 0) listener.onStatus(I18n.t("✦ أكتب ما قلتَه…  ", "✦ Typing what you said…  ") + bars);
            else if (running) listener.onStatus(I18n.t("✦ أسمعك ", "✦ Listening ") + bars + I18n.t("  المس هنا للإيقاف", "  tap here to stop"));
        });
    }

    private static final class AuthException extends Exception {
        AuthException() { super("auth"); }
    }

    private String post(String host, byte[] pcm) throws Exception {
        URL url = new URL(host + "?lang=" + URLEncoder.encode(lang, "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        boolean ok = false; // الاتصال الناجح يبقى مفتوحًا للمقطع التالي
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(20000);
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/octet-stream");
            c.setRequestProperty("X-Kiboardi-Token", BuildConfig.CLOUD_TOKEN);
            c.setFixedLengthStreamingMode(pcm.length);
            try (OutputStream o = c.getOutputStream()) { o.write(pcm); }
            int code = c.getResponseCode();
            if (code != 200) drain(c.getErrorStream());
            if (code == 401) throw new AuthException();
            if (code != 200) throw new Exception("http " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int r;
                while ((r = in.read(buf)) > 0) b.write(buf, 0, r);
                ok = true;
                return new JSONObject(b.toString("UTF-8")).optString("text", "").trim();
            }
        } finally {
            if (!ok) c.disconnect();
        }
    }
}
