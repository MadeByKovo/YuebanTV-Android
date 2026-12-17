"""Generate the ordinary-edition CNB update manifest from the signed target APK."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile


def apk_identity(apk, build_tools, *, require_release=False):
    badging = subprocess.check_output(
        [build_tools / "aapt", "dump", "badging", apk], text=True, stderr=subprocess.DEVNULL
    ).splitlines()
    if require_release:
        manifest = subprocess.check_output(
            [build_tools / "aapt", "dump", "xmltree", apk, "AndroidManifest.xml"],
            text=True, stderr=subprocess.DEVNULL
        )
        # A reference or an unrecognised representation of either flag fails closed.
        for line in manifest.splitlines():
            if re.search(r"A: android:(debuggable|testOnly)\(", line) and not line.endswith("(type 0x12)0x0"):
                raise ValueError("正式渠道拒绝可调试或仅供测试的安装包")
    values = dict(re.findall(r"(\w+)='([^']*)'", badging[0]))
    if values.get("name") != "local.yueban.android":
        raise ValueError(f"{apk.name} 不是悦伴普通版")
    code, name = int(values["versionCode"]), values["versionName"]
    if code < 1 or not name.strip() or len(name.encode("utf-16-le")) // 2 > 64:
        raise ValueError("APK 版本元数据无效")
    verified = subprocess.check_output(
        [build_tools / "apksigner", "verify", "--print-certs", apk], text=True, stderr=subprocess.DEVNULL
    )
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", verified, re.M)
    if len(signers) != 1:
        raise ValueError("APK 需要与普通版更新器兼容的单一签名")
    return code, name, signers[0]


def manifest_fields(apk, notes, asset_name, code, name):
    asset = asset_name or apk.name
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,119}\.apk", asset):
        raise ValueError("请用 --asset-name 指定符合 CNB 更新清单格式的 APK 附件名")
    notes = notes.strip()
    if not notes or len(notes.encode("utf-16-le")) // 2 > 4000:
        raise ValueError("更新说明为空或超出应用 4000 个 UTF-16 单元的限制")
    size = apk.stat().st_size
    if not 0 < size <= 160 * 1024 * 1024:
        raise ValueError("APK 大小超出普通版更新器范围")
    digest = hashlib.sha256()
    with apk.open("rb") as src:
        for chunk in iter(lambda: src.read(1024 * 1024), b""):
            digest.update(chunk)
    return {
        "schema": 1,
        "packageName": "local.yueban.android",
        "versionCode": code,
        "versionName": name,
        "releaseNotes": notes,
        "apk": asset,
        "sha256": digest.hexdigest(),
        "size": size,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, help="已签名的目标 APK")
    parser.add_argument("--notes", required=True, type=Path, help="UTF-8 更新说明")
    parser.add_argument("--output", required=True, type=Path, help="输出的 update.json")
    parser.add_argument("--build-tools", required=True, type=Path, help="Android SDK build-tools 目录")
    parser.add_argument("--asset-name", help="仓库附件文件名，默认使用 APK 自身文件名")
    parser.add_argument("--baseline-apk", type=Path, help="核对与指定旧包的签名及升级方向")
    args = parser.parse_args()
    code, name, signer = apk_identity(args.apk, args.build_tools)
    if args.baseline_apk:
        current, _, installed_signer = apk_identity(args.baseline_apk, args.build_tools)
        if signer != installed_signer or code <= current:
            raise ValueError("目标 APK 必须与对照包同签名，且 versionCode 更高")
    manifest = manifest_fields(args.apk, args.notes.read_text(encoding="utf-8"), args.asset_name, code, name)
    if args.output.resolve() in {p.resolve() for p in (args.apk, args.notes, args.baseline_apk) if p}:
        raise ValueError("清单输出不能覆盖输入文件")
    with tempfile.NamedTemporaryFile(dir=args.output.parent, delete=False) as out:
        staged = Path(out.name)
    try:
        staged.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        os.replace(staged, args.output)
    finally:
        staged.unlink(missing_ok=True)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error))
