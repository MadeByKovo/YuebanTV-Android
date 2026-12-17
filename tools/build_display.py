"""Build all three helper assets from editable sources and verify release locks."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
REV = 'dc8a55a24c27ae78ae202b5a3288da681d0f141a'
def run(*args, cwd=None):
    subprocess.run(args, cwd=cwd, check=True)

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('scrcpy',type=Path,help='clean regular git clone at the frozen commit')
    ap.add_argument('output',type=Path)
    ap.add_argument('--offline',action='store_true')
    ap.add_argument('--init-script',type=Path,help='optional local repository mirror configuration')
    args=ap.parse_args()
    repo=args.scrcpy.resolve(); out=args.output.resolve(); out.mkdir(parents=True,exist_ok=True)
    if subprocess.check_output(['git','rev-parse','HEAD'],cwd=repo,text=True).strip()!=REV:
        raise SystemExit('Wrong scrcpy revision')
    run('git','diff','--exit-code','HEAD','--',cwd=repo)
    sdk=Path(os.environ['ANDROID_HOME'])
    stubs=sdk/'platforms/android-35/android.jar'
    jdk=Path(os.environ['JAVA_HOME'])
    with tempfile.TemporaryDirectory() as tmp:
        for name,source,target,api in [
          ('PhonePanel','third_party/display_helpers/PhonePanel.java','hdmi-physical-panel.jar',34),
          ('HdmiCutout','tools/hdmi-cutout/HdmiCutout.java','hdmi-cutout.jar',26)]:
            classes=Path(tmp)/name; classes.mkdir()
            run(jdk/'bin/javac','--release','8','-classpath',stubs,'-d',classes,ROOT/source)
            libs=['--lib',stubs] if name=='PhonePanel' else []
            run(sdk/'build-tools/35.0.0/d8',*libs,'--min-api',str(api),'--output',out/target,*classes.glob('*.class'))
    env=dict(os.environ)
    env['ANDROID_HOME']=env.get('SCRCPY_ANDROID_HOME',env['ANDROID_HOME'])
    if env.get('SCRCPY_GRADLE_HOME'): env['GRADLE_USER_HOME']=env['SCRCPY_GRADLE_HOME']
    cmd=['./gradlew','--no-configuration-cache','--max-workers=3','--console=plain']
    if args.offline: cmd.append('--offline')
    if args.init_script: cmd.extend(['-I',str(args.init_script.resolve())])
    subprocess.run(cmd+[':server:clean',':server:assembleRelease'],cwd=repo,env=env,check=True)
    shutil.copyfile(repo/'server/build/outputs/apk/release/server-release-unsigned.apk',out/'hdmi-display-wrapper.jar')
    import csv
    with (ROOT/'distribution/resources.tsv').open() as stream:
        for row in csv.DictReader(stream,delimiter='\t'):
            if row['path'].endswith(('.jar',)) and '/assets/hdmi-' in row['path']:
                asset=out/Path(row['path']).name
                actual=hashlib.sha256(asset.read_bytes()).hexdigest()
                if actual!=row['sha256']:raise SystemExit(f'{asset.name}: unexpected {actual}')
                print(asset.name,actual)

if __name__=='__main__':main()
