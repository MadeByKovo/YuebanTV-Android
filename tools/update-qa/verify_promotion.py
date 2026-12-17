"""Exercise promotion against a temporary local Git ref using two signed QA APKs."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "stable-update"))
import publish


def verify(args, temp):
    identity = json.loads((args.qa / "identity.json").read_text())
    key = args.qa / "metadata.pem"
    low, _, signer = publish.apk_identity(args.current, args.tools)
    high, _, next_signer = publish.apk_identity(args.target, args.tools)
    assert signer == next_signer == identity["apkCertificate"] and high > low
    try:
        publish.apk_identity(args.target, args.tools, require_release=True)
    except ValueError:
        print("PASS production publisher rejects the debuggable QA APK")
    else:
        raise AssertionError("Expected a rejected QA build")
    seed, remote = temp / "seed", temp / "channel.git"

    def git(*args, cwd=None):
        return publish.run("git", *args, cwd=cwd)

    def head():
        return git("--git-dir", remote, "rev-parse", publish.BRANCH).strip()

    git("init", "-q", "--bare", remote)
    git("init", "-q", "-b", publish.BRANCH, seed)
    (seed / "bootstrap.json").write_text(json.dumps(dict(identity=identity, minimumPreviousCode=low-1)))
    git("add", "bootstrap.json", cwd=seed)
    git("-c", "user.name=QA", "-c", "user.email=qa@localhost", "commit", "-qm", "QA bootstrap", cwd=seed)
    git("push", remote, "HEAD", cwd=seed)

    def promote(apk, tag, *, mode=None):
        name = "yueban.apk"
        root = "https://stable.invalid"
        observed = []

        def fetch(url, dest, limit):
            if url == root + "/-/releases/latest":
                asset = dict(name=name, size=apk.stat().st_size)
                if mode == "hash":
                    asset.update(hash_algo="sha256", hash_value=hashlib.sha256(apk.read_bytes()).hexdigest())
                info = dict(draft=False, prerelease=False, is_latest=True, tag_name=tag,
                            body="" if mode == "notes" else "QA release", assets=[asset])
                dest.write_text(json.dumps(info))
                return
            if url.startswith(root + "/-/git/raw/" + publish.BRANCH + "/"):
                assert url.rsplit("/", 1)[1] in ("update.json", "bootstrap.json")
                blob = git("--git-dir", remote, "show", publish.BRANCH + ":" + url.rsplit("/", 1)[1])
                dest.write_bytes(b"stale CDN" if mode == "stale" else blob)
                return
            assert url == f"{root}/-/releases/download/{tag}/{name}"
            observed.append(url)
            if mode == "404":
                raise OSError("anonymous asset unavailable")
            if mode == "corrupt":
                dest.write_bytes(b"broken")
            else:
                shutil.copyfile(apk, dest)

        result = publish.promote(identity=identity, key=args.qa / "tls.key" if mode == "badkey" else key,
                                 build_tools=args.tools, api=root, web=root, remote=str(remote), download=fetch,
                                 read_info=fetch, require_release=False)
        if mode == "hash":
            assert not observed
        return result

    def rejected(name, apk, tag, mode=None):
        before = head()
        try:
            promote(apk, tag, mode=mode)
        except (ValueError, OSError, subprocess.CalledProcessError):
            assert head() == before
            print("PASS", name, "previous ref preserved")
        else:
            raise AssertionError(name)

    assert promote(args.current, "qa-first") == f"published {low}"
    print("PASS bootstrap and first signed manifest")
    rejected("anonymous unavailable", args.target, "qa-next", "404")
    rejected("anonymous raw differs from Git", args.target, "qa-next", "stale")
    rejected("damaged file", args.target, "qa-next", "corrupt")
    rejected("empty release notes", args.target, "qa-next", "notes")
    rejected("wrong manifest key", args.target, "qa-next", "badkey")
    rejected("used release tag", args.target, "qa-first")
    rejected("same version code", args.current, "qa-other")
    if args.wrong_signer:
        rejected("wrong APK signer", args.wrong_signer, "qa-next")
    if args.foreign:
        rejected("foreign package", args.foreign, "qa-next")
    # Simulate a server-side ref policy rejection using native Git.
    hook = remote / "hooks/pre-receive"
    hook.write_text("#!/bin/sh\nexit 1\n")
    hook.chmod(0o700)
    rejected("rejected Git ref update", args.target, "qa-next")
    hook.unlink()
    assert promote(args.target, "qa-next") == f"published {high}"
    before = head()
    assert promote(args.target, "qa-next") == "already current" and head() == before
    assert promote(args.target, "qa-next", mode="hash") == "already current" and head() == before
    rejected("downgrade", args.current, "qa-old")
    feed = git("--git-dir", remote, "show", publish.BRANCH + ":update.json")
    assert publish.signed_payload(json.loads(feed), identity, temp)["versionCode"] == high
    print("PASS promotion, signature readback and two idempotent retries")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("qa", "current", "target", "tools", "wrong-signer", "foreign"):
        parser.add_argument("--" + name, type=Path, required=name not in ("wrong-signer", "foreign"))
    with tempfile.TemporaryDirectory(prefix="stable-qa-") as directory:
        verify(parser.parse_args(), Path(directory))
