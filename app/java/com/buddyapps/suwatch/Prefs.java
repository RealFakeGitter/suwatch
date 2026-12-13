package com.buddyapps.suwatch;

import android.content.Context;
import android.content.SharedPreferences;

/** Small key-value store: pending requests, muted uids, recent list. */
public final class Prefs {

    private static final String FILE = "sw";

    private Prefs() {
    }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static void setPending(Context c, int uid, String nonce) {
        sp(c).edit()
                .putString("nonce_" + uid, nonce)
                .putLong("nonce_time_" + uid, System.currentTimeMillis())
                .apply();
    }

    static String pendingNonce(Context c, int uid) {
        return sp(c).getString("nonce_" + uid, null);
    }

    static long pendingTime(Context c, int uid) {
        return sp(c).getLong("nonce_time_" + uid, 0);
    }

    static void clearPending(Context c, int uid) {
        sp(c).edit().remove("nonce_" + uid).remove("nonce_time_" + uid).apply();
    }

    static void mute(Context c, int uid) {
        sp(c).edit().putBoolean("mute_" + uid, true).apply();
    }

    static boolean muted(Context c, int uid) {
        return sp(c).getBoolean("mute_" + uid, false);
    }

    /** True while a grant for this uid is being applied: expected rejections are ignored. */
    static void setGranting(Context c, int uid, boolean on) {
        sp(c).edit().putBoolean("granting_" + uid, on)
                .putLong("granting_time_" + uid, System.currentTimeMillis()).apply();
    }

    static boolean isGranting(Context c, int uid) {
        if (!sp(c).getBoolean("granting_" + uid, false)) {
            return false;
        }
        if (System.currentTimeMillis() - sp(c).getLong("granting_time_" + uid, 0) > 40_000) {
            setGranting(c, uid, false);
            return false;
        }
        return true;
    }

    static void remember(Context c, String line) {
        String old = sp(c).getString("recent", "");
        String[] parts = old.isEmpty() ? new String[0] : old.split("\n");
        StringBuilder sb = new StringBuilder(line);
        for (int i = 0; i < parts.length && i < 14; i++) {
            sb.append('\n').append(parts[i]);
        }
        sp(c).edit().putString("recent", sb.toString()).apply();
    }

    static String recent(Context c) {
        return sp(c).getString("recent", "");
    }

    static void setLast(Context c, String s) {
        sp(c).edit().putString("last", s).apply();
    }

    static String last(Context c) {
        return sp(c).getString("last", "Nothing yet.");
    }

    static void clearRecent(Context c) {
        sp(c).edit().remove("recent").remove("last").apply();
    }
}
