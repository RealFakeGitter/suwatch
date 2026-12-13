#!/system/bin/sh
# SU Watch: start the watcher (sees rejected su requests) and the decider
# (applies an approved grant). Both run in their own session.
# No post-fs-data, no mounts, no sepolicy changes: nothing here can affect boot.
MODDIR=${0%/*}

[ -e "$MODDIR/disable" ] && exit 0
chmod 755 "$MODDIR/bin/watch.sh" "$MODDIR/bin/decide.sh" 2>/dev/null

setsid "$MODDIR/bin/watch.sh" </dev/null >/dev/null 2>&1 &
setsid "$MODDIR/bin/decide.sh" </dev/null >/dev/null 2>&1 &
