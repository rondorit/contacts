package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Base64;
import android.widget.Toast;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Recording a meeting and its transcript.
 * At the meeting's start a notification offers "\uD83C\uDF99\uFE0F the meeting started"; pressing it records (a foreground service,
 * in segments of up to 30 minutes) until "\u23F9 end". Then each segment goes to the server (Gemini on Vertex AI writes
 * the transcript), the transcript is saved as a .txt file attached to the meeting, and Claude fills the meeting's notes
 * (summary, points, decisions, follow-up tasks). The audio stays on the phone.
 */
final class MeetRec {
    private MeetRec() { }

    static final String PROMPT = "rec_prompt", NOW = "rec_now", FAIL = "rec_fail_";
    private static final String CH = "meetrec", ACT_ALARM = "com.clientcaller.app.MEET_START";
    private static final long SEG_MS = 30 * 60_000L, MAX_MS = 4 * 3600_000L;
    private static final int PART = 900000;

    static boolean prompt(Context c) { return CallLogger.prefs(c).getBoolean(PROMPT, true); }

    // ------------------------------------------------------------------ the alarm at the meeting's start

    private static PendingIntent alarm(Context c, String id) {
        Intent i = new Intent(c, Receiver.class).setAction(ACT_ALARM).putExtra("id", id);
        return PendingIntent.getBroadcast(c, ("mrec" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context c, JSONObject p) {
        try {
            String id = p.optString("id");
            if (id.isEmpty()) return;
            AlarmManager am = c.getSystemService(AlarmManager.class);
            am.cancel(alarm(c, id));
            long at = p.optLong("start") - 60_000L;
            if (!prompt(c) || p.optBoolean("deleted") || p.optString("title").startsWith("\u274C") || at <= System.currentTimeMillis()
                    || at > System.currentTimeMillis() + 60L * 86400000L) return;
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id));
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static JSONObject meeting(Context c, String id) {
        try {
            JSONArray a = MeetingsActivity.Store.all(c);
            for (int i = 0; i < a.length(); i++) if (id.equals(a.getJSONObject(i).optString("id"))) return a.getJSONObject(i);
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(new NotificationChannel(CH, T.t("\u05D4\u05E7\u05DC\u05D8\u05EA \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
    }

    static PendingIntent openMeeting(Context c, String id) {
        Intent i = new Intent(c, MeetingsActivity.class).putExtra("show", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, ("mopen" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent in) {
            String id = in.getStringExtra("id");
            JSONObject m = id == null ? null : meeting(c, id);
            if (m == null || m.optBoolean("deleted")) return;
            channel(c);
            Intent st = new Intent(c, Start.class).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent rec = PendingIntent.getActivity(c, ("mrecgo" + id).hashCode(), st, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String when = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(m.optLong("start")));
            Notification n = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle("\uD83D\uDCC5 " + m.optString("title") + " \u00B7 " + when)
                    .setContentText(T.t("\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05DE\u05EA\u05D7\u05D9\u05DC\u05D4. \u05DC\u05D4\u05E7\u05DC\u05D9\u05D8 \u05D5\u05DC\u05EA\u05DE\u05DC\u05DC?"))
                    .setContentIntent(openMeeting(c, id)).setAutoCancel(true).setCategory(Notification.CATEGORY_EVENT)
                    .addAction(new Notification.Action.Builder(null, "\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D7\u05DC\u05D4 \u2013 \u05D4\u05E7\u05DC\u05D8"), rec).build())
                    .build();
            c.getSystemService(NotificationManager.class).notify(("mrec" + id).hashCode(), n);
        }
    }

    /** From the notification / the meeting screen: asks for the microphone if needed, then starts the recording service. */
    public static class Start extends Activity {
        private String id;

        @Override
        protected void onCreate(Bundle b) {
            super.onCreate(b);
            id = getIntent().getStringExtra("id");
            getSystemService(NotificationManager.class).cancel(("mrec" + id).hashCode());
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 81);
            else go();
        }

        @Override
        public void onRequestPermissionsResult(int req, String[] p, int[] r) {
            if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) go();
            else { Toast.makeText(this, T.t("\u05D1\u05DC\u05D9 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E7\u05DC\u05D9\u05D8"), Toast.LENGTH_LONG).show(); finish(); }
        }

        private void go() {
            start(this, id);
            finish();
        }
    }

    static void start(Context c, String id) {
        Intent i = new Intent(c, Service.class).setAction("start").putExtra("id", id);
        Fg.start(c, i);
        if (BuildConfig.PLAY) android.widget.Toast.makeText(c, T.t("\u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E0\u05DE\u05E9\u05DB\u05EA \u05DB\u05DC \u05E2\u05D5\u05D3 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05D5\u05D4\u05DE\u05E1\u05DA \u05D3\u05D5\u05DC\u05E7"), android.widget.Toast.LENGTH_LONG).show();
    }

    static void stop(Context c) {
        c.startService(new Intent(c, Service.class).setAction("stop"));
    }

    /** "rec" while this meeting is being recorded, "busy" while its transcript is being made, "fail" after a failed one, else "". */
    static String state(Context c, String id) {
        SharedPreferences p = CallLogger.prefs(c);
        try {
            JSONObject now = new JSONObject(p.getString(NOW, "{}"));
            if (id.equals(now.optString("id"))) return now.optBoolean("busy") ? "busy" : "rec";
        } catch (Exception ignored) { Err.log(ignored); }
        return p.contains(FAIL + id) ? "fail" : "";
    }

    // ------------------------------------------------------------------ the recording service

    public static class Service extends android.app.Service {
        private MediaRecorder rec;
        private final Handler h = new Handler(Looper.getMainLooper());
        private String id = "", title = "";
        private long started;
        private final List<String> segs = new ArrayList<>();
        private File dir;

        @Override public IBinder onBind(Intent i) { return null; }

        private Notification note(String text, boolean recording) {
            channel(this);
            Notification.Builder b = new Notification.Builder(this, CH).setSmallIcon(recording ? android.R.drawable.ic_btn_speak_now : android.R.drawable.stat_sys_upload)
                    .setContentTitle((recording ? "\uD83D\uDD34 " : "\u23F3 ") + title).setContentText(text).setOngoing(true)
                    .setContentIntent(openMeeting(this, id));
            if (recording) {
                b.setUsesChronometer(true).setWhen(started);
                PendingIntent stop = PendingIntent.getService(this, 8101, new Intent(this, Service.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                b.addAction(new Notification.Action.Builder(null, "\u23F9 " + T.t("\u05E1\u05D9\u05D5\u05DD \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4"), stop).build());
            }
            return b.build();
        }

        @Override
        public int onStartCommand(Intent in, int flags, int startId) {
            String a = in == null ? "" : String.valueOf(in.getAction());
            if ("start".equals(a)) {
                if (rec != null) return START_NOT_STICKY;   // already recording
                id = in.getStringExtra("id");
                JSONObject m = meeting(this, id);
                title = m == null ? T.t("\u05E4\u05D2\u05D9\u05E9\u05D4") : m.optString("title");
                started = System.currentTimeMillis();
                dir = new File(getFilesDir(), "meetrec/" + id + "/" + started);
                dir.mkdirs();
                Notification n = note(T.t("\u05DE\u05E7\u05DC\u05D9\u05D8\u2026 \u05D1\u05E1\u05D9\u05D5\u05DD \u05DC\u05D7\u05E5 \"\u05E1\u05D9\u05D5\u05DD \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4\""), true);
                Fg.show(this, 8100, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                if (!next()) { stopSelf(); return START_NOT_STICKY; }
                save(false);
                h.postDelayed(rotate, SEG_MS);
                h.postDelayed(limit, MAX_MS);
            } else if ("stop".equals(a)) {
                finishRecording();
            } else if ("retry".equals(a)) {
                id = in.getStringExtra("id");
                JSONObject m = meeting(this, id);
                title = m == null ? T.t("\u05E4\u05D2\u05D9\u05E9\u05D4") : m.optString("title");
                try {
                    JSONObject f = new JSONObject(CallLogger.prefs(this).getString(FAIL + id, "{}"));
                    JSONArray s = f.optJSONArray("segs");
                    segs.clear();
                    if (s != null) for (int i = 0; i < s.length(); i++) segs.add(s.getString(i));
                    started = f.optLong("at", System.currentTimeMillis());
                } catch (Exception ignored) { Err.log(ignored); }
                Notification n = note(T.t("\u05DE\u05EA\u05DE\u05DC\u05DC \u05D0\u05EA \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4\u2026"), false);
                Fg.show(this, 8100, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                processAsync(System.currentTimeMillis() - started);
            }
            return START_NOT_STICKY;
        }

        private final Runnable rotate = new Runnable() {
            @Override public void run() {
                if (rec == null) return;
                close();
                next();
                save(false);
                h.postDelayed(this, SEG_MS);
            }
        };
        private final Runnable limit = this::finishRecording;

        private boolean next() {
            try {
                File f = new File(dir, "seg-" + (segs.size() + 1) + ".aac");
                MediaRecorder r = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
                r.setAudioSource(MediaRecorder.AudioSource.MIC);
                r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                r.setAudioChannels(1);
                r.setAudioSamplingRate(16000);
                r.setAudioEncodingBitRate(24000);
                r.setOutputFile(f.getAbsolutePath());
                r.prepare();
                r.start();
                rec = r;
                segs.add(f.getAbsolutePath());
                return true;
            } catch (Exception e) {
                rec = null;
                Toast.makeText(this, T.t("\u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
                return false;
            }
        }

        private void close() {
            try { rec.stop(); } catch (Exception ignored) { Err.log(ignored); }
            try { rec.release(); } catch (Exception ignored) { Err.log(ignored); }
            rec = null;
        }

        private void save(boolean busy) {
            try {
                CallLogger.prefs(this).edit().putString(NOW, new JSONObject().put("id", id).put("at", started).put("busy", busy)
                        .put("segs", new JSONArray(segs)).toString()).apply();
            } catch (Exception ignored) { Err.log(ignored); }
        }

        private void finishRecording() {
            h.removeCallbacks(rotate);
            h.removeCallbacks(limit);
            if (rec == null) { stopSelf(); return; }
            close();
            long dur = System.currentTimeMillis() - started;
            save(true);
            getSystemService(NotificationManager.class).notify(8100, note(T.t("\u05DE\u05EA\u05DE\u05DC\u05DC \u05D0\u05EA \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4\u2026 (\u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA)"), false));
            processAsync(dur);
        }

        private void processAsync(final long dur) {
            new Thread(() -> {
                String err = process(getApplicationContext(), id, title, new ArrayList<>(segs), started, dur);
                CallLogger.prefs(this).edit().remove(NOW).apply();
                NotificationManager nm = getSystemService(NotificationManager.class);
                Notification n = new Notification.Builder(this, CH).setSmallIcon(err == null ? android.R.drawable.checkbox_on_background : android.R.drawable.stat_notify_error)
                        .setContentTitle(err == null ? "\u2705 " + T.t("\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05D5\u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05DE\u05D5\u05DB\u05E0\u05D9\u05DD") : "\u26A0\uFE0F " + T.t("\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05E0\u05DB\u05E9\u05DC"))
                        .setContentText(title + (err == null ? "" : " \u00B7 " + err + T.t(" \u2013 \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E0\u05E9\u05DE\u05E8\u05D4, \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E0\u05E1\u05D5\u05EA \u05E9\u05D5\u05D1 \u05DE\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4")))
                        .setStyle(new Notification.BigTextStyle().bigText(title + (err == null ? "" : "\n" + err + "\n" + T.t("\u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E0\u05E9\u05DE\u05E8\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 \u05D1\u05E4\u05D2\u05D9\u05E9\u05D4: \"\uD83D\uDD01 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1 \u05DC\u05EA\u05DE\u05DC\u05DC\""))))
                        .setContentIntent(openMeeting(this, id)).setAutoCancel(true).build();
                nm.notify(("mrecdone" + id).hashCode(), n);
                Fg.hide(Service.this, 8100);
                stopSelf();
            }).start();
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            if (BuildConfig.PLAY) Fg.hide(this, 8100);
            h.removeCallbacksAndMessages(null);
            if (rec != null) close();
        }
    }

    // ------------------------------------------------------------------ transcript and summary (server)

    private static DocumentSnapshot await(DocumentReference ref, long maxMs) throws Exception {
        long until = System.currentTimeMillis() + maxMs;
        while (System.currentTimeMillis() < until) {
            Thread.sleep(5000);
            DocumentSnapshot d = Tasks.await(ref.get(), 30, TimeUnit.SECONDS);
            if (d != null && d.getString("status") != null) return d;
        }
        throw new Exception(T.t("\u05D4\u05E9\u05E8\u05EA \u05DC\u05D0 \u05E2\u05E0\u05D4 \u05D1\u05D6\u05DE\u05DF"));
    }

    private static String why(String er) {
        if ("vertex_disabled".equals(er)) return T.t("\u05E9\u05D9\u05E8\u05D5\u05EA \u05D4\u05EA\u05DE\u05DC\u05D5\u05DC (Vertex AI) \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05E4\u05E2\u05DC \u05D1\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05D4\u05E2\u05E0\u05DF");
        if ("daily_limit".equals(er)) return T.t("\u05D4\u05D2\u05E2\u05EA\u05DD \u05DC\u05EA\u05E7\u05E8\u05EA \u05D4-AI \u05D4\u05D9\u05D5\u05DE\u05D9\u05EA");
        if ("not_configured".equals(er)) return T.t("\u05D4-AI \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05D2\u05D3\u05E8 \u05D1\u05E9\u05E8\u05EA");
        return er;
    }

    /** Returns null when done, else the reason it failed (the recording is kept for a retry). */
    static String process(Context c, String id, String title, List<String> segs, long at, long dur) { return process(c, id, title, segs, at, dur, "audio/aac"); }

    static String process(Context c, String id, String title, List<String> segs, long at, long dur, String mime) {
        double ils = 0;
        try {
            if (!(Sync.on() && Modules.on(c, Modules.AI) && Cloud.user() != null)) throw new Exception(T.t("\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05E2\u05D5\u05D1\u05D3 \u05D3\u05E8\u05DA \u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA \u05D5\u05DE\u05D5\u05D3\u05D5\u05DC \u05D4-AI"));
            JSONObject m = meeting(c, id);
            String guests = m == null ? "" : m.optString("guests");
            String uid = Cloud.user().getUid();
            StringBuilder all = new StringBuilder();
            for (int k = 0; k < segs.size(); k++) {
                File f = new File(segs.get(k));
                if (!f.exists() || f.length() < 2000) continue;
                byte[] data;
                try (FileInputStream in = new FileInputStream(f)) { data = ClientStore.readAll(in); }
                String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
                int n = (b64.length() + PART - 1) / PART;
                if (n > 11) throw new Exception(T.t("\u05E7\u05D8\u05E2 \u05D4\u05E7\u05DC\u05D8\u05D4 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9"));
                DocumentReference ref = Cloud.col("aiReq").document();
                WriteBatch wb = com.google.firebase.firestore.FirebaseFirestore.getInstance().batch();
                for (int i = 0; i < n; i++) {
                    Map<String, Object> p = new HashMap<>();
                    p.put("by", uid); p.put("i", i); p.put("at", System.currentTimeMillis());
                    p.put("b", b64.substring(i * PART, Math.min(b64.length(), (i + 1) * PART)));
                    wb.set(ref.collection("parts").document(String.valueOf(i)), p);
                }
                Tasks.await(wb.commit(), 5, TimeUnit.MINUTES);
                Map<String, Object> q = new HashMap<>();
                q.put("text", "transcribe");
                q.put("q", new JSONObject().put("seg", k + 1).put("of", segs.size()).put("title", title).put("guests", guests).toString());
                q.put("kind", "transcribe"); q.put("mime", mime == null ? "audio/aac" : mime); q.put("parts", n);
                q.put("lang", T.lang()); q.put("by", uid); q.put("at", System.currentTimeMillis());
                Tasks.await(ref.set(q), 2, TimeUnit.MINUTES);
                DocumentSnapshot d = await(ref, 9 * 60_000L);
                if ("error".equals(d.getString("status"))) throw new Exception(why(String.valueOf(d.getString("error"))));
                Double ci = d.getDouble("costIls");
                if (ci != null) ils += ci;
                if (segs.size() > 1) all.append(all.length() == 0 ? "" : "\n\n").append("\u2014 ").append(T.t("\u05D7\u05DC\u05E7 ")).append(k + 1).append(" \u2014\n");
                all.append(d.getString("transcript") == null ? "" : d.getString("transcript"));
            }
            String transcript = all.toString().trim();
            if (transcript.isEmpty()) throw new Exception(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05D1\u05D4\u05E7\u05DC\u05D8\u05D4"));

            // the transcript file, next to the recording
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(at));
            File txt = new File(new File(segs.get(0)).getParentFile(), "transcript-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date(at)) + ".txt");
            String head = "\uD83C\uDF99\uFE0F " + title + "\n" + stamp + " \u00B7 " + Math.max(1, Math.round(dur / 60000.0)) + T.t(" \u05D3\u05E7'") + (guests.isEmpty() ? "" : "\n\uD83D\uDC65 " + guests) + "\n\n";
            try (FileOutputStream o = new FileOutputStream(txt)) { o.write((head + transcript).getBytes(StandardCharsets.UTF_8)); }

            // the summary into the meeting's notes
            JSONObject sum = null;
            try {
                String agenda = m == null ? "" : m.optString("notes");
                DocumentReference ref = Cloud.col("aiReq").document();
                Map<String, Object> q = new HashMap<>();
                q.put("text", "meetsum");
                q.put("q", new JSONObject().put("title", title).put("guests", guests).put("agenda", agenda.length() > 1500 ? agenda.substring(0, 1500) : agenda)
                        .put("transcript", transcript.length() > 300000 ? transcript.substring(0, 300000) : transcript).toString());
                q.put("kind", "meetsum"); q.put("lang", T.lang()); q.put("by", uid); q.put("at", System.currentTimeMillis());
                Tasks.await(ref.set(q), 2, TimeUnit.MINUTES);
                DocumentSnapshot d = await(ref, 4 * 60_000L);
                if ("done".equals(d.getString("status")) && d.getString("summaryJson") != null) sum = new JSONObject(d.getString("summaryJson"));
                Double ci = d.getDouble("costIls");
                if (ci != null) ils += ci;
            } catch (Exception ignored) { Err.log(ignored); }   // the transcript is kept even without a summary

            m = meeting(c, id);
            if (m == null) return null;
            JSONArray recs = m.optJSONArray("rec");
            if (recs == null) recs = new JSONArray();
            recs.put(new JSONObject().put("at", at).put("min", Math.max(1, Math.round(dur / 60000.0))).put("file", txt.getAbsolutePath())
                    .put("audio", new JSONArray(segs)).put("chars", transcript.length()).put("costIls", Math.round(ils * 100) / 100.0));
            m.put("rec", recs);
            m.put("transcript", transcript.length() > 200000 ? transcript.substring(0, 200000) : transcript);
            if (sum != null) { m.put("notes", fill(m.optString("notes"), sum)); m.put("aiSum", sum); }
            m.put("updated", System.currentTimeMillis());
            MeetingsActivity.Store.save(c, m.toString());
            CallLogger.prefs(c).edit().remove(FAIL + id).apply();
            return null;
        } catch (Exception e) {
            try {
                CallLogger.prefs(c).edit().putString(FAIL + id, new JSONObject().put("segs", new JSONArray(segs)).put("at", at).put("err", String.valueOf(e.getMessage())).toString()).apply();
            } catch (Exception ignored) { Err.log(ignored); }
            return String.valueOf(e.getMessage());
        }
    }

    private static String bullets(JSONArray a) {
        StringBuilder s = new StringBuilder();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            Object o = a.opt(i);
            if (o instanceof JSONObject) {
                JSONObject t = (JSONObject) o;
                s.append("\u2022 ").append(t.optString("what"));
                if (!t.optString("who").isEmpty()) s.append(" \u2013 ").append(t.optString("who"));
                if (!t.optString("due").isEmpty()) s.append(" (").append(t.optString("due")).append(")");
                s.append("\n");
            } else if (o != null) s.append("\u2022 ").append(o).append("\n");
        }
        return s.toString().trim();
    }

    /** The AI's summary into the notes: the template's empty "\u2022 " under each heading is filled; else a block is added. */
    static String fill(String notes, JSONObject sum) {
        String n = notes == null ? "" : notes;
        String[][] secs = {{"\uD83D\uDCDD " + T.t("\u05D4\u05E2\u05E8\u05D5\u05EA \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4:"), bullets(sum.optJSONArray("notes"))},
                {"\u2705 " + T.t("\u05D4\u05D7\u05DC\u05D8\u05D5\u05EA:"), bullets(sum.optJSONArray("decisions"))},
                {"\uD83D\uDCCC " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05DE\u05E9\u05DA (\u05DE\u05D9 / \u05DE\u05D4 / \u05E2\u05D3 \u05DE\u05EA\u05D9):"), bullets(sum.optJSONArray("tasks"))}};
        boolean any = false;
        for (String[] sc : secs) {
            if (sc[1].isEmpty() || n.indexOf(sc[0]) < 0) continue;
            String empty = sc[0] + "\n\u2022 ";
            if (n.contains(empty + "\n")) n = n.replace(empty + "\n", sc[0] + "\n" + sc[1] + "\n");
            else if (n.endsWith(empty)) n = n.substring(0, n.length() - empty.length()) + sc[0] + "\n" + sc[1];
            else n = n.replace(sc[0], sc[0] + "\n" + sc[1]);
            any = true;
        }
        String top = sum.optString("summary");
        StringBuilder b = new StringBuilder();
        if (!top.isEmpty()) b.append("\uD83E\uDD16 ").append(T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4:")).append("\n").append(top).append("\n\n");
        if (!any) {
            for (String[] sc : secs) if (!sc[1].isEmpty()) b.append(sc[0]).append("\n").append(sc[1]).append("\n\n");
            return (n.trim().isEmpty() ? "" : n.trim() + "\n\n") + b.toString().trim();
        }
        return b.toString() + n;
    }
}
