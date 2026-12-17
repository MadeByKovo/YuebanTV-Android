"""Read-only public inventory check. Approval of a release is a separate decision."""
import csv
import hashlib
import io
import sys
import zipfile
from pathlib import Path

from check_resources import SUPPORT_CONFIG, SUPPORT_IMAGE, SUPPORT_SHA256, check_support, support_inputs
from check_resources import ROOT, forbidden_driver, forbidden_eden, read_inventory


def verify(apk, inventory):
    issues = []
    seen = set()
    with zipfile.ZipFile(apk) as archive:
        for item in archive.infolist():
            name = item.filename
            if name in seen:
                issues.append(f"duplicate {name}")
                continue
            seen.add(name)
            row = inventory.get(name)
            if not row:
                issues.append(f"unlisted {name}")
                continue
            with archive.open(item) as stream:
                digest = hashlib.sha256()
                for block in iter(lambda: stream.read(1 << 18), b""):
                    digest.update(block)
            if digest.hexdigest() != row["sha256"]:
                issues.append(f"changed {name}")
            if row["class"] in {"pending", "excluded"}:
                issues.append(f"{row['class']} {name}")
    issues.extend(f"missing {name}" for name in sorted(inventory.keys() - seen))
    return issues


def check_inventory(apk, path):
    # Never infer an approval list from the artifact being examined.
    try:
        inventory = read_inventory(path)
        for name, row in inventory.items():
            digest = row["sha256"]
            if (not name or not digest or len(digest) != 64
                    or any(c not in "0123456789abcdef" for c in digest)):
                raise ValueError(f"invalid entry or digest for {name!r}")
    except FileNotFoundError:
        return [f"missing independently reviewed inventory {path.name}"]
    except (OSError, KeyError, ValueError, csv.Error) as exc:
        return [f"invalid inventory {path.name}: {exc}"]
    return verify(apk, inventory)


def public_support(archive):
    names = archive.namelist()
    if any(names.count(path) != 1 for path in (SUPPORT_CONFIG, SUPPORT_IMAGE)):
        return ["missing or duplicate official support input"]
    return check_support(archive.read(SUPPORT_CONFIG),
                         hashlib.sha256(archive.read(SUPPORT_IMAGE)).hexdigest())


def inspect_eden(archive, prefix="", depth=0, *, exclude_driver=False, public=False):
    if depth > 6:
        raise ValueError("nested archive exceeds supported depth")
    issues = []
    for member in archive.infolist():
        if not member.is_dir():
            issues.extend(inspect_bytes(prefix + member.filename, archive.read(member), depth, exclude_driver, public=public))
    return issues


def inspect_bytes(label, data, depth, exclude_driver, *, public=False):
    issues = []
    digest = hashlib.sha256(data).hexdigest()
    if public and digest == SUPPORT_SHA256 and label not in (SUPPORT_IMAGE, "main/" + SUPPORT_IMAGE):
        issues.append("unexpected support image copy " + label)
    if forbidden_eden(label, digest):
        issues.append("forbidden Eden resource " + label)
    if exclude_driver and forbidden_driver(label, digest):
        issues.append("forbidden Turnip resource " + label)
    candidate = io.BytesIO(data)
    if data.startswith((b"PK\x03\x04", b"PK\x05\x06")) or (exclude_driver and zipfile.is_zipfile(candidate)):
        with zipfile.ZipFile(candidate) as nested:
            issues.extend(inspect_eden(nested, label + "!/", depth + 1, exclude_driver=exclude_driver, public=public))
    return issues


def inspect_staged_public(root, *, public=True):
    from check_acquisition import installer_issues
    if root.is_symlink():
        return [f"linked public staging root {root}"]
    if not root.exists():
        return []
    if not root.is_dir():
        return [f"invalid public staging root {root}"]
    issues = []
    if public and (root / "main").is_dir():
        issues.extend(support_inputs(root / "main"))
    for path in sorted(root.rglob("*")):
        label = path.relative_to(root).as_posix()
        if path.is_symlink():
            issues.append(f"linked public staging input {label}")
        elif path.is_file():
            data = path.read_bytes()
            issues.extend(inspect_bytes(label, data, 0, True, public=public))
            issues.extend(installer_issues(label, data))
        elif not path.is_dir():
            issues.append(f"invalid public staging input {label}")
    return issues


if __name__ == "__main__":
    eden_only = sys.argv[1:-1] in (["--eden-only"], ["--d4-eden-only"])
    if not (len(sys.argv) == 2 or (len(sys.argv) == 3 and eden_only)):
        sys.exit("Usage: check_apk.py [--eden-only|--d4-eden-only] path-to-apk")
    apk = Path(sys.argv[-1])
    with zipfile.ZipFile(apk) as archive:
        issues = inspect_eden(archive, exclude_driver=sys.argv[1:-1] != ["--eden-only"], public=not eden_only)
        if not eden_only:
            issues.extend(public_support(archive))
    if not eden_only:
        issues.extend(check_inventory(apk, ROOT / "distribution/apk-entries.tsv"))
    for issue in issues:
        print(issue)
    scope = "Eden exclusion" if eden_only else "public APK inventory"
    print(f"{scope}: {len(issues)} findings")
    sys.exit(bool(issues))
