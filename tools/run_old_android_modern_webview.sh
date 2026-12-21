#!/usr/bin/env bash
# Runs on the 32-bit x86 API 28 Play Store emulator. A fresh emulator has no Google
# account, so Play Store does not finish updating the stock Chromium 69 WebView in a
# bounded time. Instead, install a pinned Google-signed legacy WebView APK (Chromium
# 122, x86, Android 8.0-9.0), select it as the WebView provider, verify the version,
# then run the full debug instrumentation suite against the real kernel.
set -uo pipefail

name="olddevice-api28"
log_file="android-olddevice-modern-webview.log"
diag_dir="emulator-diagnostics/${name}"
mkdir -p "$diag_dir"

webview_package="com.google.android.webview"
webview_apk_version="122.0.6261.64"
webview_apk_url="https://github.com/JonaNorman/WebViewPackage/releases/download/google/122.0.6261.64_min26_x86.apk"
webview_apk_sha256="1737fe3008b66e9f85aea42aae250f354d263c1b77b6989b746325103141784e"
webview_apk="${FORMIA_MODERN_WEBVIEW_APK:-${TMPDIR:-/tmp}/formia-webview-${webview_apk_version}-x86.apk}"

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
    echo "=== device props ==="
    timeout 15 adb shell 'getprop ro.build.version.sdk; getprop ro.product.cpu.abi; getprop ro.product.cpu.abilist; getprop sys.boot_completed' 2>&1 || true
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

wait_for_boot() {
  timeout 60 adb wait-for-device >/dev/null 2>&1 || true
  for _ in $(seq 1 60); do
    if [ "$(timeout 8 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      return 0
    fi
    sleep 2
  done
  echo "::error title=Old Android modern WebView::Emulator did not finish booting" >&2
  return 1
}

fetch_webview_apk() {
  if [ -f "$webview_apk" ] && echo "$webview_apk_sha256  $webview_apk" | sha256sum --check --status; then
    echo "Using cached WebView APK: $webview_apk"
    return 0
  fi
  if [ -n "${FORMIA_MODERN_WEBVIEW_APK:-}" ]; then
    echo "::error title=Old Android modern WebView::FORMIA_MODERN_WEBVIEW_APK does not match the pinned SHA-256: $webview_apk" >&2
    return 1
  fi
  echo "Downloading pinned Google-signed WebView ${webview_apk_version} APK..."
  rm -f "$webview_apk"
  if ! curl -fsSL --retry 3 --retry-delay 5 -o "$webview_apk" "$webview_apk_url"; then
    echo "::error title=Old Android modern WebView::Failed to download WebView APK from ${webview_apk_url}" >&2
    return 1
  fi
  if ! echo "$webview_apk_sha256  $webview_apk" | sha256sum --check --status; then
    echo "::error title=Old Android modern WebView::Downloaded WebView APK failed SHA-256 verification" >&2
    return 1
  fi
  echo "WebView APK SHA-256 verified."
}

heartbeat &
hb_pid=$!

wait_for_boot || exit 1

abilist="$(timeout 10 adb shell getprop ro.product.cpu.abilist 2>/dev/null | tr -d '\r')"
case ",${abilist}," in
  *,x86_64,*)
    echo "::error title=Old Android modern WebView::This script needs the 32-bit x86 API 28 Play Store image; device reports abilist=${abilist}" >&2
    exit 6
    ;;
esac
if ! echo ",${abilist}," | grep -q ',x86,'; then
  echo "::error title=Old Android modern WebView::This script needs the 32-bit x86 API 28 Play Store image; device reports abilist=${abilist}" >&2
  exit 6
fi

fetch_webview_apk || exit 3

echo "Preparing WebView provider on API 28 x86 emulator..."
# Keep Play Store background updates from interfering with the pinned WebView update.
timeout 20 adb shell pm disable-user --user 0 com.android.vending >/dev/null 2>&1 || true
# Chrome is the stock WebView provider on Android 9. Disable it so the standalone
# Google WebView package can be selected, then enable that package explicitly.
timeout 20 adb shell pm disable-user --user 0 com.android.chrome 2>&1 || true
timeout 20 adb shell pm enable "$webview_package" 2>&1 || true

echo "Installing WebView ${webview_apk_version}..."
install_output="$(timeout 180 adb install -r -d "$webview_apk" 2>&1)"
echo "$install_output"
if ! echo "$install_output" | grep -q 'Success'; then
  echo "::error title=Old Android modern WebView::Failed to install the pinned WebView APK" >&2
  exit 4
fi

echo "Selecting ${webview_package} as the WebView implementation..."
if ! timeout 30 adb shell cmd webviewupdate set-webview-implementation "$webview_package" 2>&1; then
  echo "::error title=Old Android modern WebView::Failed to select ${webview_package} as the WebView implementation" >&2
  exit 5
fi

modern=0
for attempt in $(seq 1 30); do
  info="$(webview_info)"
  pkg="$(current_package "$info")"
  ver="$(current_version "$info")"
  major="${ver%%.*}"
  echo "verify ${attempt}/30: package=${pkg:-unknown} version=${ver:-unknown}"
  if [ "$pkg" = "$webview_package" ] && [[ "$major" =~ ^[0-9]+$ ]] && [ "$major" -ge 80 ]; then
    modern=1
    break
  fi
  sleep 2
done

info="$(webview_info)"
pkg="$(current_package "$info")"
ver="$(current_version "$info")"
major="${ver%%.*}"
if [ "$modern" -ne 1 ] || [ "$pkg" != "$webview_package" ] || ! [[ "$major" =~ ^[0-9]+$ ]] || [ "$major" -lt 80 ]; then
  echo "::error title=Old Android modern WebView::API 28 WebView is not modern after installing the pinned APK (package=${pkg:-unknown} version=${ver:-unknown})" >&2
  echo "Current WebView info: ${info}" >&2
  exit 5
fi

echo "Modern WebView is ready: ${pkg} ${ver}. Running instrumentation tests."
set -o pipefail
./gradlew :app:connectedDebugAndroidTest --console=plain 2>&1 | tee "$log_file"
status=$?
exit "$status"
