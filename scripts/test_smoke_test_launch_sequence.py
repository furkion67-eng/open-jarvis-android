#!/usr/bin/env python3
"""Regression tests for the issue #3 CI launch smoke script.

These guard the deterministic fresh-install sequence in ``scripts/smoke_test.sh``.

Root cause captured from CI run 48029331803: the script installed with
``adb install -r`` and then ran ``adb shell pm clear`` before launching
Scenario A. ``pm clear`` force-stops the app asynchronously, and ActivityManager
was still processing ``clearApplicationUserData`` when Scenario A launched,
killing the freshly started launcher. Two runs of the identical source produced
different results (one SMOKE-OK, one "launcher process died within 20s").

The fix must:
  * never use ``pm clear`` on the launch path;
  * prepare Scenario A with force-stop + uninstall + install (synchronous);
  * wait for ``sys.boot_completed`` before installing;
  * keep the real crash guard (``FATAL EXCEPTION``) and SMOKE-OK marker so a
    genuine app crash still fails the job.
"""
from __future__ import annotations

import sys
from pathlib import Path

SCRIPT = Path(__file__).resolve().with_name("smoke_test.sh")


def load_lines() -> list[str]:
    if not SCRIPT.is_file():
        raise AssertionError(f"smoke script not found: {SCRIPT}")
    return SCRIPT.read_text(encoding="utf-8").splitlines()


def first_index(lines: list[str], needle: str) -> int | None:
    for index, line in enumerate(lines):
        if needle in line:
            return index
    return None


def executable_lines() -> list[tuple[int, str]]:
    """Lines of the script excluding comments, so prose cannot satisfy checks."""
    return [
        (index, line)
        for index, line in enumerate(load_lines())
        if line.strip() and not line.lstrip().startswith("#")
    ]


def test_no_pm_clear_on_launch_path() -> None:
    offenders = [
        f"{index + 1}: {line.strip()}"
        for index, line in executable_lines()
        if "pm clear" in line
    ]
    assert not offenders, (
        "scripts/smoke_test.sh must not call `pm clear`; its asynchronous "
        "force-stop races the fresh launch (issue #3). Found:\n" + "\n".join(offenders)
    )


def test_no_adb_root_restart() -> None:
    offenders = [
        f"{index + 1}: {line.strip()}" for index, line in executable_lines() if "adb root" in line
    ]
    assert not offenders, (
        "scripts/smoke_test.sh must not run `adb root`; restarting adbd takes the "
        "device offline and races install/launch commands. Found:\n" + "\n".join(offenders)
    )


def test_boot_completed_checked_before_install() -> None:
    lines = load_lines()
    boot = first_index(lines, "sys.boot_completed")
    install = first_index(lines, 'adb install "$APP_APK"')
    assert boot is not None, "scripts/smoke_test.sh must wait for sys.boot_completed"
    assert install is not None, "scripts/smoke_test.sh must install the app APK"
    assert boot < install, "boot-completion wait must happen before the fresh install"


def test_deterministic_fresh_install_sequence() -> None:
    lines = load_lines()
    scenario_a = first_index(lines, 'echo "=== Scenario A')
    force_stop = first_index(lines, 'adb shell am force-stop "$APP_PKG"')
    uninstall = first_index(lines, 'adb uninstall "$APP_PKG"')
    install = first_index(lines, 'adb install "$APP_APK"')
    assert scenario_a is not None, "Scenario A marker is missing"
    assert force_stop is not None, "fresh-install prep must force-stop the package"
    assert uninstall is not None, "fresh-install prep must uninstall the package"
    assert install is not None, "fresh-install prep must install the app APK"
    assert force_stop < uninstall < install < scenario_a, (
        "Scenario A must be preceded by an ordered force-stop -> uninstall -> install "
        f"(got force-stop={force_stop}, uninstall={uninstall}, "
        f"install={install}, scenarioA={scenario_a})"
    )


def test_real_crash_detection_retained() -> None:
    text = SCRIPT.read_text(encoding="utf-8")
    assert "FATAL EXCEPTION" in text, "the crash-buffer FATAL EXCEPTION guard must remain"
    assert "SMOKE-FAIL" in text, "the smoke script must still emit SMOKE-FAIL on failure"
    assert "SMOKE-OK" in text, "the smoke script must still emit SMOKE-OK on success"


TESTS = [
    test_no_pm_clear_on_launch_path,
    test_no_adb_root_restart,
    test_boot_completed_checked_before_install,
    test_deterministic_fresh_install_sequence,
    test_real_crash_detection_retained,
]


def main() -> int:
    failed = 0
    for test in TESTS:
        try:
            test()
            print(f"PASS {test.__name__}")
        except AssertionError as exc:
            failed += 1
            print(f"FAIL {test.__name__}: {exc}")
    if failed:
        print(f"{failed} smoke-script regression test(s) failed")
        return 1
    print(f"OK ({len(TESTS)} smoke-script regression tests)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
