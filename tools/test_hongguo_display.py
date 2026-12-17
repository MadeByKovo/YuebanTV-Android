"""Run the packaged script with isolated, deterministic Android command doubles."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os, subprocess, unittest

ASSET = Path(__file__).resolve().parents[1]/'app/src/main/assets/hongguo_display.sh'
MOCK = r'''#!/bin/sh
case "${0##*/}" in
setsid) exec "$@";;
flock) [ "$SCENARIO" != busy ];;
timeout) shift; exec "$@";;
log) echo "log $*" >> events;;
cmd) [ "$SCENARIO" = missing ] || echo com.phoenix.read/.Main;;
sleep)
    if [ "$1" = 0.1 ]; then /bin/sleep 0.015
    else echo tick >> events; fi;;
wm)
    [ "$1" = size ] || { echo "forbidden $*" >> events; exit 2; }
    if [ $# -eq 1 ]; then
        echo "Physical size: $PANEL"
        [ ! -s current ] || echo "Override size: $(cat current)"
        exit 0
    fi
    echo "size $2" >> events
    if [ "$SCENARIO" = retry ] && [ "$2" = "$BASE" ] && [ ! -e retried ]; then
        touch retried; exit 1
    fi
    if [ "$2" = reset ]; then : > current; else printf "%s" "$2" > current; fi
    if [ "$SCENARIO" = writefail ] && [ "$2" != "$BASE" ]; then exit 1; fi
    exit 0;;
am)
    echo "$*" >> events
    case "$1" in
    force-stop) [ "$SCENARIO" != stopfail ];;
    start)
        touch launched
        case "$SCENARIO" in
        fail) exit 1;;
        timeout) exit 124;;
        external) printf "1440x2560" > current;;
        signal) kill -TERM "$PPID";;
        esac;;
    *) echo forbidden >> events; exit 2;;
    esac;;
dumpsys)
    echo "Display: mDisplayId=2"
    echo " mCurrentFocus=Window{99 u0 com.phoenix.read/.ShortSeriesLandActivity}"
    echo "Display: mDisplayId=0"
    page=com.phoenix.read/.ShortSeriesActivity
    if [ -f launched ]; then
        count=$(cat count 2>/dev/null || echo 0); echo $((count+1)) > count
        case "$SCENARIO" in
        land) page=com.phoenix.read/.ShortSeriesLandActivity;;
        exit) [ "$count" -lt 1 ] || page=local.yueban.android/.HomeActivity;;
        null) page=null;;
        gap) [ "$count" -ge 2 ] || page=null;;
        esac
    else
        case "$SCENARIO" in
        foreign) page=other/.Home;;
        home) page=local.yueban.android/.HomeActivity;;
        playing) page=com.phoenix.read/.ShortSeriesLandActivity;;
        esac
    fi
    echo " mCurrentFocus=Window{0 u0 $page}"
    echo "Display: mDisplayId=1"; echo " mCurrentFocus=null";;
*) exit 9;;
esac
'''
class TestRepair(unittest.TestCase):
    def replay(self, mode='feed', base='1280x1920', panel='1080x2640', ok=True):
        with TemporaryDirectory() as d:
            p=Path(d)
            mock=p/'mock'
            mock.write_text(MOCK)
            mock.chmod(0o755)
            for command in 'setsid flock timeout log cmd sleep wm am dumpsys'.split():
                (p/command).symlink_to(mock)
            (p/'current').write_text(base)
            (p/'events').touch()
            text=ASSET.read_text().replace('/data/local/tmp/',d+'/')
            (p/'asset.sh').write_text(text)
            r=subprocess.run(['/bin/sh','asset.sh'],env=dict(os.environ,PATH=d+':/bin:/usr/bin',
                BASE=base, PANEL=panel, SCENARIO=mode),cwd=p,timeout=7,capture_output=True,text=True)
            lines=(p/'events').read_text().splitlines()
            self.assertFalse(any('forbidden' in x for x in lines))
            self.assertEqual('1440x2560' if mode=='external' else base,(p/'current').read_text(),lines)
            self.assertEqual(r.returncode==0,ok,(r.stderr,lines))
            return lines
    def test_preselection_restore(self):
        lines=self.replay()
        self.assertEqual(['size 1280x2844','size 1280x1920'],[x for x in lines if x.startswith('size ')])
        self.assertLess(lines.index('force-stop com.phoenix.read'),lines.index('size 1280x2844'))
        self.assertTrue(any(x.startswith('start -W --display 0 ') for x in lines))
        self.assertGreater(lines.count('tick'),0)
        self.assertLessEqual(lines.count('tick'),16)
    def test_16_9(self):
        self.assertIn('size 1080x2400',self.replay('home','1080x1920'))
    def test_reset_if_previously_native(self):
        self.assertIn('size reset',self.replay('feed','','1080x1920'))
    def test_phone_already_tall(self):
        self.assertFalse(any(x.startswith('size ') for x in self.replay('feed','')))
    def test_other_owner(self):
        self.assertNotIn('size 1280x1920',self.replay('external'))
    def test_rejected_write(self): self.replay('writefail',ok=False)
    def test_retry_restore(self): self.assertEqual(2,self.replay('retry').count('size 1280x1920'))
    def test_return_home(self): self.assertEqual(1,self.replay('exit').count('tick'))
    def test_land(self): self.assertNotIn('tick',self.replay('land'))
    def test_already_playing(self): self.assertEqual([],self.replay('playing'))
    def test_timeout(self): self.replay('timeout',ok=False)
    def test_focus_gap(self): self.replay('gap')
    def test_never_focused(self): self.replay('null',ok=False)
    def test_foreign_focus(self): self.assertEqual([],self.replay('foreign',ok=False))
    def test_launch_failed(self): self.replay('fail',ok=False)
    def test_interrupted(self): self.replay('signal',ok=False)
    def test_invalid_original(self): self.assertEqual([],self.replay('feed','not-a-size',ok=False))
    def test_missing(self): self.assertEqual([],self.replay('missing',ok=False))
    def test_busy(self): self.assertEqual([],self.replay('busy',ok=False))
    def test_stop_failed(self): self.assertEqual(['force-stop com.phoenix.read'],self.replay('stopfail',ok=False))

if __name__ == '__main__': unittest.main()
