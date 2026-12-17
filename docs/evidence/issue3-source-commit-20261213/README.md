# Issue #3 — committed source clean build (2026-12-13)

This directory records the audit-driven follow-up that makes the issue #3 fix
part of the ordinary, reviewable source tree instead of relying on build-time
Python patching of the ZIP.

## Audit gap addressed

Earlier evidence (2026-12-11/12) was produced after the CI patch phase
(`scripts/repair_sources.py` + inline workflow edits +
`scripts/add_startup_diagnostics.py`). Reviewers correctly noted that:

- the Kotlin/test changes were not ordinary paths in the Git commit;
- the build path silently rewrote source before compiling;
- exact-head CI was approval-gated with zero jobs.

This change extracts the complete project to `open-jarvis-main/`, applies the
required repairs to the source itself, and changes CI to build that committed
tree with **no** source patching. The ZIP remains as a distributable copy and is
verified byte-for-byte against the committed tree on every build.

## Startup fix retained in committed source

- `AndroidManifest.xml` launcher and Settings parent resolve to
  `com.openjarvis.ui.MainActivity` (the class actually shipped in
  `com.openjarvis.ui`).
- `MainActivity.onCreate` no longer constructs `AgentCore`; repository creation
  is guarded and a diagnostic surface is shown if local storage fails.
- `DashboardScreen` guards every Room read and logs failures with the
  `OpenJarvis` tag.
- `GraphifyDB.getInstance` runs `GraphifyDbRecovery` before Room opens. The
  recovery helper reads the SQLite magic, schema format (header offset 44) and
  Room `user_version` (header offset 60), then renames un-migratable or corrupt
  `graphify.db*` files to `*.unmigratable-<timestamp>` (data preserved, never
  deleted).
- Fatal startup exceptions are written to
  `files/openjarvis_startup_crash.txt`, shown on the next launch, and logged
  under the `OpenJarvisCrash` logcat tag.

No Android permission, service, accessibility capability or Turkish string was
removed, weakened or silently changed. `permissions.txt` in this directory is
the manifest audit output; the APK declaration set is identical to the previous
archive build (the only manifest addition is `VoiceCommandActivity`, which the
old build-time repair script already injected into every CI APK).

## Validation executed on this runner

Toolchain: Temurin JDK 17, Gradle 8.2, Android SDK 34 / build-tools 34.0.0.
The committed tree was built directly; `repair_sources.py` and
`add_startup_diagnostics.py` were **not** run.

```
gradle --no-daemon --max-workers=1 testDebugUnitTest assembleDebug assembleDebugAndroidTest
BUILD SUCCESSFUL in 1m 47s (73 actionable tasks)
JVM tests: 88/88 passed, 0 failures, 0 errors
  GraphifyDbRecoveryTest 14/14
  StartupHardeningTest, LauncherResolutionTest included
```

APK facts:

- launcher: `com.openjarvis.ui.MainActivity`
- APK SHA-256: `d4ee9bdcc2fe39453aebd2bc75b0c3e163489eee17f7bc0c694b43ad537562a4`
- test APK and app APK both produced.

Raw outputs: `unit-test-summary.txt`, `apk-sha256.txt`, `apk-launcher.txt`,
`permissions.txt`, `build-tail.txt`.

## Android 13 emulator launch validation (this runner)

A local Android 13 (API 33) `google_apis` x86_64 emulator was booted with KVM
and the same APK above was exercised with `scripts/smoke_test.sh`:

- Scenario A fresh install cold launch: process alive after 20 s.
- Scenario B legacy `user_version=1` `graphify.db` (the reported upgraded-device
  state): process alive after 20 s, database preserved as
  `graphify.db.unmigratable-1797121423961`, fresh schema created.
- Scenario C instrumented suite: `OK (12 tests)`, including
  `legacyDatabaseIsBackedUpAndRoomCreatesFreshSchema`,
  `currentRoomDatabaseIsNotBackedUpOnNextLaunch`, and the new
  `MainActivityLaunchInstrumentedTest.launcherActivityReachesResumedOnCleanInstall`
  which launches the packaged launcher through `ActivityScenario` and asserts it
  reaches `RESUMED` without finishing/destroying.
- `crashlog.txt`: 0 bytes; full logcat: **0** `FATAL EXCEPTION` lines.
- Result: `SMOKE-OK`.

Raw outputs: `smoke-output.txt`, `instrumented.log`, `databases.txt`,
`crashlog.txt`, `screen-fresh-launch.png`, `screen-legacy-db.png`,
`logcat-openjarvis-tags.txt`, `fatal-exception-count.txt`.

The workflow now runs this smoke on API 33 **and** API 34 for the exact PR
head.

## Remaining limitations

- Physical TECNO Spark 20 Pro (Android 13 / HiOS, ARM) acceptance remains
  outstanding. If the app still exits on the device, `adb logcat -s
  OpenJarvisCrash` and `files/openjarvis_startup_crash.txt` now surface the
  exact stack.
- Exact-head GitHub-hosted CI remains subject to owner approval (`action_required`
  on automation-triggered runs); the local results above are runner evidence,
  not a substitute for the TECNO device test.
