#!/system/bin/sh
MODDIR=${0%/*}

until [ "$(getprop sys.boot_completed)" = "1" ]; do
    sleep 2
done
sleep 2

if [ ! -f "$MODDIR/config.json" ] && [ -f "$MODDIR/config.default.json" ]; then
    cp -f "$MODDIR/config.default.json" "$MODDIR/config.json"
fi

if [ -f "$MODDIR/config.json" ] && [ -x "$MODDIR/bin/hyperfod_helper.sh" ]; then
    sh "$MODDIR/bin/hyperfod_helper.sh" sync_from_file "$MODDIR/config.json" >/dev/null 2>&1
fi

# Ensure MiuiSystemUI is AOT compiled (avoids slow run-from-apk FOD lag)
if dumpsys package com.android.systemui 2>/dev/null | grep -q "status=run-from-apk"; then
    cmd package compile -m speed com.android.systemui >/dev/null 2>&1 &
fi
