package com.clientcaller.app;

import android.app.Application;

/** Sets the app language before any screen, receiver or service runs. */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        WaApp.app = getApplicationContext();
        Sync.ensure(this);   // the cloud is known in every process start (field screen, notifications, voice), not only after the main screen
        try { Sync.start(this); } catch (Throwable ignored) { Err.log(ignored); }
        T.init(this);
        Edge.install(this);
        AppLock.install(this);
        OrgStop.install(this);   // \u26D4 the platform stopped the organisation
        Sim.install(this);
        Fg.init(this);   // Google Play edition: location sharing comes back when the app is on the screen again
        Car.apply(this);
        Triggers.ensure(this);
        ClientCloud.soon(this);
        VoiceWidget.updateAll(this);
        Geo.syncAll(this);
        OutlookMail.schedule(this);
        new Thread(() -> OutlookMail.sync(this, false)).start();
        new Thread(() -> Reminders.rescheduleAll(this)).start();
        TeamNames.refresh(this);   // names the team gave to unknown numbers
        Watchdog.schedule(this);   // the routine check of the bots / automations
        CalendarInvites.schedule(this);   // invitations that reach me (Gmail / Outlook) -> meetings with notes
        new Thread(() -> CalendarInvites.scan(this)).start();   // place reminders: geofences are dropped by app updates, re-register them
    }
}
