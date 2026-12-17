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


if __name__ == '__main__':
    unittest.main()
