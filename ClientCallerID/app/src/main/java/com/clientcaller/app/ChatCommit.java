package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Parcelable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Promises in WhatsApp chats become reminders and meetings:
 * "\u05D0\u05EA\u05E7\u05E9\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05EA\u05D9\u05D9\u05DD" \u2192 \u23F0 a reminder to call in two hours; "\u05E0\u05E7\u05D1\u05E2 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05DE\u05D7\u05E8 \u05D1-11 \u05D1\u05D0\u05D5\u05E1\u05D9\u05E9\u05E7\u05D9\u05DF 38" \u2192 \uD83D\uDCC5 a meeting in the schedule.
 * A message that sounds like one (a quick check on the phone) goes to the AI, which reads the time, place and who;
 * a notification offers it with one tap ("\u2705 \u05E6\u05D5\u05E8"), or "\u270F\uFE0F \u05E2\u05E8\u05D5\u05DA" first.
 */
final class ChatCommit {
    private ChatCommit() { }

    static final String ACTION = "com.clientcaller.app.COMMIT_MAKE";
    private static final String CH = "commit";

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("chat_commit", 0); }

    static boolean on(Context c) { return CallLogger.prefs(c).getBoolean("commit_on", true); }

    private static final java.util.regex.Pattern ACT = java.util.regex.Pattern.compile(
            "(?:(?<!\\p{L})(?:\u05D0\u05E7\u05D7|\u05D0\u05D1\u05D9\u05D0|\u05D0\u05EA\u05DF|\u05D0\u05D1\u05D3\u05D5\u05E7|\u05D0\u05E1\u05D3\u05E8|\u05D0\u05D8\u05E4\u05DC|\u05D0\u05EA\u05E7\u05DF|\u05D0\u05DB\u05D9\u05DF|\u05D0\u05D6\u05DE\u05D9\u05DF|\u05D0\u05D7\u05DC\u05D9\u05E3|\u05D0\u05EA\u05E7\u05D9\u05DF|\u05D0\u05D7\u05D1\u05E8|\u05D0\u05D2\u05D3\u05D9\u05E8|\u05D0\u05E2\u05D1\u05D9\u05E8|\u05D0\u05DE\u05E1\u05D5\u05E8|\u05D0\u05D0\u05E1\u05D5\u05E3|\u05D0\u05D7\u05D6\u05D9\u05E8|\u05D0\u05E9\u05DC\u05DD|\u05D0\u05DB\u05EA\u05D5\u05D1|\u05D0\u05E9\u05D0\u05DC|\u05D0\u05D1\u05E8\u05E8|\u05D0\u05D5\u05D5\u05D3\u05D0|\u05D0\u05E1\u05D9\u05D9\u05DD|\u05D0\u05EA\u05D7\u05D9\u05DC|\u05D0\u05E6\u05D0|\u05D0\u05E2\u05E9\u05D4|\u05D0\u05D3\u05D0\u05D2|\u05D0\u05E4\u05EA\u05D5\u05E8|\u05D0\u05D5\u05E8\u05D9\u05D3|\u05D0\u05E2\u05DC\u05D4|\u05D0\u05E4\u05EA\u05D7|\u05D0\u05E1\u05D2\u05D5\u05E8|\u05D0\u05E9\u05D9\u05DD|\u05D0\u05E7\u05E0\u05D4|\u05D0\u05DE\u05E6\u05D0|\u05D0\u05E7\u05D1\u05E2|\u05D0\u05D6\u05DB\u05D9\u05E8|\u05D0\u05D7\u05E4\u05E9|\u05D0\u05D1\u05E7\u05E9|\u05D0\u05DB\u05E0\u05D9\u05E1|\u05D0\u05D5\u05E6\u05D9\u05D0|\u05D0\u05D8\u05DC\u05E4\u05DF|\u05D0\u05E1\u05E2|\u05D0\u05DC\u05DA|\u05D0\u05E8\u05D3|\u05D0\u05D1\u05E6\u05E2|\u05D0\u05D0\u05E8\u05D2\u05DF|\u05D0\u05D6\u05DE\u05DF|\u05D0\u05DE\u05DC\u05D0|\u05D0\u05D7\u05EA\u05D5\u05DD|\u05D0\u05E9\u05E0\u05D4|\u05D0\u05E0\u05E7\u05D4|\u05D0\u05E2\u05D3\u05DB\u05DF|\u05D0\u05E9\u05DC\u05D7|\u05E0\u05D9\u05E7\u05D7|\u05E0\u05D1\u05D9\u05D0|\u05E0\u05D9\u05EA\u05DF|\u05E0\u05D1\u05D3\u05D5\u05E7|\u05E0\u05E1\u05D3\u05E8|\u05E0\u05D8\u05E4\u05DC|\u05E0\u05EA\u05E7\u05DF|\u05E0\u05DB\u05D9\u05DF|\u05E0\u05D6\u05DE\u05D9\u05DF|\u05E0\u05D7\u05DC\u05D9\u05E3|\u05E0\u05EA\u05E7\u05D9\u05DF|\u05E0\u05D7\u05D1\u05E8|\u05E0\u05E2\u05D1\u05D9\u05E8|\u05E0\u05D0\u05E1\u05D5\u05E3|\u05E0\u05D7\u05D6\u05D9\u05E8|\u05E0\u05E1\u05D9\u05D9\u05DD|\u05E0\u05EA\u05D7\u05D9\u05DC|\u05E0\u05E2\u05E9\u05D4|\u05E0\u05D3\u05D0\u05D2|\u05E0\u05D1\u05E6\u05E2|\u05E0\u05E9\u05DC\u05D7)(?!\\p{L})|\u05D0\u05E0\u05D9\\s+(?!(?:\u05D0\u05D7\u05E8\u05D9|\u05D0\u05D1\u05DC|\u05D0\u05D5\u05DC\u05D9|\u05D0\u05D7\u05D3|\u05D0\u05D7\u05EA|\u05D0\u05D5\u05EA\u05D5|\u05D0\u05D5\u05EA\u05D4|\u05D0\u05D5\u05EA\u05DA|\u05D0\u05D5\u05EA\u05DD|\u05D0\u05E6\u05DC|\u05D0\u05E6\u05DC\u05DA|\u05D0\u05E6\u05DC\u05DB\u05DD|\u05D0\u05D7\u05E8|\u05D0\u05D9\u05EA\u05DA|\u05D0\u05D9\u05E9\u05D9\u05EA|\u05D0\u05D5\u05DE\u05E8|\u05D0\u05D5\u05D4\u05D1|\u05D0\u05DE\u05E8\u05EA\u05D9|\u05D0\u05E9\u05DE\u05D7|\u05D0\u05D1\u05D5\u05D0)(?!\\p{L}))\u05D0\\p{L}{2,}|\u05D0\u05E0\u05D7\u05E0\u05D5\\s+\u05E0\\p{L}{2,}|(?<!\\p{L})[\u05D5\u05E9\u05DB]?(?:\u05DC\u05D6\u05DB\u05D5\u05E8|\u05D0\u05D6\u05DB\u05D5\u05E8|\u05EA\u05D6\u05DB\u05D5\u05E8|\u05EA\u05D6\u05DB\u05E8\u05D9|\u05EA\u05D6\u05DB\u05E8\u05D5|\u05E0\u05D6\u05DB\u05D5\u05E8|\u05D9\u05D6\u05DB\u05D5\u05E8|\u05D6\u05DB\u05D5\u05E8|\u05D6\u05DB\u05E8\u05D9|\u05DC\u05D4\u05D6\u05DB\u05D9\u05E8|\u05D0\u05D6\u05DB\u05D9\u05E8|\u05EA\u05D6\u05DB\u05D9\u05E8|\u05EA\u05D6\u05DB\u05D9\u05E8\u05D9|\u05EA\u05D6\u05DB\u05D9\u05E8\u05D5|\u05E0\u05D6\u05DB\u05D9\u05E8|\u05D9\u05D6\u05DB\u05D9\u05E8|\u05DE\u05D6\u05DB\u05D9\u05E8|\u05D4\u05D6\u05DB\u05E8|\u05D4\u05D6\u05DB\u05D9\u05E8\u05D9|\u05D4\u05D6\u05DB\u05D9\u05E8\u05D5|\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA)(?!\\p{L})|\u05DC\u05D0 \u05DC\u05E9\u05DB\u05D5\u05D7|\u05DC\u05D0 \u05D0\u05E9\u05DB\u05D7|\u05DC\u05D0 \u05E0\u05E9\u05DB\u05D7|\u05E9\u05DC\u05D0 \u05D0\u05E9\u05DB\u05D7|\u05E6\u05E8\u05D9\u05DA \u05DC\\p{L}{2,})|(\u05D0\u05EA\u05E7\u05E9\u05E8|\u05D0\u05E4\u05D2\u05D5\u05E9|\u05D0\u05E4\u05D2\u05E9|\u05E0\u05E4\u05D2\u05D5\u05E9|\u05E0\u05E4\u05D2\u05E9|\u05D0\u05E8\u05D0\u05D4 \u05D0\u05D5\u05EA\u05DA|\u05E0\u05EA\u05E8\u05D0\u05D4|\u05D0\u05D4\u05D9\u05D4 \u05D0\u05E6\u05DC|\u05E0\u05D4\u05D9\u05D4 \u05D0\u05E6\u05DC|\u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9|\u05D0\u05D7\u05D6\u05D9\u05E8 \u05DC\u05DA|\u05D0\u05D7\u05D9\u05D9\u05D2|\u05E0\u05D3\u05D1\u05E8|\u05E0\u05EA\u05E7\u05E9\u05E8|\u05EA\u05EA\u05E7\u05E9\u05E8|\u05EA\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05E0\u05E7\u05D1\u05E2|\u05E7\u05D1\u05E2\u05E0\u05D5|\u05E0\u05D9\u05E4\u05D2\u05E9|\u05E0\u05E4\u05D2\u05E9|\u05E0\u05EA\u05E8\u05D0\u05D4|\u05E4\u05D2\u05D9\u05E9\u05D4|\u05D0\u05D2\u05D9\u05E2|\u05D0\u05D1\u05D5\u05D0|\u05D0\u05E7\u05E4\u05D5\u05E5|\u05D0\u05E2\u05D1\u05D5\u05E8|\u05D0\u05E9\u05DC\u05D7|\u05D0\u05E2\u05D3\u05DB\u05DF|\u05E0\u05E2\u05D3\u05DB\u05DF|\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9|\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA)");
    private static final java.util.regex.Pattern WHEN = java.util.regex.Pattern.compile(
            "(\u05D1\u05E2\u05D5\u05D3|\u05DE\u05D7\u05E8|\u05DE\u05D7\u05E8\u05EA\u05D9\u05D9\u05DD|\u05D4\u05D9\u05D5\u05DD|\u05D4\u05E2\u05E8\u05D1|\u05D1\u05D1\u05D5\u05E7\u05E8|\u05D1\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD|\u05D0\u05D7\u05D4\"\u05E6|\u05D0\u05D7\u05E8\u05D9 \u05D4\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD|\u05D1\u05E2\u05E8\u05D1|\u05D1\u05E9\u05E2\u05D4|\u05E9\u05D1\u05D5\u05E2 \u05D4\u05D1\u05D0|\u05D1\u05D9\u05D5\u05DD|\u05E8\u05D0\u05E9\u05D5\u05DF|\u05E9\u05E0\u05D9|\u05E9\u05DC\u05D9\u05E9\u05D9|\u05E8\u05D1\u05D9\u05E2\u05D9|\u05D7\u05DE\u05D9\u05E9\u05D9|\u05E9\u05D9\u05E9\u05D9|\u05DE\u05D5\u05E6\"\u05E9|\\b\\d{1,2}:\\d{2}|\u05D1-?\\s?\\d{1,2}\\b|\u05D3\u05E7\u05D5\u05EA|\u05E9\u05E2\u05D4|\u05E9\u05E2\u05EA\u05D9\u05D9\u05DD)");

    private static final java.util.regex.Pattern MEET = java.util.regex.Pattern.compile("(\u05E4\u05D2\u05D9\u05E9\u05D4|\u05D0\u05E4\u05D2\u05D5\u05E9|\u05D0\u05E4\u05D2\u05E9|\u05E0\u05E4\u05D2\u05D5\u05E9|\u05D0\u05E8\u05D0\u05D4 \u05D0\u05D5\u05EA\u05DA|\u05D0\u05D4\u05D9\u05D4 \u05D0\u05E6\u05DC|\u05E0\u05D4\u05D9\u05D4 \u05D0\u05E6\u05DC|\u05E0\u05D9\u05E4\u05D2\u05E9|\u05E0\u05E4\u05D2\u05E9|\u05E0\u05EA\u05E8\u05D0\u05D4|\u05D0\u05D2\u05D9\u05E2|\u05D0\u05D1\u05D5\u05D0|\u05D0\u05E7\u05E4\u05D5\u05E5|\u05D0\u05E2\u05D1\u05D5\u05E8|\u05DC\u05D1\u05D5\u05D0 \u05D0\u05DC\u05D9|\u05DC\u05D4\u05D2\u05D9\u05E2 \u05D0\u05DC\u05D9|\u05EA\u05D2\u05D9\u05E2|\u05EA\u05D1\u05D5\u05D0)");
    private static final java.util.regex.Pattern CALL = java.util.regex.Pattern.compile("(\u05D0\u05EA\u05E7\u05E9\u05E8|\u05D0\u05D7\u05D6\u05D5\u05E8|\u05D0\u05D7\u05D9\u05D9\u05D2|\u05EA\u05EA\u05E7\u05E9\u05E8|\u05EA\u05D7\u05D6\u05D5\u05E8|\u05EA\u05D7\u05D9\u05D9\u05D2|\u05E0\u05D3\u05D1\u05E8|\u05E0\u05EA\u05E7\u05E9\u05E8|\u05E9\u05D9\u05D7\u05D4|\u05D0\u05E6\u05DC\u05E6\u05DC)");
    private static final java.util.regex.Pattern ADDR = java.util.regex.Pattern.compile(
            "(?:\u05D1\u05E8\u05D7\u05D5\u05D1|\u05D1\u05E8\u05D7['\u05F3]|\u05D1\u05E8\u05D7(?=\\s)|\u05E8\u05D7\u05D5\u05D1|\u05E8\u05D7['\u05F3]|\u05D1\u05E9\u05D3\u05E8\u05D5\u05EA|\u05D1\u05E9\u05D3['\u05F3])\\s*([\\p{IsHebrew}\"'\u05F3\u05F4\\-]+(?:\\s[\\p{IsHebrew}\"'\u05F3\u05F4\\-]+){0,2}\\s\\d{1,4}[\u05D0-\u05EA]?)");
    private static final java.util.regex.Pattern ADDR2 = java.util.regex.Pattern.compile(
            "(?:^|\\s)\u05D1(?!(?:\u05E9\u05E2\u05D4|\u05E2\u05D5\u05D3|\u05D9\u05D5\u05DD|\u05D9\u05DE\u05D9\u05DD|\u05D3\u05E7\u05D5\u05EA|\u05E9\u05D1\u05D5\u05E2|\u05D7\u05D5\u05D3\u05E9|\u05E2\u05E8\u05DA)(?!\\p{L}))([\\p{IsHebrew}\"'\u05F3\u05F4\\-]{3,}(?:\\s[\\p{IsHebrew}]{2,})?\\s\\d{1,4}[\u05D0-\u05EA]?)(?![\\d:])");
    private static final java.util.regex.Pattern PLACE = java.util.regex.Pattern.compile("\u05D1(\u05DE\u05E9\u05E8\u05D3|\u05DE\u05D7\u05E1\u05DF|\u05DE\u05E4\u05E2\u05DC|\u05D0\u05EA\u05E8|\u05DE\u05D6\u05DB\u05D9\u05E8\u05D5\u05EA|\u05D7\u05D3\u05E8 \u05D4\u05E9\u05E8\u05EA\u05D9\u05DD|\u05D1\u05D9\u05EA \u05E9\u05DC[\u05D9\u05D5\u05D4]|\u05E7\u05D9\u05D1\u05D5\u05E5)");

    /** A named place: "\u05D1\u05E7\u05D9\u05D1\u05D5\u05E5 \u05DC\u05D4\u05D1\u05D5\u05EA \u05D7\u05D1\u05D9\u05D1\u05D4, \u05EA\u05D7\u05E0\u05EA \u05D3\u05D5\u05E8 \u05D0\u05DC\u05D5\u05DF", "\u05D1\u05DE\u05DC\u05D5\u05DF \u05D3\u05DF \u05DB\u05E8\u05DE\u05DC", "\u05D1\u05E6\u05D5\u05DE\u05EA \u05DB\u05E4\u05E8 \u05D9\u05D5\u05E0\u05D4" (all the parts, joined). */
    private static final String KW = "(?:\u05E7\u05D9\u05D1\u05D5\u05E5|\u05DE\u05D5\u05E9\u05D1|\u05DB\u05E4\u05E8|\u05D9\u05D9\u05E9\u05D5\u05D1|\u05EA\u05D7\u05E0\u05EA|\u05EA\u05D7\u05E0\u05D4|\u05E7\u05E0\u05D9\u05D5\u05DF|\u05DE\u05E8\u05DB\u05D6|\u05D1\u05D9\u05EA|\u05DE\u05E9\u05E8\u05D3\u05D9|\u05DE\u05E4\u05E2\u05DC|\u05D0\u05D6\u05D5\u05E8|\u05D4\u05E2\u05D9\u05E8|\u05DE\u05DC\u05D5\u05DF|\u05DE\u05E1\u05E2\u05D3\u05EA|\u05DE\u05E1\u05E2\u05D3\u05D4|\u05E1\u05E0\u05D9\u05E3|\u05D7\u05E0\u05D9\u05D5\u05DF|\u05E4\u05D0\u05E8\u05E7|\u05D0\u05D5\u05E0\u05D9\u05D1\u05E8\u05E1\u05D9\u05D8\u05EA|\u05DE\u05DB\u05DC\u05DC\u05EA|\u05E9\u05DB\u05D5\u05E0\u05EA|\u05E0\u05DE\u05DC|\u05E6\u05D5\u05DE\u05EA|\u05E9\u05D3\u05E8\u05D5\u05EA|\u05DE\u05D2\u05D3\u05DC|\u05DE\u05D2\u05D3\u05DC\u05D9|\u05D1\u05E0\u05D9\u05D9\u05DF|\u05E7\u05E8\u05D9\u05D9\u05EA|\u05E7\u05E8\u05D9\u05EA|\u05DE\u05EA\u05D7\u05DD|\u05D1\u05D9\u05EA \u05E1\u05E4\u05E8|\u05EA\u05D9\u05DB\u05D5\u05DF|\u05DE\u05D5\u05E2\u05E6\u05D4|\u05DE\u05D5\u05E2\u05E6\u05EA)";
    private static final java.util.regex.Pattern PLACE2 = java.util.regex.Pattern.compile("(?:^|[\\s,])(?:\u05D1|\u05D0\u05E6\u05DC\\s|\u05DC\u05D9\u05D3\\s|\u05DE\u05D5\u05DC\\s)?(" + KW
            + "\\s+[^,.\\n!?]+?)(?=\\s+(?:\u05DE\u05D7\u05E8|\u05D4\u05D9\u05D5\u05DD|\u05DE\u05D7\u05E8\u05EA\u05D9\u05D9\u05DD|\u05D1\u05E9\u05E2\u05D4|\u05D1\u05D9\u05D5\u05DD|\u05D1\u05E2\u05D5\u05D3|\u05D1\u05D1\u05D5\u05E7\u05E8|\u05D1\u05E2\u05E8\u05D1|\u05D1\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD|\u05D0\u05D7\u05E8\u05D9|\u05DC\u05E4\u05E0\u05D9|\u05D1-?\\s?\\d)|\\s*[,.\\n!?]|\\s*$)");

    private static final java.util.regex.Pattern CITY = java.util.regex.Pattern.compile("(?:^|[\\s,])(?:\u05D1|\u05DE|\u05DC|\u05D5)?(\u05EA\u05DC \u05D0\u05D1\u05D9\u05D1|\u05EA\u05DC-\u05D0\u05D1\u05D9\u05D1|\u05D9\u05E8\u05D5\u05E9\u05DC\u05D9\u05DD|\u05D7\u05D9\u05E4\u05D4|\u05E8\u05D0\u05E9\u05D5\u05DF \u05DC\u05E6\u05D9\u05D5\u05DF|\u05E4\u05EA\u05D7 \u05EA\u05E7\u05D5\u05D5\u05D4|\u05E4\u05EA\u05D7 \u05EA\u05E7\u05D5\u05D4|\u05D0\u05E9\u05D3\u05D5\u05D3|\u05E0\u05EA\u05E0\u05D9\u05D4|\u05D1\u05D0\u05E8 \u05E9\u05D1\u05E2|\u05D1\u05E0\u05D9 \u05D1\u05E8\u05E7|\u05D7\u05D5\u05DC\u05D5\u05DF|\u05E8\u05DE\u05EA \u05D2\u05DF|\u05D0\u05E9\u05E7\u05DC\u05D5\u05DF|\u05E8\u05D7\u05D5\u05D1\u05D5\u05EA|\u05D1\u05EA \u05D9\u05DD|\u05D1\u05D9\u05EA \u05E9\u05DE\u05E9|\u05DB\u05E4\u05E8 \u05E1\u05D1\u05D0|\u05D4\u05E8\u05E6\u05DC\u05D9\u05D4|\u05D7\u05D3\u05E8\u05D4|\u05DE\u05D5\u05D3\u05D9\u05E2\u05D9\u05DF|\u05E0\u05E6\u05E8\u05EA|\u05DC\u05D5\u05D3|\u05E8\u05DE\u05DC\u05D4|\u05E8\u05E2\u05E0\u05E0\u05D4|\u05E8\u05D4\u05D8|\u05D4\u05D5\u05D3 \u05D4\u05E9\u05E8\u05D5\u05DF|\u05D2\u05D1\u05E2\u05EA\u05D9\u05D9\u05DD|\u05E7\u05E8\u05D9\u05D9\u05EA \u05D0\u05EA\u05D0|\u05E7\u05E8\u05D9\u05EA \u05D0\u05EA\u05D0|\u05E0\u05D4\u05E8\u05D9\u05D4|\u05E7\u05E8\u05D9\u05D9\u05EA \u05D2\u05EA|\u05E7\u05E8\u05D9\u05EA \u05D2\u05EA|\u05D0\u05D5\u05DD \u05D0\u05DC \u05E4\u05D7\u05DD|\u05E2\u05DB\u05D5|\u05D0\u05D9\u05DC\u05EA|\u05D0\u05DC\u05E2\u05D3|\u05E8\u05D0\u05E9 \u05D4\u05E2\u05D9\u05DF|\u05E7\u05E8\u05D9\u05D9\u05EA \u05D1\u05D9\u05D0\u05DC\u05D9\u05E7|\u05E7\u05E8\u05D9\u05EA \u05D1\u05D9\u05D0\u05DC\u05D9\u05E7|\u05D9\u05D1\u05E0\u05D4|\u05E7\u05E8\u05D9\u05D9\u05EA \u05D9\u05DD|\u05E7\u05E8\u05D9\u05EA \u05D9\u05DD|\u05E7\u05E8\u05D9\u05D9\u05EA \u05DE\u05D5\u05E6\u05E7\u05D9\u05DF|\u05E7\u05E8\u05D9\u05EA \u05DE\u05D5\u05E6\u05E7\u05D9\u05DF|\u05E0\u05E1 \u05E6\u05D9\u05D5\u05E0\u05D4|\u05D8\u05D1\u05E8\u05D9\u05D4|\u05E6\u05E4\u05EA|\u05E2\u05E4\u05D5\u05DC\u05D4|\u05D3\u05D9\u05DE\u05D5\u05E0\u05D4|\u05E0\u05EA\u05D9\u05D1\u05D5\u05EA|\u05D0\u05D5\u05E4\u05E7\u05D9\u05DD|\u05E9\u05D3\u05E8\u05D5\u05EA|\u05DB\u05E8\u05DE\u05D9\u05D0\u05DC|\u05DE\u05E2\u05DC\u05D5\u05EA|\u05D8\u05D9\u05E8\u05EA \u05DB\u05E8\u05DE\u05DC|\u05D9\u05D5\u05E7\u05E0\u05E2\u05DD|\u05D9\u05E7\u05E0\u05E2\u05DD|\u05D0\u05D5\u05E8 \u05D9\u05D4\u05D5\u05D3\u05D4|\u05D9\u05D4\u05D5\u05D3|\u05D0\u05D5\u05E8 \u05E2\u05E7\u05D9\u05D1\u05D0|\u05D6\u05DB\u05E8\u05D5\u05DF \u05D9\u05E2\u05E7\u05D1|\u05D1\u05E0\u05D9\u05DE\u05D9\u05E0\u05D4|\u05E4\u05E8\u05D3\u05E1 \u05D7\u05E0\u05D4|\u05DB\u05E8\u05DB\u05D5\u05E8|\u05E7\u05D9\u05E1\u05E8\u05D9\u05D4|\u05D2\u05D1\u05E2\u05EA \u05E9\u05DE\u05D5\u05D0\u05DC|\u05E7\u05E8\u05D9\u05D9\u05EA \u05D0\u05D5\u05E0\u05D5|\u05E7\u05E8\u05D9\u05EA \u05D0\u05D5\u05E0\u05D5|\u05E8\u05DE\u05EA \u05D4\u05E9\u05E8\u05D5\u05DF|\u05DB\u05E4\u05E8 \u05D9\u05D5\u05E0\u05D4|\u05D0\u05D1\u05DF \u05D9\u05D4\u05D5\u05D3\u05D4|\u05EA\u05DC \u05DE\u05D5\u05E0\u05D3|\u05E7\u05D3\u05D9\u05DE\u05D4|\u05E6\u05D5\u05E8\u05DF|\u05E9\u05D5\u05D4\u05DD|\u05D2\u05D3\u05E8\u05D4|\u05D1\u05D0\u05E8 \u05D9\u05E2\u05E7\u05D1|\u05E7\u05E8\u05D9\u05D9\u05EA \u05DE\u05DC\u05D0\u05DB\u05D9|\u05E7\u05E8\u05D9\u05EA \u05DE\u05DC\u05D0\u05DB\u05D9|\u05DE\u05D1\u05E9\u05E8\u05EA \u05E6\u05D9\u05D5\u05DF|\u05DE\u05E2\u05DC\u05D4 \u05D0\u05D3\u05D5\u05DE\u05D9\u05DD|\u05D0\u05E8\u05D9\u05D0\u05DC|\u05D1\u05D9\u05EA\u05E8 \u05E2\u05D9\u05DC\u05D9\u05EA|\u05DE\u05D5\u05D3\u05D9\u05E2\u05D9\u05DF \u05E2\u05D9\u05DC\u05D9\u05EA|\u05D2\u05E0\u05D9 \u05EA\u05E7\u05D5\u05D5\u05D4|\u05E1\u05D1\u05D9\u05D5\u05DF|\u05DB\u05E4\u05E8 \u05E7\u05D0\u05E1\u05DD|\u05D8\u05D9\u05D9\u05D1\u05D4|\u05D8\u05D9\u05E8\u05D4|\u05E7\u05DC\u05E0\u05E1\u05D5\u05D5\u05D4|\u05D1\u05D0\u05E7\u05D4 \u05D0\u05DC \u05D2\u05E8\u05D1\u05D9\u05D9\u05D4|\u05E9\u05E4\u05E8\u05E2\u05DD|\u05E1\u05D7'\u05E0\u05D9\u05DF|\u05DE\u05D2\u05D3\u05DC \u05D4\u05E2\u05DE\u05E7|\u05E0\u05D5\u05E3 \u05D4\u05D2\u05DC\u05D9\u05DC|\u05D1\u05D9\u05EA \u05E9\u05D0\u05DF|\u05E7\u05E6\u05E8\u05D9\u05DF|\u05E2\u05E8\u05D3|\u05D9\u05E8\u05D5\u05D7\u05DD|\u05DE\u05E6\u05E4\u05D4 \u05E8\u05DE\u05D5\u05DF|\u05E7\u05E8\u05D9\u05D9\u05EA \u05E9\u05DE\u05D5\u05E0\u05D4|\u05E7\u05E8\u05D9\u05EA \u05E9\u05DE\u05D5\u05E0\u05D4|\u05E2\u05EA\u05DC\u05D9\u05EA|\u05E0\u05E9\u05E8|\u05D0\u05D6\u05D5\u05E8|\u05DB\u05E4\u05E8 \u05D5\u05E8\u05D3\u05D9\u05DD|\u05D7\u05E8\u05D9\u05E9|\u05D2\u05D1\u05E2\u05EA \u05E2\u05D3\u05D4|\u05D1\u05D9\u05EA \u05D9\u05E6\u05D7\u05E7|\u05DB\u05E4\u05E8 \u05D5\u05D9\u05EA\u05E7\u05D9\u05DF|\u05E2\u05D9\u05DF \u05E9\u05DE\u05E8|\u05DE\u05E6\u05E8)(?=[\\s,.!?]|$)");

    /** A city said in the text ("\u05D1\u05D4\u05E8\u05E6\u05DC\u05D9\u05D4", "\u2026 48 \u05E0\u05EA\u05E0\u05D9\u05D4"), or "". */
    static String city(String t) {
        java.util.regex.Matcher m = CITY.matcher(t == null ? "" : t);
        return m.find() ? m.group(1) : "";
    }

    /** The address with its city when the city was said apart ("\u05D1\u05D4\u05E8\u05E6\u05DC\u05D9\u05D4 \u05D1\u05E8\u05D7\u05D5\u05D1 \u05D1\u05DF \u05D2\u05D5\u05E8\u05D9\u05D5\u05DF 48" \u2192 "\u05D1\u05DF \u05D2\u05D5\u05E8\u05D9\u05D5\u05DF 48, \u05D4\u05E8\u05E6\u05DC\u05D9\u05D4"). */
    static String withCity(String addr, String text) {
        if (addr == null || addr.isEmpty()) return addr;
        String c = city(text);
        return c.isEmpty() || addr.contains(c) ? addr : addr + ", " + c;
    }

    static String namedPlace(String t) {
        java.util.regex.Matcher m = PLACE2.matcher(t);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            String x = m.group(1).trim();
            if (x.matches(".*\\d{1,2}:\\d{2}.*") || b.indexOf(x) >= 0) continue;
            b.append(b.length() > 0 ? ", " : "").append(x);
        }
        return b.toString();
    }

    /**
     * Instant, on the phone: the time ("\u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05EA\u05D9\u05D9\u05DD", "\u05DE\u05D7\u05E8 \u05D1-11 \u05D1\u05D1\u05D5\u05E7\u05E8"), the kind (call / meeting / other), the address.
     * Null when no time is found (then the AI may try).
     */
    static JSONObject local(String text, String who, String phone, String target) {
        try {
            if (text == null || !looks(text)) return null;
            HebrewWhen.Parsed p = HebrewWhen.parse(text);
            if (p.when <= System.currentTimeMillis() - 60_000L) return null;
            String type = MEET.matcher(text).find() ? "meeting" : CALL.matcher(text).find() ? "call" : "remind";
            String addr = "", place = "";
            java.util.regex.Matcher m = ADDR.matcher(text);
            if (m.find()) addr = m.group(1).trim();
            else { m = ADDR2.matcher(text); if (m.find()) addr = m.group(1).trim(); }
            if (addr.isEmpty()) addr = namedPlace(text);   // "\u05E7\u05D9\u05D1\u05D5\u05E5 \u05DC\u05D4\u05D1\u05D5\u05EA \u05D7\u05D1\u05D9\u05D1\u05D4, \u05EA\u05D7\u05E0\u05EA \u05D3\u05D5\u05E8 \u05D0\u05DC\u05D5\u05DF" \u2013 the place is the address
            addr = withCity(addr, text);
            m = PLACE.matcher(text);
            if (addr.isEmpty() && m.find()) place = m.group(1);
            String w = who == null || who.matches(".*\\d.*") ? "" : who.trim();
            String title = "meeting".equals(type) ? "\u05E4\u05D2\u05D9\u05E9\u05D4" + (w.isEmpty() ? "" : " \u05E2\u05DD " + w)
                    : "call".equals(type) ? "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8" + (w.isEmpty() ? "" : " \u05DC" + w)
                    : (p.rest == null || p.rest.trim().isEmpty() ? text : p.rest.trim());
            return new JSONObject().put("type", type).put("title", title)
                    .put("date", new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(p.when)))
                    .put("time", new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(p.when)))
                    .put("minutes", 60).put("address", addr).put("place", place).put("sure", 1)
                    .put("who", w).put("phone", phone == null ? "" : phone).put("target", target == null ? "" : target).put("src", text);
        } catch (Exception e) { return null; }
    }

    /** For saying it aloud: "\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E2\u05DD \u05D9\u05D5\u05E1\u05D9, \u05D1\u05D9\u05D5\u05DD \u05E9\u05D9\u05E9\u05D9 11/12 \u05D1\u05E9\u05E2\u05D4 11:00, \u05D1\u05D0\u05D5\u05E1\u05D9\u05E9\u05E7\u05D9\u05DF 38". */
    static String spoken(JSONObject o) {
        long w = when(o);
        String where = o.optString("address").isEmpty() ? o.optString("place") : o.optString("address");
        return o.optString("title") + ", " + new SimpleDateFormat("\u05D1\u05D9\u05D5\u05DD EEEE d/M \u05D1\u05E9\u05E2\u05D4 HH:mm", new Locale("he")).format(new Date(w)) + (where.isEmpty() ? "" : ", \u05D1" + where);
    }

    // ------------------------------------------------------------------ the invitation to the client: calendar + Waze

    static String waze(String where) {
        return "https://waze.com/ul?q=" + android.net.Uri.encode(where) + "&navigate=yes";
    }

    static String waze(JSONObject m, String where) {
        if (m.optDouble("lat", 0) != 0 && m.optDouble("lng", 0) != 0)
            return "https://waze.com/ul?ll=" + m.optDouble("lat") + "," + m.optDouble("lng") + "&navigate=yes";
        return waze(where);
    }

    /** The place on the map (the phone's geocoder, in the background): the meeting gets its point, Waze the exact spot. */
    static void geocode(final Context c, final String id) {
        new Thread(() -> {
            try {
                JSONObject m = meeting(c, id);
                if (m == null) return;
                String where = m.optString("address").isEmpty() ? m.optString("place") : m.optString("address");
                if (where.isEmpty() || !android.location.Geocoder.isPresent()) return;
                // a street and number without a city would land in any town: then Waze searches the text near me instead
                if (where.matches(".*\\d.*") && city(where).isEmpty()) return;
                java.util.List<android.location.Address> r = new android.location.Geocoder(c, new Locale("he", "IL")).getFromLocationName(where + ", \u05D9\u05E9\u05E8\u05D0\u05DC", 1);
                if (r == null || r.isEmpty()) return;
                JSONObject n = meeting(c, id);
                if (n == null) return;
                n.put("lat", r.get(0).getLatitude()).put("lng", r.get(0).getLongitude()).put("updated", System.currentTimeMillis());
                MeetingsActivity.Store.save(c, n.toString());
            } catch (Exception ignored) { Err.log(ignored); }
        }).start();
    }

    /** A meeting invitation for WhatsApp: when, where, a Waze link and "add to calendar" (Google Calendar, any phone). */
    static String invite(Context c, JSONObject m) {
        long s = m.optLong("start"), e = m.optLong("end") > s ? m.optLong("end") : s + 3600_000L;
        String where = m.optString("place").isEmpty() ? m.optString("address")
                : m.optString("place") + (m.optString("address").isEmpty() || m.optString("address").equals(m.optString("place")) ? "" : ", " + m.optString("address"));
        if (where.isEmpty()) {   // the place said in the chat (kept in the notes)
            String n = m.optString("notes");
            java.util.regex.Matcher am = ADDR.matcher(n);
            where = am.find() ? am.group(1).trim() : namedPlace(n);
        }
        SimpleDateFormat g = new SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.ROOT);
        String me = Sync.myName();
        String title = "\u05E4\u05D2\u05D9\u05E9\u05D4" + (me == null || me.isEmpty() ? "" : " \u05E2\u05DD " + me);
        String cal = "https://calendar.google.com/calendar/render?action=TEMPLATE&text=" + android.net.Uri.encode(title)
                + "&dates=" + g.format(new Date(s)) + "/" + g.format(new Date(e)) + "&ctz=Asia/Jerusalem"
                + (where.isEmpty() ? "" : "&location=" + android.net.Uri.encode(where));
        return "\uD83D\uDCC5 \u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4\n" + title + "\n\uD83D\uDDD3\uFE0F " + new SimpleDateFormat("EEEE d/M \u00B7 HH:mm", new Locale("he")).format(new Date(s))
                + (where.isEmpty() ? "" : "\n\uD83D\uDCCD " + where + "\n\uD83D\uDE97 \u05E0\u05D9\u05D5\u05D5\u05D8 \u05D1-Waze: " + waze(m, where))
                + "\n\u2795 \u05DC\u05D4\u05D5\u05E1\u05E4\u05D4 \u05DC\u05D9\u05D5\u05DE\u05DF: " + cal + "\n\n\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D0\u05E9\u05E8 \u05D1\u05EA\u05E9\u05D5\u05D1\u05D4 \uD83D\uDC4D";
    }

    /** The meeting as saved (by id). */
    static JSONObject meeting(Context c, String id) {
        try { return MeetingsActivity.Store.map(c).optJSONObject(id); } catch (Exception e) { return null; }
    }

    /** Marks on the meeting that the invitation went to the client \u2013 his "\u05DE\u05D0\u05E9\u05E8" / \uD83D\uDC4D answers it. */
    static void invited(Context c, String id, String name, String phone) {
        try {
            JSONObject m = meeting(c, id);
            if (m == null) return;
            org.json.JSONArray inv = m.optJSONArray("inv") == null ? new org.json.JSONArray() : m.optJSONArray("inv");
            inv.put(new JSONObject().put("name", name).put("phone", phone).put("st", "sent").put("at", System.currentTimeMillis()));
            m.put("inv", inv).put("updated", System.currentTimeMillis());
            MeetingsActivity.Store.save(c, m.toString());
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Already handled on the screen: no notification for this text. */
    static void markSeen(Context c, String text) {
        String h = Integer.toHexString(text.trim().hashCode());
        String seen = p(c).getString("seen", "");
        p(c).edit().putString("seen", (seen.length() > 2000 ? seen.substring(seen.length() - 2000) : seen) + " " + h).apply();
    }

    /** A quick look: could this message set a time for something? */
    static boolean looks(String t) {
        return t != null && t.length() < 600 && ACT.matcher(t).find() && WHEN.matcher(t).find();
    }

    /**
     * A chat message (mine or theirs). target = "t:<id>" / "k:<id>" when it belongs to a ticket / task, else "".
     */
    static void check(Context c0, String text, String who, String phone, String target, boolean mine) {
        final Context c = c0.getApplicationContext();
        if (!on(c) || !looks(text)) return;
        String h = Integer.toHexString(text.trim().hashCode());
        String seen = p(c).getString("seen", "");
        if (seen.contains(h)) return;
        p(c).edit().putString("seen", (seen.length() > 2000 ? seen.substring(seen.length() - 2000) : seen) + " " + h).apply();
        JSONObject o = local(text, who, phone, target);
        if (o != null) { offer(c, o, text, who, phone, target); return; }   // instant: no waiting for the server
        if (Sync.on() && Cloud.user() != null) ask(c, text, who, phone, target, mine, false);
    }

    /** Typed in WhatsApp (seen by the accessibility service). While typing: instant local check only;
     *  once sent: the full check (AI too) unless an offer already came up for this draft. Returns true when offered. */
    static boolean typed(Context c0, String text, String who, boolean sent) {
        final Context c = c0.getApplicationContext();
        if (!on(c) || !typingOn(c) || !looks(text)) return false;
        if (sent) { check(c, text, who, "", "", true); return true; }
        String h = Integer.toHexString(text.trim().hashCode());
        if (p(c).getString("seen", "").contains(h)) return true;
        JSONObject o = local(text, who, "", "");
        if (o == null) return false;
        markSeen(c, text);
        offer(c, o, text, who, "", "");
        return true;
    }

    /** For the card over WhatsApp: what the draft says so far (instant, on the phone), or null. */
    static JSONObject typingFind(Context c, String text, String who) {
        if (!on(c) || !typingOn(c) || !looks(text)) return null;
        return local(text, who, "", "");
    }

    /** Keeps a found offer for the receiver / the edit screen; returns its id. */
    static String stash(Context c, JSONObject o) {
        String id = "c" + Long.toString(System.currentTimeMillis(), 36);
        p(c).edit().putString(id, o.toString()).apply();
        return id;
    }

    static boolean typingOn(Context c) { return CallLogger.prefs(c).getBoolean("commit_typing", true); }

    /** Sends the message to the AI; the answer becomes an offer (notification), or \u2013 when forced \u2013 a dialog answer. */
    static void ask(final Context c, final String text, final String who, final String phone, final String target, final boolean mine, final boolean always) {
        try {
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put("kind", "commit");
            m.put("text", text.length() > 900 ? text.substring(0, 900) : text);
            m.put("cands", who == null ? "" : who);
            m.put("type", mine ? "mine" : "them");
            m.put("now", new SimpleDateFormat("yyyy-MM-dd HH:mm EEEE", new Locale("he")).format(new Date()));
            m.put("lang", "he");
            m.put("by", Cloud.user().getUid());
            m.put("at", System.currentTimeMillis());
            Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
                reg[0] = ref.addSnapshotListener((d, err) -> {
                    if (d == null || d.getString("status") == null) return;
                    if (reg[0] != null) reg[0].remove();
                    try {
                        JSONObject o;
                        try { o = new JSONObject(String.valueOf(d.getString("commitJson"))); } catch (Exception e) { o = null; }   // the AI failed / is closed
                        boolean none = o == null || "none".equals(o.optString("type")) || o.optString("date").isEmpty();
                        if (none && always) { o = local(text); none = o == null; }   // asked by hand: the date and hour written in the text are enough
                        if (none || (!always && o.optDouble("sure") < 0.55)) {
                            if (always) offer(c, null, text, who, phone, target);
                            return;
                        }
                        o.put("who", who == null ? "" : who).put("phone", phone == null ? "" : phone).put("target", target == null ? "" : target).put("src", text);
                        if (o.optString("address").isEmpty()) o.put("address", o.optString("place").isEmpty() ? namedPlace(text) : o.optString("place"));
                        o.put("address", withCity(o.optString("address"), text));
                        offer(c, o, text, who, phone, target);
                    } catch (Exception e) { if (always) offer(c, null, text, who, phone, target); }
                });
            });
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /**
     * A text I shared by hand that the AI made nothing of (or the AI is not available): when it carries a written date / hour
     * ("\u05E0\u05E7\u05D1\u05E2 \u05DC\u05DA \u05EA\u05D5\u05E8 \u05D1\u05EA\u05D0\u05E8\u05D9\u05DA 06/01/27 \u05D1\u05E9\u05E2\u05D4 11:05"), that is offered as a meeting (an appointment, a place) or a reminder.
     */
    static JSONObject local(String text) {
        try {
            HebrewWhen.Parsed p = HebrewWhen.parse(text);
            if (p.when <= 0) return null;
            Date dt = new Date(p.when);
            boolean meet = text.matches("(?s).*(\u05EA\u05D5\u05E8|\u05E4\u05D2\u05D9\u05E9\u05D4|\u05E0\u05E4\u05D2\u05E9|\u05D6\u05D9\u05DE\u05D5\u05DF|\u05D1\u05D9\u05E7\u05D5\u05E8|\u05D1\u05DB\u05EA\u05D5\u05D1\u05EA|\u05E8\u05D0\u05D9\u05D5\u05DF|\u05D8\u05D9\u05E4\u05D5\u05DC).*");
            String t = text.replaceAll("\\s+", " ").trim();
            return new JSONObject().put("type", meet ? "meeting" : "remind").put("title", t.length() > 60 ? t.substring(0, 60) : t)
                    .put("date", new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(dt)).put("time", new SimpleDateFormat("HH:mm", Locale.ROOT).format(dt))
                    .put("minutes", 60).put("address", "").put("place", "").put("sure", 0.5);
        } catch (Exception e) { Err.log(e); return null; }
    }

    /** When, from the AI's date and time. */
    static long when(JSONObject o) {
        try {
            String t = o.optString("time").isEmpty() ? "09:00" : o.optString("time");
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).parse(o.optString("date") + " " + t).getTime();
        } catch (Exception e) { return 0; }
    }

    static String describe(JSONObject o) {
        long w = when(o);
        String day = new SimpleDateFormat("EEEE d/M \u00B7 HH:mm", new Locale("he")).format(new Date(w));
        String where = o.optString("address").isEmpty() ? o.optString("place") : o.optString("address");
        return o.optString("title") + "\n\uD83D\uDD50 " + day + (where.isEmpty() ? "" : "\n\uD83D\uDCCD " + where);
    }

    // ------------------------------------------------------------------ the offer

    private static void offer(Context c, JSONObject o, String text, String who, String phone, String target) {
        if (o == null) {   // asked from the selection menu and nothing found
            OfferActivity.show(c, null);
            return;
        }
        String id = "c" + Long.toString(System.currentTimeMillis(), 36);
        p(c).edit().putString(id, o.toString()).apply();
        if (OfferActivity.waiting) { OfferActivity.show(c, id); return; }
        boolean meet = "meeting".equals(o.optString("type"));
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8", NotificationManager.IMPORTANCE_HIGH));
        int nid = 860000 + Math.abs(id.hashCode() % 90000);
        PendingIntent rem = PendingIntent.getBroadcast(c, nid, new Intent(c, Receiver.class).setAction(ACTION).putExtra("id", id).putExtra("nid", nid).putExtra("as", "remind"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent mt = PendingIntent.getBroadcast(c, nid + 2, new Intent(c, Receiver.class).setAction(ACTION).putExtra("id", id).putExtra("nid", nid).putExtra("as", "meet"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent mc = PendingIntent.getBroadcast(c, nid + 3, new Intent(c, Receiver.class).setAction(ACTION).putExtra("id", id).putExtra("nid", nid).putExtra("as", "meetcal"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent edit = PendingIntent.getActivity(c, nid + 1, new Intent(c, OfferActivity.class).putExtra("id", id).putExtra("nid", nid)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String body = describe(o) + "\n\uD83D\uDCAC " + (who == null || who.isEmpty() ? "" : who + ": ") + "\"" + (text.length() > 120 ? text.substring(0, 120) + "\u2026" : text) + "\"";
        Notification n = new Notification.Builder(c, CH)
                .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
                .setContentTitle(meet ? "\uD83D\uDCC5 \u05DC\u05E7\u05D1\u05D5\u05E2 \u05E4\u05D2\u05D9\u05E9\u05D4?" : "\u23F0 \u05DC\u05D9\u05E6\u05D5\u05E8 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA?")
                .setContentText(o.optString("title"))
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(edit)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setPriority(Notification.PRIORITY_HIGH)
                .addAction(0, "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA", rem)
                .addAction(0, "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4", mt)
                .addAction(0, "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4 + \u05D9\u05D5\u05DE\u05DF", mc)
                .build();
        try { nm.notify(nid, n); } catch (SecurityException ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ making it

    /** Makes the reminder / meeting; returns its id ("r\u2026" reminder, "m\u2026" meeting), or null. */
    /** as: "remind" \u2013 a reminder; "meet" \u2013 a meeting in On IT only; "meetcal" \u2013 a meeting also in the phone's calendar. */
    static String make(Context c, JSONObject o, String as) {
        try {
            if ("remind".equals(as) && "meeting".equals(o.optString("type"))) o.put("type", "remind");
            if (as != null && as.startsWith("meet")) o.put("type", "meeting").put("noCal", "meet".equals(as));
            if (as != null && as.startsWith("meet") && !o.optString("title").startsWith("\u05E4\u05D2\u05D9\u05E9\u05D4"))
                o.put("title", "\u05E4\u05D2\u05D9\u05E9\u05D4" + (o.optString("who").isEmpty() ? "" : " \u05E2\u05DD " + o.optString("who")));
        } catch (Exception ignored) { Err.log(ignored); }
        return make(c, o);
    }

    static String make(Context c, JSONObject o) {
        try {
            long w = when(o);
            if (w <= 0) return null;
            String uid = Cloud.user() == null ? "" : Cloud.user().getUid();
            if (o.optString("phone").replaceAll("[^0-9]", "").length() < 8) {   // typed in WhatsApp: only the chat's name is known \u2013 find the number
                String ph = phoneFor(c, o.optString("who"));
                if (!ph.isEmpty()) o.put("phone", ph);
            }
            String target = o.optString("target");
            if (target.length() < 3) { target = ticketOf(c, o.optString("phone"), o.optString("who")); o.put("target", target); }
            JSONObject link = null;
            if (target.startsWith("t:")) {
                TicketDb.Ticket t = TicketDb.get(c).load(Long.parseLong(target.substring(2)));
                link = CallRec.link("ticket", target.substring(2), t == null ? "" : "#" + t.id + " " + t.title);
            } else if (target.startsWith("k:")) link = CallRec.link("task", target.substring(2), "");
            String note = "\uD83D\uDCAC \u05DE\u05D4\u05E6'\u05D0\u05D8" + (o.optString("who").isEmpty() ? "" : " \u05E2\u05DD " + o.optString("who")) + ": \"" + o.optString("src") + "\"";
            if (o.optString("address").isEmpty() && o.optString("place").isEmpty() && !o.optString("src").isEmpty()) {
                java.util.regex.Matcher am = ADDR.matcher(o.optString("src"));
                o.put("address", withCity(am.find() ? am.group(1).trim() : namedPlace(o.optString("src")), o.optString("src")));
            }
            if (o.optString("place").isEmpty()) o.put("place", o.optString("address"));
            if ("meeting".equals(o.optString("type"))) {
                String id = "m" + Long.toString(System.currentTimeMillis(), 36) + Long.toString((long) (Math.random() * 1679616), 36);
                JSONObject m = new JSONObject().put("id", id).put("title", o.optString("title")).put("start", w).put("end", w + o.optInt("minutes", 60) * 60_000L)
                        .put("place", o.optString("place")).put("address", o.optString("address")).put("lat", 0).put("lng", 0)
                        .put("phone", o.optString("phone")).put("client", o.optString("who")).put("who", new JSONArray())
                        .put("notes", note).put("remind", 30).put("noCal", o.optBoolean("noCal")).put("by", uid).put("created", System.currentTimeMillis()).put("updated", System.currentTimeMillis());
                if (link != null) m.put("link", link);
                MeetingsActivity.Store.save(c, m.toString());
                if (target.length() > 2) Ask.log(c, target, "\uD83D\uDCC5 \u05E0\u05E7\u05D1\u05E2\u05D4 \u05E4\u05D2\u05D9\u05E9\u05D4: " + describe(o).replace('\n', ' '));
                geocode(c, id);
                return id;
            }
            String id = "r" + Long.toString(System.currentTimeMillis(), 36) + Long.toString((long) (Math.random() * 1679616), 36);
            JSONObject r = new JSONObject().put("id", id).put("text", o.optString("title")).put("notes", note).put("when", w).put("heb", "")
                    .put("repeat", "").put("done", false).put("by", uid).put("for", uid).put("created", System.currentTimeMillis())
                    .put("updated", System.currentTimeMillis()).put("client", o.optString("who")).put("phone", o.optString("phone"))
                    .put("act", "").put("msg", "");
            if (link != null) r.put("link", link);
            Reminders.put(c, r, true);
            if (target.length() > 2) Ask.log(c, target, "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA: " + describe(o).replace('\n', ' '));
            return id;
        } catch (Exception e) { return null; }
    }

    /** The client's open ticket (the latest updated) \u2013 by phone, else by name; "" when none. */
    static String ticketOf(Context c, String phone, String name) {
        try {
            String k = phone == null || phone.replaceAll("[^0-9]", "").length() < 8 ? "" : ClientStore.key(phone);
            String n = name == null ? "" : name.trim();
            TicketDb.Ticket best = null;
            for (TicketDb.Ticket t : TicketDb.get(c).all()) {
                if (!t.isOpen()) continue;
                boolean hit = (!k.isEmpty() && !t.clientPhone.isEmpty() && ClientStore.key(t.clientPhone).equals(k))
                        || (k.isEmpty() && n.length() > 1 && t.clientName.trim().equalsIgnoreCase(n));
                if (hit && (best == null || t.updated > best.updated)) best = t;
            }
            return best == null ? "" : "t:" + best.id;
        } catch (Exception e) { return ""; }
    }

    static Intent openIntent(Context c, String id) {
        return id.startsWith("m") ? new Intent(c, MeetingsActivity.class).putExtra("show", id)
                : new Intent(c, RemindersActivity.class).putExtra("open_rem", id);
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!ACTION.equals(i.getAction())) return;
            String id = i.getStringExtra("id");
            c.getSystemService(NotificationManager.class).cancel(i.getIntExtra("nid", 0));
            try {
                String made = make(c, new JSONObject(p(c).getString(id, "{}")), i.getStringExtra("as"));
                p(c).edit().remove(id).apply();
                android.widget.Toast.makeText(c, made == null ? "\u05DC\u05D0 \u05E0\u05D5\u05E6\u05E8" : made.startsWith("m") ? ("meetcal".equals(i.getStringExtra("as")) ? "\uD83D\uDCC5 \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E7\u05D1\u05E2\u05D4 \u05D5\u05E0\u05DB\u05E0\u05E1\u05D4 \u05DC\u05D9\u05D5\u05DE\u05DF" : "\uD83D\uDCC5 \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E7\u05D1\u05E2\u05D4") : "\u23F0 \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05E0\u05D5\u05E6\u05E8\u05D4",
                        android.widget.Toast.LENGTH_LONG).show();
                if (made != null && made.startsWith("m")) afterMeeting(c, made, "meetcal".equals(i.getStringExtra("as")));
            } catch (Exception ignored) { Err.log(ignored); }
        }
    }

    /** After a meeting from a chat: "\uD83D\uDCE8 \u05E9\u05DC\u05D7 \u05D6\u05D9\u05DE\u05D5\u05DF" \u2013 WhatsApp opens on the client's chat with the invitation. */
    static void offerInvite(Context c, String meetingId) {
        try {
            JSONObject m = meeting(c, meetingId);
            if (m == null || m.optString("phone").isEmpty()) return;
            String text = invite(c, m);
            invited(c, meetingId, m.optString("client"), m.optString("phone"));
            int nid = 870000 + Math.abs(meetingId.hashCode() % 90000);
            PendingIntent wa = PendingIntent.getActivity(c, nid, WaApp.view(android.net.Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(m.optString("phone"))
                    + "?text=" + android.net.Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.notify(nid, new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_menu_send)
                    .setContentTitle("\uD83D\uDCE8 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC" + m.optString("client") + " \u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4?")
                    .setContentText("\u05E2\u05DD \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD, \u05E0\u05D9\u05D5\u05D5\u05D8 \u05D1-Waze \u05D5\u05D4\u05D5\u05E1\u05E4\u05D4 \u05DC\u05D9\u05D5\u05DE\u05DF")
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(wa).setAutoCancel(true)
                    .addAction(0, "\uD83D\uDCE8 \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", wa).build());
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ who the chat is with, and the invitation

    private static String nameKey(String n) { return n == null ? "" : n.replaceAll("[\\u200E\\u200F\\u202A-\\u202E~]", "").trim().toLowerCase(Locale.ROOT); }

    /** A WhatsApp chat seen in a notification: its name and number (the chat header shows only the name). */
    /** Once (10.385): the chat name -> number pairs learned before then may hold a private WhatsApp id (@lid) read as a
     *  number - they are dropped and learned again from real numbers only. */
    static void forgetLid(Context c) {
        SharedPreferences sp = p(c);
        if (sp.getBoolean("lid_fix2", false)) return;
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) if (k.startsWith("who_")) e.remove(k);
        e.putBoolean("lid_fix2", true).apply();
    }

    /** "0" + the last 9 digits of a private WhatsApp id: "00..." - no phone number looks like that. */
    static boolean lidLike(String phone) { return phone != null && phone.replaceAll("[^0-9]", "").matches("00\\d{8}"); }

    static void rememberChat(Context c, String name, String phone) {
        String k = nameKey(name);
        if (k.isEmpty() || phone.replaceAll("[^0-9]", "").length() < 8 || lidLike(phone)) return;
        p(c).edit().putString("who_" + k, phone).apply();
    }

    /** The number of the person I am talking to: the chat name may be a number itself, a chat seen in a notification,
     *  a saved phone contact, or a client in the client list. "" when unknown. */
    static String phoneFor(Context c, String who) {
        if (who == null || who.trim().isEmpty()) return "";
        forgetLid(c);   // the card over WhatsApp may come before any WhatsApp notification since the update
        String d = who.replaceAll("[^0-9+]", "");
        if (d.replaceAll("[^0-9]", "").length() >= 9 && who.replaceAll("[0-9+\\-\\s()\\u200E\\u200F\\u202A-\\u202E]", "").isEmpty())
            return "0" + ClientStore.key(d);
        String k = nameKey(who);
        String seen = p(c).getString("who_" + k, "");
        if (!seen.isEmpty() && !lidLike(seen)) return seen;
        String best = "";
        for (String n : PhoneContacts.numbersForName(c, who.trim())) {
            if (ClientStore.mobile(n)) return n;
            if (best.isEmpty()) best = n;
        }
        if (!best.isEmpty()) return best;
        try {
            for (TicketDb.Ticket t : TicketDb.get(c).all())
                if (!t.clientPhone.isEmpty() && nameKey(t.clientName).equals(k)) return t.clientPhone;
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    /** A meeting made from a chat. Put in the calendar \u2013 the invitation goes to the person right away (WhatsApp, sent by itself
     *  when automatic sending is on); On IT only \u2013 the "\uD83D\uDCE8 send an invitation?" notification, as before. */
    static void afterMeeting(Context c, String meetingId, boolean toCalendar) {
        if (!toCalendar || !sendInvite(c, meetingId)) offerInvite(c, meetingId);
    }

    /** Opens the chat with the invitation and presses send. false when it cannot (no number / no automatic sending). */
    static boolean sendInvite(Context c, String meetingId) {
        try {
            JSONObject m = meeting(c, meetingId);
            if (m == null || m.optString("phone").replaceAll("[^0-9]", "").length() < 8 || !WaSendService.enabled(c)) return false;
            if (!CallLogger.prefs(c).getBoolean("commit_autoinvite", true)) return false;
            String text = invite(c, m);
            WaSendService.arm(text, false);
            c.startActivity(WaApp.view(android.net.Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(m.optString("phone"))
                    + "?text=" + android.net.Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            invited(c, meetingId, m.optString("client"), m.optString("phone"));
            android.widget.Toast.makeText(c, "\uD83D\uDCE8 \u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E0\u05E9\u05DC\u05D7 \u05DC" + (m.optString("client").isEmpty() ? m.optString("phone") : m.optString("client")), android.widget.Toast.LENGTH_LONG).show();
            return true;
        } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------------ WhatsApp notifications: the last messages of a private chat

    static void fromWhatsApp(Context c, Notification n, String title) {
        try {
            forgetLid(c);
            if (!on(c)) return;
            Bundle ex = n.extras;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return;
            String sid = n.getShortcutId() == null ? "" : n.getShortcutId();
            if (sid.contains("@g.us")) return;
            String jid = WaApp.phoneOfShortcut(sid);   // "" for a private id (@lid) - not a phone number
            String name = Outsource.clean(title);
            if (name.isEmpty() || name.matches("(?i)you|\u05D0\u05EA|\u05D0\u05EA\u05D4|\u05D0\u05E0\u05D9|me")) {   // my own message: the chat is named elsewhere
                CharSequence ct = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
                name = ct != null ? Outsource.clean(ct.toString()) : "";
                if (name.isEmpty() && jid.length() >= 8) { String pn = PhoneContacts.name(c, "0" + ClientStore.key(jid)); name = pn == null ? "" : pn; }
            }
            if (jid.length() >= 8) VoiceReplyActivity.remember(c, ClientStore.key(jid), n);
            if (jid.length() >= 8 && !name.isEmpty()) rememberChat(c, name, "0" + ClientStore.key(jid));   // who this chat is: name -> number (for typing / the card)   // any chat can be answered by voice, sent directly
            Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs == null) return;
            long now = System.currentTimeMillis();
            String target = "";
            if (jid.length() >= 8) {
                String k = ClientStore.key(jid);
                for (TicketDb.Ticket t : TicketDb.get(c).all())
                    if (t.isOpen() && !t.clientPhone.isEmpty() && ClientStore.key(t.clientPhone).equals(k)) { target = "t:" + t.id; break; }
            }
            for (Parcelable p : msgs) {
                if (!(p instanceof Bundle)) continue;
                Bundle m = (Bundle) p;
                CharSequence tx = m.getCharSequence("text");
                long time = m.getLong("time", 0);
                if (tx == null || (time > 0 && now - time > 20 * 60_000L)) continue;
                boolean mine = m.getCharSequence("sender") == null && m.getParcelable("sender_person") == null;
                check(c, tx.toString(), name, jid.length() >= 8 ? "0" + ClientStore.key(jid) : "", target, mine);
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
