#!/usr/bin/env python3
"""Stage only the matching engine libraries and runtime data. Never import classes, app code or resources."""
from hashlib import sha256
from pathlib import Path
import shutil, sys, zipfile, urllib.request

root = Path(__file__).resolve().parents[1]
cache = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "third_party/cache"
cache.mkdir(parents=True, exist_ok=True)
for abi, expected in [
    ("arm64-v8a", "a33d100b5d6b098c8cb8a67c9ce9fe7cd35936a2d573fc20a3ea01cbe13657e3"),
    ("x86_64", "2eacc79536a5a62dc22128e781965c15322b19cc6455945b58af710d498555da")
]:
    apk = cache / (abi + ".apk")
    if not apk.exists():
        urllib.request.urlretrieve("https://github.com/jainiakhil/Libreon/releases/download/v1.1.1/Libreon-1.1.1-" + abi + ".apk", apk)
    if sha256(apk.read_bytes()).hexdigest() != expected:
        sys.exit(f"Release digest mismatch for {apk}")
    with zipfile.ZipFile(apk) as archive:
        for info in archive.infolist():
            name = info.filename
            if info.is_dir() or ".." in Path(name).parts: continue
            if name.startswith(f"lib/{abi}/") and name.endswith(".so") and not name.endswith(("libandroidx.graphics.path.so", "liboopdf.so")):
                engine = "pdf-prebuilt" if Path(name).name in ("libpdfium.so", "liboopdf.so") else "lok"
                target = root / "third_party" / engine / "jniLibs" / abi / Path(name).name
            elif abi == "arm64-v8a" and name.startswith("assets/") and not name.startswith(("assets/templates/blank.", "assets/dexopt/")):
                target = root / "third_party/lok" / name
            else: continue
            target.parent.mkdir(exist_ok=True, parents=True)
            with archive.open(info) as src, target.open("wb") as dst:
                shutil.copyfileobj(src, dst)
    print(f"Staged {abi}")

# Public PDFium headers matching the engine. Build the patched JNI library with scripts/bridge.sh.
import tarfile
headers = cache / "pdfium.tgz"
if not headers.is_file():
    urllib.request.urlretrieve("https://github.com/bblanchon/pdfium-binaries/releases/download/chromium/8100/pdfium-android-x64.tgz", headers)
if sha256(headers.read_bytes()).hexdigest() != "b5cd96bc81c3414a84ce1f3eb928d6fe6981b13fe555f21bfa931bc478f51876":
    sys.exit("Header digest mismatch")
with tarfile.open(headers) as arc:
    for entry in arc.getmembers():
        name = Path(entry.name)
        if entry.isfile() and not name.is_absolute() and ".." not in name.parts and name.parts[0] == 'include':
            target=root/'third_party/pdf-prebuilt'/name
            target.parent.mkdir(exist_ok=True,parents=True)
            target.write_bytes(arc.extractfile(entry).read())
