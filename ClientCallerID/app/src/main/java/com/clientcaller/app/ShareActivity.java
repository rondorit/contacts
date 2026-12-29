package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Receives text shared from another app (a call transcript from SpeakApp, a WhatsApp message,
 * an email...) and attaches it to a service ticket.
 */
public class ShareActivity extends Activity {
    private String text;
    /** From a WhatsApp chat export: the chat name (client), its phone, and a subject. */
    private String waName = "", waPhone = "", waTitle = "";
    private WaExport.Parsed waParsed;
    /** The e-mail's sender as found (for "this address = this client" learning). */
    private MailClient.Hit mailHit;
    private TextView whoName, whoHow;
    /** Opened from a tap on a location (WhatsApp / another app), not shared. */
    private boolean fromView;
    private String viewUri = "";

    private void showWho(String how) {
        if (whoName == null) return;
        if (waName.isEmpty()) {
            whoName.setText("\uD83D\uDC64 " + T.t("\u05DC\u05D0 \u05D6\u05D5\u05D4\u05D4 \u05DC\u05E7\u05D5\u05D7"));
            String s = mailHit != null && !mailHit.sender.isEmpty() ? T.t("\u05D4\u05E9\u05D5\u05DC\u05D7: ") + mailHit.sender + (mailHit.addr.isEmpty() ? "" : " <" + mailHit.addr + ">")
                    : mailHit != null && !mailHit.addr.isEmpty() ? T.t("\u05D4\u05E9\u05D5\u05DC\u05D7: ") + mailHit.addr : "";
            whoHow.setText((s.isEmpty() ? "" : s + "\n") + T.t("\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7 \u05DB\u05D3\u05D9 \u05E9\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 / \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05EA\u05D9\u05E4\u05EA\u05D7 \u05E2\u05DC\u05D9\u05D5"));
            return;
        }
        whoName.setText("\uD83D\uDC64 " + T.t("\u05DC\u05E7\u05D5\u05D7: ") + waName + (waPhone.isEmpty() ? "" : " \u00B7 " + waPhone));
        whoHow.setText(how + (waTitle.isEmpty() ? "" : (how.isEmpty() ? "" : "\n") + T.t("\u05E0\u05D5\u05E9\u05D0: ") + waTitle));
    }

    /** 0 = last message, 1 = last day, 2 = whole chat. */
    private String pickWa(int k) {
        if (waParsed == null) return text;
        String r = k == 0 ? waParsed.last : k == 2 ? waParsed.all : waParsed.body;
        return r == null || r.isEmpty() ? waParsed.body : r;
    }
    private EditText search;
    private LinearLayout list;

    /** A meeting in the calendar at the shared place (title and time are left to the user). */
    private void meetingAt(String place, String address, double lat, double lng, String notes) {
        try {
            org.json.JSONObject pre = new org.json.JSONObject().put("place", place).put("address", address);
            if (notes != null && !notes.isEmpty()) pre.put("notes", notes);
            if (lat != 0 || lng != 0) pre.put("lat", lat).put("lng", lng);
            startActivity(new Intent(this, MeetingsActivity.class).putExtra("pre", pre.toString()));
        } catch (Exception e) { Err.log(e); }
    }

    private void placeShare(final String shared) {
        TextView wait = Ui.text(this, "\uD83D\uDCCD " + T.t("\u05DE\u05E7\u05D5\u05DD \u05DE-Google Maps"), 16, Theme.TEXT_SECONDARY, false);
        wait.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), 0);
        setContentView(wait);
        // 0 = meeting, 1 = reminder, 2 = task, 3 = attach to a ticket
        final List<Integer> codes = new ArrayList<>();
        List<String> opts = new ArrayList<>();
        if (Modules.on(this, Modules.CALENDAR)) { codes.add(0); opts.add("\uD83D\uDCC5 " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D1\u05DE\u05E7\u05D5\u05DD \u05D4\u05D6\u05D4")); }
        codes.add(1); opts.add("\uD83D\uDD14 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4 \u05D1\u05DE\u05E7\u05D5\u05DD \u05D4\u05D6\u05D4"));
        codes.add(2); opts.add("\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D1\u05DE\u05E7\u05D5\u05DD \u05D4\u05D6\u05D4"));
        if (!fromView) { codes.add(3); opts.add("\uD83D\uDCCE " + T.t("\u05E6\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA")); }
        if (fromView) { codes.add(4); opts.add("\uD83D\uDDFA\uFE0F " + T.t("\u05E4\u05EA\u05D7 \u05D1\u05DE\u05E4\u05D5\u05EA / \u05D1\u05E0\u05D9\u05D5\u05D5\u05D8")); }
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCCD " + T.t("\u05DE\u05E7\u05D5\u05DD \u05DE-Google Maps")).setItems(opts.toArray(new String[0]), (d, which) -> {
            final int w = codes.get(which);
            if (w == 3) { getIntent().putExtra("no_place_offer", true); recreate(); return; }
            if (w == 4) { openElsewhere(); return; }
            final boolean[] got = {false};
            // the link could not be read (Geo shows why): close instead of staying on an empty screen
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { if (!got[0] && !isFinishing()) finish(); }, 25000);
            Geo.resolve(this, shared, (name, address, lat, lng) -> {
                if (got[0] || isFinishing()) return;
                got[0] = true;
                String n = !name.isEmpty() ? name : !address.isEmpty() ? address : T.t("\u05DE\u05E7\u05D5\u05DD \u05DE-Google Maps");
                try {
                    if (w == 0) {
                        meetingWithChat(name.isEmpty() && address.isEmpty() ? n : name, address, lat, lng);
                        return;   // meetingWithChat finishes (it may ask who the meeting is with)
                    } else if (w == 1) {
                        org.json.JSONObject pre = new org.json.JSONObject().put("text", "").put("place",
                                new org.json.JSONObject().put("name", n).put("address", address).put("lat", lat).put("lng", lng));
                        startActivity(new Intent(this, RemindersActivity.class).putExtra("rem_new", pre.toString()));
                    } else {
                        startActivity(new Intent(this, TasksActivity.class).putExtra("new", true)
                                .putExtra("place", n).putExtra("place_lat", lat).putExtra("place_lng", lng));
                    }
                } catch (Exception e) { Err.log(e); }
                finish();
            });
        }).setOnCancelListener(d -> finish()).show();
    }

    /** The location in the maps / navigation apps (not On IT again). */
    private void openElsewhere() {
        try {
            Intent v = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(viewUri));
            Intent ch = Intent.createChooser(v, T.t("\u05E4\u05EA\u05D7 \u05D1\u05DE\u05E4\u05D5\u05EA / \u05D1\u05E0\u05D9\u05D5\u05D5\u05D8"));
            ch.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[]{
                    new android.content.ComponentName(this, ShareActivity.class), new android.content.ComponentName(getPackageName(), "com.clientcaller.app.PlaceOpen")});
            startActivity(ch);
        } catch (Exception e) { Err.log(e); }
        finish();
    }

    /** A meeting at the place with the WhatsApp contact it came from; the AI reads the chat for the day and time. */
    private void meetingWithChat(final String place, final String address, final double lat, final double lng) {
        final long now = System.currentTimeMillis();
        final List<WaRecent.Chat> chats = WaRecent.load(this);
        WaRecent.Chat c = WaRecent.forLocation(chats, now);
        if (c != null) { openChatMeeting(c, place, address, lat, lng, now); return; }
        final List<WaRecent.Chat> recent = new ArrayList<>();
        for (WaRecent.Chat x : chats) if (x.last() > now - 6 * 3600_000L) recent.add(x);
        if (recent.isEmpty()) { meetingAt(place, address, lat, lng, null); finish(); return; }
        String[] names = new String[recent.size() + 1];
        for (int i = 0; i < recent.size(); i++) names[i] = "\uD83D\uDC64 " + recent.get(i).name;
        names[recent.size()] = T.t("\u05D1\u05DC\u05D9 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8");
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCC5 " + T.t("\u05E2\u05DD \u05DE\u05D9 \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4?")).setItems(names, (d, i) -> {
            if (i < recent.size()) openChatMeeting(recent.get(i), place, address, lat, lng, now);
            else { meetingAt(place, address, lat, lng, null); finish(); }
        }).setOnCancelListener(d -> finish()).show();
    }

    private void openChatMeeting(WaRecent.Chat c, String place, String address, double lat, double lng, long now) {
        try {
            String client = c.name;
            int r = CallPopup.findClientRow(this, c.name);
            if (r >= 0) { String nm = Data.get(this).name(r); if (nm != null && !nm.trim().isEmpty()) client = nm.trim(); }
            org.json.JSONObject at = new org.json.JSONObject().put("place", place).put("address", address).put("client", client);
            if (lat != 0 || lng != 0) at.put("lat", lat).put("lng", lng);
            String chat = WaRecent.asText(c, now);
            startActivity(new Intent(this, MeetingsActivity.class).putExtra("chatText", chat).putExtra("chatAt", at.toString()));
        } catch (Exception e) { Err.log(e); }
        finish();
    }

    /** A street address in a shared message (WhatsApp): a meeting at that address, or the usual ticket screen. */
    private void addressShare(final String addr) {
        TextView wait = Ui.text(this, "\uD83D\uDCCD " + addr, 16, Theme.TEXT_SECONDARY, false);
        wait.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), 0);
        setContentView(wait);
        String[] opts = {"\uD83D\uDCC5 " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D1\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05D6\u05D5"), "\uD83D\uDCCB " + T.t("\u05D0\u05E4\u05E9\u05E8\u05D5\u05D9\u05D5\u05EA \u05E0\u05D5\u05E1\u05E4\u05D5\u05EA (\u05E7\u05E8\u05D9\u05D0\u05D4, \u05DE\u05E9\u05D9\u05DE\u05D4, \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA\u2026)")};
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCCD " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA: ") + addr).setItems(opts, (d, w) -> {
            if (w == 1) { getIntent().putExtra("no_place_offer", true); recreate(); return; }
            Toast.makeText(this, T.t("\u05DE\u05D0\u05EA\u05E8 \u05D0\u05EA \u05D4\u05DB\u05EA\u05D5\u05D1\u05EA\u2026"), Toast.LENGTH_SHORT).show();
            final boolean[] done = {false};
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            final java.util.function.Consumer<double[]> open = ll -> {
                if (done[0] || isFinishing()) return;
                done[0] = true;
                meetingAt("", addr, ll == null ? 0 : ll[0], ll == null ? 0 : ll[1], text);
                finish();
            };
            h.postDelayed(() -> open.accept(null), 6000);   // no geocoder answer: the meeting with the address only
            new Thread(() -> {
                double[] ll = null;
                try {
                    List<android.location.Address> r = new android.location.Geocoder(this, new Locale("he", "IL")).getFromLocationName(addr, 1);
                    if (r != null && !r.isEmpty()) ll = new double[]{r.get(0).getLatitude(), r.get(0).getLongitude()};
                } catch (Exception e) { Err.log(e); }
                final double[] f = ll;
                h.post(() -> open.accept(f));
            }).start();
        }).setOnCancelListener(d -> finish()).show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        // A tap on a location (WhatsApp, a geo: link): the place menu with a meeting with the chat's contact.
        if (Intent.ACTION_VIEW.equals(in.getAction()) && in.getData() != null) {
            viewUri = in.getData().toString();
            String g = GeoUri.text(viewUri);
            if (g == null) { finish(); return; }
            fromView = true;
            text = g;
            placeShare(g);
            return;
        }
        // A voice message (WhatsApp) / an audio file: transcribe, summarize and link it (the recordings screen).
        android.net.Uri au = in.getParcelableExtra(Intent.EXTRA_STREAM);
        String aty = in.getType() == null ? "" : in.getType().toLowerCase(java.util.Locale.ROOT);
        if (au != null && (aty.startsWith("audio/") || aty.equals("application/ogg"))) {
            try {
                String ext = aty.contains("ogg") || aty.contains("opus") ? "ogg" : aty.contains("mpeg") || aty.contains("mp3") ? "mp3" : aty.contains("wav") ? "wav"
                        : aty.contains("amr") ? "amr" : aty.contains("flac") ? "flac" : "m4a";
                java.io.File dir = new java.io.File(getExternalFilesDir(null), "shared-audio");
                dir.mkdirs();
                java.io.File f = new java.io.File(dir, "voice-" + System.currentTimeMillis() + "." + ext);
                try (java.io.InputStream is = getContentResolver().openInputStream(au); java.io.OutputStream os = new java.io.FileOutputStream(f)) {
                    byte[] b = new byte[65536];
                    for (int n; (n = is.read(b)) > 0; ) os.write(b, 0, n);
                }
                startActivity(new Intent(this, CallRecsActivity.class).putExtra("sharedFile", f.getAbsolutePath()).putExtra("sharedMime", aty));
            } catch (Exception ex) {
                android.widget.Toast.makeText(this, T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E0\u05E7\u05E8\u05D0: ") + ex.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            }
            finish();
            return;
        }
        // Screenshot / photo shared: attach it to a ticket or a task.
        if (in.getType() != null && in.getType().startsWith("image/")) {
            imageShare(in);
            return;
        }
        // Other files (PDF, Excel, \u2026 \u2013 e.g. an e-mail attachment from Outlook / Gmail): attach them as files.
        if (attachable(in)) {
            imageShare(in);
            return;
        }
        CharSequence body = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        // A shared file wins over the text that comes with it: WhatsApp "Export chat" sends the chat as a file
        // plus a line for e-mail ("Chat history is attached as \u2026 file to this email").
        boolean hasStream = in.getParcelableExtra(Intent.EXTRA_STREAM) != null
                || (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction()) && in.getParcelableArrayListExtra(Intent.EXTRA_STREAM) != null);
        if (hasStream) {
            String fromFile = sharedFileText(in);
            if (fromFile != null && !fromFile.trim().isEmpty()) body = fromFile;
        }
        if (body == null || body.toString().trim().isEmpty()) {
            // Shared as a file (.txt / .docx)?
            android.net.Uri uri = null;
            String fileText = null;
            if (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction())) {
                // Several files (WhatsApp export): use the chat text, skip media.
                java.util.ArrayList<android.net.Uri> all = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (all != null) for (android.net.Uri u : all) {
                    String n = String.valueOf(u.getLastPathSegment()).toLowerCase(java.util.Locale.ROOT);
                    if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".opus")
                            || n.endsWith(".mp4") || n.endsWith(".mp3") || n.endsWith(".pdf")) continue;
                    String t = readFileText(u, in.getType());
                    if (t != null && !t.trim().isEmpty()) { uri = u; fileText = t; break; }
                }
            } else {
                uri = in.getParcelableExtra(Intent.EXTRA_STREAM);
                fileText = uri == null ? null : readFileText(uri, in.getType());
            }
            if (fileText == null || fileText.trim().isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05DE\u05D4 \u05E9\u05E9\u05D5\u05EA\u05E3"))
                        .setMessage(T.t("\u05D4\u05EA\u05E7\u05D1\u05DC: ") + in.getType() + (uri == null ? "" : "\n" + uri.getLastPathSegment())
                                + T.t("\n\n\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E2\u05EA\u05D9\u05E7 \u05D0\u05EA \u05D4\u05D8\u05E7\u05E1\u05D8 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D4\u05E9\u05E0\u05D9\u05D9\u05D4, \u05D5\u05DC\u05D4\u05D3\u05D1\u05D9\u05E7 \u05D0\u05D5\u05EA\u05D5 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DB\u05E4\u05EA\u05D5\u05E8 \"\uD83D\uDCCB \u05D4\u05D3\u05D1\u05E7\"."))
                        .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> finish())
                        .setOnCancelListener(d -> finish())
                        .show();
                return;
            }
            body = fileText;
        }
        text = (subject == null || subject.trim().isEmpty() ? "" : subject.trim() + "\n") + body.toString().trim();
        // A place shared from Google Maps while a task waits for it: back to the task.
        if (Geo.waiting() && Geo.isMapsText(text)) {
            Geo.sharedG = text;
            startActivity(new Intent(this, Geo.returnTo != null ? Geo.returnTo : TasksActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            finish();
            return;
        }
        // A place shared from Google Maps with nothing waiting for it: a new reminder / task at that place.
        if (Geo.isMapsText(text) && text.length() < 700 && !in.getBooleanExtra("no_place_offer", false)) {
            placeShare(text);
            return;
        }
        // A street address in a short message (WhatsApp): offer a meeting there.
        if (!in.getBooleanExtra("no_place_offer", false) && (subject == null || subject.trim().isEmpty()) && !hasStream) {
            String addr = AddrText.find(text);
            if (addr != null && Modules.on(this, Modules.CALENDAR)) { addressShare(addr); return; }
        }
        // WhatsApp "Export chat": only the conversation (last day), client = chat name, subject = latest message.
        WaExport.Parsed wa = WaExport.parse(text);
        if (wa != null) {
            waParsed = wa;
            if (!wa.body.isEmpty()) text = pickWa(CallLogger.prefs(this).getInt("wa_keep", 0));
            waName = wa.chatName;
            waTitle = wa.title;
            int r = waName.isEmpty() ? -1 : CallPopup.findClientRow(this, waName);
            if (r >= 0) {
                waPhone = Data.get(this).firstPhone(r);
            } else if (!waName.isEmpty()) {
                try {
                    java.util.List<String> ns = PhoneContacts.numbersForName(this, waName);
                    if (!ns.isEmpty()) waPhone = ns.get(0);
                } catch (Exception ignored) { Err.log(ignored); }
            }
        }
        // An e-mail (Gmail / Outlook / Samsung Email): the client by the sender, the subject as the title.
        String mailHow = "";
        String refPkg = "";
        try { android.net.Uri ref = getReferrer(); refPkg = ref == null ? "" : String.valueOf(ref.getHost()); } catch (Exception ignored) { Err.log(ignored); }
        boolean mailApp = refPkg.startsWith("com.microsoft.office.outlook") || refPkg.startsWith("com.google.android.gm") || refPkg.contains("email");
        final String shareSubject = subject == null ? "" : subject;
        if (wa == null && (mailApp || MailClient.looksLikeMail(text, subject))) {
            MailClient.Hit mh = MailClient.find(this, text, subject);
            mailHit = mh;
            if (!mh.name.isEmpty()) { waName = mh.name; waPhone = mh.phone; mailHow = mh.how; }
            if (!mh.subject.isEmpty()) waTitle = mh.subject.length() > 80 ? mh.subject.substring(0, 80) + "\u2026" : mh.subject;
        }
        setTitle(T.t("\u05E6\u05D9\u05E8\u05D5\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 40));
        box.addView(Theme.header(this, T.t("\u05E6\u05D9\u05E8\u05D5\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA")));

        box.addView(Ui.sectionTitle(this, T.t("\u05D4\u05D8\u05E7\u05E1\u05D8 \u05E9\u05D4\u05EA\u05E7\u05D1\u05DC")));
        LinearLayout preview = Ui.card(this);
        TextView pv = Ui.text(this, text.length() > 600 ? text.substring(0, 600) + "\u2026" : text, 14, Ui.TEXT, false);
        preview.addView(pv);
        if (waParsed != null) {
            // What to keep from the WhatsApp chat (remembered for next time).
            LinearLayout seg = new LinearLayout(this);
            seg.setBackground(Ui.rounded(0xFF172022, 8, this));
            seg.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
            final String[] opts = {T.t("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), T.t("\u05D4\u05D9\u05D5\u05DD \u05D4\u05D0\u05D7\u05E8\u05D5\u05DF"), T.t("\u05DB\u05DC \u05D4\u05E9\u05D9\u05D7\u05D4")};
            final TextView[] segs = new TextView[opts.length];
            final Runnable[] paint = new Runnable[1];
            paint[0] = () -> {
                int k = CallLogger.prefs(this).getInt("wa_keep", 0);
                for (int i = 0; i < segs.length; i++) {
                    segs[i].setTextColor(i == k ? Theme.ON_MINT : Theme.TEXT_PRIMARY);
                    segs[i].setBackground(i == k ? Ui.rounded(Theme.MINT, 6, this) : null);
                }
            };
            for (int i = 0; i < opts.length; i++) {
                final int k = i;
                TextView b = Ui.text(this, opts[i], 13, Theme.TEXT_PRIMARY, true);
                b.setGravity(android.view.Gravity.CENTER);
                b.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
                b.setOnClickListener(v -> {
                    CallLogger.prefs(this).edit().putInt("wa_keep", k).apply();
                    text = pickWa(k);
                    pv.setText(text.length() > 600 ? text.substring(0, 600) + "\u2026" : text);
                    paint[0].run();
                });
                segs[i] = b;
                seg.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            paint[0].run();
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
            slp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            box.addView(seg, slp);
        }
        box.addView(preview, Ui.cardParams(this));
        if (wa == null) {
            // The client of the new ticket / task: as found, or picked here (one tap) \u2013 remembered for this sender.
            LinearLayout who = Ui.card(this);
            whoName = Ui.text(this, "", 15, Ui.TEXT, true);
            whoHow = Ui.text(this, "", 12, Ui.MUTED, false);
            who.addView(whoName);
            who.addView(whoHow);
            TextView pick = Ui.text(this, "\uD83D\uDC64 " + T.t("\u05D1\u05D7\u05E8 / \u05D4\u05D7\u05DC\u05E3 \u05DC\u05E7\u05D5\u05D7"), 14, Theme.MINT, true);
            pick.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 2));
            pick.setOnClickListener(v -> ClientPick.show(this, !waName.isEmpty() ? waName : mailHit != null ? mailHit.sender : "", (n, ph) -> {
                waName = n;
                waPhone = ph;
                if (mailHit != null && !mailHit.addr.isEmpty()) {
                    MailClient.learn(this, mailHit.addr, n, ph);
                    showWho(T.t("\u05E0\u05D1\u05D7\u05E8 \u2013 \u05D9\u05D6\u05D5\u05D4\u05D4 \u05DB\u05DA \u05D1\u05E4\u05E2\u05DD \u05D4\u05D1\u05D0\u05D4 \u05DE\u05DE\u05D9 \u05E9\u05E9\u05DC\u05D7 (") + mailHit.addr + ")");
                } else showWho(T.t("\u05E0\u05D1\u05D7\u05E8"));
            }));
            who.addView(pick);
            box.addView(who, Ui.cardParams(this));
            showWho(mailHow);
            // a shared e-mail without its headers (Outlook): the sender from the mailbox by the subject
            if (waName.isEmpty() && mailHit != null && OutlookMail.on(this)) {
                final String subj = !shareSubject.isEmpty() ? shareSubject : text.split("\n")[0];
                whoHow.setText("\u23F3 " + T.t("\u05DE\u05D7\u05E4\u05E9 \u05D0\u05EA \u05D4\u05E9\u05D5\u05DC\u05D7 \u05D1\u05EA\u05D9\u05D1\u05EA Outlook\u2026"));
                new Thread(() -> {
                    String[] snd = OutlookMail.senderOf(this, subj);
                    final MailClient.Hit h = snd == null ? null : MailClient.bySender(this, snd[0], snd[1]);
                    runOnUiThread(() -> {
                        if (h == null) { showWho(""); return; }
                        mailHit.addr = h.addr;
                        mailHit.sender = h.sender;
                        if (!h.name.isEmpty() && waName.isEmpty()) { waName = h.name; waPhone = h.phone; showWho(h.how + " (Outlook)"); }
                        else showWho("");
                    });
                }).start();
            }
        }

        box.addView(Ui.rowCard(this, T.t("\uD83D\uDCDD  \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05E2\u05DD \u05D4\u05D8\u05E7\u05E1\u05D8"), T.t("\u05D4\u05D8\u05E7\u05E1\u05D8 \u05D9\u05D9\u05DB\u05E0\u05E1 \u05DC\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05EA\u05E7\u05DC\u05D4"), "", 0, v -> {
            Intent ni = new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_DESC, text);
            if (!waTitle.isEmpty()) ni.putExtra(TicketActivity.EXTRA_TITLE_NEW, waTitle);
            if (!waName.isEmpty()) ni.putExtra(TicketActivity.EXTRA_NAME, waName).putExtra(TicketActivity.EXTRA_PHONE, waPhone);
            startActivity(ni);
            finish();
        }), Ui.cardParams(this));

        box.addView(Ui.rowCard(this, T.t("\u2705  \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DE\u05D4\u05D8\u05E7\u05E1\u05D8"), T.t("\u05D4\u05E9\u05D5\u05E8\u05D4 \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 \u05EA\u05D4\u05D9\u05D4 \u05DB\u05D5\u05EA\u05E8\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4"), "", 0, v -> {
            String first = waTitle.isEmpty() ? text.split("\n")[0].trim() : waTitle;
            if (first.length() > 80) first = first.substring(0, 80) + "\u2026";
            HebrewWhen.Parsed p = HebrewWhen.parse(first);
            Intent ti = new Intent(this, TasksActivity.class).putExtra("new", true)
                    .putExtra("title", p.rest).putExtra("notes", text).putExtra("due", p.when);
            if (!waName.isEmpty()) ti.putExtra(TicketActivity.EXTRA_NAME, waName).putExtra(TicketActivity.EXTRA_PHONE, waPhone);
            startActivity(ti);
            finish();
        }), Ui.cardParams(this));

        // A reminder: the AI finds what to do and when; the text stays in its notes.
        if (Modules.on(this, Modules.REMINDERS)) box.addView(Ui.rowCard(this, "\uD83D\uDD14  " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE\u05D4\u05D8\u05E7\u05E1\u05D8"), T.t("\u05D4-AI \u05DE\u05D5\u05E6\u05D0 \u05DE\u05D4 \u05E6\u05E8\u05D9\u05DA \u05DC\u05E2\u05E9\u05D5\u05EA \u05D5\u05DE\u05EA\u05D9; \u05D4\u05D8\u05E7\u05E1\u05D8 \u05E0\u05E9\u05DE\u05E8 \u05D1\u05D4\u05E2\u05E8\u05D5\u05EA \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"), "", 0, v -> {
            startActivity(new Intent(this, RemindersActivity.class).putExtra("chat", text));
            finish();
        }), Ui.cardParams(this));

        // A meeting: a new one from the text (AI finds the date, time and place), or the text added to an existing one.
        if (Modules.on(this, Modules.CALENDAR)) box.addView(Ui.rowCard(this, "\uD83D\uDCC5  " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D4 \u2013 \u05D7\u05D3\u05E9\u05D4 \u05D0\u05D5 \u05DC\u05E6\u05E8\u05E3 \u05DC\u05E7\u05D9\u05D9\u05DE\u05EA"), T.t("\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DE\u05D4\u05D8\u05E7\u05E1\u05D8 (\u05D4-AI \u05DE\u05D5\u05E6\u05D0 \u05EA\u05D0\u05E8\u05D9\u05DA, \u05E9\u05E2\u05D4 \u05D5\u05DE\u05E7\u05D5\u05DD), \u05D0\u05D5 \u05D4\u05D5\u05E1\u05E4\u05D4 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA \u05E9\u05DC \u05E4\u05D2\u05D9\u05E9\u05D4 \u05E7\u05D9\u05D9\u05DE\u05EA"), "", 0, v -> {
            startActivity(new Intent(this, MeetingsActivity.class).putExtra("pasteText", text));
            finish();
        }), Ui.cardParams(this));

        box.addView(Ui.rowCard(this, "\uD83D\uDCCC  " + T.t("\u05E6\u05D9\u05E8\u05D5\u05E3 \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E7\u05D9\u05D9\u05DE\u05EA"), T.t("\u05D4\u05D8\u05E7\u05E1\u05D8 \u05D9\u05EA\u05D5\u05D5\u05E1\u05E3 \u05DC\u05E4\u05E8\u05D8\u05D9 \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4"), "", 0, v -> {
            final List<Tasks.Task> open = new java.util.ArrayList<>();
            for (Tasks.Task k : Tasks.all(this)) if (!k.isDone()) open.add(k);
            if (open.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); return; }
            String[] items = new String[open.size()];
            for (int i = 0; i < open.size(); i++) {
                Tasks.Task k = open.get(i);
                items[i] = k.title + (k.client.isEmpty() ? "" : "  \u2022  " + k.client);
            }
            new AlertDialog.Builder(this).setTitle("\uD83D\uDCCC " + T.t("\u05DC\u05D0\u05D9\u05D6\u05D5 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC\u05E6\u05E8\u05E3?")).setItems(items, (d, w) -> {
                Tasks.Task k = open.get(w);
                String stamp = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date());
                k.notes = (k.notes.isEmpty() ? "" : k.notes + "\n") + stamp + "  \uD83D\uDCC4 " + T.t("\u05D8\u05E7\u05E1\u05D8 \u05DE\u05E9\u05D5\u05EA\u05E3:") + "\n" + text;
                Tasks.save(this, k);
                Toast.makeText(this, T.t("\u05E6\u05D5\u05E8\u05E3 \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4: ") + k.title, Toast.LENGTH_SHORT).show();
                finish();
            }).show();
        }), Ui.cardParams(this));

        box.addView(Ui.sectionTitle(this, T.t("\u05D0\u05D5 \u05E6\u05D9\u05E8\u05D5\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E7\u05D9\u05D9\u05DE\u05EA")));
        search = new EditText(this);
        search.setHint(T.t("\uD83D\uDD0D  \u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E7\u05D5\u05D7 \u05D0\u05D5 \u05E0\u05D5\u05E9\u05D0\u2026"));
        search.setSingleLine(true);
        search.setBackground(Theme.fieldBg(this));
        search.setTextColor(Theme.TEXT_PRIMARY);
        search.setHintTextColor(Theme.TEXT_TERTIARY);
        search.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { refresh(); }
        });
        box.addView(search, Ui.cardParams(this));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        setContentView(sv);
        He.rtl(this);
        refresh();
    }

    /** Text of a shared .txt or .docx file; null if it can't be read as text. */
    // ------------------------------------------------------------------ images (screenshots)

    /** A shared file that is not text to read (not .txt / .docx / a WhatsApp export). */
    private boolean attachable(Intent in) {
        String ty = in.getType() == null ? "" : in.getType().toLowerCase(java.util.Locale.ROOT);
        boolean stream = in.getParcelableExtra(Intent.EXTRA_STREAM) != null
                || (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction()) && in.getParcelableArrayListExtra(Intent.EXTRA_STREAM) != null);
        if (!stream) return false;
        if (ty.startsWith("text/") || ty.contains("wordprocessingml") || ty.contains("zip")) return false;
        if (ty.equals("application/octet-stream")) {
            android.net.Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            String n = u == null ? "" : String.valueOf(u.getLastPathSegment()).toLowerCase(java.util.Locale.ROOT);
            if (n.endsWith(".txt") || n.endsWith(".docx") || n.endsWith(".zip")) return false;
        }
        return true;
    }

    /** Images to the photos, other files to the attached files \u2013 of "t12" / "k5". */
    private int store(java.util.List<android.net.Uri> uris, String prefix) {
        java.util.List<android.net.Uri> img = new java.util.ArrayList<>();
        int added = 0;
        for (android.net.Uri u : uris) {
            String ty = getContentResolver().getType(u);
            if (ty != null && ty.startsWith("image/")) img.add(u);
            else if (TaskFiles.addShared(this, u, prefix)) added++;
        }
        if (!img.isEmpty()) added += Media.storeShared(this, img, prefix);
        return added;
    }

    private String newTitle = "";
    /** The words that came with a shared picture (a WhatsApp message's caption): the new ticket's description. */
    private String shareWords = "";

    private void imageShare(Intent in) {
        final java.util.List<android.net.Uri> uris = new java.util.ArrayList<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction())) {
            java.util.ArrayList<android.net.Uri> all = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (all != null) uris.addAll(all);
        } else {
            android.net.Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        }
        if (uris.isEmpty()) { finish(); return; }
        boolean images = in.getType() != null && in.getType().startsWith("image/");
        String subj = in.getStringExtra(Intent.EXTRA_SUBJECT);
        subj = subj == null ? "" : subj.replaceAll("(?i)^((re|fw|fwd|\u05D4\u05E9\u05D1|\u05D4\u05D5\u05E2\u05D1\u05E8)\\s*:\\s*)+", "").replaceAll("\\s*\\[#[TK]\\d+\\]", "").trim();
        newTitle = !subj.isEmpty() ? (images ? "\uD83D\uDCF7 " : "\uD83D\uDCCE ") + subj : images ? T.t("\uD83D\uDCF7 \u05DE\u05E6\u05D9\u05DC\u05D5\u05DD \u05DE\u05E1\u05DA") : "\uD83D\uDCCE " + T.t("\u05E7\u05D1\u05E6\u05D9\u05DD \u05DE\u05E6\u05D5\u05E8\u05E4\u05D9\u05DD");
        CharSequence words = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
        shareWords = words == null ? "" : words.toString().trim();
        final String n = uris.size() == 1 ? (images ? T.t("\u05D4\u05EA\u05DE\u05D5\u05E0\u05D4") : T.t("\u05D4\u05E7\u05D5\u05D1\u05E5")) : uris.size() + " " + (images ? T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA") : T.t("\u05E7\u05D1\u05E6\u05D9\u05DD"));
        // E-mail subject with the tag "[#K19]" / "[#T12]" (an e-mail sent from the app): straight to that task / ticket.
        String hint = String.valueOf(in.getStringExtra(Intent.EXTRA_SUBJECT)) + " " + String.valueOf(in.getCharSequenceExtra(Intent.EXTRA_TEXT));
        String tg0 = MailReplies.target(hint);
        boolean fromWa = false;
        try { android.net.Uri ref = getReferrer(); fromWa = ref != null && String.valueOf(ref.getHost()).startsWith("com.whatsapp"); } catch (Exception ignored) { Err.log(ignored); }
        if (tg0 == null && fromWa) tg0 = Ask.recentChat(this);
        final String tg = tg0;
        if (tg != null) {
            final long id = Long.parseLong(tg.substring(2));
            final boolean ticket = tg.startsWith("t:");
            TicketDb.Ticket tk = ticket ? TicketDb.get(this).load(id) : null;
            Tasks.Task ts = ticket ? null : Tasks.load(this, id);
            if (tk != null || ts != null) {
                String name = ticket ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + " " + tk.title : T.t("\u05DE\u05E9\u05D9\u05DE\u05D4: ") + ts.title;
                new AlertDialog.Builder(this)
                        .setTitle("\uD83D\uDCCE " + T.t("\u05DC\u05E6\u05E8\u05E3 \u05D0\u05EA ") + n + "?")
                        .setMessage(name)
                        .setPositiveButton(T.t("\u05E6\u05E8\u05E3"), (d, w) -> {
                            int added = store(uris, (ticket ? "t" : "k") + id);
                            Toast.makeText(this, "\uD83D\uDCCE " + added + " \u2192 " + name, Toast.LENGTH_SHORT).show();
                            if (ticket) { openWithLabel(uris, id, 0); return; }
                            startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, id));
                            finish();
                        })
                        .setNeutralButton(T.t("\u05D0\u05D7\u05E8\u2026"), (d, w) -> chooseTarget(uris, n, images))
                        .setOnCancelListener(d -> finish())
                        .show();
                return;
            }
        }
        chooseTarget(uris, n, images);
    }

    private void chooseTarget(final java.util.List<android.net.Uri> uris, final String n, final boolean images) {
        String[] items0 = {"\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E7\u05D9\u05D9\u05DE\u05EA"), "\uD83D\uDCDD " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), "\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4"), "\uD83D\uDCCC " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E7\u05D9\u05D9\u05DE\u05EA")};
        // one photo: it may be an equipment label the client sent - read the serial / MAC into a ticket
        final boolean label = images && uris.size() == 1;
        String[] items = items0;
        if (label) {
            items = java.util.Arrays.copyOf(items0, 6);
            items[4] = "\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05E8\u05D0 \u05DE\u05D3\u05D1\u05E7\u05EA \u05E6\u05D9\u05D5\u05D3 (S/N / MAC) \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4");
            // a client's message (WhatsApp) with a photo: one tap - the words, the photo, the label's MAC and the client found by it
            items[5] = "\u26A1 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DE\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u2013 \u05D8\u05E7\u05E1\u05D8, \u05EA\u05DE\u05D5\u05E0\u05D4 \u05D5-MAC \u05DE\u05D4\u05DE\u05D3\u05D1\u05E7\u05D4");
        }
        new AlertDialog.Builder(this)
                .setTitle((images ? "\uD83D\uDCF7 " : "\uD83D\uDCCE ") + T.t("\u05DC\u05D0\u05DF \u05DC\u05E6\u05E8\u05E3 \u05D0\u05EA ") + n + "?")
                .setItems(items, (d, w) -> {
                    if (w == 5) ticketFromMessage(uris.get(0));
                    else if (w == 4) readLabel(uris.get(0));
                    else if (w == 0) pickTicket(uris);
                    else if (w == 1) {
                        TicketDb.Ticket k = new TicketDb.Ticket();
                        String first = shareWords.split("\n")[0].trim();   // the message's words came with the picture: they are the request
                        k.title = first.isEmpty() ? newTitle : first.length() > 60 ? first.substring(0, 60) : first;
                        k.description = shareWords;
                        TicketDb.get(this).save(k);
                        store(uris, "t" + k.id);
                        openWithLabel(uris, k.id, 0);
                    } else if (w == 2) {
                        Tasks.Task t = new Tasks.Task();
                        t.title = newTitle;
                        Tasks.save(this, t);
                        store(uris, "k" + t.id);
                        startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, t.id));
                        finish();
                    } else pickTask(uris);
                })
                .setOnCancelListener(d -> finish())
                .show();
    }

    /**
     * Pictures were attached to a ticket: when the ticket has no MAC yet, an equipment label in one of them (the first 3 are
     * looked at) gives it - the MAC, and the model / serial when the equipment field is empty - before the ticket opens,
     * so the e-mail templates' {MAC} is filled without typing. Nothing found = the ticket opens as it is.
     */
    private void openWithLabel(final java.util.List<android.net.Uri> uris, final long id, final int i) {
        final TicketDb db = TicketDb.get(this);
        TicketDb.Ticket t0 = db.load(id);
        android.net.Uri u = null;
        for (int k = i, seen = 0; k < uris.size() && u == null; k++) {
            String ty = getContentResolver().getType(uris.get(k));
            if (ty != null && ty.startsWith("image/")) { if (seen++ == 0) u = uris.get(k); }
        }
        if (t0 == null || !t0.mac.isEmpty() || u == null || i >= 3) {
            startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id));
            finish();
            return;
        }
        final int at = uris.indexOf(u);
        LabelReader.read(this, u, f -> {
            if (isFinishing()) return;
            TicketDb.Ticket t = db.load(id);
            if (t != null && !f.mac.isEmpty() && t.mac.isEmpty()) {
                t.mac = f.mac;
                if (t.equipment.isEmpty()) {
                    String eq = f.model;
                    if (!f.serial.isEmpty()) eq = eq.isEmpty() ? "S/N " + f.serial : eq + " \u00B7 S/N " + f.serial;
                    t.equipment = eq;
                }
                if (t.clientName.isEmpty()) {
                    int row = clientByMac(f.mac);
                    ClientStore s = Data.get(this);
                    if (row >= 0 && row < s.rows.size()) { t.clientName = s.name(row); t.clientPhone = s.firstPhone(row); }
                }
                db.save(t);
                db.addNote(id, "\uD83C\uDFF7\uFE0F " + T.t("\u05E0\u05E7\u05E8\u05D0 \u05DE\u05EA\u05DE\u05D5\u05E0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4:") + " " + LabelReader.describe(f));
                Toast.makeText(this, "\uD83C\uDFF7\uFE0F MAC " + f.mac, Toast.LENGTH_SHORT).show();
            }
            openWithLabel(uris, id, at + 1);
        });
    }

    /** The row of the client whose record holds this MAC (any column; separators and letter case do not matter), or -1. */
    private int clientByMac(String mac) {
        String k = mac.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-F]", "");
        if (k.length() != 12) return -1;
        ClientStore s = Data.get(this);
        for (int r = 0; r < s.rows.size(); r++)
            for (String cell : s.rows.get(r)) {
                if (cell == null || cell.length() < 12) continue;
                if (cell.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-F]", "").contains(k)) return r;
            }
        return -1;
    }

    /**
     * A message a client sent to the technician himself (not to the bot), shared here with its photo: a new ticket at once.
     * The words are the description, the label in the photo gives the MAC / serial / model, and the client is found
     * by that MAC in the client file - else by a phone number written in the words.
     */
    private void ticketFromMessage(final android.net.Uri u) {
        Toast.makeText(this, "\u26A1 " + T.t("\u05E4\u05D5\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4\u2026"), Toast.LENGTH_SHORT).show();
        LabelReader.read(this, u, f -> {
            if (isFinishing()) return;
            TicketDb db = TicketDb.get(this);
            TicketDb.Ticket t = new TicketDb.Ticket();
            String first = shareWords.split("\n")[0].trim();
            t.title = !first.isEmpty() ? (first.length() > 60 ? first.substring(0, 60) : first)
                    : !f.model.isEmpty() ? "\uD83C\uDFF7\uFE0F " + f.model : newTitle;
            t.description = shareWords;
            t.mac = f.mac;
            String eq = f.model;
            if (!f.serial.isEmpty()) eq = eq.isEmpty() ? "S/N " + f.serial : eq + " \u00B7 S/N " + f.serial;
            t.equipment = eq;
            ClientStore s = Data.get(this);
            int row = f.mac.isEmpty() ? -1 : clientByMac(f.mac);
            String how = row >= 0 ? T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D6\u05D5\u05D4\u05D4 \u05DC\u05E4\u05D9 \u05D4-MAC \u05E9\u05D1\u05DE\u05D3\u05D1\u05E7\u05D4") : "";
            if (row < 0) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!\\d)(?:\\+?972[- ]?|0)\\d(?:[- ]?\\d){7,8}(?!\\d)").matcher(shareWords);
                while (row < 0 && m.find()) row = s.find(m.group().replaceAll("[^0-9+]", ""));
                if (row >= 0) how = T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D6\u05D5\u05D4\u05D4 \u05DC\u05E4\u05D9 \u05DE\u05E1\u05E4\u05E8 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E9\u05D1\u05D4\u05D5\u05D3\u05E2\u05D4");
            }
            if (row >= 0 && row < s.rows.size()) { t.clientName = s.name(row); t.clientPhone = s.firstPhone(row); }
            db.save(t);
            store(java.util.Collections.singletonList(u), "t" + t.id);
            if (!f.empty()) db.addNote(t.id, "\uD83C\uDFF7\uFE0F " + T.t("\u05E0\u05E7\u05E8\u05D0 \u05DE\u05EA\u05DE\u05D5\u05E0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4:") + " " + LabelReader.describe(f));
            Toast.makeText(this, row >= 0 ? "\uD83D\uDC64 " + t.clientName + " \u2013 " + how
                    : f.mac.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05DE\u05D3\u05D1\u05E7\u05D4 \u05E2\u05DD MAC \u05D1\u05EA\u05DE\u05D5\u05E0\u05D4 \u2013 \u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4") : T.t("\u05D4-MAC \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05E7\u05D5\u05D1\u05E5 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2013 \u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id));
            finish();
        });
    }

    /** A shared label photo: read it, then put the serial / MAC into an open ticket or a new one (with the photo). */
    private void readLabel(final android.net.Uri u) {
        Toast.makeText(this, "\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4\u2026"), Toast.LENGTH_SHORT).show();
        LabelReader.read(this, u, f -> {
            if (isFinishing()) return;
            if (f.empty()) {
                new AlertDialog.Builder(this).setMessage(LabelReader.nothing())
                        .setPositiveButton(T.t("\u05E6\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DB\u05DC \u05D6\u05D0\u05EA"), (d, w) -> pickTicket(java.util.Collections.singletonList(u)))
                        .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> finish())
                        .setOnCancelListener(d -> finish()).show();
                return;
            }
            final java.util.List<TicketDb.Ticket> open = new java.util.ArrayList<>();
            for (TicketDb.Ticket t : TicketDb.get(this).all()) if (t.isOpen()) open.add(t);
            java.util.Collections.sort(open, (a, b) -> Long.compare(b.updated, a.updated));
            String[] rows = new String[open.size() + 1];
            rows[0] = "\uD83D\uDCDD " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4");
            for (int i = 0; i < open.size(); i++) {
                TicketDb.Ticket t = open.get(i);
                rows[i + 1] = "#" + t.id + "  " + t.title + (t.clientName.isEmpty() ? "" : "  \u2022  " + t.clientName);
            }
            new AlertDialog.Builder(this).setTitle("\uD83C\uDFF7\uFE0F " + LabelReader.describe(f)).setItems(rows, (d, w) -> {
                TicketDb db = TicketDb.get(this);
                TicketDb.Ticket t;
                if (w == 0) {
                    t = new TicketDb.Ticket();
                    t.title = "\uD83C\uDFF7\uFE0F " + (f.model.isEmpty() ? T.t("\u05E6\u05D9\u05D5\u05D3 \u05DE\u05EA\u05DE\u05D5\u05E0\u05EA \u05DE\u05D3\u05D1\u05E7\u05D4") : f.model);
                } else t = open.get(w - 1);
                if (!f.mac.isEmpty() && t.mac.isEmpty()) t.mac = f.mac;
                String eq = t.equipment;
                if (!f.model.isEmpty() && !eq.toLowerCase(Locale.ROOT).contains(f.model.toLowerCase(Locale.ROOT))) eq = eq.isEmpty() ? f.model : f.model + " " + eq;
                if (!f.serial.isEmpty() && !eq.contains(f.serial)) eq = eq.isEmpty() ? "S/N " + f.serial : eq + " \u00B7 S/N " + f.serial;
                t.equipment = eq;
                db.save(t);
                store(java.util.Collections.singletonList(u), "t" + t.id);
                db.addNote(t.id, "\uD83C\uDFF7\uFE0F " + T.t("\u05E0\u05E7\u05E8\u05D0 \u05DE\u05EA\u05DE\u05D5\u05E0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4:") + " " + LabelReader.describe(f));
                startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id));
                finish();
            }).setOnCancelListener(d -> finish()).show();
        });
    }

    private void pickTicket(final java.util.List<android.net.Uri> uris) {
        final java.util.List<TicketDb.Ticket> open = new java.util.ArrayList<>();
        for (TicketDb.Ticket t : TicketDb.get(this).all()) if (t.isOpen()) open.add(t);
        java.util.Collections.sort(open, (a, b) -> Long.compare(b.updated, a.updated));
        if (open.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); finish(); return; }
        String[] items = new String[open.size()];
        for (int i = 0; i < open.size(); i++) {
            TicketDb.Ticket t = open.get(i);
            items[i] = "#" + t.id + "  " + t.title + (t.clientName.isEmpty() ? "" : "  \u2022  " + t.clientName);
        }
        new AlertDialog.Builder(this).setTitle("\uD83C\uDFAB " + T.t("\u05DC\u05D0\u05D9\u05D6\u05D5 \u05E7\u05E8\u05D9\u05D0\u05D4?")).setItems(items, (d, w) -> {
            TicketDb.Ticket t = open.get(w);
            int added = store(uris, "t" + t.id);
            Toast.makeText(this, "\uD83D\uDCF7 " + added + " \u2192 #" + t.id, Toast.LENGTH_SHORT).show();
            openWithLabel(uris, t.id, 0);
        }).setOnCancelListener(d -> finish()).show();
    }

    private void pickTask(final java.util.List<android.net.Uri> uris) {
        final java.util.List<Tasks.Task> open = new java.util.ArrayList<>();
        for (Tasks.Task k : Tasks.all(this)) if (!k.isDone()) open.add(k);
        if (open.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); finish(); return; }
        String[] items = new String[open.size()];
        for (int i = 0; i < open.size(); i++) {
            Tasks.Task k = open.get(i);
            items[i] = k.title + (k.client.isEmpty() ? "" : "  \u2022  " + k.client);
        }
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCCC " + T.t("\u05DC\u05D0\u05D9\u05D6\u05D5 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC\u05E6\u05E8\u05E3?")).setItems(items, (d, w) -> {
            Tasks.Task k = open.get(w);
            int added = store(uris, "k" + k.id);
            Toast.makeText(this, "\uD83D\uDCF7 " + added + " \u2192 " + k.title, Toast.LENGTH_SHORT).show();
            finish();
        }).setOnCancelListener(d -> finish()).show();
    }

    /** Text of the shared file(s): the chat .txt of a WhatsApp export, a .txt / .docx; media skipped. Long chats keep the end. */
    private String sharedFileText(Intent in) {
        java.util.List<android.net.Uri> uris = new java.util.ArrayList<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction())) {
            java.util.ArrayList<android.net.Uri> all = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (all != null) uris.addAll(all);
        } else {
            android.net.Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        }
        for (android.net.Uri u : uris) {
            String n = String.valueOf(u.getLastPathSegment()).toLowerCase(java.util.Locale.ROOT);
            if (n.matches(".*\\.(jpg|jpeg|png|webp|gif|opus|ogg|mp3|m4a|mp4|3gp|pdf|vcf)$")) continue;
            String t = readFileText(u, in.getType());
            if (t == null || t.trim().isEmpty()) continue;
            t = t.replace("\u200E", "").replace("\u200F", "").trim();
            final int MAX = 20000;
            if (t.length() > MAX) t = T.t("(\u05E9\u05D9\u05D7\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05E0\u05E9\u05DE\u05E8 \u05D4\u05D7\u05DC\u05E7 \u05D4\u05D0\u05D7\u05E8\u05D5\u05DF)") + "\n\u2026\n" + t.substring(t.length() - MAX);
            return t;
        }
        return null;
    }

    private String readFileText(android.net.Uri uri, String type) {
        try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            byte[] data = ClientStore.readAll(is);
            if (data.length >= 2 && data[0] == 'P' && data[1] == 'K') {   // .docx = zip
                java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(data));
                java.util.zip.ZipEntry e;
                while ((e = z.getNextEntry()) != null) {
                    // WhatsApp chat export inside a .zip: the chat is a .txt file.
                    if (e.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".txt"))
                        return new String(ClientStore.readAll(z), java.nio.charset.StandardCharsets.UTF_8);
                    if (e.getName().equals("word/document.xml")) {
                        String xml = new String(ClientStore.readAll(z), java.nio.charset.StandardCharsets.UTF_8);
                        xml = xml.replaceAll("</w:p>", "\n").replaceAll("<w:tab/>", "\t").replaceAll("<[^>]+>", "");
                        return xml.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                                .replace("&quot;", "\"").replace("&apos;", "'").trim();
                    }
                }
                return null;
            }
            String t = new String(data, java.nio.charset.StandardCharsets.UTF_8);
            int bad = 0;
            for (int i = 0; i < Math.min(t.length(), 2000); i++) {
                char ch = t.charAt(i);
                if (ch == '\uFFFD' || (ch < 0x20 && ch != '\n' && ch != '\r' && ch != '\t')) bad++;
            }
            return bad > 20 ? null : t;
        } catch (Exception e) {
            return null;
        }
    }

    private void refresh() {
        list.removeAllViews();
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<TicketDb.Ticket> open = new ArrayList<>(), closed = new ArrayList<>();
        for (TicketDb.Ticket t : TicketDb.get(this).all()) {
            String hay = (t.clientName + " " + t.clientPhone + " " + t.title + " #" + t.id).toLowerCase(Locale.ROOT);
            if (!q.isEmpty() && !hay.contains(q)) continue;
            (t.isOpen() ? open : closed).add(t);
        }
        List<TicketDb.Ticket> all = new ArrayList<>(open);
        all.addAll(closed);
        int n = 0;
        for (final TicketDb.Ticket t : all) {
            if (n++ >= 50) break;
            String sub = "#" + t.id + "  \u2022  " + (t.clientName.isEmpty() ? T.t("\u05DC\u05DC\u05D0 \u05DC\u05E7\u05D5\u05D7") : t.clientName)
                    + "  \u2022  " + TicketDb.fmt(t.updated).substring(0, 10);
            list.addView(Ui.rowCard(this, t.title, sub, t.isOpen() ? He.status(t.status) : T.t("\u05E1\u05D2\u05D5\u05E8\u05D4"),
                    t.isOpen() ? Ui.PRIMARY : Ui.MUTED, v -> attach(t)), Ui.cardParams(this));
        }
        if (all.isEmpty()) list.addView(Ui.text(this, T.t("   \u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05DE\u05EA\u05D0\u05D9\u05DE\u05D5\u05EA"), 14, Ui.MUTED, false));
    }

    private void attach(final TicketDb.Ticket t) {
        new AlertDialog.Builder(this)
                .setMessage(T.t("\u05DC\u05E6\u05E8\u05E3 \u05D0\u05EA \u05D4\u05D8\u05E7\u05E1\u05D8 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " - " + t.title + "?")
                .setPositiveButton(T.t("\u05E6\u05E8\u05E3"), (d, w) -> {
                    TicketDb.get(this).addNote(t.id, T.t("\uD83D\uDCC4 \u05D8\u05E7\u05E1\u05D8 \u05DE\u05E9\u05D5\u05EA\u05E3:\n") + text);
                    Toast.makeText(this, T.t("\u05E6\u05D5\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id, Toast.LENGTH_SHORT).show();
                    startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id));
                    finish();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }
}
