"""Compare the native Android PDF result with the original using an independent parser."""
from pathlib import Path
import pymupdf
root = Path(__file__).resolve().parents[1]
def title(path, name):
    with pymupdf.open(path) as doc:
        blocks = doc[0].get_text("dict")["blocks"]
        return next(span for block in blocks for line in block.get("lines",[])
                    for span in line["spans"] if span["text"] == name)
original = title(root/"app/src/main/assets/templates/planner.pdf", "Daily planner")
saved = title(root/"build/cli/styled.pdf", "Day planner")
for prop in ("font","size","color","origin","flags","alpha"):
    assert original[prop] == saved[prop], (prop, original[prop], saved[prop])
    print("PASS",prop,saved[prop])
with pymupdf.open(root/"build/cli/reopened.pdf") as doc:
    assert len(doc) == 2 and doc[1].rotation == 90
    assert "Folio check" in doc[0].get_text() and "Daily planner" in doc[1].get_text()
    print("PASS saved text, page order and rotation")
