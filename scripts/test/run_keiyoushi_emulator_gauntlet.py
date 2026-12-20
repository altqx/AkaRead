#!/usr/bin/env python3
"""
End-to-end Android emulator test gauntlet against real Keiyoushi extensions across
all major extension archetypes (tachiyomix 1.7, multi-lang SourceFactory, JSON API,
Jsoup ParsedHttpSource, ConfigurableSource preferences, encrypted/descrambled images,
Webtoon long-strip, Recents tabs, Library pull-to-update notifications, and Reader).
"""
import argparse
import glob
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from verify_keiyoushi_abi import DEFAULT_PACKAGES, download_keiyoushi_apks

KEIYOUSHI_REPO_PB = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
KEIYOUSHI_SIGNING_KEY = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"
APP_PKG = "app.akaread.debug"
MAIN_ACTIVITY = f"{APP_PKG}/app.akaread.ui.main.MainActivity"

SOURCES_TO_EXERCISE = [
    "Comix",
    "Weeb Central",
    "MangaDex",
    "Webtoons.com",
    "MANGA Plus",
    "MangaKatana",
    "Asura Scans",
    "Dynasty",
]

CRASH_MARKERS = (
    "FATAL EXCEPTION",
    "GlobalExceptionHandler",
    "NoSuchFieldError",
    "NoSuchMethodError",
    "AbstractMethodError",
    "IllegalArgumentException: Key",
    "CalledFromWrongThreadException",
    "UninitializedPropertyAccessException",
    "SIGSEGV",
)


def make_adb(adb_bin: str, serial: str):
    def adb(*args, check=True, timeout=60):
        return subprocess.run(
            [adb_bin, "-s", serial, *args],
            capture_output=True,
            text=True,
            errors="replace",
            check=check,
            timeout=timeout,
        )
    return adb


def dump_ui(adb):
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    xml_txt = adb("shell", "cat", "/sdcard/ui.xml", check=False).stdout
    try:
        return ET.fromstring(xml_txt)
    except Exception:
        return None


def find_node(root, text=None, text_contains=None, desc=None):
    if root is None:
        return None
    parent_map = {child: parent for parent in root.iter("node") for child in parent}
    for n in root.iter("node"):
        t = n.attrib.get("text", "")
        d = n.attrib.get("content-desc", "")
        matched = (
            (text is not None and t == text)
            or (text_contains is not None and text_contains.lower() in t.lower())
            or (desc is not None and desc.lower() in d.lower())
        )
        if matched:
            cur = n
            while cur is not None and cur.attrib.get("clickable") != "true":
                nxt = parent_map.get(cur)
                if nxt is None or nxt.attrib.get("bounds") in (None, "[0,0][1080,2340]"):
                    break
                cur = nxt
            return cur if cur.attrib.get("clickable") == "true" else n
    return None


def tap_node(adb, node):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib["bounds"])
    x = (int(m.group(1)) + int(m.group(3))) // 2
    y = (int(m.group(2)) + int(m.group(4))) // 2
    adb("shell", "input", "tap", str(x), str(y), check=False)
    return (x, y)


def tap_text(adb, text=None, text_contains=None, desc=None, wait=1.5):
    root = dump_ui(adb)
    n = find_node(root, text=text, text_contains=text_contains, desc=desc)
    if n is None:
        return None
    pos = tap_node(adb, n)
    time.sleep(wait)
    return pos


def list_texts(root, limit=30):
    if root is None:
        return []
    out = []
    for n in root.iter("node"):
        t = n.attrib.get("text", "").strip()
        if t and t not in out:
            out.append(t)
    return out[:limit]


def ensure_on_browse(adb) -> bool:
    for _ in range(10):
        root = dump_ui(adb)
        if any(
            find_node(root, text=label) is not None
            for label in ("Global search…", "Local source", "Extensions")
        ):
            return True
        b = find_node(root, text="Browse")
        if b is not None and find_node(root, text="Library") is not None:
            tap_node(adb, b)
            time.sleep(1.8)
        else:
            adb("shell", "input", "keyevent", "4", check=False)
            time.sleep(1.2)
    adb("shell", "am", "start", "-n", MAIN_ACTIVITY, check=False)
    time.sleep(2.0)
    root = dump_ui(adb)
    b = find_node(root, text="Browse")
    if b is not None:
        tap_node(adb, b)
        time.sleep(1.8)
    root = dump_ui(adb)
    return any(
        find_node(root, text=label) is not None
        for label in ("Global search…", "Local source", "Extensions")
    )


def configure_keiyoushi_repo(adb):
    adb("shell", "am", "force-stop", APP_PKG, check=False)
    prefs_res = adb("shell", "run-as", APP_PKG, "cat", f"shared_prefs/{APP_PKG}_preferences.xml", check=False)
    tree = ET.fromstring(prefs_res.stdout) if prefs_res.stdout.strip().startswith("<") else ET.Element("map")

    def set_str(name, val):
        for el in list(tree.findall("string")):
            if el.attrib.get("name") == name:
                tree.remove(el)
        el = ET.SubElement(tree, "string", {"name": name})
        el.text = val

    def set_set(name, vals):
        for el in list(tree.findall("set")):
            if el.attrib.get("name") == name:
                tree.remove(el)
        s = ET.SubElement(tree, "set", {"name": name})
        for v in vals:
            ET.SubElement(s, "string").text = v

    set_set("extension_repos", [KEIYOUSHI_REPO_PB])
    meta = {
        KEIYOUSHI_REPO_PB: {
            "name": "Keiyoushi",
            "website": "https://keiyoushi.github.io",
            "discordUrl": "https://discord.gg/3FbCpdKbdY",
            "signingKey": KEIYOUSHI_SIGNING_KEY,
        }
    }
    set_str("extension_repo_metadata", json.dumps(meta))
    tmp_prefs = "/tmp/akaread_keiyoushi_gauntlet_prefs.xml"
    ET.ElementTree(tree).write(tmp_prefs, encoding="utf-8", xml_declaration=True)
    adb("push", tmp_prefs, "/data/local/tmp/akaread_keiyoushi_gauntlet_prefs.xml")
    adb("shell", "run-as", APP_PKG, "mkdir", "-p", "shared_prefs", check=False)
    adb("shell", "run-as", APP_PKG, "cp", "/data/local/tmp/akaread_keiyoushi_gauntlet_prefs.xml", f"shared_prefs/{APP_PKG}_preferences.xml")


def main() -> int:
    parser = argparse.ArgumentParser(description="Run live Keiyoushi extension gauntlet on Android emulator.")
    parser.add_argument("--app-apk", default="app/build/outputs/apk/dev/debug/app-dev-x86_64-debug.apk")
    parser.add_argument("--avd", default="akaread35")
    parser.add_argument("--port", type=int, default=5554)
    parser.add_argument(
        "--sdk-root",
        default=os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME") or "/home/altq/.cache/akaread-test/sdk",
    )
    parser.add_argument("--cache-dir", default=os.path.join("build", "keiyoushi-test-cache"))
    parser.add_argument("--apk-dir", help="Use an existing directory of Keiyoushi .apk files")
    args = parser.parse_args()

    adb_bin = os.path.join(args.sdk_root, "platform-tools", "adb")
    emu_bin = os.path.join(args.sdk_root, "emulator", "emulator")
    serial = f"emulator-{args.port}"
    adb = make_adb(adb_bin, serial)

    ext_apks = sorted(glob.glob(os.path.join(args.apk_dir, "*.apk"))) if args.apk_dir else download_keiyoushi_apks(args.cache_dir, DEFAULT_PACKAGES)
    emu_proc = subprocess.Popen(
        [emu_bin, "-avd", args.avd, "-no-window", "-no-audio", "-no-boot-anim", "-gpu", "swiftshader_indirect", "-port", str(args.port)],
        stdout=open(f"/tmp/{args.avd}_gauntlet.log", "w"),
        stderr=subprocess.STDOUT,
    )

    try:
        adb("wait-for-device", timeout=90)
        for _ in range(60):
            if adb("shell", "getprop", "sys.boot_completed", check=False).stdout.strip() == "1":
                break
            time.sleep(2)
        time.sleep(2)
        adb("shell", "wm", "dismiss-keyguard", check=False)

        print("1. Installing AkaRead APK and real Keiyoushi extension APKs...")
        print("   App:", adb("install", "-r", args.app_apk, timeout=120).stdout.strip().replace("\n", " "))
        installed_pkgs = adb("shell", "pm", "list", "packages", "eu.kanade.tachiyomi.extension", check=False).stdout
        for apk in ext_apks:
            slug = os.path.basename(apk).split("-v")[0].replace("tachiyomi-", "")
            if slug not in installed_pkgs:
                adb("install", "-r", apk, timeout=60, check=False)
        cnt = len([l for l in adb("shell", "pm", "list", "packages", "eu.kanade.tachiyomi.extension", check=False).stdout.splitlines() if l.strip()])
        print(f"   Installed Keiyoushi extension APKs: {cnt}")
        adb("shell", "pm", "grant", APP_PKG, "android.permission.POST_NOTIFICATIONS", check=False)

        print("2. Configuring Keiyoushi v2 index.pb repo and signing key metadata...")
        configure_keiyoushi_repo(adb)

        print("3. Launching AkaRead and navigating to Browse...")
        adb("logcat", "-c", check=False)
        adb("shell", "am", "start", "-n", MAIN_ACTIVITY, check=False)
        time.sleep(5)
        assert ensure_on_browse(adb), f"Failed to reach Browse tab: {list_texts(dump_ui(adb), 20)}"

        startup_log = adb("logcat", "-d", check=False).stdout
        untrusted = [l for l in startup_log.splitlines() if "isn't trusted" in l]
        print(f"   Untrusted warnings: {len(untrusted)} (expected 0)")
        print("   Browse texts:", list_texts(dump_ui(adb), 25))

        print("4. Exercising real Keiyoushi sources (Browse -> MangaDetails -> Reader + Space key)...")
        tested, details_opened, reader_opened = [], [], []
        for src_name in SOURCES_TO_EXERCISE:
            ensure_on_browse(adb)
            for _ in range(2):
                adb("shell", "input", "swipe", "540", "700", "540", "1900", "220", check=False)
                time.sleep(0.25)
            node = None
            for _ in range(5):
                b_root = dump_ui(adb)
                node = find_node(b_root, text=src_name)
                if node is None:
                    node = find_node(b_root, text_contains=src_name)
                if node is not None:
                    break
                adb("shell", "input", "swipe", "540", "1750", "540", "650", "280", check=False)
                time.sleep(0.5)
            if node is None:
                print(f"   SKIP {src_name}")
                continue
            print(f"   -> {src_name} ({node.attrib.get('text')})")
            tap_node(adb, node)
            time.sleep(4.5)
            s_texts = list_texts(dump_ui(adb), 15)
            print(f"      BrowseSource: {s_texts[:8]}")
            tested.append(src_name)

            adb("shell", "input", "tap", "270", "820", check=False)
            time.sleep(4.5)
            m_root = dump_ui(adb)
            m_texts = list_texts(m_root, 20)
            print(f"      MangaDetails: {m_texts[:10]}")
            if any(t in ("Add to library", "In library", "About this manga") or "chapter" in t.lower() for t in m_texts):
                details_opened.append(src_name)

            ch_node = next(
                (
                    n
                    for token in ("Ch.", "Chapter ", "Ep.", "Episode", "#")
                    if (n := find_node(m_root, text_contains=token)) is not None
                ),
                None,
            )
            if ch_node is None:
                adb("shell", "input", "swipe", "540", "1600", "540", "800", "280", check=False)
                time.sleep(0.7)
                m_root = dump_ui(adb)
                ch_node = next(
                    (
                        n
                        for token in ("Ch.", "Chapter ", "Ep.", "Episode", "#")
                        if (n := find_node(m_root, text_contains=token)) is not None
                    ),
                    None,
                )
            if ch_node is not None:
                print(f"      -> Reader: {ch_node.attrib.get('text')}")
                tap_node(adb, ch_node)
                time.sleep(4.5)
                focus = adb("shell", "dumpsys", "window", check=False).stdout
                cur_focus = [l.strip() for l in focus.splitlines() if "mCurrentFocus=" in l]
                if any("ReaderActivity" in f for f in cur_focus):
                    reader_opened.append(src_name)
                    adb("shell", "input", "keyevent", "62", check=False)
                    time.sleep(0.5)
                adb("shell", "input", "keyevent", "4", check=False)
                time.sleep(1.2)

        print("5. Testing MangaDex Extension Details / ConfigurableSource Preferences...")
        ensure_on_browse(adb)
        if tap_text(adb, text="Extensions", wait=2.5):
            if tap_text(adb, text="MangaDex", wait=2.5):
                print("   MangaDex Prefs:", list_texts(dump_ui(adb), 20)[:15])
                adb("shell", "input", "keyevent", "4", check=False)
                time.sleep(1.0)
            adb("shell", "input", "keyevent", "4", check=False)
            time.sleep(0.8)

        print("6. Testing Recents tabs and Library pull-to-update notification...")
        ensure_on_browse(adb)
        assert tap_text(adb, text="Recents", wait=1.5)
        r_texts = list_texts(dump_ui(adb), 20)
        print("   Recents:", [t for t in r_texts if t in ("Recents", "Grouped", "All", "History", "Updates")])
        assert tap_text(adb, text="Library", wait=1.5)
        adb("shell", "input", "swipe", "540", "700", "540", "1600", "350", check=False)
        time.sleep(1.5)
        notifs = adb("shell", "dumpsys", "notification", "--noredact", check=False).stdout
        notif_hits = [l.strip() for l in notifs.splitlines() if f"pkg={APP_PKG}" in l]
        print(f"   NotificationRecords: {len(notif_hits)}")

        print("7. Auditing logcat for crashes/fatals...")
        full_log = adb("logcat", "-d", check=False).stdout
        crashes = [l for l in full_log.splitlines() if any(k in l for k in CRASH_MARKERS)]
        print(f"   TESTED SOURCES ({len(tested)}): {tested}")
        print(f"   DETAILS OPENED ({len(details_opened)}): {details_opened}")
        print(f"   READER OPENED  ({len(reader_opened)}): {reader_opened}")
        print(f"   CRASH COUNT = {len(crashes)}")
        for c in crashes[:25]:
            print("   !!", c)
        return 1 if (crashes or untrusted or not tested) else 0
    finally:
        adb("emu", "kill", check=False)
        try:
            emu_proc.wait(timeout=15)
        except Exception:
            emu_proc.kill()


if __name__ == "__main__":
    sys.exit(main())
