#!/system/bin/sh
ui_print "========================================"
ui_print "   HyperFOD v2.0.0 Universal"
ui_print "   by ngdnguyen | On-Device DEX Patcher"
ui_print "========================================"

MOD_PERSIST="/data/adb/modules/hyperfod/config.json"
MOD_PROFILES="/data/adb/modules/hyperfod/profiles.json"
OLD_PERSIST="/data/adb/modules/hyperopen_ksu/config.json"

# 1. Preserve user config & profiles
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
[ -f "$MOD_PROFILES" ] && cp -f "$MOD_PROFILES" "$MODPATH/profiles.json"

# Remove legacy module if present
if [ -d "/data/adb/modules/hyperopen_ksu" ]; then
    touch "/data/adb/modules/hyperopen_ksu/remove" "/data/adb/modules/hyperopen_ksu/disable" 2>/dev/null || true
    settings delete global hyperopen_ksu_config >/dev/null 2>&1 || true
    rm -f /data/user_de/0/com.android.systemui/files/hyperopen_config.json 2>/dev/null || true
fi

# 2. Locate clean stock MiuiSystemUI.apk on this device
STOCK_APK=""
TARGET_REL=""
# Prefer clean stock backup if we are upgrading over an already-mounted HyperFOD
STOCK_BACKUP="/data/adb/hyperfod_stock_MiuiSystemUI.apk"
STOCK_BUILD="/data/adb/hyperfod_stock_build"
CUR_BUILD="$(getprop ro.build.version.incremental)"

for cand in \
    "system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk" \
    "system/priv-app/MiuiSystemUI/MiuiSystemUI.apk" \
    "product/priv-app/MiuiSystemUI/MiuiSystemUI.apk"; do
    if [ -f "/$cand" ]; then
        TARGET_REL="$cand"
        STOCK_APK="/$cand"
        break
    fi
done

if [ -z "$STOCK_APK" ]; then
    abort "! MiuiSystemUI.apk not found on this device. HyperOS required."
fi

# Detect if currently mounted APK is already patched by HyperFOD (contains classes5.dex with HyperFodManager)
if unzip -l "$STOCK_APK" 2>/dev/null | grep -q "classes5.dex" && [ -f "$STOCK_BACKUP" ] && [ "$(cat "$STOCK_BUILD" 2>/dev/null)" = "$CUR_BUILD" ]; then
    ui_print "- Using clean stock MiuiSystemUI backup for $CUR_BUILD"
    SRC_APK="$STOCK_BACKUP"
else
    # Verify stock isn't already patched by HyperFOD without backup
    if [ -f "$STOCK_BACKUP" ] && [ "$(cat "$STOCK_BUILD" 2>/dev/null)" = "$CUR_BUILD" ]; then
        SRC_APK="$STOCK_BACKUP"
    else
        ui_print "- Backing up clean stock MiuiSystemUI.apk ($CUR_BUILD)..."
        cp -f "$STOCK_APK" "$STOCK_BACKUP"
        printf '%s' "$CUR_BUILD" > "$STOCK_BUILD"
        SRC_APK="$STOCK_BACKUP"
    fi
fi

# 3. Patch MiuiSystemUI.apk directly on-device via dexlib2 UniversalPatcher!
OUT_APK="$MODPATH/system/$TARGET_REL"
mkdir -p "$(dirname "$OUT_APK")"

ui_print "- Target: /$TARGET_REL"
ui_print "- Patching MiuiSystemUI.apk on-device (takes ~10-20s)..."

PATCHER_DEX="$MODPATH/bin/hyperfod_patcher.dex"
ENGINE_DEX="$MODPATH/bin/hyperfod_engine.dex"
chmod 0644 "$PATCHER_DEX" "$ENGINE_DEX"

APP_PROC="/system/bin/app_process64"
[ -x "$APP_PROC" ] || APP_PROC="/system/bin/app_process"

PATCH_LOG="$MODPATH/patch.log"
CLASSPATH="$PATCHER_DEX" "$APP_PROC" / com.ngdnguyen.hyperfod.UniversalPatcher "$SRC_APK" "$OUT_APK" "$ENGINE_DEX" > "$PATCH_LOG" 2>&1
RC=$?
while IFS= read -r line; do
    ui_print "  $line"
done < "$PATCH_LOG"

if [ "$RC" -ne 0 ] || [ ! -s "$OUT_APK" ]; then
    rm -f "$OUT_APK"
    abort "! On-device patching failed (exit $RC). Aborting safely (NO bootloop)."
fi

printf '%s' "$CUR_BUILD" > "$MODPATH/patched_build"

# 4. Permissions
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/bin/hyperfod_helper.sh" 0 0 0755
set_perm "$MODPATH/bin/hyperfod_execd.sh" 0 0 0755
set_perm "$MODPATH/bin/hyperfod_tool.dex" 0 0 0644
set_perm "$MODPATH/bin/hyperfod_patcher.dex" 0 0 0644
set_perm "$MODPATH/bin/hyperfod_engine.dex" 0 0 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
set_perm "$OUT_APK" 0 0 0644

# 5. Clear ART dalvik-cache and package cache for MiuiSystemUI
ui_print "- Clearing MiuiSystemUI ART & package cache..."
rm -rf /data/dalvik-cache/arm64/system_ext@priv-app@MiuiSystemUI* 2>/dev/null
rm -rf /data/dalvik-cache/arm64/system@priv-app@MiuiSystemUI* 2>/dev/null
rm -rf /data/dalvik-cache/arm64/product@priv-app@MiuiSystemUI* 2>/dev/null
rm -rf /data/system/package_cache/* 2>/dev/null

# 6. Pre-extract app icons & sync config if booted
if [ "$(getprop sys.boot_completed)" = "1" ]; then
    sh "$MODPATH/bin/hyperfod_helper.sh" sync_from_file "$MODPATH/config.json" >/dev/null 2>&1 || true
    ui_print "- Extracting real app icons for WebUI..."
    CLASSPATH="$MODPATH/bin/hyperfod_tool.dex" "$APP_PROC" / com.ngdnguyen.hyperfod.HyperFodTool icons "$MODPATH/webroot/icons" >/dev/null 2>&1 || true
fi

ui_print "========================================"
ui_print "- HyperFOD v2.0.0 Universal installed!"
ui_print "- Reboot once to activate."
ui_print "========================================"
