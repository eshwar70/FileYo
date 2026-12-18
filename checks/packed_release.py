"""Verify signed ARM64 FileYo 2.2.0 against the original signed FileYo 2.1.0.
Run with Python 3.11+ and ANDROID_HOME set:
python3 checks/packed_release.py FileYo-2.1.0-arm64-v8a.apk FileYo-2.2.0-arm64-v8a.apk
"""
import difflib
import hashlib
import lzma
from pathlib import Path
import sys
import zipfile

from release_parity import certificate, check, components, manifest, payload, tool

BASELINE = '473879657e08a272da282d19163f223b7d204430dad50885e8a2ae1009ad69e6'
ENGINE = 'lib/arm64-v8a/liblo-native-code.so'
DECODER = 'lib/arm64-v8a/libfileyoxz.so'
PACKED = 'assets/office-engine.xz'


def compare_engine(packed, original):
    """Independently decode exactly one complete XZ stream, checking every byte."""
    decoder = lzma.LZMADecompressor(format=lzma.FORMAT_XZ)
    count = 0
    while not decoder.eof:
        chunk = packed.read(65536) if decoder.needs_input else b''
        check(chunk or not decoder.needs_input, 'Truncated XZ stream')
        data = decoder.decompress(chunk, max_length=1 << 20)
        check(original.read(len(data)) == data, f'Engine mismatch in block at offset {count}')
        count += len(data)
    check(not decoder.unused_data and not packed.read(1), 'Trailing XZ bytes')
    check(count and not original.read(1), 'Engine length mismatch')
    print(f'PASS full XZ decode matches all {count:,} original engine bytes')


def verify(old, new):
    with old.open('rb') as src:
        check(hashlib.file_digest(src, 'sha256').hexdigest() == BASELINE, 'Wrong baseline APK')
    check(new.stat().st_size < 100_000_000, 'Signed APK must be under 100,000,000 bytes')
    check(certificate(old) == certificate(new), 'Signing certificate changed')
    info = tool('aapt', 'dump', 'badging', new)
    check("package: name='app.folio.scan' versionCode='23' versionName='2.2.0'" in info,
          'Unexpected package or version')
    check('application-debuggable' not in info, 'Debuggable build')
    before, after = components(manifest(old)), components(manifest(new))
    check(before == after, '\n'.join(difflib.unified_diff(before, after, lineterm='')))
    a, b = payload(old), payload(new)
    check(a.keys() - b.keys() == {ENGINE}, 'Unexpected removals or redundant engine copy')
    check(b.keys() - a.keys() == {PACKED, DECODER}, 'Unexpected additions or missing XZ components')
    changed = sorted(name for name in a.keys() & b.keys() if a[name] != b[name])
    check(not changed, f'Unexpected changed assets or libraries: {changed[:20]}')
    with zipfile.ZipFile(old) as ref, zipfile.ZipFile(new) as apk:
        with apk.open(DECODER) as so:
            header = so.read(20)
            check(header[16:20] == b'\x03\x00\xb7\x00', 'Expected an AArch64 shared library')
        with apk.open(PACKED) as packed, ref.open(ENGINE) as original:
            compare_engine(packed, original)
    print('PASS size, signature, package, manifest, ZIP and 16 KiB ELF alignment, '
          'unchanged other native libraries and assets excluding generated ART profiles')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    verify(*map(Path, sys.argv[1:]))
