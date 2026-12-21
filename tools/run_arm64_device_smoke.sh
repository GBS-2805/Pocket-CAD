#!/usr/bin/env bash
# Real ARM64 Android device smoke test for a self-hosted runner or a USB-connected phone.
# Requirements: adb, Java 21, Android SDK, a connected unlocked ARM64 device, network/cache
# warm enough for Gradle. Runs the full debug instrumentation suite against the device.
set -euo pipefail

if ! command -v adb >/dev/null 2>&1; then
  echo "adb is required on PATH" >&2
  exit 2
fi

serial="${ANDROID_SERIAL:-}"
adb_args=()
if [ -n "$serial" ]; then
  adb_args=(-s "$serial")
fi
state="$(adb "${adb_args[@]}" get-state 2>/dev/null | tr -d '\r' || true)"
if [ "$state" != "device" ]; then
  echo "No ready Android device found (adb state: ${state:-none})." >&2
  adb devices >&2 || true
  exit 3
fi

abi="$(adb "${adb_args[@]}" shell getprop ro.product.cpu.abi | tr -d '\r')"
cpu_abilist="$(adb "${adb_args[@]}" shell getprop ro.product.cpu.abilist | tr -d '\r')"
model="$(adb "${adb_args[@]}" shell getprop ro.product.model | tr -d '\r')"
release="$(adb "${adb_args[@]}" shell getprop ro.build.version.release | tr -d '\r')"
sdk="$(adb "${adb_args[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
webview="$(adb "${adb_args[@]}" shell dumpsys webviewupdate 2>/dev/null | grep -m1 'Current WebView package' | tr -d '\r' || true)"

echo "Real device: model=${model} android=${release} sdk=${sdk} abi=${abi} abilist=${cpu_abilist}"
echo "WebView: ${webview:-unknown}"

if [[ "$abi" != arm64-v8a* ]] && [[ "$cpu_abilist" != *arm64-v8a* ]]; then
  echo "This smoke test requires a real ARM64 device; reported ABI=${abi} abilist=${cpu_abilist}." >&2
  exit 4
fi

# Wake and unlock the device so instrumentation can launch activities.
adb "${adb_args[@]}" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
adb "${adb_args[@]}" shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb "${adb_args[@]}" shell input keyevent 82 >/dev/null 2>&1 || true

log_file="android-real-device-arm64.log"
./gradlew :app:connectedDebugAndroidTest --console=plain 2>&1 | tee "$log_file"
