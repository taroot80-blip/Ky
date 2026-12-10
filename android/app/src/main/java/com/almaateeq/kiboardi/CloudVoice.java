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
    }

    private static final String[] HOSTS = {
            "https://almaateeq.com/api/stt",
            "https://almaateeq-site.vercel.app/api/stt",
    };
    private static final int RATE = 16000;
    private static final int FRAME = 320;                 // 20 ملّي ثانية
    private static final int SILENCE_END_MS = 900;        // سكتة تنهي الجملة
    private static final int MAX_SEGMENT_MS = 25000;      // أطول جملة تُرسل دفعة واحدة
    private static final int PREROLL_FRAMES = 15;         // 300 ملّي ثانية قبل بداية الكلام

    static boolean available() {
        return BuildConfig.CLOUD_TOKEN != null && !BuildConfig.CLOUD_TOKEN.isEmpty();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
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
        final AudioRecord rec;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 2 * 8));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); return false; }
            rec.startRecording();
        } catch (Exception e) {
            return false;
        }
        running = true;
        recorder = new Thread(() -> loop(rec), "kiboardi-cloud-voice");
        recorder.start();
        status();
        return true;
    }

    void stop() {
        running = false;
        // الجمل التي أُرسلت تكمل كتابتها، ثم يتوقف المرسِل
        sender.shutdown();
    }

    private void loop(AudioRecord rec) {
        short[] frame = new short[FRAME];
        byte[] bytes = new byte[FRAME * 2];
        java.util.ArrayDeque<byte[]> preroll = new java.util.ArrayDeque<>();
        ByteArrayOutputStream seg = null;
        double noise = 300;
        int silentMs = 0, segMs = 0, voicedMs = 0;
        try {
            while (running) {
                int n = rec.read(frame, 0, FRAME);
                if (n <= 0) continue;
                double sum = 0;
                for (int i = 0; i < n; i++) {
                    sum += (double) frame[i] * frame[i];
                    bytes[2 * i] = (byte) (frame[i] & 0xff);
                    bytes[2 * i + 1] = (byte) ((frame[i] >> 8) & 0xff);
                }
                double rms = Math.sqrt(sum / n);
                boolean voiced = rms > Math.max(450, noise * 2.8);
                byte[] copy = java.util.Arrays.copyOf(bytes, n * 2);

                if (seg == null) {
                    if (!voiced) noise = noise * 0.95 + rms * 0.05; // نتعلم ضجيج الغرفة
                    preroll.addLast(copy);
                    if (preroll.size() > PREROLL_FRAMES) preroll.removeFirst();
                    if (voiced) {
                        seg = new ByteArrayOutputStream(RATE * 2 * 6);
                        for (byte[] p : preroll) seg.write(p, 0, p.length);
                        preroll.clear();
                        silentMs = 0; segMs = 0; voicedMs = 0;
                    }
                    continue;
                }
                seg.write(copy, 0, copy.length);
                segMs += 20;
                if (voiced) { silentMs = 0; voicedMs += 20; } else silentMs += 20;
                if (silentMs >= SILENCE_END_MS || segMs >= MAX_SEGMENT_MS) {
                    if (voicedMs >= 200) send(seg.toByteArray()); // نتجاهل النقرات والأصوات العابرة
                    seg = null;
                }
            }
            if (seg != null && voicedMs >= 200) send(seg.toByteArray());
        } finally {
            try { rec.stop(); } catch (Exception ignored) {}
            rec.release();
        }
    }

    private void send(byte[] pcm) {
        if (failed) return;
        pending.incrementAndGet();
        status();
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
                final String t = text, e = err;
                main.post(() -> {
                    pending.decrementAndGet();
                    if (failed) return;
                    if (e != null) {
                        failed = true;
                        running = false;
                        listener.onFail(e);
                        return;
                    }
                    if (t != null && !t.isEmpty()) listener.onText(t);
                    status();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            pending.decrementAndGet();
        }
    }

    private void status() {
        main.post(() -> {
            if (failed) return;
            if (pending.get() > 0) listener.onStatus("✦ أكتب ما قلتَه…");
            else if (running) listener.onStatus("✦ أسمعك (صوت Google الدقيق)… المس هنا للإيقاف");
        });
    }

    private static final class AuthException extends Exception {
        AuthException() { super("auth"); }
    }

    private String post(String host, byte[] pcm) throws Exception {
        URL url = new URL(host + "?lang=" + URLEncoder.encode(lang, "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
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
            if (code == 401) throw new AuthException();
            if (code != 200) throw new Exception("http " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int r;
                while ((r = in.read(buf)) > 0) b.write(buf, 0, r);
                return new JSONObject(b.toString("UTF-8")).optString("text", "").trim();
            }
        } finally {
            c.disconnect();
        }
    }
}
