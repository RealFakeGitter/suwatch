package com.buddyapps.suwatch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * Receives a root request from the module's watcher.
 *
 * Signature permission on the component keeps normal apps out; on API 34+ the
 * sender uid is checked too. `am broadcast` from root reports sentFromUid -1.
 */
public class RequestReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        int from = Build.VERSION.SDK_INT >= 34 ? getSentFromUid() : -1;
        Log.i("suwatch", "request received, sentFromUid=" + from);
        if (from != 0 && from != -1) {
            return;
        }

        int uid = i.getIntExtra("uid", -1);
        String pkg = i.getStringExtra("pkg");
        String nonce = i.getStringExtra("nonce");

        // Fail closed on anything unexpected.
        if (uid < 10000) {
            Log.i("suwatch", "ignoring uid " + uid);
            return;
        }
        if (nonce == null || !nonce.matches("[0-9a-f]{32}")) {
            Log.i("suwatch", "ignoring request with no valid nonce");
            return;
        }
        if (Prefs.muted(c, uid)) {
            Log.i("suwatch", "uid " + uid + " is muted");
            return;
        }
        if (Prefs.isGranting(c, uid)) {
            Log.i("suwatch", "grant in progress for uid " + uid + ", ignoring its retry");
            return;
        }

        Prefs.setPending(c, uid, nonce);
        Notify.post(c, uid, pkg, nonce);
    }
}
