package com.clientcaller.app;

import android.app.Activity;
import android.app.Application;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;

/**
 * Apps that target Android 15+ are drawn under the status and navigation bars. Every screen is kept between the bars
 * (and above the keyboard), as it was designed. Does nothing in the full edition, which targets Android 14.
 */
final class Edge {
    private Edge() { }

    static void install(Application app) {
        if (Build.VERSION.SDK_INT < 35 || app.getApplicationInfo().targetSdkVersion < 35) return;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPostCreated(Activity a, Bundle b) { fit(a); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityResumed(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static void fit(Activity a) {
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsets.CONSUMED;
        });
        root.requestApplyInsets();
    }
}
