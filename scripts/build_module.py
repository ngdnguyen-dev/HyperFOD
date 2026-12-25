#!/usr/bin/env python3
"""
HyperFOD Module Builder (by ngdnguyen)
Compiles Java engine (classes5.dex) + CLI tool (hyperfod_tool.dex),
patches MiuiSystemUI.apk classes3.dex smali hooks, zipaligns, and builds flashable KSU ZIP.
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import zipfile


ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def run(cmd, cwd=None):
    print(">", " ".join(cmd))
    res = subprocess.run(cmd, cwd=cwd)
    if res.returncode != 0:
        sys.exit(res.returncode)


def find_sdk_tools(sdk_dir):
    platforms_dir = os.path.join(sdk_dir, "platforms")
    bt_dir = os.path.join(sdk_dir, "build-tools")
    platforms = sorted(os.listdir(platforms_dir), reverse=True)
    bts = sorted(os.listdir(bt_dir), reverse=True)
    android_jar = os.path.join(platforms_dir, platforms[0], "android.jar")
    d8_name = "d8.bat" if os.name == "nt" else "d8"
    za_name = "zipalign.exe" if os.name == "nt" else "zipalign"
    d8 = os.path.join(bt_dir, bts[0], d8_name)
    zipalign = os.path.join(bt_dir, bts[0], za_name)
    return android_jar, d8, zipalign


def collect_java(directory):
    out = []
    for r, _, files in os.walk(directory):
        for f in files:
            if f.endswith(".java"):
                out.append(os.path.join(r, f))
    return out


def patch_smali_dir(smali_dir):
    # 1. MiuiGxzwQuickOpenView.smali
    qov = os.path.join(smali_dir, "com", "miui", "keyguard", "biometrics", "fod", "MiuiGxzwQuickOpenView.smali")
    txt = open(qov, encoding="utf-8").read()

    old_touch = (
        ".method public final handleQucikOpenItemTouchUp(Lcom/miui/keyguard/biometrics/fod/item/IQuickOpenItem;)V\n"
        "    .registers 9\n\n"
        "    invoke-virtual {p1}, Lcom/miui/keyguard/biometrics/fod/item/IQuickOpenItem;->getIntent()Landroid/content/Intent;"
    )
    new_touch = (
        ".method public final handleQucikOpenItemTouchUp(Lcom/miui/keyguard/biometrics/fod/item/IQuickOpenItem;)V\n"
        "    .registers 9\n\n"
        "    invoke-static {p0, p1}, Lcom/ngdnguyen/hyperfod/HyperFodManager;->handleTouchUp(Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;Lcom/miui/keyguard/biometrics/fod/item/IQuickOpenItem;)Z\n\n"
        "    move-result v0\n\n"
        "    if-eqz v0, :cond_hfod_stock_touch\n\n"
        "    return-void\n\n"
        "    :cond_hfod_stock_touch\n"
        "    invoke-virtual {p1}, Lcom/miui/keyguard/biometrics/fod/item/IQuickOpenItem;->getIntent()Landroid/content/Intent;"
    )
    assert old_touch in txt, "handleQucikOpenItemTouchUp anchor not found"
    txt = txt.replace(old_touch, new_touch, 1)

    old_blur = (
        "    iget-object v3, v3, Lcom/miui/systemui/statusbar/BlurUtilsDelegate;->blurUtils:Lcom/android/systemui/statusbar/BlurUtils;\n\n"
        "    const/high16 v4, 0x3f800000    # 1.0f\n\n"
        "    invoke-virtual {v3, v4}, Lcom/android/systemui/statusbar/BlurUtils;->blurRadiusOfRatio(F)F"
    )
    new_blur = (
        "    iget-object v3, v3, Lcom/miui/systemui/statusbar/BlurUtilsDelegate;->blurUtils:Lcom/android/systemui/statusbar/BlurUtils;\n\n"
        "    invoke-static {v0}, Lcom/ngdnguyen/hyperfod/HyperFodManager;->getBlurRatio(Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;)F\n\n"
        "    move-result v4\n\n"
        "    invoke-virtual {v3, v4}, Lcom/android/systemui/statusbar/BlurUtils;->blurRadiusOfRatio(F)F"
    )
    assert old_blur in txt, "blur anchor not found"
    txt = txt.replace(old_blur, new_blur, 1)

    old_items = (
        "    sget-boolean v9, Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenUtil;->SUPPORT_QUICK_OPEN:Z\n\n"
        "    new-instance v9, Ljava/util/ArrayList;\n\n"
        "    invoke-direct {v9}, Ljava/util/ArrayList;-><init>()V"
    )
    new_items = (
        "    sget-boolean v9, Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenUtil;->SUPPORT_QUICK_OPEN:Z\n\n"
        "    new-instance v9, Ljava/util/ArrayList;\n\n"
        "    invoke-direct {v9}, Ljava/util/ArrayList;-><init>()V\n\n"
        "    invoke-static {v0, v5, v6, v7, v8}, Lcom/ngdnguyen/hyperfod/HyperFodManager;->buildItems(Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;Landroid/content/Context;FFZ)Ljava/util/List;\n\n"
        "    move-result-object v10\n\n"
        "    if-eqz v10, :cond_hfod_stock_items\n\n"
        "    move-object v9, v10\n\n"
        "    const/16 v17, 0x1\n\n"
        "    const/16 v18, 0x2\n\n"
        "    goto/16 :goto_1f3\n\n"
        "    :cond_hfod_stock_items"
    )
    assert old_items in txt, "buildItems anchor not found"
    txt = txt.replace(old_items, new_items, 1)

    old_metrics = (
        "    iput-object v3, p0, Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;->mFastRect:Landroid/graphics/RectF;\n\n"
        "    return-void\n"
        ".end method"
    )
    new_metrics = (
        "    iput-object v3, p0, Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;->mFastRect:Landroid/graphics/RectF;\n\n"
        "    invoke-static {p0}, Lcom/ngdnguyen/hyperfod/HyperFodManager;->applyMetrics(Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;)V\n\n"
        "    return-void\n"
        ".end method"
    )
    assert old_metrics in txt, "updatePixelSize anchor not found"
    txt = txt.replace(old_metrics, new_metrics, 1)
    open(qov, "w", encoding="utf-8", newline="\n").write(txt)

    # 2. MiuiGxzwManager.smali (trigger delay hook)
    mgr = os.path.join(smali_dir, "com", "miui", "keyguard", "biometrics", "fod", "MiuiGxzwManager.smali")
    mtxt = open(mgr, encoding="utf-8").read()
    old_delay = (
        "    :cond_ed\n"
        "    const-wide/16 v6, 0x3e8\n\n"
        "    :goto_ef\n"
        "    invoke-virtual {v3, v5, v6, v7}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z"
    )
    new_delay = (
        "    :cond_ed\n"
        "    const-wide/16 v6, 0x3e8\n\n"
        "    :goto_ef\n"
        "    invoke-virtual {v1}, Landroid/widget/FrameLayout;->getContext()Landroid/content/Context;\n\n"
        "    move-result-object v8\n\n"
        "    invoke-static {v8, v6, v7}, Lcom/ngdnguyen/hyperfod/HyperFodManager;->getTriggerDelayMs(Landroid/content/Context;J)J\n\n"
        "    move-result-wide v6\n\n"
        "    invoke-virtual {v3, v5, v6, v7}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z"
    )
    assert old_delay in mtxt, "MiuiGxzwManager delay anchor not found"
    mtxt = mtxt.replace(old_delay, new_delay, 1)
    open(mgr, "w", encoding="utf-8", newline="\n").write(mtxt)

    # 3. MiuiGxzwQuickOpenView$1$$ExternalSyntheticLambda0.smali (loading duration hook)
    lam = os.path.join(smali_dir, "com", "miui", "keyguard", "biometrics", "fod", "MiuiGxzwQuickOpenView$1$$ExternalSyntheticLambda0.smali")
    ltxt = open(lam, encoding="utf-8").read()
    old_load = (
        "    iget-object v0, p0, Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;->mLoadingAnimator:Landroid/animation/ObjectAnimator;\n\n"
        "    const-wide/16 v1, 0x258\n\n"
        "    invoke-virtual {v0, v1, v2}, Landroid/animation/ObjectAnimator;->setDuration(J)Landroid/animation/ObjectAnimator;"
    )
    new_load = (
        "    iget-object v0, p0, Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;->mLoadingAnimator:Landroid/animation/ObjectAnimator;\n\n"
        "    invoke-static {p0}, Lcom/ngdnguyen/hyperfod/HyperFodManager;->getLoadingDurationMs(Lcom/miui/keyguard/biometrics/fod/MiuiGxzwQuickOpenView;)J\n\n"
        "    move-result-wide v1\n\n"
        "    invoke-virtual {v0, v1, v2}, Landroid/animation/ObjectAnimator;->setDuration(J)Landroid/animation/ObjectAnimator;"
    )
    assert old_load in ltxt, "Loading duration anchor not found"
    ltxt = ltxt.replace(old_load, new_load, 1)
    open(lam, "w", encoding="utf-8", newline="\n").write(ltxt)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True, help="Original MiuiSystemUI.apk")
    ap.add_argument("--out", default=os.path.join(ROOT, "dist", "HyperFOD_v1.2.0.zip"))
    ap.add_argument("--sdk", default=os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk"))
    ap.add_argument("--jadx-lib", default=r"C:\Users\Administrator\Desktop\jadx\lib")
    args = ap.parse_args()

    android_jar, d8, zipalign = find_sdk_tools(args.sdk)
    build_dir = os.path.join(ROOT, "build")
    if os.path.exists(build_dir):
        shutil.rmtree(build_dir)
    os.makedirs(build_dir, exist_ok=True)

    # 1. Compile engine Java -> classes5.dex
    eng_cls = os.path.join(build_dir, "engine_classes")
    eng_dex = os.path.join(build_dir, "engine_dex")
    os.makedirs(eng_cls); os.makedirs(eng_dex)
    run(["javac", "--release", "11", "-cp", android_jar, "-d", eng_cls]
        + collect_java(os.path.join(ROOT, "java_stubs"))
        + collect_java(os.path.join(ROOT, "java_src")))
    cls_files = []
    for r, _, fs in os.walk(os.path.join(eng_cls, "com", "ngdnguyen")):
        for f in fs:
            if f.endswith(".class"):
                cls_files.append(os.path.join(r, f))
    run([d8, "--min-api", "30", "--lib", android_jar, "--output", eng_dex] + cls_files)
    classes5_dex = os.path.join(eng_dex, "classes.dex")

    # 2. Compile CLI tool -> module/bin/hyperfod_tool.dex
    tool_cls = os.path.join(build_dir, "tool_classes")
    tool_dex = os.path.join(build_dir, "tool_dex")
    os.makedirs(tool_cls); os.makedirs(tool_dex)
    run(["javac", "--release", "11", "-cp", android_jar, "-d", tool_cls]
        + collect_java(os.path.join(ROOT, "java_helper")))
    tcls = []
    for r, _, fs in os.walk(os.path.join(tool_cls, "com", "ngdnguyen")):
        for f in fs:
            if f.endswith(".class"):
                tcls.append(os.path.join(r, f))
    run([d8, "--min-api", "30", "--lib", android_jar, "--output", tool_dex] + tcls)
    shutil.copyfile(os.path.join(tool_dex, "classes.dex"), os.path.join(ROOT, "module", "bin", "hyperfod_tool.dex"))

    # 3. Extract & patch classes3.dex
    orig_c3 = os.path.join(build_dir, "classes3.dex")
    with zipfile.ZipFile(args.apk, "r") as z:
        with open(orig_c3, "wb") as f:
            f.write(z.read("classes3.dex"))

    smali_dir = os.path.join(build_dir, "smali_c3")
    cp = os.path.join(args.jadx_lib, "*")
    run(["java", "-Xmx2g", "-cp", cp, "org.jf.baksmali.Main", "disassemble", orig_c3, "-o", smali_dir, "--api", "35"])
    patch_smali_dir(smali_dir)
    patched_c3 = os.path.join(build_dir, "classes3_patched.dex")
    run(["java", "-Xmx2g", "-cp", cp, "org.jf.smali.Main", "assemble", smali_dir, "-o", patched_c3, "--api", "35"])

    # 4. Repack & zipalign MiuiSystemUI.apk
    unaligned_apk = os.path.join(build_dir, "MiuiSystemUI_unaligned.apk")
    aligned_apk = os.path.join(build_dir, "MiuiSystemUI.apk")
    c3_bytes = open(patched_c3, "rb").read()
    c5_bytes = open(classes5_dex, "rb").read()
    with zipfile.ZipFile(args.apk, "r") as zin, zipfile.ZipFile(unaligned_apk, "w") as zout:
        for item in zin.infolist():
            if item.filename == "classes3.dex":
                zi = zipfile.ZipInfo("classes3.dex", date_time=item.date_time)
                zi.compress_type = zipfile.ZIP_STORED
                zout.writestr(zi, c3_bytes)
            else:
                zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
                zi.compress_type = item.compress_type
                zi.external_attr = item.external_attr
                zout.writestr(zi, zin.read(item.filename))
        zi5 = zipfile.ZipInfo("classes5.dex", date_time=(2009, 1, 1, 0, 0, 0))
        zi5.compress_type = zipfile.ZIP_STORED
        zout.writestr(zi5, c5_bytes)

    run([zipalign, "-p", "-f", "4", unaligned_apk, aligned_apk])
    run([zipalign, "-c", "-p", "4", aligned_apk])

    # 5. Package final KernelSU module ZIP
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    update_binary = (
        b"#!/sbin/sh\n"
        b"OUTFD=$2\n"
        b"ZIPFILE=$3\n"
        b'echo "ui_print Installing HyperFOD by ngdnguyen..." >&$OUTFD\n'
        b"exit 0\n"
    )
    text_exts = (".sh", ".prop", ".json", ".html", ".js", ".css", ".md")
    mod_dir = os.path.join(ROOT, "module")

    with zipfile.ZipFile(args.out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("META-INF/com/google/android/update-binary", update_binary)
        z.writestr("META-INF/com/google/android/updater-script", b"#MAGISK\n")
        for r, _, files in os.walk(mod_dir):
            for fn in files:
                full = os.path.join(r, fn)
                rel = os.path.relpath(full, mod_dir).replace("\\", "/")
                data = open(full, "rb").read()
                if fn.endswith(text_exts):
                    data = data.replace(b"\r\n", b"\n")
                zi = zipfile.ZipInfo(rel)
                zi.compress_type = zipfile.ZIP_STORED if fn.endswith((".apk", ".dex")) else zipfile.ZIP_DEFLATED
                zi.external_attr = (0o100755 if fn.endswith(".sh") else 0o100644) << 16
                z.writestr(zi, data)
        # Include patched MiuiSystemUI.apk
        zi_apk = zipfile.ZipInfo("system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk")
        zi_apk.compress_type = zipfile.ZIP_STORED
        zi_apk.external_attr = 0o100644 << 16
        z.writestr(zi_apk, open(aligned_apk, "rb").read())

    print("SUCCESS:", args.out, os.path.getsize(args.out), "bytes")


if __name__ == "__main__":
    main()
