#!/usr/bin/env python3
"""Verify a standalone PDF Creator APK with Android SDK Build Tools 35+ on PATH.

A signing block, a .RSA entry, a filename or a substring in the manifest is NOT
proof. apksigner must verify the bytes for the SDK range in the binary manifest.
"""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import sys
import zipfile

PACKAGE = 'com.arena.pdfcreator'
ABIS = {'armeabi-v7a': (1, 40), 'arm64-v8a': (2, 183), 'x86': (1, 3), 'x86_64': (2, 62)}
PERMISSIONS = {
    'android.permission.WAKE_LOCK', 'android.permission.RECEIVE_BOOT_COMPLETED',
    'android.permission.FOREGROUND_SERVICE', f'{PACKAGE}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION',
}


def require(valid, message):
    if not valid:
        raise ValueError(message)


def run(*cmd):
    result = subprocess.run(cmd, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    require(result.returncode == 0, f'{cmd[0]} failed: {result.stdout.strip()}')
    return result.stdout


def check_archive(apk):
    libraries = {}
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), 'Duplicate ZIP entries')
        require({'AndroidManifest.xml', 'classes.dex', 'resources.arsc'} <= set(names), 'Missing APK entries')
        require(archive.testzip() is None, 'ZIP CRC check failed')
        for entry in names:
            if not (entry.startswith('lib/') and entry.endswith('.so')):
                continue
            _, abi, name = entry.split('/')
            with archive.open(entry) as stream:
                header = stream.read(20)
            # ELF class (32/64 bit), little endian, e_machine for this ABI.
            require(len(header) == 20 and header[:4] == b'\x7fELF' and header[5] == 1
                    and ABIS.get(abi) == (header[4], int.from_bytes(header[18:20], 'little')),
                    f'Invalid ELF/ABI: {entry}')
            libraries.setdefault(name, set()).add(abi)
    for name, abis in libraries.items():
        require(abis == set(ABIS), f'Not universal: {name} is present for {sorted(abis)}')
    run('zipalign', '-c', '-P', '16', '4', apk)
    return sorted(libraries)


def check_manifest(apk, expected_code, expected_name):
    badging = run('aapt', 'dump', 'badging', apk)

    def field(prefix):
        match = re.search(rf"^{re.escape(prefix)}'([^']+)'", badging, re.M)
        require(match, f'Missing {prefix}')
        return match[1]

    require(field('package: name=') == PACKAGE, 'Wrong package (debug APKs are not releases)')
    pkg = next(line for line in badging.splitlines() if line.startswith('package:'))
    attrs = dict(re.findall(r"(\w+)='([^']*)'", pkg))
    require('split' not in attrs and 'application-debuggable' not in badging, 'Split or debuggable APK')
    code, name = int(attrs['versionCode']), attrs['versionName']
    require(1 <= code <= 2_100_000_000 and name, 'Invalid APK version')
    require(expected_code is None or code == expected_code, f'Expected versionCode {expected_code}, got {code}')
    require(expected_name is None or name == expected_name, f'Expected versionName {expected_name}, got {name}')
    require(field('sdkVersion:') == '24' and field('targetSdkVersion:') == '34', 'Unexpected min/target SDK')
    require('maxSdkVersion:' not in badging, 'Unexpected maxSdkVersion')
    require(field('launchable-activity: name=') == PACKAGE + '.MainActivity', 'Wrong launcher activity')
    permissions = set(re.findall(r"^uses-permission[^:]*: name='([^']+)'", badging, re.M))
    require(permissions == PERMISSIONS, f'Merged permissions changed: {sorted(permissions)}')
    xml = run('aapt', 'dump', 'xmltree', apk, 'AndroidManifest.xml')
    for flag in ('testOnly', 'debuggable', 'isSplitRequired'):
        require(not re.search(rf'android:{flag}\b[^\n]*=(?:\(type 0x12\))?(?:true|0x(?:f+|1)\b)', xml),
                f'Uninstallable release flag: {flag}')
    require(f'"{PACKAGE}.fileprovider"' in xml, 'Wrong FileProvider authority')
    return code, name, sorted(permissions)


def check_signature(apk, expected, emulator_only):
    output = run('apksigner', 'verify', '--verbose', '--print-certs', apk)
    require(re.search(r'^Number of signers: 1\s*$', output, re.M), 'Expected one signer')
    for scheme in ('v2', 'v3'):
        require(re.search(rf'^Verified using {scheme} scheme .*: true\s*$', output, re.M),
                f'Signature scheme {scheme} did not verify')
    # Both "Signer #1 ..." and newer "V2 Signer: ..." / "V3 Signer: ..." formats.
    fingerprints = set(re.findall(r'certificate SHA-256 digest: ([0-9a-f]{64})\s*$', output, re.M | re.I))
    require(len(fingerprints) == 1, 'Missing or inconsistent signer certificates')
    fingerprint = fingerprints.pop().lower()
    if expected is not None:
        require(fingerprint == expected.lower().replace(':', ''), 'Unexpected signing certificate')
    debug = 'cn=android debug' in output.lower()
    require(debug == emulator_only, 'Wrong signer type: Android Debug is allowed only for emulator rehearsals')
    return fingerprint


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--version-code', type=int)
    parser.add_argument('--version-name')
    parser.add_argument('--cert-sha256')
    parser.add_argument('--sha256')
    parser.add_argument('--report', type=Path)
    parser.add_argument('--emulator-only', action='store_true', help='Require a test certificate, never publish')
    args = parser.parse_args()
    apk = args.apk
    libs = check_archive(apk)
    code, name, permissions = check_manifest(apk, args.version_code, args.version_name)
    cert = check_signature(apk, args.cert_sha256, args.emulator_only)
    with apk.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    require(args.sha256 is None or digest == args.sha256.lower(), 'APK checksum mismatch')
    lines = [
        f'Package: {PACKAGE} · versionName {name} · versionCode {code} · minSdk 24 · targetSdk 34',
        f'Native libraries: {", ".join(libs) or "none"} · ABIs: {", ".join(ABIS) if libs else "independent"}',
        f'Permissions: {", ".join(permissions)}',
        f'APK Signature Schemes v2 + v3 verified · certificate SHA-256: {cert}',
        f'Size: {apk.stat().st_size} bytes · APK SHA-256: {digest}',
    ]
    if args.emulator_only:
        lines.insert(0, 'EMULATOR ONLY — Android Debug test signer, NOT for distribution')
    for line in lines:
        print(f'::notice title=APK::{line}')
    if args.report:
        args.report.write_text(''.join(f'- {line}\n' for line in lines), encoding='utf-8')


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        print('::error title=APK verification::' + ' '.join(str(error).splitlines()), file=sys.stderr)
        sys.exit(1)
