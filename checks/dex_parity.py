#!/usr/bin/env python3
"""Compare runtime lookup targets. Put SDK build-tools on PATH, pass old.apk new.apk."""
import re
import subprocess
import sys

BRIDGE = 'Lorg/libreoffice/androidlib/LOActivity;'
NATIVE = {BRIDGE, 'Lorg/libreoffice/androidlib/COWebViewClient;',
          'Ldev/offlineoffice/pdf/PdfiumNative;'}
PROVIDERS = {
    'Ldev/offlineoffice/app/data/AppDatabase_Impl;',
    'Lcom/google/mlkit/vision/text/internal/TextRegistrar;',
    'Lcom/google/mlkit/vision/common/internal/VisionCommonRegistrar;',
    'Lcom/google/mlkit/common/internal/CommonComponentRegistrar;',
}
JS = {'postMobileMessage', 'postMobileDebug', 'postMobileError',
      'isChromeOS', 'hasHardwareKeyboard'}


def check(apk, candidate=False):
    methods, providers, native, js = set(), set(), set(), set()
    # dexdump -a prints each class's annotations before its descriptor.
    dump = subprocess.check_output(['dexdump', '-a', apk]).decode('latin1')
    for block in dump.split("\n  source_file_idx"):
        descriptor = re.search(r"Class descriptor\s+: '([^']+)'", block)
        if not descriptor:
            continue
        owner = descriptor[1]
        if candidate and owner.startswith(('Landroidx/camera/', 'Ldev/offlineoffice/app/scan/')):
            raise SystemExit(f'{apk}: unexpected scanner class {owner}')
        if owner not in PROVIDERS | NATIVE:
            continue
        if owner == BRIDGE:
            js.update(re.findall(r"Annotations on method #\d+ '([^']+)'\n"
                                 r"  VISIBILITY_RUNTIME Landroid/webkit/JavascriptInterface;", block))
        for name, sig, access in re.findall(
                r"name +: '([^']+)'\n +type +: '(\([^']+)'\n +access +: ([^\n]+)", block):
            if owner in PROVIDERS and (name, sig) == ('<init>', '()V') and 'PUBLIC' in access:
                providers.add(owner)
            if owner in NATIVE and 'NATIVE' in access:
                native.add(owner)
                methods.add((owner, name, sig, access))
            if owner == BRIDGE and name in JS | {'rawCallFakeWebsocketOnMessage'}:
                methods.add((owner, name, sig, access))
    if js != JS or providers != PROVIDERS or native != NATIVE:
        raise SystemExit(f'{apk}: JS mismatch {JS ^ js}, missing providers {PROVIDERS - providers}, missing JNI {NATIVE - native}')
    print(f'{apk}: {len(methods)} bridge methods, {len(js)} runtime JS annotations, {len(providers)} public provider constructors')
    return methods


if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    diff = check(sys.argv[1]) ^ check(sys.argv[2], candidate=True)
    if diff:
        raise SystemExit(f'Changed bridge signatures or access flags: {sorted(diff)}')
