"""Measure package components and test file lifetime on the host. No Android runtime."""
import hashlib,lzma,mmap,sys,tempfile,zipfile
from pathlib import Path
with zipfile.ZipFile(sys.argv[1]) as apk,tempfile.TemporaryDirectory() as tmp:
    for prefix in ['lib/', 'classes','assets/unpack/', 'assets/office-engine.xz']:
        entries=[f for f in apk.infolist() if f.filename.startswith(prefix)]
        print(prefix,'archive payload',sum(f.compress_size for f in entries),'unpacked',sum(f.file_size for f in entries))
    disk=Path(tmp)/'engine'
    with apk.open('assets/office-engine.xz') as source,lzma.LZMAFile(source) as data,disk.open('wb') as out:
        while block:=data.read(1<<20):out.write(block)
    with disk.open('rb') as f:
        assert disk.stat().st_size==161887232
        with mmap.mmap(f.fileno(),0,access=mmap.ACCESS_READ) as mapped:
            disk.unlink()
            assert not disk.exists()
            assert hashlib.sha256(mapped).hexdigest()=='4037e95857e1633bc0f2cefe7c15b89c777d49e63b6959f8c857613aec4f2cc4'
    assert not list(Path(tmp).iterdir())
    print('PASS mapped engine remains readable after unlink, no persistent engine copy in host test')
