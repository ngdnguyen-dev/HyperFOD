package com.ngdnguyen.hyperfod;

import android.content.Context;
import android.graphics.Color;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class HyperFodConfig {
    private static final String TAG = "HyperFOD";
    public static final String SETTINGS_KEY = "hyperfod_config";
    public static final String FALLBACK_FILE = "/data/user_de/0/com.android.systemui/files/hyperfod_config.json";
    public static final String SHELL_REQ_FILE = "/data/user_de/0/com.android.systemui/files/hyperfod_shell_req";

    public static final class ShortcutEntry {
        public String id = "";
        public boolean enabled = true;
        public String type = "builtin"; // builtin | app | activity | uri | shortcut | shell
        public String action = "";      // for builtin
        public String title = "";
        public String subtitle = "";
        public String pkg = "";
        public String activity = "";
        public String uri = "";
        public String shortcutId = "";  // for type == "shortcut"
        public String cmd = "";         // for type == "shell"
        public String iconMode = "auto"; // auto | vector | custom
        public String customIcon = "";
        public int iconColor = 0xFF3B82F6;
    }

    public boolean enabled = true;
    public String layout = "arc";       // arc | ring | honeycomb | grid
    public String iconStyle = "frosted"; // frosted | circle | squircle | raw
    public float iconSizeDp = 56f;
    public float circleRadiusDp = 114f;
    public float outerRadiusDp = 184f;
    public float spreadAngle = 180f;
    public float selectScale = 1.24f;
    public float blurRatio = 1.0f;
    public int haloColor = 0x36FFFFFF;
    public int frostedAlpha = 56;
    public boolean showTitle = true;
    public boolean showSubtitle = true;

    // Timing, motion & haptic feel
    public int holdDelayMs = 300;
    public int loadingDurationMs = 350;
    public boolean sameDelayInApp = true;
    public int expandDurationMs = 150;
    public boolean springOvershoot = true;
    public float springTension = 1.35f;
    public float fastSlideDp = 54f;
    public String hapticMode = "medium"; // off | light | medium | strong

    public final List<ShortcutEntry> items = new ArrayList<>();

    private static String sLastRaw = null;
    private static HyperFodConfig sCached = null;

    public static synchronized HyperFodConfig load(Context ctx) {
        try {
            String raw = null;
            if (ctx != null && ctx.getContentResolver() != null) {
                raw = Settings.Global.getString(ctx.getContentResolver(), SETTINGS_KEY);
            }
            if (TextUtils.isEmpty(raw)) {
                raw = readFileSafe(FALLBACK_FILE);
            }
            if (TextUtils.isEmpty(raw)) {
                sLastRaw = null;
                sCached = null;
                return null;
            }
            if (raw.equals(sLastRaw) && sCached != null) {
                return sCached;
            }
            String jsonStr = raw.trim();
            if (jsonStr.startsWith("b64:")) {
                byte[] decoded = Base64.decode(jsonStr.substring(4), Base64.DEFAULT);
                jsonStr = new String(decoded, StandardCharsets.UTF_8);
            }
            HyperFodConfig cfg = parseJson(jsonStr);
            sLastRaw = raw;
            sCached = cfg;
            if (ctx != null && cfg.enabled) {
                IconRenderer.prewarmAsync(ctx.getApplicationContext(), cfg);
            }
            return cfg;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to load config", t);
            return sCached;
        }
    }

    private static String readFileSafe(String path) {
        File f = new File(path);
        if (!f.exists() || !f.canRead()) return null;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString().trim();
        } catch (Throwable t) {
            return null;
        }
    }

    private static HyperFodConfig parseJson(String jsonStr) throws Exception {
        JSONObject o = new JSONObject(jsonStr);
        HyperFodConfig c = new HyperFodConfig();
        c.enabled = o.optBoolean("enabled", true);
        c.layout = o.optString("layout", "arc");
        c.iconStyle = o.optString("iconStyle", "frosted");
        c.iconSizeDp = clamp((float) o.optDouble("iconSizeDp", 56.0), 34f, 84f);
        c.circleRadiusDp = clamp((float) o.optDouble("circleRadiusDp", 114.0), 68f, 210f);
        c.outerRadiusDp = clamp((float) o.optDouble("outerRadiusDp", 184.0), 115f, 280f);
        c.spreadAngle = clamp((float) o.optDouble("spreadAngle", 180.0), 80f, 340f);
        c.selectScale = clamp((float) o.optDouble("selectScale", 1.24), 1.05f, 1.55f);
        c.blurRatio = clamp((float) o.optDouble("blurRatio", 1.0), 0.0f, 1.0f);
        c.frostedAlpha = (int) clamp((float) o.optInt("frostedAlpha", 56), 0f, 200f);
        c.showTitle = o.optBoolean("showTitle", true);
        c.showSubtitle = o.optBoolean("showSubtitle", true);

        c.holdDelayMs = (int) clamp((float) o.optInt("holdDelayMs", 300), 50f, 1500f);
        c.loadingDurationMs = (int) clamp((float) o.optInt("loadingDurationMs", 350), 0f, 1200f);
        c.sameDelayInApp = o.optBoolean("sameDelayInApp", true);
        c.expandDurationMs = (int) clamp((float) o.optInt("expandDurationMs", 150), 50f, 350f);
        c.springOvershoot = o.optBoolean("springOvershoot", true);
        c.springTension = clamp((float) o.optDouble("springTension", 1.35), 0.4f, 2.8f);
        c.fastSlideDp = clamp((float) o.optDouble("fastSlideDp", 54.0), 22f, 150f);
        c.hapticMode = o.optString("hapticMode", "medium");

        int haloAlpha = (int) clamp((float) o.optInt("haloAlpha", 54), 0f, 220f);
        int baseHalo = parseColorSafe(o.optString("haloColor", "#FFFFFF"), 0xFFFFFF);
        c.haloColor = (haloAlpha << 24) | (baseHalo & 0x00FFFFFF);

        JSONArray arr = o.optJSONArray("items");
        if (arr != null) {
            int max = Math.min(arr.length(), 12);
            for (int i = 0; i < max; i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null) continue;
                ShortcutEntry e = new ShortcutEntry();
                e.id = it.optString("id", String.valueOf(i + 1));
                e.enabled = it.optBoolean("enabled", true);
                e.type = it.optString("type", "app");
                e.action = it.optString("action", "");
                e.title = it.optString("title", "");
                e.subtitle = it.optString("subtitle", "");
                e.pkg = it.optString("pkg", "");
                e.activity = it.optString("activity", "");
                e.uri = it.optString("uri", "");
                e.shortcutId = it.optString("shortcutId", "");
                e.cmd = it.optString("cmd", "");
                e.iconMode = it.optString("iconMode", "auto");
                e.customIcon = it.optString("customIcon", "");
                e.iconColor = parseColorSafe(it.optString("iconColor", "#3B82F6"), 0xFF3B82F6);
                c.items.add(e);
            }
        }
        return c;
    }

    public static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public static int parseColorSafe(String s, int fallback) {
        if (TextUtils.isEmpty(s)) return fallback;
        try {
            return Color.parseColor(s.trim());
        } catch (Throwable t) {
            return fallback;
        }
    }
}
