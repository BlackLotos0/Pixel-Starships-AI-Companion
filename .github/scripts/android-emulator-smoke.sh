#!/usr/bin/env bash
set -euo pipefail

serial="${ANDROID_SERIAL:-emulator-5554}"
package=com.blacklotos0.pixelstarships
apk=app/build/outputs/apk/debug/app-debug.apk

diagnostics() {
  echo "---- adb devices ----"
  timeout 10s adb devices -l || true
  echo "---- recent app/emulator logcat ----"
  timeout 15s adb -s "$serial" logcat -d -t 800 || true
}

fail() {
  local status="$1" description="$2"
  echo "FAILED: $description (exit $status)"
  diagnostics
  exit "$status"
}

adb_step() {
  local seconds="$1" description="$2"
  shift 2
  echo "==> $description"
  timeout "${seconds}s" adb -s "$serial" "$@" || fail "$?" "$description"
}

timeout 10s adb start-server || fail "$?" "Start adb server"
# sys.boot_completed alone does not guarantee PackageManager is ready.
# This deadline includes the adb calls, rather than 60 * 10s per call.
deadline=$((SECONDS + 60))
emulator_ready=false
while (( SECONDS < deadline )); do
  device_state="$(timeout 5s adb -s "$serial" get-state 2>/dev/null || true)"
  if [[ "$device_state" == "device" ]]; then
    boot_state="$(timeout 5s adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    if [[ "$boot_state" == "1" ]] &&
       timeout 5s adb -s "$serial" shell pm path android 2>/dev/null | grep -q '^package:'; then
      emulator_ready=true
      break
    fi
  fi
  sleep 2
done
[[ "$emulator_ready" == "true" ]] || fail 1 "Emulator and PackageManager did not become ready"

# CI run 52602554482 timed out after 60s installing the already verified APK.
# Give software-emulated PackageManager a bounded 180s. Do not treat timeout
# or a failed install as a successful smoke test.
adb_step 180 "Install debug APK (non-streaming)" install --no-streaming -r "$apk"
adb_step 30 "Confirm installed package" shell pm path "$package"
adb_step 30 "Force-stop before clean launch" shell am force-stop "$package"

# Only the clean launch is in scope; errors in other system apps must not
# make a healthy Companion launch fail. A log read failure still fails the test.
adb_step 15 "Clear crash and events buffers" logcat -b crash -b events -c
echo "==> Start MainActivity"
if launch_output="$(timeout 90s adb -s "$serial" shell am start -W -n "$package/.MainActivity" 2>&1)"; then
  printf '%s\n' "$launch_output"
  if ! grep -Eq '^Status: ok[[:space:]]*$' <<<"$launch_output" ||
     grep -Eqi '^Error:|Exception|Status: timeout' <<<"$launch_output"; then
    fail 1 "MainActivity launch did not report success"
  fi
else
  status=$?
  printf '%s\n' "$launch_output"
  fail "$status" "Start MainActivity"
fi

# Require the same main process to remain alive for three observations.
# A fast crash and automatic restart must not be classified as healthy.
app_pid=""
for attempt in $(seq 1 10); do
  app_pid="$(timeout 5s adb -s "$serial" shell pidof "$package" 2>/dev/null | tr -d '\r' || true)"
  [[ -n "$app_pid" ]] && break
  sleep 1
done
[[ -n "$app_pid" ]] || fail 1 "MainActivity process did not start"
for observation in 1 2 3; do
  sleep 3
  current_pid="$(timeout 5s adb -s "$serial" shell pidof "$package" 2>/dev/null | tr -d '\r' || true)"
  [[ "$current_pid" == "$app_pid" ]] || fail 1 "MainActivity process exited or restarted"
done

crash_log="$(timeout 15s adb -s "$serial" logcat -b crash -d)" || fail "$?" "Read crash buffer"
event_log="$(timeout 15s adb -s "$serial" logcat -b events -d -s am_anr am_crash)" || fail "$?" "Read targeted event buffer"
if grep -Eq 'Process: com\.blacklotos0\.pixelstarships([:,]|[[:space:]]|$)' <<<"$crash_log" ||
   grep -Eq 'am_(anr|crash).*[, ]com\.blacklotos0\.pixelstarships([:,]|[[:space:]]|$)' <<<"$event_log"; then
  printf '%s\n%s\n' "$crash_log" "$event_log"
  fail 1 "Companion crash or ANR detected after launch"
fi

echo "Android emulator smoke test passed: APK installed and MainActivity remained running."
