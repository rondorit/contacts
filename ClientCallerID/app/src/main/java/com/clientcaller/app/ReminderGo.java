package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import org.json.JSONObject;

/** From a reminder's notification: "\uD83D\uDCDE call" / "\uD83D\uDCAC send WhatsApp" \u2013 the tap is the approval; the reminder is then done. */
public class ReminderGo extends Activity {
    static final String EXTRA_ID = "id", EXTRA_ACT = "act";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent().getStringExtra(EXTRA_ID), act = getIntent().getStringExtra(EXTRA_ACT);
        JSONObject r = id == null ? null : Reminders.get(this, id);
        if (r != null) {
            String phone = r.optString("phone");
            try {
                if ("call".equals(act)) {
                    Uri tel = Uri.parse("tel:" + phone.replaceAll("[^+0-9]", ""));
                    boolean can = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
                    startActivity(new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, tel));
                } else if ("wa".equals(act)) {
                    String msg = r.optString("msg").trim();
                    if (msg.isEmpty()) msg = r.optString("text");
                    startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(msg))));
                }
                getSystemService(NotificationManager.class).cancel(Reminders.nid(id));
                Reminders.markDone(this, id);
            } catch (Exception e) {
                Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
            }
        }
        finish();
    }
}
