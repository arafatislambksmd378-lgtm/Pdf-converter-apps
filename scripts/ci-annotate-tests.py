#!/usr/bin/env python3
"""Annotate individual test failures so they are visible without the job log."""
import glob
import xml.etree.ElementTree as ET


def main() -> int:
    found = False
    for path in glob.glob('app/build/test-results/**/*.xml', recursive=True):
        try:
            root = ET.parse(path).getroot()
        except Exception:  # noqa: BLE001
            continue
        for case in root.iter('testcase'):
            for failure in list(case.findall('failure')) + list(case.findall('error')):
                found = True
                name = (case.get('classname') or '') + '.' + (case.get('name') or '')
                text = ((failure.get('message') or '') + ' :: ' + (failure.text or '')).replace('\n', ' ')
                print(f'::error title=Test failed::{name}: {text[:1200]}')
    if not found:
        print('::error title=Unit tests::A required gate failed before tests could report.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
