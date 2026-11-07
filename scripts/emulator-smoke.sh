#!/usr/bin/env bash
# Smoke test for SwOp on an Android emulator, driven only through adb.
#
# What it can check: the app installs, the main screen opens and shows the Shizuku
# status, the Quick Settings tile can be added and tapped, a tap with Shizuku not
# running opens the Mobile networks fallback, the widget provider is registered,
# and nothing crashes along the way.
#
# What it cannot check: real network hops. The emulator has a simulated SIM but no
# Shizuku server and no Samsung telephony screens, so every hop path stops at
# "Shizuku is not running". Real hops still need testing on the phone.
#
# Usage: scripts/emulator-smoke.sh path/to/app-debug.apk [output dir]
# Exits non-zero on the first hard failure. Screenshots, UI dumps and logs go to
# the output dir (default build/emulator-smoke) so CI can upload them.

set -uo pipefail

APK="${1:?Usage: $0 path/to/app-debug.apk [output dir]}"
OUT="${2:-build/emulator-smoke}"
PKG="uk.daviduk.swop"
TILE="$PKG/.tile.HopTileService"
FAILED=0

mkdir -p "$OUT"

log() { echo "[smoke $(date +%H:%M:%S)] $*"; }
fail() { echo "::error::$*"; log "FAIL: $*"; FAILED=1; }
pass() { log "PASS: $*"; }

shot() {
  adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null && log "Screenshot $OUT/$1.png"
}

ui_dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml > "$OUT/$1.xml" 2>/dev/null
  # Slow emulators sometimes show "<app> isn't responding" over everything (seen
  # with System UI on API 30 and googlesdksetup on API 35). Tap its "Wait" button
  # if we can find it, otherwise press Back, then dump again, up to 6 times.
  local nums
  for _ in 1 2 3 4 5 6; do
    grep -q "isn't responding" "$OUT/$1.xml" 2>/dev/null || break
    log "Dismissing a system \"isn't responding\" dialogue"
    # The Wait node looks like: text="Wait" ... bounds="[x1,y1][x2,y2]"
    nums=$(grep -oE 'text="Wait"[^>]*bounds="[^"]+"' "$OUT/$1.xml" | head -1 \
      | sed -E 's/.*bounds="//' | grep -oE '[0-9]+' | tr '\n' ' ')
    if [ -n "$nums" ]; then
      read -r x1 y1 x2 y2 <<<"$nums"
      adb shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
    else
      adb shell input keyevent KEYCODE_BACK
    fi
    sleep 3
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml > "$OUT/$1.xml" 2>/dev/null
  done
}

# Fails the run if the crash log has anything from SwOp. Called after each step so
# the log says which step caused it.
check_crashes() {
  local step="$1"
  if adb logcat -b crash -d 2>/dev/null | grep -q "$PKG"; then
    fail "SwOp crashed during: $step"
    adb logcat -b crash -d > "$OUT/crash-$step.txt" 2>&1
    sed -n '1,60p' "$OUT/crash-$step.txt"
  fi
}

# --- Device info -------------------------------------------------------------
log "Device: API $(adb shell getprop ro.build.version.sdk | tr -d '\r'), $(adb shell getprop ro.product.model | tr -d '\r'), ABI $(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
log "Simulated SIM operator: $(adb shell getprop gsm.operator.numeric | tr -d '\r') $(adb shell getprop gsm.operator.alpha | tr -d '\r')"

# The runner says "booted" once sys.boot_completed is set, but on newer images the
# user can still be unlocking and System UI still starting (seen on API 35). Wait,
# up to 180 seconds, until user 0 is unlocked and the package manager answers.
log "Waiting for the user to be unlocked"
for i in $(seq 1 90); do
  if adb shell dumpsys user 2>/dev/null | grep -q "RUNNING_UNLOCKED" \
     && adb shell pm path android >/dev/null 2>&1; then
    log "User unlocked after about $((i * 2)) seconds"
    break
  fi
  if [ "$i" -eq 90 ]; then
    fail "user 0 not unlocked after 180 seconds"
    adb shell dumpsys user | head -20
    exit 1
  fi
  sleep 2
done
sleep 5

# Wake and unlock the screen, keep it on, and clear old logs.
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard >/dev/null 2>&1 || adb shell input keyevent 82
adb shell svc power stayon true
adb logcat -c
adb logcat -b crash -c 2>/dev/null || true

# --- Install -----------------------------------------------------------------
log "Installing $APK"
# -g grants the runtime permission (READ_PHONE_STATE) so the SIM list can load.
if adb install -r -g "$APK"; then
  pass "install"
else
  fail "adb install failed"
  exit 1
fi
adb shell dumpsys package "$PKG" | grep -E "versionName|versionCode|targetSdk|android.permission" > "$OUT/package.txt"
cat "$OUT/package.txt"

# --- Main screen -------------------------------------------------------------
log "Opening the main screen"
adb shell am start -W -n "$PKG/.MainActivity"
sleep 4
if adb shell pidof "$PKG" >/dev/null; then
  pass "main screen process is running"
else
  fail "SwOp process not running after opening the main screen"
fi
ui_dump main
shot 01-main
if grep -q "Shizuku" "$OUT/main.xml" 2>/dev/null; then
  pass "main screen shows the Shizuku section"
else
  fail "main screen UI dump has no Shizuku text"
fi
if grep -q "Not running" "$OUT/main.xml" 2>/dev/null; then
  pass "main screen says Shizuku is not running"
else
  fail "main screen did not report Shizuku as not running"
fi
check_crashes main

# Scroll down to exercise the operator list, then rotate and back.
adb shell input swipe 500 1500 500 400 300
sleep 1
shot 02-main-scrolled
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
shot 03-main-landscape
adb shell settings put system user_rotation 0
sleep 2
check_crashes rotate

# --- Quick Settings tile -------------------------------------------------------
adb shell input keyevent KEYCODE_HOME
sleep 1
log "Adding the Quick Settings tile"
# Adding can be ignored while System UI is still settling, so check and retry.
for i in 1 2 3 4 5; do
  adb shell cmd statusbar add-tile "$TILE"
  sleep 2
  if adb shell settings get secure sysui_qs_tiles | grep -q "custom($PKG"; then
    pass "tile added (attempt $i)"
    break
  fi
  if [ "$i" -eq 5 ]; then
    fail "tile not in sysui_qs_tiles after 5 attempts"
  fi
  sleep 3
done
adb shell cmd statusbar expand-settings
# Until the tile service first binds, System UI shows the tile as "Unavailable" and
# ignores taps (seen on API 35). Keep the panel open and wait, up to 40 seconds,
# for SwOp's own subtitle.
TILE_READY=0
for i in $(seq 1 20); do
  sleep 2
  ui_dump quick-settings
  if grep -q "Shizuku off" "$OUT/quick-settings.xml" 2>/dev/null; then
    TILE_READY=1
    pass "tile rendered by SwOp after about $((i * 2)) seconds"
    break
  fi
done
shot 04-quick-settings
if [ "$TILE_READY" -ne 1 ]; then
  fail "tile never showed SwOp's \"Shizuku off\" subtitle"
fi
adb logcat -c

log "Tapping the tile with Shizuku not running"
adb shell cmd statusbar click-tile "$TILE"
# The tile waits up to 3 seconds for Shizuku's binder before deciding it is off.
sleep 7
shot 05-after-tile-tap
adb logcat -d > "$OUT/logcat-tile-tap.txt"
# Shizuku is not running here, so the tap must open a network settings screen
# (Samsung's on One UI, Android's NETWORK_OPERATOR_SETTINGS on the emulator).
if grep -qE "START u0.*(NETWORK_OPERATOR_SETTINGS|WIRELESS_SETTINGS|telephonyui|com.android.settings)" "$OUT/logcat-tile-tap.txt"; then
  pass "tile tap opened the Mobile networks fallback"
  grep -E "START u0" "$OUT/logcat-tile-tap.txt" | head -5
else
  fail "tile tap did not open a network settings screen (see logcat-tile-tap.txt)"
  grep -E "SwOp|ActivityTaskManager" "$OUT/logcat-tile-tap.txt" | tail -30
fi
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity|ResumedActivity" | head -3
check_crashes tile
adb shell input keyevent KEYCODE_HOME

# --- Widget --------------------------------------------------------------------
log "Checking the widget provider"
adb shell dumpsys appwidget > "$OUT/appwidget.txt"
if grep -q "$PKG/$PKG.widget.HopWidget" "$OUT/appwidget.txt"; then
  pass "widget provider is registered"
else
  fail "widget provider not found in dumpsys appwidget"
fi
check_crashes widget

# --- Logs ----------------------------------------------------------------------
adb logcat -d > "$OUT/logcat-full.txt"
grep -E "SwOp|$PKG|AndroidRuntime" "$OUT/logcat-full.txt" > "$OUT/logcat-swop.txt" || true
log "SwOp log lines:"
tail -40 "$OUT/logcat-swop.txt"

if [ "$FAILED" -ne 0 ]; then
  log "Smoke test FAILED. See the artifacts for screenshots and logs."
  exit 1
fi
log "Smoke test passed."
