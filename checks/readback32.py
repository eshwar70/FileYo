# SPDX-License-Identifier: GPL-3.0-or-later
"""Read back 3.2 conversion tests with independent document libraries."""
import json,sys
from pathlib import Path
from docx import Document
from pptx import Presentation
from openpyxl import load_workbook
import pymupdf as pdf
p=Path(sys.argv[1]) if len(sys.argv)>1 else Path('build/preview')
for name in ('outline32','markdown32'):
    deck=Presentation(p/(name+'.pptx'))
    assert len(deck.slides)==2
    body=' '.join(s.text for slide in deck.slides for s in slide.shapes if s.has_text_frame)
    assert 'March' in body and 'Revenue & tax' in body
    print('PASS',name,'two editable slides')
assert 'March' in ''.join(r.text for r in Document(p/'back32.docx').paragraphs)
sheet=load_workbook(p/'records32.xlsx').active
assert sheet['A2'].value=='0012' and sheet['A3'].value=='0001'
assert any('0012' in c.text for t in Document(p/'records32.docx').tables for r in t.rows for c in r.cells)
print('PASS DOCX, XLSX and Word table')
for i in range(1,33):
    base=p/'library32'/f'sample-{i:02}'
    assert "Revision A" in " ".join(s.text for slide in Presentation(base.with_suffix(".pptx")).slides for s in slide.shapes if s.has_text_frame)
    assert f'Report {i} ' in ''.join(r.text for r in Document(base.with_suffix('.docx')).paragraphs)
print('PASS 64 converted Office documents')
for name,label,num in [('text32','Text conversion',1),('md32','Budget line',120)]:
    with pdf.open(p/(name+'.pdf')) as d:
        text=''.join(page.get_text() for page in d)
        assert text.count(label)==num
        assert not d.is_repaired
        print('PASS',name,len(d),'pages',num,'expected lines')
