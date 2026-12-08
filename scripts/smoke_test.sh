#!/usr/bin/env bash
# Open Jarvis launch smoke test (issue #3).
#
# Runs on an Android 13 (API 33) emulator inside CI:
#   A) cold launch on a genuinely fresh install, process must stay alive 20s with
#      no FATAL EXCEPTION in the logcat crash buffer;
#   B) launch with a legacy graphify.db (schema user_version=1) planted in the
#      app data dir — the exact upgraded-device state that crashed Open Jarvis
#      with "A migration from 1 to 3 was required but not found" — the app must
#      stay alive and the database must be backed up as graphify.db.unmigratable-*;
#   C) instrumented tests: full Room recovery end-to-end + analysis engine.
set -euo pipefail

APP_PKG="com.openjarvis"
LAUNCHER="com.openjarvis/.ui.MainActivity"

fail() { echo "SMOKE-FAIL: $1"; exit 1; }

adb wait-for-device

# Wait for the framework to finish booting before touching the package manager.
# Installing/launching while the system is still settling is a known source of
# flaky "device offline"/first-launch races on CI emulators.
wait_for_boot() {
  local deadline=$((SECONDS + 180))
  while [ $SECONDS -lt $deadline ]; do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      # Give the package manager a moment after boot_completed flips.
      sleep 2
      return 0
    fi
    sleep 2
  done
  fail "emulator did not report sys.boot_completed=1 within 180s"
}
wait_for_boot

# NOTE: do NOT call `adb root` here. It restarts adbd, which briefly takes the
# device offline and can race the following install/launch commands. The
# scenarios below only need `run-as` on a debug build, which does not require a
# rooted adbd.

# Install a genuinely fresh copy of the app.
#
# Issue #3 CI flake (root cause captured in run 48029331803): the previous
# sequence ran `adb install -r` followed by `adb shell pm clear`, then launched
# immediately. `pm clear` force-stops the app asynchronously, so ActivityManager
# could still be processing `clearApplicationUserData` after the launcher was
# started, killing the freshly started process. That produced a false
# "launcher process died within 20s" failure with no app crash. Uninstall is
# synchronous and guarantees Scenario A starts from a real first install with
# no pending data-clear operation.
echo "=== Preparing a genuinely fresh install ==="
adb shell am force-stop "$APP_PKG" >/dev/null 2>&1 || true
adb uninstall "$APP_PKG" >/dev/null 2>&1 || true
if adb shell pm list packages "$APP_PKG" | tr -d '\r' | grep -qx "package:$APP_PKG"; then
  fail "stale $APP_PKG package is still installed before Scenario A"
fi
adb install "$APP_APK" >/dev/null || fail "app APK fresh install failed"

logcat_scan() {
  local label="$1"
  adb logcat -d -b crash > crashlog.txt 2>/dev/null || true
  if grep -q "FATAL EXCEPTION" crashlog.txt; then
    echo "---- crash buffer ----"; cat crashlog.txt
    fail "$label: FATAL EXCEPTION found in logcat crash buffer"
  fi
  adb logcat -d > logcat-full.txt 2>/dev/null || true
}

launch_and_verify() {
  local label="$1"
  adb shell am start -n "$LAUNCHER" >/dev/null
  sleep 20
  local pid
  pid="$(adb shell pidof "$APP_PKG" | tr -d '\r' || true)"
  if [ -z "$pid" ]; then
    adb logcat -d > logcat-full.txt 2>/dev/null || true
    fail "$label: launcher process died within 20s"
  fi
  echo "$label: launcher process alive (pid=$pid) after 20s"
  adb exec-out screencap -p > "screen-${label}.png" 2>/dev/null || true
  logcat_scan "$label"
}

echo "=== Scenario A: cold launch on a genuinely fresh install ==="
adb logcat -c >/dev/null 2>&1 || true
launch_and_verify "fresh-launch"

echo "=== Scenario B: launch with legacy graphify.db (issue #3 device state) ==="
adb shell am force-stop "$APP_PKG"
adb logcat -c >/dev/null 2>&1 || true
sqlite3 legacy.db "CREATE TABLE legacy_marker (id INTEGER PRIMARY KEY); PRAGMA user_version=1;"
adb push legacy.db /data/local/tmp/legacy.db >/dev/null
adb shell chmod 644 /data/local/tmp/legacy.db
adb shell run-as "$APP_PKG" mkdir -p databases
adb shell run-as "$APP_PKG" cp /data/local/tmp/legacy.db databases/graphify.db
adb shell am start -n "$LAUNCHER" >/dev/null
sleep 20
pid="$(adb shell pidof "$APP_PKG" | tr -d '\r' || true)"
if [ -z "$pid" ]; then
  adb logcat -d > logcat-full.txt 2>/dev/null || true
  fail "legacy-db: launcher process died within 20s"
fi
echo "legacy-db: launcher process alive (pid=$pid) after 20s"
adb exec-out screencap -p > "screen-legacy-db.png" 2>/dev/null || true
logcat_scan "legacy-db"
adb shell run-as "$APP_PKG" ls databases | tr -d '\r' > databases.txt
cat databases.txt
if ! grep -q "graphify.db.unmigratable-" databases.txt; then
  fail "legacy-db: un-migratable database was not backed up"
fi
echo "legacy-db: recovery backup created, app stayed alive"

echo "=== Scenario C: instrumented tests (Room recovery end-to-end + analysis engine) ==="
adb install -r "$TEST_APK" >/dev/null || fail "test APK install failed"
adb shell am instrument -w "$APP_PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee instrumented.log
if ! grep -q "OK (" instrumented.log; then
  fail "instrumented tests did not report OK"
fi
if grep -q "FAILURES" instrumented.log; then
  fail "instrumented tests reported FAILURES"
fi

echo "SMOKE-OK: fresh launch, legacy-database launch and instrumented tests all passed"
