#!/usr/bin/env python3
# Takes the app's screenshots on a running emulator (screenshots.yaml): installs the APK, starts
# the stand-in server (standin.py) on this computer and announces it on the emulator's network
# (announce.go), then opens each screen the way a person would and saves a picture of it.
#
#   python3 scripts/screenshots/take.py <APK or its folder> <announce, built> <output folder>
#
# Pictures: servers.png (the first screen), channels.png (a server's channels), listening.png
# (playing the Spanish channel, with its live text when the app has it). What went on is in
# <output folder>/logs.

import glob
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree

PACKAGE = "com.nathandsanta.openpres.translation"
NAME = "Main hall"
PORT = 8787
# The computer the emulator runs on, as the emulator sees it.
SERVER = f"http://10.0.2.2:{PORT}"
HERE = os.path.dirname(os.path.abspath(__file__))


def adb(*args, check=True):
    # The log holds bytes that aren't text.
    return subprocess.run(["adb", *args], check=check, capture_output=True, text=True, errors="replace").stdout


def shell(command, check=True):
    return adb("shell", command, check=check)


def shot(out, name):
    tidy()
    picture = subprocess.run(["adb", "exec-out", "screencap", "-p"], check=True, capture_output=True).stdout
    with open(os.path.join(out, name + ".png"), "wb") as f:
        f.write(picture)
    print("took", name, flush=True)


def find(text, seconds):
    """The centre of the view showing `text` on screen, or None if it doesn't show up in time.
    It reads the screen with uiautomator, which needs the screen to be still: not while a
    channel plays (its bars move)."""
    deadline = time.time() + seconds
    while time.time() < deadline:
        dumped = shell("uiautomator dump /sdcard/ui.xml", check=False)
        if "dumped" not in dumped:
            print("uiautomator:", dumped.strip(), flush=True)
        dump = shell("cat /sdcard/ui.xml", check=False)
        try:
            root = ElementTree.fromstring(dump[dump.find("<"):])
        except ElementTree.ParseError:
            root = None
        for node in root.iter("node") if root is not None else []:
            if node.get("text") == text:
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
                return (x1 + x2) // 2, (y1 + y2) // 2
        calm()
        time.sleep(1)
    return None


def calm():
    """No launcher (in the background, it may not respond in time and show a box over the app)
    and no other box."""
    for launcher in ["com.google.android.apps.nexuslauncher", "com.android.launcher3"]:
        shell(f"am force-stop {launcher}", check=False)
    shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS", check=False)


def tidy():
    """Before each picture: calm, and a tidy status bar: the same time, full battery and Wi-Fi,
    no notifications."""
    calm()
    for command in [
        "-e command enter",
        "-e command clock -e hhmm 1030",
        "-e command battery -e level 100 -e plugged false",
        "-e command network -e wifi show -e level 4 -e fully true",
        "-e command network -e mobile hide",
        "-e command notifications -e visible false",
    ]:
        shell(f"am broadcast -a com.android.systemui.demo {command}", check=False)
    time.sleep(1)


def tap(point):
    shell(f"input tap {point[0]} {point[1]}")


def main():
    apk, announce, out = sys.argv[1:4]
    if os.path.isdir(apk):
        apk = sorted(glob.glob(os.path.join(apk, "*.apk")))[0]
    logs = os.path.join(out, "logs")
    os.makedirs(logs, exist_ok=True)

    # Root starts any of the app's screens and runs the announcer on the port mDNS uses.
    adb("root", check=False)
    time.sleep(2)
    adb("wait-for-device")
    shell("settings put global sysui_demo_allowed 1")
    # No "isn't responding" boxes: the emulator is slow to start, and its launcher shows one.
    shell("settings put global hide_error_dialogs 1")
    # -g: its permissions granted (the notification while playing), so no question covers it.
    adb("install", "-r", "-g", apk)

    standin = subprocess.Popen(
        [sys.executable, os.path.join(HERE, "standin.py"), str(PORT)],
        stdout=open(os.path.join(logs, "standin.log"), "w"), stderr=subprocess.STDOUT,
    )
    adb("push", announce, "/data/local/tmp/announce")
    shell("chmod 755 /data/local/tmp/announce")
    announcer = subprocess.Popen(
        ["adb", "shell", f"/data/local/tmp/announce '{NAME}' 10.0.2.2 {PORT}"],
        stdout=open(os.path.join(logs, "announce.log"), "w"), stderr=subprocess.STDOUT,
    )
    try:
        time.sleep(2)
        tidy()
        shell(f"am start -W -n {PACKAGE}/.MainActivity")
        row = find(NAME, 60)
        if row is None:
            print("the stand-in server wasn't found on the network: opening its address", flush=True)
        time.sleep(1)
        shot(out, "servers")

        if row is not None:
            tap(row)
        else:
            shell(f"am start -W -n {PACKAGE}/.ListenActivity --es address {SERVER}")
        channel = find("Español", 20)
        time.sleep(1)
        shot(out, "channels")

        if channel is not None:
            tap(channel)
        else:
            shell(f"am start-foreground-service -n {PACKAGE}/.ListenService --es server {SERVER} --es language es --es name Español")
        time.sleep(8)
        shot(out, "listening")
    finally:
        with open(os.path.join(logs, "logcat.txt"), "w") as f:
            f.write(adb("logcat", "-d", check=False))
        announcer.terminate()
        standin.terminate()
        shell("pkill -f /data/local/tmp/announce", check=False)


if __name__ == "__main__":
    main()
