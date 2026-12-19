"""With ANDROID_HOME set, run python3 checks/v311r4.py FileYo-3.1.1-arm64-v8a.apk new.apk"""
from collections import Counter
from pathlib import Path
import difflib
import hashlib
import zipfile
import lzma
import os
import re
import sys

from dex_parity import check as check_dex
from packed_release import DECODER, PACKED
from release_parity import certificate, check, components, manifest, payload, tool, tools

BASE = '5862b214e837ce4d9859f3ac20154da4f59ae02c08bda20ae3920b154cafa709'


def split_manifest(path):
    lines = components(manifest(path))
    rest, filters = [], []
    for index, line in enumerate(lines):
        if line.strip() == 'E: intent-filter':
            filters.append(Counter())
        if line.strip() == 'E: data' and re.match(
                r'\s*A: android:(mimeType|pathSuffix)\(', lines[index + 1]):
            value = lines[index + 1]
            check('="*/*"' not in value, 'Unrestricted intent filter')
            filters[-1][value] += 1
        elif re.match(r'\s*A: android:(mimeType|pathSuffix)\(', line) and lines[index-1].strip() == 'E: data':
            continue
        else:
            rest.append(line)
    return rest, filters


def verify(old, new):
    with old.open('rb') as src:
        check(hashlib.file_digest(src, 'sha256').hexdigest() == BASE, 'Wrong baseline APK')
    check(new.stat().st_size < 100_000_000, 'APK must stay below 100 MB')
    check(certificate(old) == certificate(new), 'Signing certificate changed')
    info = tool('aapt', 'dump', 'badging', new)
    check("package: name='app.folio.scan' versionCode='29' versionName='3.1.1'" in info,
          'Unexpected package or version')
    check('application-debuggable' not in info, 'Debuggable build')
    before, old_filters = split_manifest(old)
    after, new_filters = split_manifest(new)
    check(before == after, '\n'.join(difflib.unified_diff(before, after, lineterm='')))
    for index, (a, b) in enumerate(zip(old_filters, new_filters, strict=True)):
        check(a <= b, f'Filter {index} lost {a - b}')
        for item in b - a:
            check(any(s.split('(')[0] == item.split('(')[0] for s in a),
                  f'Filter {index}: unexpected new data constraint {item}')
    for forbidden in ('android.permission.CAMERA', 'android.permission.INTERNET',
                      'android.permission.ACCESS_NETWORK_STATE', 'ScanActivity', 'androidx.camera'):
        check(forbidden not in '\n'.join(after), f'Unexpected {forbidden}')
    print('PASS signing, package, size, offline permissions, launcher and intent coverage')
    a, b = payload(old), payload(new)
    changed = sorted(n for n in a.keys() | b.keys() if a.get(n) != b.get(n))
    bridge='lib/arm64-v8a/liboopdf.so'
    expected=Path('third_party/pdf-prebuilt/jniLibs/arm64-v8a/liboopdf.so')
    check(b[bridge]==hashlib.sha256(expected.read_bytes()).digest(),'Incorrect PDF bridge')
    print('PASS rebuilt PDF bridge',b[bridge].hex())
    changed=[n for n in changed if n!=bridge]
    check(not changed, f'Changed assets or libraries: {changed[:30]}')
    with new.open('rb') as src:
        print(f"{hashlib.file_digest(src, 'sha256').hexdigest()}  {new.name}")
    with zipfile.ZipFile(new) as apk:
        check(apk.testzip() is None, 'Failed APK CRC check')
        check(len(apk.namelist()) == len(set(apk.namelist())), 'Duplicate ZIP entries')
        with apk.open(PACKED) as raw, lzma.LZMAFile(raw) as data:
            digest = hashlib.sha256()
            for block in iter(lambda: data.read(1<<20), b''):
                digest.update(block)
            check(data.tell()==161887232 and digest.hexdigest()=='4037e95857e1633bc0f2cefe7c15b89c777d49e63b6959f8c857613aec4f2cc4','Office engine content changed')
    print('PASS all APK archive checks and complete decompressed engine SHA-256')
    for name in (PACKED, DECODER):
        print(f'PASS identical SHA-256 {b[name].hex()} {name}')
    print('PASS all native libraries, offline assets excluding ART profiles, ZIP and ELF alignment')
    os.environ['PATH'] = str(tools) + os.pathsep + os.environ['PATH']
    diff = check_dex(old) ^ check_dex(new, candidate=True)
    check(not diff, f'Changed bridge signatures or access flags: {sorted(diff)}')
    print('PASS bridge signatures, provider constructors, no scanner classes')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    verify(*map(Path, sys.argv[1:]))
