"""Compare matching ABI APKs with Python 3.11 and Android SDK build tools.
Run: python3 checks/release_parity.py reference.apk candidate.apk
"""
import difflib
import hashlib
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import zipfile

tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'


def tool(executable, *args):
    return subprocess.check_output([tools / executable, *args], text=True)


def check(ok, message):
    if not ok:
        raise SystemExit(message)


# FileYo 2.0.0 CameraX 1.4.2 payload. Remove only these specific components
# from the reference before comparing every other entry to the candidate.
CAMERA_LIBS = {'libimage_processing_util_jni.so', 'libsurface_util_jni.so'}
CAMERA_NODES = {
    'uses-permission': {'android.permission.CAMERA'},
    'uses-feature': {'android.hardware.camera', 'android.hardware.camera.any', 'android.hardware.camera.autofocus'},
    'activity': {'dev.offlineoffice.app.scan.ScanActivity'},
    'service': {'androidx.camera.core.impl.MetadataHolderService'},
}


def without_scanner(lines):
    result = []
    skip_depth = None
    for i, line in enumerate(lines):
        if skip_depth is not None:
            if len(line) - len(line.lstrip()) > skip_depth:
                continue
            skip_depth = None
        tag = re.fullmatch(r'( +)E: ([a-z-]+)', line)
        if tag and tag[2] in CAMERA_NODES:
            name = re.search(r'android:name\(.*?\)="([^"]+)"', lines[i+1])
            if name and name[1] in CAMERA_NODES[tag[2]]:
                skip_depth = len(tag[1])
                continue
        result.append(line)
    return result


def components(lines):
    # Gradle can reorder sibling services and receivers when dependencies change.
    # Compare complete declarations including their permissions, filters and metadata.
    rest, blocks, active = [], [], False
    for line in lines:
        if line in ("      E: service", "      E: receiver"):
            blocks.append([line])
        elif blocks and line.startswith("        ") and active:
            blocks[-1].append(line)
            continue
        else:
            rest.append(line)
        active = line in ("      E: service", "      E: receiver")
    return rest + [line for block in sorted(blocks) for line in block]


def manifest(path):
    # Resource IDs can move after resource shrinking. Compare symbolic references.
    names = dict(re.findall(r'spec resource (0x7f\w+) ([^ ]+): flags=', tool('aapt', 'dump', 'resources', path)))
    lines = []
    for line in tool('aapt', 'dump', 'xmltree', path, 'AndroidManifest.xml').splitlines():
        if re.search(r'A: android:version(Code|Name)\(', line):
            continue
        line = re.sub(r' \(line=\d+\)$', '', line)
        line = re.sub(r'@(0x7f\w+)', lambda m: '@' + names[m[1]], line)
        lines.append(line)
    return lines


def certificate(path):
    output = tool('apksigner', 'verify', '--print-certs', path)
    fingerprints = re.findall('certificate SHA-256 digest: ([a-f0-9]+)', output)
    check(fingerprints, 'No signing certificate')
    return fingerprints


def elf(stream, name):
    header = stream.read(64)
    check(header[:6] == b'\x7fELF\x02\x01', f'Unexpected ELF format in {name}')
    offset, = struct.unpack_from('<Q', header, 32)
    size, count = struct.unpack_from('<HH', header, 54)
    stream.seek(offset)
    loads = 0
    for _ in range(count):
        kind, _, file_offset, address, _, _, _, align = struct.unpack('<II6Q', stream.read(size))
        if kind == 1:
            loads += 1
            check(align >= 16384 and not (address - file_offset) % 16384, f'16 KiB ELF alignment failed in {name}')
    check(loads, f'No PT_LOAD in {name}')


def payload(path):
    tool('zipalign', '-c', '-P', '16', '4', path)
    hashes = {}
    with zipfile.ZipFile(path) as z:
        check(len(set(z.namelist())) == len(z.infolist()), 'Duplicate ZIP names')
        for name in z.namelist():
            if not name.startswith(('assets/', 'lib/')) or name in ('assets/dexopt/baseline.prof', 'assets/dexopt/baseline.profm'):
                continue
            if name.endswith('.so'):
                with z.open(name) as stream:
                    elf(stream, name)
            with z.open(name) as stream:
                hashes[name] = hashlib.file_digest(stream, 'sha256').digest()
    libs = sum(n.endswith('.so') for n in hashes)
    assets = sum(n.startswith('assets/') for n in hashes)
    check(libs and assets, 'Missing libraries or assets')
    print(f'{path.name}: {libs} ELF libraries, {assets} assets, {path.stat().st_size:,} bytes')
    return hashes


if __name__ == '__main__':
    old, new = map(Path, sys.argv[1:])
    check(certificate(old) == certificate(new), 'Signing certificate changed')
    before, after = components(without_scanner(manifest(old))), components(manifest(new))
    check(before == after, '\n'.join(difflib.unified_diff(before, after, lineterm='')))
    a, b = payload(old), payload(new)
    a = {n:h for n,h in a.items() if not (n.startswith('lib/') and Path(n).name in CAMERA_LIBS)}
    changed = sorted(n for n in a.keys() | b.keys() if a.get(n) != b.get(n))
    check(not changed, f'{len(changed)} payload differences: {changed[:30]}')
    print('PASS signature, manifest excluding version and removed scanner, ZIP and 16 KiB ELF alignment, identical native libraries and assets excluding removed CameraX libs and generated ART profiles')
