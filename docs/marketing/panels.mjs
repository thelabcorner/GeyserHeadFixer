// Blockstage recipe: original composition, local game/profile texture inputs only.
const Z={bg:'#09090b',panel:'#18181b',inset:'#101012',line:'#303036',soft:'#27272a',fg:'#fafafa',sub:'#a1a1aa',dim:'#71717a',teal:'#5eead4',ok:'#86efac',warn:'#fbbf24',red:'#fca5a5'};
const TAU=2*Math.PI, SIX=6, names=['xhue','herobrine','notch'];
const pt=p=>p.map(n=>n.toFixed(2)).join(' ');
const mix=(a,b,t)=>a.map((v,i)=>v+(b[i]-v)*t);
const tint=(rgba,k)=>'#'+rgba.slice(0,3).map(v=>Math.min(255,Math.round(v*k)).toString(16).padStart(2,'0')).join('');
function cube(api,name,cx,cy,size,yaw=.45,elev=.30){
 if(!process.env.BLOCKSTAGE_SKINS)throw Error('Provide local skin inputs using --skins.');
 const png=api.minecraft.skin('heads/'+name);
 // Java 8x8x8 head and 9x9x9 outer layer, standard skin UVs. True orthographic geometry.
 const eye=[Math.sin(yaw)*Math.cos(elev),Math.sin(elev),Math.cos(yaw)*Math.cos(elev)],dot=(a,b)=>a.reduce((n,v,i)=>n+v*b[i],0),scale=size/8;
 const project=([x,y,z])=>[cx+scale*(x*Math.cos(yaw)-z*Math.sin(yaw)),cy-scale*(y*Math.cos(elev)-(x*Math.sin(yaw)+z*Math.cos(yaw))*Math.sin(elev))];
 function layer(h,u){
  const f=[
   [[0,0,1],[u+8,8],[[-h,h,h],[h,h,h],[-h,-h,h]],1],
   [[0,0,-1],[u+24,8],[[h,h,-h],[-h,h,-h],[h,-h,-h]],.72],
   [[1,0,0],[u+16,8],[[h,h,h],[h,h,-h],[h,-h,h]],.83],
   [[-1,0,0],[u,8],[[-h,h,-h],[-h,h,h],[-h,-h,-h]],.83],
   [[0,1,0],[u+8,0],[[-h,h,-h],[h,h,-h],[-h,h,h]],1.08],
   [[0,-1,0],[u+16,0],[[-h,-h,h],[h,-h,h],[-h,-h,-h]],.64]
  ].filter(a=>dot(a[0],eye)>0.0001).sort((a,b)=>dot(a[0],eye)-dot(b[0],eye));
  return f.map(([n,uv,[a,b,c],shade])=>{
   const at=(x,y)=>project(mix(mix(a,b,x/8),mix(c,c.map((v,i)=>v+b[i]-a[i]),x/8),y/8));
   const paths=new Map();
   for(let y=0;y<8;y++)for(let x=0;x<8;x++){
    const o=((uv[1]+y)*png.width+uv[0]+x)*4,rgba=[...png.data.subarray(o,o+4)];if(!rgba[3])continue;
    const key=tint(rgba,shade)+'|'+rgba[3],path='M'+pt(at(x,y))+'L'+pt(at(x+1,y))+'L'+pt(at(x+1,y+1))+'L'+pt(at(x,y+1))+'Z';
    paths.set(key,(paths.get(key)||'')+path);
   }
   return [...paths].map(([k,path])=>{const [col,alpha]=k.split('|');return '<path d="'+path+'" fill="'+col+'" stroke="'+col+'" stroke-width=".4" opacity="'+(+alpha/255).toFixed(3)+'"/>';}).join('');
  }).join('');
 }
 return layer(4,0)+layer(4.5,32);
}
function ui(d,A){
 const {rect}=A;
 const box=(x,y,w,h,fill=Z.panel,r=12)=>rect(x,y,w,h,fill,r,'stroke="'+Z.line+'" stroke-width="2"');
 const text=(s,x,y,size=32,color=Z.fg,anchor='start',weight=550,family='inter')=>d.text(s,x,y,{size,wght:weight,fill:color,anchor,family,track:family==='tight'?-.018:0});
 const heading=(s,x,y,size=56,anchor='start')=>text(s,x,y,size,Z.fg,anchor,660,'tight');
 const badge=(s,x,y,color=Z.teal)=>{let w=d.measure(s,{size:26,wght:600})+34;return box(x,y,w,43,Z.inset,5)+text(s,x+17,y+30,26,color,'start',600);};
 const line=(x,y,x2,y2,color=Z.line,w=2)=>'<path d="M'+x+' '+y+'L'+x2+' '+y2+'" stroke="'+color+'" stroke-width="'+w+'" fill="none"/>';
 const arrow=(x,y,w=44,color=Z.teal)=>line(x,y,x+w,y,color,4)+'<path d="M'+(x+w-15)+' '+(y-11)+'l15 11-15 11" stroke="'+color+'" stroke-width="4" fill="none" stroke-linecap="square"/>';
 function base(){d.add(box(1,1,d.w-2,d.h-2,Z.bg,20));}
 function chrome(label){d.add(rect(2,2,d.w-4,64,Z.panel,18),rect(2,46,d.w-4,20,Z.panel),line(2,66,d.w-2,66),rect(26,23,22,22,Z.teal,4),text(label,63,44,29,Z.sub,'start',600));}
 return {rect,box,text,heading,badge,line,arrow,base,chrome};
}
function dither(d,api,x,y,w,h,gain=1) {
 const {ranks}=api.draw.blueNoise(64,7),bands=Array.from({length:12},()=>[]);
 for(let j=0;j<h/6;j++)for(let i=0;i<w/6;i++){
  const dx=(i*6-w*.52)/(w*.57),dy=(j*6-h*.52)/(h*.58),r=Math.hypot(dx,dy),a=Math.atan2(dy,dx),wave=.5+.5*Math.cos(r*31+a*2);
  if(ranks[(j%64)*64+(i%64)]/4096<Math.max(0,1-r)*(.22+.73*wave))bands[Math.floor(r*19)%12].push('M'+(x+i*6)+' '+(y+j*6)+'h3v3h-3z');
 }
 bands.forEach((s,b)=>d.add(d.move('<path d="'+s.join('')+'" fill="#a1a1aa"/>',{opacity:t=>gain*(.10+.37*(.5+.5*Math.cos(TAU*t/SIX-b*.68)))})));
}
const bob=(d,inner,phase,amp=10)=>d.move(inner,{pos:t=>[0,amp*Math.sin(TAU*t/SIX+phase)]});
const ellipse=(x,y,rx,ry,color,opacity)=>'<ellipse cx="'+x+'" cy="'+y+'" rx="'+rx+'" ry="'+ry+'" fill="none" stroke="'+color+'" stroke-width="2" opacity="'+opacity+'"/>';
function orbit(d,api,x,y,rx,ry){
 d.add(ellipse(x,y,rx,ry,Z.dim,.55),ellipse(x,y,rx-24,ry-15,Z.line,.8));
 for(let i=0;i<3;i++){const a=i*TAU/3;d.add(d.move(api.draw.rect(-4,-4,8,8,Z.teal,2),{pos:t=>[x+Math.cos(TAU*t/SIX+a)*rx,y+Math.sin(TAU*t/SIX+a)*ry],opacity:t=>.45+.55*(.5+.5*Math.sin(TAU*t/SIX+a))}));}
}
export function hero(panel,project,api){
 const d=api.draw.doc(1600,710,panel.alt,SIX),u=ui(d,api.draw),{box,rect,text,heading,badge}=u;
 u.base();u.chrome('Java to Bedrock');
 d.add(badge('PAPER + GEYSER',54,118),heading('GeyserHeadFixer',54,244,68),heading('Give Bedrock',54,336,70),heading('its heads back.',54,415,70),text('Automatic texture discovery.',58,505,37,Z.sub));
 d.add(rect(57,558,85,5,Z.teal,2),rect(150,558,38,5,Z.dim,2),rect(196,558,20,5,Z.line,2));
 d.add(box(716,92,836,574,Z.inset,14));dither(d,api,736,108,795,534,1);orbit(d,api,1135,388,324,195);
 const poses=[{x:871,y:370,s:166,yaw:.52,phase:0},{x:1138,y:335,s:213,yaw:.18,phase:1.9},{x:1398,y:380,s:158,yaw:-.50,phase:3.8}];
 poses.forEach((p,i)=>{ const degrees=t=>Math.round((p.yaw+.125*Math.sin(TAU*t/SIX+p.phase))*180/Math.PI/3)*3; const art=api.minecraft.flipbook(d,SIX,degrees,k=>cube(api,names[i],p.x,p.y,p.s,k*Math.PI/180,.31));d.add(bob(d,art,p.phase,10)); });
 d.add(box(748,571,772,64,Z.bg,8));
 ['xHue','Herobrine','Notch'].forEach((s,i)=>d.add(text(s,877+i*256,612,30,i===1?Z.fg:Z.sub,'middle',600)));
 return {d};
}
function slot(A,x,y,w=64){return A.rect(x,y,w,w,'#27272a',5,'stroke="#52525b" stroke-width="2"')+A.rect(x+4,y+4,w-8,w-8,'#141416',3);}
function itemGrid(d,api,x,y,name,phase,menu=false){
 const a=api.draw,side=65,gap=8,cols=menu?5:4,rows=2;
 for(let j=0;j<rows;j++)for(let i=0;i<cols;i++)d.add(slot(a,x+i*(side+gap),y+j*(side+gap),side));
 const px=x+side+gap,py=y;
 d.add(cube(api,name,px+side/2,py+side/2+2,40,.40,.30));
 if(menu)d.add(cube(api,'notch',x+3*(side+gap)+side/2,y+side+gap+side/2+2,40,-.40,.30));
 else d.add(cube(api,'herobrine',x+3*(side+gap)+side/2,y+side+gap+side/2+2,40,.40,.30));
 d.add(d.move(a.rect(px+1,py+1,side-2,side-2,'none',5,'stroke="'+Z.teal+'" stroke-width="4"'),{opacity:t=>.3+.7*(.5+.5*Math.cos(TAU*t/SIX+phase))}));
}
export function beforeAfter(panel,project,api){
 const d=api.draw.doc(1600,635,panel.alt,SIX),u=ui(d,api.draw),{box,text,heading,rect,line,arrow}=u;
 u.base();d.add(heading('Same inventory. Real textures.',800,89,61,'middle'));
 const sections=[{x:48,title:'Before',desc:'Unregistered textures',col:Z.red,after:false},{x:827,title:'After',desc:'Registered textures',col:Z.teal,after:true}];
 const skinSet=['xhue','herobrine','notch','alex','ari','efe','kai','makena','noor','sunny','zuri','steve'];
 const side=67,gap=6;
 for(const r of sections){
  d.add(box(r.x,128,725,432,Z.panel,12));
  d.add(rect(r.x+25,155,15,15,r.col,2),heading(r.title,r.x+54,184,46),text(r.desc,r.x+26,222,30,Z.sub));
  const gx=r.x+37,gy=258;
  for(let j=0;j<3;j++)for(let i=0;i<9;i++){
   const px=gx+i*(side+gap),py=gy+j*(side+gap),name=r.after?skinSet[(i+j*5)%skinSet.length]:'steve';
   d.add(slot(api.draw,px,py,side),cube(api,name,px+side/2,py+side/2+1,43,.43,.28));
  }
  if(r.after){
   // Subtle scan travels over the already-textured grid; the first and final frames show the full contrast.
   const w=side*9+gap*8;
   d.add(d.move(rect(-2,0,4,side*3+gap*2,Z.teal,2),{pos:t=>[gx+w*(.5-.5*Math.cos(TAU*t/SIX)),gy],opacity:t=>.45+.40*Math.pow(Math.sin(TAU*t/SIX),2)}));
   for(let i=0;i<9;i++)d.add(d.move(rect(gx+i*(side+gap)+1,gy+1,side-2,side-2,'none',5,'stroke="'+Z.teal+'" stroke-width="3"'),{opacity:t=>.1+.6*Math.pow(Math.max(0,Math.cos(TAU*t/SIX-i*TAU/9)),5)}));
  }
 }
 d.add(arrow(783,352,32,Z.teal),text('Illustrative texture comparison',800,607,29,Z.sub,'middle'));return {d};
}
export function discovery(panel,project,api){
 const d=api.draw.doc(1600,650,panel.alt,SIX),u=ui(d,api.draw),{box,text,heading,rect,line}=u;
 u.base();d.add(heading('Find heads everywhere.',800,120,75,'middle'));
 const xs=[48,558,1068],w=484;xs.forEach(x=>d.add(box(x,192,w,303,Z.panel,13)));
 itemGrid(d,api,147,227,'steve',0);itemGrid(d,api,621,227,'herobrine',TAU/3,true);
 d.add(box(1138,223,344,161,Z.inset,8));dither(d,api,1146,228,326,146,.85);d.add('<ellipse cx="1310" cy="358" rx="65" ry="9" fill="#27272a"/>',bob(d,cube(api,'notch',1310,293,94,.42,.32),TAU/3,8));
 ['Inventories','Open menus','Dropped items'].forEach((s,i)=>d.add(heading(s,xs[i]+242,451,43,'middle')));
 const pathY=521;xs.forEach(x=>d.add(line(x+242,495,x+242,pathY,Z.dim,2)));
 d.add(line(290,pathY,1310,pathY,Z.dim,2),line(800,pathY,800,546,Z.teal,3),box(410,546,780,73,Z.inset,7),text('One persistent texture catalog',800,593,36,Z.fg,'middle',600));
 for(let i=0;i<3;i++)d.add(d.move(rect(-3,-3,7,7,Z.teal,1),{pos:t=>[xs[i]+242+(800-(xs[i]+242))*((t/SIX+i/3)%1),pathY],opacity:t=>Math.sin(Math.PI*((t/SIX+i/3)%1))}));
 return {d};
}
export function lifecycle(panel,project,api){
 const d=api.draw.doc(1600,530,panel.alt,SIX),u=ui(d,api.draw),{box,text,heading,badge,line,rect}=u;
 u.base();d.add(heading('Learn once. Register safely.',800,89,63,'middle'));
 const modes=[
 {x:48,tag:'STOCK DEFAULT',col:Z.sub,title:'Cold startup',detail:'Restart Geyser.',steps:['Restart','Register']},
 {x:558,tag:'STOCK EXPERIMENT',col:Z.warn,title:'Idle refresh',detail:'Opt-in b1360 · zero peers',steps:['Fence','Rebuild']},
 {x:1068,tag:'COMPATIBLE FORK',col:Z.teal,title:'Refresh & rejoin',detail:'Generation-safe API.',steps:['Verify','Rejoin']}
 ];
 modes.forEach((r,i)=>{
   d.add(box(r.x,135,484,303,Z.panel,12),badge(r.tag,r.x+24,161,r.col),heading(r.title,r.x+24,253,45),text(r.detail,r.x+24,303,29,Z.sub));
   for(let j=0;j<2;j++){
    const x=r.x+24+j*233,y=365;
    d.add(box(x,y,202,51,Z.inset,5),text(r.steps[j],x+101,y+34,27,Z.fg,'middle',600));
    if(j===0)d.add(line(x+202,y+25,x+231,y+25,r.col,3));
    d.add(d.move(rect(x+1,y+1,200,49,'none',5,'stroke="'+r.col+'" stroke-width="3"'),{opacity:t=>.15+.85*Math.pow(Math.max(0,Math.cos(TAU*t/SIX-j*Math.PI+i*.4)),4)}));
   }
 });
 d.add(text('No forced disconnects.',800,492,32,Z.teal,'middle',600));return {d};
}
export function repair(panel,project,api){
 const d=api.draw.doc(1600,480,panel.alt,SIX),u=ui(d,api.draw),{box,text,heading,badge,arrow,rect}=u;
 u.base();d.add(heading('One command. Fixed config.',800,82,62,'middle'),text('Enable custom content without editing YAML manually.',800,132,34,Z.sub,'middle'));
 d.add(box(48,171,820,251,Z.panel,12),rect(49,172,818,55,Z.soft,10),text('Server chat',75,210,31,Z.fg,'start',600),badge('DISABLED',75,249,Z.red),box(75,321,766,68,Z.inset,7),text('/ghf enable-custom-content',100,365,39,Z.teal,'start',600));
 d.add(box(894,171,658,251,Z.panel,12),rect(895,172,656,55,Z.soft,10),text('config.yml',920,210,31,Z.fg,'start',600),text('enable-custom-content:',920,286,36,Z.sub));
 d.add(box(920,315,254,74,Z.inset,7),box(1266,315,254,74,Z.inset,7),text('false',1047,366,44,Z.red,'middle',650),arrow(1191,352,55,Z.teal),text('true',1393,366,44,Z.ok,'middle',650));
 d.add(d.move(rect(1268,317,250,70,'none',7,'stroke="'+Z.ok+'" stroke-width="4"'),{opacity:t=>.2+.8*Math.pow(Math.max(0,Math.cos(TAU*t/SIX)),3)}));
 d.add(text('Backup preserved. Cold restart required.',800,457,31,Z.sub,'middle',550));return {d};
}
