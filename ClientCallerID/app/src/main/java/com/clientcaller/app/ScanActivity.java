package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.List;

/**
 * Aimed barcode scanning: only a code inside the window counts (the one nearest the centre),
 * and scanning starts when the user presses "Scan" (or a volume key) \u2013 not on every code around.
 */
@SuppressWarnings("deprecation")
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {
    private static final int REQ_CAM = 61;
    private static final long WINDOW_MS = 2500;

    private Camera cam;
    private int camRot = 90, pw, ph;
    private SurfaceView sv;
    private Aim aim;
    private FrameLayout frame;
    private TextView btn, status;
    private BarcodeScanner scanner;
    private volatile boolean busy, scanning, done;
    private long scanUntil;
    private boolean torch, square, auto;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        square = CallLogger.prefs(this).getBoolean("scan_square", false);
        auto = CallLogger.prefs(this).getBoolean("scan_auto", false);
        scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        frame = new FrameLayout(this);
        sv = new SurfaceView(this);
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        aim = new Aim();
        frame.addView(aim, new FrameLayout.LayoutParams(-1, -1));
        frame.setOnClickListener(v -> focus());
        FrameLayout holder = new FrameLayout(this);
        holder.addView(frame, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));

        status = Ui.text(this, T.t("\u05DB\u05D5\u05D5\u05DF \u05D0\u05EA \u05D4\u05D1\u05E8\u05E7\u05D5\u05D3 \u05D0\u05DC \u05D4\u05E7\u05D5 \u05D4\u05D0\u05D3\u05D5\u05DD \u05D5\u05DC\u05D7\u05E5 \"\u05E1\u05E8\u05D5\u05E7\""), 14, 0xFFB9C4C2, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 6));
        root.addView(status);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 18));
        bar.addView(small("\uD83D\uDD26", T.t("\u05E4\u05E0\u05E1"), v -> toggleTorch()));
        bar.addView(small(square ? "\u25A2" : "\u25AD", T.t("\u05E6\u05D5\u05E8\u05EA \u05D4\u05D7\u05DC\u05D5\u05DF"), v -> {
            square = !square;
            CallLogger.prefs(this).edit().putBoolean("scan_square", square).apply();
            ((TextView) v).setText(square ? "\u25A2" : "\u25AD");
            aim.invalidate();
        }));
        btn = Ui.text(this, "", 18, Theme.ON_MINT, true);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(Ui.rounded(Theme.MINT, 12, this));
        btn.setOnClickListener(v -> startScan());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f);
        blp.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        bar.addView(btn, blp);
        bar.addView(small(auto ? "A" : "\u270B", T.t("\u05E1\u05E8\u05D9\u05E7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA"), v -> {
            auto = !auto;
            CallLogger.prefs(this).edit().putBoolean("scan_auto", auto).apply();
            ((TextView) v).setText(auto ? "A" : "\u270B");
            Toast.makeText(this, auto ? T.t("\u05E1\u05E8\u05D9\u05E7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA: \u05DB\u05DC \u05D1\u05E8\u05E7\u05D5\u05D3 \u05D1\u05EA\u05D5\u05DA \u05D4\u05D7\u05DC\u05D5\u05DF") : T.t("\u05E1\u05E8\u05D9\u05E7\u05D4 \u05D1\u05DC\u05D7\u05D9\u05E6\u05D4 \u05E2\u05DC \"\u05E1\u05E8\u05D5\u05E7\""), Toast.LENGTH_SHORT).show();
            paintButton();
        }));
        bar.addView(small("\u2715", T.t("\u05E1\u05D2\u05D5\u05E8"), v -> finish()));
        root.addView(bar);
        setContentView(root);
        paintButton();
        sv.getHolder().addCallback(this);
    }

    private TextView small(String icon, String desc, View.OnClickListener l) {
        TextView t = Ui.text(this, icon, 20, Theme.TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rounded(0xFF1C2628, 12, this));
        t.setContentDescription(desc);
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 56)));
        return t;
    }

    private void paintButton() {
        btn.setText(auto ? "\uD83D\uDD0D " + T.t("\u05E1\u05D5\u05E8\u05E7\u2026") : scanning ? "\u23F3 " + T.t("\u05E1\u05D5\u05E8\u05E7\u2026") : "\uD83D\uDD0D " + T.t("\u05E1\u05E8\u05D5\u05E7"));
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) {
            if (e.getRepeatCount() == 0) startScan();
            return true;
        }
        return super.onKeyDown(code, e);
    }

    private void startScan() {
        if (done) return;
        scanning = true;
        scanUntil = System.currentTimeMillis() + WINDOW_MS;
        status.setText(T.t("\u05E1\u05D5\u05E8\u05E7\u2026"));
        paintButton();
        ui.postDelayed(() -> {
            if (scanning && !done && System.currentTimeMillis() >= scanUntil) {
                scanning = false;
                status.setText(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05E8\u05E7\u05D5\u05D3 \u05D1\u05EA\u05D5\u05DA \u05D4\u05D7\u05DC\u05D5\u05DF \u2013 \u05E7\u05E8\u05D1 / \u05DB\u05D5\u05D5\u05DF \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"));
                paintButton();
            }
        }, WINDOW_MS + 50);
    }

    // ------------------------------------------------------------------ camera

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
        } else if (sv.getHolder().getSurface().isValid()) {
            open(sv.getHolder());
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        if (req == REQ_CAM && (r.length == 0 || r[0] != PackageManager.PERMISSION_GRANTED)) {
            Toast.makeText(this, T.t("\u05E0\u05D3\u05E8\u05E9\u05EA \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05E6\u05DC\u05DE\u05D4 \u05DC\u05E1\u05E8\u05D9\u05E7\u05D4"), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        close();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { scanner.close(); } catch (Exception ignored) { Err.log(ignored); }
        if (!done) Scanner.cancel();
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(h);
    }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { close(); }

    private void open(SurfaceHolder h) {
        if (cam != null) return;
        try {
            int id = 0;
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { id = i; break; }
            }
            Camera.getCameraInfo(id, info);
            cam = Camera.open(id);
            int disp = getWindowManager().getDefaultDisplay().getRotation();
            int deg = disp == Surface.ROTATION_90 ? 90 : disp == Surface.ROTATION_180 ? 180 : disp == Surface.ROTATION_270 ? 270 : 0;
            camRot = (info.orientation - deg + 360) % 360;
            cam.setDisplayOrientation(camRot);
            Camera.Parameters p = cam.getParameters();
            Camera.Size best = null;
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                if (best == null || Math.abs(s.width * s.height - 1280 * 720) < Math.abs(best.width * best.height - 1280 * 720)) best = s;
            }
            if (best != null) p.setPreviewSize(best.width, best.height);
            List<String> fm = p.getSupportedFocusModes();
            if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            else if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_AUTO)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            cam.setParameters(p);
            Camera.Size ps = cam.getParameters().getPreviewSize();
            pw = ps.width;
            ph = ps.height;
            // Keep the picture's proportions so the aiming window matches the image.
            frame.post(() -> {
                int W = ((View) frame.getParent()).getWidth(), H = ((View) frame.getParent()).getHeight();
                boolean rot = camRot % 180 != 0;
                double ar = rot ? (double) ph / pw : (double) pw / ph;   // width / height on screen
                int w = W, hh = (int) (W / ar);
                if (hh > H) { hh = H; w = (int) (H * ar); }
                ViewGroup.LayoutParams lp = frame.getLayoutParams();
                lp.width = w;
                lp.height = hh;
                frame.setLayoutParams(lp);
            });
            cam.setPreviewDisplay(h);
            cam.setPreviewCallback(this);
            cam.startPreview();
            if (torch) setTorch(true);
        } catch (Exception e) {
            close();
            Toast.makeText(this, T.t("\u05D4\u05DE\u05E6\u05DC\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7\u05D4 \u2013 \u05E2\u05D5\u05D1\u05E8 \u05DC\u05E1\u05D5\u05E8\u05E7 \u05E9\u05DC Google"), Toast.LENGTH_LONG).show();
            Scanner.fallback(this);
            done = true;
            finish();
        }
    }

    private void close() {
        if (cam == null) return;
        try {
            cam.setPreviewCallback(null);
            cam.stopPreview();
            cam.release();
        } catch (Exception ignored) { Err.log(ignored); }
        cam = null;
    }

    private void focus() {
        try {
            if (cam != null) cam.autoFocus((ok, c) -> { });
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private void toggleTorch() {
        torch = !torch;
        setTorch(torch);
    }

    private void setTorch(boolean on) {
        try {
            Camera.Parameters p = cam.getParameters();
            List<String> f = p.getSupportedFlashModes();
            if (f == null || !f.contains(Camera.Parameters.FLASH_MODE_TORCH)) return;
            p.setFlashMode(on ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF);
            cam.setParameters(p);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ frames

    /** The aiming window as fractions of the picture (left, top, right, bottom). */
    private RectF window() {
        if (!square) return new RectF(0.08f, 0.42f, 0.92f, 0.58f);
        float hh = Math.min(0.6f * aimRatio(), 0.9f);
        return new RectF(0.2f, 0.5f - hh / 2, 0.8f, 0.5f + hh / 2);
    }

    private float aimRatio() {
        // a square on screen: same pixels across and down
        int w = aim.getWidth(), h = aim.getHeight();
        return h == 0 ? 0.4f : (float) w / h;
    }

    @Override
    public void onPreviewFrame(byte[] data, Camera c) {
        if (done || busy || (!scanning && !auto) || data == null) return;
        if (scanning && System.currentTimeMillis() > scanUntil) return;
        busy = true;
        final boolean rot = camRot % 180 != 0;
        final int iw = rot ? ph : pw, ih = rot ? pw : ph;    // upright image size
        final RectF win = window();
        InputImage img = InputImage.fromByteArray(data, pw, ph, camRot, InputImage.IMAGE_FORMAT_NV21);
        scanner.process(img)
                .addOnSuccessListener(list -> {
                    Barcode pick = null;
                    double bestD = Double.MAX_VALUE;
                    for (Barcode b : list) {
                        Rect r = b.getBoundingBox();
                        if (r == null || b.getRawValue() == null) continue;
                        float cx = r.exactCenterX() / iw, cy = r.exactCenterY() / ih;
                        if (!win.contains(cx, cy)) continue;      // only inside the window
                        double d = Math.hypot(cx - win.centerX(), cy - win.centerY());
                        if (d < bestD) { bestD = d; pick = b; }
                    }
                    if (pick != null && !done) {
                        done = true;
                        scanning = false;
                        try {
                            ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(60);
                        } catch (Exception ignored) { Err.log(ignored); }
                        Scanner.deliver(pick.getRawValue().trim());
                        finish();
                    }
                })
                .addOnCompleteListener(t -> busy = false);
    }

    // ------------------------------------------------------------------ overlay

    private final class Aim extends View {
        private final Paint dim = new Paint(), edge = new Paint(Paint.ANTI_ALIAS_FLAG), laser = new Paint();

        Aim() {
            super(ScanActivity.this);
            dim.setColor(0x99000000);
            edge.setColor(Theme.MINT);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Ui.dp(ScanActivity.this, 2));
            laser.setColor(0xFFFF3B30);
            laser.setStrokeWidth(Ui.dp(ScanActivity.this, 2));
        }

        @Override
        protected void onDraw(Canvas c) {
            int W = getWidth(), H = getHeight();
            RectF f = window();
            RectF r = new RectF(f.left * W, f.top * H, f.right * W, f.bottom * H);
            c.drawRect(0, 0, W, r.top, dim);
            c.drawRect(0, r.bottom, W, H, dim);
            c.drawRect(0, r.top, r.left, r.bottom, dim);
            c.drawRect(r.right, r.top, W, r.bottom, dim);
            c.drawRoundRect(r, Ui.dp(ScanActivity.this, 6), Ui.dp(ScanActivity.this, 6), edge);
            float y = r.centerY();
            c.drawLine(r.left + Ui.dp(ScanActivity.this, 6), y, r.right - Ui.dp(ScanActivity.this, 6), y, laser);
        }
    }
}
