package com.ngdnguyen.hyperfod;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class IconRenderer {
    private static final int MAX_CACHE = 64;
    private static final LinkedHashMap<String, Bitmap> CACHE = new LinkedHashMap<String, Bitmap>(MAX_CACHE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > MAX_CACHE;
        }
    };

    private static final ExecutorService PREWARM_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "HyperFOD-IconPrewarm");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    public static void prewarmAsync(final Context ctx, final HyperFodConfig cfg) {
        if (ctx == null || cfg == null || !cfg.enabled) return;
        PREWARM_EXEC.execute(() -> {
            try {
                float density = ctx.getResources().getDisplayMetrics().density;
                int sizePx = Math.max(48, Math.min((int) (cfg.iconSizeDp * density), 320));
                for (HyperFodConfig.ShortcutEntry e : cfg.items) {
                    if (e != null && e.enabled) {
                        renderIcon(ctx, e, cfg, sizePx, false);
                    }
                }
            } catch (Throwable ignored) {}
        });
    }

    public static Bitmap renderIcon(Context ctx, HyperFodConfig.ShortcutEntry e, HyperFodConfig cfg, int sizePx, boolean torchOn) {
        int s = Math.max(48, Math.min(sizePx, 320));
        String key = e.id + "|" + e.type + "|" + e.action + "|" + e.pkg + "|" + e.activity
                + "|" + e.shortcutId + "|" + e.iconMode + "|" + e.customIcon + "|" + e.iconColor
                + "|" + cfg.iconStyle + "|" + cfg.frostedAlpha + "|" + s
                + "|" + ("flashlight".equals(e.action) ? (torchOn ? "1" : "0") : "");
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(key);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
        }

        Bitmap raw = loadSourceBitmap(ctx, e, s, torchOn);
        Bitmap styled = applyStyle(raw, cfg.iconStyle, cfg.frostedAlpha, s, e.iconColor, "flashlight".equals(e.action) && torchOn);
        if (raw != null && raw != styled) {
            raw.recycle();
        }
        synchronized (CACHE) {
            CACHE.put(key, styled);
        }
        return styled;
    }

    private static Bitmap loadSourceBitmap(Context ctx, HyperFodConfig.ShortcutEntry e, int sizePx, boolean torchOn) {
        if ("custom".equals(e.iconMode) && !TextUtils.isEmpty(e.customIcon)) {
            File f = new File(e.customIcon);
            if (f.exists() && f.canRead()) {
                Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (b != null) {
                    Bitmap scaled = Bitmap.createScaledBitmap(b, sizePx, sizePx, true);
                    if (scaled != b) b.recycle();
                    return scaled;
                }
            }
        }

        if (!"vector".equals(e.iconMode) && !TextUtils.isEmpty(e.pkg)) {
            PackageManager pm = ctx.getPackageManager();
            Drawable d = null;
            if (!TextUtils.isEmpty(e.activity)) {
                try {
                    String act = e.activity.startsWith(".") ? (e.pkg + e.activity) : e.activity;
                    d = pm.getActivityIcon(new ComponentName(e.pkg, act));
                } catch (Throwable ignored) {}
            }
            if (d == null) {
                try {
                    d = pm.getApplicationIcon(e.pkg);
                } catch (Throwable ignored) {}
            }
            if (d != null) {
                return drawableToBitmap(d, sizePx);
            }
        }

        return drawVectorIcon(e, sizePx, torchOn);
    }

    private static Bitmap drawableToBitmap(Drawable d, int sizePx) {
        Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        d.setBounds(0, 0, sizePx, sizePx);
        d.draw(c);
        return out;
    }

    private static Bitmap applyStyle(Bitmap src, String style, int frostedAlpha, int size, int accentColor, boolean activeGlow) {
        if ("raw".equals(style)) {
            return src != null ? src : Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        }

        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float half = size / 2f;
        float pad = size * 0.04f;
        RectF bounds = new RectF(pad, pad, size - pad, size - pad);
        float radius = "squircle".equals(style) ? (size * 0.26f) : half;

        if ("frosted".equals(style)) {
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            int topAlpha = Math.min(235, frostedAlpha + (activeGlow ? 80 : 38));
            int botAlpha = Math.min(210, Math.max(20, frostedAlpha));
            int tintTop = activeGlow ? blend(0xFFF59E0B, 0xFFFFFFFF, 0.35f) : 0xFFFFFFFF;
            int tintBot = activeGlow ? 0xFFD97706 : 0xFFCFD8E3;
            bg.setShader(new LinearGradient(
                    0, bounds.top, 0, bounds.bottom,
                    (topAlpha << 24) | (tintTop & 0x00FFFFFF),
                    (botAlpha << 24) | (tintBot & 0x00FFFFFF),
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(bounds, radius, radius, bg);

            Paint darkTint = new Paint(Paint.ANTI_ALIAS_FLAG);
            darkTint.setColor(activeGlow ? 0x22F59E0B : 0x3A111827);
            c.drawRoundRect(bounds, radius, radius, darkTint);

            if (src != null) {
                float inset = size * 0.17f;
                RectF inner = new RectF(inset, inset, size - inset, size - inset);
                Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                c.save();
                Path clip = new Path();
                clip.addRoundRect(inner, inner.width() * 0.24f, inner.height() * 0.24f, Path.Direction.CW);
                c.clipPath(clip);
                // Direct rect-to-rect draw avoids intermediate Bitmap allocation!
                c.drawBitmap(src, new Rect(0, 0, src.getWidth(), src.getHeight()), inner, ip);
                c.restore();
            }

            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1.5f, size * 0.025f));
            rim.setShader(new LinearGradient(
                    0, bounds.top, 0, bounds.bottom,
                    activeGlow ? 0xCCFEF3C7 : 0x88FFFFFF,
                    0x26FFFFFF,
                    Shader.TileMode.CLAMP));
            RectF rimRect = new RectF(bounds.left + 1f, bounds.top + 1f, bounds.right - 1f, bounds.bottom - 1f);
            c.drawRoundRect(rimRect, radius, radius, rim);
            return out;
        }

        if (src != null) {
            BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            p.setShader(shader);
            c.drawRoundRect(bounds, radius, radius, p);
        }

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(Math.max(1.5f, size * 0.024f));
        border.setColor(activeGlow ? 0xDDFBBF24 : 0x66FFFFFF);
        RectF rimRect = new RectF(bounds.left + 1f, bounds.top + 1f, bounds.right - 1f, bounds.bottom - 1f);
        c.drawRoundRect(rimRect, radius, radius, border);
        return out;
    }

    private static Bitmap drawVectorIcon(HyperFodConfig.ShortcutEntry e, int size, boolean torchOn) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        String action = e.action != null ? e.action : "";
        int accent = e.iconColor;
        if ("flashlight".equals(action) && torchOn) {
            accent = 0xFFF59E0B;
        }

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, 0, size, blend(accent, 0xFFFFFFFF, 0.18f), blend(accent, 0xFF000000, 0.22f), Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(0, 0, size, size), size * 0.28f, size * 0.28f, bg);

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setColor(Color.WHITE);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(size * 0.075f);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(Color.WHITE);
        fill.setStyle(Paint.Style.FILL);

        float cx = size * 0.5f, cy = size * 0.5f, u = size * 0.01f;

        if ("shell".equals(e.type)) {
            // Terminal >_ glyph
            c.drawLine(cx - 22 * u, cy - 12 * u, cx - 6 * u, cy, stroke);
            c.drawLine(cx - 22 * u, cy + 12 * u, cx - 6 * u, cy, stroke);
            c.drawLine(cx + 2 * u, cy + 12 * u, cx + 22 * u, cy + 12 * u, stroke);
        } else if ("flashlight".equals(action)) {
            c.drawRoundRect(new RectF(cx - 10 * u, cy - 4 * u, cx + 10 * u, cy + 26 * u), 4 * u, 4 * u, fill);
            Path head = new Path();
            head.moveTo(cx - 15 * u, cy - 18 * u);
            head.lineTo(cx + 15 * u, cy - 18 * u);
            head.lineTo(cx + 10 * u, cy - 4 * u);
            head.lineTo(cx - 10 * u, cy - 4 * u);
            head.close();
            c.drawPath(head, fill);
            c.drawLine(cx, cy - 26 * u, cx, cy - 33 * u, stroke);
            c.drawLine(cx - 14 * u, cy - 24 * u, cx - 20 * u, cy - 30 * u, stroke);
            c.drawLine(cx + 14 * u, cy - 24 * u, cx + 20 * u, cy - 30 * u, stroke);
        } else if ("xiaomi_qr".equals(action)) {
            float r = 24 * u, l = 11 * u;
            c.drawLine(cx - r, cy - r + l, cx - r, cy - r, stroke);
            c.drawLine(cx - r, cy - r, cx - r + l, cy - r, stroke);
            c.drawLine(cx + r - l, cy - r, cx + r, cy - r, stroke);
            c.drawLine(cx + r, cy - r, cx + r, cy - r + l, stroke);
            c.drawLine(cx - r, cy + r - l, cx - r, cy + r, stroke);
            c.drawLine(cx - r, cy + r, cx - r + l, cy + r, stroke);
            c.drawLine(cx + r - l, cy + r, cx + r, cy + r, stroke);
            c.drawLine(cx + r, cy + r - l, cx + r, cy + r, stroke);
            c.drawLine(cx - 16 * u, cy, cx + 16 * u, cy, stroke);
        } else if ("search".equals(action)) {
            c.drawCircle(cx - 5 * u, cy - 5 * u, 16 * u, stroke);
            c.drawLine(cx + 7 * u, cy + 7 * u, cx + 22 * u, cy + 22 * u, stroke);
        } else if ("calendar".equals(action)) {
            c.drawRoundRect(new RectF(cx - 22 * u, cy - 18 * u, cx + 22 * u, cy + 22 * u), 6 * u, 6 * u, stroke);
            c.drawLine(cx - 22 * u, cy - 6 * u, cx + 22 * u, cy - 6 * u, stroke);
            c.drawLine(cx - 10 * u, cy - 25 * u, cx - 10 * u, cy - 14 * u, stroke);
            c.drawLine(cx + 10 * u, cy - 25 * u, cx + 10 * u, cy - 14 * u, stroke);
            c.drawLine(cx - 8 * u, cy + 8 * u, cx + 8 * u, cy + 8 * u, stroke);
            c.drawLine(cx, cy, cx, cy + 16 * u, stroke);
        } else if ("camera".equals(action) || "video".equals(action)) {
            c.drawRoundRect(new RectF(cx - 24 * u, cy - 14 * u, cx + 24 * u, cy + 18 * u), 7 * u, 7 * u, stroke);
            c.drawCircle(cx, cy + 2 * u, 10 * u, stroke);
            c.drawLine(cx - 8 * u, cy - 19 * u, cx + 8 * u, cy - 19 * u, stroke);
        } else if ("screenshot".equals(action)) {
            c.drawRoundRect(new RectF(cx - 22 * u, cy - 18 * u, cx + 22 * u, cy + 18 * u), 5 * u, 5 * u, stroke);
            c.drawCircle(cx, cy, 6 * u, fill);
        } else if ("dnd_toggle".equals(action)) {
            c.drawCircle(cx, cy, 22 * u, stroke);
            c.drawLine(cx - 12 * u, cy, cx + 12 * u, cy, stroke);
        } else if ("autorotate_toggle".equals(action)) {
            c.drawArc(new RectF(cx - 20 * u, cy - 20 * u, cx + 20 * u, cy + 20 * u), 30, 290, false, stroke);
            c.drawCircle(cx + 16 * u, cy - 10 * u, 4 * u, fill);
        } else if ("max_brightness".equals(action)) {
            c.drawCircle(cx, cy, 11 * u, fill);
            for (int a = 0; a < 360; a += 45) {
                double rad = Math.toRadians(a);
                c.drawLine(cx + (float) Math.cos(rad) * 18 * u, cy + (float) Math.sin(rad) * 18 * u,
                        cx + (float) Math.cos(rad) * 25 * u, cy + (float) Math.sin(rad) * 25 * u, stroke);
            }
        } else if ("lock_screen".equals(action)) {
            c.drawRoundRect(new RectF(cx - 18 * u, cy - 4 * u, cx + 18 * u, cy + 22 * u), 6 * u, 6 * u, stroke);
            c.drawArc(new RectF(cx - 11 * u, cy - 22 * u, cx + 11 * u, cy + 4 * u), 180, 180, false, stroke);
            c.drawCircle(cx, cy + 9 * u, 3.5f * u, fill);
        } else if ("media_play_pause".equals(action)) {
            Path tri = new Path();
            tri.moveTo(cx - 18 * u, cy - 16 * u);
            tri.lineTo(cx + 4 * u, cy);
            tri.lineTo(cx - 18 * u, cy + 16 * u);
            tri.close();
            c.drawPath(tri, fill);
            c.drawRoundRect(new RectF(cx + 8 * u, cy - 15 * u, cx + 15 * u, cy + 15 * u), 3 * u, 3 * u, fill);
            c.drawRoundRect(new RectF(cx + 19 * u, cy - 15 * u, cx + 26 * u, cy + 15 * u), 3 * u, 3 * u, fill);
        } else if ("media_next".equals(action)) {
            Path tri = new Path();
            tri.moveTo(cx - 18 * u, cy - 16 * u);
            tri.lineTo(cx + 6 * u, cy);
            tri.lineTo(cx - 18 * u, cy + 16 * u);
            tri.close();
            c.drawPath(tri, fill);
            c.drawRoundRect(new RectF(cx + 12 * u, cy - 16 * u, cx + 20 * u, cy + 16 * u), 3 * u, 3 * u, fill);
        } else if ("media_prev".equals(action)) {
            Path tri = new Path();
            tri.moveTo(cx + 18 * u, cy - 16 * u);
            tri.lineTo(cx - 6 * u, cy);
            tri.lineTo(cx + 18 * u, cy + 16 * u);
            tri.close();
            c.drawPath(tri, fill);
            c.drawRoundRect(new RectF(cx - 20 * u, cy - 16 * u, cx - 12 * u, cy + 16 * u), 3 * u, 3 * u, fill);
        } else if ("ringer_toggle".equals(action)) {
            c.drawArc(new RectF(cx - 16 * u, cy - 22 * u, cx + 16 * u, cy + 14 * u), 180, 180, false, stroke);
            c.drawLine(cx - 16 * u, cy - 4 * u, cx - 20 * u, cy + 12 * u, stroke);
            c.drawLine(cx + 16 * u, cy - 4 * u, cx + 20 * u, cy + 12 * u, stroke);
            c.drawLine(cx - 22 * u, cy + 12 * u, cx + 22 * u, cy + 12 * u, stroke);
            c.drawCircle(cx, cy + 20 * u, 4 * u, fill);
        } else if ("wifi_settings".equals(action)) {
            c.drawArc(new RectF(cx - 26 * u, cy - 14 * u, cx + 26 * u, cy + 38 * u), 225, 90, false, stroke);
            c.drawArc(new RectF(cx - 16 * u, cy - 3 * u, cx + 16 * u, cy + 29 * u), 225, 90, false, stroke);
            c.drawCircle(cx, cy + 16 * u, 4.5f * u, fill);
        } else if ("settings".equals(action)) {
            c.drawCircle(cx, cy, 13 * u, stroke);
            for (int a = 0; a < 360; a += 45) {
                double rad = Math.toRadians(a);
                c.drawLine(cx + (float) Math.cos(rad) * 16 * u, cy + (float) Math.sin(rad) * 16 * u,
                        cx + (float) Math.cos(rad) * 23 * u, cy + (float) Math.sin(rad) * 23 * u, stroke);
            }
        } else if ("calculator".equals(action)) {
            c.drawRoundRect(new RectF(cx - 20 * u, cy - 24 * u, cx + 20 * u, cy + 24 * u), 6 * u, 6 * u, stroke);
            c.drawLine(cx - 12 * u, cy - 12 * u, cx + 12 * u, cy - 12 * u, stroke);
            c.drawCircle(cx - 8 * u, cy + 4 * u, 3.5f * u, fill);
            c.drawCircle(cx + 8 * u, cy + 4 * u, 3.5f * u, fill);
            c.drawCircle(cx - 8 * u, cy + 15 * u, 3.5f * u, fill);
            c.drawCircle(cx + 8 * u, cy + 15 * u, 3.5f * u, fill);
        } else if ("notes".equals(action)) {
            c.drawRoundRect(new RectF(cx - 20 * u, cy - 22 * u, cx + 20 * u, cy + 22 * u), 5 * u, 5 * u, stroke);
            c.drawLine(cx - 11 * u, cy - 8 * u, cx + 11 * u, cy - 8 * u, stroke);
            c.drawLine(cx - 11 * u, cy + 2 * u, cx + 11 * u, cy + 2 * u, stroke);
            c.drawLine(cx - 11 * u, cy + 12 * u, cx + 4 * u, cy + 12 * u, stroke);
        } else if ("clock".equals(action)) {
            c.drawCircle(cx, cy, 22 * u, stroke);
            c.drawLine(cx, cy, cx, cy - 12 * u, stroke);
            c.drawLine(cx, cy, cx + 9 * u, cy + 5 * u, stroke);
        } else {
            String letter = (!TextUtils.isEmpty(e.title)) ? e.title.substring(0, 1).toUpperCase() : "★";
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(Color.WHITE);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(size * 0.44f);
            tp.setFakeBoldText(true);
            Paint.FontMetrics fm = tp.getFontMetrics();
            c.drawText(letter, cx, cy - (fm.ascent + fm.descent) / 2f, tp);
        }
        return out;
    }

    private static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        return Color.rgb(
                (int) (Color.red(c1) * inv + Color.red(c2) * ratio),
                (int) (Color.green(c1) * inv + Color.green(c2) * ratio),
                (int) (Color.blue(c1) * inv + Color.blue(c2) * ratio));
    }
}
