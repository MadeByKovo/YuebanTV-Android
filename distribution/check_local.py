"""Local controlled inputs and product evidence. The public-release approval gate remains separate."""
import hashlib,json,re,struct,sys,zipfile
from pathlib import Path
from check_resources import ROOT,read_inventory,inspect
from check_apk import inspect_eden,inspect_staged_public
from check_acquisition import findings

def sha(data):return hashlib.sha256(data).hexdigest()
def inputs(stage='publicCandidate'):
    inv=read_inventory(ROOT/'distribution/resources.tsv')
    pins=json.loads((ROOT/'distribution/local-only.json').read_text())
    policy=json.loads((ROOT/'distribution/profiles.json').read_text())
    allowed=set(policy['officialArt'])|set(policy['localResearchInputs'])|{'app/src/main/assets/remote-guide-images.json'}
    issues=[]
    if not set(pins)<=allowed or not set(policy['localResearchInputs'])<=set(pins):issues.append('Invalid QA input set')
    issues+=inspect(ROOT,inv,True)
    for k,h in pins.items():
        if k not in inv or inv[k]['sha256']!=h or inv[k]['class']!='pending':issues.append('Bad local input '+k);continue
        if k in policy['localResearchInputs'] and h!=policy['localResearchInputs'][k]:issues.append('Wrong reference dataset '+k)
        if 'pending '+k in issues:issues.remove('pending '+k)
    return issues+inspect_staged_public(ROOT/'build'/stage/'approved', public=False)

def frozen_native(path):
    # NDK r27, rebuilt twice for flexible page sizes. Historical pins stay with 146.
    expected = {
        "lib/arm64-v8a/libspake2.so": "a72049fe3a63688dfd31315a87b7c299c4c26423bc67404f6f3c0de4fc612450",
        "lib/armeabi-v7a/libspake2.so": "4cdaecf0a990b20824a9062a825bd8858ea9ddf3c6f5ce6f9234708d00c1ae91",
        "lib/x86/libspake2.so": "8cfd45ced03d281cfee10e78ba827a545b02c1c12ec0bc49d5689854ce42a7af",
        "lib/x86_64/libspake2.so": "badeeb8475391ff357ea51f5678e25bf537f4f1e18e0e69e9105179f5013aae3"
    }
    with zipfile.ZipFile(path) as archive:
        actual = {name: sha(archive.read(name)) for name in archive.namelist()
                  if name.endswith('/libspake2.so')}
    return [] if actual == expected else ['Rebuilt SPAKE2 libraries differ from the verified 16 KiB build']

def class_descriptors(data):
    if not data.startswith(b'dex\n') or data[7:8] != b'\0':
        raise ValueError('Invalid DEX header')
    def word(pos):
        return struct.unpack_from('<I', data, pos)[0]
    string_table = word(60)
    type_table = word(68)
    class_count = word(96)
    class_table = word(100)
    found = set()
    for index in range(class_count):
        type_index = word(class_table + 32 * index)
        string_index = word(type_table + 4 * type_index)
        start = word(string_table + 4 * string_index)
        while data[start] & 128:
            start += 1
        start += 1
        end = data.index(b'\0', start)
        found.add(data[start:end])
    return found

def inspect_internal_dex(z, names, baseline, lost):
    # D8 merges the frozen debug shards in release. Check every compiled app class.
    def is_dex(name):
        return re.fullmatch(r'classes(?:[2-9]|[1-9][0-9]+)?\.dex', name) is not None
    dex = {name for name in names if is_dex(name)}
    expected = {'classes.dex'} | {f'classes{i}.dex' for i in range(2, len(dex) + 1)}
    if dex != expected or not dex <= baseline:
        return ['Unexpected release DEX layout']
    merged = set()
    trust = json.loads((ROOT/'distribution/stable-update.json').read_text())
    required_strings = {x.encode() for x in (trust['apkCertificate'], trust['manifestKey'],
                        'https://cnb.cool/', 'madebykovo/yueban-anzhuo', 'local.yueban.android')}
    for name in sorted(dex):
        data = z.read(name)
        descriptors = class_descriptors(data)
        if merged & descriptors:
            return ['Duplicate class across DEX shards']
        merged.update(descriptors)
        required_strings = {x for x in required_strings if x not in data}
        if b'https://localhost:18443/' in data:
            return ['Test update endpoint in internal release DEX']
    if required_strings:
        return ['Missing formal update identity in internal release DEX']
    classes = ROOT/'build/controlledInternal/app/intermediates/javac/publicCandidateRelease/compilePublicCandidateReleaseJavaWithJavac/classes'
    compiled = {('L' + p.relative_to(classes).with_suffix('').as_posix() + ';').encode()
                for p in classes.rglob('*.class')}
    stream = ROOT/'stream/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes'
    stream_classes = {('L' + p.relative_to(stream).with_suffix('').as_posix() + ';').encode()
                      for p in stream.rglob('*.class')}
    if b'Lcom/limelight/Game;' not in stream_classes:
        return ['No streaming classes to verify']
    if not compiled:
        return ['No compiled release classes to verify']
    missing = (compiled | stream_classes) - merged
    if missing:
        return ['Missing release class ' + item.decode() for item in sorted(missing)]
    lost.difference_update(name for name in baseline - dex if is_dex(name))
    return []

def apk(path, update_qa=False, internal_release=False):
    issues=findings(path)
    with zipfile.ZipFile(path) as z:
        issues+=inspect_eden(z,exclude_driver=True)
        names=z.namelist();baseline=set((ROOT/'distribution/baseline-entry-names.txt').read_text().splitlines())
        if len(set(names))!=len(names):issues.append('Duplicate archive path')
        # bcprov 1.87 no longer ships the three Picnic tables present in 1.81.
        # Keep the historical inventory intact. Reject reintroduced tables as new entries.
        baseline -= {f'org/bouncycastle/pqc/crypto/picnic/lowmcL{level}.bin.properties'
                     for level in (1, 3, 5)}
        new=set(names)-baseline;lost=baseline-set(names)
        if internal_release:
            issues += inspect_internal_dex(z, names, baseline, lost)
        elif not update_qa:
            # Debug D8 can shard project, library and external classes separately.
            shards={n for n in names if re.fullmatch(r'classes(?:[2-9]|[1-9][0-9]+)?\.dex', n)}
            if shards != {'classes.dex'} | {f'classes{i}.dex' for i in range(2,len(shards)+1)}:
                issues.append('Non-contiguous debug DEX sequence')
            merged=set()
            for name in shards:
                entries=class_descriptors(z.read(name))
                if merged & entries:
                    issues.append('Duplicate debug class in '+name)
                merged.update(entries)
            for classes in (ROOT/'build/publicCandidate/app/intermediates/javac/publicCandidateDebug/compilePublicCandidateDebugJavaWithJavac/classes',
                            ROOT/'stream/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes'):
                expected={('L'+p.relative_to(classes).with_suffix('').as_posix()+';').encode()
                          for p in classes.rglob('*.class')}
                if not expected or not expected <= merged:
                    issues.append('Missing debug classes from '+str(classes))
            new.difference_update(shards)
            lost.difference_update(n for n in baseline if re.fullmatch(r'classes[2-9]?\.dex',n))
        # Additional notices are sourced directly from the supplied editable distribution.
        notices=ROOT/'third_party/notices'
        permitted={'assets/'+p.relative_to(notices).as_posix() for p in notices.rglob('*') if p.is_file()}
        permitted.add('assets/phone-order.html')
        for page in ['phone-order.html','phone-setup.html','phone-remote.html']:
            entry='assets/'+page
            if entry not in names or z.read(entry)!=(ROOT/'app/src/main/assets'/page).read_bytes():
                issues.append('Phone settings asset differs '+page)
        # Exact paths from Media3 UI 1.8.0, transitive AndroidX AARs and generated profiles.
        media_entries=ROOT/'distribution/ambient-media-ui-entries.txt'
        permitted.update(media_entries.read_text().splitlines())
        stream=set((ROOT/'distribution/stream-entries.txt').read_text().splitlines())
        permitted.update(stream)
        issues+=['Missing stream resource '+n for n in sorted(stream-set(names))]
        # Pin the exact messages from bcprov and bcpkix 1.87.
        bc_messages = {
            'org/bouncycastle/pkix/CertPathReviewerMessages.properties': '9b25b70413de5dfb638e40852933d930d0d847432a5ab978c5d22ec9bf2f71a4',
            'org/bouncycastle/pkix/CertPathReviewerMessages_de.properties': '91080ffd9887e266ac2034a331c2a1e9906eb8b1af37c7c87104350c0c9121da',
            'org/bouncycastle/x509/CertPathReviewerMessages.properties': '9b25b70413de5dfb638e40852933d930d0d847432a5ab978c5d22ec9bf2f71a4',
            'org/bouncycastle/x509/CertPathReviewerMessages_de.properties': '91080ffd9887e266ac2034a331c2a1e9906eb8b1af37c7c87104350c0c9121da',
        }
        for entry, digest in bc_messages.items():
            if entry not in names or sha(z.read(entry)) != digest:
                issues.append('Bouncy Castle resource mismatch ' + entry)
        core='lib/arm64-v8a/libmoonlight-core.so'
        pins=json.loads((ROOT/'distribution/stream-binaries.json').read_text())
        if core in names:
            binary=z.read(core)
            valid=sha(binary)==pins['src/main/jniLibs/arm64-v8a/libmoonlight-core.so']
            if not internal_release:
                valid |= sha(binary[:736]+binary[756:])=='6c1934e69b56ee64b62db585f61d80da9382f4d28cf8bdd346d30882958b6738'
            if not valid:
                issues.append('Streaming core mismatch')
        for name in ('LICENSE.txt','SHIELD-LICENSE'):
            entry='assets/licenses/'+name
            if entry in names and z.read(entry)!=(ROOT/'stream'/name).read_bytes():
                issues.append('Stream notice mismatch '+name)
        if update_qa:
            permitted.update({'res/raw/test_ca.pem', 'res/xml/local_test_tls.xml'})
        cfg=json.loads(z.read('assets/support/config.json'))
        if not cfg['wechat']:lost.discard('assets/support/wechat.png')
        issues+=['Unexpected APK entry '+n for n in sorted(new-permitted)]
        issues+=['Missing APK entry '+n for n in sorted(lost)]
        for p in notices.rglob('*'):
            if p.is_file():
                k='assets/'+p.relative_to(notices).as_posix()
                if k not in names or z.read(k)!=p.read_bytes():issues.append('Notice differs '+k)
        for rel in ('game-title-index.json','classic-initials.txt','remote-guide-images.json','hdmi-cutout.jar','hdmi-physical-panel.jar','hdmi-display-wrapper.jar','classic-crt.webp'):
            if z.read('assets/'+rel)!=(ROOT/'app/src/main/assets'/rel).read_bytes():issues.append('Asset differs '+rel)
        if cfg['wechat'] and z.read('assets/support/wechat.png')!=(ROOT/'app/src/main/assets/support/wechat.png').read_bytes():issues.append('Wrong recipient image')
    return issues
if __name__=='__main__':
    if sys.argv[1:] == ['--internal-inputs']:
        errors=inputs('controlledInternal')
    elif len(sys.argv) == 3 and sys.argv[2] == '--frozen-native':
        errors=frozen_native(Path(sys.argv[1]))
    elif len(sys.argv)==1:
        errors=inputs()
    else:
        errors=apk(Path(sys.argv[1]), sys.argv[2:] == ["--update-qa"], sys.argv[2:] == ["--internal-apk"])
    for e in errors:print(e)
    print('Local QA findings:',len(errors))
    sys.exit(bool(errors))
