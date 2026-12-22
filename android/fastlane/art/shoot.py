#!/usr/bin/env python3
"""Screenshots of the real app on an emulator, for the store pages: python3 android/fastlane/art/shoot.py <apk> <out>

Needs a running emulator (see .github/workflows/screenshots.yml) and a debug build, whose private files are seeded
with neutral example data below: no one's own history, rules or apps. frame.js then adds the captions.
"""
import json
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], pathlib.Path(sys.argv[2])
PKG = "guru.k56.kvick.debug"
CODE = "io.github.hexagon.kvick"

SETTINGS = {"onboarded": True, "useModel": False, "values": {"github_owner": "hexagon"}}
REPOS = [("croner", "Cron for JavaScript and TypeScript"), ("croner-py", "Croner for Python"),
         ("croner-rust", "Croner for Rust"), ("kvick", "Command launcher for Android"),
         ("kvick-rules", "Rule packs for Kvick"), ("kvick-site", "kvick.56k.guru")]
RULES = """[alias]
news = "https://news.ycombinator.com"
py = "https://docs.python.org/3/"

[[rule]]
trigger = "so"
args = "q..."
open = "https://stackoverflow.com/search?q={q|join:+}"
description = "Search Stack Overflow"
examples = [{ input = "so compose state", open = "https://stackoverflow.com/search?q=compose+state" }]

[[rule]]
trigger = "osm"
args = "q..."
open = "https://www.openstreetmap.org/search?query={q|join:+}"
description = "Search OpenStreetMap"
examples = [{ input = "osm stockholm", open = "https://www.openstreetmap.org/search?query=stockholm" }]
"""

PACKS = [p.stem for p in (pathlib.Path(__file__).parents[3] / "rules/packs").glob("*.toml")]
BAR = """[[rule]]
trigger = "gh"
args = "repo"
open = "https://github.com/hexagon/{repo}"
examples = [{ input = "gh croner", open = "https://github.com/hexagon/croner" }]
"""


def adb(*args, data=None, check=True):
    p = subprocess.run(["adb", *args], input=data, capture_output=True, timeout=120)
    if check and p.returncode:
        raise SystemExit(f"adb {args}: {p.stdout.decode()} {p.stderr.decode()}")
    return p.stdout


def sh(command, **kw):
    return adb("shell", command, **kw).decode()


def seed(name, text):
    adb("shell", f"run-as {PKG} sh -c 'mkdir -p files && cat > files/{name}'", data=text.encode())


def nodes():
    sh("uiautomator dump /data/local/tmp/ui.xml", check=False)
    return list(ET.fromstring(adb("exec-out", "cat", "/data/local/tmp/ui.xml")).iter("node"))


def tap(text):
    """Taps the element with this text (a regular expression), once it shows."""
    for _ in range(10):
        for n in nodes():
            if re.fullmatch(text, n.get("text") or n.get("content-desc") or "", re.I):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                time.sleep(2)
                return
        time.sleep(1)
    shot("failed")
    raise SystemExit(f"No {text!r} on screen: {[n.get('text') for n in nodes() if n.get('text')]}")


def shot(name):
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))
    print("shot", name)


def box(text):
    """The input box over the home screen, with this typed."""
    sh("input keyevent HOME")
    time.sleep(2)
    sh(f"am start -W -n {PKG}/{CODE}.LaunchActivity -a android.intent.action.PROCESS_TEXT -t text/plain "
       f"--es android.intent.extra.PROCESS_TEXT '{text}'")
    time.sleep(5)
    crash = sh("logcat -d -b crash")
    if PKG in crash:
        raise SystemExit("Kvick crashed:\n" + crash)
    sh("input keyevent MOVE_END")
    time.sleep(1)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    adb("install", "-r", APK)
    sh(f"am force-stop {PKG}")
    seed("settings.json", json.dumps(SETTINGS))
    seed("repo-index.json", json.dumps({"updated": int(time.time() * 1000),
         "repos": [{"owner": "hexagon", "name": n, "description": d} for n, d in REPOS]}))
    seed("rules.toml", RULES)

    sh("cmd uimode night yes")
    # A clean status bar, as Google Play asks: full battery and signal, no notifications.
    sh("settings put global sysui_demo_allowed 1")
    demo = "am broadcast -a com.android.systemui.demo -e command "
    for c in ("enter", "clock -e hhmm 0930", "battery -e level 100 -e plugged false",
              "network -e wifi show -e level 4 -e fully true", "network -e mobile hide",
              "network -e satellite hide",
              "notifications -e visible false"):
        sh(demo + c)

    box("")  # The first opening loads the rules and shows the keyboard's own introduction, if any.
    box("gh cr p")
    shot("1-github")
    box("a 7:30")
    shot("2-alarm")
    box("5 km to mi")
    shot("3-answer")
    box("cal")
    shot("4-apps")

    sh(f"am start -W -n {PKG}/{CODE}.SettingsActivity")
    time.sleep(3)
    tap("Your rules")
    shot("5-rules")

    # The bar shows a random command; with this as the only one, it is always the same.
    sh(f"am force-stop {PKG}")
    seed("settings.json", json.dumps({**SETTINGS, "disabledPacks": PACKS}))
    seed("rules.toml", BAR)
    sh(f"am start -W -n {PKG}/{CODE}.SettingsActivity")
    time.sleep(3)
    # A lower screen, so there is less empty home screen between the bar and the dock.
    sh("wm size 1080x1500")
    time.sleep(5)
    tap("Opening Kvick")
    tap("Add the search bar to the home screen")
    tap("Add( to home screen| automatically)?")
    # The launcher frames a new widget, to resize it, until something else is touched.
    for key in ("HOME", "APP_SWITCH", "HOME"):
        sh(f"input keyevent {key}")
        time.sleep(3)
    shot("6-home")


main()
