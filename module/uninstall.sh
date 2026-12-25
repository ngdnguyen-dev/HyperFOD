#!/system/bin/sh
settings delete global hyperfod_config >/dev/null 2>&1 || true
rm -f /data/user_de/0/com.android.systemui/files/hyperfod_config.json 2>/dev/null || true
rm -rf /data/user_de/0/com.android.systemui/files/hyperfod_icons 2>/dev/null || true
rm -rf /data/dalvik-cache/arm64/system_ext@priv-app@MiuiSystemUI* 2>/dev/null || true
rm -rf /data/system/package_cache/* 2>/dev/null || true
