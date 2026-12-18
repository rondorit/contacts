package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * The phone's voice button - the steering wheel's button over Bluetooth, a headset's long press, the "voice command" key -
 * sends VOICE_COMMAND, and Android asks which app answers it (Bixby / Google / ...). Chosen once with "Always", On IT
 * answers it: the driving screen opens (or comes forward) and listens for a command right away.
 */
public class VoiceButtonActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            startActivity(new Intent(this, DriveActivity.class).putExtra("listen", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Exception ignored) { Err.log(ignored); }
        finish();
    }
}
