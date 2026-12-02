#!/usr/bin/env bash
# Open Jarvis launch smoke test (issue #3).
#
# Runs on API 33/34 emulators:
#   A) genuinely fresh install; process remains alive for 20s;
#   B) launch with a legacy graphify.db (schema user_version=1);
#   C) run the instrumentation suite.
set -euo pipefail

APP_PKG="com.openjarvis"
LAUNCHER="com.openjarvis/.ui.MainActivity"

fail() { echo "SMOKE-FAIL: $1"; exit 1; }

adb wait-for-device
API_LEVEL="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
case "$API_LEVEL" in
  33|34) echo "Android API $API_LEVEL smoke test" ;;
  *) fail "unexpected emulator API level: $API_LEVEL (expected 33 or 34)" ;;
esac

# Do not race an asynchronous package-data clear against the first launch.
# The previous sequence installed, started clearing app data, then launched
# immediately; ActivityManager could still be processing clearApplicationUserData
# and kill the just-started launcher. Uninstall is synchronous and guarantees
# that Scenario A is a real first install with no pending clear operation.
adb shell am force-stop "$APP_PKG" >/dev/null 2>&1 || true
adb uninstall "$APP_PKG" >/dev/null 2>&1 || true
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
adb exec-out screencap -p > screen-legacy-db.png 2>/dev/null || true
logcat_scan "legacy-db"
adb shell run-as "$APP_PKG" ls databases | tr -d '\r' > databases.txt
cat databases.txt
if ! grep -q "graphify.db.unmigratable-" databases.txt; then
  fail "legacy-db: un-migratable database was not backed up"
fi
echo "legacy-db: recovery backup created, app stayed alive"

echo "=== Scenario C: instrumentation tests ==="
adb install -r "$TEST_APK" >/dev/null || fail "test APK install failed"
adb shell am instrument -w "$APP_PKG.test/androidx.test.runner.AndroidJUnitRunner" | tee instrumented.log
if ! grep -q "OK (" instrumented.log; then
  fail "instrumented tests did not report OK"
fi
if grep -q "FAILURES" instrumented.log; then
  fail "instrumented tests reported FAILURES"
fi

echo "SMOKE-OK: fresh launch, legacy-database launch and instrumentation all passed"
