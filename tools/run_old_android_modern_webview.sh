#!/usr/bin/env bash
# Runs on an API 28 Play Store emulator. Waits for Play Store to update the system
# WebView to a modern Chromium (major >= 80, needed for optional chaining), verifies
# the update, then runs the full debug instrumentation suite against the real kernel.
set -uo pipefail

name="olddevice-api28"
log_file="android-olddevice-modern-webview.log"
diag_dir="emulator-diagnostics/${name}"
mkdir -p "$diag_dir"

webview_info() {
  timeout 15 adb shell dumpsys webviewupdate 2>/dev/null | tr -d '\r' | grep -m1 'Current WebView package' || true
}

current_package() {
  local info="$1"
  echo "$info" | sed -n 's/.*Current WebView package (name, version): (\([^,]*\), *\([^)]*\)).*/\1/p' | head -1
}

current_version() {
  local info="$1"
  echo "$info" | sed -n 's/.*Current WebView package (name, version): (\([^,]*\), *\([^)]*\)).*/\2/p' | head -1
}

heartbeat() {
  while true; do
    {
      printf '%s' "$(date -u +%FT%TZ)"
      printf ' boot=%s' "$(timeout 8 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
      printf ' webview="%s"\n' "$(webview_info)"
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
    echo "=== webview update ==="
    timeout 15 adb shell dumpsys webviewupdate 2>&1 | head -120 || true
    echo "=== packages ==="
    timeout 20 adb shell pm list packages 2>&1 | grep -iE 'webview|chrome|vending' || true
    echo "=== logcat tail ==="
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

echo "Waiting for Play Store to update the API 28 system WebView to Chromium 80+..."
modern=0
for attempt in $(seq 1 24); do
  info="$(webview_info)"
  pkg="$(current_package "$info")"
  ver="$(current_version "$info")"
  major="${ver%%.*}"
  echo "attempt ${attempt}/24: package=${pkg:-unknown} version=${ver:-unknown}"
  if [[ "$major" =~ ^[0-9]+$ ]] && [ "$major" -ge 80 ]; then
    modern=1
    break
  fi
  if [ "$attempt" -eq 2 ] || [ "$attempt" -eq 8 ]; then
    # Opening the Play Store listing can nudge the background update.
    timeout 15 adb shell am start -a android.intent.action.VIEW -d 'market://details?id=com.google.android.webview' >/dev/null 2>&1 || true
    timeout 15 adb shell am start -a android.intent.action.VIEW -d 'market://details?id=com.android.chrome' >/dev/null 2>&1 || true
  fi
  sleep 15
done

info="$(webview_info)"
pkg="$(current_package "$info")"
ver="$(current_version "$info")"
major="${ver%%.*}"
if [ "$modern" -ne 1 ] || ! [[ "$major" =~ ^[0-9]+$ ]] || [ "$major" -lt 80 ]; then
  echo "::error title=Old Android modern WebView::API 28 WebView did not update to Chromium 80+ (package=${pkg:-unknown} version=${ver:-unknown})" >&2
  echo "Current WebView info: ${info}" >&2
  exit 5
fi

echo "Updated WebView is ready: ${pkg} ${ver}. Running instrumentation tests."
set -o pipefail
./gradlew :app:connectedDebugAndroidTest --console=plain 2>&1 | tee "$log_file"
status=$?
exit "$status"
