package com.buddyapps.suwatch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The Allow / Deny buttons on a request notification. Not exported: only this app sends to it. */
public class DecisionReceiver extends BroadcastReceiver {

    static final String ACTION_ALLOW = "com.buddyapps.suwatch.ALLOW";
    static final String ACTION_DENY = "com.buddyapps.suwatch.DENY";

    @Override
    public void onReceive(Context c, Intent i) {
        int uid = i.getIntExtra("uid", -1);
        String nonce = i.getStringExtra("nonce");
        if (uid < 10000) {
            return;
        }
        if (ACTION_ALLOW.equals(i.getAction())) {
            Decision.allow(c, uid, nonce);
        } else if (ACTION_DENY.equals(i.getAction())) {
            Decision.deny(c, uid, nonce);
        }
    }
}
