"""Exercise blank and starter assets with independent Python readers. These tests do not run Android."""
from pathlib import Path
from tempfile import TemporaryDirectory
import docx, openpyxl, pptx, pymupdf as pdf
from zipfile import ZipFile
from xml.etree import ElementTree
base=Path(__file__).resolve().parents[1]/'app/src/main/assets/templates'
with TemporaryDirectory() as tmp:
    out=Path(tmp)
    for name in ['blank.docx','blank.xlsx','blank.pptx','blank.pdf','meeting.docx','budget.xlsx','project.pptx','planner.pdf']:
        src,dst=base/name,out/name
        if src.suffix!='.pdf':
            with ZipFile(src) as z:
                assert not z.testzip()
                for part in z.namelist():
                    if part.endswith('.xml'): ElementTree.fromstring(z.read(part))
        if src.suffix=='.docx':
            f=docx.Document(src)
            f.add_paragraph('Round trip')
            f.save(dst)
            assert docx.Document(dst).paragraphs[-1].text=='Round trip'
        elif src.suffix=='.xlsx':
            f=openpyxl.load_workbook(src)
            f.active['B5']=22
            f.active['C5']=10
            f.save(dst)
            s=openpyxl.load_workbook(dst).active
            assert s['C5'].value==10 and s['B5'].value==22
            if name=='budget.xlsx':
                assert s['D5'].value=='=B5-C5' and s['D14'].value=='=SUM(D5:D13)'
        elif src.suffix=='.pptx':
            f=pptx.Presentation(src)
            if name=='project.pptx': assert len(f.slides)==4
            slide=f.slides.add_slide(f.slide_layouts[0])
            box=slide.shapes.add_textbox(0,0,900000,250000)
            box.text='Round trip'
            f.save(dst)
            assert pptx.Presentation(dst).slides[-1].shapes[-1].text=='Round trip'
        else:
            with pdf.open(src) as f:
                p=f[0]
                if name=='planner.pdf':
                    fields=list(p.widgets())
                    assert len(fields)==24
                    fields[0].field_value='Monday'
                    fields[0].update()
                p.insert_text((40,820),'Round trip')
                f.new_page()
                f.save(dst)
            with pdf.open(dst) as f:
                p=f[0]
                assert len(f)==2 and 'Round trip' in p.get_text()
                if name=='planner.pdf': assert list(p.widgets())[0].field_value=='Monday'
        print('PASS',name)
