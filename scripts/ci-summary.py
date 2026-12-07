#!/usr/bin/env python3
"""Publish unit test totals as a workflow notice, and flag a zero-test run."""
import glob
import xml.etree.ElementTree as ET


def main() -> int:
    tests = failures = errors = skipped = 0
    suites = 0
    for path in glob.glob('app/build/test-results/**/*.xml', recursive=True):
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
        f'::notice title=Unit tests::{tests} tests, {failures} failures, '
        f'{errors} errors, {skipped} skipped across {suites} suite(s)'
    )
    if tests == 0:
        # Zero executed tests almost always means compilation failed, which the
        # dedicated compile gate reports separately.
        print('::warning title=Unit tests::No tests were executed.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
