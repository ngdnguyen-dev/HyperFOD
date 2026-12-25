#!/system/bin/sh
# HyperFOD zero-CPU Root Shell Executor Daemon (uses inotifyd if available)
MODDIR="/data/adb/modules/hyperfod"
REQ_FILE="/data/user_de/0/com.android.systemui/files/hyperfod_shell_req"
SYSUI_REF="/data/user_de/0/com.android.systemui/shared_prefs/quick_open.xml"
LOG_FILE="$MODDIR/shell.log"
PID_FILE="$MODDIR/execd.pid"

run_pending() {
    [ -s "$REQ_FILE" ] || return 0
    ts=$(head -n 1 "$REQ_FILE" 2>/dev/null)
    cmd=$(tail -n +2 "$REQ_FILE" 2>/dev/null)
    : > "$REQ_FILE"
    [ -n "$cmd" ] || return 0
    {
        echo "[$(date '+%H:%M:%S')] EXEC ($ts): $cmd"
        sh -c "$cmd" 2>&1
        echo "--- exit=$? ---"
    } >> "$LOG_FILE" 2>&1
    # Keep log compact (last 120 lines)
    if [ -f "$LOG_FILE" ]; then
        tail -n 120 "$LOG_FILE" > "${LOG_FILE}.tmp" 2>/dev/null && mv -f "${LOG_FILE}.tmp" "$LOG_FILE"
    fi
}

if [ "$1" != "start" ]; then
    run_pending
    exit 0
fi

# Prepare writable request file owned by SystemUI (uid 1000)
mkdir -p "$(dirname "$REQ_FILE")" 2>/dev/null || true
: > "$REQ_FILE"
chown 1000:1000 "$(dirname "$REQ_FILE")" "$REQ_FILE" 2>/dev/null || true
chmod 0666 "$REQ_FILE" 2>/dev/null || true
if [ -f "$SYSUI_REF" ]; then
    chcon --reference="$SYSUI_REF" "$REQ_FILE" 2>/dev/null || true
else
    chcon u:object_r:system_app_data_file:s0 "$REQ_FILE" 2>/dev/null || true
fi

# Stop any previous instance
if [ -f "$PID_FILE" ]; then
    old_pid=$(cat "$PID_FILE" 2>/dev/null)
    [ -n "$old_pid" ] && kill "$old_pid" 2>/dev/null || true
fi
echo $$ > "$PID_FILE"

if command -v inotifyd >/dev/null 2>&1; then
    exec inotifyd "$MODDIR/bin/hyperfod_execd.sh" "$REQ_FILE:c"
elif toybox inotifyd --help >/dev/null 2>&1; then
    exec toybox inotifyd "$MODDIR/bin/hyperfod_execd.sh" "$REQ_FILE:c"
else
    # Lightweight fallback loop if inotifyd is missing
    while true; do
        [ -s "$REQ_FILE" ] && run_pending
        sleep 1
    done
fi
