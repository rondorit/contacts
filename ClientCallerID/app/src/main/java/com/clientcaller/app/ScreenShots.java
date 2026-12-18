package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * "Capture every screen" (platform manager): opens the app's screens one after another, takes a picture of each
 * (and of the rest of a long screen, scrolled), saves them as PNG in the gallery (Pictures/OnIT-screens/date) and as
 * one ZIP to share.
 */
final class ScreenShots {
    private ScreenShots() { }

    private static final String[][] SCREENS = {
            {"MainActivity", "\u05E8\u05D0\u05E9\u05D9"},
            {"TicketsActivity", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"},
            {"TicketActivity", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u2013 \u05E4\u05EA\u05D5\u05D7\u05D4"},
            {"TicketActivity#new", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"},
            {"ClosedActivity", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E1\u05D2\u05D5\u05E8\u05D5\u05EA"},
            {"TasksActivity", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"},
            {"TasksBoardActivity", "\u05DC\u05D5\u05D7 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"},
            {"TodayActivity", "\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9"},
            {"MeetingsActivity", "\u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"},
            {"RouteActivity", "\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD"},
            {"RemindersActivity", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"},
            {"ProjectsActivity", "\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD"},
            {"QuotesActivity", "\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"},
            {"QuoteActivity", "\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D7\u05D3\u05E9\u05D4"},
            {"QuoteCheckActivity", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05D4 \u05E9\u05E7\u05D9\u05D1\u05DC\u05EA\u05D9"},
            {"CatalogActivity", "\u05E7\u05D8\u05DC\u05D5\u05D2"},
            {"TemplatesActivity", "\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA"},
            {"ProvidersActivity", "\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"},
            {"CategoriesActivity", "\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D5\u05EA"},
            {"DetailActivity", "\u05DB\u05E8\u05D8\u05D9\u05E1 \u05DC\u05E7\u05D5\u05D7"},
            {"CallRecsActivity", "\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA"},
            {"StatsActivity", "\u05E1\u05D8\u05D8\u05D9\u05E1\u05D8\u05D9\u05E7\u05D4"},
            {"ReportActivity", "\u05D3\u05D5\u05D7\u05D5\u05EA"},
            {"TeamMapActivity", "\u05DE\u05E4\u05EA \u05E6\u05D5\u05D5\u05EA"},
            {"LoansActivity", "\u05D4\u05E9\u05D0\u05DC\u05D5\u05EA \u05E6\u05D9\u05D5\u05D3"},
            {"CloudActivity", "\u05E2\u05E0\u05DF \u05D5\u05E6\u05D5\u05D5\u05EA"},
            {"HubActivity", "\u05DE\u05E8\u05DB\u05D6"},
            {"GroupSendActivity", "\u05E9\u05DC\u05D9\u05D7\u05D4 \u05E7\u05D1\u05D5\u05E6\u05EA\u05D9\u05EA"},
            {"GuideActivity", "\u05DE\u05D3\u05E8\u05D9\u05DA"}
    };
    private static final int MAX_PAGES = 4;

    private static int idx;
    private static String folder;
    private static final List<File> files = new ArrayList<>();
    private static Application.ActivityLifecycleCallbacks cb;
    private static Activity origin;

    static void ask(final Activity a) {
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCF8 " + T.t("\u05E6\u05D9\u05DC\u05D5\u05DD \u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD"))
                .setMessage(T.t("\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05EA\u05E4\u05EA\u05D7") + " " + SCREENS.length + " " + T.t("\u05DE\u05E1\u05DB\u05D9\u05DD \u05D0\u05D7\u05D3 \u05D0\u05D7\u05E8\u05D9 \u05D4\u05E9\u05E0\u05D9 \u05D5\u05EA\u05E6\u05DC\u05DD \u05DB\u05DC \u05D0\u05D7\u05D3 (\u05DE\u05E1\u05DA \u05D0\u05E8\u05D5\u05DA \u2013 \u05DB\u05DE\u05D4 \u05E6\u05D9\u05DC\u05D5\u05DE\u05D9\u05DD). \u05D6\u05D4 \u05DC\u05D5\u05E7\u05D7 \u05DB\u05D3\u05E7\u05D4 \u2013 \u05DC\u05D0 \u05DC\u05D2\u05E2\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D1\u05D6\u05DE\u05DF \u05D4\u05D6\u05D4. \u05D4\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05E0\u05E9\u05DE\u05E8\u05D5\u05EA \u05D1\u05D2\u05DC\u05E8\u05D9\u05D4 (Pictures/OnIT-screens) \u05D5\u05D1\u05E7\u05D5\u05D1\u05E5 ZIP \u05D0\u05D7\u05D3 \u05DC\u05E9\u05D9\u05EA\u05D5\u05E3. \u05E9\u05D9\u05DD \u05DC\u05D1: \u05D1\u05E6\u05D9\u05DC\u05D5\u05DE\u05D9\u05DD \u05D9\u05D5\u05E4\u05D9\u05E2\u05D5 \u05E0\u05EA\u05D5\u05E0\u05D9 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D0\u05DE\u05D9\u05EA\u05D9\u05D9\u05DD."))
                .setPositiveButton(T.t("\u05D4\u05EA\u05D7\u05DC"), (d, w) -> start(a))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void start(Activity a) {
        origin = a;
        idx = 0;
        files.clear();
        folder = "OnIT-screens/" + new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.ROOT).format(new Date());
        final Application app = a.getApplication();
        if (cb != null) app.unregisterActivityLifecycleCallbacks(cb);
        cb = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity x) {
                if (idx < 1 || idx > SCREENS.length || x == origin) return;
                final int my = idx;
                if (x.getIntent() == null || x.getIntent().getIntExtra("shot", -1) != my - 1) return;
                new Handler(Looper.getMainLooper()).postDelayed(() -> shoot(x, my - 1, 0), 2200);
            }
            @Override public void onActivityCreated(Activity x, Bundle b) { }
            @Override public void onActivityStarted(Activity x) { }
            @Override public void onActivityPaused(Activity x) { }
            @Override public void onActivityStopped(Activity x) { }
            @Override public void onActivitySaveInstanceState(Activity x, Bundle b) { }
            @Override public void onActivityDestroyed(Activity x) { }
        };
        app.registerActivityLifecycleCallbacks(cb);
        next();
    }

    private static void next() {
        final Activity a = origin;
        if (idx >= SCREENS.length) { finish(); return; }
        String cls = SCREENS[idx][0];
        boolean fresh = cls.endsWith("#new");
        if (fresh) cls = cls.substring(0, cls.length() - 4);
        try {
            Intent i = new Intent(a, Class.forName("com.clientcaller.app." + cls)).putExtra("shot", idx);
            if ("TicketActivity".equals(cls) && !fresh) {
                long id = 0;
                for (TicketDb.Ticket t : TicketDb.get(a).all()) if (!"Closed".equals(t.status)) { id = t.id; break; }
                if (id == 0) { idx++; next(); return; }
                i.putExtra("ticket", id);
            }
            if ("DetailActivity".equals(cls)) {
                if (Data.get(a).rows.isEmpty()) { idx++; next(); return; }
                i.putExtra(DetailActivity.EXTRA_ROW, 0);
            }
            idx++;
            a.startActivity(i);
            // a screen that never appears (finished at once) must not stop the run
            final int was = idx;
            new Handler(Looper.getMainLooper()).postDelayed(() -> { if (idx == was && !busy) { next(); } }, 7000);
        } catch (Throwable e) {
            idx++;
            next();
        }
    }

    private static boolean busy;

    /** Picture of the window (PixelCopy: maps and web pages too), then scroll for the next page of a long screen. */
    private static void shoot(final Activity x, final int n, final int page) {
        if (x.isFinishing() || x.isDestroyed()) { busy = false; afterScreen(x); return; }
        busy = true;
        final View root = x.getWindow().getDecorView();
        if (root.getWidth() == 0) { busy = false; afterScreen(x); return; }
        final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(x.getWindow(), bmp, r -> {
                if (r == PixelCopy.SUCCESS) save(x, bmp, String.format(Locale.ROOT, "%02d_%s%s.png", n + 1, SCREENS[n][1].replace(' ', '_').replace('/', '_'), page > 0 ? "_" + (page + 1) : ""));
                ScrollView sv = findScroll(root);
                if (sv != null && page + 1 < MAX_PAGES && sv.getChildCount() > 0 && sv.getScrollY() + sv.getHeight() < sv.getChildAt(0).getHeight() - 4) {
                    sv.scrollBy(0, (int) (sv.getHeight() * 0.9));
                    new Handler(Looper.getMainLooper()).postDelayed(() -> shoot(x, n, page + 1), 700);
                } else { busy = false; afterScreen(x); }
            }, new Handler(Looper.getMainLooper()));
        } catch (Throwable e) { busy = false; afterScreen(x); }
    }

    private static void afterScreen(Activity x) {
        if (x != origin && !x.isFinishing()) x.finish();
        new Handler(Looper.getMainLooper()).postDelayed(ScreenShots::next, 500);
    }

    private static ScrollView findScroll(View v) {
        if (v instanceof ScrollView && v.isShown() && v.getHeight() > 300) return (ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { ScrollView s = findScroll(g.getChildAt(i)); if (s != null) return s; }
        }
        return null;
    }

    private static void save(Context c, Bitmap b, String name) {
        try {
            File dir = new File(c.getCacheDir(), "share/screens");
            dir.mkdirs();
            File f = new File(dir, name);
            try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            files.add(f);
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/" + folder);
            Uri u = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (u != null) try (OutputStream o = c.getContentResolver().openOutputStream(u)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static void finish() {
        final Activity a = origin;
        a.getApplication().unregisterActivityLifecycleCallbacks(cb);
        cb = null;
        File zip = new File(new File(a.getCacheDir(), "share"), "OnIT-screens.zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip))) {
            for (File f : files) {
                z.putNextEntry(new ZipEntry(f.getName()));
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { byte[] buf = new byte[65536]; int k; while ((k = in.read(buf)) > 0) z.write(buf, 0, k); }
                z.closeEntry();
            }
        } catch (Exception ignored) { Err.log(ignored); }
        for (File f : files) f.delete();
        final int n = files.size();
        files.clear();
        new AlertDialog.Builder(a).setTitle("\u2705 " + n + " " + T.t("\u05E6\u05D9\u05DC\u05D5\u05DE\u05D9 \u05DE\u05E1\u05DA"))
                .setMessage(T.t("\u05E0\u05E9\u05DE\u05E8\u05D5 \u05D1\u05D2\u05DC\u05E8\u05D9\u05D4 \u05D1\u05EA\u05D9\u05E7\u05D9\u05D9\u05D4") + " Pictures/" + folder + "\n" + T.t("\u05D5\u05D1\u05E7\u05D5\u05D1\u05E5 ZIP \u05D0\u05D7\u05D3 \u05DC\u05E9\u05D9\u05EA\u05D5\u05E3."))
                .setPositiveButton("\uD83D\uDCE4 " + T.t("\u05E9\u05EA\u05E3 ZIP"), (d, w) -> {
                    Uri u = FilesProvider.uriFor(zip);
                    Intent s = new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    a.startActivity(Intent.createChooser(s, T.t("\u05E9\u05EA\u05E3 \u05E6\u05D9\u05DC\u05D5\u05DE\u05D9 \u05DE\u05E1\u05DA")));
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }
}
