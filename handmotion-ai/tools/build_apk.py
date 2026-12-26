#!/usr/bin/env python3
"""Build the signed HandMotion release APK without Gradle.

Android Studio is the normal way to build this project. This script exists
because the release artifact also has to be reproducible on a machine that
has the checked-in tools and no network access to Google's Maven repository.

It expects, and does not download:

  javac that can target Java 8
  an android.jar for API 34
  aapt2
  the class2dex translator next to this script
  node, with the apk_sign_ts package resolvable
  a Python that has the `cryptography` module, only if the key is missing

Override any of those with the environment variables named below.
"""

import os
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
APP = os.path.join(ROOT, "app")
DIST = os.path.join(ROOT, "dist")
KEY_DIR = os.path.join(ROOT, "keystore")

JAVAC = os.environ.get("HANDMOTION_JAVAC", "javac")
ANDROID_JAR = os.environ.get("HANDMOTION_ANDROID_JAR", "")
AAPT2 = os.environ.get("HANDMOTION_AAPT2", "aapt2")
NODE = os.environ.get("HANDMOTION_NODE", "node")
PYTHON = os.environ.get("HANDMOTION_PYTHON", sys.executable)


def run(cmd, cwd=None):
    print("+", " ".join(cmd))
    subprocess.check_call(cmd, cwd=cwd)


def main():
    if not ANDROID_JAR:
        sys.exit("Set HANDMOTION_ANDROID_JAR to an API 34 android.jar")
    work = os.path.join(DIST, "build")
    if os.path.isdir(work):
        shutil.rmtree(work)
    os.makedirs(work)
    compiled = os.path.join(work, "res.zip")
    run([AAPT2, "compile", "--dir", os.path.join(APP, "src", "main", "res"), "-o", compiled])
    base = os.path.join(work, "base.apk")
    gen = os.path.join(work, "gen")
    run([
        AAPT2, "link", "-o", base,
        "--manifest", os.path.join(APP, "src", "main", "AndroidManifest.xml"),
        "-I", ANDROID_JAR, "--java", gen,
        "--min-sdk-version", "26", "--target-sdk-version", "34",
        "--version-code", "1", "--version-name", "1.0",
        "--auto-add-overlay", "-R", compiled,
    ])
    classes = os.path.join(work, "classes")
    os.makedirs(classes)
    sources = []
    for dirpath, _, files in os.walk(os.path.join(APP, "src", "main", "java")):
        sources += [os.path.join(dirpath, f) for f in files if f.endswith(".java")]
    sources.append(os.path.join(gen, "ai", "handmotion", "R.java"))
    run([JAVAC, "-source", "8", "-target", "8", "-encoding", "UTF-8",
         "-bootclasspath", ANDROID_JAR, "-classpath", ANDROID_JAR, "-d", classes] + sources)
    dex = os.path.join(work, "classes.dex")
    run([PYTHON, os.path.join(ROOT, "tools", "class2dex.py"), classes, "-o", dex])
    unsigned = os.path.join(work, "unsigned.apk")
    with zipfile.ZipFile(base) as src, zipfile.ZipFile(unsigned, "w") as out:
        for info in src.infolist():
            copied = zipfile.ZipInfo(filename=info.filename, date_time=(1980, 1, 1, 0, 0, 0))
            copied.compress_type = info.compress_type
            copied.external_attr = info.external_attr
            out.writestr(copied, src.read(info.filename))
        fonts = os.path.join(APP, "src", "main", "assets", "fonts")
        for name in sorted(os.listdir(fonts)):
            entry = zipfile.ZipInfo(filename="assets/fonts/" + name, date_time=(1980, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_STORED
            out.writestr(entry, open(os.path.join(fonts, name), "rb").read())
        entry = zipfile.ZipInfo(filename="classes.dex", date_time=(1980, 1, 1, 0, 0, 0))
        entry.compress_type = zipfile.ZIP_STORED
        out.writestr(entry, open(dex, "rb").read())
    key = os.path.join(KEY_DIR, "release.pem")
    cert = os.path.join(KEY_DIR, "release.crt")
    if not (os.path.exists(key) and os.path.exists(cert)):
        sys.exit("Missing keystore/release.pem and keystore/release.crt. Generating a new key would make an update look like a different app, so this script refuses to invent one.")
    signed = os.path.join(ROOT, "HandMotion.apk")
    signer = os.path.join(os.path.dirname(__file__), "sign.mjs")
    run([NODE, signer, unsigned, key, cert, signed])
    print("signed", signed, os.path.getsize(signed))


if __name__ == "__main__":
    main()
