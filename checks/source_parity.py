"""Check functional source trees against the FileYo 1.5.0 source ZIP."""
import sys
import zipfile
from pathlib import Path

project = Path(__file__).resolve().parents[1]
trees = ('app/src/', 'app/libs/', 'engine-office/src/', 'engine-pdf/src/', 'native/', 'gradle/')
current = {p.relative_to(project).as_posix():p for tree in trees for p in (project/tree).rglob('*') if p.is_file()}
with zipfile.ZipFile(sys.argv[1]) as old:
    previous = {n.removeprefix('Folio/') for n in old.namelist() if n.removeprefix('Folio/').startswith(trees)}
    changed = {n for n in previous & current.keys() if current[n].read_bytes() != old.read('Folio/'+n)}
    if changed or previous != current.keys():
        raise SystemExit(f'Changed {changed}, added or removed {previous ^ current.keys()}')
print(f'PASS {len(current)} unchanged files in {trees}')
