# Issue #3 — packaged launcher-intent launch validation (2026-12-14)

Continued the existing issue-#3 branch / PR #260. No duplicate branch or PR was
created. `.autonomous-diagnostics/` was absent on this runner, so validation used
the committed source tree, the distributed ZIP, and a locally booted Android 13
emulator instead of stale CI diagnostics.

## What changed in this run

- `MainActivityLaunchInstrumentedTest` now launches the **packaged launcher
  intent** (`ACTION_MAIN` + `CATEGORY_LAUNCHER`) resolved from
  `PackageManager`, asserts the component is `com.openjarvis.ui.MainActivity`,
  and requires the activity to reach `RESUMED` without finishing/destroying.
  The previous test launched the class directly, so it did not prove that the
  launcher declared in the APK actually resolves.
- New `PackagedArchiveParityTest` asserts the distributed
  `open-jarvis-apk-build-ready(2).zip` contains the repaired launcher manifest
  and byte-identical startup-critical sources (`MainActivity`, dashboard,
  `GraphifyDB`, `GraphifyDbRecovery`, `VoiceCommandActivity`, theme files). This
  prevents the ZIP built by CI from drifting away from the committed source.
- `scripts/smoke_test.sh` now wakes/unlocks the emulator and stops the target
  process before instrumentation, so the launch assertion cannot fail merely
  because the test device has gone to the lock screen between scenarios.
- The source ZIP was regenerated with `scripts/package_source_archive.sh`,
  which verifies it matches `open-jarvis-main/` byte-for-byte.

No permission, service, accessibility capability or Turkish string was changed.

## Validation (executed on this runner)

Toolchain: Temurin JDK 17, Gradle 8.2, Android SDK 34 / build-tools 34.0.0.

```
gradle --no-daemon --max-workers=1 testDebugUnitTest assembleDebug assembleDebugAndroidTest
BUILD SUCCESSFUL
JVM tests: 89/89 pass, 0 failures, 0 errors
  (includes PackagedArchiveParityTest and the existing startup hardening tests)
```

APK facts:

- launcher / launchable activity: `com.openjarvis.ui.MainActivity`
- APK SHA-256 and ZIP SHA-256: `sha256.txt`
- declarations: `apk-badging.txt` (all existing permissions retained)

Android 13 / API 33 `google_apis` x86_64 emulator, KVM enabled, same APKs:

```
scripts/smoke_test.sh
fresh-launch: launcher process alive after 20s
legacy-db: launcher process alive after 20s
graphify.db.unmigratable-1797218870988
OK (13 tests)
SMOKE-OK
```

- `MainActivityLaunchInstrumentedTest`: 2/2 pass, including the packaged
  launcher-intent test.
- `crashlog.txt` is 0 bytes; full logcat contains **0** `FATAL EXCEPTION` lines.
- Screenshots confirm the fresh-install and legacy-database launches render UI:
  `screen-fresh-launch.png`, `screen-legacy-db.png`.

## Remaining limitations

- Physical TECNO Spark 20 Pro (Android 13 / HiOS, ARM) acceptance is still
  outstanding. The emulator is x86_64; the fix is architecture-independent
  Kotlin/Room/manifest code, but only a real-device install is device evidence.
  If the app still exits on the device, `adb logcat -s OpenJarvisCrash` and the
  next-launch crash dialog surface the exact stack.
- GitHub-hosted exact-head CI for automation-pushed commits remains
  `action_required` until an owner approves the run; local runner results above
  are evidence, not a substitute for the TECNO device test.
