# Issue #3 — launcher startup hardening evidence (2026-12-11)

## Root cause

On an upgraded install, `graphify.db` can still be at SQLite `user_version=1`
while the shipped Room schema is version 3 with only `MIGRATION_2_3`. The old
`MainActivity.onCreate` contained an unused state + `LaunchedEffect` that queried
`GraphifyRepository.getRecentTasks(10)`. Room opens the database lazily on that
first query, which throws:

```
IllegalStateException: A migration from 1 to 3 was required but not found
```

The exception is raised from a coroutine started during composition, after the
starting window (the purple splash) is shown, and terminates the process. The
build workflow's MainActivity patch removed `AgentCore` and guarded the
repository constructor, but did **not** remove or guard this read, so the
reported CI APK could still die at exactly this point.

Two additional source defects were fixed so a direct build of the archive no
longer depends on build-time workflow patches:

1. The manifest launcher was `.MainActivity` (resolves to
   `com.openjarvis.MainActivity`) while the class ships at
   `com.openjarvis.ui.MainActivity`.
2. The dashboard performed its Room reads without a guard.

## Source changes (inside `open-jarvis-apk-build-ready(2).zip`)

- `app/src/main/AndroidManifest.xml` — launcher and Settings parent are
  `.ui.MainActivity`.
- `app/src/main/java/com/openjarvis/ui/MainActivity.kt` — removed unused
  `AgentCore` construction and the unused startup Room read; repository
  construction is guarded and a diagnostic surface is shown if it fails.
- `app/src/main/java/com/openjarvis/ui/dashboard/DashboardScreen.kt` — Room
  reads are wrapped in `try/catch`, logged as `OpenJarvis`, and a non-fatal
  "storage unavailable" message is rendered instead of crashing.
- `app/src/test/java/com/openjarvis/startup/LauncherResolutionTest.kt` — added
  guard that the declared `MAIN`/`LAUNCHER` activity resolves to the shipped
  Compose `MainActivity` source file.
- `app/src/test/java/com/openjarvis/startup/StartupHardeningTest.kt` — added
  guards for no eager `AgentCore`, guarded repository/DB reads in both
  `MainActivity` and `DashboardScreen`, and the correct launcher package.

No permission, service, accessibility capability, or Turkish string was added,
removed, weakened, or changed.

## Validation executed (fresh runner)

Toolchain: Temurin JDK 17, Gradle 8.2, Android SDK 34/build-tools 34.0.0.
The branch ZIP was extracted and the exact CI patch phase
(`scripts/repair_sources.py` + workflow inline patches +
`scripts/add_startup_diagnostics.py`) was applied before building.

```
gradle testDebugUnitTest assembleDebug assembleDebugAndroidTest
BUILD SUCCESSFUL in 3m 39s (73 tasks)
JVM tests: 85/85 passed, 0 failures, 0 errors
  StartupHardeningTest 4/4, LauncherResolutionTest 1/1
```

APK manifest audit (`aapt2 dump xmltree`):
launcher = `com.openjarvis.ui.MainActivity`, Settings parent the same.

Android 13 / API 33 x86_64 emulator (KVM), `scripts/smoke_test.sh`:

- Scenario A fresh install cold launch: process alive after 20 s, 0 FATAL.
- Scenario B legacy `user_version=1` `graphify.db`: process alive after 20 s;
  database preserved as `graphify.db.unmigratable-1796960330100`.
- Scenario C instrumented suite: `OK (10 tests)`.
- `crashlog.txt`: 0 bytes; 0 `FATAL EXCEPTION` in the full logcat.
- Result: `SMOKE-OK`.

Files in this directory are the raw outputs of that run. Note that the
`sqlite3` binary used by the smoke script is Android platform-tools' host
`sqlite3`, not a device binary.

## Remaining limitation

The emulator is x86_64; the physical TECNO Spark 20 Pro is ARM/HiOS. This run
does **not** claim physical-device validation. Final acceptance still requires
installing the rebuilt APK on that device; if it exits, the build's
`OpenJarvisCrash` logcat tag and next-launch crash dialog report the exact
stack.
