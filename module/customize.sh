#!/system/bin/sh
ui_print "========================================"
ui_print "      HyperFOD v1.2.0 by ngdnguyen"
ui_print "   HyperOS 4 FOD Shortcuts | No LSPosed"
ui_print "========================================"

MOD_PERSIST="/data/adb/modules/hyperfod/config.json"
OLD_PERSIST="/data/adb/modules/hyperopen_ksu/config.json"

# Preserve existing config (also seamlessly migrate from old hyperopen_ksu if present)
if [ -f "$MOD_PERSIST" ]; then
    ui_print "- Keeping existing HyperFOD config.json"
    cp -f "$MOD_PERSIST" "$MODPATH/config.json"
elif [ -f "$OLD_PERSIST" ]; then
    ui_print "- Migrating config from previous module..."
    cp -f "$OLD_PERSIST" "$MODPATH/config.json"
else
    ui_print "- Installing default config.json"
    cp -f "$MODPATH/config.default.json" "$MODPATH/config.json"
fi

# Cleanly mark old hyperopen_ksu module for removal to avoid SystemUI mount conflict
if [ -d "/data/adb/modules/hyperopen_ksu" ]; then
    ui_print "- Marking old hyperopen_ksu module for removal..."
    touch "/data/adb/modules/hyperopen_ksu/remove" 2>/dev/null || true
    touch "/data/adb/modules/hyperopen_ksu/disable" 2>/dev/null || true
    settings delete global hyperopen_ksu_config >/dev/null 2>&1 || true
    rm -f /data/user_de/0/com.android.systemui/files/hyperopen_config.json 2>/dev/null || true
fi

# Set permissions
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/bin/hyperfod_helper.sh" 0 0 0755
set_perm "$MODPATH/bin/hyperfod_tool.dex" 0 0 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
set_perm "$MODPATH/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk" 0 0 0644

# Clear ART dalvik-cache and package cache for MiuiSystemUI
ui_print "- Clearing MiuiSystemUI ART & package cache..."
rm -rf /data/dalvik-cache/arm64/system_ext@priv-app@MiuiSystemUI* 2>/dev/null
rm -rf /data/system/package_cache/* 2>/dev/null

if [ "$(getprop sys.boot_completed)" = "1" ]; then
    sh "$MODPATH/bin/hyperfod_helper.sh" sync_from_file "$MODPATH/config.json" >/dev/null 2>&1 || true
fi

ui_print "- Done! Reboot once, then open WebUI in KernelSU Manager."
