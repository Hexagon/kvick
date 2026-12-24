#!/usr/bin/env python3
"""Starts the release app through each way in, uses it, and fails if it closes: python3 android/smoke/smoke.py <apk> <out>

Needs a running emulator without Kvick (see the android-release job in .github/workflows/ci.yml) and a signed release
APK, the build users get: minified by R8 and not debuggable, so everything here goes through the screen. On a failure,
<out> gets a screenshot, what was on screen and the log. The start times go to the job's summary.
"""
import os
import pathlib
import re
import statistics
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], pathlib.Path(sys.argv[2])
PKG = "guru.k56.kvick"
CODE = "io.github.hexagon.kvick"
ACTION = "android.intent.action."
STARTS = 5  # Cold starts to time; the median is reported.


class Failed(Exception):
    pass


def adb(*args, check=True):
    p = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    if check and p.returncode:
        raise Failed(f"adb {args}: {p.stdout.decode()} {p.stderr.decode()}")
    return p.stdout


def sh(command, check=True):
    return adb("shell", command, check=check).decode(errors="replace")


def check_crash():
    """Fails if Kvick has crashed (Kotlin or native) or stopped answering since the log was cleared."""
    crash = sh("logcat -d -b crash")
    if re.search(rf"(Process: |>>> ){re.escape(PKG)}\b", crash):
        raise Failed("Kvick crashed:\n" + crash)
    anr = re.search(rf"ANR in {re.escape(PKG)}\b.*", sh("logcat -d -b system,main -s ActivityManager:E"))
    if anr:
        raise Failed(anr.group())


def nodes():
    """What is on screen now; empty if the screen could not be read, never an earlier dump."""
    sh("rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml", check=False)
    try:
        return list(ET.fromstring(adb("exec-out", "cat", "/data/local/tmp/ui.xml", check=False)).iter("node"))
    except ET.ParseError:
        return []


def label(n):
    return n.get("text") or n.get("content-desc") or ""


def find(text, scroll=False):
    """Kvick's first element whose text matches (a regular expression), once it shows; scrolls down for it if asked."""
    for attempt in range(15):
        check_crash()
        seen = [n for n in nodes() if n.get("package") == PKG]
        for n in seen:
            if re.search(text, label(n)):
                return n
        if scroll and attempt >= 2:
            sh("input swipe 540 1100 540 600 300")
        time.sleep(1)
    raise Failed(f"No {text!r} in Kvick, only {[label(n) for n in seen if label(n)]}")


def tap(text):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", find(text, scroll=True).get("bounds")))
    sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(1)


def type_text(text):
    """Types into the field with focus, as the keyboard would."""
    for _ in range(15):
        check_crash()
        if any(n.get("focused") == "true" and "EditText" in n.get("class", "") for n in nodes() if n.get("package") == PKG):
            sh("input text '" + text.replace(" ", "%s") + "'")
            return
        time.sleep(1)
    raise Failed("No text field has focus")


def start(activity, args="", stop=True):
    """Starts an activity, cold unless told otherwise, and returns the milliseconds to its first frame."""
    if stop:
        sh(f"am force-stop {PKG}")
    out = sh(f"am start -W -n {PKG}/{CODE}.{activity} {args}")
    ms = re.search(r"TotalTime: (\d+)", out)
    if "Error" in out or not ms:
        raise Failed(f"{activity} {args} did not start:\n{out}")
    check_crash()
    return int(ms.group(1))


def box(action, extra=""):
    return start("LaunchActivity", f"-a {ACTION}{action} {extra}")


def step(name):
    print("·", name, flush=True)


def smoke():
    sh("logcat -b all -c")
    adb("install", APK)
    if "DEBUGGABLE" in sh(f"dumpsys package {PKG}"):
        raise Failed("This is a debug build")

    step("first start: MAIN opens the settings")
    box("MAIN", "-c android.intent.category.LAUNCHER")
    find("^Your rules$", scroll=True)

    step("the rule editor: a command, checked as it is typed")
    tap("^Your rules$")
    find("^Shortcuts$")
    # The second "+ Add" is the commands'; the first is the shortcuts'.
    adds = [n for n in nodes() if label(n) == "+ Add"]
    if len(adds) != 2:
        raise Failed(f"Expected two '+ Add', got {len(adds)}")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", adds[1].get("bounds")))
    sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    find("^New command$")
    tap("^Trigger$")
    type_text("yt")
    find("Replaces the default trigger")

    step("the rule editor: a shortcut, saved")
    start("SettingsActivity")
    tap("^Your rules$")
    tap(r"^\+ Add$")
    find("^New shortcut$")
    tap("^Name$")
    type_text("smoke")
    tap("^Opens$")
    type_text("example.com/smoke")
    tap("^Save$")
    find("^Shortcuts$")
    find("^smoke$")

    step("MAIN: the saved shortcut, after a restart")
    box("MAIN", "-c android.intent.category.LAUNCHER")
    type_text("smoke")
    find(r"^example\.com/smoke$")  # The list leaves out https://.

    step("ASSIST: type a command of a pack")
    box("ASSIST")
    type_text("w typesetting")
    find(r"wikipedia\.org/w/index\.php\?search=typesetting")
    # For a screen reader: the first row has one name, title and description, and the settings button is not "⚙".
    find(r"wikipedia\.org/w/index\.php\?search=typesetting, .+")
    find("^Kvick settings$")

    step("TEMP talkback")
    print(sh("pm list packages | grep -iE 'talkback|accessib|marvin|tts'; dumpsys accessibility | grep -iE 'installed|label|service' | cut -c1-300", check=False))
    svc = re.search(r"com\.google\.android\.marvin\.talkback/[\w.$]*TalkBackService", sh("dumpsys package com.google.android.marvin.talkback", check=False))
    svc = svc.group() if svc else "com.android.systemui.accessibility.accessibilitymenu/.AccessibilityMenuService"
    print("SVC", svc)
    sh(f"settings put secure enabled_accessibility_services {svc}; settings put secure accessibility_enabled 1", check=False)
    sh("setprop log.tag.talkback VERBOSE; setprop log.tag VERBOSE", check=False)
    time.sleep(8)
    sh("dumpsys accessibility | head -60")
    box("ASSIST")
    time.sleep(5)
    sh("logcat -c")
    sh("input text w%skotlin", check=False)
    time.sleep(8)
    for l in sh("logcat -d", check=False).splitlines():
        if re.search(r"talkback|Enter runs|TYPE_WINDOW_CONTENT|SpeechC|utterance", l, re.I):
            print("EV", l[:700])
    (OUT / "tb").parent.mkdir(exist_ok=True, parents=True)
    sh("settings put secure enabled_accessibility_services ''; settings put secure accessibility_enabled 0", check=False)
    time.sleep(3)

    step("PROCESS_TEXT, SEND and WEB_SEARCH: opened with text")
    box("PROCESS_TEXT", f"-t text/plain --es {ACTION.replace('action', 'extra')}PROCESS_TEXT '5 km to mi'")
    find(r"3\.1068")
    box("SEND", f"-t text/plain --es {ACTION.replace('action', 'extra')}TEXT '10 km to mi'")
    find(r"6\.2137")
    box("WEB_SEARCH", "--es query '20 km to mi'")
    find(r"12\.427")

    step("opened again with text while it is running")
    start("LaunchActivity", f"-a {ACTION}WEB_SEARCH --es query '30 km to mi'", stop=False)
    find(r"18\.641")

    step("Enter runs a command, and it is remembered")
    box("ASSIST")
    type_text("s battery")
    find("(?i)^battery")
    sh("input keyevent ENTER")
    for _ in range(15):
        check_crash()
        if (seen := nodes()) and not any(n.get("package") == PKG for n in seen):
            break
        time.sleep(1)
    else:
        raise Failed("Enter did not open the battery settings")
    time.sleep(2)  # The history is written after the box has closed.
    box("ASSIST")
    find("(?i)^battery")

    times = [box("ASSIST") for _ in range(STARTS)]
    line = f"{pathlib.Path(APK).name}: assistant entry, cold start to first frame, median {statistics.median(times):.0f} ms {times}"
    print(line)
    if summary := os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(summary, "a") as f:
            f.write(line + "\n\n")
    time.sleep(2)
    check_crash()

    step("files from an earlier version, and one that is damaged")
    # Root, which the emulator allows, to write the app's files; written in place, so they stay the app's.
    sh(f"am force-stop {PKG}")
    adb("root")
    adb("wait-for-device")
    files = f"/data/data/{PKG}/files"
    old = ('{"entries":{"https://example.com/old":{"target":{"type":"io.github.hexagon.kvick.core.Target.Open",'
           '"uri":"https://example.com/old"},"title":"Old","subtitle":"example.com/old","times":[1],"inputs":["zz old"]},'
           '"x":{"target":{"type":"gone"},"title":"","subtitle":""}}}')
    sh(f"echo '{old}' > {files}/usage.json; echo '{{\"onboarded\":tr' > {files}/settings.json")
    start("SettingsActivity")
    find("^Some saved data could not be read$")
    find(r"as settings\.json\.bad\.")
    tap("^OK$")
    start("SettingsActivity")
    find("^Your rules$", scroll=True)
    if any(label(n) == "Some saved data could not be read" for n in nodes()):
        raise Failed("The message came back after OK")
    if '"onboarded":tr' not in sh(f"cat {files}/settings.json.bad"):
        raise Failed("The damaged file was not kept")
    box("ASSIST")
    type_text("zz old")
    find(r"^(Old|example\.com/old)$")
    sh(f"am force-stop {PKG}")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    try:
        smoke()
    except (Failed, subprocess.TimeoutExpired) as e:
        print(f"FAILED: {e}", flush=True)
        for name, args in (("screen.png", ("exec-out", "screencap", "-p")),
                           ("screen.xml", ("exec-out", "cat", "/data/local/tmp/ui.xml")), ("log.txt", ("logcat", "-d", "-b", "all"))):
            try:
                (OUT / name).write_bytes(adb(*args, check=False))
            except subprocess.TimeoutExpired:
                print("No", name)
        sys.exit(1)
    adb("uninstall", PKG)  # The other flavor has the same app id.
    print("ok")


main()
