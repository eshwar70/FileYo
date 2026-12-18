"""Audit the actual APK, not just the source manifest. Set ANDROID_HOME to the build SDK."""
import hashlib, os, re, subprocess, sys, zipfile
from pathlib import Path
from release_parity import CAMERA_LIBS
apk=Path(sys.argv[1]).resolve()
sdk=Path(os.environ['ANDROID_HOME'])/'build-tools/35.0.0'
root=Path(__file__).resolve().parents[1]
def command(*args): return subprocess.check_output([str(sdk / args[0]),*args[1:]],text=True)
print(command("apksigner","verify","--verbose","--print-certs",apk))
command("zipalign","-c","-P","16","4",apk)
print("PASS signature & alignment")
features=command("aapt","dump","badging",apk)
for item in ["package: name='app.folio.scan'", "sdkVersion:'31'", "targetSdkVersion:'36'", "application-label:'FileYo'", "launchable-activity: name='dev.offlineoffice.app.MainActivity'"]:
    assert item in features,item
assert 'application-debuggable' not in features
permissions=set(re.findall(r"uses-permission[^:]*: name='(android\.permission\.[^']+)'",command("aapt","dump","permissions",apk)))
assert not permissions, permissions
assert 'android.hardware.camera' not in features
print("PASS launch target, no Android platform permissions or camera feature, non-debuggable release")
manifest=command("aapt","dump","xmltree",apk,'AndroidManifest.xml')
for forbidden in ('android.permission.CAMERA','android.hardware.camera','androidx.camera.', '.scan.ScanActivity'):
    assert forbidden not in manifest, forbidden
for action in ['VIEW','EDIT','SEND','SEND_MULTIPLE']:
    assert 'android.intent.action.'+action in manifest
for mime in ['application/msword','application/vnd.ms-excel','application/vnd.ms-powerpoint','application/pdf']+[
    'application/vnd.openxmlformats-officedocument.'+s for s in ['wordprocessingml.document','spreadsheetml.sheet','presentationml.presentation']]:
    assert mime in manifest
print('PASS seven main MIME types, view, edit and share actions')
def digest(f):
    with f: return hashlib.file_digest(f,'sha256').hexdigest()
with zipfile.ZipFile(apk) as z:
    assert z.testzip()==None
    listed=set(z.namelist())
    abis=set(n.split('/')[1] for n in listed if n.startswith('lib/'))
    assert abis==({'arm64-v8a'} if 'arm64-v8a' in apk.name else {'arm64-v8a','x86_64'})
    assert not {Path(n).name for n in listed} & CAMERA_LIBS
    assert any(n.startswith('assets/mlkit-google-ocr-models/') for n in listed)
    for abi in abis:
        for lib in ('libmlkit_google_ocr_pipeline.so','liboopdf.so','libpdfium.so','liblo-native-code.so'):
            assert f'lib/{abi}/{lib}' in listed, lib
        for engine in ['lok','pdf-prebuilt']:
            folder=root/'third_party'/engine/'jniLibs'/abi
            assert folder.is_dir()
            for lib in folder.glob('*.so'):
                name='lib/'+abi+'/'+lib.name
                assert digest(lib.open('rb'))==digest(z.open(name)),name
        print('PASS native binaries match staged engines and rebuilt PDF bridge for',abi)
    for top in [root/'third_party/lok/assets',root/'app/src/main/assets']:
        assert top.is_dir()
        files=0
        for path in top.rglob('*'):
            if not path.is_file():continue
            name='assets/'+path.relative_to(top).as_posix()
            assert name in listed,name
            assert digest(z.open(name))==digest(path.open('rb')),name
            files+=1
        print('PASS all', files, 'assets match',top.relative_to(root))
print('SHA-256',digest(apk.open('rb')))
