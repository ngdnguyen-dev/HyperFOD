#!/usr/bin/env python3
"""
HyperFOD v2.0.0 Universal Module Builder (by ngdnguyen)
Builds the lightweight (~1.3 MB) Universal KernelSU ZIP containing:
  - bin/hyperfod_engine.dex   (SystemUI injected runtime engine)
  - bin/hyperfod_tool.dex     (App labels, PNG icons, App Shortcuts, HTTPS client)
  - bin/hyperfod_patcher.dex  (On-device dexlib2 UniversalPatcher + pure-Java ZipAlign)
  - WebUI + root shell daemon + customize.sh on-device patching flow
"""
import argparse
import os
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def run(cmd):
    print(">", " ".join(cmd))
    res = subprocess.run(cmd)
    if res.returncode != 0:
        sys.exit(res.returncode)


def find_sdk_tools(sdk_dir):
    platforms_dir = os.path.join(sdk_dir, "platforms")
    bt_dir = os.path.join(sdk_dir, "build-tools")
    platforms = sorted(os.listdir(platforms_dir), reverse=True)
    bts = sorted(os.listdir(bt_dir), reverse=True)
    android_jar = os.path.join(platforms_dir, platforms[0], "android.jar")
    d8_name = "d8.bat" if os.name == "nt" else "d8"
    d8 = os.path.join(bt_dir, bts[0], d8_name)
    return android_jar, d8


def collect_files(directory, ext):
    out = []
    for r, _, files in os.walk(directory):
        for f in files:
            if f.endswith(ext):
                out.append(os.path.join(r, f))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=os.path.join(ROOT, "dist", "HyperFOD_v2.0.0_Universal.zip"))
    ap.add_argument("--sdk", default=os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk"))
    ap.add_argument("--jadx-lib", default=r"C:\Users\Administrator\Desktop\jadx\lib")
    args = ap.parse_args()

    android_jar, d8 = find_sdk_tools(args.sdk)
    dexlib = os.path.join(args.jadx_lib, "dexlib2-2.5.2.jar")
    guava = os.path.join(args.jadx_lib, "guava-30.1.1-jre.jar")

    build_dir = os.path.join(ROOT, "build")
    if os.path.exists(build_dir):
        shutil.rmtree(build_dir)
    for sub in ("eng_cls", "eng_dex", "tool_cls", "tool_dex", "patch_cls", "patch_dex"):
        os.makedirs(os.path.join(build_dir, sub), exist_ok=True)

    # 1. Engine DEX
    run(["javac", "--release", "11", "-cp", android_jar, "-d", os.path.join(build_dir, "eng_cls")]
        + collect_files(os.path.join(ROOT, "java_stubs"), ".java")
        + collect_files(os.path.join(ROOT, "java_src"), ".java"))
    run([d8, "--min-api", "30", "--lib", android_jar, "--output", os.path.join(build_dir, "eng_dex")]
        + collect_files(os.path.join(build_dir, "eng_cls", "com", "ngdnguyen"), ".class"))

    # 2. Tool DEX
    run(["javac", "--release", "11", "-cp", android_jar, "-d", os.path.join(build_dir, "tool_cls")]
        + collect_files(os.path.join(ROOT, "java_helper"), ".java"))
    run([d8, "--min-api", "30", "--lib", android_jar, "--output", os.path.join(build_dir, "tool_dex")]
        + collect_files(os.path.join(build_dir, "tool_cls", "com", "ngdnguyen"), ".class"))

    # 3. Universal Patcher DEX (with dexlib2 + guava)
    cp_sep = ";" if os.name == "nt" else ":"
    run(["javac", "--release", "11", "-cp", dexlib + cp_sep + guava, "-d", os.path.join(build_dir, "patch_cls")]
        + collect_files(os.path.join(ROOT, "java_patcher"), ".java"))
    run([d8, "--min-api", "30", "--lib", android_jar, "--output", os.path.join(build_dir, "patch_dex")]
        + collect_files(os.path.join(build_dir, "patch_cls"), ".class")
        + [dexlib, guava])

    # Copy built DEXs into staging map
    bin_dir = os.path.join(ROOT, "module", "bin")
    shutil.copyfile(os.path.join(build_dir, "eng_dex", "classes.dex"), os.path.join(bin_dir, "hyperfod_engine.dex"))
    shutil.copyfile(os.path.join(build_dir, "tool_dex", "classes.dex"), os.path.join(bin_dir, "hyperfod_tool.dex"))
    shutil.copyfile(os.path.join(build_dir, "patch_dex", "classes.dex"), os.path.join(bin_dir, "hyperfod_patcher.dex"))

    # 4. Package lightweight Universal KernelSU ZIP
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    update_binary = (
        b"#!/sbin/sh\n"
        b"OUTFD=$2\n"
        b"ZIPFILE=$3\n"
        b'echo "ui_print Installing HyperFOD Universal by ngdnguyen..." >&$OUTFD\n'
        b"exit 0\n"
    )
    text_exts = (".sh", ".prop", ".json", ".html", ".js", ".css", ".md")
    mod_dir = os.path.join(ROOT, "module")

    with zipfile.ZipFile(args.out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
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
                zi.compress_type = zipfile.ZIP_DEFLATED
                zi.external_attr = (0o100755 if fn.endswith(".sh") else 0o100644) << 16
                z.writestr(zi, data)

    print("SUCCESS:", args.out, f"{os.path.getsize(args.out) / 1024:.1f} KB")


if __name__ == "__main__":
    main()
