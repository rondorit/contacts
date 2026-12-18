package com.clientcaller.app;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Handles the Android Auto reply / mark-as-read actions in the background (no screen). */
public class CarActionService extends Service {
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // commands may read the location / the network: off the UI thread, then stop
        final android.content.Context ac = getApplicationContext();
        new Thread(() -> {
            try {
                if (intent != null) Car.onReceive(ac, intent);
            } catch (Throwable ignored) { Err.log(ignored); }
            stopSelf(startId);
        }).start();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
