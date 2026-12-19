package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** A tap on a row of the "My list" widget: open the item, tick it (close), or move it one place up. No screen of its own. */
public class MyListGo extends Activity {
    static final String EXTRA_ACT = "ml_act", EXTRA_KIND = "ml_kind", EXTRA_ID = "ml_id";
    static final String OPEN = "open", DONE = "done", UP = "up";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            String act = getIntent().getStringExtra(EXTRA_ACT), kind = getIntent().getStringExtra(EXTRA_KIND), id = getIntent().getStringExtra(EXTRA_ID);
            if (act != null && kind != null && id != null) {
                if (UP.equals(act)) {
                    MyList.move(this, MyList.key(kind, id), -1);
                } else if (DONE.equals(act) && HubData.TICKET.equals(kind)) {
                    // a ticket is closed by its own screen (open sub-tasks, the summary to the client)
                    startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, Long.parseLong(id))
                            .putExtra(TicketActivity.EXTRA_CLOSE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } else if (DONE.equals(act)) {
                    boolean ok = MyList.done(this, kind, id) != null;
                    Toast.makeText(this, ok ? "\u2714 " + T.t("\u05E0\u05E1\u05D2\u05E8") : T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E1\u05D2\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D9\u05D8"), Toast.LENGTH_SHORT).show();
                } else {
                    startActivity(HubData.open(this, kind, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            }
        } catch (Exception e) { Err.log(e); }
        MyListWidget.updateAll(this);
        finish();
    }
}
