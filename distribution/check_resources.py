"""Verify the frozen resource inventory. Read bytes only, never materialize a partial set."""
import csv
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATEGORIES = {"first-party", "licensed", "pending", "excluded"}
RESOURCE_DIRS = {"assets", "res", "resources", "jniLibs", "shaders", "mlModels", "rs"}


# The project owner confirmed this exact image for the official ordinary edition.
SUPPORT_IMAGE = "assets/support/wechat.png"
SUPPORT_CONFIG = "assets/support/config.json"
SUPPORT_SHA256 = "4a253df8916b893966d4fdef9fd288512b575533f7c939e99f188b26a8e670a0"


def check_support(config, image_digest):
    issues = []
    if image_digest != SUPPORT_SHA256:
        issues.append("missing or changed official support image")
    try:
        fields = json.loads(config)
    except (ValueError, TypeError):
        fields = None
    if (not isinstance(fields, dict) or fields.get("wechat") != "wechat.png"
            or fields.get("alipay", "") != "" or fields.get("sponsor", "") != ""):
        issues.append("unexpected official support configuration")
    return issues


def support_inputs(main):
    config, image = main / SUPPORT_CONFIG, main / SUPPORT_IMAGE
    return check_support(config.read_bytes() if config.is_file() else None,
                         hashlib.sha256(image.read_bytes()).hexdigest() if image.is_file() else None)


EXCLUDED_EDEN_SHA256 = "a01d73ceab7d06f9c9f8c5a39a283cf149fcbd5e6fb64429744b63c3c76ba4b2"


TURNIP_ARCHIVE = "Turnip_v26.3.0-R6-Oneui.zip"
TURNIP_SOURCE = "app/src/standard/assets/" + TURNIP_ARCHIVE
TURNIP_SHA256 = "cee99a8d5293bdd511997404665e9c213e8b607e55daa8de56cff52292c7b9dd"
TURNIP_LIBRARY_SHA256 = "5f3f7ff0574c736a4f015c628db572b4d107fbf92eb510d79e2feb07f552dd64"


def forbidden_driver(name, digest):
    basename = name.replace(chr(92), "/").rsplit("/", 1)[-1].casefold()
    return (basename in {TURNIP_ARCHIVE.casefold(), "libvulkan_freedreno.so"}
            or digest in {TURNIP_SHA256, TURNIP_LIBRARY_SHA256})


def forbidden_eden(name, digest):
    return name.replace(chr(92), "/").rsplit("/", 1)[-1].casefold() == "prod.keys" or digest == EXCLUDED_EDEN_SHA256


def read_inventory(path):
    rows = {}
    with path.open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream, delimiter="\t"):
            key = row["path"]
            if key in rows or row["class"] not in CATEGORIES:
                raise ValueError(f"invalid or duplicate entry {key}")
            rows[key] = row
    if not rows:
        raise ValueError("empty inventory")
    return rows


def inspect(root, inventory, public):
    issues = []
    seen = set()
    sources = root / "app/src"
    roots = [root / "third_party/notices"]
    for source_set in sources.iterdir():
        if source_set.is_symlink():
            issues.append(f"linked source set {source_set.relative_to(root)}")
        elif source_set.is_dir():
            roots.extend(p for p in source_set.iterdir() if p.name in RESOURCE_DIRS)
    for base in roots:
        if base.is_symlink() or not base.is_dir():
            issues.append(f"invalid root {base.relative_to(root)}")
            continue
        for path in sorted(base.rglob("*")):
            key = path.relative_to(root).as_posix()
            if path.is_symlink():
                issues.append(f"linked input {key}")
                continue
            if path.is_dir():
                continue
            if not path.is_file():
                issues.append(f"invalid input {key}")
                continue
            seen.add(key)
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            if forbidden_eden(key, digest):
                issues.append(f"forbidden Eden resource {key}")
            row = inventory.get(key)
            if row is None:
                issues.append(f"unlisted {key}")
                continue
            if digest != row["sha256"]:
                issues.append(f"changed {key}")
            # This single frozen internal input is omitted by the D.4 variant's asset staging.
            historical_input = (key == TURNIP_SOURCE and digest == TURNIP_SHA256
                                and row["class"] == "excluded")
            if public and forbidden_driver(key, digest) and not historical_input:
                issues.append(f"forbidden Turnip resource {key}")
            if public and not historical_input and row["class"] in {"pending", "excluded"}:
                issues.append(f"{row['class']} {key}")
    issues.extend(f"missing {key}" for key in sorted(inventory.keys() - seen))
    return issues


def main():
    if sys.argv[1:] not in (["internalBaseline"], ["publicCandidate"]):
        sys.exit("use internalBaseline or publicCandidate")
    inventory = read_inventory(ROOT / "distribution/resources.tsv")
    issues = inspect(ROOT, inventory, sys.argv[1] == "publicCandidate")
    if sys.argv[1] == "publicCandidate":
        issues.extend(support_inputs(ROOT / "app/src/main"))
        # The future public overlay is independent from the frozen internal input tree.
        from check_apk import inspect_staged_public
        issues.extend(inspect_staged_public(ROOT / "build/publicCandidate/approved"))
    for issue in issues:
        print(issue)
    print(f"{sys.argv[1]}: {len(inventory)} inventoried files, {len(issues)} findings")
    return 1 if issues else 0


if __name__ == "__main__":
    sys.exit(main())
