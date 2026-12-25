package com.ngdnguyen.hyperfod;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lightweight CLI helper executed via app_process64 by hyperfod_helper.sh:
 *   apps [all]          -> Lists installed apps with real localized labels (pkg|activity|label|isLauncher)
 *   fetch <url>         -> Fetches UTF-8 text via HTTPS (for update.json & changelog)
 *   download <url> <to> -> Downloads binary release ZIP via HTTPS with redirect support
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

    private static void listApps(boolean includeAll) throws Exception {
        if (Looper.getMainLooper() == null) {
            Looper.prepareMainLooper();
        }
        Class<?> atClass = Class.forName("android.app.ActivityThread");
        Method sysMain = atClass.getMethod("systemMain");
        Object at = sysMain.invoke(null);
        Method getSysCtx = atClass.getMethod("getSystemContext");
        Context ctx = (Context) getSysCtx.invoke(at);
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
                String key = pkg + "|" + act;
                if (!seen.add(key)) continue;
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

    private static HttpURLConnection openWithRedirects(String urlStr) throws Exception {
        String current = urlStr;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "HyperFOD-KSU/1.2.0");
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
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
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
            while ((n = in.read(buf)) != -1) {
                fos.write(buf, 0, n);
            }
            fos.flush();
        } finally {
            conn.disconnect();
        }
    }

    private static String sanitize(String s) {
        return s.replace('\n', ' ').replace('\r', ' ').replace('|', ' ').trim();
    }
}
