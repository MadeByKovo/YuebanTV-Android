"""Check active application acquisition destinations in a self-install candidate."""
import hashlib
import io
import json
import re
from urllib.parse import unquote_to_bytes
import sys
from pathlib import Path
from zipfile import ZipFile, is_zipfile
from stage_third_party_guides import PUBLIC_SUPPORT_LINKS

# Hash the whole historical rule, not the project name. Two initial bytes
# narrow the candidate windows; they are not a blocked domain on their own.
# Keep upstream attribution documents outside the active acquisition surfaces.
RETIRED_RULES = (
    (b"st", 20, "40ff77b3ff3e33b57d998fdac71fc8a5d323b8c2bd3e16c2966bdc536e74c06f", "R01"),
    (b"gi", 39, "e8d791199164fb443db8a5a50ad9358a80f9c30ed3d567d12327190492aa779c", "R02"),
    (b"pp", 19, "c707a7f99a72bd31e9d29170fbadc0f1104ac0ea51ece28c8dd20aba5ba91799", "R03"),
    (b"do", 41, "778e54e7fe4b5f815540d521f462867ee663a1048d1d1fd68bfd6123f7be53c7", "R04"),
    (b"re", 27, "d60190c4ee904b08eb2c9758e545da11203f68bc3c8688b73729f75fe2fcfd11", "R05"),
    (b"sh", 26, "97f54d4e9336d4fa93b9b6e334323bd595faa2f2f08130b790798b0513c6bb09", "R06"),
    (b"pa", 13, "aa34eeb4b45cfb1d26f82d748806a7e8da68436544dd9e818d11feaad335540c", "R07"),
    (b"ma", 25, "6123f21cab1650da336ff3b4b9120f25b606d77b63bda84d48a368c6fc0413ec", "R08"),
)
SUPPORT = "assets/support/config.json"
CATALOG = "assets/advanced-components.json"
GUIDE = "assets/remote-guide.json"
REMOTE = "assets/phone-remote.html"
MANAGER_DIGESTS = {
    "59235a9f179b78c5ebf5d2a2e676f849c75bfa2f19a60beeec7fb153cf0a02ee",
    "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f",
}
# This frozen, licensed helper is loaded by hdmi_panel.sh as a class path.
HDMI_WRAPPER_DIGEST = "764eb6f79811d5211fe9df341120882ba9994c7a61b897d7bf3fb662e53bc536"


ACTIVE_ENTRIES = {SUPPORT, CATALOG, GUIDE, REMOTE}
GAME_PAYLOAD_EXTENSIONS = {".nes", ".fds", ".sfc", ".smc", ".smd", ".md", ".xci", ".nsp", ".iso",
                           ".cso", ".chd", ".pbp", ".zso", ".rom", ".keys", ".bios", ".mp4", ".mkv"}
RETIRED_GAME_CLASSES = (b"/GameComponentDownloadActivity;", b"/ClassicCompanionDownload;",
                        b"/EdenSetupActivity;", b"/EdenSetupImport;", b"/EdenDriverPackage;")
ASCII_ESCAPE = re.compile(rb"\\(?:u00|x)([0-9a-fA-F]{2})")
HTML_ASCII = re.compile(rb"&#(?:x([0-9a-fA-F]{1,2})|([0-9]{1,3}));", re.I)
JOIN_LITERALS = re.compile(rb"""(["'])\s*\+\s*\1""")


def html_ascii(match):
    value = int(match.group(1), 16) if match.group(1) else int(match.group(2))
    return bytes([value]) if value < 128 else match.group(0)


def normalized_body(body):
    # All retired locators are ASCII. Normalize common textual representations,
    # including UTF-16, without decoding arbitrary binary data as Unicode.
    data = body.replace(b"\x00", b"")
    for _ in range(2):
        previous = data
        if b"%" in data:
            data = unquote_to_bytes(data)
        if b"\\" in data:
            data = ASCII_ESCAPE.sub(lambda m: bytes.fromhex(m.group(1).decode("ascii")), data)
            data = data.replace(b"\\/", b"/")
        if b"&#" in data:
            data = HTML_ASCII.sub(html_ascii, data)
        if b"+" in data:
            data = JOIN_LITERALS.sub(b"", data)
        if previous == data:
            break
    return data.lower()


def matched_rules(body):
    # Scan the raw representation too: other unrelated literals must never
    # interfere with a literal match that the historical checker would find.
    raw = body.lower()
    normalized = normalized_body(body)
    representations = (raw,) if normalized == raw else (raw, normalized)
    hits = set()
    for data in representations:
        for prefix, length, digest, rule_id in RETIRED_RULES:
            offset = data.find(prefix)
            while offset >= 0 and rule_id not in hits:
                if hashlib.sha256(data[offset:offset + length]).hexdigest() == digest:
                    hits.add(rule_id)
                offset = data.find(prefix, offset + 1)
    return sorted(hits)


def destination_issues(path, data):
    # The same file may be an APK entry, an item below main/standard staging,
    # or a member of a renamed nested archive.
    name = path.rsplit("!/", 1)[-1]
    if name.startswith(("main/", "standard/")):
        name = name.split("/", 1)[1]
    issues = []
    if name.endswith(".dex") or name in ACTIVE_ENTRIES:
        issues.extend(f"{path}: retired destination {rule}" for rule in matched_rules(data))
    if name.endswith(".dex"):
        issues.extend(f"{path}: retired class {item.decode()}" for item in RETIRED_GAME_CLASSES if item in data)
    if name == "assets/eden-731b-driver.sh":
        issues.append(f"{path}: retired driver configuration script")
    if name.startswith("assets/") and Path(name).suffix.lower() in GAME_PAYLOAD_EXTENSIONS:
        # Licensing and credit Markdown files are permitted documentation.
        if not (name.endswith(".md") and "notices/" in name):
            issues.append(f"{path}: bundled game or video payload")
    return issues


def embedded_installers(archive, prefix="", depth=0):
    if depth > 6:
        raise ValueError("Nested archive exceeds supported review depth")
    issues = []
    for item in archive.infolist():
        if item.is_dir():
            continue
        issues.extend(installer_issues(prefix + item.filename, archive.read(item), depth))
    return issues


def installer_issues(path, data, depth=0):
    digest = hashlib.sha256(data).hexdigest()
    if path.lower().endswith(".apk") or digest in MANAGER_DIGESTS:
        return [f"{path}: embedded application installer"]
    issues = destination_issues(path, data)
    stream = io.BytesIO(data)
    if not is_zipfile(stream):
        return issues
    with ZipFile(stream) as nested:
        names = nested.namelist()
        wrapper = path in ("assets/hdmi-display-wrapper.jar", "main/assets/hdmi-display-wrapper.jar") and digest == HDMI_WRAPPER_DIGEST
        if not wrapper and "AndroidManifest.xml" in names and any(n.startswith("classes") and n.endswith(".dex") for n in names):
            return [f"{path}: embedded Android application"]
        issues.extend(embedded_installers(nested, path + "!/", depth + 1))
    return issues


def findings(apk):
    issues = []
    with ZipFile(apk) as archive:
        issues.extend(embedded_installers(archive))
        support = json.loads(archive.read(SUPPORT))
        for key, expected in PUBLIC_SUPPORT_LINKS.items():
            if support.get(key) != expected:
                issues.append(f"unexpected public support destination: {key}")
        if json.loads(archive.read(CATALOG))["releases"]:
            issues.append("unexpected external component release")
        topics = {topic["id"]: topic for topic in json.loads(archive.read(GUIDE))}
        if {"classic", "eden", "edenInstall"} & topics.keys():
            issues.append("obsolete game installation or setup guide")
        pictures = json.loads(archive.read("assets/remote-guide-images.json"))["guide"]
        if {"classic-2", "games-1", "games-4"} & pictures["images"].keys():
            issues.append("obsolete game installation or setup screenshot")
        if topics.get("shizuku", {}).get("selfInstall") is not True:
            issues.append("Shizuku self-install guide missing")
        for topic in topics.values():
            if any(page.get("action") == "installShizuku" for page in topic["pages"]):
                issues.append(f"{topic['id']}: manager installation action")
    return issues


if __name__ == "__main__":
    problems = findings(Path(sys.argv[1]))
    for issue in problems:
        print(issue)
    print(f"Third-party acquisition boundary: {len(problems)} findings")
    sys.exit(bool(problems))
