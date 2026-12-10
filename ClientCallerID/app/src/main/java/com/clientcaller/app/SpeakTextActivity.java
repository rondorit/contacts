package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * "\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0 \u05D1\u05E7\u05D5\u05DC" in the text-selection menu of any app (and in "share" for text):
 * mark text \u2013 in a ticket, a meeting, WhatsApp, an e-mail \u2013 and the phone reads it aloud.
 */
public class SpeakTextActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        CharSequence t = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        else if (Intent.ACTION_SEND.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        else if (i.hasExtra("text")) t = i.getStringExtra("text");
        if (t == null || t.toString().trim().isEmpty()) {
            android.widget.Toast.makeText(this, "\u05D0\u05D9\u05DF \u05D8\u05E7\u05E1\u05D8 \u05DC\u05D4\u05E7\u05E8\u05D0\u05D4", android.widget.Toast.LENGTH_SHORT).show();
        } else {
            Speak.say(this, t.toString());
            android.widget.Toast.makeText(this, "\uD83D\uDD0A \u05DE\u05E7\u05E8\u05D9\u05D0\u2026 (\u05E2\u05E6\u05D9\u05E8\u05D4 \u2013 \u05D1\u05D4\u05EA\u05E8\u05D0\u05D4)", android.widget.Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
