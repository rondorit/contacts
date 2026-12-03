package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;

/**
 * A list command said into any microphone (ticket / task / widget): "\u05EA\u05E4\u05EA\u05D7 \u05D0\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E7\u05E0\u05D9\u05D5\u05EA",
 * "\u05EA\u05D5\u05E1\u05D9\u05E3 \u05D7\u05DC\u05D1 \u05DC\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E7\u05E0\u05D9\u05D5\u05EA", "\u05EA\u05E8\u05D0\u05D4 \u05D0\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA" -> handed to the reminders' lists (REM.listCommand).
 */
final class ListVoice {
    private ListVoice() { }

    private static final java.util.regex.Pattern VERB = java.util.regex.Pattern.compile(
            "^(?:\u05EA\u05D9\u05E6\u05D5\u05E8|\u05EA\u05D9\u05E6\u05E8\u05D9|\u05EA\u05E6\u05D5\u05E8|\u05E6\u05D5\u05E8|\u05E6\u05E8\u05D9|\u05DC\u05D9\u05E6\u05D5\u05E8|\u05EA\u05E4\u05EA\u05D7|\u05EA\u05E4\u05EA\u05D7\u05D9|\u05E4\u05EA\u05D7|\u05E4\u05EA\u05D7\u05D9|\u05DC\u05E4\u05EA\u05D5\u05D7|\u05EA\u05DB\u05D9\u05DF|\u05D4\u05DB\u05DF|\u05EA\u05D5\u05E1\u05D9\u05E3|\u05EA\u05D5\u05E1\u05D9\u05E4\u05D9|\u05D4\u05D5\u05E1\u05E3|\u05D4\u05D5\u05E1\u05D9\u05E4\u05D9|\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3|\u05EA\u05DB\u05E0\u05D9\u05E1|\u05D4\u05DB\u05E0\u05E1|\u05EA\u05E8\u05E9\u05D5\u05DD|\u05E8\u05E9\u05D5\u05DD|\u05EA\u05E9\u05D9\u05DD|\u05E9\u05D9\u05DD"
            + "|\u05EA\u05DE\u05D7\u05E7|\u05EA\u05DE\u05D7\u05E7\u05D9|\u05DE\u05D7\u05E7|\u05DE\u05D7\u05E7\u05D9|\u05DC\u05DE\u05D7\u05D5\u05E7|\u05EA\u05D5\u05E8\u05D9\u05D3|\u05D4\u05D5\u05E8\u05D3|\u05EA\u05E1\u05D9\u05E8|\u05D4\u05E1\u05E8|\u05EA\u05D5\u05E6\u05D9\u05D0|\u05EA\u05E8\u05D0\u05D4|\u05EA\u05E8\u05D0\u05D9|\u05D4\u05E8\u05D0\u05D4|\u05EA\u05E6\u05D9\u05D2|\u05D4\u05E6\u05D2|\u05EA\u05E7\u05E8\u05D9\u05D0|create|make|open|add|put|remove|delete|show|read"
            + "|\u0441\u043E\u0437\u0434\u0430\u0439|\u043E\u0442\u043A\u0440\u043E\u0439|\u0434\u043E\u0431\u0430\u0432\u044C|\u0437\u0430\u043F\u0438\u0448\u0438|\u0443\u0434\u0430\u043B\u0438|\u0443\u0431\u0435\u0440\u0438|\u043F\u043E\u043A\u0430\u0436\u0438)$", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern LIST = java.util.regex.Pattern.compile(
            "^(?:\u05DC|\u05DE|\u05D0\u05DC|\u05D1|\u05E9\u05DC|\u05D5)?(?:\u05D4)?(?:\u05E8\u05E9\u05D9\u05DE\u05EA|\u05E8\u05E9\u05D9\u05DE\u05D4|\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA|lists?|\u0441\u043F\u0438\u0441\u043E\u043A|\u0441\u043F\u0438\u0441\u043A\u0430|\u0441\u043F\u0438\u0441\u043A\u0435|\u0441\u043F\u0438\u0441\u043A\u0443|\u0441\u043F\u0438\u0441\u043A\u0438)$",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    /** True when the words look like a list command (a verb in the first words, then "\u05E8\u05E9\u05D9\u05DE\u05D4" soon after; or "\u05E8\u05E9\u05D9\u05DE\u05EA ..." first). */
    static boolean looksLike(String said) {
        if (said == null) return false;
        String[] w = said.trim().replaceAll("[.!?,:]+", " ").trim().split("\\s+");
        if (w.length == 0 || w[0].isEmpty()) return false;
        if (w[0].matches("(?i)^(?:\u05EA\u05D6\u05DB\u05D9\u05E8|\u05EA\u05D6\u05DB\u05D9\u05E8\u05D9|\u05DC\u05D4\u05D6\u05DB\u05D9\u05E8|remind|\u043D\u0430\u043F\u043E\u043C\u043D\u0438).*")) return false;
        if (LIST.matcher(w[0]).matches()) return true;
        int v = -1;
        for (int i = 0; i < Math.min(3, w.length); i++) if (VERB.matcher(w[i]).matches()) { v = i; break; }
        if (v < 0) return false;
        for (int i = v + 1; i < Math.min(w.length, v + 7); i++) if (LIST.matcher(w[i]).matches()) return true;
        return false;
    }

    /** Opens the reminders screen, which runs the command on its lists. */
    static boolean route(Activity a, String said) {
        if (!looksLike(said) || !Modules.on(a, Modules.REMINDERS)) return false;
        a.startActivity(new Intent(a, RemindersActivity.class).putExtra("say", said.trim()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }
}
