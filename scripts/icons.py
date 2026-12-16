"""Package only the AndroidX Material icon classes whose names are used in our Kotlin sources."""
import io, hashlib, re, sys, urllib.request, zipfile
from pathlib import Path

root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java'
dest=root/'app/libs/folio-icons.jar'
dest.parent.mkdir(exist_ok=True,parents=True)
url='https://dl.google.com/dl/android/maven2/androidx/compose/material/material-icons-extended-android/1.7.8/material-icons-extended-android-1.7.8.aar'
aar=Path(sys.argv[1]).read_bytes() if len(sys.argv)>1 else urllib.request.urlopen(url).read()
assert hashlib.sha256(aar).hexdigest()=='64e86269f1106848981dd76f0046f81b46f3bd92efb22645de8fd044c0402b61'
used=set(re.findall(r'Icons\.(?:AutoMirrored\.)?(?:Outlined|Default|Filled|Rounded|Sharp|TwoTone)\.(\w+)', '\n'.join(p.read_text() for p in src.rglob('*.kt'))))
with zipfile.ZipFile(io.BytesIO(aar)) as a, zipfile.ZipFile(io.BytesIO(a.read('classes.jar'))) as jar, zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED) as out:
    for name in jar.namelist():
        match=re.fullmatch(r'androidx/compose/material/icons/(?:automirrored/)?(?:filled|outlined|rounded|sharp|twotone)/(\w+)Kt(?:\$.*)?\.class',name)
        if (match and match[1] in used) or name.startswith('META-INF/') and not name.endswith('.kotlin_module'):
            out.writestr(name,jar.read(name))
print('Packaged',dest.stat().st_size,'bytes of AndroidX icons')
