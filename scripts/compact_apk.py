"""Recompress existing DEFLATE entries. Run zipalign and apksigner on output."""
import ctypes as c
import hashlib
import os
from pathlib import Path
import struct
import sys
import zipfile
import zlib

source, output, cache = map(Path, sys.argv[1:])
cache.mkdir(exist_ok=True, parents=True)
lib = c.CDLL(os.environ.get('LIBDEFLATE', 'libdeflate.so.0'))
lib.libdeflate_alloc_compressor.restype = c.c_void_p
ctx = lib.libdeflate_alloc_compressor(12)
if not ctx:
    raise MemoryError()
compress = lib.libdeflate_deflate_compress
compress.argtypes = [c.c_void_p,c.c_char_p,c.c_size_t,c.c_void_p,c.c_size_t]
compress.restype = c.c_size_t

def compact(raw):
    data = zlib.decompress(raw, -15)
    path = cache / (hashlib.sha256(data).hexdigest()+'.raw')
    if path.exists():
        candidate = path.read_bytes()
    else:
        buf = c.create_string_buffer(len(raw))
        size = compress(ctx,data,len(data),buf,len(raw))
        candidate = buf[:size] if size else raw
        if zlib.decompress(candidate,-15) != data:
            raise ValueError('Compression failed')
        temporary = path.with_suffix(f".{os.getpid()}.tmp")
        temporary.write_bytes(candidate)
        temporary.replace(path)
    if zlib.decompress(candidate,-15) != data:
        raise ValueError('Invalid cache entry')
    return candidate if len(candidate)<len(raw) else raw

# Gradle APKs use classic ZIP records. Rebuild the directory to drop old
# signing blocks and local padding while retaining the original ZIP methods.
with zipfile.ZipFile(source) as archive, source.open('rb') as src, source.open('rb') as central, output.open('xb') as dst:
    central.seek(archive.start_dir)
    records = []
    for entry in archive.infolist():
        src.seek(entry.header_offset)
        h = bytearray(src.read(30))
        d = bytearray(central.read(46))
        if h[:4]!=b'PK\x03\x04' or d[:4]!=b'PK\x01\x02' or entry.flag_bits & 9:
            raise ValueError('Unsupported APK record')
        n, extra = struct.unpack_from('<HH',h,26)
        h.extend(src.read(n))
        src.seek(extra,1)
        d.extend(central.read(sum(struct.unpack_from('<HHH',d,28))))
        raw = src.read(entry.compress_size)
        if entry.compress_type == zipfile.ZIP_DEFLATED and entry.file_size>=4096:
            raw = compact(raw)
        struct.pack_into('<H',h,28,0)
        struct.pack_into('<I',h,18,len(raw))
        struct.pack_into('<I',d,20,len(raw))
        struct.pack_into('<I',d,42,dst.tell())
        records.append(d)
        dst.write(h)
        dst.write(raw)
    offset = dst.tell()
    dst.write(b''.join(records))
    dst.write(struct.pack('<4s4H2IH',b'PK\x05\x06',0,0,len(records),len(records),dst.tell()-offset,offset,0))

def digest(path):
    with zipfile.ZipFile(path) as z:
        return [(i.filename,i.compress_type,hashlib.file_digest(z.open(i),'sha256').digest()) for i in z.infolist()]
if digest(source)!=digest(output):
    raise ValueError('APK content changed')
print('All uncompressed entries verified',source.stat().st_size,output.stat().st_size)
