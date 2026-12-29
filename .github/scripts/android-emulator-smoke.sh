#!/usr/bin/env bash
set -euo pipefail

adb start-server
emulator_ready=false
for attempt in $(seq 1 60); do
  device_state="$(adb -s emulator-5554 get-state 2>/dev/null || true)"
  if [[ "$device_state" == "device" ]]; then
    boot_state="$(adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    if [[ "$boot_state" == "1" ]]; then
      emulator_ready=true
      break
    fi
  fi
  sleep 2
done

if [[ "$emulator_ready" != "true" ]]; then
  echo "Android emulator did not become ready within 120 seconds after runner boot."
  adb devices -l || true
  adb -s emulator-5554 logcat -d -t 300 || true
  exit 1
fi

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am force-stop com.blacklotos0.pixelstarships || true
adb shell am start -W -n com.blacklotos0.pixelstarships/.MainActivity

app_running=false
for attempt in $(seq 1 20); do
  app_pid="$(adb shell pidof com.blacklotos0.pixelstarships 2>/dev/null || true)"
  if [[ -n "$app_pid" ]]; then
    app_running=true
    break
  fi
  sleep 1
done

if [[ "$app_running" != "true" ]]; then
  echo "MainActivity did not remain running after launch."
  adb logcat -d -t 500 || true
  exit 1
fi

adb logcat -d -t 1000 > /tmp/pixel-starships-logcat.txt
if grep -Eq "FATAL EXCEPTION|ANR in com\.blacklotos0\.pixelstarships" /tmp/pixel-starships-logcat.txt; then
  echo "Application crash or ANR detected after launch."
  cat /tmp/pixel-starships-logcat.txt
  exit 1
fi

echo "Android emulator smoke test passed: APK installed and MainActivity remained running."
