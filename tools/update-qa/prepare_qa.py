"""Create disposable identities for an isolated QA build, outside the source checkout."""
from pathlib import Path
import argparse
import base64
import hashlib
import json
import os
import secrets
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("directory", type=Path, help="new private directory outside the source repository")
args = parser.parse_args()
directory = args.directory.resolve()
if Path(__file__).resolve().parents[2] in (directory, *directory.parents):
    raise SystemExit("Choose a private directory outside the checkout")
os.umask(0o077)
directory.mkdir(mode=0o700, exist_ok=False)
password = secrets.token_urlsafe(32)
(directory / "store-password").write_text(password)
environment = {**os.environ, "QA_EPHEMERAL_PASS": password}


def run(*args):
    return subprocess.run(args, cwd=directory, env=environment, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL, check=True).stdout


run("keytool", "-genkeypair", "-alias", "isolated", "-keyalg", "RSA", "-keysize", "2048",
    "-validity", "30", "-keystore", "qa.p12", "-storetype", "PKCS12",
    "-storepass:env", "QA_EPHEMERAL_PASS", "-keypass:env", "QA_EPHEMERAL_PASS",
    "-dname", "CN=Disposable Yueban QA")
cert = run("keytool", "-exportcert", "-alias", "isolated", "-keystore", "qa.p12", "-storepass:env", "QA_EPHEMERAL_PASS")
run("openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", "metadata.pem")
key = run("openssl", "pkey", "-in", "metadata.pem", "-pubout", "-outform", "DER")
(directory / "identity.json").write_text(json.dumps(dict(apkCertificate=hashlib.sha256(cert).hexdigest(),
                                                        manifestKey=base64.b64encode(key).decode())))
(directory / "res/raw").mkdir(parents=True)
(directory / "res/xml").mkdir()
run("openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "10", "-keyout", "tls.key",
    "-out", "res/raw/test_ca.pem", "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost")
(directory / "res/xml/local_test_tls.xml").write_text(
    '<network-security-config><base-config cleartextTrafficPermitted="true"><trust-anchors>'
    '<certificates src="system"/></trust-anchors></base-config><domain-config><domain>localhost</domain>'
    '<trust-anchors><certificates src="@raw/test_ca"/></trust-anchors></domain-config></network-security-config>')
(directory / "AndroidManifest.xml").write_text(
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android">'
    '<application android:networkSecurityConfig="@xml/local_test_tls"/></manifest>')
