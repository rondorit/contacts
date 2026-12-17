package com.clientcaller.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.media.CarAudioRecord;
import androidx.car.app.model.Action;
import androidx.car.app.model.MessageTemplate;
import androidx.car.app.model.Template;
import androidx.car.app.versioning.CarAppApiLevels;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A spoken note in the car, in Hebrew: recorded through the car's microphone (not through Google's dictation, which
 * follows the assistant's language), transcribed by our server, and added to the ticket / task notes.
 */
final class CarVoiceNote extends Screen {
    private static final int MAX_MS = 90_000, PART = 900000;
    private final String target, title;   // "t:12" / "k:5"
    private String state = "ready", text = "", err = "";
    private volatile boolean stop;
    private AudioFocusRequest focus;

    CarVoiceNote(CarContext c, String target, String title) {
        super(c);
        this.target = target;
        this.title = title;
    }

    static boolean supported(CarContext c) {
        try { return c.getCarAppApiLevel() >= CarAppApiLevels.LEVEL_5; } catch (Throwable e) { return false; }
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        CarContext c = getCarContext();
        switch (state) {
            case "rec":
                return new MessageTemplate.Builder("\uD83C\uDF99\uFE0F " + T.t("\u05DE\u05E7\u05DC\u05D9\u05D8\u2026 \u05D3\u05D1\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5, \u05D5\u05DC\u05D7\u05E5 \"\u05E1\u05D9\u05D5\u05DD\" \u05DB\u05E9\u05D2\u05DE\u05E8\u05EA") + "\n" + title)
                        .setTitle(T.t("\u05D4\u05E2\u05E8\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA")).setHeaderAction(Action.BACK)
                        .addAction(new Action.Builder().setTitle("\u23F9 " + T.t("\u05E1\u05D9\u05D5\u05DD")).setOnClickListener(() -> stop = true).build())
                        .build();
            case "work":
                return new MessageTemplate.Builder(T.t("\u05DE\u05EA\u05DE\u05DC\u05DC \u05D1\u05E2\u05D1\u05E8\u05D9\u05EA\u2026")).setTitle(T.t("\u05D4\u05E2\u05E8\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA")).setLoading(true).setHeaderAction(Action.BACK).build();
            case "done":
                return new MessageTemplate.Builder("\u2705 " + T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA:") + "\n" + text).setTitle(title).setHeaderAction(Action.BACK)
                        .addAction(new Action.Builder().setTitle(T.t("\u05E1\u05D2\u05D5\u05E8")).setOnClickListener(() -> getScreenManager().pop()).build())
                        .addAction(new Action.Builder().setTitle("\uD83C\uDF99\uFE0F " + T.t("\u05E2\u05D5\u05D3 \u05D4\u05E2\u05E8\u05D4")).setOnClickListener(this::begin).build())
                        .build();
            case "err":
                return new MessageTemplate.Builder("\u26A0\uFE0F " + err).setTitle(T.t("\u05D4\u05E2\u05E8\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA")).setHeaderAction(Action.BACK)
                        .addAction(new Action.Builder().setTitle(T.t("\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1")).setOnClickListener(this::begin).build())
                        .build();
            default:
                return new MessageTemplate.Builder(T.t("\u05DC\u05D7\u05E5 \"\u05D4\u05E7\u05DC\u05D8\" \u05D5\u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05D4\u05E2\u05E8\u05D4 \u05D1\u05E2\u05D1\u05E8\u05D9\u05EA. \u05D4\u05D9\u05D0 \u05EA\u05EA\u05D5\u05DE\u05DC\u05DC \u05D5\u05EA\u05D9\u05DB\u05E0\u05E1 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA \u05E9\u05DC:") + "\n" + title)
                        .setTitle(T.t("\u05D4\u05E2\u05E8\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA")).setHeaderAction(Action.BACK)
                        .addAction(new Action.Builder().setTitle("\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05E7\u05DC\u05D8")).setOnClickListener(this::begin).build())
                        .build();
        }
    }

    private void show(String s) {
        state = s;
        new Handler(Looper.getMainLooper()).post(this::invalidate);
    }

    private void fail(String why) { err = why; show("err"); }

    private void begin() {
        final Context c = getCarContext();
        if (!supported(getCarContext())) { fail(T.t("\u05D4\u05E8\u05DB\u05D1 / \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05D0\u05D5\u05D8\u05D5 \u05DC\u05D0 \u05EA\u05D5\u05DE\u05DB\u05D9\u05DD \u05D1\u05D4\u05E7\u05DC\u05D8\u05D4 \u05D3\u05E8\u05DA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA. \u05E2\u05D3\u05DB\u05DF \u05D0\u05EA Android Auto \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF.")); return; }
        if (c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail(T.t("\u05E6\u05E8\u05D9\u05DA \u05DC\u05D0\u05E9\u05E8 \u05DC-On IT \u05D2\u05D9\u05E9\u05D4 \u05DC\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA \u2190 On IT \u2190 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA)."));
            return;
        }
        if (Cloud.user() == null || !Sync.on()) { fail(T.t("\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA.")); return; }
        stop = false;
        show("rec");
        new Thread(() -> {
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            CarAudioRecord rec;
            try {
                rec = CarAudioRecord.create(getCarContext());
            } catch (Throwable e) { fail(T.t("\u05D4\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05E9\u05DC \u05D4\u05E8\u05DB\u05D1 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF: ") + e.getMessage()); return; }
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            try {
                focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();
                am.requestAudioFocus(focus);
            } catch (Throwable ignored) { Err.log(ignored); }
            long t0 = System.currentTimeMillis();
            try {
                rec.startRecording();
                byte[] buf = new byte[CarAudioRecord.AUDIO_CONTENT_BUFFER_SIZE];
                while (!stop && System.currentTimeMillis() - t0 < MAX_MS) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n < 0) break;
                    if (n > 0) pcm.write(buf, 0, n);
                }
            } catch (Throwable e) {
                fail(T.t("\u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage());
                return;
            } finally {
                try { rec.stopRecording(); } catch (Throwable ignored) { Err.log(ignored); }
                try { if (focus != null) am.abandonAudioFocusRequest(focus); } catch (Throwable ignored) { Err.log(ignored); }
            }
            if (pcm.size() < CarAudioRecord.AUDIO_CONTENT_SAMPLING_RATE) { fail(T.t("\u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E7\u05E6\u05E8\u05D4 \u05DE\u05D3\u05D9")); return; }
            show("work");
            try {
                String tr = transcribe(c, wav(pcm.toByteArray(), CarAudioRecord.AUDIO_CONTENT_SAMPLING_RATE));
                if (tr.isEmpty() || tr.contains("[\u05D0\u05D9\u05DF \u05D3\u05D9\u05D1\u05D5\u05E8]")) { fail(T.t("\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E2 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05D1\u05D4\u05E7\u05DC\u05D8\u05D4")); return; }
                text = tr;
                Ask.log(c, target, "\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05E2\u05E8\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA (\u05E8\u05DB\u05D1):") + " " + tr);
                show("done");
            } catch (Exception e) { fail(T.t("\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05E0\u05DB\u05E9\u05DC: ") + e.getMessage()); }
        }).start();
    }

    /** 16-bit mono PCM -> a WAV file. */
    private static byte[] wav(byte[] pcm, int rate) {
        int len = pcm.length;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + len).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + len).put("WAVE".getBytes()).put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(len).put(pcm);
        return b.array();
    }

    /** Through the same server step as meeting recordings (Gemini), as a short note. */
    private static String transcribe(Context c, byte[] wav) throws Exception { return transcribe(c, wav, "audio/wav"); }

    /** An audio file -> Hebrew text (the server's "transcribe" request, the short-note prompt). */
    static String transcribe(Context c, byte[] wav, String mime) throws Exception {
        String uid = Cloud.user().getUid();
        String b64 = Base64.encodeToString(wav, Base64.NO_WRAP);
        int n = (b64.length() + PART - 1) / PART;
        DocumentReference ref = Cloud.col("aiReq").document();
        WriteBatch wb = com.google.firebase.firestore.FirebaseFirestore.getInstance().batch();
        for (int i = 0; i < n; i++) {
            Map<String, Object> p = new HashMap<>();
            p.put("by", uid); p.put("i", i); p.put("at", System.currentTimeMillis());
            p.put("b", b64.substring(i * PART, Math.min(b64.length(), (i + 1) * PART)));
            wb.set(ref.collection("parts").document(String.valueOf(i)), p);
        }
        Tasks.await(wb.commit(), 3, TimeUnit.MINUTES);
        Map<String, Object> q = new HashMap<>();
        q.put("text", "transcribe");
        q.put("q", new JSONObject().put("note", 1).toString());
        q.put("kind", "transcribe"); q.put("mime", mime); q.put("parts", n);
        q.put("lang", "he"); q.put("by", uid); q.put("at", System.currentTimeMillis());
        Tasks.await(ref.set(q), 2, TimeUnit.MINUTES);
        long t0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - t0 < 4 * 60_000L) {
            Thread.sleep(2500);
            DocumentSnapshot d = Tasks.await(ref.get(), 1, TimeUnit.MINUTES);
            String st = d.getString("status");
            if ("done".equals(st)) return String.valueOf(d.getString("transcript") == null ? "" : d.getString("transcript")).trim();
            if ("error".equals(st)) throw new Exception(String.valueOf(d.getString("error")));
        }
        throw new Exception(T.t("\u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC\u05D4 \u05EA\u05E9\u05D5\u05D1\u05D4 \u05DE\u05D4\u05E9\u05E8\u05EA"));
    }
}
