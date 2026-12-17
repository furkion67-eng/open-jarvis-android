# Issue #3 — CI Android 13 smoke failure root cause and isolation fix (2026-12-17)

Continued the existing issue-#3 branch / Draft PR #260
(`fix/issue3-launcher-manifest-resolution-20261209`). No duplicate branch or PR
was created. `.autonomous-diagnostics/` was absent on this runner, so evidence
came from the existing CI run artifacts, the committed source tree, the
distributed ZIP, and a locally booted Android 13 / API 33 emulator.

## Observed CI failure (new evidence)

Workflow-dispatch run https://github.com/furkion67-eng/open-jarvis-android/actions/runs/49905937913
on head `6ad4b6191fdaf74fd9c739049c5da7b63d24a743`:

- `Build debug APK` job: **success** (APK + unit tests + test APK + diagnostics
  artifacts uploaded).
- `Emulator launch smoke test (Android 13)` job: **failure**.
  - Scenario A (fresh launch) passed: process alive 20 s, crash buffer clean.
  - Scenario B (legacy `user_version=1` DB) passed: process alive 20 s, backup
    `graphify.db.unmigratable-*` created, crash buffer clean.
  - Scenario C instrumented tests: **12/13 passed**, with
    `MainActivityLaunchInstrumentedTest.packagedLauncherIntentResolvesAndReachesResumed`
    failing as `Activity never becomes requested state "[RESUMED]" (last
    lifecycle transition = "STOPPED")`. See
    `ci-run-49905937913-instrumented-failure.txt` and
    https://github.com/furkion67-eng/open-jarvis-android/actions/runs/49905937913/job/153807397781

The failure was reproduced locally with the exact CI artifacts from that run.

## Root cause

This was test pollution, not an Open Jarvis launcher crash (the fresh and legacy
cold-launch scenarios stayed alive with 0 `FATAL EXCEPTION`).

`ConfirmationGatingInstrumentedTest.confirmingSmsWithoutSendSmsPermissionNeverClaimsSent`
ran earlier in the same instrumentation process. With no `SEND_SMS` permission,
`DeviceActionCoordinator.confirmSms()` correctly called
`AndroidActionExecutor.openSmsApp()`, which launched the device's default SMS
app via `Intent.ACTION_SENDTO` (`smsto:`). On the CI emulator that started
Google Messages (`LaunchConversationActivity` -> Messages `MainActivity`)
asynchronously. While `MainActivityLaunchInstrumentedTest` then launched Open
Jarvis, the external Messages activity came to the foreground and moved
Open Jarvis to `STOPPED`, so `ActivityScenario.moveToState(RESUMED)` timed out.

Reproduced local logcat from the current head before the fix
(`old-test-external-sms-launch-logcat.txt`):

```
TestRunner: started: confirmingSmsWithoutSendSmsPermissionNeverClaimsSent(...)
ActivityTaskManager: START u0 {act=android.intent.action.SENDTO dat=smsto:... cmp=com.google.android.apps.messaging/.ui.conversation.LaunchConversationActivity} from uid 10174
ActivityTaskManager: START u0 {flg=0x4000001 cmp=com.google.android.apps.messaging/.main.MainActivity} from uid 10110
```

This also meant the instrumented test could send a real SMS if `SEND_SMS` had
been granted on the test device, and could launch real dialer/SMS/WhatsApp apps.

## Fix

Source-level test seam (production defaults unchanged):

- `open-jarvis-main/app/src/main/java/com/openjarvis/commands/AndroidActionExecutor.kt`
  - Constructor accepts optional `launchExternalActivity` and `permissionChecker`
    lambdas; defaults preserve the exact production behavior
    (`context.startActivity(...)` and `ContextCompat.checkSelfPermission(...)`).
  - External activity starts (`openSmsApp`, `placeCall`, `openWhatsAppChat`,
    `launchApp`) go through the injected launcher.
- `open-jarvis-main/app/src/main/java/com/openjarvis/commands/DeviceActionCoordinator.kt`
  - Accepts an optional `AndroidActionExecutor` (default constructs the real one
    from `context`), so tests can inject the recording/denying executor without
    changing production call sites.
- `open-jarvis-main/app/src/androidTest/java/com/openjarvis/commands/ConfirmationGatingInstrumentedTest.kt`
  - Uses a recording executor with permissions denied: no external app is
    launched and no real SMS/call can occur, independent of the device's already
    granted permissions.
  - Asserts the SMS fallback produced exactly one `ACTION_SENDTO` `smsto:` intent
    with `sms_body = "merhaba"`, while still never claiming "SMS gönderildi".
- `open-jarvis-apk-build-ready(2).zip` regenerated with
  `scripts/package_source_archive.sh` (verified byte-identical to
  `open-jarvis-main/`).

No AndroidManifest permission, service, accessibility capability, or Turkish
string was changed.

## Validation executed on this runner

Toolchain: Temurin JDK 17, Gradle 8.2, Android SDK 34 / build-tools 34.0.0.

```
JAVA_HOME=<temurin-17> /tmp/opencode/gradle-8.2/bin/gradle --no-daemon --max-workers=1 \
  testDebugUnitTest assembleDebug assembleDebugAndroidTest
BUILD SUCCESSFUL
JVM: 89/89 passed, 0 failures, 0 errors
```

Android 13 / API 33 `google_apis` x86_64 emulator (KVM), fresh APKs built from
this source, with Google Messages cleared/force-stopped to recreate the cold
start condition:

```
scripts/smoke_test.sh
fresh-launch: launcher process alive after 20s
legacy-db: launcher process alive after 20s
graphify.db.unmigratable-1797472395877
OK (13 tests)
SMOKE-OK
```

- Full logcat: 0 `FATAL EXCEPTION`; crash buffer 0 bytes.
- Three additional full instrumented runs after clearing Google Messages:
  `OK (13 tests)` each time; **0** `START` events for
  `com.google.android.apps.messaging` in the captured logcat
  (`fixed-test-no-external-launch-logcat.txt`).
- APK launcher: `com.openjarvis.ui.MainActivity`.
- APK / test APK / ZIP SHA-256: `sha256.txt`.
- Screenshots: `screen-fresh-launch.png`, `screen-legacy-db.png`.

## Remaining limitations

- Physical **TECNO Spark 20 Pro (Android 13 / HiOS, ARM)** acceptance remains
  outstanding; this run only proves the x86_64 API 33 emulator.
- GitHub-hosted exact-head CI for the new commit needs owner approval if the
  automation-triggered `pull_request` run is `action_required`; the local
  evidence above is for the new head.
- No merge, release, `main` write, permission or secret change was performed.
