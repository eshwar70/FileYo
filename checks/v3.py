"""With ANDROID_HOME set, run python3 checks/v3.py FileYo-2.2.0-arm64-v8a.apk new.apk"""
from collections import Counter
from pathlib import Path
import difflib
import hashlib
import os
import re
import sys

from dex_parity import check as check_dex
from packed_release import DECODER, PACKED
from release_parity import certificate, check, components, manifest, payload, tool, tools

BASE = 'b5d1a0663021a284e51a72c06afbb8413eb32ddc234127e832fa774bc5b1c28d'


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
    check("package: name='app.folio.scan' versionCode='24' versionName='3.0.0'" in info,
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
    check(not changed, f'Changed assets or libraries: {changed[:30]}')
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
