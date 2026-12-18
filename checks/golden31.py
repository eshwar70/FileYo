"""Synthetic reference collection. Run with an empty output directory, then optionally --verify DIRECTORY containing copies saved by the device."""
from pathlib import Path
import argparse,io,hashlib,json
from PIL import Image, ImageDraw
import docx, openpyxl, pptx, pymupdf as pdf
from openpyxl.drawing.image import Image as ExcelImage
from openpyxl.workbook.properties import CalcProperties
from zipfile import ZipFile,ZIP_DEFLATED

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('dir',type=Path)
p.add_argument('--verify',type=Path)
p.add_argument('--edited',action='store_true')
args=p.parse_args()
out=args.dir
def fill():
    out.mkdir(parents=True,exist_ok=False)
    stamp=Image.new('RGB',(96,48),'white')
    ink=ImageDraw.Draw(stamp)
    for i in range(6):
        ink.rectangle((i*16,0,i*16+15,47),fill=['red','green','blue','yellow','white','black'][i])
    stamp.save(out/'bars.png')
    d=docx.Document()
    d.sections[0].header.paragraphs[0].text='Offline QA'
    d.add_heading('Quarterly review',0)
    d.add_paragraph().add_run('Retain bold').bold=True
    d.add_picture(str(out/'bars.png'))
    t=d.add_table(2,2)
    for i,v in enumerate(['Invoice','Tax','0007','18%']):t.cell(i//2,i%2).text=v
    d.add_page_break()
    d.add_paragraph('Revision A')
    d.save(out/'report.docx')
    b=openpyxl.Workbook()
    s=b.active
    s.title='Totals'
    s.append(['Reference','Units','Rate','Product'])
    s.append(['0007',3,14,'=B2*C2'])
    s.add_image(ExcelImage(out/'bars.png'),'B5')
    b.create_sheet('Notes')['A1']='Retain this sheet'
    b['Notes'].sheet_state='hidden'
    b.calculation=CalcProperties(fullCalcOnLoad=True)
    buf=io.BytesIO()
    b.save(buf)
    with ZipFile(buf) as z,ZipFile(out/'ledger.xlsx','w',ZIP_DEFLATED) as target:
        for n in z.namelist():
            data=z.read(n)
            if n=='xl/worksheets/sheet1.xml':
                data=data.replace(b'</f><v></v>',b'</f><v>42</v>')
            target.writestr(n,data)
    slides=pptx.Presentation()
    for i,name in enumerate(['Summary','Details','Close']):
        slide=slides.slides.add_slide(slides.slide_layouts[5])
        slide.shapes.title.text=name
        slide.shapes.add_picture(str(out/'bars.png'),500000,1900000)
        slide.notes_slide.notes_text_frame.text=f'Private note {i+1}'
    slides.save(out/'briefing.pptx')
    with pdf.open() as f:
        a=f.new_page(width=595,height=842)
        a.insert_text((45,85),'Receipt 0007',fontsize=22,fontname='hebo')
        a.insert_image(pdf.Rect(45,125,141,173),filename=str(out/'bars.png'))
        a.insert_text((45,200),'Total 42.00')
        a.draw_line((30,205),(255,205))
        a.get_pixmap().save(out/'receipt-reference.png')
        f.save(out/'receipt.pdf')
def state(path):
    word=docx.Document(path/'report.docx')
    book=openpyxl.load_workbook(path/'ledger.xlsx')
    ppt=pptx.Presentation(path/'briefing.pptx')
    with pdf.open(path/'receipt.pdf') as f:
        a=f[0]
        ref=a.get_pixmap(clip=pdf.Rect(0,0,595,180))
        return dict(header=word.sections[0].header.paragraphs[0].text,
            bold=any(r.bold and 'Retain bold' in r.text for p in word.paragraphs for r in p.runs),
            table=word.tables[0].cell(1,0).text,word_images=len(word.inline_shapes),
            formula=book.active['D2'].value,cached=openpyxl.load_workbook(path/'ledger.xlsx',data_only=True).active['D2'].value,
            number=book.active['A2'].value,hidden=book['Notes'].sheet_state,excel_images=len(book.active._images),
            slides=[s.shapes.title.text for s in ppt.slides],notes=[s.notes_slide.notes_text_frame.text for s in ppt.slides],
            pictures=[sum(sh.shape_type==13 for sh in s.shapes) for s in ppt.slides],
            pdf_heading=hashlib.sha256(ref.samples).hexdigest(),pages=len(f))
if not args.verify:
    fill()
    reference=state(out)
    assert reference['cached']==42 and reference['pictures']==[1,1,1] and reference['bold'] and reference['excel_images']==1
    (out/'reference.json').write_text(json.dumps(reference,indent=2))
    (out/'Readme.txt').write_text('Copy only these synthetic documents to a dedicated test folder. Edit Revision A to Revision B, B2 to 4, add the word Revised to slide 2, and change Total 42.00 to Total 56.00. Preserve original names when pulling the four saved copies into a different directory. Run checks/golden31.py ORIGINAL --verify COPIES --edited. A PDF pixel difference calls for visual inspection.')
    print('PASS four synthetic reference files generated and reopened')
else:
    reference=json.loads((out/'reference.json').read_text())
    actual=state(args.verify)
    if openpyxl.load_workbook(args.verify/'ledger.xlsx').active['B2'].value==4:reference['cached']=56
    changes={k:(reference[k],v) for k,v in actual.items() if reference[k]!=v}
    print('Unexpected differences',changes)
    assert not changes
    if args.edited:
        copies=args.verify
        assert any('Revision B' in p.text for p in docx.Document(copies/'report.docx').paragraphs)
        assert openpyxl.load_workbook(copies/'ledger.xlsx').active['B2'].value==4
        assert any('Revised' in getattr(sh,'text','') for sh in pptx.Presentation(copies/'briefing.pptx').slides[1].shapes)
        with pdf.open(copies/'receipt.pdf') as f:assert '56.00' in f[0].get_text()
        print("PASS all four edits reopened")
