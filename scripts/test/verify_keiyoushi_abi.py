#!/usr/bin/env python3
"""
Pulls real Keiyoushi extension APKs across every extension archetype and verifies
every referenced host class, method signature, and field against an AkaRead APK DEX.
"""
import argparse
import glob
import json
import os
import re
import subprocess
import sys
import urllib.request
from collections import defaultdict

KEIYOUSHI_INDEX_JSON = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json"

DEFAULT_PACKAGES = [
    "eu.kanade.tachiyomi.extension.all.mangadex",
    "eu.kanade.tachiyomi.extension.all.webtoons",
    "eu.kanade.tachiyomi.extension.all.mangaplus",
    "eu.kanade.tachiyomi.extension.en.weebcentral",
    "eu.kanade.tachiyomi.extension.all.mangafire",
    "eu.kanade.tachiyomi.extension.en.mangakatana",
    "eu.kanade.tachiyomi.extension.en.asurascans",
    "eu.kanade.tachiyomi.extension.all.cubari",
    "eu.kanade.tachiyomi.extension.en.dynasty",
    "eu.kanade.tachiyomi.extension.all.nhentaito",
    "eu.kanade.tachiyomi.extension.en.bbato",
    "eu.kanade.tachiyomi.extension.en.comix",
]

HOST_PREFIXES = (
    "Leu/kanade/tachiyomi/",
    "Ltachiyomix/",
    "Luy/kohesive/injekt/",
    "Lapp/cash/quickjs/",
    "Lkotlinx/serialization/",
    "Landroidx/preference/",
    "Lrx/",
    "Lokhttp3/",
    "Lorg/jsoup/",
)


def find_dexdump(sdk_root: str) -> str:
    candidates = sorted(glob.glob(os.path.join(sdk_root, "build-tools", "*", "dexdump")))
    if not candidates:
        raise FileNotFoundError(f"dexdump not found under {sdk_root}/build-tools")
    return candidates[-1]


def download_keiyoushi_apks(cache_dir: str, packages: list[str]) -> list[str]:
    os.makedirs(cache_dir, exist_ok=True)
    index_path = os.path.join(cache_dir, "index.json")
    urllib.request.urlretrieve(KEIYOUSHI_INDEX_JSON, index_path)
    with open(index_path, encoding="utf-8") as f:
        data = json.load(f)
    exts = data["extensionList"]["extensions"]
    by_pkg = {e["packageName"]: e for e in exts}
    apk_dir = os.path.join(cache_dir, "apks")
    os.makedirs(apk_dir, exist_ok=True)
    paths = []
    for pkg in packages:
        entry = by_pkg.get(pkg)
        if not entry:
            print(f"WARN: package not found in Keiyoushi index: {pkg}", file=sys.stderr)
            continue
        url = entry["resources"]["apkUrl"]
        dest = os.path.join(apk_dir, os.path.basename(url))
        if not os.path.exists(dest):
            urllib.request.urlretrieve(url, dest)
        paths.append(dest)
    return paths


def parse_dex_defs(dexdump: str, apk_path: str):
    out = subprocess.check_output([dexdump, "-h", apk_path], text=True, errors="ignore")
    classes = set()
    supers = {}
    ifaces = defaultdict(list)
    methods = defaultdict(set)
    fields = defaultdict(set)
    cur = None
    cur_member = None
    in_fields = False
    in_methods = False
    for line in out.splitlines():
        m = re.match(r"\s*Class descriptor\s*:\s*'([^']+)'", line)
        if m:
            cur = m.group(1)
            classes.add(cur)
            in_fields = in_methods = False
            continue
        if cur is None:
            continue
        m = re.match(r"\s*Superclass\s*:\s*'([^']+)'", line)
        if m:
            supers[cur] = m.group(1)
            continue
        m = re.match(r"\s*#\d+\s*:\s*'([^']+)'", line)
        if m and not in_fields and not in_methods:
            ifaces[cur].append(m.group(1))
            continue
        if "Static fields" in line or "Instance fields" in line:
            in_fields, in_methods = True, False
            continue
        if "Direct methods" in line or "Virtual methods" in line:
            in_fields, in_methods = False, True
            continue
        if in_fields:
            m = re.match(r"\s*name\s*:\s*'([^']+)'", line)
            if m:
                cur_member = m.group(1)
            m = re.match(r"\s*type\s*:\s*'([^']+)'", line)
            if m and cur_member:
                fields[cur].add((cur_member, m.group(1)))
                cur_member = None
        elif in_methods:
            m = re.match(r"\s*name\s*:\s*'([^']+)'", line)
            if m:
                cur_member = m.group(1)
            m = re.match(r"\s*type\s*:\s*'([^']+)'", line)
            if m and cur_member:
                methods[cur].add((cur_member, m.group(1)))
                cur_member = None
    return classes, supers, ifaces, methods, fields


def has_member(cls, name, desc, store, supers, ifaces, visited=None) -> bool:
    if visited is None:
        visited = set()
    if cls in visited or cls is None:
        return False
    visited.add(cls)
    if (name, desc) in store.get(cls, ()):
        return True
    if cls in supers and has_member(supers[cls], name, desc, store, supers, ifaces, visited):
        return True
    for iface in ifaces.get(cls, ()):
        if has_member(iface, name, desc, store, supers, ifaces, visited):
            return True
    return False


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify real Keiyoushi extension APKs against AkaRead DEX ABI.")
    parser.add_argument(
        "--app-apk",
        default="app/build/outputs/apk/dev/debug/app-dev-x86_64-debug.apk",
        help="Path to compiled AkaRead APK",
    )
    parser.add_argument(
        "--sdk-root",
        default=os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME") or "/home/altq/.cache/akaread-test/sdk",
        help="Android SDK root containing build-tools/*/dexdump",
    )
    parser.add_argument(
        "--cache-dir",
        default=os.path.join("build", "keiyoushi-test-cache"),
        help="Directory to cache index.json and downloaded extension APKs",
    )
    parser.add_argument("--apk-dir", help="Use an existing directory of .apk files instead of downloading")
    args = parser.parse_args()

    dexdump = find_dexdump(args.sdk_root)
    if not os.path.exists(args.app_apk):
        print(f"ERROR: App APK not found: {args.app_apk}", file=sys.stderr)
        return 2

    apks = sorted(glob.glob(os.path.join(args.apk_dir, "*.apk"))) if args.apk_dir else download_keiyoushi_apks(args.cache_dir, DEFAULT_PACKAGES)
    if not apks:
        print("ERROR: No extension APKs to verify", file=sys.stderr)
        return 2

    app_classes, app_supers, app_ifaces, app_methods, app_fields = parse_dex_defs(dexdump, args.app_apk)
    print(f"Indexed {len(app_classes)} classes from {args.app_apk}")

    failures = 0
    for apk in apks:
        ext_classes, ext_supers, ext_ifaces, ext_methods, ext_fields = parse_dex_defs(dexdump, apk)
        all_supers = {**app_supers, **ext_supers}
        all_ifaces = defaultdict(list, {k: list(v) for k, v in app_ifaces.items()})
        for k, v in ext_ifaces.items():
            all_ifaces[k].extend(v)
        all_methods = defaultdict(set, {k: set(v) for k, v in app_methods.items()})
        for k, v in ext_methods.items():
            all_methods[k].update(v)
        all_fields = defaultdict(set, {k: set(v) for k, v in app_fields.items()})
        for k, v in ext_fields.items():
            all_fields[k].update(v)

        dis = subprocess.check_output([dexdump, "-d", apk], text=True, errors="ignore")
        missing_methods = set()
        missing_fields = set()
        for cls, meth, sig in re.findall(r"(L[a-zA-Z0-9_/$]+;)\.([a-zA-Z0-9_<>$-]+):(\([^)]*\)\S+)", dis):
            if not any(cls.startswith(p) for p in HOST_PREFIXES):
                continue
            if cls in ext_classes and (meth, sig) in ext_methods.get(cls, ()):
                continue
            if not has_member(cls, meth, sig, all_methods, all_supers, all_ifaces):
                missing_methods.add(f"{cls}->{meth}{sig}")
        for cls, fld, typ in re.findall(r"(L[a-zA-Z0-9_/$]+;)\.([a-zA-Z0-9_$]+):(\[*[ZBCSIJFD]|\[*L[a-zA-Z0-9_/$]+;)", dis):
            if not any(cls.startswith(p) for p in HOST_PREFIXES):
                continue
            if not has_member(cls, fld, typ, all_fields, all_supers, all_ifaces):
                missing_fields.add(f"{cls}->{fld}:{typ}")

        if missing_methods or missing_fields:
            failures += 1
            print(f"FAIL {os.path.basename(apk)}:")
            for m in sorted(missing_methods):
                print(f"  MISSING METHOD: {m}")
            for f in sorted(missing_fields):
                print(f"  MISSING FIELD:  {f}")
        else:
            print(f"PASS {os.path.basename(apk)}")

    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
