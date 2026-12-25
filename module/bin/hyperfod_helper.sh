#!/system/bin/sh
MODDIR="/data/adb/modules/hyperfod"
[ -d "$MODDIR" ] || MODDIR="/data/adb/modules_update/hyperfod"
CFG_FILE="$MODDIR/config.json"
PROFILES_FILE="$MODDIR/profiles.json"
PROP_FILE="$MODDIR/module.prop"
TOOL_DEX="$MODDIR/bin/hyperfod_tool.dex"
ICONS_DIR="$MODDIR/webroot/icons"
SYSUI_FILES="/data/user_de/0/com.android.systemui/files"
SYSUI_CFG="$SYSUI_FILES/hyperfod_config.json"
SYSUI_REF="/data/user_de/0/com.android.systemui/shared_prefs/quick_open.xml"
UPDATE_URL="https://raw.githubusercontent.com/ngdnguyen-dev/HyperFOD/main/update.json"

sync_file() {
    src="$1"
    [ -f "$src" ] || return 1
    b64=$(base64 "$src" | tr -d '\r\n')
    settings put global hyperfod_config "b64:$b64" 2>/dev/null || true
    mkdir -p "$SYSUI_FILES" 2>/dev/null || true
    cp -f "$src" "$SYSUI_CFG" 2>/dev/null || true
    chown 1000:1000 "$SYSUI_FILES" "$SYSUI_CFG" 2>/dev/null || true
    chmod 0755 "$SYSUI_FILES" 2>/dev/null || true
    chmod 0644 "$SYSUI_CFG" 2>/dev/null || true
    if [ -f "$SYSUI_REF" ]; then
        chcon --reference="$SYSUI_REF" "$SYSUI_CFG" 2>/dev/null || true
    else
        chcon u:object_r:system_app_data_file:s0 "$SYSUI_CFG" 2>/dev/null || true
    fi
    return 0
}

http_fetch() {
    url="$1"
    if [ -f "$TOOL_DEX" ]; then
        out=$(CLASSPATH="$TOOL_DEX" app_process64 / com.ngdnguyen.hyperfod.HyperFodTool fetch "$url" 2>/dev/null)
        if [ -n "$out" ]; then
            printf '%s' "$out"
            return 0
        fi
    fi
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --connect-timeout 10 "$url" 2>/dev/null && return 0
    fi
    return 1
}

http_download() {
    url="$1"
    dest="$2"
    if [ -f "$TOOL_DEX" ]; then
        res=$(CLASSPATH="$TOOL_DEX" app_process64 / com.ngdnguyen.hyperfod.HyperFodTool download "$url" "$dest" 2>/dev/null)
        if [ "$res" = "OK" ] && [ -s "$dest" ]; then
            return 0
        fi
    fi
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --connect-timeout 15 -o "$dest" "$url" 2>/dev/null && [ -s "$dest" ] && return 0
    fi
    return 1
}

read_prop() {
    key="$1"
    grep -E "^${key}=" "$PROP_FILE" 2>/dev/null | head -n 1 | cut -d= -f2- | tr -d '\r\n'
}

case "$1" in
    get_config)
        if [ -f "$CFG_FILE" ]; then cat "$CFG_FILE"
        elif [ -f "$MODDIR/config.default.json" ]; then cat "$MODDIR/config.default.json"
        else echo "{}"; fi
        ;;
    save_config)
        b64_in="$2"
        [ -n "$b64_in" ] || { echo "ERR: empty payload" >&2; exit 1; }
        mkdir -p "$MODDIR"
        printf '%s' "$b64_in" | base64 -d > "${CFG_FILE}.tmp" 2>/dev/null
        if [ $? -ne 0 ] || [ ! -s "${CFG_FILE}.tmp" ]; then
            rm -f "${CFG_FILE}.tmp"; echo "ERR: base64 decode failed" >&2; exit 1
        fi
        mv -f "${CFG_FILE}.tmp" "$CFG_FILE"
        chmod 0644 "$CFG_FILE"
        sync_file "$CFG_FILE"
        echo "OK"
        ;;
    sync_from_file)
        sync_file "${2:-$CFG_FILE}"
        echo "OK"
        ;;
    get_profiles)
        if [ -f "$PROFILES_FILE" ]; then cat "$PROFILES_FILE"; else echo "{}"; fi
        ;;
    save_profiles)
        b64_in="$2"
        [ -n "$b64_in" ] || { echo "ERR: empty payload" >&2; exit 1; }
        printf '%s' "$b64_in" | base64 -d > "${PROFILES_FILE}.tmp" 2>/dev/null
        if [ $? -ne 0 ] || [ ! -s "${PROFILES_FILE}.tmp" ]; then
            rm -f "${PROFILES_FILE}.tmp"; echo "ERR: decode failed" >&2; exit 1
        fi
        mv -f "${PROFILES_FILE}.tmp" "$PROFILES_FILE"
        chmod 0644 "$PROFILES_FILE"
        echo "OK"
        ;;
    reset)
        if [ -f "$MODDIR/config.default.json" ]; then
            cp -f "$MODDIR/config.default.json" "$CFG_FILE"
            sync_file "$CFG_FILE"
            cat "$CFG_FILE"
        else echo "{}"; fi
        ;;
    init_bundle)
        cfg_b64=""
        if [ -f "$CFG_FILE" ]; then cfg_b64=$(base64 "$CFG_FILE" | tr -d '\r\n')
        elif [ -f "$MODDIR/config.default.json" ]; then cfg_b64=$(base64 "$MODDIR/config.default.json" | tr -d '\r\n'); fi
        prof_b64=""
        [ -f "$PROFILES_FILE" ] && prof_b64=$(base64 "$PROFILES_FILE" | tr -d '\r\n')
        apk_size=$(stat -c %s /system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk 2>/dev/null || echo 0)
        mod_apk="$MODDIR/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
        [ -f "$mod_apk" ] || mod_apk="$MODDIR/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
        mod_size=$(stat -c %s "$mod_apk" 2>/dev/null || echo 0)
        mounted=0
        [ "$apk_size" = "$mod_size" ] && [ "$mod_size" != "0" ] && mounted=1
        ver=$(read_prop version)
        vcode=$(read_prop versionCode)
        [ -z "$vcode" ] && vcode=0
        echo "{\"cfgB64\":\"$cfg_b64\",\"profB64\":\"$prof_b64\",\"mounted\":$mounted,\"version\":\"$ver\",\"versionCode\":$vcode}"
        ;;
    list_apps)
        cache_f="$MODDIR/apps_launcher.cache"
        [ "$2" = "all" ] && cache_f="$MODDIR/apps_all.cache"
        if [ "$3" != "refresh" ] && [ -s "$cache_f" ]; then
            cat "$cache_f"
            exit 0
        fi
        if [ -f "$TOOL_DEX" ]; then
            out=$(CLASSPATH="$TOOL_DEX" app_process64 / com.ngdnguyen.hyperfod.HyperFodTool apps "$2" 2>/dev/null)
            if [ -n "$out" ]; then
                printf '%s\n' "$out" > "$cache_f"
                printf '%s\n' "$out"
                exit 0
            fi
        fi
        cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER --brief 2>/dev/null \
            | grep -E '^[[:space:]]+[a-zA-Z0-9_]+(\.[a-zA-Z0-9_]+)+/' \
            | sed 's/^[[:space:]]*//' | sort -u
        ;;
    export_icons)
        mkdir -p "$ICONS_DIR"
        rm -f "$MODDIR/apps_launcher.cache" "$MODDIR/apps_all.cache" 2>/dev/null || true
        if [ -f "$TOOL_DEX" ]; then
            CLASSPATH="$TOOL_DEX" app_process64 / com.ngdnguyen.hyperfod.HyperFodTool icons "$ICONS_DIR" 2>/dev/null
        fi
        echo "OK"
        ;;
    list_shortcuts)
        if [ -f "$TOOL_DEX" ]; then
            CLASSPATH="$TOOL_DEX" app_process64 / com.ngdnguyen.hyperfod.HyperFodTool shortcuts 2>/dev/null
        fi
        ;;
    list_activities)
        pkg="$2"
        [ -z "$pkg" ] && exit 0
        dumpsys package "$pkg" 2>/dev/null | grep -oE "${pkg}/[a-zA-Z0-9_.\$]+" | sort -u | head -n 80
        ;;
    test_shell)
        b64_cmd="$2"
        [ -n "$b64_cmd" ] || exit 1
        cmd=$(printf '%s' "$b64_cmd" | base64 -d 2>/dev/null)
        sh -c "$cmd" 2>&1 | head -n 30
        ;;
    status)
        apk_size=$(stat -c %s /system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk 2>/dev/null || echo 0)
        mod_apk="$MODDIR/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
        [ -f "$mod_apk" ] || mod_apk="$MODDIR/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
        mod_size=$(stat -c %s "$mod_apk" 2>/dev/null || echo 0)
        mounted=0
        [ "$apk_size" = "$mod_size" ] && [ "$mod_size" != "0" ] && mounted=1
        has_setting=$(settings get global hyperfod_config 2>/dev/null | head -c 4)
        synced=0
        [ "$has_setting" = "b64:" ] && synced=1
        sysui_pid=$(pidof com.android.systemui 2>/dev/null || echo "")
        ver=$(read_prop version)
        vcode=$(read_prop versionCode)
        [ -z "$vcode" ] && vcode=0
        dex_st=$(dumpsys package com.android.systemui 2>/dev/null | grep -m1 'status=' | sed 's/.*status=\([^]]*\).*/\1/' | tr -d '\r\n')
        icon_cnt=$(ls -1 "$ICONS_DIR"/*.png 2>/dev/null | wc -l | tr -d ' ')
        echo "{\"mounted\":$mounted,\"apkSize\":$apk_size,\"modSize\":$mod_size,\"synced\":$synced,\"sysuiPid\":\"$sysui_pid\",\"version\":\"$ver\",\"versionCode\":$vcode,\"dexopt\":\"$dex_st\",\"iconCount\":$icon_cnt}"
        ;;
    check_update)
        url=$(read_prop updateJson)
        [ -z "$url" ] && url="$UPDATE_URL"
        local_ver=$(read_prop version)
        local_code=$(read_prop versionCode)
        [ -z "$local_code" ] && local_code=0
        remote_json=$(http_fetch "$url")
        if [ -z "$remote_json" ]; then
            echo "{\"ok\":false,\"error\":\"Không thể kết nối GitHub để kiểm tra cập nhật\",\"localVersion\":\"$local_ver\",\"localCode\":$local_code}"
            exit 0
        fi
        cl_url=$(printf '%s' "$remote_json" | grep -oE '"changelog"[[:space:]]*:[[:space:]]*"[^"]*"' | head -n1 | sed 's/.*"changelog"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/')
        cl_b64=""
        if [ -n "$cl_url" ]; then
            cl_txt=$(http_fetch "$cl_url" 2>/dev/null || true)
            [ -n "$cl_txt" ] && cl_b64=$(printf '%s' "$cl_txt" | base64 | tr -d '\r\n')
        fi
        echo "{\"ok\":true,\"localVersion\":\"$local_ver\",\"localCode\":$local_code,\"remote\":$remote_json,\"changelogB64\":\"$cl_b64\"}"
        ;;
    self_update)
        zip_url="$2"
        [ -n "$zip_url" ] || { echo "ERR: missing zipUrl" >&2; exit 1; }
        case "$zip_url" in
            https://github.com/ngdnguyen-dev/HyperFOD/*|https://raw.githubusercontent.com/ngdnguyen-dev/HyperFOD/*) ;;
            *) echo "ERR: untrusted update URL" >&2; exit 1 ;;
        esac
        tmp_zip="/data/local/tmp/hyperfod_update.zip"
        rm -f "$tmp_zip"
        http_download "$zip_url" "$tmp_zip" || { echo "ERR: tải file cập nhật thất bại" >&2; exit 1; }
        if [ -x /data/adb/ksud ]; then /data/adb/ksud module install "$tmp_zip"; rc=$?
        elif [ -x /data/adb/apd ]; then /data/adb/apd module install "$tmp_zip"; rc=$?
        elif command -v magisk >/dev/null 2>&1; then magisk --install-module "$tmp_zip"; rc=$?
        else echo "ERR: không tìm thấy ksud / apd / magisk" >&2; rm -f "$tmp_zip"; exit 1; fi
        rm -f "$tmp_zip"
        exit $rc
        ;;
    compile_sysui)
        cmd package compile -m speed -f com.android.systemui >/dev/null 2>&1
        echo "OK"
        ;;
    restart_sysui)
        killall com.android.systemui 2>/dev/null || pkill -f com.android.systemui 2>/dev/null || true
        echo "OK"
        ;;
    logs)
        echo "=== HyperFOD Logcat ==="
        logcat -d -t 40 -s HyperFOD:V MiuiGxzwQuickOpenView:I 2>/dev/null | tail -n 30
        if [ -f "$MODDIR/shell.log" ]; then
            echo ""
            echo "=== Root Shell Log ==="
            tail -n 20 "$MODDIR/shell.log"
        fi
        ;;
    *)
        echo "Usage: $0 {get_config|save_config|get_profiles|save_profiles|list_apps|export_icons|list_shortcuts|list_activities|test_shell|status|check_update|self_update|compile_sysui|restart_sysui|logs|reset}"
        exit 1
        ;;
esac
