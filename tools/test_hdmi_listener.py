import os
from pathlib import Path
import subprocess
import tempfile
import unittest


PANEL = Path(__file__).resolve().parents[1] / 'app/src/main/assets/hdmi_panel.sh'


class HdmiPanelGuardTest(unittest.TestCase):
    def check_guard(self, home, lock, expected):
        with tempfile.TemporaryDirectory() as directory:
            lock_file = Path(directory) / 'rc4.lock'
            lock_file.write_text(lock + '\n')
            guard = PANEL.read_text().split("shared_guard='\n", 1)[1].split("\n'\n", 1)[0]
            guard = guard.replace('/data/local/tmp/yb731panel.lock', str(lock_file))
            functions = """
cmd() { printf '%s\\n' "$TEST_HOME"; }
flock() {
    [ "$*" = "-n 0" ] && read -r status && [ "$status" = free ]
}
"""
            result = subprocess.run(
                ['sh', '-c', functions + 'shared_allowed() {\n' + guard + '\n}\nshared_allowed'],
                env={**os.environ, 'TEST_HOME': home},
                check=False,
            )
            self.assertEqual(expected, result.returncode)

    def test_existing_unlocked_rc4_file_is_not_a_conflict(self):
        self.check_guard('local.yueban.android/.HomeActivity', 'free', 0)

    def test_held_rc4_lock_blocks_ordinary_monitor(self):
        self.check_guard('local.yueban.android/.HomeActivity', 'busy', 1)

    def test_rc4_default_home_blocks_ordinary_even_without_a_held_lock(self):
        self.check_guard('local.yueban.android.templaterc4/.HomeActivity', 'free', 1)


    def test_upgrade_disconnect_density(self):
        script = PANEL.read_text()
        func = "release_orphan_density() (" + script.split("release_orphan_density() (",1)[1].split("panel_user=$(am",1)[0]
        with tempfile.TemporaryDirectory() as directory:
            lock = Path(directory) / 'lock'
            lock.touch()
            func = func.replace('/data/local/tmp/yueban-standard-hdmi-density.lock',str(lock))
            stub = """
panel_user=0
shared=shared
[ "$CASE" != standard ] || shared=
am() { if [ "$CASE" = user ]; then echo 10; else echo 0; fi; }
flock() { [ "$CASE" != busy ]; }
settings() {
    case "$*" in
        *lease_v2) case "$CASE" in manual) echo user;; absent) echo null;; *) echo reset:320;; esac;;
        *) if [ "$CASE" = legacy ]; then echo reset; else echo null; fi;;
    esac
}
unzip() { echo 'echo "$0 $1"'; }
cmd() {
    [ "$CASE" != failed ] || return 1
    echo "Display id 0: type INTERNAL"
    if [ "$CASE" = replug ]; then echo "type EXTERNAL"; fi
}
shared_allowed() { [ "$CASE" != conflict ]; }
log() { :; }
"""
            for case in ['upgrade','standard','user','busy','manual','absent','legacy','failed','replug','conflict']:
                with self.subTest(case=case):
                    result = subprocess.run(['sh','-c',stub+func+'release_orphan_density'],
                        env={**os.environ, 'CASE':case}, text=True, capture_output=True)
                    self.assertEqual('density disconnect' if case=='upgrade' else '', result.stdout.strip())
                    self.assertEqual(1 if case in ['failed','replug','conflict'] else 0, result.returncode,result.stderr)

    def test_mirror_policy(self):
        source = PANEL.parents[4] / 'tools/hdmi-cutout'
        java = Path(os.environ['JAVA_HOME']) / 'bin' if 'JAVA_HOME' in os.environ else Path()
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run([java / 'javac', '--release', '8', '-encoding', 'UTF-8', '-d', directory,
                            source / 'HdmiCutout.java', source / 'HdmiCutoutTest.java'], check=True)
            subprocess.run([java / 'java', '-cp', directory, 'HdmiCutoutTest'], check=True)

    def test_shared_and_standard_monitor_own_policy(self):
        script = PANEL.read_text()
        monitor = script.split("setsid sh -c '", 1)[1].split("' yueban-ordinary-hdmi", 1)[0]
        self.assertIn('flock -n 0', monitor)
        self.assertIn('exec app_process / HdmiCutout "$policy" "$owner"', monitor)
        self.assertIn('kill -0 "$cutout"', monitor)
        self.assertIn('yueban-mirror-cutout-active', monitor)
        self.assertIn('    watch_cutout\n', monitor)
        self.assertNotIn('hdmi_density_watch.sh', monitor)
        self.assertEqual(1, script.count('app_process / HdmiCutout'))
        subprocess.run(['sh','-n',PANEL],check=True)


if __name__ == '__main__':
    unittest.main()
