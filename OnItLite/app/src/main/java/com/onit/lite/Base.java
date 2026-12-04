package com.onit.lite;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.widget.Toast;

/** Shared by the screens: picking a contact from the phone's address book (no contacts permission needed). */
public abstract class Base extends Activity {
    static final int REQ_CONTACT = 11;
    private Contacts.Cb pending;

    void pickPhone(Contacts.Cb cb) {
        pending = cb;
        try {
            startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT);
        } catch (Exception e) {
            Toast.makeText(this, "\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CONTACT || res != RESULT_OK || data == null || data.getData() == null || pending == null) return;
        String name = "", num = "";
        try (Cursor q = getContentResolver().query(data.getData(), new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            if (q != null && q.moveToFirst()) {
                name = q.getString(0) == null ? "" : q.getString(0);
                num = q.getString(1) == null ? "" : q.getString(1);
            }
        } catch (Exception e) {
            Toast.makeText(this, "\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8", Toast.LENGTH_LONG).show();
            return;
        }
        if (name.isEmpty() && num.isEmpty()) return;
        Contacts.remember(this, name, num, false);
        Contacts.Cb cb = pending;
        pending = null;
        cb.on(name, num);
    }
}
