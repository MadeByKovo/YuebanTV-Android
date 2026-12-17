"""Promote one public ordinary-edition release from a trusted, provisioned runner."""
import argparse
import base64
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from urllib.parse import urlsplit

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from make_update_manifest import apk_identity, manifest_fields

PACKAGE = "local.yueban.android"
REPO = "madebykovo/yueban-anzhuo"
WEB = "https://cnb.cool/" + REPO
API = "https://api.cnb.cool/" + REPO
BRANCH = "yueban-stable"
POLICY = Path(__file__).resolve().parents[2] / "distribution/stable-update.json"
MAX_APK = 160 * 1024 * 1024


class HTTPSRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, url):
        destination = urlsplit(url)
        if destination.scheme != "https" or destination.username or destination.password:
            raise ValueError("Invalid release redirect")
        return super().redirect_request(req, fp, code, msg, headers, url)


def retrieve(url, output, limit):
    # Public downloads never inherit Git credentials, cookies or a runner .netrc.
    opener = urllib.request.build_opener(HTTPSRedirect())
    deadline = time.monotonic() + 300
    with opener.open(url, timeout=20) as response, output.open("wb") as dest:
        if response.status != 200 or response.headers.get_content_type() == "text/html":
            raise ValueError("Expected a public release file")
        total = 0
        while chunk := response.read(1 << 16):
            total += len(chunk)
            if total > limit or time.monotonic() > deadline:
                raise ValueError("Release file exceeds limit")
            dest.write(chunk)


def release_info(url, output, limit):
    try:
        retrieve(url, output, limit)
        return
    except urllib.error.HTTPError as error:
        if error.code != 401 or url != API + "/-/releases/latest":
            raise
    token_file = os.environ.get("YUEBAN_RELEASE_READ_TOKEN_FILE")
    if not token_file:
        raise ValueError("Latest metadata requires a runner read credential")
    # Authorization applies only to this exact API request. Reject redirects.
    class DirectOnly(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, req, fp, code, msg, headers, newurl):
            return None

    token = Path(token_file).read_text(encoding="ascii").strip()
    request = urllib.request.Request(url)
    request.add_unredirected_header("Authorization", "Bearer " + token)
    with urllib.request.build_opener(DirectOnly()).open(request, timeout=20) as response:
        data = response.read(limit + 1)
        if response.status != 200 or len(data) > limit:
            raise ValueError("Invalid release information")
    output.write_bytes(data)


def run(*args, cwd=None, data=None):
    return subprocess.run(args, cwd=cwd, input=data, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL, check=True).stdout


def signed_payload(envelope, identity, scratch):
    payload = base64.b64decode(envelope["payload"], validate=True)
    signature = scratch / "signature.der"
    signature.write_bytes(base64.b64decode(envelope["signature"], validate=True))
    pub = scratch / "public.der"
    pub.write_bytes(base64.b64decode(identity["manifestKey"], validate=True))
    run("openssl", "dgst", "-sha256", "-keyform", "DER", "-verify", pub,
        "-signature", signature, data=payload)
    result = json.loads(payload)
    if (result["schema"], result["packageName"], result["channel"], result["repository"],
        result["apkCertificate"]) != (2, PACKAGE, "stable", REPO, identity["apkCertificate"]):
        raise ValueError("Incorrect stable release identity")
    return result


def promote(*, identity, key, build_tools, api=API, web=WEB, remote=WEB + ".git", download=retrieve,
            read_info=release_info, require_release=True):
    spki = base64.b64decode(identity["manifestKey"], validate=True)
    p256_header = bytes.fromhex("3059301306072a8648ce3d020106082a8648ce3d03010703420004")
    if not (len(spki) == 91 and spki.startswith(p256_header)
            and re.fullmatch(r"[0-9a-f]{64}", identity["apkCertificate"])):
        raise ValueError("Expected the approved certificate fingerprint and uncompressed P-256 SPKI")
    with tempfile.TemporaryDirectory(prefix="yueban-promote-") as path:
        scratch = Path(path)
        release_file = scratch / "release.json"
        read_info(api + "/-/releases/latest", release_file, 2 << 20)
        release = json.loads(release_file.read_bytes())
        if release["draft"] is not False or release["prerelease"] is not False or release["is_latest"] is not True:
            raise ValueError("Expected a published stable latest release")
        tag = release["tag_name"]
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,79}", tag):
            raise ValueError("Invalid release tag")
        notes = release["body"].strip()
        assets = [a for a in release["assets"] if a["name"].lower().endswith(".apk")]
        if len(assets) != 1 or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,119}\.apk", assets[0]["name"]):
            raise ValueError("Expected one named ordinary APK")
        asset = assets[0]
        checkout = scratch / "channel"
        run("git", "clone", "--quiet", "--single-branch", "--branch", BRANCH, "--", remote, checkout)
        feed = checkout / "update.json"
        if feed.is_symlink():
            raise ValueError("Expected regular manifest")
        previous = None
        # The app must be able to read the stable branch without any credential.
        public_file = feed if feed.exists() else checkout / "bootstrap.json"
        if public_file.is_symlink() or not public_file.is_file():
            raise ValueError("Missing regular stable channel file")
        public_copy = scratch / "public-channel-file"
        download(web + "/-/git/raw/" + BRANCH + "/" + public_file.name, public_copy, 128 << 10)
        if public_copy.read_bytes() != public_file.read_bytes():
            raise ValueError("Anonymous channel content does not match the current Git ref")
        if feed.exists():
            previous = signed_payload(json.loads(feed.read_bytes()), identity, scratch)
            # A verified pointer already covers this release. Skip repeated large transfers
            # only when CNB supplies the same SHA-256, size, filename, tag and notes.
            algorithm = (asset.get("hash_algo") or "").lower().replace("-", "")
            if (algorithm == "sha256" and previous["sha256"] == asset.get("hash_value", "").lower()
                    and (tag, notes, asset["name"], asset["size"]) ==
                    (previous["tag"], previous["releaseNotes"], previous["apk"], previous["size"])):
                return "already current"
            floor = previous["versionCode"]
        else:
            if run("git", "rev-list", "--count", "HEAD", cwd=checkout).strip() != b"1":
                raise ValueError("Missing established manifest")
            bootstrap = json.loads((checkout / "bootstrap.json").read_bytes())
            if bootstrap["identity"] != identity:
                raise ValueError("Unexpected initial identity")
            floor = bootstrap["minimumPreviousCode"]
            if type(floor) is not int or floor < 0:
                raise ValueError("Invalid initial versionCode floor")
        apk = scratch / "candidate.apk"
        download(web + "/-/releases/download/" + tag + "/" + asset["name"], apk, MAX_APK)
        code, name, signer = apk_identity(apk, build_tools, require_release=require_release)
        if signer != identity["apkCertificate"] or not 0 < apk.stat().st_size == asset["size"] <= MAX_APK:
            raise ValueError("APK identity, signature or public size mismatch")
        target = manifest_fields(apk, notes, asset["name"], code, name)
        target.update(schema=2, repository=REPO, channel="stable", tag=tag, apkCertificate=signer)
        if (asset.get("hash_algo") or "").lower().replace("-","") == "sha256" and asset["hash_value"].lower() != target["sha256"]:
            raise ValueError("Release digest mismatch")
        if target == previous:
            return "already current"
        if code <= floor:
            raise ValueError("versionCode must increase")
        tags_file = checkout / "published-tags"
        if tags_file.is_symlink():
            raise ValueError("Expected regular release tag register")
        tags = set(tags_file.read_text(encoding="ascii").splitlines()) if tags_file.exists() else set()
        if previous:
            tags.add(previous["tag"])
        if tag in tags:
            raise ValueError("A published release tag cannot be reused")
        data = json.dumps(target, ensure_ascii=False, separators=(",", ":")).encode()
        signature = run("openssl", "dgst", "-sha256", "-sign", key, data=data)
        envelope = dict(payload=base64.b64encode(data).decode(), signature=base64.b64encode(signature).decode())
        if signed_payload(envelope, identity, scratch) != target:
            raise ValueError("Generated manifest failed verification")
        feed.write_text(json.dumps(envelope, separators=(",", ":")) + "\n", encoding="ascii")
        tags.add(tag)
        tags_file.write_text("\n".join(sorted(tags)) + "\n", encoding="ascii")
        run("git", "add", "--", "update.json", "published-tags", cwd=checkout)
        run("git", "-c", "user.name=Yueban Release", "-c", "user.email=release@localhost",
            "commit", "-qm", f"Publish stable {code}", cwd=checkout)
        # A single non-forced ref update. Another successful promotion rejects this stale push.
        run("git", "push", "origin", "HEAD:refs/heads/" + BRANCH, cwd=checkout)
        return f"published {code}"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--build-tools", required=True, type=Path)
    args = parser.parse_args()
    try:
        print(promote(identity=json.loads(POLICY.read_bytes()), key=os.environ["YUEBAN_METADATA_KEY_FILE"],
                      build_tools=args.build_tools))
    except Exception as exc:
        # Do not print OpenSSL/Git commands, credential locations, redirect URLs or server bodies.
        sys.exit("Stable promotion did not complete. Error class: " + type(exc).__name__)
