#!/usr/bin/env python3
"""Enforce lint as a real quality gate.

Usage: ci-lint.py <lint.log> <gradle-exit-status>

Fails (exit 1) when:
  * Gradle itself failed to run lint, or
  * the lint XML report contains any severity=Error/Fatal issue.

Warnings do not fail the build, which matches the project lint policy.
"""
import glob
import sys
import xml.etree.ElementTree as ET


def main() -> int:
    log_path = sys.argv[1] if len(sys.argv) > 1 else 'lint.log'
    gradle_status = int(sys.argv[2]) if len(sys.argv) > 2 else 1

    if gradle_status != 0:
        try:
            lines = open(log_path, errors='replace').read().splitlines()
        except OSError:
            lines = []
        for line in [ln.strip() for ln in lines if 'What went wrong' in ln or 'FAILURE' in ln][-8:]:
            print(f'::error title=lint::{line[:900]}')
        print(f'::error title=lint::lint task failed with exit code {gradle_status}')
        return 1

    errors = []
    reports = glob.glob('app/build/reports/lint-results-debug.xml', recursive=True)
    if not reports:
        print('::error title=lint::No lint XML report was produced, so lint could not be verified.')
        return 1

    for path in reports:
        try:
            root = ET.parse(path).getroot()
        except Exception as exc:  # noqa: BLE001 - report and fail closed
            print(f'::error title=lint::Could not parse {path}: {exc}')
            return 1
        for issue in root.iter('issue'):
            severity = (issue.get('severity') or '').lower()
            if severity not in ('error', 'fatal'):
                continue
            message = issue.get('message') or issue.get('id') or 'lint error'
            location = issue.find('location')
            file_name = location.get('file') if location is not None else ''
            line_no = (location.get('line') if location is not None else None) or '1'
            errors.append((file_name, line_no, message, severity))

    for file_name, line_no, message, severity in errors:
        print(f'::error file={file_name},line={line_no}::[{severity.upper()}] {message[:900]}')

    if errors:
        print(f'::error title=lint::Lint reported {len(errors)} error/fatal issue(s). Gate failed.')
        return 1

    print('::notice title=lint::No lint errors. Gate passed.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
