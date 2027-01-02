import os
import pathlib
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / ".github/scripts/android-emulator-smoke.sh"
ADB = r'''#!/usr/bin/env python3
import os, sys, pathlib
a = sys.argv[1:]
if a[:1] == ['-s']: a = a[2:]
mode = os.environ['SMOKE_MODE']
if a == ['get-state']: print('device')
elif a == ['shell','getprop','sys.boot_completed']: print('1')
elif a[:3] == ['shell','pm','path']: print('package:/system/base.apk')
elif a[:1] == ['install']:
    if mode == 'install_timeout': sys.exit(124)
    print('Success')
elif a[:4] == ['shell','am','start','-W']:
    print('Status: timeout' if mode == 'launch_timeout' else 'Status: ok')
elif a[:2] == ['shell','pidof']:
    state = pathlib.Path(os.environ['SMOKE_STATE'])
    count = int(state.read_text()) if state.exists() else 0
    state.write_text(str(count+1))
    print('777' if mode != 'restart' or count == 0 else '888')
elif a[:4] == ['logcat','-b','crash','-d']:
    if mode == 'log_failure': sys.exit(1)
    if mode == 'app_crash': print('FATAL EXCEPTION: main\nProcess: com.blacklotos0.pixelstarships, PID: 777')
    elif mode == 'unrelated_crash': print('FATAL EXCEPTION: main\nProcess: com.google.example, PID: 1')
elif a[:4] == ['logcat','-b','events','-d'] and mode == 'app_anr':
    print('I am_anr: [0,777,com.blacklotos0.pixelstarships,0,Executing service]')
'''

class EmulatorSmokeTest(unittest.TestCase):
    def run_case(self, mode, expected, message):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp)
            for name, code in [('adb', ADB), ('sleep', '#!/bin/sh\nexit 0\n')]:
                file = path / name
                file.write_text(code)
                file.chmod(0o755)
            env = dict(os.environ, PATH=f"{path}:{os.environ['PATH']}",
                       SMOKE_MODE=mode, SMOKE_STATE=str(path/'state'))
            result = subprocess.run(['bash', str(SCRIPT)], cwd=ROOT, env=env,
                                    capture_output=True, text=True, timeout=20)
            self.assertEqual(result.returncode, expected, result.stdout + result.stderr)
            self.assertIn(message, result.stdout)
    def test_happy_path(self): self.run_case('normal', 0, 'smoke test passed')
    def test_other_app_crash(self): self.run_case('unrelated_crash', 0, 'smoke test passed')
    def test_app_crash(self): self.run_case('app_crash', 1, 'Companion crash or ANR')
    def test_app_anr(self): self.run_case('app_anr', 1, 'Companion crash or ANR')
    def test_install_timeout(self): self.run_case('install_timeout', 124, 'Install debug APK')
    def test_launch_timeout(self): self.run_case('launch_timeout', 1, 'launch did not report success')
    def test_restart(self): self.run_case('restart', 1, 'exited or restarted')
    def test_log_read_failure(self): self.run_case('log_failure', 1, 'Read crash buffer')

if __name__ == '__main__':
    unittest.main()
