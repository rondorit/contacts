package com.clientcaller.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Aluminum sketches module: window / shutter / storefront / Mamad sketches with dimensions.
 * The drawing tool is a bundled page (assets/aluminum-sketch.html); this activity hosts it
 * and lets it share a PNG sketch or a text summary (WhatsApp / email).
 * Optional extra "client": client name to pre-fill the project's client field.
 */
public class SketchActivity extends Activity {
    public static final String EXTRA_CLIENT = "client";
    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("\u05E1\u05E7\u05D9\u05E6\u05D5\u05EA \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD");
        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        web.addJavascriptInterface(new Bridge(), "OnIT");
        final String client = getIntent().getStringExtra(EXTRA_CLIENT);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (client != null && !client.trim().isEmpty()) {
                    v.evaluateJavascript("window.onitClient&&onitClient(" + JSONObject.quote(client.trim()) + ")", null);
                }
            }
        });
        web.loadUrl("file:///android_asset/aluminum-sketch.html");
        setContentView(web);
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private class Bridge {
        @JavascriptInterface
        public void sharePng(String base64, String caption) {
            runOnUiThread(() -> {
                try {
                    byte[] data = Base64.decode(base64, Base64.DEFAULT);
                    File dir = new File(getCacheDir(), "share");
                    dir.mkdirs();
                    File f = new File(dir, "sketch_" + System.currentTimeMillis() + ".png");
                    try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
                    Uri u = FilesProvider.uriFor(f);
                    Intent i = new Intent(Intent.ACTION_SEND).setType("image/png")
                            .putExtra(Intent.EXTRA_STREAM, u)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    if (caption != null && !caption.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, caption);
                    i.setClipData(ClipData.newRawUri("", u));
                    startActivity(Intent.createChooser(i, "\u05E9\u05DC\u05D9\u05D7\u05EA \u05E1\u05E7\u05D9\u05E6\u05D4"));
                } catch (Exception ex) {
                    Toast.makeText(SketchActivity.this, "\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E9\u05EA\u05E3: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void shareText(String text) {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(i, "\u05E9\u05DC\u05D9\u05D7\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD"));
                } catch (Exception ignored) { }
            });
        }
    }
}
