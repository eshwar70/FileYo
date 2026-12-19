"""Compare the 3.2.2 app menu and converter IDs against 3.2.1. Optional third argument checks the release APK."""
import re,sys,zipfile
from pathlib import Path
root=Path('app/src/main/java/dev/offlineoffice/app')
def routes(s):
    return re.findall(r'^    ([A-Z_]+)\("([^"]+)"',s,re.M)
with zipfile.ZipFile(sys.argv[1]) as z:
    old=routes(z.read(next(n for n in z.namelist() if n.endswith('/app/doc/Conversion.kt'))).decode())
new=routes((root/'doc/Conversion.kt').read_text())
removed={'CSV_JSON','XLSX_JSON','PDF_HTML','WORD_HTML','PDF_MD','WORD_MD','OFFICE_PNG','OFFICE_JPG','XLSX_PICTURES','PDF_JPG','PDF_PNG'}
assert len(new)==31 and len(old)==42
assert new==[x for x in old if x[0] not in removed]
labels=['Edit a picture','Quick note','Templates & mail merge','Convert by file','Inspect document','Organize slides']
keep=['Compare documents','Compare pages','PDF organizer','Search documents','Excel rows','Sync copies','Device storage']
tools=(root/'ui/ToolHub.kt').read_text()
assert re.findall(r'tile\("([^"]+)"',tools)==keep
pages=(root/'ui/ConversionPages.kt').read_text()
assert re.findall(r'[A-Z]+\("([^"]+)","[a-z]+"\)',pages)==['PDF','Excel','Word','Text','PPT','CSV','JPG','PNG']
print('PASS 31 original conversion IDs and labels, 8 output cards and 7 retained tool entries')
if len(sys.argv)>2:
    with zipfile.ZipFile(sys.argv[2]) as z:
        dex=b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex'))
        for name in labels+[label for key,label in old if key in removed]:
            assert name.encode()+b'\0' not in dex,name
        for name in keep+['JSON to Excel','Markdown to PDF','Images to PDF','Word to Excel']:
            assert name.encode()+b'\0' in dex,name
        print('PASS release DEX excludes removed labels and retains remaining tools and input routes')
