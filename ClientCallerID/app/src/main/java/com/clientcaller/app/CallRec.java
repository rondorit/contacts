package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.CallLog;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Transcribing phone calls, by choice. The phone's own dialer records the call (Samsung: automatic recording);
 * when a call ends, a notification asks "transcribe and summarize the call with ...?". On "yes" the recording is found
 * in the phone's call-recordings folder, cut into AAC parts and sent through the meeting transcript pipeline (MeetRec):
 * the call is kept as a meeting in the calendar with the full transcript and the AI summary.
 */
final class CallRec {
    private CallRec() { }

    static final String KEY_MODE = "callrec_mode";   // 0 off, 1 calls with clients, 2 every call
    private static final String CH = "callrec";
    private static final long MAX_PART = 6_000_000L;   // bytes of audio per part (the server takes ~7MB)

    static int mode(Context c) { return Modules.on(c, Modules.TRANSCRIBE) ? CallLogger.prefs(c).getInt(KEY_MODE, 0) : 0; }   // \uD83E\uDDFE the transcription module

    static String[] perms() {
        return Build.VERSION.SDK_INT >= 33 ? new String[]{"android.permission.READ_MEDIA_AUDIO"} : new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
    }

    private static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(new NotificationChannel(CH, T.t("\u05EA\u05DE\u05DC\u05D5\u05DC \u05E9\u05D9\u05D7\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
    }

    /** After a call ends (CallReceiver): offer to transcribe it. */
    static void afterCall(Context c) {
        int mode = mode(c);
        if (mode == 0) return;
        String number = null;
        long date = 0, dur = 0;
        int type = 0;
        try (Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE}, null, null, CallLog.Calls.DATE + " DESC")) {
            if (cur != null && cur.moveToFirst()) {
                number = cur.getString(0); date = cur.getLong(1); dur = cur.getLong(2); type = cur.getInt(3);
            }
        } catch (Exception e) {
            return;
        }
        if (number == null || dur < 15 || System.currentTimeMillis() - (date + dur * 1000) > 10 * 60_000L) return;
        if (type != CallLog.Calls.INCOMING_TYPE && type != CallLog.Calls.OUTGOING_TYPE) return;
        ClientStore s = Data.get(c);
        int row = s.find(number);
        String name = row >= 0 ? s.name(row) : "";
        if (name.isEmpty()) {
            try { name = PhoneContacts.name(c, number); } catch (Throwable ignored) { Err.log(ignored); }
        }
        if (mode == 1 && row < 0) return;
        String who = name == null || name.isEmpty() ? number : name;
        channel(c);
        Intent go = new Intent(c, Work.class).putExtra("number", number).putExtra("name", who).putExtra("client", row >= 0 ? s.name(row) : "")
                .putExtra("date", date).putExtra("dur", dur * 1000).putExtra("out", type == CallLog.Calls.OUTGOING_TYPE);
        PendingIntent pi = PendingIntent.getForegroundService(c, (int) (date / 1000), go, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(T.t("\uD83C\uDF99\uFE0F \u05DC\u05EA\u05DE\u05DC\u05DC \u05D5\u05DC\u05E1\u05DB\u05DD \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4?"))
                .setContentText(who + " \u00B7 " + Math.max(1, Math.round(dur / 60.0)) + T.t(" \u05D3\u05E7'"))
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, T.t("\uD83C\uDF99\uFE0F \u05EA\u05DE\u05DC\u05DC \u05D5\u05E1\u05DB\u05DD"), pi).build())
                .addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDD17 \u05E7\u05E9\u05E8 \u05D5\u05EA\u05DE\u05DC\u05DC\u2026"), PendingIntent.getActivity(c, (int) (date / 1000) + 1,
                        new Intent(c, CallRecsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .setAutoCancel(true)
                .build();
        c.getSystemService(NotificationManager.class).notify((int) (date / 1000), n);
    }

    /** The newest call recording saved since the call started (the phone's Recordings/Call folder). */
    static Uri findRecording(Context c, long callStart) {
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String where = MediaStore.Audio.Media.DATE_ADDED + ">=? AND (" + (Build.VERSION.SDK_INT >= 29 ? MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ? OR " : "")
                + MediaStore.Audio.Media.DATA + " LIKE ?)";
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(callStart / 1000 - 30));
        if (Build.VERSION.SDK_INT >= 29) args.add("%Call%");
        args.add("%/Call/%");
        try (Cursor cur = c.getContentResolver().query(base, new String[]{MediaStore.Audio.Media._ID}, where, args.toArray(new String[0]),
                MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            if (cur != null && cur.moveToFirst()) return ContentUris.withAppendedId(base, cur.getLong(0));
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    static final class NoAac extends Exception { NoAac(String m) { super(m); } }

    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};

    /** The recording's AAC frames as ADTS .aac files of up to MAX_PART bytes (what the transcript server takes). */
    static List<String> toAacParts(Context c, Uri uri, File dir) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        try { ex.setDataSource(c, uri, null); } catch (Exception x) { ex.release(); throw new NoAac(String.valueOf(x.getMessage())); }
        int track = -1;
        MediaFormat f = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat t = ex.getTrackFormat(i);
            if ("audio/mp4a-latm".equals(t.getString(MediaFormat.KEY_MIME))) { track = i; f = t; break; }
        }
        if (track < 0) { ex.release(); throw new NoAac(T.t("\u05E4\u05D5\u05E8\u05DE\u05D8 \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05DC\u05D0 \u05E0\u05EA\u05DE\u05DA (\u05DC\u05D0 AAC)")); }
        ex.selectTrack(track);
        int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), ri = 4;
        for (int i = 0; i < RATES.length; i++) if (RATES[i] == rate) ri = i;
        int profile = 2;   // AAC LC
        ByteBuffer csd = f.containsKey("csd-0") ? f.getByteBuffer("csd-0") : null;
        if (csd != null && csd.remaining() >= 1) profile = Math.max(1, (csd.get(0) & 0xFF) >> 3);
        dir.mkdirs();
        List<String> out = new ArrayList<>();
        ByteBuffer buf = ByteBuffer.allocate(1 << 16);
        FileOutputStream os = null;
        long written = 0;
        int k = 0;
        try {
            while (true) {
                buf.clear();
                int n = ex.readSampleData(buf, 0);
                if (n < 0) break;
                if (os == null || written > MAX_PART) {
                    if (os != null) os.close();
                    File p = new File(dir, "part" + (++k) + ".aac");
                    os = new FileOutputStream(p);
                    out.add(p.getAbsolutePath());
                    written = 0;
                }
                int len = n + 7;
                byte[] h = {(byte) 0xFF, (byte) 0xF1, (byte) (((profile - 1) << 6) | (ri << 2) | (ch >> 2)), (byte) (((ch & 3) << 6) | (len >> 11)),
                        (byte) ((len >> 3) & 0xFF), (byte) (((len & 7) << 5) | 0x1F), (byte) 0xFC};
                os.write(h);
                byte[] d = new byte[n];
                buf.get(d, 0, n);
                os.write(d);
                written += len;
                ex.advance();
            }
        } finally {
            if (os != null) os.close();
            ex.release();
        }
        if (out.isEmpty()) throw new Exception(T.t("\u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E8\u05D9\u05E7\u05D4"));
        return out;
    }


    // ------------------------------------------------------------------ linking a call (its transcript / summary) to other items

    /** The calendar's link object (shown on the meeting, opens the item) for a ticket / task / project. */
    static JSONObject link(String kind, String id, String title) {
        try {
            if (kind == null || id == null) return null;
            if ("ticket".equals(kind)) return new JSONObject().put("kind", "ticket").put("lid", id).put("cid", Sync.cloudDoc("t", Long.parseLong(id))).put("title", title);
            if ("task".equals(kind)) return new JSONObject().put("kind", "task").put("lid", id).put("cid", Sync.cloudDoc("k", Long.parseLong(id))).put("title", title);
            if ("project".equals(kind)) return new JSONObject().put("kind", "project").put("id", id).put("title", title);
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    /** The call's summary as text (for a note in the linked item). */
    static String summaryText(Context c, String meetingId) {
        JSONObject m = MeetRec.meeting(c, meetingId);
        if (m == null) return "";
        String when = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.ROOT).format(new java.util.Date(m.optLong("start")));
        StringBuilder b = new StringBuilder("\uD83D\uDCDE " + m.optString("title") + " (" + when + ")\n");
        JSONObject a = m.optJSONObject("aiSum");
        if (a != null) {
            if (!a.optString("summary").isEmpty()) b.append(a.optString("summary")).append("\n");
            JSONArray d = a.optJSONArray("decisions");
            for (int i = 0; d != null && i < d.length(); i++) b.append("\u2705 ").append(d.optString(i)).append("\n");
            JSONArray t = a.optJSONArray("tasks");
            for (int i = 0; t != null && i < t.length(); i++) {
                JSONObject x = t.optJSONObject(i);
                if (x != null) b.append("\uD83D\uDCCC ").append(x.optString("what")).append(x.optString("who").isEmpty() ? "" : " \u2013 " + x.optString("who")).append("\n");
            }
        } else {
            String tr = m.optString("transcript");
            b.append(tr.length() > 600 ? tr.substring(0, 600) + "\u2026" : tr).append("\n");
        }
        b.append(T.t("(\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05D4\u05DE\u05DC\u05D0 \u2013 \u05D1\u05D9\u05D5\u05DE\u05DF)"));
        return b.toString().trim();
    }

    /** Links the call kept as meeting meetingId to an item: a meeting (summary + transcript into its notes), a ticket / task /
     * project (the meeting's link + the summary as a note), a reminder or a list (the summary in its notes). */
    static void attach(Context c, String meetingId, String kind, String id, String title) {
        try {
            String sum = summaryText(c, meetingId);
            JSONObject m = MeetRec.meeting(c, meetingId);
            if (m == null || kind == null || id == null) return;
            if ("meeting".equals(kind)) {
                JSONObject t = MeetRec.meeting(c, id);
                if (t == null || id.equals(meetingId)) return;
                t.put("notes", (t.optString("notes").isEmpty() ? "" : t.optString("notes") + "\n\n") + sum);
                String tr = m.optString("transcript");
                if (!tr.isEmpty()) t.put("transcript", (t.optString("transcript").isEmpty() ? "" : t.optString("transcript") + "\n\n\u2014 " + m.optString("title") + " \u2014\n") + tr);
                t.put("updated", System.currentTimeMillis());
                MeetingsActivity.Store.save(c, t.toString());
                return;
            }
            JSONObject ln = link(kind, id, title);
            if (ln != null) { m.put("link", ln); m.put("updated", System.currentTimeMillis()); MeetingsActivity.Store.save(c, m.toString()); }
            if ("ticket".equals(kind)) TicketDb.get(c).addNote(Long.parseLong(id), sum);
            else if ("task".equals(kind)) {
                Tasks.Task t = Tasks.load(c, Long.parseLong(id));
                if (t != null) { t.notes = (t.notes.isEmpty() ? "" : t.notes + "\n\n") + sum; Tasks.save(c, t); }
            } else if ("project".equals(kind)) {
                JSONArray ps = ProjectsActivity.Store.all(c);
                for (int i = 0; i < ps.length(); i++) {
                    JSONObject p = ps.getJSONObject(i);
                    if (!id.equals(p.optString("id"))) continue;
                    p.put("notes", (p.optString("notes").isEmpty() ? "" : p.optString("notes") + "\n\n") + sum);
                    p.put("updated", System.currentTimeMillis());
                    ProjectsActivity.Store.save(c, p.toString());
                }
            } else if ("reminder".equals(kind) || "list".equals(kind)) {
                JSONObject r = Reminders.get(c, id);
                if (r != null) {
                    r = new JSONObject(r.toString());
                    r.put("notes", (r.optString("notes").isEmpty() ? "" : r.optString("notes") + "\n\n") + sum);
                    r.put("updated", System.currentTimeMillis());
                    Reminders.put(c, r, true);
                }
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Finds the recording, keeps the call as a meeting, and transcribes + summarizes it (foreground). */
    public static class Work extends Service {
        @Override public IBinder onBind(Intent i) { return null; }

        @Override
        public int onStartCommand(final Intent in, int flags, int startId) {
            channel(this);
            final String who = in == null ? "" : String.valueOf(in.getStringExtra("name"));
            Notification fg = new Notification.Builder(this, CH).setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle(T.t("\uD83C\uDF99\uFE0F \u05DE\u05EA\u05DE\u05DC\u05DC \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4\u2026")).setContentText(who).setOngoing(true).build();
            if (Build.VERSION.SDK_INT >= 29) startForeground(7302, fg, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(7302, fg);
            if (in == null) { stopSelf(); return START_NOT_STICKY; }
            final long date = in.getLongExtra("date", 0), dur = in.getLongExtra("dur", 0);
            getSystemService(NotificationManager.class).cancel((int) (date / 1000));
            new Thread(() -> {
                final Context c = getApplicationContext();
                String mid = in.getStringExtra("meetingId");
                String err = null, id = mid != null && !mid.isEmpty() ? mid : "call" + date;
                try {
                    String us = in.getStringExtra("uri");
                    Uri u = us != null ? Uri.parse(us) : findRecording(c, date);
                    if (u == null) throw new Exception(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D4\u05E7\u05DC\u05D8\u05D4 \u05E9\u05DC \u05D4\u05E9\u05D9\u05D7\u05D4 \u2013 \u05D1\u05D3\u05D5\u05E7 \u05E9\u05D4\u05E7\u05DC\u05D8\u05EA \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA \u05E4\u05D5\u05E2\u05DC\u05EA \u05D1\u05D7\u05D9\u05D9\u05D2\u05DF \u05D5\u05E9\u05D9\u05E9 \u05DC-On IT \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E7\u05D5\u05D1\u05E6\u05D9 \u05E9\u05DE\u05E2"));
                    List<String> segs;
                    String mime = "audio/aac";
                    File dir = new File(c.getExternalFilesDir(null), "callrec/" + id);
                    try {
                        segs = toAacParts(c, u, dir);
                    } catch (NoAac na) {
                        // WhatsApp voice notes (Opus / OGG), MP3, WAV...: sent as they are (small files)
                        dir.mkdirs();
                        String m0 = in.getStringExtra("mime"), path = u.getPath() == null ? "" : u.getPath().toLowerCase(java.util.Locale.ROOT);
                        mime = path.endsWith(".ogg") || path.endsWith(".opus") || (m0 != null && (m0.contains("ogg") || m0.contains("opus"))) ? "audio/ogg"
                                : path.endsWith(".mp3") || (m0 != null && m0.contains("mpeg")) ? "audio/mp3" : path.endsWith(".wav") ? "audio/wav"
                                : path.endsWith(".flac") ? "audio/flac" : m0 != null && m0.startsWith("audio/") ? m0 : "audio/ogg";
                        File raw = new File(dir, "audio." + mime.substring(6));
                        try (java.io.InputStream is = c.getContentResolver().openInputStream(u); FileOutputStream os = new FileOutputStream(raw)) {
                            byte[] b = new byte[65536];
                            for (int n; (n = is.read(b)) > 0; ) os.write(b, 0, n);
                        }
                        if (raw.length() > 7_000_000L) throw new Exception(T.t("\u05E7\u05D5\u05D1\u05E5 \u05D4\u05E9\u05DE\u05E2 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9 \u05DC\u05EA\u05DE\u05DC\u05D5\u05DC (\u05E2\u05D3 \u05DB-7MB \u05D1\u05E4\u05D5\u05E8\u05DE\u05D8 \u05D4\u05D6\u05D4)"));
                        segs = new ArrayList<>();
                        segs.add(raw.getAbsolutePath());
                    }
                    String title = in.getStringExtra("title") != null ? in.getStringExtra("title") + " \u2013 " + who : "\uD83D\uDCDE " + (in.getBooleanExtra("out", false) ? T.t("\u05E9\u05D9\u05D7\u05D4 \u05D0\u05DC ") : T.t("\u05E9\u05D9\u05D7\u05D4 \u05DE")) + who;
                    JSONObject m = MeetRec.meeting(c, id);
                    if (m == null) {
                        m = new JSONObject();
                        m.put("id", id); m.put("title", title); m.put("start", date); m.put("end", date + Math.max(60_000L, dur));
                        m.put("client", in.getStringExtra("client")); m.put("who", new JSONArray());
                        String sup = in.getStringExtra("supplier");
                        m.put("notes", T.t("\uD83D\uDCDE \u05E9\u05D9\u05D7\u05EA \u05D8\u05DC\u05E4\u05D5\u05DF") + (in.getStringExtra("number") == null ? "" : " \u00B7 " + in.getStringExtra("number"))
                                + (sup == null || sup.isEmpty() ? "" : "\n" + T.t("\uD83C\uDFED \u05E1\u05E4\u05E7 / \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA: ") + sup));
                        if (sup != null && !sup.isEmpty()) m.put("supplier", sup);
                        JSONObject ln = link(in.getStringExtra("linkKind"), in.getStringExtra("linkId"), in.getStringExtra("linkTitle"));
                        if (ln != null) m.put("link", ln);
                        m.put("call", true); m.put("updated", System.currentTimeMillis());
                        MeetingsActivity.Store.save(c, m.toString());
                    }
                    if (mid != null && !mid.isEmpty()) {
                        JSONObject mm = MeetRec.meeting(c, mid);
                        if (mm != null) title = mm.optString("title", title);
                    }
                    err = MeetRec.process(c, id, title, segs, date, dur, mime);
                    if (err == null && in.getStringExtra("linkKind") != null) attach(c, id, in.getStringExtra("linkKind"), in.getStringExtra("linkId"), in.getStringExtra("linkTitle"));
                } catch (Exception e) {
                    err = String.valueOf(e.getMessage());
                }
                Notification.Builder b = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_btn_speak_now).setAutoCancel(true);
                if (err == null) b.setContentTitle(T.t("\u2705 \u05E1\u05D9\u05DB\u05D5\u05DD \u05D4\u05E9\u05D9\u05D7\u05D4 \u05DE\u05D5\u05DB\u05DF")).setContentText(who).setContentIntent(MeetRec.openMeeting(c, id));
                else b.setContentTitle(T.t("\u05D4\u05EA\u05DE\u05DC\u05D5\u05DC \u05E0\u05DB\u05E9\u05DC")).setContentText(err).setStyle(new Notification.BigTextStyle().bigText(err));
                c.getSystemService(NotificationManager.class).notify(("callrecdone" + date).hashCode(), b.build());
                stopForeground(true);
                stopSelf();
            }).start();
            return START_NOT_STICKY;
        }
    }
}
