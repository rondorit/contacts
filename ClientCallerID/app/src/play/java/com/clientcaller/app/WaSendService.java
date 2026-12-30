package com.clientcaller.app;

import android.content.Context;

/** Google Play edition: no accessibility service. On IT opens the chat with the text; the user presses "send". */
final class WaSendService {
    private WaSendService() { }

    static void arm(String text, boolean thenBackToWork) { }

    static void arm(String text, Class<?> thenBackTo) { }

    static boolean enabled(Context c) { return false; }

    static void ask(android.app.Activity a) {
        android.widget.Toast.makeText(a, T.t("\u05D1\u05D2\u05E8\u05E1\u05D4 \u05D4\u05D6\u05D5 \u05DC\u05D5\u05D7\u05E6\u05D9\u05DD \"\u05E9\u05DC\u05D7\" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), android.widget.Toast.LENGTH_LONG).show();
    }
}
