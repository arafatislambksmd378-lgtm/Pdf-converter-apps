#!/usr/bin/env python3
"""Require real test execution, including when the emulator does not start."""
import glob
import sys
import xml.etree.ElementTree as ET


def main() -> int:
    device = '--device' in sys.argv
    label = 'Device tests' if device else 'Unit tests'
    results = 'outputs/androidTest-results' if device else 'test-results'
    tests = failures = errors = skipped = 0
    suites = 0
    for path in glob.glob(f'app/build/{results}/**/TEST-*.xml', recursive=True):
        try:
            root = ET.parse(path).getroot()
        except Exception:  # noqa: BLE001 - partial reports are expected on failure
            continue
        for suite in root.iter('testsuite'):
            suites += 1
            tests += int(suite.get('tests', 0) or 0)
            failures += int(suite.get('failures', 0) or 0)
            errors += int(suite.get('errors', 0) or 0)
            skipped += int(suite.get('skipped', 0) or 0)

    print(
        f'::notice title={label}::{tests} tests, {failures} failures, '
        f'{errors} errors, {skipped} skipped across {suites} suite(s)'
    )
    if tests == 0 or failures or errors or skipped:
        print(f'::error title={label}::Missing, failed or skipped tests. Check the reports.')
        return 1
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
