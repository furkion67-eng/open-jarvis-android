#!/usr/bin/env bash
# Open Jarvis launch smoke test (issue #3).
# Fresh-install and legacy-database launch checks plus Room recovery tests.
set -euo pipefail

APP_PKG="com.openjarvis"
LAUNCHER="com.openjarvis/.ui.MainActivity"

fail() { echo "SMOKE-FAIL: $1"; exit 1; }
step() { printf '[SMOKE %s] %s\n' "$(date -u +%Y-%m-%dT%H:%M:%S.%3NZ)" "$*"; }

adb wait-for-device
adb root >/dev/null 2>&1 || true

step "install APK"
adb install -r "$APP_APK" >/dev/null || fail "app APK install failed"

# Package installation/update can leave a process running on some emulator
# images. Stop it explicitly before clearing data; clearing a live process
# would make the subsequent liveness check ambiguous.
step "force-stop before fresh-data reset"
adb shell am force-stop "$APP_PKG" || fail "force-stop before pm clear failed"
step "clear application data"
adb shell pm clear "$APP_PKG" | tee pm-clear.txt
grep -q "Success" pm-clear.txt || fail "pm clear did not report Success"

step "assert process absent after clear"
pid_after_clear="$(adb shell pidof "$APP_PKG" | tr -d '\r' || true)"
if [ -n "$pid_after_clear" ]; then
  fail "process still present immediately after pm clear (pid=$pid_after_clear)"
fi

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
  step "$label: am start"
  if ! adb shell am start -W -n "$LAUNCHER" 2>&1 | tee "am-start-$label.txt"; then
    fail "$label: am start command returned non-zero"
  fi
  if ! grep -Eq '^Status: ok
  local pid
  pid="$(adb shell pidof "$APP_PKG" | tr -d '\r' || true)"
  if [ -z "$pid" ]; then
    adb logcat -d > logcat-full.txt 2>/dev/null || true
    fail "$label: launcher process died within 20s"
  fi
  echo "$label: launcher process alive (pid=$pid) after 20s"
  adb exec-out screencap -p > "screen-$label.png" 2>/dev/null || true
  logcat_scan "$label"
}

echo "=== Scenario A: cold launch on a fresh install ==="
adb logcat -c >/dev/null 2>&1 || true
launch_and_verify "fresh-launch"

echo "=== Scenario B: launch with legacy graphify.db (issue #3 device state) ==="
step "legacy-db: force-stop"
adb shell am force-stop "$APP_PKG"
adb logcat -c >/dev/null 2>&1 || true
sqlite3 legacy.db "CREATE TABLE legacy_marker (id INTEGER PRIMARY KEY); PRAGMA user_version=1;"
adb push legacy.db /data/local/tmp/legacy.db >/dev/null
adb shell chmod 644 /data/local/tmp/legacy.db
adb shell run-as "$APP_PKG" mkdir -p databases
adb shell run-as "$APP_PKG" cp /data/local/tmp/legacy.db databases/graphify.db
launch_and_verify "legacy-db"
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
 "am-start-$label.txt"; then
    fail "$label: am start did not report Status: ok"
  fi
  if ! grep -Fq "Activity: $LAUNCHER" "am-start-$label.txt"; then
    fail "$label: am start did not resolve expected launcher activity"
  fi
  step "$label: launch command accepted; waiting for process liveness"
  sleep 20
  local pid
  pid="$(adb shell pidof "$APP_PKG" | tr -d '\r' || true)"
  if [ -z "$pid" ]; then
    adb logcat -d > logcat-full.txt 2>/dev/null || true
    fail "$label: launcher process died within 20s"
  fi
  echo "$label: launcher process alive (pid=$pid) after 20s"
  adb exec-out screencap -p > "screen-$label.png" 2>/dev/null || true
  logcat_scan "$label"
}

echo "=== Scenario A: cold launch on a fresh install ==="
adb logcat -c >/dev/null 2>&1 || true
launch_and_verify "fresh-launch"

echo "=== Scenario B: launch with legacy graphify.db (issue #3 device state) ==="
step "legacy-db: force-stop"
adb shell am force-stop "$APP_PKG"
adb logcat -c >/dev/null 2>&1 || true
sqlite3 legacy.db "CREATE TABLE legacy_marker (id INTEGER PRIMARY KEY); PRAGMA user_version=1;"
adb push legacy.db /data/local/tmp/legacy.db >/dev/null
adb shell chmod 644 /data/local/tmp/legacy.db
adb shell run-as "$APP_PKG" mkdir -p databases
adb shell run-as "$APP_PKG" cp /data/local/tmp/legacy.db databases/graphify.db
launch_and_verify "legacy-db"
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
