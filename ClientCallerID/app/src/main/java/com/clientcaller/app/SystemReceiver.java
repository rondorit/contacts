package com.clientcaller.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The only door other apps and the system have into the reminders: it takes the system's own broadcasts (the phone
 * restarted, the app was updated, a Bluetooth device connected / disconnected) and hands them to FollowupReceiver,
 * which is closed to other apps. Anything else sent here - e.g. another app trying "mark this task as done" - is dropped.
 */
public class SystemReceiver extends BroadcastReceiver {
    /** The system broadcasts that are passed on; only the system can send them (protected broadcasts). */
    static boolean allowed(String action) {
        return "android.intent.action.BOOT_COMPLETED".equals(action)
                || "android.intent.action.MY_PACKAGE_REPLACED".equals(action)
                || "android.bluetooth.device.action.ACL_CONNECTED".equals(action)
                || "android.bluetooth.device.action.ACL_DISCONNECTED".equals(action);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !allowed(intent.getAction())) return;
        new FollowupReceiver().onReceive(context, intent);
    }
}
