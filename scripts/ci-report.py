#!/usr/bin/env python3
"""Surface Gradle/Kotlin compile errors as GitHub check annotations.

Usage: ci-report.py <logfile> <exit-status> <label>

GitHub only shows a handful of log lines on a failed job, and the job log
artifact is not always retrievable, so compile errors are promoted to
annotations which are visible from the Checks API.

Handles both compiler formats:
  Kotlin : e: file:///path/Foo.kt:12:34 Unresolved reference: bar
  Javac  : /path/Foo.java:12: error: cannot find symbol
"""
import re
import sys

COMPILER = re.compile(
    r'^(?:e: )?(?:file://)?([^:\s]+\.(?:kt|kts|java|xml)):(\d+)(?::(\d+))?:?\s*(?:error:|e:)?\s*(.+)$'
)

FAILURE_MARKERS = (
    'FAILURE: Build failed',
    'What went wrong:',
    'Caused by:',
    'Execution failed for task',
    '> Task ',
    'Compilation error',
    'Unresolved reference',
    'e: ',
    'FAILED',
)


def main() -> int:
    log_path = sys.argv[1] if len(sys.argv) > 1 else 'build.log'
    status = int(sys.argv[2]) if len(sys.argv) > 2 else 1
    label = sys.argv[3] if len(sys.argv) > 3 else 'build'

    try:
        lines = open(log_path, errors='replace').read().splitlines()
    except OSError:
        print(f'::error title={label}::Log {log_path} was not produced; the task never started.')
        return 0

    seen = set()
    emitted = 0
    for raw in lines:
        line = raw.strip()
        m = COMPILER.match(line)
        if not m or status == 0:
            continue
        path, lineno, _col, message = m.group(1), m.group(2), m.group(3), m.group(4)
        key = (path, lineno, message)
        if key in seen:
            continue
        seen.add(key)
        emitted += 1
        if emitted > 60:
            break
        # Keep only the tail of the path so annotations stay readable.
        short = '/'.join(path.split('/')[-4:])
        print(f'::error file={short},line={lineno}::{message[:900]}')

    if status != 0 and emitted == 0:
        # No compiler-style line matched. Fall back to the Gradle failure tail so
        # the cause is never silent, whatever the toolchain printed.
        interesting = [
            ln.rstrip() for ln in lines
            if any(k in ln for k in FAILURE_MARKERS)
        ]
        chosen = interesting[-12:] if interesting else [
            ln.rstrip() for ln in lines[-25:] if ln.strip()
        ]
        for ln in chosen:
            print(f'::error title={label}::{ln.strip()[:900]}')

    if status == 0:
        print(f'::notice title={label}::passed')
    else:
        print(f'::error title={label}::gate failed with exit code {status}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
