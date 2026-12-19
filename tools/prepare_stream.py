"""Prepare pinned streaming dependencies in an isolated receiver build."""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import urllib.request
import zipfile

root = Path(__file__).resolve().parents[1]
pins = json.loads((root / 'distribution/stream-binaries.json').read_text())
parser = argparse.ArgumentParser()
parser.add_argument('--jars', type=Path, help='offline JAR directory, otherwise use Maven Central')
source = parser.add_mutually_exclusive_group(required=True)
source.add_argument('--apk', type=Path, help='Yueban 203 APK with the pinned native library')
source.add_argument('--native', type=Path, help='local NDK rebuild of libmoonlight-core.so')
args = parser.parse_args()
if not (root / 'distribution/local-only.json').is_file():
    parser.error('Run tools/prepare_local.py first and use its output directory')
groups = {'bcpkix-jdk15to18': 'bouncycastle', 'bcutil-jdk15to18': 'bouncycastle',
          'jcodec': 'jcodec', 'jmdns': 'jmdns', 'slf4j-api': 'slf4j'}
files = {}
for path, digest in pins.items():
    name = Path(path).name
    if name.endswith('.jar'):
        artifact, version = name[:-4].rsplit('-', 1)
        if args.jars:
            data = (args.jars / name).read_bytes()
        else:
            url = f'https://repo.maven.apache.org/maven2/org/{groups[artifact]}/{artifact}/{version}/{name}'
            with urllib.request.urlopen(url, timeout=60) as response:
                data = response.read(8 << 20)
    elif args.apk:
        with zipfile.ZipFile(args.apk) as archive:
            data = archive.read('lib/arm64-v8a/libmoonlight-core.so')
    else:
        data = args.native.read_bytes()
        # A different NDK working directory can change the 20-byte GNU build ID.
        if sha256(data[:736] + data[756:]).hexdigest() != '6c1934e69b56ee64b62db585f61d80da9382f4d28cf8bdd346d30882958b6738':
            raise ValueError('Check NDK version, ABI and platform')
        digest = sha256(data).hexdigest()
    if sha256(data).hexdigest() != digest:
        raise ValueError('Fingerprint mismatch for ' + name)
    files[root / 'stream' / path] = data
for target, data in files.items():
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(data)
print('Verified and installed', len(files), 'streaming dependencies')
