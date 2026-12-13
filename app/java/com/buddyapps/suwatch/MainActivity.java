package com.buddyapps.suwatch;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

public class MainActivity extends Activity {

    private TextView status;
    private TextView last;
    private TextView recent;
    private Button perm;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int bg = getColor(R.color.bg);
        int card = getColor(R.color.card);
        int text = getColor(R.color.text);
        int muted = getColor(R.color.muted);
        int accent = getColor(R.color.accent);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * d);
        int gap = (int) (12 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(bg);

        TextView title = textView("SU Watch", text, 24, Typeface.BOLD);
        root.addView(title);

        TextView sub = textView("Allow or deny root requests. Nothing is granted until you tap Allow.",
                muted, 13, Typeface.NORMAL);
        sub.setPadding(0, (int) (4 * d), 0, gap);
        root.addView(sub);

        LinearLayout statusCard = card(card, pad / 2);
        status = textView("", text, 14, Typeface.NORMAL);
        statusCard.addView(status);
        root.addView(statusCard);

        LinearLayout lastCard = card(card, pad / 2);
        last = textView("", muted, 13, Typeface.NORMAL);
        lastCard.addView(last);
        root.addView(lastCard);

        perm = button("Allow notifications", accent, bg);
        perm.setOnClickListener(v -> askPermission());
        addButton(root, perm, gap);

        Button test = button("Ask for root (test — gets denied)", card, text);
        test.setOnClickListener(v -> requestRoot(this));
        addButton(root, test, gap);

        TextView recentTitle = textView("Recent requests", text, 14, Typeface.BOLD);
        recentTitle.setPadding(0, gap, 0, (int) (6 * d));
        root.addView(recentTitle);

        LinearLayout recentCard = card(card, pad / 2);
        recent = textView("Nothing yet.", muted, 13, Typeface.NORMAL);
        recentCard.addView(recent);
        root.addView(recentCard);

        Button clear = button("Clear list", card, muted);
        clear.setOnClickListener(v -> {
            Prefs.clearRecent(this);
            update();
        });
        addButton(root, clear, gap);

        TextView note = textView("Stage 2: Allow writes one Magisk policy row for that app "
                + "(UID), so its next request succeeds. Revoke it any time in Magisk → Superuser. "
                + "Deny only mutes this app's notifications; Magisk already refuses it.",
                muted, 12, Typeface.NORMAL);
        note.setPadding(0, gap, 0, 0);
        root.addView(note);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(bg);
        sv.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);

        Notify.createChannels(this);
        update();
    }

    @Override
    protected void onResume() {
        super.onResume();
        update();
    }

    private LinearLayout card(int color, int p) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(p, p, p, p);
        l.setBackgroundColor(color);
        return l;
    }

    private TextView textView(String s, int color, int size, int style) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setTypeface(Typeface.DEFAULT, style);
        return t;
    }

    private Button button(String label, int bg, int fg) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setBackgroundTintList(ColorStateList.valueOf(bg));
        return b;
    }

    private void addButton(LinearLayout root, View b, int topGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topGap;
        root.addView(b, lp);
    }

    private boolean notificationsAllowed() {
        return Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void update() {
        boolean ok = notificationsAllowed();
        status.setText(ok ? "Notifications: allowed" : "Notifications: not allowed yet");
        perm.setVisibility(ok ? View.GONE : View.VISIBLE);

        String r = Prefs.recent(this);
        recent.setText(r.isEmpty() ? "Nothing yet." : r);
        last.setText(Prefs.last(this));
    }

    private void askPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed()) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else {
            update();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        update();
    }

    /** Runs `su` as this app: with no policy Magisk denies it and the watcher notifies. */
    static void requestRoot(Context c) {
        final Context app = c.getApplicationContext();
        Prefs.setLast(app, "Asking Magisk for root…");
        new Thread(() -> {
            String result;
            try {
                Process p = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line);
                }
                int code = p.waitFor();
                result = code == 0
                        ? "su worked (unexpected here): " + sb
                        : "su denied, as expected. Watch for the notification.";
                Log.i("suwatch", "test su result: code=" + code + " out=" + sb);
            } catch (Exception e) {
                result = "su failed: " + e;
                Log.w("suwatch", "test su failed", e);
            }
            Prefs.setLast(app, result + " · " + Notify.time());
        }).start();
    }
}
