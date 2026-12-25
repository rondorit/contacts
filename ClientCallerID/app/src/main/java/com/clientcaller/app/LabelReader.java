package com.clientcaller.app;

import android.content.Context;
import android.net.Uri;

import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * A photo of an equipment label -> serial / MAC / model. Runs on the phone (ML Kit barcodes + text recognition):
 * free, works offline, the photo does not leave the phone. The parsing itself is LabelParse.
 */
final class LabelReader {
    interface Done { void on(LabelParse.Fields f); }

    private LabelReader() { }

    /** cb is always called once, on the main thread; nothing found / an error = empty fields. */
    static void read(Context c, Uri u, final Done cb) {
        final InputImage img;
        try {
            img = InputImage.fromFilePath(c, u);
        } catch (Exception e) {
            Err.log(e);
            cb.on(new LabelParse.Fields());
            return;
        }
        final BarcodeScanner bs;
        final TextRecognizer tr;
        try {
            bs = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build());
            tr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        } catch (Throwable e) {
            Err.log(e);
            cb.on(new LabelParse.Fields());
            return;
        }
        final com.google.android.gms.tasks.Task<List<Barcode>> t1 = bs.process(img);
        final com.google.android.gms.tasks.Task<Text> t2 = tr.process(img);
        com.google.android.gms.tasks.Tasks.whenAllComplete(t1, t2).addOnCompleteListener(x -> {
            List<String> codes = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            try {
                if (t1.isSuccessful() && t1.getResult() != null) {
                    for (Barcode b : t1.getResult()) if (b.getRawValue() != null) codes.add(b.getRawValue());
                } else if (t1.getException() != null) Err.log(t1.getException());
                if (t2.isSuccessful() && t2.getResult() != null) {
                    for (Text.TextBlock bl : t2.getResult().getTextBlocks())
                        for (Text.Line ln : bl.getLines()) text.append(ln.getText()).append('\n');
                } else if (t2.getException() != null) Err.log(t2.getException());
            } catch (Exception e) {
                Err.log(e);
            }
            try { bs.close(); tr.close(); } catch (Exception e) { Err.log(e); }
            LabelParse.Fields f;
            try {
                f = LabelParse.parse(codes, text.toString());
            } catch (Exception e) {
                Err.log(e);
                f = new LabelParse.Fields();
            }
            cb.on(f);
        });
    }

    /** "S/N X \u00B7 MAC Y \u00B7 model Z" for a message. */
    static String describe(LabelParse.Fields f) {
        StringBuilder b = new StringBuilder();
        if (!f.serial.isEmpty()) b.append("S/N ").append(f.serial);
        if (!f.mac.isEmpty()) b.append(b.length() == 0 ? "" : " \u00B7 ").append("MAC ").append(f.mac);
        if (!f.model.isEmpty()) b.append(b.length() == 0 ? "" : " \u00B7 ").append(T.t("\u05D3\u05D2\u05DD ")).append(f.model);
        return b.toString();
    }

    static String nothing() {
        return T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05D1\u05EA\u05DE\u05D5\u05E0\u05D4 \u05D1\u05E8\u05E7\u05D5\u05D3, \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9 \u05D0\u05D5 MAC \u2013 \u05E0\u05E1\u05D4 \u05EA\u05DE\u05D5\u05E0\u05D4 \u05E7\u05E8\u05D5\u05D1\u05D4 \u05D5\u05D7\u05D3\u05D4 \u05D9\u05D5\u05EA\u05E8 \u05E9\u05DC \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4");
    }
}
