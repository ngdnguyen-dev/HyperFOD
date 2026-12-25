package com.ngdnguyen.hyperfod;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight CLI helper executed via app_process64 by hyperfod_helper.sh:
 *   apps [all]          -> Lists installed apps with real localized labels (pkg|activity|label|isLauncher)
 *   icons <outDir>      -> Extracts 48x48 PNG app icons into <outDir>/<pkg>.png for WebUI & Live Preview
 *   shortcuts           -> Parses system App Shortcuts (pkg|shortcutId|label|intentUri)
 *   fetch <url>         -> Fetches UTF-8 text via HTTPS
 *   download <url> <to> -> Downloads binary release ZIP via HTTPS
 */
public final class HyperFodTool {
    public static void main(String[] args) {
        try {
            String cmd = (args != null && args.length > 0) ? args[0] : "apps";
            if ("fetch".equals(cmd) && args.length >= 2) {
                System.out.print(httpFetchText(args[1]));
            } else if ("download".equals(cmd) && args.length >= 3) {
                httpDownload(args[1], args[2]);
                System.out.println("OK");
            } else if ("icons".equals(cmd) && args.length >= 2) {
                exportIcons(args[1]);
                System.out.println("OK");
            } else if ("shortcuts".equals(cmd)) {
                listAppShortcuts();
            } else {
                boolean includeAll = ("apps".equals(cmd) && args.length >= 2 && "all".equals(args[1])) || "all".equals(cmd);
                listApps(includeAll);
            }
        } catch (Throwable t) {
            System.err.println("ERR: " + t.getMessage());
            System.exit(1);
        }
        System.exit(0);
    }

    private static Context getSystemContext() throws Exception {
        if (Looper.getMainLooper() == null) {
            Looper.prepareMainLooper();
        }
        Class<?> atClass = Class.forName("android.app.ActivityThread");
        Object at = atClass.getMethod("systemMain").invoke(null);
        return (Context) atClass.getMethod("getSystemContext").invoke(at);
    }

    private static void listApps(boolean includeAll) throws Exception {
        Context ctx = getSystemContext();
        PackageManager pm = ctx.getPackageManager();
        Set<String> seen = new HashSet<>();

        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL);
        if (list != null) {
            for (ResolveInfo ri : list) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                String act = ri.activityInfo.name;
                if (!seen.add(pkg + "|" + act)) continue;
                CharSequence label = null;
                try { label = ri.loadLabel(pm); } catch (Throwable ignored) {}
                if (label == null || label.length() == 0) {
                    try { label = pm.getApplicationLabel(ri.activityInfo.applicationInfo); } catch (Throwable ignored) {}
                }
                System.out.println(pkg + "|" + act + "|" + sanitize(label != null ? label.toString() : pkg) + "|1");
            }
        }

        if (includeAll) {
            Set<String> seenPkgs = new HashSet<>();
            for (String k : seen) {
                int bar = k.indexOf('|');
                if (bar > 0) seenPkgs.add(k.substring(0, bar));
            }
            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.MATCH_ALL);
            if (apps != null) {
                for (ApplicationInfo ai : apps) {
                    if (!seenPkgs.add(ai.packageName)) continue;
                    CharSequence label = null;
                    try { label = pm.getApplicationLabel(ai); } catch (Throwable ignored) {}
                    System.out.println(ai.packageName + "||" + sanitize(label != null ? label.toString() : ai.packageName) + "|0");
                }
            }
        }
    }

    private static void exportIcons(String outDirPath) throws Exception {
        File outDir = new File(outDirPath);
        if (!outDir.exists()) outDir.mkdirs();

        Context ctx = getSystemContext();
        PackageManager pm = ctx.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL);
        if (list == null) return;

        Set<String> done = new HashSet<>();
        final int ICON_SIZE = 56;
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (!done.add(pkg)) continue;
            File outFile = new File(outDir, pkg + ".png");
            if (outFile.exists() && outFile.length() > 100) continue;
            try {
                Drawable d = pm.getApplicationIcon(pkg);
                Bitmap bmp = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                d.setBounds(0, 0, ICON_SIZE, ICON_SIZE);
                d.draw(c);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 90, fos);
                }
                bmp.recycle();
            } catch (Throwable ignored) {}
        }
    }

    /** Parses `dumpsys shortcut` (works as root on all Android 10-17 versions) -> pkg|id|label|appName */
    private static void listAppShortcuts() throws Exception {
        Context ctx = getSystemContext();
        PackageManager pm = ctx.getPackageManager();
        Process proc = new ProcessBuilder("dumpsys", "shortcut").redirectErrorStream(true).start();

        Pattern pPkg = Pattern.compile("Package:\\s+([a-zA-Z0-9_.]+)");
        Pattern pSc = Pattern.compile("ShortcutInfo\\s+\\{id=([^,\\s}]+)");
        Pattern pShort = Pattern.compile("shortLabel=([^,}\\n]+)");
        Pattern pLong = Pattern.compile("longLabel=([^,}\\n]+)");
        Pattern pRes = Pattern.compile("shortLabelResId=0x([0-9a-fA-F]+)");

        String curPkg = null;
        String curAppName = null;
        Set<String> seen = new HashSet<>();

        try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                Matcher mp = pPkg.matcher(line);
                if (mp.find()) {
                    curPkg = mp.group(1);
                    curAppName = curPkg;
                    try {
                        CharSequence lbl = pm.getApplicationLabel(pm.getApplicationInfo(curPkg, 0));
                        if (lbl != null) curAppName = sanitize(lbl.toString());
                    } catch (Throwable ignored) {}
                    continue;
                }
                if (curPkg == null) continue;
                Matcher ms = pSc.matcher(line);
                if (ms.find()) {
                    String id = ms.group(1).trim();
                    if (id.isEmpty() || !seen.add(curPkg + "|" + id)) continue;
                    String label = "";
                    Matcher ml = pShort.matcher(line);
                    if (ml.find()) label = ml.group(1).trim();
                    if (label.isEmpty() || "null".equals(label)) {
                        Matcher mlong = pLong.matcher(line);
                        if (mlong.find()) label = mlong.group(1).trim();
                    }
                    if ((label.isEmpty() || "null".equals(label))) {
                        Matcher mr = pRes.matcher(line);
                        if (mr.find()) {
                            try {
                                int resId = (int) Long.parseLong(mr.group(1), 16);
                                if (resId != 0) {
                                    label = pm.getResourcesForApplication(curPkg).getString(resId);
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                    if (label.isEmpty() || "null".equals(label)) label = id;
                    // Strip surrounding quotes if present
                    if (label.length() >= 2 && label.startsWith("\"") && label.endsWith("\"")) {
                        label = label.substring(1, label.length() - 1);
                    }
                    System.out.println(curPkg + "|" + sanitize(id) + "|" + sanitize(label) + "|" + curAppName);
                }
            }
        }
        proc.waitFor();
    }

    private static HttpURLConnection openWithRedirects(String urlStr) throws Exception {
        String current = urlStr;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "HyperFOD-KSU/2.0.0");
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new Exception("Empty redirect");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new Exception("HTTP " + code);
            }
            return conn;
        }
        throw new Exception("Too many redirects");
    }

    private static String httpFetchText(String urlStr) throws Exception {
        HttpURLConnection conn = openWithRedirects(urlStr);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString(StandardCharsets.UTF_8.name());
        } finally {
            conn.disconnect();
        }
    }

    private static void httpDownload(String urlStr, String outPath) throws Exception {
        HttpURLConnection conn = openWithRedirects(urlStr);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             FileOutputStream fos = new FileOutputStream(outPath)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            fos.flush();
        } finally {
            conn.disconnect();
        }
    }

    private static String sanitize(String s) {
        return s.replace('\n', ' ').replace('\r', ' ').replace('|', ' ').trim();
    }
}
