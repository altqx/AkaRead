#!/usr/bin/env python3
"""
End-to-end Android emulator test gauntlet against real Keiyoushi extensions across
all major extension archetypes (tachiyomix 1.7, multi-lang SourceFactory, JSON API,
Jsoup ParsedHttpSource, ConfigurableSource preferences, encrypted/descrambled images,
Webtoon long-strip, Recents tabs, Library pull-to-update notifications, and Reader).
"""
import argparse
import json
import os
import re
import subprocess  # nosec B404
import sys
import tempfile
import time
import xml.etree.ElementTree as element_tree  # nosec B405

from verify_keiyoushi_abi import add_common_cli_args, resolve_extension_apks

KEIYOUSHI_REPO_PB = (
    "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
)
KEIYOUSHI_SIGNING_KEY = (
    "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"
)
APP_PKG = "app.akaread.debug"
MAIN_ACTIVITY = f"{APP_PKG}/app.akaread.ui.main.MainActivity"
AVD_NAME_RE = re.compile(r"^[A-Za-z0-9._-]+$")
CHAPTER_TOKENS = ("Ch.", "Chapter ", "Ep.", "Episode", "#")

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


def _parse_safe_xml(raw_xml):
    """Parse XML text after rejecting DTD or entity declarations."""
    if "<!DOCTYPE" in raw_xml or "<!ENTITY" in raw_xml:
        raise ValueError("Refusing XML containing DTD or ENTITY declarations")
    return element_tree.fromstring(raw_xml)  # nosec B314


def make_adb(adb_bin, serial):
    """Create a callable wrapper that executes adb commands against serial."""
    resolved_adb = os.path.realpath(adb_bin)
    if not os.path.isfile(resolved_adb):
        raise FileNotFoundError(f"adb not found: {resolved_adb}")

    def adb(*args, check=True, timeout=60):
        """Run a single adb subcommand against the bound emulator serial."""
        return subprocess.run(  # nosec B603 # nosemgrep
            [resolved_adb, "-s", serial, *args],
            capture_output=True,
            text=True,
            errors="replace",
            check=check,
            timeout=timeout,
        )

    return adb


def dump_ui(adb):
    """Dump the current Android UI hierarchy and return its XML root."""
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    xml_txt = adb("shell", "cat", "/sdcard/ui.xml", check=False).stdout
    try:
        return _parse_safe_xml(xml_txt)
    except (element_tree.ParseError, ValueError):
        return None


def find_node(root, text=None, text_contains=None, desc=None):
    """Find the nearest clickable UI node matching text or content-desc."""
    if root is None:
        return None
    parent_map = {
        child: parent for parent in root.iter("node") for child in parent
    }
    for node in root.iter("node"):
        node_text = node.attrib.get("text", "")
        node_desc = node.attrib.get("content-desc", "")
        matched = (
            (text is not None and node_text == text)
            or (
                text_contains is not None
                and text_contains.lower() in node_text.lower()
            )
            or (desc is not None and desc.lower() in node_desc.lower())
        )
        if matched:
            cur = node
            while cur is not None and cur.attrib.get("clickable") != "true":
                nxt = parent_map.get(cur)
                full_screen = (None, "[0,0][1080,2340]")
                if nxt is None or nxt.attrib.get("bounds") in full_screen:
                    break
                cur = nxt
            return cur if cur.attrib.get("clickable") == "true" else node
    return None


def tap_node(adb, node):
    """Tap the center coordinate of a UI hierarchy node."""
    match = re.match(
        r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib["bounds"]
    )
    tap_x = (int(match.group(1)) + int(match.group(3))) // 2
    tap_y = (int(match.group(2)) + int(match.group(4))) // 2
    adb("shell", "input", "tap", str(tap_x), str(tap_y), check=False)
    return (tap_x, tap_y)


def tap_text(adb, text=None, text_contains=None, desc=None, wait=1.5):
    """Locate a UI node by label, tap it, and wait for UI settlement."""
    root = dump_ui(adb)
    node = find_node(root, text=text, text_contains=text_contains, desc=desc)
    if node is None:
        return None
    pos = tap_node(adb, node)
    time.sleep(wait)
    return pos


def list_texts(root, limit=30):
    """Collect up to limit distinct non-empty text strings from a UI tree."""
    if root is None:
        return []
    out = []
    for node in root.iter("node"):
        node_text = node.attrib.get("text", "").strip()
        if node_text and node_text not in out:
            out.append(node_text)
    return out[:limit]


def ensure_on_browse(adb):
    """Navigate back to or launch the Browse tab and report success."""
    browse_labels = ("Global search\u2026", "Local source", "Extensions")
    for _ in range(10):
        root = dump_ui(adb)
        if any(find_node(root, text=label) is not None for label in browse_labels):
            return True
        browse_btn = find_node(root, text="Browse")
        if browse_btn is not None and find_node(root, text="Library") is not None:
            tap_node(adb, browse_btn)
            time.sleep(1.8)
        else:
            adb("shell", "input", "keyevent", "4", check=False)
            time.sleep(1.2)
    adb("shell", "am", "start", "-n", MAIN_ACTIVITY, check=False)
    time.sleep(2.0)
    root = dump_ui(adb)
    browse_btn = find_node(root, text="Browse")
    if browse_btn is not None:
        tap_node(adb, browse_btn)
        time.sleep(1.8)
    root = dump_ui(adb)
    return any(find_node(root, text=label) is not None for label in browse_labels)


def configure_keiyoushi_repo(adb, temp_dir):
    """Inject the Keiyoushi v2 repo and signing key metadata into app preferences."""
    adb("shell", "am", "force-stop", APP_PKG, check=False)
    prefs_path = f"shared_prefs/{APP_PKG}_preferences.xml"
    prefs_res = adb("shell", "run-as", APP_PKG, "cat", prefs_path, check=False)
    if prefs_res.stdout.strip().startswith("<"):
        tree = _parse_safe_xml(prefs_res.stdout)
    else:
        tree = element_tree.Element("map")

    def set_str(name, val):
        """Replace or insert a string preference element."""
        for elem in list(tree.findall("string")):
            if elem.attrib.get("name") == name:
                tree.remove(elem)
        elem = element_tree.SubElement(tree, "string", {"name": name})
        elem.text = val

    def set_set(name, vals):
        """Replace or insert a string-set preference element."""
        for elem in list(tree.findall("set")):
            if elem.attrib.get("name") == name:
                tree.remove(elem)
        set_elem = element_tree.SubElement(tree, "set", {"name": name})
        for val in vals:
            element_tree.SubElement(set_elem, "string").text = val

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
    tmp_prefs = os.path.join(temp_dir, "akaread_keiyoushi_gauntlet_prefs.xml")
    element_tree.ElementTree(tree).write(
        tmp_prefs, encoding="utf-8", xml_declaration=True
    )
    remote_tmp = "/data/local/tmp/akaread_keiyoushi_gauntlet_prefs.xml"
    adb("push", tmp_prefs, remote_tmp)
    adb("shell", "run-as", APP_PKG, "mkdir", "-p", "shared_prefs", check=False)
    adb("shell", "run-as", APP_PKG, "cp", remote_tmp, prefs_path)


def wait_for_boot(adb):
    """Wait until the Android emulator reports sys.boot_completed=1."""
    adb("wait-for-device", timeout=90)
    for _ in range(60):
        booted = adb(
            "shell", "getprop", "sys.boot_completed", check=False
        ).stdout.strip()
        if booted == "1":
            break
        time.sleep(2)
    time.sleep(2)
    adb("shell", "wm", "dismiss-keyguard", check=False)


def install_test_apks(adb, app_apk, ext_apks):
    """Install AkaRead and any missing Keiyoushi extension APKs."""
    print("1. Installing AkaRead APK and real Keiyoushi extension APKs...")
    install_out = (
        adb("install", "-r", app_apk, timeout=120)
        .stdout.strip()
        .replace("\n", " ")
    )
    print("   App:", install_out)
    installed_pkgs = adb(
        "shell", "pm", "list", "packages", "eu.kanade.tachiyomi.extension",
        check=False,
    ).stdout
    for apk in ext_apks:
        slug = os.path.basename(apk).split("-v")[0].replace("tachiyomi-", "")
        if slug not in installed_pkgs:
            adb("install", "-r", apk, timeout=60, check=False)
    pkg_lines = adb(
        "shell", "pm", "list", "packages", "eu.kanade.tachiyomi.extension",
        check=False,
    ).stdout.splitlines()
    count = len([line for line in pkg_lines if line.strip()])
    print(f"   Installed Keiyoushi extension APKs: {count}")
    adb(
        "shell", "pm", "grant", APP_PKG,
        "android.permission.POST_NOTIFICATIONS", check=False,
    )


def find_source_node(adb, src_name):
    """Scroll the Browse sources list to locate a source entry node."""
    ensure_on_browse(adb)
    for _ in range(2):
        adb(
            "shell", "input", "swipe", "540", "700", "540", "1900", "220",
            check=False,
        )
        time.sleep(0.25)
    for _ in range(5):
        browse_root = dump_ui(adb)
        node = find_node(browse_root, text=src_name)
        if node is None:
            node = find_node(browse_root, text_contains=src_name)
        if node is not None:
            return node
        adb(
            "shell", "input", "swipe", "540", "1750", "540", "650", "280",
            check=False,
        )
        time.sleep(0.5)
    return None


def find_chapter_node(root):
    """Find the first visible chapter row node inside Series Details."""
    for token in CHAPTER_TOKENS:
        node = find_node(root, text_contains=token)
        if node is not None:
            return node
    return None


def exercise_single_source(adb, src_name, results):
    """Open one source from Browse, enter Series Details, and open a chapter."""
    node = find_source_node(adb, src_name)
    if node is None:
        print(f"   SKIP {src_name}")
        return
    print(f"   -> {src_name} ({node.attrib.get('text')})")
    tap_node(adb, node)
    time.sleep(4.5)
    print(f"      BrowseSource: {list_texts(dump_ui(adb), 15)[:8]}")
    results["tested"].append(src_name)

    adb("shell", "input", "tap", "270", "820", check=False)
    time.sleep(4.5)
    manga_root = dump_ui(adb)
    manga_texts = list_texts(manga_root, 20)
    print(f"      MangaDetails: {manga_texts[:10]}")
    detail_markers = ("Add to library", "In library", "About this manga")
    has_details = any(
        text in detail_markers or "chapter" in text.lower()
        for text in manga_texts
    )
    if has_details:
        results["details"].append(src_name)

    ch_node = find_chapter_node(manga_root)
    if ch_node is None:
        adb(
            "shell", "input", "swipe", "540", "1600", "540", "800", "280",
            check=False,
        )
        time.sleep(0.7)
        ch_node = find_chapter_node(dump_ui(adb))
    if ch_node is None:
        return

    print(f"      -> Reader: {ch_node.attrib.get('text')}")
    tap_node(adb, ch_node)
    time.sleep(4.5)
    focus = adb("shell", "dumpsys", "window", check=False).stdout
    cur_focus = [
        line.strip() for line in focus.splitlines() if "mCurrentFocus=" in line
    ]
    if any("ReaderActivity" in focus_line for focus_line in cur_focus):
        results["reader"].append(src_name)
        adb("shell", "input", "keyevent", "62", check=False)
        time.sleep(0.5)
    adb("shell", "input", "keyevent", "4", check=False)
    time.sleep(1.2)


def exercise_extensions_and_recents(adb):
    """Verify Extension Details preferences, Recents tabs, and Library refresh."""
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
    if not tap_text(adb, text="Recents", wait=1.5):
        raise RuntimeError("Failed to tap Recents tab")
    recents_labels = ("Recents", "Grouped", "All", "History", "Updates")
    recents_texts = list_texts(dump_ui(adb), 20)
    print("   Recents:", [text for text in recents_texts if text in recents_labels])
    if not tap_text(adb, text="Library", wait=1.5):
        raise RuntimeError("Failed to tap Library tab")
    adb(
        "shell", "input", "swipe", "540", "700", "540", "1600", "350",
        check=False,
    )
    time.sleep(1.5)
    notifs = adb(
        "shell", "dumpsys", "notification", "--noredact", check=False
    ).stdout
    notif_hits = [
        line.strip() for line in notifs.splitlines() if f"pkg={APP_PKG}" in line
    ]
    print(f"   NotificationRecords: {len(notif_hits)}")


def run_gauntlet(adb, app_apk, ext_apks, temp_dir):
    """Execute the full emulator smoke gauntlet and return an exit status code."""
    wait_for_boot(adb)
    install_test_apks(adb, app_apk, ext_apks)

    print("2. Configuring Keiyoushi v2 index.pb repo and signing key metadata...")
    configure_keiyoushi_repo(adb, temp_dir)

    print("3. Launching AkaRead and navigating to Browse...")
    adb("logcat", "-c", check=False)
    adb("shell", "am", "start", "-n", MAIN_ACTIVITY, check=False)
    time.sleep(5)
    if not ensure_on_browse(adb):
        raise RuntimeError(
            f"Failed to reach Browse tab: {list_texts(dump_ui(adb), 20)}"
        )

    startup_log = adb("logcat", "-d", check=False).stdout
    untrusted = [
        line for line in startup_log.splitlines() if "isn't trusted" in line
    ]
    print(f"   Untrusted warnings: {len(untrusted)} (expected 0)")
    print("   Browse texts:", list_texts(dump_ui(adb), 25))

    print("4. Exercising real Keiyoushi sources (Browse -> Details -> Reader)...")
    results = {"tested": [], "details": [], "reader": []}
    for src_name in SOURCES_TO_EXERCISE:
        exercise_single_source(adb, src_name, results)

    exercise_extensions_and_recents(adb)

    print("7. Auditing logcat for crashes/fatals...")
    full_log = adb("logcat", "-d", check=False).stdout
    crashes = [
        line
        for line in full_log.splitlines()
        if any(marker in line for marker in CRASH_MARKERS)
    ]
    print(f"   TESTED SOURCES ({len(results['tested'])}): {results['tested']}")
    print(f"   DETAILS OPENED ({len(results['details'])}): {results['details']}")
    print(f"   READER OPENED  ({len(results['reader'])}): {results['reader']}")
    print(f"   CRASH COUNT = {len(crashes)}")
    for crash in crashes[:25]:
        print("   !!", crash)
    return 1 if (crashes or untrusted or not results["tested"]) else 0


def parse_args():
    """Parse command-line options for the Keiyoushi emulator gauntlet."""
    parser = argparse.ArgumentParser(
        description="Run live Keiyoushi extension gauntlet on Android emulator."
    )
    add_common_cli_args(parser)
    parser.add_argument("--avd", default="akaread35")
    parser.add_argument("--port", type=int, default=5554)
    return parser.parse_args()


def main():
    """Boot the configured AVD, run the gauntlet, and tear down cleanly."""
    args = parse_args()
    if not AVD_NAME_RE.match(args.avd):
        raise ValueError(f"Invalid AVD name: {args.avd}")

    adb_bin = os.path.realpath(
        os.path.join(args.sdk_root, "platform-tools", "adb")
    )
    emu_bin = os.path.realpath(
        os.path.join(args.sdk_root, "emulator", "emulator")
    )
    if not os.path.isfile(emu_bin):
        raise FileNotFoundError(f"emulator not found: {emu_bin}")

    adb = make_adb(adb_bin, f"emulator-{args.port}")
    ext_apks = resolve_extension_apks(args.apk_dir, args.cache_dir)

    with tempfile.TemporaryDirectory(prefix="akaread_gauntlet_") as temp_dir:
        log_path = os.path.join(temp_dir, f"{args.avd}_gauntlet.log")
        emu_cmd = [
            emu_bin, "-avd", args.avd, "-no-window", "-no-audio",
            "-no-boot-anim", "-gpu", "swiftshader_indirect",
            "-port", str(args.port),
        ]
        with open(log_path, "w", encoding="utf-8") as log_file, \
                subprocess.Popen(  # nosec B603 # nosemgrep
                    emu_cmd, stdout=log_file, stderr=subprocess.STDOUT
                ) as emu_proc:
            try:
                return run_gauntlet(adb, args.app_apk, ext_apks, temp_dir)
            finally:
                adb("emu", "kill", check=False)
                try:
                    emu_proc.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    emu_proc.kill()


if __name__ == "__main__":
    sys.exit(main())
