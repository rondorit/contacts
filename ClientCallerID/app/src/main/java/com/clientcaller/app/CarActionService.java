package com.clientcaller.app;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Handles the Android Auto reply / mark-as-read actions in the background (no screen). */
public class CarActionService extends Service {
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (intent != null) Car.onReceive(getApplicationContext(), intent);
        } catch (Throwable ignored) { }
        stopSelf(startId);
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
