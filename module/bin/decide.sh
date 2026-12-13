#!/system/bin/sh
# SU Watch stage 2 - decider.
#
# Waits for the app's one-shot decision file and, only when it matches a pending
# request (same uid, same nonce, fresh), writes the Magisk policy row that allows
# that uid. The file is deleted before it is acted on, so a decision is used at
# most once. Any error means "no grant".
#
# The policy row is exactly what the Superuser tab writes for Allow:
#   policies(uid, policy=2, until=0, logging=1, notification=1)
# and it stays visible and revocable in Magisk -> Superuser.

PKG=com.buddyapps.suwatch
LOGF=/data/adb/suwatch.log
STATE=/data/adb/suwatch
DECFILE=/data/user/0/$PKG/files/decision.json
MAXAGE=300

mkdir -p "$STATE/pending" 2>/dev/null
chmod 700 "$STATE" "$STATE/pending" 2>/dev/null

if [ -f "$STATE/decide.pid" ] && kill -0 "$(cat "$STATE/decide.pid")" 2>/dev/null; then
    echo "decide.sh already running (pid $(cat "$STATE/decide.pid"))"
    exit 0
fi
echo $$ > "$STATE/decide.pid"

exec >>"$LOGF" 2>&1
echo "--- $(date) decider start (pid $$)"

while :; do
    if [ -f "$DECFILE" ]; then
        body=$(cat "$DECFILE" 2>/dev/null)
        rm -f "$DECFILE"

        uid=$(printf '%s' "$body" | sed -n 's/.*"uid":\([0-9][0-9]*\).*/\1/p')
        nonce=$(printf '%s' "$body" | sed -n 's/.*"nonce":"\([0-9a-f][0-9a-f]*\)".*/\1/p')
        ts=$(printf '%s' "$body" | sed -n 's/.*"time":\([0-9][0-9]*\).*/\1/p')
        now=$(date +%s)

        case "$uid" in
            ''|*[!0-9]*) echo "$(date) decision ignored: bad uid"; continue ;;
        esac
        if [ "$uid" -lt 10000 ]; then
            echo "$(date) decision ignored: uid $uid is not an app"
            continue
        fi
        if [ ${#nonce} -ne 32 ]; then
            echo "$(date) decision ignored: bad nonce"
            continue
        fi
        case "$nonce" in
            *[!0-9a-f]*) echo "$(date) decision ignored: nonce not hex"; continue ;;
        esac
        # ms -> s by dropping digits: this shell is 32-bit, a 13-digit epoch overflows
        if [ -n "$ts" ]; then
            while [ ${#ts} -gt 10 ]; do
                ts=${ts%?}
            done
        fi
        if [ -n "$ts" ] && [ $((now - ts)) -gt $MAXAGE ]; then
            echo "$(date) decision ignored: too old"
            continue
        fi

        pending="$STATE/pending/$uid"
        if [ ! -f "$pending" ]; then
            echo "$(date) decision ignored: no pending request for uid=$uid"
            continue
        fi
        set -- $(cat "$pending")
        pnonce=$1
        ptime=$2
        if [ "$pnonce" != "$nonce" ]; then
            echo "$(date) decision ignored: nonce mismatch uid=$uid"
            continue
        fi
        if [ $((now - ptime)) -gt $MAXAGE ]; then
            echo "$(date) decision ignored: request expired uid=$uid"
            rm -f "$pending"
            continue
        fi

        echo "$(date) granting uid=$uid"
        magisk --sqlite "INSERT OR REPLACE INTO policies(uid,policy,until,logging,notification) VALUES($uid,2,0,1,1)" >/dev/null 2>&1
        got=$(magisk --sqlite "SELECT policy FROM policies WHERE uid=$uid" 2>&1)
        echo "verify: $got"
        case "$got" in
            *2*) echo "$(date) granted uid=$uid" ;;
            *) echo "$(date) GRANT FAILED uid=$uid" ;;
        esac
        rm -f "$pending"
    fi

    find "$STATE/pending" -type f -mmin +60 -delete 2>/dev/null
    sleep 1
done
