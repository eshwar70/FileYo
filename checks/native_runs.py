# SPDX-License-Identifier: GPL-3.0-or-later
"""Linux regression for native text helpers + inset scan edits against host PDFium.

Run with a C++17 host compiler, PIL, PyMuPDF and pypdfium2 (tested 5.15.2)
after scripts/engines.py. The generated translation unit includes the production
helper bodies and omits Android JNI. It does not test an Android device.
"""
import os
import pymupdf as fitz, pypdfium2 as pdf, io
from PIL import Image, ImageDraw, ImageChops
import ctypes as c
from pathlib import Path
import subprocess
import tempfile
import pypdfium2_raw

root = Path(__file__).resolve().parents[1]
cpp = root/'engine-pdf/src/main/cpp'
fonts = root/'third_party/lok/assets/unpack/user/fonts'
pdfium = Path(pypdfium2_raw.__file__).parent/'libpdfium.so'


def compile_probe(folder):
    jni = (cpp/'pdf_jni.cpp').read_text()
    edit = (cpp/'pdf_text_edit.inc').read_text()
    region = (cpp/'scan_region.inc').read_text()
    code = """
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>
#include "fpdf_edit.h"
#include "fpdf_text.h"
"""
    code += jni[jni.index('struct Affine {'):jni.index('\n}',jni.index('void RectToDisplay('))+2]
    code += '\n' + jni[jni.index('template <typename Getter>\nstd::u16string ReadWide'):jni.index('std::u16string JavaToWide')]
    code += jni[jni.index('FPDF_WIDESTRING Wide('):].splitlines()[0]+'\n'
    code += edit.split('extern "C" JNIEXPORT')[0]
    code += edit[edit.index('// Width-fitting'):edit.index('// Only the cleaned')]
    code += 'struct Document { FPDF_DOCUMENT doc; FPDF_TEXTPAGE textPage=nullptr; FPDF_PAGE textOwner=nullptr; };\n'
    code += region.split('extern "C" JNIEXPORT')[0]
    code += r"""
extern "C" int probe(FPDF_DOCUMENT d,int i,const char16_t* value) {
    auto page=FPDF_LoadPage(d,0);
    auto text=FPDFText_LoadPage(page);
    NativeRun r;
    int result=ReadRun(page,text,i,r) ? r.end: -1;
    if(value) result=SubsetSupports(d,0,page,text,FPDFTextObj_GetFont(FPDFPage_GetObject(page,i)),value);
    FPDFText_ClosePage(text);
    FPDF_ClosePage(page);
    return result;
}
extern "C" int changeFirst(FPDF_DOCUMENT doc,const char16_t* val) {
    auto page=FPDF_LoadPage(doc,0);
    auto text=FPDFText_LoadPage(page);
    NativeRun run;
    auto first=FPDFPage_GetObject(page,0);
    bool ok=ReadRun(page,text,0,run) &&
        SubsetSupports(doc,0,page,text,FPDFTextObj_GetFont(first),val);
    FPDFText_ClosePage(text);
    if(ok) ok=FPDFText_SetText(first,Wide(val)) && FitRun(first,run) &&
        RemoveRange(page,1,run.end);
    if(ok){
        auto updated=FPDFText_LoadPage(page);
        ok=updated && MatchesEdit(first,updated,val) && !MatchesEdit(first,updated,u"other");
        if(updated)FPDFText_ClosePage(updated);
    }
    if(ok)ok=FPDFPage_GenerateContent(page);
    FPDF_ClosePage(page);
    return ok;
}
extern "C" int patch(FPDF_DOCUMENT doc) {
    Document d{doc};
    auto page=FPDF_LoadPage(doc,0);
    auto b=FPDFBitmap_Create(60,20,0);
    FPDFBitmap_FillRect(b,0,0,60,20,0xffffffff);
    float box[]={95,90,148,106,0,90,85,150,110};
    int ok=EditScanRegion(&d,page,b,box,0,u"New");
    FPDFBitmap_Destroy(b);
    FPDF_ClosePage(page);
    return ok;
}
"""
    source=folder/'probe.cpp'
    source.write_text(code)
    binary=folder/'probe.so'
    subprocess.run([os.getenv('CXX','c++'),'-std=c++17','-shared','-fPIC','-O2',
                    '-I'+str(cpp),'-I'+str(root/'third_party/pdf-prebuilt/include'),source,
                    pdfium,'-Wl,-rpath,'+str(pdfium.parent),'-o',binary],check=True)
    return c.CDLL(str(binary))


def check(lib):
    lib.probe.argtypes=[c.c_void_p,c.c_int,c.c_char_p]
    lib.changeFirst.argtypes=[c.c_void_p,c.c_char_p]
    lib.patch.argtypes=[c.c_void_p]
    p=fitz.open()
    page=p.new_page(width=300,height=300)
    im=Image.new("RGB",(480,480),'white')
    d=ImageDraw.Draw(im)
    d.rectangle((120,110,239,159),fill='red')
    d.rectangle((260,110,359,159),fill='green')
    buf=io.BytesIO()
    im.save(buf,format="PNG")
    page.insert_image((30,30,270,270),stream=buf.getvalue())
    p.save("inset29.pdf")
    doc=pdf.PdfDocument('inset29.pdf')
    assert lib.patch(doc.raw)
    doc.save('inset29out.pdf')
    out=fitz.open("inset29out.pdf")
    assert out[0].get_text().strip()=='New',out[0].get_text()
    raw=out.extract_image(out[0].get_images()[0][0])
    result=Image.open(io.BytesIO(raw['image'])).convert('RGB')
    assert ImageChops.difference(im,result).getbbox()==(120,110,240,160)
    print("PASS Inset 480x480 scanned image, cleaned exactly 120x50 at offset (120,110), saved and reopened, selectable New, every outside pixel unchanged.")
    p=fitz.open()
    page=p.new_page()
    x=50
    for chunk in ['Frag','mented','Unit']:
     page.insert_text((x,120),chunk,fontname='helv',fontsize=14)
     x+=fitz.get_text_length(chunk,fontsize=14)
     if chunk=='mented':x+=5
    p.save("frags29.pdf")
    doc=pdf.PdfDocument('frags29.pdf')
    assert lib.probe(doc.raw,0,None)==2
    assert lib.changeFirst(doc.raw,"Revised\0".encode("utf-16le"))
    doc.save('edited-fragments.pdf')
    checkdoc=fitz.open('edited-fragments.pdf')
    content=checkdoc[0].get_text()
    assert 'Revised' in content and 'Unit' in content and 'mented' not in content,content
    print('PASS grouped Frag + mented, replaced and reopened with Unit kept separate')
    p=fitz.open()
    for s in ['AB','CD','AX','GH']:
     page=p.new_page()
     page.insert_text((80,90),s,fontname='test',fontfile=str(fonts/"LiberationSans-Regular.ttf"))
    p.subset_fonts()
    p.save('subset29.pdf')
    print(p[0].get_fonts())
    doc=pdf.PdfDocument('subset29.pdf')
    for s,expected in [('AB',1),('CD',1),('EF',0),('GH',1)]:
     got=lib.probe(doc.raw,0,(s+'\0').encode('utf-16le'))
     assert got==expected,(s,got)
     print('PASS',s,got)
    assert lib.changeFirst(doc.raw,"GH\0".encode("utf-16le"))
    doc.save('subset-out.pdf')
    out=fitz.open('subset-out.pdf')
    assert [page.get_text().strip() for page in out]==['GH','CD','AX','GH']
    assert out[0].get_fonts()[0][3]==out[3].get_fonts()[0][3]
    print('PASS replaced using original shared subset from a nonadjacent page')
    for angle in [0,90,180,270]:
        p=fitz.open()
        page=p.new_page()
        page.insert_text((300,300),'Old',fontname='hebo',fontsize=16,rotate=angle)
        p.save("rot%d.pdf"%angle)
        old=page.get_text("words")[0]
        doc=pdf.PdfDocument("rot%d.pdf"%angle)
        assert lib.changeFirst(doc.raw,"Revised\0".encode("utf-16le"))
        doc.save("rot%d-out.pdf"%angle)
        out=fitz.open("rot%d-out.pdf"%angle)
        new=out[0].get_text("words")[0]
        assert new[4]=='Revised',new
        axis=1 if angle in (90,270) else 0
        assert new[axis+2]-new[axis]<=old[axis+2]-old[axis]+2,(angle,old,new)
        print('PASS bounded replacement at',angle,'degrees')


if __name__=='__main__':
    with tempfile.TemporaryDirectory() as path:
        lib=compile_probe(Path(path))
        cwd=Path.cwd()
        try:
            os.chdir(path)
            check(lib)
        finally:
            os.chdir(cwd)
