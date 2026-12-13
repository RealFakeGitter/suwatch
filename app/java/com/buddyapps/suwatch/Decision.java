package com.buddyapps.suwatch;

import android.app.NotificationManager;
import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * The user's answer to a request.
 *
 * Allow: writes a one-shot decision file into this app's private data dir. The root
 * watcher (module) validates it against the nonce it generated, writes the Magisk
 * policy, and only then this app's retry of `su` can succeed. Nothing is granted if
 * the watcher is not running or the file is stale.
 */
public final class Decision {

    static final long MAX_AGE_MS = 5 * 60 * 1000;
    /** magiskd caches a uid's verdict for 3 s, and every request refreshes that cache,
     *  so the first retry must wait longer than that or it keeps the deny alive. */
    private static final long FIRST_WAIT_MS = 4200;
    private static final long RETRY_MS = 3600;
    private static final int ATTEMPTS = 6;

    private Decision() {
    }

    static void allow(Context c, int uid, String nonce) {
        String stored = Prefs.pendingNonce(c, uid);
        long when = Prefs.pendingTime(c, uid);
        if (uid < 10000 || nonce == null || !nonce.matches("[0-9a-f]{32}")
                || stored == null || !stored.equals(nonce)
                || System.currentTimeMillis() - when > MAX_AGE_MS) {
            Prefs.clearPending(c, uid);
            Notify.result(c, uid, "Request expired",
                    "Nothing was granted. Ask again from the app.");
            return;
        }

        if (!writeDecision(c, uid, nonce)) {
            Notify.result(c, uid, "Could not write the decision",
                    "Nothing was granted.");
            return;
        }

        Prefs.setGranting(c, uid, true);
        Notify.progress(c, uid, "Granting root…");
        Prefs.remember(c, "Allowed: UID " + uid + " · " + Notify.time());

        final Context app = c.getApplicationContext();
        new Thread(() -> {
            boolean ok = false;
            try {
                Thread.sleep(FIRST_WAIT_MS);
            } catch (InterruptedException e) {
                Prefs.setGranting(c, uid, false);
                return;
            }
            for (int i = 0; i < ATTEMPTS && !ok; i++) {
                if (i > 0) {
                    try {
                        Thread.sleep(RETRY_MS);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                ok = canGetRoot();
            }
            Prefs.setGranting(c, uid, false);
            Prefs.clearPending(c, uid);
            String label = Notify.label(app, pkgOf(app, uid));
            if (label == null) {
                label = "UID " + uid;
            }
            if (ok) {
                Notify.result(app, uid, "Root granted: " + label,
                        "It has root now. Revoke any time in Magisk → Superuser.");
                Prefs.remember(app, "Granted: " + label + " · UID " + uid + " · " + Notify.time());
            } else {
                Notify.result(app, uid, "Not granted: " + label,
                        "The watcher did not apply it — is the SU Watch module running?");
                Prefs.remember(app, "Grant failed: UID " + uid + " · " + Notify.time());
            }
        }).start();
    }

    static void deny(Context c, int uid, String nonce) {
        Prefs.mute(c, uid);
        Prefs.clearPending(c, uid);
        c.getSystemService(NotificationManager.class).cancel(uid);
        Prefs.remember(c, "Denied: UID " + uid + " · " + Notify.time());
        Prefs.setLast(c, "Denied UID " + uid + " at " + Notify.time()
                + " — it stays denied and this app will not notify for it again.");
    }

    private static String pkgOf(Context c, int uid) {
        String[] pkgs = c.getPackageManager().getPackagesForUid(uid);
        return (pkgs == null || pkgs.length == 0) ? null : pkgs[0];
    }

    private static boolean canGetRoot() {
        try {
            Process p = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line);
            }
            int code = p.waitFor();
            return code == 0 && sb.indexOf("uid=0") >= 0;
        } catch (Exception e) {
            Log.w("suwatch", "su retry failed: " + e);
            return false;
        }
    }

    /** Only hex nonce and a numeric uid ever reach the file, so it stays trivially parseable. */
    private static boolean writeDecision(Context c, int uid, String nonce) {
        try {
            File f = new File(c.getFilesDir(), "decision.json");
            String body = "{\"uid\":" + uid + ",\"nonce\":\"" + nonce + "\",\"time\":"
                    + System.currentTimeMillis() + "}";
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            Log.i("suwatch", "decision written: " + body);
            return true;
        } catch (Exception e) {
            Log.w("suwatch", "decision write failed: " + e);
            return false;
        }
    }
}
