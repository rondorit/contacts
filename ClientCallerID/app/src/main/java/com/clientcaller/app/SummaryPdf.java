package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * \uD83D\uDCC4 The AI summary of a ticket (or a task / client card) as a clean one-to-two page PDF: the business, the client,
 * the ticket's few details and the summary as it is seen in the app - without the notes, photos or attachments.
 * To view, send to the client by WhatsApp / e-mail, or share anywhere.
 */
final class SummaryPdf {
    private static final int W = 595, H = 842, M = 40;
    private static final float BOTTOM = H - M - 22;
    private static final int BLUE = 0xFF1565C0, DARK = 0xFF0D47A1, LIGHT = 0xFFEEF4FC, GRAY = 0xFF6B7280, TEXT = 0xFF1F2937, LINE = 0xFFD8DEE8;

    private PdfDocument doc;
    private PdfDocument.Page page;
    private Canvas cv;
    private float y;
    private int pageNo;
    private boolean rtl = true;
    private String foot = "";

    private SummaryPdf() { }

    private static String statusHe(String s) {
        if ("Open".equals(s)) return T.t("\u05E4\u05EA\u05D5\u05D7\u05D4");
        if ("In progress".equals(s)) return T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC");
        if ("Waiting for client".equals(s)) return T.t("\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7");
        if ("Waiting for outsourcing".equals(s)) return T.t("\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5");
        if ("Closed".equals(s)) return T.t("\u05E0\u05E1\u05D2\u05E8\u05D4");
        return s;
    }

    /** From the summary card: the menu (view / WhatsApp / e-mail / share). */
    static void menu(final Activity a, final String key, final String about, final String[] lines) {
        if (lines == null || lines.length == 0) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05D9\u05D9\u05E6\u05D0"), Toast.LENGTH_SHORT).show(); return; }
        final TicketDb.Ticket t = ticketOf(a, key);
        final String phone = t == null ? "" : t.clientPhone.trim();
        List<String> o = new ArrayList<>();
        o.add(T.t("\uD83D\uDCC4 \u05E6\u05E4\u05D4 \u05D1-PDF"));
        if (!phone.isEmpty()) o.add(T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        o.add(T.t("\u2709\uFE0F \u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC"));
        o.add(T.t("\uD83D\uDCE4 \u05E9\u05EA\u05E3\u2026"));
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCC4 " + T.t("\u05D9\u05D9\u05E6\u05D5\u05D0 \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD"))
                .setItems(o.toArray(new String[0]), (d, w) -> {
                    String c = o.get(w);
                    File f;
                    try { f = new SummaryPdf().make(a, key, about, lines, t); } catch (Exception e) {
                        Toast.makeText(a, T.t("\u05D9\u05E6\u05D9\u05E8\u05EA \u05D4-PDF \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
                        return;
                    }
                    Uri u = FilesProvider.uriFor(f);
                    String subject = t != null ? T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " " + t.title : T.t("\u05E1\u05D9\u05DB\u05D5\u05DD");
                    try {
                        if (c.contains("\uD83D\uDCC4")) {
                            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                        } else if (c.contains("\uD83D\uDCAC")) {
                            Intent i = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u)
                                    .putExtra(Intent.EXTRA_TEXT, subject)
                                    .putExtra("jid", DetailActivity.whatsAppNumber(phone) + "@s.whatsapp.net")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            a.startActivity(WaApp.send(i));
                        } else {
                            Intent i = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u)
                                    .putExtra(Intent.EXTRA_SUBJECT, subject).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            if (c.contains("\u2709\uFE0F")) {
                                String mail = t == null ? "" : ClientPick.contactEmail(a, t.clientName, t.clientPhone);
                                if (mail != null && !mail.isEmpty()) i.putExtra(Intent.EXTRA_EMAIL, new String[]{mail});
                                a.startActivity(Intent.createChooser(i, T.t("\u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC")));
                            } else a.startActivity(Intent.createChooser(i, T.t("\u05E9\u05EA\u05E3 \u05D0\u05EA \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD")));
                        }
                    } catch (Exception e) {
                        Toast.makeText(a, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private static TicketDb.Ticket ticketOf(Activity a, String key) {
        if (key == null || !key.matches("t\\d+")) return null;
        try { return TicketDb.get(a).load(Long.parseLong(key.substring(1))); } catch (Exception e) { return null; }
    }

    private File make(Activity a, String key, String about, String[] lines, TicketDb.Ticket t) throws Exception {
        rtl = T.rtlCode(T.current());
        doc = new PdfDocument();
        String biz = Issuer.get(a, 0);
        foot = T.t("\u05D4\u05D5\u05E4\u05E7 \u05D1-On IT") + (biz == null || biz.isEmpty() ? "" : " \u00B7 " + biz) + " \u00B7 " + TicketDb.fmt(System.currentTimeMillis()).substring(0, 10);
        newPage();

        // header band
        Paint band = new Paint();
        band.setColor(BLUE);
        cv.drawRect(0, 0, W, 96, band);
        text(t != null ? T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC \u05D1\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA") : T.t("\u05E1\u05D9\u05DB\u05D5\u05DD"), M, 24, W - 2 * M, 24, true, Color.WHITE, Layout.Alignment.ALIGN_NORMAL);
        String sub = t != null ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (t.title.isEmpty() ? "" : "  \u2022  " + t.title) : (about.length() > 140 ? about.substring(0, 140) + "\u2026" : about);
        text(sub, M, 60, W - 2 * M, 13, false, 0xE6FFFFFF, Layout.Alignment.ALIGN_NORMAL);
        y = 114;

        if (t != null) {
            // from (the business) and to (the client)
            float colW = (W - 2 * M - 24) / 2f;
            String iss = Issuer.block(Issuer.byId(a, ""));
            float h1 = text(T.t("\u05DE\u05D0\u05EA:\n") + iss, rtl ? W - M - colW : M, y, colW, 11, false, TEXT, Layout.Alignment.ALIGN_NORMAL);
            StringBuilder to = new StringBuilder(T.t("\u05DC\u05DB\u05D1\u05D5\u05D3:\n")).append(t.clientName.isEmpty() ? "-" : t.clientName);
            if (!t.clientPhone.isEmpty()) to.append(T.t("\n\u05D8\u05DC': ")).append(t.clientPhone);
            float h2 = text(to.toString(), rtl ? M : W - M - colW, y, colW, 11, false, TEXT, Layout.Alignment.ALIGN_NORMAL);
            y += Math.max(h1, h2) + 14;

            // the ticket's details: a light box, two columns of label / value
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{T.t("\u05E1\u05D8\u05D8\u05D5\u05E1"), statusHe(t.status)});
            rows.add(new String[]{T.t("\u05E0\u05E4\u05EA\u05D7\u05D4"), TicketDb.fmt(t.created)});
            if ("Closed".equals(t.status)) rows.add(new String[]{T.t("\u05E0\u05E1\u05D2\u05E8\u05D4"), TicketDb.fmt(t.updated)});
            else rows.add(new String[]{T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05D0\u05D7\u05E8\u05D5\u05DF"), TicketDb.fmt(t.updated)});
            if (!t.equipment.isEmpty()) rows.add(new String[]{T.t("\u05E6\u05D9\u05D5\u05D3"), t.equipment});
            if (!t.assignee.isEmpty()) rows.add(new String[]{T.t("\u05D8\u05DB\u05E0\u05D0\u05D9"), t.assignee});
            if (!t.provider.isEmpty()) rows.add(new String[]{T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA"), t.provider});
            float boxTop = y, half = (W - 2 * M) / 2f;
            float rowH = 22;
            int perCol = (rows.size() + 1) / 2;
            Paint bg = new Paint();
            bg.setColor(LIGHT);
            cv.drawRoundRect(new RectF(M, boxTop, W - M, boxTop + perCol * rowH + 12), 8, 8, bg);
            for (int i = 0; i < rows.size(); i++) {
                int col = i / perCol, r = i % perCol;
                float x0 = rtl ? (col == 0 ? M + half : M) : (col == 0 ? M : M + half);
                float yy = boxTop + 8 + r * rowH;
                text(rows.get(i)[0] + ":", rtl ? x0 + half - 90 - 10 : x0 + 10, yy, 90, 10.5f, true, GRAY, Layout.Alignment.ALIGN_NORMAL);
                text(rows.get(i)[1], rtl ? x0 + 10 : x0 + 100, yy, half - 110, 10.5f, false, TEXT, Layout.Alignment.ALIGN_NORMAL);
            }
            y = boxTop + perCol * rowH + 28;
            if (!t.description.trim().isEmpty()) {
                heading(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D9\u05D4"));
                flow(t.description.trim().length() > 600 ? t.description.trim().substring(0, 600) + "\u2026" : t.description.trim(), M, W - 2 * M, 11, TEXT);
                y += 14;
            }
        }

        heading(T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D4\u05D8\u05D9\u05E4\u05D5\u05DC"));
        for (String l : lines) {
            if (l == null || l.trim().isEmpty()) continue;
            ensure(24);
            float bx = rtl ? W - M - 10 : M;
            text("\u2022", bx, y, 10, 12, true, BLUE, Layout.Alignment.ALIGN_CENTER);
            flow(l.trim(), rtl ? M : M + 16, W - 2 * M - 16, 12, TEXT);
            y += 8;
        }
        finishPage();
        File dir = new File(a.getCacheDir(), "share");
        dir.mkdirs();
        File f = new File(dir, (t != null ? "summary-ticket-" + t.id : "summary-" + key.replaceAll("[^A-Za-z0-9]", "")) + ".pdf");
        try (FileOutputStream o = new FileOutputStream(f)) { doc.writeTo(o); }
        doc.close();
        return f;
    }

    private void heading(String s) {
        ensure(44);
        text(s, M, y, W - 2 * M, 14, true, DARK, Layout.Alignment.ALIGN_NORMAL);
        y += 22;
        Paint p = new Paint();
        p.setColor(LINE);
        p.setStrokeWidth(1f);
        cv.drawLine(M, y, W - M, y, p);
        y += 10;
    }

    private void newPage() {
        finishPage();
        pageNo++;
        page = doc.startPage(new PdfDocument.PageInfo.Builder(W, H, pageNo).create());
        cv = page.getCanvas();
        y = M;
    }

    private void finishPage() {
        if (page == null) return;
        text(foot + (pageNo > 1 ? "  \u00B7  " + T.t("\u05E2\u05DE\u05D5\u05D3 ") + pageNo : ""), M, H - M - 6, W - 2 * M, 9, false, GRAY, Layout.Alignment.ALIGN_CENTER);
        doc.finishPage(page);
        page = null;
    }

    private void ensure(float need) {
        if (y + need > BOTTOM) newPage();
    }

    /** Text that may continue on the next page, line by line. */
    private void flow(String s, float x, float width, float size, int color) {
        StaticLayout l = layout(s, width, size, false, color, Layout.Alignment.ALIGN_NORMAL);
        int line = 0, lines = l.getLineCount();
        while (line < lines) {
            if (y + (l.getLineBottom(line) - l.getLineTop(line)) > BOTTOM) newPage();
            int last = line;
            while (last + 1 < lines && y + (l.getLineBottom(last + 1) - l.getLineTop(line)) <= BOTTOM) last++;
            float top = l.getLineTop(line), h = l.getLineBottom(last) - top;
            cv.save();
            cv.clipRect(x, y, x + width, y + h);
            cv.translate(x, y - top);
            l.draw(cv);
            cv.restore();
            y += h;
            line = last + 1;
        }
    }

    private StaticLayout layout(String s, float width, float size, boolean bold, int color, Layout.Alignment align) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTextSize(size);
        tp.setColor(color);
        if (bold) tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return StaticLayout.Builder.obtain(s, 0, s.length(), tp, (int) Math.max(10, width))
                .setAlignment(align)
                .setLineSpacing(2f, 1f)
                .setTextDirection(rtl ? TextDirectionHeuristics.FIRSTSTRONG_RTL : TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .build();
    }

    private float text(String s, float x, float top, float width, float size, boolean bold, int color, Layout.Alignment align) {
        StaticLayout l = layout(s, width, size, bold, color, align);
        cv.save();
        cv.translate(x, top);
        l.draw(cv);
        cv.restore();
        return l.getHeight();
    }
}
