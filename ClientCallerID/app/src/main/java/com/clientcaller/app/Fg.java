package com.clientcaller.app;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * The services that show an ongoing notification while they work (location sharing, meeting recording, call transcription).
 * Full edition: foreground services, as before. Google Play edition: ordinary services - it carries no foreground-service
 * permissions, so there is nothing to declare to Google; they work while the app is open on the screen.
 */
final class Fg {
    private Fg() { }

    /** Starts the service. False when the system refused (Play edition: the app is not on the screen). */
    static boolean start(Context c, Intent i) {
        try {
            if (BuildConfig.PLAY) c.startService(i); else c.startForegroundService(i);
            return true;
        } catch (Exception e) {
            Err.log(e);
            return false;
        }
    }

    /** The ongoing notification: startForeground, or in the Play edition an ordinary notification. */
    static void show(Service s, int id, Notification n, int type) {
        if (BuildConfig.PLAY) s.getSystemService(NotificationManager.class).notify(id, n);
        else s.startForeground(id, n, type);
    }

    static void hide(Service s, int id) {
        if (BuildConfig.PLAY) s.getSystemService(NotificationManager.class).cancel(id);
        else s.stopForeground(true);
    }

    /** Play edition: the system stops location sharing when the app leaves the screen; it starts again when the app is back. */
    static void init(Application app) {
        if (!BuildConfig.PLAY) return;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                try {
                    if (LocationShare.running(a) && LocationShare.canStart(a)) start(a, new Intent(a, LocationShare.class));
                } catch (Exception e) { Err.log(e); }
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }
}
