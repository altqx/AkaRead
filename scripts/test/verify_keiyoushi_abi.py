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
import shutil
import subprocess  # nosec B404
import sys
import tempfile
import urllib.parse
import urllib.request
from collections import defaultdict

KEIYOUSHI_INDEX_JSON = (
    "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json"
)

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

CLASS_DESC_RE = re.compile(r"\s*Class descriptor\s*:\s*'([^']+)'")
SUPERCLASS_RE = re.compile(r"\s*Superclass\s*:\s*'([^']+)'")
IFACE_RE = re.compile(r"\s*#\d+\s*:\s*'([^']+)'")
NAME_RE = re.compile(r"\s*name\s*:\s*'([^']+)'")
TYPE_RE = re.compile(r"\s*type\s*:\s*'([^']+)'")
METHOD_REF_RE = re.compile(
    r"(L[a-zA-Z0-9_/$]+;)\.([a-zA-Z0-9_<>$-]+):(\([^)]*\)\S+)"
)
FIELD_REF_RE = re.compile(
    r"(L[a-zA-Z0-9_/$]+;)\.([a-zA-Z0-9_$]+):"
    r"(\[*[ZBCSIJFD]|\[*L[a-zA-Z0-9_/$]+;)"
)


def find_dexdump(sdk_root):
    """Locate the newest dexdump binary under the Android SDK build-tools directory."""
    candidates = sorted(
        glob.glob(os.path.join(sdk_root, "build-tools", "*", "dexdump"))
    )
    if not candidates:
        raise FileNotFoundError(f"dexdump not found under {sdk_root}/build-tools")
    return os.path.realpath(candidates[-1])


def _download_https_file(url, dest_path):
    """Atomically download an HTTPS URL to a local file after verifying its scheme."""
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https" or not parsed.netloc:
        raise ValueError(f"Refusing non-HTTPS URL: {url}")
    dest_dir = os.path.dirname(os.path.abspath(dest_path))
    os.makedirs(dest_dir, exist_ok=True)
    tmp_path = None
    try:
        with urllib.request.urlopen(url, timeout=60) as response:  # nosec B310
            content_length = response.headers.get("Content-Length")
            expected_size = (
                int(content_length)
                if content_length and content_length.isdigit()
                else None
            )
            with tempfile.NamedTemporaryFile(
                mode="wb",
                dir=dest_dir,
                prefix=f".{os.path.basename(dest_path)}.",
                suffix=".tmp",
                delete=False,
            ) as tmp_file:
                tmp_path = tmp_file.name
                shutil.copyfileobj(response, tmp_file)
                tmp_file.flush()
                actual_size = tmp_file.tell()
            if expected_size is not None and actual_size != expected_size:
                raise OSError(
                    f"Truncated download for {url}: got {actual_size} of {expected_size} bytes"
                )
            if actual_size == 0:
                raise OSError(f"Empty response for {url}")
        os.replace(tmp_path, dest_path)
    except BaseException:
        if tmp_path and os.path.exists(tmp_path):
            try:
                os.unlink(tmp_path)
            except OSError:
                pass
        raise


def download_keiyoushi_apks(cache_dir, packages):
    """Download the requested Keiyoushi extension APKs into cache_dir."""
    os.makedirs(cache_dir, exist_ok=True)
    index_path = os.path.join(cache_dir, "index.json")
    _download_https_file(KEIYOUSHI_INDEX_JSON, index_path)
    with open(index_path, encoding="utf-8") as index_file:
        data = json.load(index_file)
    extensions = data["extensionList"]["extensions"]
    by_pkg = {ext["packageName"]: ext for ext in extensions}
    apk_dir = os.path.join(cache_dir, "apks")
    os.makedirs(apk_dir, exist_ok=True)
    paths = []
    for pkg in packages:
        entry = by_pkg.get(pkg)
        if not entry:
            print(
                f"WARN: package not found in Keiyoushi index: {pkg}",
                file=sys.stderr,
            )
            continue
        url = entry["resources"]["apkUrl"]
        dest = os.path.join(apk_dir, os.path.basename(url))
        if not os.path.isfile(dest) or os.path.getsize(dest) == 0:
            _download_https_file(url, dest)
        paths.append(dest)
    return paths


def _run_dexdump(dexdump, flag, apk_path):
    """Execute dexdump with a validated flag and existing APK file path."""
    if flag not in ("-h", "-d"):
        raise ValueError(f"Unsupported dexdump flag: {flag}")
    resolved_bin = os.path.realpath(dexdump)
    resolved_apk = os.path.realpath(apk_path)
    if not os.path.isfile(resolved_bin):
        raise FileNotFoundError(f"dexdump not found: {resolved_bin}")
    if not os.path.isfile(resolved_apk):
        raise FileNotFoundError(f"APK not found: {resolved_apk}")
    return subprocess.check_output(  # nosec B603 # nosemgrep
        [resolved_bin, flag, resolved_apk],
        text=True,
        errors="ignore",
    )


def _update_member_section(line, state, defs):
    """Parse a member name or type line inside a fields or methods section."""
    target = defs["fields"] if state["section"] == "fields" else defs["methods"]
    name_match = NAME_RE.match(line)
    if name_match:
        state["member"] = name_match.group(1)
        return
    type_match = TYPE_RE.match(line)
    if type_match and state["member"]:
        target[state["cur"]].add((state["member"], type_match.group(1)))
        state["member"] = None


def parse_dex_defs(dexdump, apk_path):
    """Parse class, superclass, interface, method, and field definitions from an APK."""
    output = _run_dexdump(dexdump, "-h", apk_path)
    defs = {
        "classes": set(),
        "supers": {},
        "ifaces": defaultdict(list),
        "methods": defaultdict(set),
        "fields": defaultdict(set),
    }
    state = {"cur": None, "member": None, "section": None}
    for line in output.splitlines():
        class_match = CLASS_DESC_RE.match(line)
        if class_match:
            state["cur"] = class_match.group(1)
            state["section"] = None
            defs["classes"].add(state["cur"])
            continue
        if state["cur"] is None:
            continue
        if _update_class_line(line, state, defs):
            continue
        if state["section"] in ("fields", "methods"):
            _update_member_section(line, state, defs)
    return defs


def _update_class_line(line, state, defs):
    """Handle superclass, interface, and section header lines for the active class."""
    super_match = SUPERCLASS_RE.match(line)
    if super_match:
        defs["supers"][state["cur"]] = super_match.group(1)
        return True
    iface_match = IFACE_RE.match(line)
    if iface_match and state["section"] is None:
        defs["ifaces"][state["cur"]].append(iface_match.group(1))
        return True
    if "Static fields" in line or "Instance fields" in line:
        state["section"] = "fields"
        return True
    if "Direct methods" in line or "Virtual methods" in line:
        state["section"] = "methods"
        return True
    return False


def has_member(cls, member, defs, kind, visited=None):
    """Check whether cls or any ancestor defines member in the given kind store."""
    if visited is None:
        visited = set()
    if cls in visited or cls is None:
        return False
    visited.add(cls)
    if member in defs[kind].get(cls, ()):
        return True
    super_cls = defs["supers"].get(cls)
    if super_cls and has_member(super_cls, member, defs, kind, visited):
        return True
    for iface in defs["ifaces"].get(cls, ()):
        if has_member(iface, member, defs, kind, visited):
            return True
    return False


def merge_dex_defs(app_defs, ext_defs):
    """Combine host app and extension DEX definitions for hierarchy lookup."""
    merged_ifaces = defaultdict(
        list, {key: list(values) for key, values in app_defs["ifaces"].items()}
    )
    for key, values in ext_defs["ifaces"].items():
        merged_ifaces[key].extend(values)

    merged_methods = defaultdict(
        set, {key: set(values) for key, values in app_defs["methods"].items()}
    )
    for key, values in ext_defs["methods"].items():
        merged_methods[key].update(values)

    merged_fields = defaultdict(
        set, {key: set(values) for key, values in app_defs["fields"].items()}
    )
    for key, values in ext_defs["fields"].items():
        merged_fields[key].update(values)

    return {
        "supers": {**app_defs["supers"], **ext_defs["supers"]},
        "ifaces": merged_ifaces,
        "methods": merged_methods,
        "fields": merged_fields,
    }


def verify_extension_apk(dexdump, apk, app_defs):
    """Verify all host method and field references inside a single extension APK."""
    ext_defs = parse_dex_defs(dexdump, apk)
    combined = merge_dex_defs(app_defs, ext_defs)
    disassembly = _run_dexdump(dexdump, "-d", apk)

    missing_methods = set()
    for cls, meth, sig in METHOD_REF_RE.findall(disassembly):
        if not cls.startswith(HOST_PREFIXES):
            continue
        if cls in ext_defs["classes"] and (meth, sig) in ext_defs["methods"].get(cls, ()):
            continue
        if not has_member(cls, (meth, sig), combined, "methods"):
            missing_methods.add(f"{cls}->{meth}{sig}")

    missing_fields = set()
    for cls, fld, typ in FIELD_REF_RE.findall(disassembly):
        if not cls.startswith(HOST_PREFIXES):
            continue
        if not has_member(cls, (fld, typ), combined, "fields"):
            missing_fields.add(f"{cls}->{fld}:{typ}")

    if missing_methods or missing_fields:
        print(f"FAIL {os.path.basename(apk)}:")
        for item in sorted(missing_methods):
            print(f"  MISSING METHOD: {item}")
        for item in sorted(missing_fields):
            print(f"  MISSING FIELD:  {item}")
        return False

    print(f"PASS {os.path.basename(apk)}")
    return True


def _read_local_properties_sdk_dir():
    """Return sdk.dir from the repository's local.properties if present."""
    repo_root = os.path.dirname(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    )
    props_path = os.path.join(repo_root, "local.properties")
    if not os.path.isfile(props_path):
        return None
    with open(props_path, encoding="utf-8") as props_file:
        for raw_line in props_file:
            line = raw_line.strip()
            if not line or line.startswith(("#", "!")):
                continue
            key, sep, value = line.partition("=")
            if sep and key.strip() == "sdk.dir":
                unescaped = value.strip().replace(r"\:", ":").replace(r"\\", "\\")
                return unescaped or None
    return None


def _default_sdk_root():
    """Resolve the default Android SDK directory from env, local.properties, or home."""
    for env_var in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        val = os.environ.get(env_var)
        if val:
            return val
    local_sdk = _read_local_properties_sdk_dir()
    if local_sdk and os.path.isdir(local_sdk):
        return local_sdk
    home = os.path.expanduser("~")
    candidates = [
        os.path.join(home, "Android", "Sdk"),
        os.path.join(home, "Library", "Android", "sdk"),
        os.path.join(home, ".cache", "akaread-test", "sdk"),
    ]
    for candidate in candidates:
        if os.path.isdir(candidate):
            return candidate
    return local_sdk or candidates[0]


def add_common_cli_args(parser):
    """Register shared APK, SDK, cache, and extension-directory CLI arguments."""
    default_sdk = _default_sdk_root()
    parser.add_argument(
        "--app-apk",
        default="app/build/outputs/apk/dev/debug/app-dev-x86_64-debug.apk",
        help="Path to compiled AkaRead APK",
    )
    parser.add_argument(
        "--sdk-root",
        default=default_sdk,
        help="Android SDK root containing build-tools and platform-tools",
    )
    parser.add_argument(
        "--cache-dir",
        default=os.path.join("build", "keiyoushi-test-cache"),
        help="Directory to cache index.json and downloaded extension APKs",
    )
    parser.add_argument(
        "--apk-dir",
        help="Use an existing directory of .apk files instead of downloading",
    )


def resolve_extension_apks(apk_dir, cache_dir):
    """Return local extension APK paths or download the default Keiyoushi set."""
    if apk_dir:
        return sorted(glob.glob(os.path.join(apk_dir, "*.apk")))
    return download_keiyoushi_apks(cache_dir, DEFAULT_PACKAGES)


def parse_args():
    """Parse command-line options for Keiyoushi ABI verification."""
    parser = argparse.ArgumentParser(
        description="Verify real Keiyoushi extension APKs against AkaRead DEX ABI."
    )
    add_common_cli_args(parser)
    return parser.parse_args()


def main():
    """Run DEX ABI verification across all configured Keiyoushi extension APKs."""
    args = parse_args()
    dexdump = find_dexdump(args.sdk_root)
    if not os.path.exists(args.app_apk):
        print(f"ERROR: App APK not found: {args.app_apk}", file=sys.stderr)
        return 2

    apks = resolve_extension_apks(args.apk_dir, args.cache_dir)
    if not apks:
        print("ERROR: No extension APKs to verify", file=sys.stderr)
        return 2

    app_defs = parse_dex_defs(dexdump, args.app_apk)
    print(f"Indexed {len(app_defs['classes'])} classes from {args.app_apk}")

    failures = sum(
        0 if verify_extension_apk(dexdump, apk, app_defs) else 1
        for apk in apks
    )
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
