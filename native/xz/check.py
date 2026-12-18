"""python3 native/xz/check.py HOST_DECODER PACKED_XZ ORIGINAL_SO"""
import hashlib
from pathlib import Path
import subprocess
import sys
import time

decoder, packed, original = map(Path,sys.argv[1:])
size = original.stat().st_size
data = packed.read_bytes()
with original.open('rb') as source:
    expected = hashlib.file_digest(source, 'sha256').digest()
with packed.open('rb') as source:
    start = time.monotonic()
    with subprocess.Popen([decoder,str(size)], stdin=source, stdout=subprocess.PIPE) as p:
        actual = hashlib.file_digest(p.stdout, 'sha256').digest()
        if p.wait() or actual != expected:
            raise SystemExit('Decoder output mismatch')
    print(f'PASS {size} bytes SHA-256 {actual.hex()} in {time.monotonic()-start:.2f}s',flush=True)

def reject(case, content, n=size):
    p = subprocess.run([decoder,str(n)],input=content,stdout=subprocess.DEVNULL,timeout=60)
    if p.returncode != 1:
        raise SystemExit(f'{case} returned {p.returncode}')
    print('PASS rejected',case,flush=True)

reject('truncated header',data[:7])
reject('truncated stream',data[:-1])
reject('corrupt block',data[:4096]+bytes([data[4096]^8])+data[4097:])
reject('appended bytes',data+b'!')
reject('too much output',data,size-1)
reject('too little output',data,size+1)
