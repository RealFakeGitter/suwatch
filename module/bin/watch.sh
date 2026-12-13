#!/system/bin/sh
# SU Watch stage 2 - watcher.
#
# Reads magiskd's own log line for a rejected su request, keeps the request in
# /data/adb/suwatch/pending/<uid> with a random nonce, and asks the app to show
# a notification with Allow / Deny. It never grants anything itself; the actual
# grant happens in bin/decide.sh, only after the app writes a matching decision.
#
# Safety rules:
#  - only lines written by uid 0 (magiskd) are considered, so an app cannot
#    forge a request by logging with tag "Magisk";
#  - only app uids (>= 10000) count;
#  - every failure just skips the line.

PKG=com.buddyapps.suwatch
LOGF=/data/adb/suwatch.log
STATE=/data/adb/suwatch

mkdir -p "$STATE/pending" 2>/dev/null
chmod 700 "$STATE" "$STATE/pending" 2>/dev/null

if [ -f "$STATE/watch.pid" ] && kill -0 "$(cat "$STATE/watch.pid")" 2>/dev/null; then
    echo "watch.sh already running (pid $(cat "$STATE/watch.pid"))"
    exit 0
fi
echo $$ > "$STATE/watch.pid"

exec >>"$LOGF" 2>&1
echo "--- $(date) watcher start (pid $$)"

resolve_pkg() {
    pm list packages -U 2>/dev/null | awk -v u="$1" '
        { p = $1; sub(/^package:/, "", p)
          n = split($2, a, ","); sub(/^uid:/, "", a[1])
          for (i = 1; i <= n; i++) if (a[i] == u) { print p; exit } }'
}

while :; do
    logcat -v uid -s Magisk -T 1 2>/dev/null | while IFS= read -r line; do
        case "$line" in
            *"su: request rejected ("*) ;;
            *) continue ;;
        esac

        # field 3 of "-v uid" output is the writer: must be root (magiskd)
        set -- $line
        case "$3" in
            root|0) ;;
            *) continue ;;
        esac

        uid=$(printf '%s\n' "$line" | sed -n 's/.*request rejected (\([0-9][0-9]*\)).*/\1/p')
        [ -n "$uid" ] || continue
        [ "$uid" -ge 10000 ] 2>/dev/null || continue

        now=$(date +%s)
        pending="$STATE/pending/$uid"

        # Keep the nonce of a request that is still fresh: the app's own retries
        # after Allow also land here and must not invalidate the decision.
        nonce=
        ptime=$now
        if [ -f "$pending" ]; then
            read -r pnonce poldtime < "$pending"
            if [ ${#pnonce} -eq 32 ] && [ $((now - poldtime)) -le 300 ] 2>/dev/null; then
                nonce=$pnonce
                ptime=$poldtime
            fi
        fi
        if [ -z "$nonce" ]; then
            nonce=$(head -c 16 /dev/urandom 2>/dev/null | od -An -tx1 2>/dev/null | tr -d ' \n')
        fi
        [ ${#nonce} -eq 32 ] || continue

        printf '%s %s\n' "$nonce" "$ptime" > "$pending"
        printf '%s %s\n' "$nonce" "$(date +%s)" > "$STATE/pending/$uid"
        pkg=$(resolve_pkg "$uid")
        echo "$(date) rejected uid=$uid pkg=${pkg:-?}"

        am broadcast --include-stopped-packages \
            -a com.buddyapps.suwatch.REQUEST \
            -n "$PKG/.RequestReceiver" \
            --ei uid "$uid" --es pkg "${pkg:-}" --es nonce "$nonce" >/dev/null 2>&1
    done

    # logcat died (logd restart, etc.): wait and start again
    sleep 2
done
