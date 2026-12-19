// SPDX-License-Identifier: GPL-3.0-or-later
// Exercise the exact page callback injected by OfficeDocument with deterministic map events.
const fs=require('fs'), vm=require('vm'), assert=require('assert');
const src=fs.readFileSync('engine-office/src/main/java/dev/offlineoffice/office/OfficeDocument.kt','utf8');
const raw=src.split('val PAGE_JS = """')[1].split('"""')[0].replace('$PAGE','LIBREON_PAGE');
for (const type of ['text','presentation','spreadsheet']) for (const requested of [0,2,65]) for(const interrupt of [false,true]){
 let frame,part=0,zoom=9,events=[],listeners={};
 const map={_docLayer:{_docType:type},getNumberOfParts:()=>3,getCurrentPartNumber:()=>part,getZoom:()=>zoom,
  _limitZoom:(n)=>n,setPart:n=>{assert.notEqual(type,'text');part=n},goToPage:n=>{assert.equal(type,'text');part=n}};
 const app={map,zoomControl:{zoomTo:n=>zoom=n},file:{writer:{pageRectangleList:[[0,0,100,200],[0,200,100,200],[0,400,100,200]]}},
  activeDocument:{activeLayout:{get viewedRectangle(){return [0,part*200,100,190]}}}};
 const window={COOLMessageHandler:{postMobileMessage:m=>events.push(m)},addEventListener:(key,callback)=>listeners[key]=callback};
 vm.runInNewContext(raw.replace('RESTORE_CELL','').replace('RESTORE_PART',requested).replace('RESTORE_ZOOM',11),{window,app,setInterval:f=>frame=f});
 if(interrupt)listeners.pointerdown();
 frame();frame();frame();
 const restored=requested>0 && !interrupt;
 assert.deepEqual(events,['LIBREON_PAGE '+(restored?Math.min(requested,3):1)+' 3 '+(restored?11:9)]);
 part=0;frame();assert.equal(events.at(-1),'LIBREON_PAGE 1 3 '+zoom);
}
console.log('PASS 18 simulated Word, slide and sheet position cases with zoom, bounds and early input');
const tap=src.split('val TAP_SELECTIONS_JS = """')[1].split('"""')[0];
for (const type of ['text','presentation','spreadsheet']) for(const editing of [false,true]) for(const pointerType of ['touch','pen','mouse']){
 const handlers={},queue=[],commands=[],view={hasTextSelection:false};
 const app={activeDocument:{activeView:view},map:{getDocType:()=>type,isEditMode:()=>editing,sendUnoCommand:c=>commands.push(c)}};
 let popup;
 const document={addEventListener:(k,f)=>handlers[k]=f,querySelector:()=>null,body:{appendChild:b=>popup=b},
 createElement:()=>({style:{},offsetWidth:188,offsetHeight:48,setAttribute(){},addEventListener(k,f){this[k]=f},children:[],appendChild(b){this.children.push(b)},remove(){popup=null}})};
 const window={matchMedia:()=>({matches:false}),addEventListener(){},COOLMessageHandler:{postMobileMessage(){}}};
 vm.runInNewContext(tap,{app,window,document,innerWidth:360,innerHeight:720,clearTimeout(){},setTimeout:f=>queue.push(f)});
 handlers.pointerdown({isPrimary:true});view.hasTextSelection=true;
 handlers.pointerup({pointerType,target:{closest:q=>q==='#document-container'},clientX:355,clientY:40});
 queue.shift()?.();
 assert.equal(!!popup,editing && type!=='spreadsheet' && pointerType!=='mouse');
 if(popup){assert.equal(popup.style.left,'166px');popup.children[0].click({stopPropagation(){}});assert.deepEqual(commands,['.uno:Bold']);assert.equal(popup,null)}
}
console.log('PASS 18 simulated selection toolbar cases');
for(const input of ['pointerdown','keydown','none'])for(const position of [[0,0,'A1'],[26,99,'AA100'],[16383,1048575,'XFD1048576']]){
    let frame,part=0,events=[],commands=[],listeners={};
    const [x,y,address]=position;
    const map={_docLayer:{_docType:'spreadsheet'},getNumberOfParts:()=>3,getCurrentPartNumber:()=>part,getZoom:()=>10,
        setPart:n=>part=n,sendUnoCommand:(cmd,v)=>commands.push([cmd,v.ToPoint.value])};
    const app={map,calc:{cellAddress:{x,y}}};
    const window={COOLMessageHandler:{postMobileMessage:m=>events.push(m)},addEventListener:(key,f)=>listeners[key]=f};
    vm.runInNewContext(raw.replace('RESTORE_PART',2).replace('RESTORE_ZOOM',0).replace('RESTORE_CELL',address),{window,app,setInterval:f=>frame=f});
    frame();
    if(input!=='none')listeners[input]();
    frame();frame();frame();
    assert.deepEqual(commands,input==='none'?[['.uno:GoToCell',address]]:[]);
    assert.deepEqual(events,['LIBREON_PAGE 2 3 10 '+address]);
}
console.log('PASS 9 simulated spreadsheet address and cancellation cases');
