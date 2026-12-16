"""Build the isolated instrumentation APK using the same local signing key as the target. No device operations."""
from pathlib import Path
import os, shutil, subprocess, zipfile
root=Path(__file__).resolve().parents[2]
os.chdir(root)
os.environ['PATH']=str(Path(os.environ['JAVA_HOME'])/'bin')+os.pathsep+os.environ['PATH']
sdk=Path(os.environ['ANDROID_HOME'])
tools=sdk/'build-tools/35.0.0'
android=sdk/'platforms/android-36/android.jar'
cache=Path(os.getenv('GRADLE_USER_HOME',Path.home()/'.gradle'))/'caches/modules-2/files-2.1'
def dep(name):
    return next(cache.glob(name))
def tool(name):
    ext=('.bat' if name in ('apksigner','d8') else '.exe') if os.name=='nt' else ''
    return tools/(name+ext)
def run(*args):
    subprocess.run([str(k) for k in args],check=True)
out=root/'build/office-checks'
out.mkdir(exist_ok=True,parents=True)
classes=out/'classes'
classes.mkdir(exist_ok=True)
cp=[android,'app/build/tmp/kotlin-classes/release','engine-office/build/tmp/kotlin-classes/release','engine-pdf/build/tmp/kotlin-classes/release',
    dep('org.jetbrains.kotlin/kotlin-stdlib/2.2.0/*/kotlin-stdlib-2.2.0.jar'),
    dep('org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.10.2/*/kotlinx-coroutines-core-jvm-1.10.2.jar')]
run('javac','--release','17','-cp',os.pathsep.join(map(str,cp)),'-d',classes,'checks/office/RoundTrip.java')
run(tool('d8'),'--min-api','31','--lib',android,'--output',out,*sorted(classes.rglob('*.class')))
unsigned=out/'unsigned.apk'
run(tool('aapt2'),'link','-I',android,'--manifest','checks/office/AndroidManifest.xml','-o',unsigned)
with zipfile.ZipFile(unsigned,'a',zipfile.ZIP_DEFLATED) as z:
    z.write(out/'classes.dex','classes.dex')
aligned=out/'aligned.apk'
run(tool('zipalign'),'-f','4',unsigned,aligned)
dest=out/'test.apk'
key=Path(os.environ['FOLIO_KEYSTORE']).resolve()
assert key.is_file()
run(tool('apksigner'),'sign','--ks',key,'--ks-key-alias',os.environ['FOLIO_ALIAS'],'--ks-pass','env:FOLIO_STORE_PASS',
    '--key-pass','env:FOLIO_KEY_PASS','--out',dest,aligned)
run(tool('apksigner'),'verify','--print-certs',dest)
print(dest)
