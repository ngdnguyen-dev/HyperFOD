#!/system/bin/sh
MODDIR=${0%/*}
echo "=== HyperFOD by ngdnguyen ==="
if [ -f "$MODDIR/config.json" ]; then
    sh "$MODDIR/bin/hyperfod_helper.sh" sync_from_file "$MODDIR/config.json" >/dev/null 2>&1
    echo "- Config synced to SystemUI."
fi
echo "- Checking for updates..."
sh "$MODDIR/bin/hyperfod_helper.sh" check_update
echo "Open WebUI in KernelSU Manager to customize shortcuts, timing & updates!"
