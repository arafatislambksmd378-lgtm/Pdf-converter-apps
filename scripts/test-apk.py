#!/usr/bin/env python3
"""Black-box tests of the *actual* minified APK on a clean API 34 AVD.

No debug hooks, run-as, granted permissions, -t, -d or automatic uninstall on
failure. Only uninstall our own fresh install to set up the second test.
"""
import argparse
import hashlib
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

from pypdf import PdfReader

APP = 'com.arena.pdfcreator'
COMPONENT = f'{APP}/.MainActivity'
LIBRARY = f'/sdcard/Android/data/{APP}/files/PDFCreator'
FIXTURES = Path(__file__).resolve().parents[1] / 'app/src/test/resources/fixtures'


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def notice(message):
    print('::notice title=Android 14::' + ' '.join(message.splitlines()), flush=True)


def adb(*args):
    result = subprocess.run(['adb', *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            text=True, timeout=120)
    output = result.stdout.strip()
    if result.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {output}")
    return output


def shell(command):
    return adb('shell', command)


def install(apk, expected, phase):
    output = adb('install', '-r', apk)
    notice(f'{phase}: adb install -r {apk}: {output}')
    require('Success' in output.splitlines(), output)
    info = shell(f'dumpsys package {APP}')
    require(re.search(rf'\bversionCode={expected}\b', info), f'Expected installed versionCode {expected}')
    first = re.search(r'firstInstallTime=([^\r\n]+)', info)
    require(first, 'Android did not report firstInstallTime')
    return first[1]


def center(node):
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.get('bounds')))
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(label, timeout=35, optional=False):
    """Use visible text or accessibility descriptions, not fixed coordinates."""
    deadline = time.monotonic() + timeout
    visible = []
    while time.monotonic() < deadline:
        xml = shell('uiautomator dump /sdcard/ui.xml >/dev/null && cat /sdcard/ui.xml')
        if '<hierarchy' not in xml:
            continue
        tree = ET.fromstring(xml[xml.index('<hierarchy'):])
        visible = []
        wait_button = None
        for node in tree.iter('node'):
            for key in ('text', 'content-desc'):
                value = node.get(key, '').strip()
                if value:
                    visible.append(value)
                if value.casefold() == label.casefold() and node.get('enabled') == 'true':
                    return center(node)
            if (node.get('text') or '').strip().casefold() == 'wait' and node.get('enabled') == 'true':
                wait_button = center(node)
        if 'Something went wrong' in visible:
            raise RuntimeError(f'App error: {visible}')
        # A slow API 34 launcher can show its own ANR over the app while the app
        # is responsive. Keep testing: dismiss with Wait, never Close app.
        if wait_button and any("isn't responding" in value for value in visible):
            notice(f'Dismissed a system ANR dialog while waiting for {label!r}')
            shell(f'input tap {wait_button[0]} {wait_button[1]}')
            time.sleep(2)
    if optional:
        return None
    raise RuntimeError(f'Expected {label!r}, visible: {visible}')


def tap(label):
    x, y = find(label)
    print(f'Tap {label} ({x},{y})', flush=True)
    shell(f'input tap {x} {y}')


def launch(phase):
    output = shell(f'am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {COMPONENT}')
    require('Status: ok' in output, output)
    print(output, flush=True)
    find('Images to PDF')
    activities = shell('dumpsys activity activities')
    require(re.search(rf'topResumedActivity=.* {re.escape(APP)}/', activities), 'MainActivity not resumed')
    if phase:
        notice(f'{phase}: {output} — dashboard visible and resumed')


def read_pdf(name, work):
    local = work / name
    adb('pull', f'{LIBRARY}/{name}', str(local))
    pdf = PdfReader(local)
    require(len(pdf.pages) == 51, f'{name}: got {len(pdf.pages)} pages, expected 51')
    # Verify every surviving JPEG stream against the source, not a success toast.
    original = (FIXTURES / 'jpeg_240x180.jpg').read_bytes()
    for page in pdf.pages[1:]:
        image, = page['/Resources']['/XObject'].values()
        require(image.get_object().get_data() == original, 'JPEG data changed')
    return pdf.pages[0]


def pdf_tools(work):
    # Android's own DocumentsUI grants a directory URI. More than 50 images
    # must survive selection, preview, editing and export, not just a model test.
    folder = work / '00PDF'
    folder.mkdir()
    shutil.copy(FIXTURES / 'rot_400x250.png', folder / '01.png')
    for i in range(2, 53):
        shutil.copy(FIXTURES / 'jpeg_240x180.jpg', folder / f'{i:02}.jpg')
    adb('push', str(folder), '/sdcard/')
    tap('Images to PDF')
    tap('Import a whole folder')
    tap('00PDF')
    tap('Use this folder')
    tap('Allow')
    find('52 images')
    left, right = find('01.png'), find('02.jpg')
    require(left[0] < right[0] and abs(left[1] - right[1]) < 5, 'Expected two columns')
    tap('Rotate right')
    tap('Move later')
    require(find('02.jpg')[0] < find('01.png')[0], 'Image order did not change')
    tap('Remove image')
    tap('Create PDF · 51')
    find('PDF Created Successfully!', timeout=90)
    name, = re.findall(r'^Images_\d+\.pdf$', shell(f'ls -1 {LIBRARY}'), re.M)
    first = read_pdf(name, work)
    image, = first['/Resources']['/XObject'].values()
    image = image.get_object()
    require((image['/Width'], image['/Height']) == (250, 400), 'Rotated image lost pixels')
    notice('Images to PDF: SAF import of 52 images, two columns, rotate, reorder, delete, 51-page export; full-resolution PNG and 50 byte-identical JPEGs')

    # Pick that very PDF as a user-owned input through ACTION_OPEN_DOCUMENT.
    picked = '/sdcard/Download/created.pdf'
    adb('push', str(work / name), picked)
    shell(f'am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{picked}')
    shell(f'am force-stop {APP}')
    launch(None)
    # The search placeholder is drawn behind an EditText, not exposed to
    # Android accessibility. Use the actual directory entry instead.
    tap('All Tools')
    tap('Manage PDF Pages')
    tap('Select PDF files')
    # DocumentsUI may either start in Recents or restore the last SAF folder.
    if not find('created.pdf', timeout=7, optional=True):
        tap('Show roots')
        tap('Downloads')
    tap('created.pdf')
    find('Save 51-page PDF')
    tap('Start')
    tap('Blank')
    tap('Insert')
    find('Save 52-page PDF')
    tap('Move later')  # [rotated, blank, ...]
    tap('Delete page')
    tap('Delete')
    tap('Save 51-page PDF')
    tap('Save new PDF')
    find('Success', timeout=90)
    first = read_pdf('created_pages.pdf', work)
    require('/Contents' not in first, 'Expected inserted blank page at the start')
    require(shell(f'sha256sum {picked}').split()[0] == hashlib.sha256((work / name).read_bytes()).hexdigest(),
            'Manage PDF Pages changed the original')
    notice('Manage PDF Pages: picked generated PDF, inserted a blank, reordered, deleted, saved a separate 51-page PDF and verified both files')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('previous', type=int)
    parser.add_argument('current', type=int)
    args = parser.parse_args()
    require(args.current > args.previous, 'Update test requires a strictly newer APK')
    require(adb('get-serialno').startswith('emulator-') and shell('getprop ro.kernel.qemu') == '1'
            and shell('getprop ro.build.version.sdk') == '34', 'Requires a disposable Android 14 emulator')
    require(f'package:{APP}' not in shell('pm list packages').splitlines(), 'AVD is not clean')
    abis = shell('getprop ro.product.cpu.abilist').split(',')
    notice(f"API 34 {abis}, {shell('df -h /data').splitlines()[-1]}")
    # Wait for user unlock and first-boot broadcasts, not merely sys.boot_completed.
    shell('am wait-for-broadcast-idle')
    shell('wm dismiss-keyguard')
    install('app.apk', args.current, 'Fresh install')
    launch('Fresh launch')
    require('Success' in adb('uninstall', APP), 'Failed to reset the emulator')
    before = install('previous.apk', args.previous, 'Install lower version')
    launch('Previous launch')
    after = install('app.apk', args.current, 'In-place update')
    require(before == after, 'firstInstallTime changed across the update')
    launch(f'Updated {args.previous} → {args.current}; firstInstallTime unchanged ({before})')
    with tempfile.TemporaryDirectory() as tmp:
        pdf_tools(Path(tmp))
    # The API 34 Google APIs x86_64 image also has an ARM64 native bridge.
    # Exercise the ARM binary where advertised, in addition to the default ABI.
    if 'arm64-v8a' in abis:
        require('Success' in adb('uninstall', APP), 'Could not reset the AVD for ARM64')
        output = adb('install', '--abi', 'arm64-v8a', 'app.apk')
        require('Success' in output.splitlines(), output)
        require('primaryCpuAbi=arm64-v8a' in shell(f'dumpsys package {APP}'), 'Expected ARM64 install')
        launch('ARM64 install and launch (emulator native bridge)')


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('::error title=APK test::' + ' '.join(str(error).splitlines())[:2400], flush=True)
        if adb('get-serialno').startswith('emulator-'):
            crashes = adb('logcat', '-d', '-b', 'crash').strip()
            if crashes:
                print('::error title=Crash log::' + ' '.join(crashes.splitlines())[:2500])
        sys.exit(1)
