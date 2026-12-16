"""Run from the project after assembling release. Requires JDK 17, Python and PyMuPDF."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os, subprocess, sys
import pymupdf as pdf

root = Path(__file__).resolve().parents[1]
cache = Path(os.getenv("GRADLE_USER_HOME",Path.home()/".gradle"))/"caches/modules-2/files-2.1"
stdlib = next(cache.glob("org.jetbrains.kotlin/kotlin-stdlib/2.2.0/*/kotlin-stdlib-2.2.0.jar"))
classes = Path(sys.argv[1]).resolve() if len(sys.argv)>1 else root/"app/build/tmp/kotlin-classes/release"
java = Path(os.environ["JAVA_HOME"])/"bin"

def check(path,count):
    data = path.read_bytes()
    xref = int(data.split(b"startxref\n")[-1].splitlines()[0])
    assert data[xref:].startswith(b"xref\n")
    with pdf.open(path) as doc:
        assert not doc.is_repaired and len(doc)==count
        for obj in range(1,doc.xref_length()):
            offset = int(data[xref:].splitlines()[2+obj][:10])
            assert data.startswith(f"{obj} 0 obj".encode(),offset)
        for i,page in enumerate(doc):
            index = i%4
            w,h = (800,1100) if index%2==0 else (1100,800)
            assert abs(page.rect.width/page.rect.height - w/h)<.0001
            image, = page.get_images()
            assert image[2:4]==(w,h)
            assert doc.xref_stream_raw(image[0])==(path.parent/f"{index}.jpg").read_bytes()
            words = [w[4] for w in page.get_text("words")]
            assert words==[["Original","Adjacent","Below"],["Café","A(B)\\C"],[],["Last"]][index],(i,words)
            assert all(t["type"]==3 for t in page.get_texttrace())
            if i<4:
                pix = page.get_pixmap()
                assert pix.pixel(20,20)[2]>240 and pix.pixel(20,20)[0]<15
                assert pix.pixel(pix.width-20,pix.height-20)[0]>240
                assert pix.pixel(pix.width-20,pix.height-20)[2]<15
                if words:
                    assert page.search_for(words[0])
        print("PASS",count,"pages, xref, original JPEGs, orientation, order, invisible searchable text")

with TemporaryDirectory() as directory:
    cp = os.pathsep.join(map(str,[classes,stdlib,directory]))
    subprocess.run([java/"javac","-encoding","UTF-8","-classpath",cp,"-d",directory,root/"checks/ScanFixture.java"],check=True)
    subprocess.run([java/"java","-Xmx64m","-Djava.awt.headless=true","-cp",cp,"ScanFixture"],cwd=directory,check=True)
    check(Path(directory)/"scan.pdf",4)
    check(Path(directory)/"long.pdf",100)
