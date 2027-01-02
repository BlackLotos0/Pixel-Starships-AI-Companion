#!/usr/bin/env bash
set -euo pipefail

diagnostics() {
  echo "---- adb devices ----"
  timeout 10s adb devices -l || true
  echo "---- recent app/emulator logcat ----"
  timeout 15s adb logcat -d -t 800 || true
}

adb_step() {
  local description="$1"
  shift
  echo "==> $description"
  if timeout 60s adb "$@"; then
    return 0
  else
    local status=$?
    echo "FAILED: $description (exit $status)"
    diagnostics
    exit "$status"
  fi
}

adb start-server
emulator_ready=false
for attempt in $(seq 1 60); do
  device_state="$(timeout 10s adb -s emulator-5554 get-state 2>/dev/null || true)"
  if [[ "$device_state" == "device" ]]; then
    boot_state="$(timeout 10s adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    if [[ "$boot_state" == "1" ]]; then
      emulator_ready=true
      break
    fi
  fi
  sleep 2
done

if [[ "$emulator_ready" != "true" ]]; then
  echo "Android emulator did not become ready within 120 seconds after runner boot."
  diagnostics
  exit 1
fi

adb_step "Install debug APK" -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
timeout 30s adb -s emulator-5554 shell am force-stop com.blacklotos0.pixelstarships || true
adb_step "Start MainActivity" -s emulator-5554 shell am start -W -n com.blacklotos0.pixelstarships/.MainActivity

app_running=false
for attempt in $(seq 1 20); do
  app_pid="$(timeout 10s adb -s emulator-5554 shell pidof com.blacklotos0.pixelstarships 2>/dev/null || true)"
  if [[ -n "$app_pid" ]]; then
    app_running=true
    break
  fi
  sleep 1
done

if [[ "$app_running" != "true" ]]; then
  echo "MainActivity did not remain running after launch."
  diagnostics
  exit 1
fi

timeout 15s adb -s emulator-5554 logcat -d -t 1000 > /tmp/pixel-starships-logcat.txt || true
if grep -Eq "FATAL EXCEPTION|ANR in com\\.blacklotos0\\.pixelstarships" /tmp/pixel-starships-logcat.txt; then
  echo "Application crash or ANR detected after launch."
  cat /tmp/pixel-starships-logcat.txt
  exit 1
fi

echo "Android emulator smoke test passed: APK installed and MainActivity remained running."
