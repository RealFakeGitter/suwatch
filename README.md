# SU Watch — a root request prompt for Magisk 31.1

Magisk 31.1 removed the interactive Superuser prompt (HSUM), so the first `su` of an
unapproved app is always refused. SU Watch brings back an equivalent flow: a notification
with **Allow** / **Deny**, and Allow makes the app's retry succeed.

Status: working, verified end-to-end on a Pixel 8 Pro (Android 17, Magisk 31.1) —
request → notification → Allow → policy written → app got root → grant revoked again.

## Install

1. Install `suwatch-1.0.apk` (Android 8.0+).
2. In Magisk → Modules → **Install from storage**, pick `suwatch-module-v0.2.zip`.
3. Reboot. (The module does nothing risky at boot; see *Safety*.)

Then open **SU Watch** and tap **Ask for root (test)** to see the flow.

## How it works

| Piece | Where | What it does |
|---|---|---|
| Module `suwatch` | `/data/adb/modules/suwatch` | `service.sh` starts two scripts at boot |
| Watcher | `bin/watch.sh` | follows `logcat -s Magisk`, catches `su: request rejected (<uid>)`, makes a one-shot nonce, stores it in `/data/adb/suwatch/pending/<uid>`, asks the app to notify |
| Decider | `bin/decide.sh` | waits for the app's `decision.json`; if uid + nonce match a fresh pending request, writes the Magisk policy and verifies it |
| App | `com.buddyapps.suwatch` | dark UI, notification with Allow/Deny, keeps a list of recent requests |

Log for both scripts: `/data/adb/suwatch.log`

## Flow

1. App runs `su`. magiskd refuses it and logs `su: request rejected (uid)`.
2. Watcher sees the line (only if **written by uid 0**), creates a 32-hex nonce, keeps it
   for that uid, and broadcasts it to the app.
3. The app posts "Root request: <app>" with **Allow** / **Deny**.
4. **Allow** → app writes `files/decision.json` (`uid`, `nonce`, `time`) in its private
   data dir and shows "Granting root…".
5. Decider validates everything (uid is an app uid, nonce 32 hex, nonce matches the
   pending file, both fresh, decision used once — the file is deleted before use) and runs
   `magisk --sqlite "INSERT OR REPLACE INTO policies(uid,policy,until,logging,notification)
   VALUES(<uid>,2,0,1,1)"`, then reads the row back to confirm.
6. App waits ~4 s (see below) and retries `su`; on success: "Root granted: <app>", and that
   app now has a normal Allow row in Magisk → Superuser.
7. **Deny** only mutes notifications for that app. Magisk was already refusing it; no row
   is written.

## Safety

- No `post-fs-data.sh`, no mounts, no `system/` overlay, no sepolicy, no boot image change.
  Worst case at boot is "no notification".
- A request only counts if magiskd (uid 0) wrote the log line — apps cannot forge one by
  logging with tag `Magisk`.
- Only uids ≥ 10000 (real apps) are considered; root and system uids are ignored.
- The watcher only reads one fixed path in this app's private data dir; no other app can
  write there.
- Anything off — wrong uid, bad/old nonce, missing pending file, stale decision, a parse
  error — means **no grant**. The decider never grants on a guess.
- One decision file = at most one grant (deleted before it is used, nonce single-use).
- Grants are ordinary Magisk policies: visible and revocable in Magisk → Superuser.

## Why Allow takes ~4 seconds

magiskd caches a uid's verdict for 3 s and every incoming request refreshes that cache, so
a retry loop faster than 3 s keeps the denial alive forever. The app therefore waits 4.2 s
before its first retry (then retries every 3.6 s, 6 times).

## Known limits

- This is not a blocking prompt. magiskd has already answered the first `su` with "deny";
  SU Watch can only grant and let the app's own retry succeed. A true prompt needs a
  patched magiskd.
- Apps you denied *in Magisk itself* (policy 1) also log rejections, so they get a
  notification too. Tap **Deny** once to stop hearing about that app.
- Only the uid is granted, exactly like the Magisk prompt: every app sharing that uid
  (same package) gets it.
- If you replace this app with one that is not signed with the same key (i.e. uninstall it
  and install something else with this package name), that app could grant *itself* root
  without a tap. Keep the app installed, or remove the module.

## Turning it off

- Pause: `kill` the two `watch.sh`/`decide.sh` processes, or create
  `/data/adb/modules/suwatch/disable` and reboot.
- Remove: delete the module in Magisk (Modules → SU Watch), reboot. Then uninstall the app.
- Revoke a grant: Magisk → Superuser → the app → remove. (Also works for anything the
  watcher granted.)

## Building the app

No Gradle. `app/build.sh` uses `aapt2`, `javac`, `d8`, `apksigner` from the Android SDK
build-tools:

```sh
ANDROID_JAR=$HOME/android-sdk/android-36/android.jar ./app/build.sh
```

Pass `KEYSTORE=/path/key.jks KEYPASS_FILE=/path/pass` to sign with your own key; without
it the APK gets a throwaway debug key (fine to try, but it cannot update an installed copy
signed with another key).

## Layout

```
app/                       app source + build.sh (plain Java, no Gradle)
module/                    Magisk module source (service.sh, bin/watch.sh, bin/decide.sh)
suwatch-1.0.apk            built, signed app
suwatch-module-v0.2.zip    built module, flashable in the Magisk app
```
