# SPDX-License-Identifier: GPL-3.0-or-later
"""Run after offline32.py to verify 32 PDFium edits with independent PDF readback."""
from native_runs import compile_probe, c, pdf, fitz
from pathlib import Path
import tempfile, sys
with tempfile.TemporaryDirectory() as path:
    lib=compile_probe(Path(path))
    lib.changeFirst.argtypes=[c.c_void_p,c.c_char_p]
    for i in range(1,33):
        original=Path(sys.argv[1])/f'sample-{i:02}.pdf'
        doc=pdf.PdfDocument(original.read_bytes())
        replacement=f'Paid {i:04}'
        assert lib.changeFirst(doc.raw,(replacement+'\0').encode('utf-16le')), i
        edited=Path(path)/original.name
        doc.save(edited)
        doc.close()
        with fitz.open(original) as before,fitz.open(edited) as after:
            assert len(before)==len(after) and before[0].rotation==after[0].rotation
            def heading(p):
                return p.get_text('dict')['blocks'][0]['lines'][0]['spans'][0]
            a,b=heading(before[0]),heading(after[0])
            assert b['text']==replacement,(i,b['text'])
            assert all(a[k]==b[k] for k in ['font','flags','color'])
            assert all(abs(x-y)<.1 for x,y in zip(a['origin'],b['origin']))
            assert f'Total {100+i}.25' in after[0].get_text()
            assert len(before[0].get_images())==len(after[0].get_images())
    print('PASS 32 PDFium edits, independent reopen, text, font, position, color, rotation, totals, image count')
