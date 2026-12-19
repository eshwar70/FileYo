# SPDX-License-Identifier: GPL-3.0-or-later
"""Host-only fixture testing. This does not run Android, OCR or FileYo.
Run with a new directory to generate 128 documents, edit and reopen in Python.
Run --verify DIRECTORY to inspect unchanged or --edited copies from another engine.
No network, user content or signing keys are used. See the generated README.
"""
import argparse
from datetime import date
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import docx
from docx.shared import Pt
import openpyxl
from openpyxl.styles import Font
import pptx
import pymupdf as pdf
from PIL import Image, ImageDraw


def check(value, what):
    if not value:
        raise ValueError(what)


def close(value, target, tolerance=1):
    check(abs(value-target) <= tolerance, f"{value} differs from {target}")


def image(i):
    im = Image.new("RGB", (220, 110), "white")
    d = ImageDraw.Draw(im)
    d.rectangle((8, 8, 210, 100), outline="#006b58", width=3)
    d.text((20, 30), f"Sample {i:04d}", fill="black")
    d.text((20, 55), f"Amount {i*15}.00", fill="#204060")
    raw = BytesIO()
    im.save(raw, format="PNG")
    return raw.getvalue()


def word(path, i, mode, target):
    tag = f"Reference {i:04d}"
    left = 52+i
    n = i % 7 + 2
    if mode == "make":
        d = docx.Document()
        s = d.sections[0]
        s.left_margin = Pt(left)
        s.header.paragraphs[0].text = tag
        if i % 2:
            s.page_width, s.page_height = s.page_height, s.page_width
        d.add_heading(tag, 1)
        run = d.add_paragraph().add_run("Café · € · résumé")
        run.bold = True
        run.italic = bool(i % 2)
        run.font.size = Pt(10+i%5)
        t = d.add_table(n, 3)
        for k in range(n):
            for c, value in enumerate((f"{i+k:04d}", "Tax", f"{(k+1)*i}.25")):
                t.cell(k,c).text = value
        d.add_picture(BytesIO(image(i)), width=Pt(90+i))
        if i % 3 == 0:
            d.add_page_break()
        d.add_paragraph("Revision A")
        d.save(path)
        return
    d = docx.Document(path)
    if mode == "edit":
        d.paragraphs[-1].text = "Revision B"
        d.save(target)
        return
    s = d.sections[0]
    close(s.left_margin.pt, left)
    check((s.page_width > s.page_height) == bool(i%2), "paper geometry")
    check(tag in s.header.paragraphs[0].text, "header")
    check(any(r.bold and "Café" in r.text for p in d.paragraphs for r in p.runs), "styled Unicode")
    check(d.tables[0].cell(n-1, 2).text == f"{n*i}.25", "table position")
    close(d.inline_shapes[0].width.pt, 90+i)
    check(d.paragraphs[-1].text == ("Revision B" if mode=="changed" else "Revision A"), "revision")


def sheet(path, i, mode, target):
    n = i*3+2
    if mode == "make":
        d = openpyxl.Workbook()
        s = d.active
        s.title = "Items"
        s.append(["Identifier", "Units", "Price", "Total", "Date"])
        for k in range(2,n+1):
            s.append([f"{k:06d}", i, k, f"=B{k}*C{k}", date(2026, i%12+1, 1)])
        s["D2"].number_format = "#,##0.00"
        s["D1"].font = Font(bold=True)
        s.freeze_panes = "B2"
        s.auto_filter.ref = f"A1:E{n}"
        other = d.create_sheet("Summary")
        other["A1"] = f"=SUM(Items!D2:D{n})"
        other.merge_cells("B2:D2")
        other["B2"] = f"Sample {i}"
        if i%2:
            other.sheet_state = "hidden"
        d.save(path)
        return
    d = openpyxl.load_workbook(path)
    try:
        s = d["Items"]
        if mode == "edit":
            s["B2"] = i+1
            d.save(target)
            return
        check(s["B2"].value == i+(mode=="changed"), "input")
        check(s["A2"].value=="000002" and s["D1"].font.bold, "ID or heading")
        check(s["E2"].value.month == i%12+1, "date")
        check(s.freeze_panes=="B2" and s.auto_filter.ref==f"A1:E{n}", "pane/filter")
        check(all(s[f"D{k}"].value == f"=B{k}*C{k}" for k in range(2,n+1)), "formula references")
        check(d["Summary"]["A1"].value==f"=SUM(Items!D2:D{n})", "linked formula")
        check(("B2:D2" in d["Summary"].merged_cells) and (d["Summary"].sheet_state=="hidden")==bool(i%2), "merge/visibility")
    finally:
        d.close()


def slides(path, i, mode, target):
    x, y = 400000+i*12000, 2000000+i*14000
    n = 2+i%4
    if mode == "make":
        d = pptx.Presentation()
        if i%2:
            d.slide_width = 12192000
        for k in range(n):
            s = d.slides.add_slide(d.slide_layouts[5])
            s.shapes.title.text = f"Report {i} · {k}"
            s.shapes.add_picture(BytesIO(image(i)),x,y,2400000)
            s.notes_slide.notes_text_frame.text = f"Notes {k}"
        d.save(path)
        return
    d = pptx.Presentation(path)
    if mode == "edit":
        d.slides[1].shapes.title.text += " Revised"
        d.save(target)
        return
    check(len(d.slides)==n, "slide count")
    for k,s in enumerate(d.slides):
        suffix = " Revised" if k==1 and mode=="changed" else ""
        check(s.shapes.title.text==f"Report {i} · {k}{suffix}", "title order")
        check(s.notes_slide.notes_text_frame.text==f"Notes {k}", "notes")
        pic = next(shape for shape in s.shapes if shape.shape_type == 13)
        for a,b in [(pic.left,x),(pic.top,y),(pic.width,2400000)]:
            close(a,b,12700)


def receipt(path, i, mode, target):
    x, y = 42+i, 160+i*2
    w,h = (595,842) if i%2 else (842,595)
    before = f"Total {100+i}.25"
    after = f"Total {200+i}.25"
    if mode == "make":
        with pdf.open() as d:
            p = d.new_page(width=w,height=h)
            p.insert_text((x,68),f"Bill {i:04d}",fontsize=21,fontname="hebi",color=(0,.3,.5))
            p.insert_text((x,y),before,fontsize=14)
            p.draw_line((x,y+12),(w-x,y+12))
            p.insert_image(pdf.Rect(x,300,x+220,410), stream=image(i))
            p.set_rotation(90*(i%4))
            if i%3==0:
                p = d.new_page(width=440,height=220)
                p.insert_image(p.rect,stream=image(i))
            d.save(path)
        return
    with pdf.open(path) as d:
        p = d[0]
        if mode == "edit":
            p.add_redact_annot(p.search_for(before)[0])
            p.apply_redactions()
            p.insert_text((x,y),after,fontsize=14)
            d.save(target)
            return
        check(len(d)==1+(i%3==0) and p.rotation==90*(i%4), "page count/rotation")
        lines = [s for b in p.get_text("dict")["blocks"] for line in b.get("lines",[]) for s in line["spans"]]
        heading = next(s for s in lines if s["text"]==f"Bill {i:04d}")
        check(heading["flags"]&16 and heading["flags"]&2 and heading["color"]!=0, "font/color")
        line = next(s for s in lines if s["text"]==(after if mode=="changed" else before))
        check((before if mode=="changed" else after) not in p.get_text(), "stale amount")
        img = p.get_image_info()[0]["bbox"]
        for a,b in [(heading["origin"][0],x),(heading["origin"][1],68),(line["origin"][0],x),
                    (line["origin"][1],y),(line["size"],14),(img[0],x),(img[1],300)]:
            close(a,b)
        check(bool(p.get_drawings()), "missing rule")
        if len(d)>1:
            check(d[1].get_image_info() and not d[1].get_text().strip(), "image-only page")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder",type=Path)
    parser.add_argument("--verify",action="store_true")
    parser.add_argument("--edited",action="store_true")
    args = parser.parse_args()
    folder = args.folder
    if args.edited and not args.verify:
        parser.error("--edited requires --verify")
    if not args.verify:
        folder.mkdir(parents=True,exist_ok=False)
        (folder/"README.txt").write_text(
            "Synthetic data only. Copy to a new folder for editing. Keep filenames.\n"
            "Word: change Revision A to Revision B. Excel: increase B2 by 1.\n"
            "Slides: append ' Revised' to slide 2 title. PDF: add 100 to Total on page 1.\n"
            "Run python3 checks/offline32.py COPIES --verify --edited after pulling back.\n"
            "Checks are strict about metadata and coordinates. Inspect differences manually.\n"
            "Generation validates Python library round trips only. No Android, OCR, formula recalculation or FileYo tests.\n")
    with TemporaryDirectory() as temp:
        for ext, test in [("docx",word),("xlsx",sheet),("pptx",slides),("pdf",receipt)]:
            for i in range(1,33):
                name = f"sample-{i:02d}.{ext}"
                path,target = folder/name,Path(temp)/name
                try:
                    if not args.verify:
                        test(path,i,"make",None)
                    if ext!="pdf":
                        with ZipFile(path) as z:
                            check(z.testzip() is None, "zip checksum")
                    test(path,i,"changed" if args.edited else "original",None)
                    if not args.verify:
                        test(path,i,"edit",target)
                        test(target,i,"changed",None)
                except Exception as exc:
                    raise RuntimeError(name) from exc
            print(f"PASS {ext} x 32",flush=True)
    print("128 files inspected" if args.verify else "128 synthetic files generated, reopened, edited and reopened in Python only")


if __name__=="__main__":
    main()
