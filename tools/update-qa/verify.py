"""Run opt-in Robolectric HTTPS tests in a dedicated offline Gradle worker (two signed APKs)."""
from argparse import ArgumentParser
import base64
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import shutil
import ssl
import subprocess
import tempfile
import threading


def inspect_apk(apk, name, temp, tools):
    badging = subprocess.check_output([tools / "aapt", "dump", "badging", apk], text=True)
    identity = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    if not identity or identity[1] != "local.yueban.android":
        raise ValueError("Expected a signed ordinary-edition APK")
    verified = subprocess.check_output([tools / "apksigner", "verify", "--print-certs-pem", apk], text=True)
    cert = re.findall(r"-----BEGIN CERTIFICATE-----([A-Za-z0-9+=/\s]+)-----END CERTIFICATE-----", verified)
    if len(cert) != 1:
        raise ValueError("Expected exactly one verified signer")
    der = base64.b64decode(cert[0])
    (temp / (name + ".der")).write_bytes(der)
    with apk.open("rb") as stream:
        sha = hashlib.sha256()
        while chunk := stream.read(1 << 20):
            sha.update(chunk)
    data = dict(package=identity[1], code=int(identity[2]), name=identity[3], sha256=sha.hexdigest())
    (temp / (name + ".json")).write_text(json.dumps(data))
    return data, der


def run(args):
    root = Path(__file__).resolve().parents[2]
    with tempfile.TemporaryDirectory(prefix="yueban-update-qa-") as scratch:
        temp = Path(scratch)
        installed, current_der = inspect_apk(args.current, "current", temp, args.tools)
        target, target_der = inspect_apk(args.target, "target", temp, args.tools)
        if current_der != target_der or target["code"] <= installed["code"]:
            raise ValueError("Need a same-signer test successor with higher versionCode")
        for info in (installed, target):
            print(json.dumps(info), flush=True)
        print("Signer SHA-256:", hashlib.sha256(target_der).hexdigest(), flush=True)
        feed = dict(schema=2, channel="stable", repository="madebykovo/yueban-anzhuo", tag="qa",
                    apkCertificate=hashlib.sha256(target_der).hexdigest(), packageName=target["package"], versionCode=target["code"],
                    versionName=target["name"], releaseNotes="\n".join("第 %02d 条内部测试说明" % i for i in range(1, 65)),
                    size=args.target.stat().st_size, apk="after.apk", sha256=target["sha256"])
        payload = json.dumps(feed, ensure_ascii=False).encode()
        signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign",
                                             args.qa_directory / "metadata.pem"], input=payload)
        (temp / "feed").write_text(json.dumps(dict(payload=base64.b64encode(payload).decode(),
                                                   signature=base64.b64encode(signature).decode())))
        (temp / "requests").touch()
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
                        "-keyout", temp / "key.pem", "-out", temp / "server.crt", "-subj", "/CN=localhost",
                        "-addext", "subjectAltName=DNS:localhost"], stderr=subprocess.DEVNULL, check=True)

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                routes = {"/update.json": (temp / "feed", "application/json"),
                          "/after.apk": (args.target, "application/vnd.android.package-archive")}
                if self.path not in routes:
                    self.send_error(404)
                    return
                path, content_type = routes[self.path]
                with (temp / "requests").open("a") as log:
                    log.write(self.path + "\n")
                if not path.is_file():
                    self.send_error(404)
                    return
                self.send_response(200)
                self.send_header("Content-Type", content_type)
                self.send_header("Content-Length", str(path.stat().st_size))
                self.end_headers()
                with path.open("rb") as content:
                    shutil.copyfileobj(content, self.wfile)

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            (temp / "port").write_text(str(server.server_address[1]))
            tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            tls.load_cert_chain(temp / "server.crt", temp / "key.pem")
            server.socket = tls.wrap_socket(server.socket, server_side=True)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            env = os.environ.copy()
            env["YUEBAN_UPDATE_QA_DIR"] = str(temp)
            try:
                subprocess.run([str(root / "gradlew"), "--offline", "--console=plain", "--max-workers=3",
                                "-I", str(root / "tools/update-qa/init.gradle"), "-PrebuildSpake2=true",
                                "-PlocalReceiverQa=true", f"-PupdateQaDirectory={args.qa_directory}",
                                ":app:testPublicCandidateDebugUnitTest", "--tests", "*.InternalUpdateFlowTest",
                                "--rerun"], cwd=root, env=env, check=True)
                junit = root / "build/publicCandidate/app/test-results/testPublicCandidateDebugUnitTest/TEST-local.yueban.independent.InternalUpdateFlowTest.xml"
                evidence = root / "app/build/reports/internal-update-qa/verified.xml"
                evidence.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(junit, evidence)
                print("JUnit report:", evidence, flush=True)
            finally:
                server.shutdown()
                thread.join()
                print("Loopback HTTPS requests:", (temp / "requests").read_text().splitlines(), flush=True)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("current", type=Path)
    parser.add_argument("target", type=Path)
    parser.add_argument("--tools", required=True, type=Path, help="Android SDK build-tools directory")
    parser.add_argument("--qa-directory", required=True, type=Path)
    run(parser.parse_args())
