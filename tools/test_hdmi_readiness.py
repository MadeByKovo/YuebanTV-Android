"""Exercise the real launcher with a short pgrep command line window as on SM-F731N."""
import os
import subprocess
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

PANEL = Path(__file__).resolve().parents[1] / 'app/src/main/assets/hdmi_panel.sh'


class PanelReadinessTest(unittest.TestCase):
    def run_panel(self, case):
        script = PANEL.read_text()
        monitor = script.split("setsid sh -c '", 1)[1].split("' yueban-ordinary-hdmi", 1)[0]
        prefix = ("sh -c " + monitor + " yueban-ordinary-hdmi").encode()[:4096].decode()
        stubs = r"""
cmd() {
  if [ "$CASE" = conflict ]; then echo local.yueban.android.templaterc4/.Home;
  else echo local.yueban.android/.Home; fi
}
pm() { echo package:/active/base.apk; }
setsid() { echo launch >> "$TRACE"; }
sleep() { :; }
pgrep() {
  [ "$1" = -f ] || return 1
  printf '%s\n' "$PREFIX" | grep -Eq -- "$2" || return 1
  case "$CASE" in
    absent) return 1;;
    cold) [ -s "$TRACE" ] || return 1;;
  esac
  echo 17
  echo 42
}
readlink() {
  case "$1" in
    /proc/42/fd/0) [ "$CASE" = lock ] || echo /data/local/tmp/yueban-standard-hdmi-panel.lock;;
    /proc/42/fd/7) if [ "$CASE" = stale ]; then echo /old/base.apk; else echo /active/base.apk; fi;;
    /proc/42/fd/9) [ "$CASE" = jar ] || echo /data/local/tmp/yueban-physical-panel.abc123/panel.jar;;
    *) return 1;;
  esac
}
"""
        with TemporaryDirectory() as d:
            trace = Path(d) / 'launches'
            result = subprocess.run(['sh', '-c', stubs + script, 'hdmi-panel', 'shared'],
                                    capture_output=True, text=True, check=True, timeout=5,
                                    env=dict(os.environ, CASE=case, PREFIX=prefix, TRACE=str(trace)))
            return result.stdout.strip(), trace.read_text().splitlines() if trace.exists() else []

    def test_live_owner_is_acknowledged_without_duplicate_launch(self):
        self.assertEqual(('YUEBAN_SHARED_PANEL_READY', []), self.run_panel('live'))

    def test_cold_start_acknowledges_new_monitor(self):
        self.assertEqual(('YUEBAN_SHARED_PANEL_READY', ['launch']), self.run_panel('cold'))

    def test_no_false_success_on_old_apk_missing_fd_or_missing_monitor(self):
        for case in ('lock', 'stale', 'jar', 'absent'):
            with self.subTest(case=case):
                self.assertEqual(('', ['launch']), self.run_panel(case))

    def test_conflict_wins_even_with_live_owner(self):
        self.assertEqual(('YUEBAN_SHARED_PANEL_BUSY', []), self.run_panel('conflict'))


if __name__ == '__main__':
    unittest.main()
