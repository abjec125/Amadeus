#!/system/bin/sh
# Amadeus AntiFreeze
# MIUI/HyperOS freezes background processes via cgroup v2 (cgroup.freeze=1),
# which blocks BluetoothGattServerCallback and WiFi-P2P broadcasts from being
# delivered -> " bluetooth not connectable" / "P2P connect failed" when the
# receiver is started from the QS tile (background cold start).
#
# This daemon keeps the Amadeus share process unfrozen while it is alive.
# It only touches cgroup.freeze/oom_score_adj of that one process; it does NOT
# start any Activity/window, so video/desktop are unaffected.

(
  # wait for boot
  while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
  done
  sleep 5

  PKG="io.github.abjec125.amadeus"

  while true; do
    # find main process pid (pidof may return several; take first)
    PIDS=$(pidof "$PKG" 2>/dev/null)
    if [ -n "$PIDS" ]; then
      for PID in $PIDS; do
        # locate this pid's cgroup dir under /sys/fs/cgroup/apps/uid_*/pid_<pid>
        for DIR in /sys/fs/cgroup/apps/uid_*/pid_$PID; do
          [ -d "$DIR" ] || continue
          if [ -f "$DIR/cgroup.freeze" ]; then
            echo 0 > "$DIR/cgroup.freeze" 2>/dev/null
          fi
        done
        # uid-level freeze as well (belt and suspenders)
        for UDIR in /sys/fs/cgroup/apps/uid_*; do
          if [ -d "$UDIR/pid_$PID" ] && [ -f "$UDIR/cgroup.freeze" ]; then
            echo 0 > "$UDIR/cgroup.freeze" 2>/dev/null
          fi
        done
        # keep high priority so AMS is less eager to freeze again
        echo -900 > "/proc/$PID/oom_score_adj" 2>/dev/null
      done
    fi
    sleep 0.3
  done
) &
