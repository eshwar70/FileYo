import re
from pathlib import Path
src=Path('app/src/main/java/dev/offlineoffice/app/ui/ConversionPages.kt').read_text()
def lum(color):
    rgb=[int(color[i:i+2],16)/255 for i in (0,2,4)]
    return sum(k*(c/12.92 if c<=.04045 else ((c+.055)/1.055)**2.4) for k,c in zip([.2126,.7152,.0722],rgb))
count=0
for line in src.splitlines():
    if ' -> if(black)' not in line:continue
    ratios=[]
    for n,bg in enumerate(re.findall(r'0xff([0-9a-fA-F]{6})',line)):
        a,b=sorted([lum('E7EEEC' if n<4 else '182724'),lum(bg)])
        ratios.append((b+.05)/(a+.05))
        count+=1
    assert min(ratios)>=4.5
    print(line.split()[0], 'minimum foreground contrast %.2f:1'%min(ratios))
assert count==42
