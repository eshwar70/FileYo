"""Check that each direct icon reference exists in the runtime jars."""
import glob,os,re,zipfile
from pathlib import Path
root=Path(__file__).resolve().parents[1]
core=next((Path(os.getenv('GRADLE_USER_HOME',str(Path.home()/'.gradle')))/'caches').glob('*/transforms/*/transformed/material-icons-core-release-runtime.jar'))
class_files=set(zipfile.ZipFile(core).namelist()) | set(zipfile.ZipFile(root/'app/libs/folio-icons.jar').namelist())
sources='\n'.join(p.read_text() for p in (root/'app/src/main/java').rglob('*.kt'))
references=set(re.findall(r'Icons\.(AutoMirrored\.)?(Outlined|Default|Filled|Rounded|Sharp|TwoTone)\.(\w+)',sources))
for mirrored,style,name in references:
    path='androidx/compose/material/icons/'+('automirrored/' if mirrored else '')+style.lower().replace('default','filled')+'/'+name+'Kt.class'
    assert path in class_files,path
print('PASS',len(references),'direct Material icon references')
