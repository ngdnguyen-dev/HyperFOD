package com.ngdnguyen.hyperfod;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.ImageView;

import com.miui.keyguard.biometrics.fod.MiuiGxzwQuickOpenUtil;
import com.miui.keyguard.biometrics.fod.MiuiGxzwQuickOpenView;
import com.miui.keyguard.biometrics.fod.MiuiGxzwUtils;
import com.miui.keyguard.biometrics.fod.item.IQuickOpenItem;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public final class HyperFodManager {
    private static final String TAG = "HyperFOD";
    private static volatile boolean sTorchOn = false;
    private static volatile boolean sTorchCallbackRegistered = false;
    private static volatile String sTorchCameraId = null;

    public static float getBlurRatio(MiuiGxzwQuickOpenView view) {
        try {
            if (view == null) return 1.0f;
            HyperFodConfig cfg = HyperFodConfig.load(view.getContext());
            if (cfg != null && cfg.enabled) {
                return cfg.blurRatio;
            }
        } catch (Throwable t) {
            Log.e(TAG, "getBlurRatio error", t);
        }
        return 1.0f;
    }

    public static long getTriggerDelayMs(Context ctx, long stockDelayMs) {
        try {
            HyperFodConfig cfg = HyperFodConfig.load(ctx);
            if (cfg != null && cfg.enabled) {
                if (cfg.sameDelayInApp || stockDelayMs <= 600L) {
                    return Math.max(50L, (long) cfg.holdDelayMs);
                }
                // Keep proportional ratio when unlocking into an app if sameDelayInApp is off
                return Math.max(50L, (long) cfg.holdDelayMs * 2L);
            }
        } catch (Throwable t) {
            Log.e(TAG, "getTriggerDelayMs error", t);
        }
        return stockDelayMs;
    }

    public static long getLoadingDurationMs(MiuiGxzwQuickOpenView view) {
        try {
            if (view == null) return 600L;
            HyperFodConfig cfg = HyperFodConfig.load(view.getContext());
            if (cfg != null && cfg.enabled) {
                return Math.max(0L, (long) cfg.loadingDurationMs);
            }
        } catch (Throwable t) {
            Log.e(TAG, "getLoadingDurationMs error", t);
        }
        return 600L;
    }

    public static void applyMetrics(MiuiGxzwQuickOpenView view) {
        try {
            if (view == null) return;
            Context ctx = view.getContext();
            HyperFodConfig cfg = HyperFodConfig.load(ctx);
            if (cfg == null || !cfg.enabled) return;

            float density = ctx.getResources().getDisplayMetrics().density;
            float itemRadius = (cfg.iconSizeDp * 0.5f) * density;
            float circleRadius = cfg.circleRadiusDp * density;
            view.mItemRadius = itemRadius;
            view.mItemScaleRadius = itemRadius * cfg.selectScale;
            view.mSelectBackgroundRadius = itemRadius * (cfg.selectScale + 0.14f);
            view.mCicleRadius = circleRadius;
            if (view.mPaint != null) {
                view.mPaint.setColor(cfg.haloColor);
            }
            MiuiGxzwUtils.caculateGxzwIconSize(ctx);
            float cx = MiuiGxzwUtils.GXZW_ICON_X + MiuiGxzwUtils.GXZW_ICON_WIDTH * 0.5f;
            float cy = MiuiGxzwUtils.GXZW_ICON_Y + MiuiGxzwUtils.GXZW_ICON_HEIGHT * 0.5f;
            view.mFingerRect = new RectF(cx - itemRadius, cy - itemRadius, cx + itemRadius, cy + itemRadius);
        } catch (Throwable t) {
            Log.e(TAG, "applyMetrics error", t);
        }
    }

    public static List<IQuickOpenItem> buildItems(
            MiuiGxzwQuickOpenView view,
            Context ctx,
            float stockItemRadius,
            float stockCircleRadius,
            boolean rtl) {
        try {
            if (ctx == null || view == null) return null;
            HyperFodConfig cfg = HyperFodConfig.load(ctx);
            if (cfg == null || !cfg.enabled) return null;

            ensureTorchCallback(ctx);
            applyMetrics(view);

            List<HyperFodConfig.ShortcutEntry> active = new ArrayList<>();
            for (HyperFodConfig.ShortcutEntry e : cfg.items) {
                if (e != null && e.enabled) {
                    active.add(e);
                }
            }
            if (active.isEmpty()) return null;

            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            float density = dm.density;
            int screenW = MiuiGxzwUtils.SCREEN_WIDTH_PX > 0 ? MiuiGxzwUtils.SCREEN_WIDTH_PX : dm.widthPixels;
            int screenH = MiuiGxzwUtils.SCREEN_HEIGHT_PX > 0 ? MiuiGxzwUtils.SCREEN_HEIGHT_PX : dm.heightPixels;

            MiuiGxzwUtils.caculateGxzwIconSize(ctx);
            float cx = MiuiGxzwUtils.GXZW_ICON_X + MiuiGxzwUtils.GXZW_ICON_WIDTH * 0.5f;
            float cy = MiuiGxzwUtils.GXZW_ICON_Y + MiuiGxzwUtils.GXZW_ICON_HEIGHT * 0.5f;

            float itemR = view.mItemRadius > 10f ? view.mItemRadius : (cfg.iconSizeDp * 0.5f * density);
            float r1 = view.mCicleRadius > 30f ? view.mCicleRadius : (cfg.circleRadiusDp * density);
            float r2 = Math.max(r1 + itemR * 2.15f, cfg.outerRadiusDp * density);

            String layout = cfg.layout != null ? cfg.layout : "arc";
            int n = active.size();
            List<IQuickOpenItem> result = new ArrayList<>(n);

            float minY = cy - r1 - itemR;
            Region screenClip = new Region(0, 0, screenW, screenH);
            float innerDead = Math.max(itemR * 0.85f, 36f * density);
            float outerLimit = Math.max(screenW, screenH);

            if ("honeycomb".equals(layout) && n > 3) {
                // Split into inner row and staggered outer row
                int innerCount = n <= 5 ? 2 : (n <= 7 ? 3 : (n <= 9 ? 4 : 5));
                int outerCount = n - innerCount;
                float midR = (r1 + r2) * 0.5f;

                float innerSpread = Math.min(cfg.spreadAngle, Math.max(84f, (innerCount - 1) * 48f));
                float outerSpread = Math.min(Math.max(cfg.spreadAngle, 160f), Math.max(110f, (outerCount - 1) * 38f));

                minY = Math.min(minY, addArcRow(ctx, cfg, active.subList(0, innerCount), result,
                        cx, cy, r1, innerDead, midR, innerSpread, itemR, screenW, screenH, screenClip, rtl, density));
                minY = Math.min(minY, addArcRow(ctx, cfg, active.subList(innerCount, n), result,
                        cx, cy, r2, midR, outerLimit, outerSpread, itemR, screenW, screenH, screenClip, rtl, density));
            } else if ("ring".equals(layout) && n >= 3) {
                // Wide concentric ring around fingerprint (avoiding very bottom edge)
                float maxSafeBottom = screenH - itemR - 14f * density;
                float ringSpread = Math.min(320f, Math.max(cfg.spreadAngle, n >= 6 ? 255f : 220f));
                // Check if bottom icons would clip; if so, tighten spread toward upper side
                float halfSpreadRad = (float) Math.toRadians(ringSpread * 0.5f);
                float lowestY = cy + (float) Math.sin(halfSpreadRad - Math.PI * 0.5) * r1;
                if (lowestY > maxSafeBottom) {
                    float avail = Math.max(0f, maxSafeBottom - cy);
                    float maxSin = Math.min(1f, avail / Math.max(1f, r1));
                    float maxAngle = (float) Math.toDegrees(Math.asin(maxSin)) * 2f + 180f;
                    ringSpread = Math.min(ringSpread, Math.max(160f, maxAngle));
                }
                minY = Math.min(minY, addArcRow(ctx, cfg, active, result,
                        cx, cy, r1, innerDead, outerLimit, ringSpread, itemR, screenW, screenH, screenClip, rtl, density));
            } else if ("grid".equals(layout)) {
                int cols = n <= 4 ? n : (n <= 6 ? 3 : 4);
                int rows = (n + cols - 1) / cols;
                float gapX = itemR * 2.45f;
                float gapY = itemR * 2.45f;
                float bottomRowY = cy - Math.max(r1, itemR * 2.4f);

                for (int idx = 0; idx < n; idx++) {
                    int row = idx / cols; // 0 = bottom row closest to finger, rows-1 = top row
                    int col = idx % cols;
                    int itemsInThisRow = (row == rows - 1) ? (n - row * cols) : cols;
                    float rowWidth = (itemsInThisRow - 1) * gapX;
                    float x = cx - rowWidth * 0.5f + col * gapX;
                    float y = bottomRowY - row * gapY;

                    float margin = itemR + 10f * density;
                    x = HyperFodConfig.clamp(x, margin, screenW - margin);
                    y = HyperFodConfig.clamp(y, margin, screenH - margin);
                    minY = Math.min(minY, y - itemR);

                    RectF rect = new RectF(x - itemR, y - itemR, x + itemR, y + itemR);
                    float hitHalfX = gapX * 0.5f;
                    float hitHalfY = gapY * 0.5f;
                    Region hit = new Region(
                            (int) (x - hitHalfX), (int) (y - hitHalfY),
                            (int) (x + hitHalfX), (int) (y + hitHalfY));
                    hit.op(screenClip, Region.Op.INTERSECT);

                    HyperFodConfig.ShortcutEntry e = active.get(rtl ? (n - 1 - idx) : idx);
                    result.add(createItem(ctx, cfg, e, rect, hit, itemR));
                }
            } else {
                // Classic Arc (default)
                float autoSpread = n <= 1 ? 60f : Math.min(cfg.spreadAngle, Math.max(96f, (n - 1) * (n <= 4 ? 52f : 42f)));
                minY = Math.min(minY, addArcRow(ctx, cfg, active, result,
                        cx, cy, r1, innerDead, outerLimit, autoSpread, itemR, screenW, screenH, screenClip, rtl, density));
            }

            // Ensure floating title sits cleanly above the highest icon!
            int desiredTitleMargin = (int) ((cy - minY) + 22f * density);
            if (desiredTitleMargin > view.mTitleMargin) {
                view.mTitleMargin = desiredTitleMargin;
            }
            return result;
        } catch (Throwable t) {
            Log.e(TAG, "buildItems error - falling back to stock", t);
            return null;
        }
    }

    private static float addArcRow(
            Context ctx,
            HyperFodConfig cfg,
            List<HyperFodConfig.ShortcutEntry> list,
            List<IQuickOpenItem> out,
            float cx, float cy,
            float radius,
            float hitInnerR, float hitOuterR,
            float spreadDeg,
            float itemR,
            int screenW, int screenH,
            Region screenClip,
            boolean rtl,
            float density) {
        int count = list.size();
        float minY = cy - radius - itemR;
        if (count == 0) return minY;

        float stepDeg = count == 1 ? 60f : (spreadDeg / (count - 1));
        float startCenterDeg = -90f - (spreadDeg * 0.5f);
        if (count == 1) {
            startCenterDeg = -90f;
        }
        float sectorSpan = count == 1 ? 90f : Math.min(stepDeg, 72f);

        RectF outerOval = new RectF(cx - hitOuterR, cy - hitOuterR, cx + hitOuterR, cy + hitOuterR);
        RectF innerOval = new RectF(cx - hitInnerR, cy - hitInnerR, cx + hitInnerR, cy + hitInnerR);
        float margin = itemR + 8f * density;

        for (int i = 0; i < count; i++) {
            float angleDeg = count == 1 ? -90f : (startCenterDeg + i * stepDeg);
            double rad = Math.toRadians(angleDeg);
            float ix = cx + (float) (Math.cos(rad) * radius);
            float iy = cy + (float) (Math.sin(rad) * radius);
            ix = HyperFodConfig.clamp(ix, margin, screenW - margin);
            iy = HyperFodConfig.clamp(iy, margin, screenH - margin);
            minY = Math.min(minY, iy - itemR);

            RectF rect = new RectF(ix - itemR, iy - itemR, ix + itemR, iy + itemR);

            // Annular pie-sector hit region
            float segStart = angleDeg - sectorSpan * 0.5f;
            Path pOuter = new Path();
            pOuter.moveTo(cx, cy);
            pOuter.arcTo(outerOval, segStart, sectorSpan, false);
            pOuter.close();

            Path pInner = new Path();
            pInner.moveTo(cx, cy);
            pInner.arcTo(innerOval, segStart - 1f, sectorSpan + 2f, false);
            pInner.close();

            pOuter.op(pInner, Path.Op.DIFFERENCE);
            Region hit = new Region();
            hit.setPath(pOuter, screenClip);

            // Also union direct icon touch box so touching directly on the icon always hits
            Region iconBox = new Region(
                    (int) (rect.left - 8 * density), (int) (rect.top - 8 * density),
                    (int) (rect.right + 8 * density), (int) (rect.bottom + 8 * density));
            hit.op(iconBox, Region.Op.UNION);

            HyperFodConfig.ShortcutEntry e = list.get(rtl ? (count - 1 - i) : i);
            out.add(createItem(ctx, cfg, e, rect, hit, itemR));
        }
        return minY;
    }

    private static CustomQuickOpenItem createItem(
            Context ctx,
            HyperFodConfig cfg,
            HyperFodConfig.ShortcutEntry e,
            RectF rect,
            Region hit,
            float itemR) {
        int sizePx = Math.max(48, (int) (itemR * 2f));
        Bitmap bmp = IconRenderer.renderIcon(ctx, e, cfg, sizePx, sTorchOn);
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);

        String title = cfg.showTitle ? resolveTitle(ctx, e) : "";
        String sub = cfg.showSubtitle ? resolveSubtitle(e) : "";
        Intent intent = buildIntent(ctx, e);
        return new CustomQuickOpenItem(rect, hit, ctx, e, iv, intent, title, sub);
    }

    private static String resolveTitle(Context ctx, HyperFodConfig.ShortcutEntry e) {
        if (!TextUtils.isEmpty(e.title)) return e.title;
        if ("builtin".equals(e.type)) {
            switch (e.action) {
                case "flashlight": return sTorchOn ? "Tắt đèn pin" : "Bật đèn pin";
                case "xiaomi_qr": return "Quét mã QR";
                case "search": return "Tìm kiếm";
                case "calendar": return "Thêm sự kiện";
                case "camera": return "Máy ảnh";
                case "video": return "Quay video";
                case "screenshot": return "Chụp màn hình";
                case "calculator": return "Máy tính";
                case "notes": return "Ghi chú";
                case "clock": return "Đồng hồ";
                case "settings": return "Cài đặt";
                case "wifi_settings": return "Wi-Fi";
                case "ringer_toggle": return "Chế độ chuông";
                case "media_play_pause": return "Phát / Tạm dừng";
                case "media_next": return "Bài tiếp theo";
            }
        }
        if (!TextUtils.isEmpty(e.pkg)) {
            try {
                PackageManager pm = ctx.getPackageManager();
                CharSequence lbl = pm.getApplicationLabel(pm.getApplicationInfo(e.pkg, 0));
                if (lbl != null) return lbl.toString();
            } catch (Throwable ignored) {}
            return e.pkg;
        }
        return "Lối tắt";
    }

    private static String resolveSubtitle(HyperFodConfig.ShortcutEntry e) {
        if ("flashlight".equals(e.action) && TextUtils.isEmpty(e.subtitle)) {
            return sTorchOn ? "Đang bật" : "Đang tắt";
        }
        return e.subtitle != null ? e.subtitle : "";
    }

    public static boolean handleTouchUp(MiuiGxzwQuickOpenView view, IQuickOpenItem item) {
        if (!(item instanceof CustomQuickOpenItem)) {
            return false;
        }
        try {
            Context ctx = view.getContext();
            CustomQuickOpenItem custom = (CustomQuickOpenItem) item;
            HyperFodConfig.ShortcutEntry e = custom.entry;
            Log.i(TAG, "Launch shortcut: id=" + e.id + " type=" + e.type + " action=" + e.action + " pkg=" + e.pkg);

            MiuiGxzwQuickOpenUtil.disableShowQuickOpenTeach(ctx);

            // Handle direct non-Activity built-in actions
            if ("builtin".equals(e.type)) {
                if ("flashlight".equals(e.action)) {
                    toggleFlashlight(ctx);
                    return true;
                } else if ("ringer_toggle".equals(e.action)) {
                    cycleRingerMode(ctx);
                    return true;
                } else if ("media_play_pause".equals(e.action)) {
                    dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                    return true;
                } else if ("media_next".equals(e.action)) {
                    dispatchMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
                    return true;
                } else if ("screenshot".equals(e.action)) {
                    triggerScreenshotDelayed(ctx);
                    return true;
                }
            }

            Intent intent = buildIntent(ctx, e);
            if (intent == null) {
                Log.w(TAG, "No intent built for shortcut " + e.id);
                return true;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            // Pass fingerprint AppLock auth so App-Locked apps open seamlessly
            String targetPkg = intent.getPackage();
            if (TextUtils.isEmpty(targetPkg) && intent.getComponent() != null) {
                targetPkg = intent.getComponent().getPackageName();
            }
            if (view.mFingerID != 0 && !TextUtils.isEmpty(targetPkg)) {
                intent.putExtra("fod_quick_open", true);
                putFodAuthFingerprint(ctx, view.mFingerID);
            }

            view.startActivitySafely(intent);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "handleTouchUp error", t);
            return true;
        }
    }

    private static Intent buildIntent(Context ctx, HyperFodConfig.ShortcutEntry e) {
        PackageManager pm = ctx.getPackageManager();
        if ("builtin".equals(e.type)) {
            switch (e.action) {
                case "xiaomi_qr": {
                    Intent i = new Intent();
                    i.setComponent(new ComponentName("com.xiaomi.scanner", "com.xiaomi.scanner.app.ScanActivity"));
                    i.putExtra("from", "fingerprint");
                    return i;
                }
                case "search": {
                    Intent i = new Intent("android.search.action.GLOBAL_SEARCH");
                    if (isInstalled(pm, "com.google.android.googlequicksearchbox")) {
                        i.setPackage("com.google.android.googlequicksearchbox");
                    } else {
                        i = new Intent(Intent.ACTION_WEB_SEARCH);
                    }
                    i.putExtra("from", "fingerprint");
                    return i;
                }
                case "calendar": {
                    String calPkg = isInstalled(pm, "com.xiaomi.calendar") ? "com.xiaomi.calendar" : "com.android.calendar";
                    Intent i = new Intent();
                    i.setComponent(new ComponentName(calPkg, "com.android.calendar.event.EditEventActivity"));
                    i.putExtra("from", "fingerprint");
                    return i;
                }
                case "camera": {
                    Intent i = pm.getLaunchIntentForPackage("com.android.camera");
                    return i != null ? i : new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
                }
                case "video": {
                    return new Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA);
                }
                case "calculator": {
                    return launchOrFallback(pm, "com.miui.calculator", "com.google.android.calculator");
                }
                case "notes": {
                    return launchOrFallback(pm, "com.miui.notes", "com.google.android.keep");
                }
                case "clock": {
                    return launchOrFallback(pm, "com.android.deskclock", "com.google.android.deskclock");
                }
                case "settings": {
                    return new Intent(Settings.ACTION_SETTINGS);
                }
                case "wifi_settings": {
                    return new Intent(Settings.ACTION_WIFI_SETTINGS);
                }
                default:
                    return new Intent();
            }
        }

        if ("uri".equals(e.type) && !TextUtils.isEmpty(e.uri)) {
            try {
                Intent i;
                if (e.uri.startsWith("intent:")) {
                    i = Intent.parseUri(e.uri, Intent.URI_INTENT_SCHEME);
                } else {
                    i = new Intent(Intent.ACTION_VIEW, Uri.parse(e.uri));
                }
                if (!TextUtils.isEmpty(e.pkg)) {
                    if (!TextUtils.isEmpty(e.activity)) {
                        String act = e.activity.startsWith(".") ? (e.pkg + e.activity) : e.activity;
                        i.setComponent(new ComponentName(e.pkg, act));
                    } else {
                        i.setPackage(e.pkg);
                    }
                }
                return i;
            } catch (Throwable t) {
                Log.e(TAG, "Invalid URI: " + e.uri, t);
            }
        }

        if ("activity".equals(e.type) && !TextUtils.isEmpty(e.pkg) && !TextUtils.isEmpty(e.activity)) {
            String act = e.activity.startsWith(".") ? (e.pkg + e.activity) : e.activity;
            Intent i = !TextUtils.isEmpty(e.uri)
                    ? new Intent(Intent.ACTION_VIEW, Uri.parse(e.uri))
                    : new Intent(Intent.ACTION_MAIN);
            if (TextUtils.isEmpty(e.uri)) {
                i.addCategory(Intent.CATEGORY_LAUNCHER);
            }
            i.setComponent(new ComponentName(e.pkg, act));
            return i;
        }

        if (!TextUtils.isEmpty(e.pkg)) {
            Intent launch = pm.getLaunchIntentForPackage(e.pkg);
            if (launch != null) {
                if (!TextUtils.isEmpty(e.uri)) {
                    launch.setAction(Intent.ACTION_VIEW);
                    launch.setData(Uri.parse(e.uri));
                }
                return launch;
            }
        }
        return null;
    }

    private static Intent launchOrFallback(PackageManager pm, String pkg1, String pkg2) {
        Intent i = pm.getLaunchIntentForPackage(pkg1);
        if (i != null) return i;
        return pm.getLaunchIntentForPackage(pkg2);
    }

    private static boolean isInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void ensureTorchCallback(Context ctx) {
        if (sTorchCallbackRegistered) return;
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    sTorchCameraId = id;
                    break;
                }
            }
            cm.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String cameraId, boolean enabled) {
                    if (sTorchCameraId == null || sTorchCameraId.equals(cameraId)) {
                        sTorchOn = enabled;
                    }
                }
            }, new Handler(Looper.getMainLooper()));
            sTorchCallbackRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "TorchCallback registration failed", t);
        }
    }

    private static void toggleFlashlight(Context ctx) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            if (sTorchCameraId == null) {
                for (String id : cm.getCameraIdList()) {
                    Boolean hasFlash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (Boolean.TRUE.equals(hasFlash)) {
                        sTorchCameraId = id;
                        break;
                    }
                }
            }
            if (sTorchCameraId != null) {
                boolean next = !sTorchOn;
                cm.setTorchMode(sTorchCameraId, next);
                sTorchOn = next;
            }
        } catch (Throwable t) {
            Log.e(TAG, "toggleFlashlight error", t);
        }
    }

    private static void cycleRingerMode(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int cur = am.getRingerMode();
            int next = (cur == AudioManager.RINGER_MODE_NORMAL)
                    ? AudioManager.RINGER_MODE_VIBRATE
                    : (cur == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL);
            am.setRingerMode(next);
        } catch (Throwable t) {
            Log.e(TAG, "cycleRingerMode error", t);
        }
    }

    private static void dispatchMediaKey(Context ctx, int keyCode) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            long now = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
        } catch (Throwable t) {
            Log.e(TAG, "dispatchMediaKey error", t);
        }
    }

    private static void triggerScreenshotDelayed(final Context ctx) {
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent intent = new Intent("android.intent.action.CAPTURE_SCREENSHOT");
                    intent.setPackage("com.miui.screenshot");
                    ctx.sendBroadcast(intent);
                } catch (Throwable t) {
                    Log.e(TAG, "triggerScreenshot error", t);
                }
            }
        }, 420L);
    }

    private static void putFodAuthFingerprint(Context ctx, int fingerId) {
        try {
            Method getUser = ActivityManager.class.getMethod("getCurrentUser");
            int userId = (Integer) getUser.invoke(null);
            Method putInt = Settings.Secure.class.getMethod(
                    "putIntForUser", ContentResolver.class, String.class, int.class, int.class);
            putInt.invoke(null, ctx.getContentResolver(), "fod_auth_fingerprint", fingerId, userId);
        } catch (Throwable t) {
            Log.w(TAG, "putFodAuthFingerprint reflection fallback", t);
        }
    }
}
