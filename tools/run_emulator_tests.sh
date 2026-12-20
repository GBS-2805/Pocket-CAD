#!/usr/bin/env bash
# Runs Android instrumentation tests inside android-emulator-runner with a heartbeat
# and full device diagnostics on every exit (success, failure, or timeout).
# Usage: tools/run_emulator_tests.sh <debug|release> <diagnostic-name> [log-file]
set -uo pipefail

variant="${1:-debug}"
name="${2:-android}"
default_log="android-webview-test-${name}.log"
if [ "$variant" = "release" ]; then
  default_log="android-release-webview-test.log"
fi
log_file="${3:-$default_log}"
diag_dir="emulator-diagnostics/${name}"
mkdir -p "$diag_dir"

heartbeat() {
  while true; do
    {
      printf '%s' "$(date -u +%FT%TZ)"
      printf ' boot=%s' "$(timeout 8 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
      printf ' state=%s' "$(timeout 8 adb get-state 2>/dev/null | tr -d '\r' || echo offline)"
      printf ' resumed=%s\n' "$(timeout 8 adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E 'mResumedActivity|topResumedActivity' | tr -d '\r' | sed 's/^[[:space:]]*//' || true)"
    } >> "$diag_dir/heartbeat.log"
    sleep 20
  done
}

collect_diagnostics() {
  local status="$1"
  {
    echo "=== exit status: ${status} ==="
    echo "=== time: $(date -u +%FT%TZ) ==="
    echo "=== adb devices ==="
    timeout 10 adb devices 2>&1 || true
    echo "=== device props ==="
    timeout 15 adb shell 'getprop ro.build.version.sdk; getprop ro.product.cpu.abi; getprop sys.boot_completed' 2>&1 || true
    echo "=== webview update ==="
    timeout 15 adb shell dumpsys webviewupdate 2>&1 | head -120 || true
    echo "=== resumed activity ==="
    timeout 15 adb shell dumpsys activity activities 2>&1 | grep -E 'mResumedActivity|topResumedActivity' | head -20 || true
    echo "=== meminfo ==="
    timeout 20 adb shell dumpsys meminfo 2>&1 | head -80 || true
    echo "=== crash buffer ==="
    timeout 15 adb logcat -d -b crash -t 200 -v threadtime 2>&1 | tail -200 || true
    echo "=== main logcat tail ==="
    timeout 20 adb logcat -d -t 2500 -v threadtime 2>&1 | tail -400 || true
  } > "$diag_dir/summary.txt" 2>&1
  if [ -f "$log_file" ]; then
    cp -f "$log_file" "$diag_dir/gradle.log" 2>/dev/null || true
  fi
}

finish() {
  local status="$1"
  trap - EXIT INT TERM
  if [ -n "${hb_pid:-}" ]; then
    kill "$hb_pid" 2>/dev/null || true
    wait "$hb_pid" 2>/dev/null || true
  fi
  collect_diagnostics "$status"
  exit "$status"
}

trap 'status=$?; finish "$status"' EXIT
trap 'finish 143' INT TERM

heartbeat &
hb_pid=$!

echo "Starting emulator tests: variant=${variant} name=${name} log=${log_file}"
case "$variant" in
  debug)
    set -o pipefail
    ./gradlew :app:connectedDebugAndroidTest --console=plain 2>&1 | tee "$log_file"
    ;;
  release)
    set -o pipefail
    ./gradlew :app:connectedReleaseAndroidTest -Pformia.testBuildType=release --console=plain 2>&1 | tee "$log_file"
    ;;
  *)
    echo "Unknown variant: ${variant}" >&2
    exit 2
    ;;
esac
status=$?
exit "$status"
