"""Materialize an isolated QA build. Existing directories are never overwritten."""
import argparse
import base64
import csv
import hashlib
import json
from pathlib import Path
import shutil
from zipfile import ZipFile

ROOT=Path(__file__).resolve().parents[1]
ASSETS='app/src/main/assets/'
LOCK=json.loads((ROOT/'distribution/profiles.json').read_text())
def digest(data):return hashlib.sha256(data).hexdigest()
def require(data,expected,label):
    if digest(data)!=expected:raise ValueError('Fingerprint mismatch: '+label)
    return data
def main():
    if (ROOT/'distribution/local-only.json').exists():
        raise SystemExit('This is a private materialized candidate. Prepare new overlays from the F.2.2 source archive.')
    ap=argparse.ArgumentParser()
    ap.add_argument('output',type=Path)
    ap.add_argument('--helpers',type=Path,required=True)
    ap.add_argument('--data',type=Path,required=True,help='local directory with the two exact data files or reference APK')
    ap.add_argument('--official-source',type=Path,help='private authorized source tree, official local QA profile only')
    ap.add_argument('--wechat',type=Path,help='self-builder supplied PNG, preserved byte-for-byte')
    args=ap.parse_args()
    out=args.output.resolve()
    if out==ROOT or ROOT in out.parents or out.exists():ap.error('Choose a new working directory outside the source tree')
    if args.official_source and args.wechat:ap.error('Official receiver cannot be overridden')
    inputs={}
    for path,locked in LOCK['displayHelpers'].items():
        inputs[path]=require((args.helpers/Path(path).name).read_bytes(),locked,path)
    for path,locked in LOCK['localResearchInputs'].items():
        if args.data.is_dir():data=(args.data/Path(path).name).read_bytes()
        else:
            with ZipFile(args.data) as z:data=z.read('assets/'+Path(path).name)
        inputs[path]=require(data,locked,path)
    pending=set(LOCK['localResearchInputs'])
    if args.official_source:
        for path,locked in LOCK['officialArt'].items():
            inputs[path]=require((args.official_source/path).read_bytes(),locked,path)
            pending.add(path)
        path=ASSETS+'remote-guide-images.json'
        public=json.loads((ROOT/path).read_text())
        official=json.loads((args.official_source/path).read_text())
        for key,locked in LOCK['officialGuideSlots'].items():
            uri=official['guide']['images'][key]
            require(base64.b64decode(uri.split(',')[1],validate=True),locked,key)
            public['guide']['images'][key]=uri
            # Preserve original suppression of the two web preview shots.
            public['guide']['sources'][key]={'start-1':'遥控界面参考图 · WebKit 示例状态','personal-1':'遥控界面参考图 · WebKit 示例状态'}.get(key,'悦伴主机 · 已验收操作参考图')
        inputs[path]=(json.dumps(public,ensure_ascii=False,separators=(',',':'))+'\n').encode()
        pending.add(path)
    elif args.wechat:
        from PIL import Image
        import io
        data=args.wechat.read_bytes()
        with Image.open(io.BytesIO(data)) as image:
            if image.format!='PNG' or max(image.size)>4096 or len(data)>8*1024*1024:raise ValueError('Expected a PNG no larger than 4096px / 8MiB')
            image.verify()
        inputs[ASSETS+'support/wechat.png']=data
        pending.add(ASSETS+'support/wechat.png')
    if ASSETS+'support/wechat.png' in inputs:
        path=ASSETS+'support/config.json';cfg=json.loads((ROOT/path).read_text());cfg['wechat']='wechat.png'
        inputs[path]=(json.dumps(cfg,ensure_ascii=False,indent=2)+'\n').encode()
    shutil.copytree(ROOT,out,ignore=shutil.ignore_patterns('.git','build','.gradle','.cxx','__pycache__'))
    manifest=out/'distribution/resources.tsv'
    with manifest.open() as f:rows={r['path']:r for r in csv.DictReader(f,delimiter='\t')}
    for path,data in inputs.items():
        dest=out/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(data)
        if path not in rows:rows[path]={'path':path,'scope_and_evidence':'Local QA input only.'}
        rows[path]['sha256']=digest(data)
        if path in pending:rows[path]['class']='pending'
    with manifest.open('w') as f:
        writer=csv.DictWriter(f,['path','sha256','class','scope_and_evidence'],delimiter='\t',lineterminator='\n')
        writer.writeheader();writer.writerows(rows.values())
    (out/'distribution/local-only.json').write_text(json.dumps({k:digest(inputs[k]) for k in sorted(pending)},indent=2))
    print(out)
if __name__=='__main__':main()
