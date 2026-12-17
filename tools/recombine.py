"""Replace the four SPAKE2 libraries in an APK before receiver alignment and signing."""
import argparse
from copy import copy
from pathlib import Path
from zipfile import ZipFile

ABIS = ('arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('libraries', type=Path, help='one ABI/libspake2.so per ABI')
    parser.add_argument('output', type=Path, help='new unsigned output APK')
    args = parser.parse_args()
    replacements = {f'lib/{abi}/libspake2.so':
                    (args.libraries / abi / 'libspake2.so').read_bytes() for abi in ABIS}
    with ZipFile(args.apk) as src:
        entries = src.namelist()
        if len(entries) != len(set(entries)) or not replacements.keys() <= set(entries):
            parser.error('Input APK must contain one copy of each required library')
        with ZipFile(args.output, 'x') as dest:
            for entry in src.infolist():
                name = entry.filename
                parent, _, basename = name.rpartition('/')
                if parent == 'META-INF' and (basename.upper().endswith(('.RSA', '.DSA', '.EC', '.SF')) or basename.upper() == 'MANIFEST.MF'):
                    continue
                payload = replacements[name] if name in replacements else src.read(entry)
                metadata = copy(entry)
                metadata.extra = b''  # zipalign will calculate new per-entry alignment.
                dest.writestr(metadata, payload)

if __name__ == '__main__':
    main()
