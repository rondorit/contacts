package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

/**
 * Barcode / QR scanning. Opens the app's own aimed scanner (ScanActivity: a narrow window, scan on press);
 * if the camera cannot be opened, Google's full-screen code scanner is used instead.
 */
final class Scanner {
    interface Result { void on(String code); }

    private static Result pending;

    private Scanner() { }

    static void scan(final Activity a, final Result cb) {
        pending = cb;
        try {
            a.startActivity(new Intent(a, ScanActivity.class));
        } catch (Exception e) {
            fallback(a);
        }
    }

    /** Called by ScanActivity with the code inside the window. */
    static void deliver(String code) {
        Result r = pending;
        pending = null;
        if (r != null && code != null) r.on(code);
    }

    static void cancel() {
        pending = null;
    }

    /** Google's code scanner (full screen, automatic). */
    static void fallback(final Activity a) {
        final Result cb = pending;
        pending = null;
        if (cb == null) return;
        try {
            GmsBarcodeScannerOptions o = new GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                    .enableAutoZoom()
                    .build();
            GmsBarcodeScanner s = GmsBarcodeScanning.getClient(a, o);
            s.startScan()
                    .addOnSuccessListener(b -> {
                        String v = b.getRawValue();
                        if (v != null) cb.on(v.trim());
                    })
                    .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05D4\u05E1\u05E8\u05D9\u05E7\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show());
        } catch (Throwable e) {
            Toast.makeText(a, T.t("\u05E1\u05E8\u05D9\u05E7\u05D4 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05E0\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
