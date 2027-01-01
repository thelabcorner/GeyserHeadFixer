// Original GeyserHeadFixer artwork. Call with Blockstage's injected drawing API.
// All heads are invented vector pixel art, not game client assets or personal skins.
const Z={bg:'#09090b',panel:'#18181b',inset:'#101012',line:'#303036',soft:'#27272a',fg:'#fafafa',sub:'#a1a1aa',dim:'#71717a',teal:'#5eead4',ok:'#86efac',warn:'#fbbf24',red:'#fca5a5'};
const TAU=2*Math.PI;
const palettes=[['#325e55','#75af8e','#99c7a5','#172f29','#d3e8bd'],['#6e493b','#bf8269','#e6b18e','#33282a','#f9d2a4'],['#4d4c70','#8582b3','#afaad2','#23243e','#c8d4f5'],['#6c6143','#bba56b','#e5cf96','#433a2b','#f4e6c7']];
const faces=[['00111100','01111110','11211211','11311311','11211211','11111111','11333311','01111110'],['00000000','01111110','01111110','01311310','01111110','01133110','01111110','00111100'],['00000000','01111110','03111130','03133130','01133110','01111110','01111110','00000000']];
function head(x,y,s,i=0){
 const p=palettes[i%palettes.length], a=s/8, f=(u,v)=>[x+u*a,y+v*a-(8-u)*a*.43], t=(u,v)=>[x+u*a+v*a*.62,y-(8-u)*a*.43-v*a*.43], r=(u,v)=>[x+s+u*a*.62,y+v*a-u*a*.43];
 const cell=(fn,u,v,c)=>'<polygon points="'+[[u,v],[u+1,v],[u+1,v+1],[u,v+1]].map(([a,b])=>fn(a,b).map(n=>n.toFixed(2)).join(',')).join(' ')+'" fill="'+c+'" stroke="'+c+'" stroke-width=".35"/>';
 let q='';
 for(let v=0;v<8;v++)for(let u=0;u<8;u++){q+=cell(t,u,v,p[((u*13+v*7+i)%5===0)?2:1]);q+=cell(r,u,v,p[(u+v+i)%7===0?1:0]);}
 for(let v=0;v<8;v++)for(let u=0;u<8;u++){let k=+faces[i%faces.length][v][u];if(k===1&&(u+v*3+i)%9===0)k=4;q+=cell(f,u,v,p[k]);}
 return q;
}
function ui(d,A){
 const {rect}=A;
 const box=(x,y,w,h,fill=Z.panel,r=12)=>rect(x,y,w,h,fill,r,'stroke="'+Z.line+'" stroke-width="1.5"');
 const title=(s,x,y,size=44)=>d.text(s,x,y,{family:'tight',wght:650,size,track:-.018,fill:Z.fg});
 const label=(s,x,y,size=25,color=Z.sub)=>d.text(s,x,y,{size,wght:500,fill:color});
 const strong=(s,x,y,size=29,color=Z.fg)=>d.text(s,x,y,{size,wght:600,fill:color});
 const badge=(s,x,y,color=Z.teal)=>{let w=d.measure(s,{size:20,wght:600})+30;return box(x,y,w,33,Z.inset,5)+d.text(s,x+15,y+23,{size:20,wght:600,fill:color});};
 const line=(x,y,x2,y2,color=Z.line)=>'<path d="M'+x+' '+y+'L'+x2+' '+y2+'" stroke="'+color+'" stroke-width="2" fill="none"/>';
 const arrow=(x,y)=>line(x,y,x+45,y,Z.dim)+'<path d="M'+(x+35)+' '+(y-8)+'l10 8-10 8" stroke="'+Z.dim+'" stroke-width="2" fill="none"/>';
 function shell(section,right){d.add(box(1,1,d.w-2,d.h-2,Z.bg,18),rect(2,2,d.w-4,58,Z.panel,16),rect(2,43,d.w-4,16,Z.panel),line(2,60,d.w-2,60),rect(28,21,17,17,Z.teal,3),strong('GeyserHeadFixer',58,39,22),line(275,19,275,43),label(section,294,39,22),d.text(right,d.w-30,39,{size:20,fill:Z.sub,anchor:'end'}));}
 function footer(left,right){d.add(line(2,d.h-52,d.w-2,d.h-52),rect(21,d.h-32,9,9,Z.teal,2),label(left,43,d.h-20,20),d.text(right,d.w-29,d.h-20,{size:20,fill:Z.sub,anchor:'end'}));}
 return {box,title,label,strong,badge,line,arrow,shell,footer,rect};
}
function dither(d,api,x,y,w,h){
 const {ranks}=api.draw.blueNoise(64,7);
 const bands=Array.from({length:8},()=>[]);
 for(let j=0;j<Math.floor(h/6);j++)for(let i=0;i<Math.floor(w/6);i++){
  const dx=(i*6-w*.52)/(w*.51),dy=(j*6-h*.50)/(h*.47);
  const radius=Math.hypot(dx,dy); const wave=.5+.5*Math.cos(radius*24+Math.atan2(dy,dx)*3);
  const density=Math.max(0,1-radius)*(.15+.65*wave);
  if (ranks[(j%64)*64+(i%64)]/4096<density)bands[Math.floor(radius*12)%8].push('M'+(x+i*6)+' '+(y+j*6)+'h3v3h-3z');
 }
 bands.forEach((s,b)=>d.add(d.move('<path d="'+s.join('')+'" fill="#71717a"/>',{opacity:t=>.19+.22*(.5+.5*Math.cos(TAU*t/6-b*.9))})));
}
export function hero(panel,project,api){
 const d=api.draw.doc(1600,650,panel.alt,6),u=ui(d,api.draw); const {box,title,label,strong,badge,line,rect}=u;
 u.shell('Overview','PAPER  /  GEYSER EXTENSION');
 d.add(badge('JAVA + BEDROCK',48,103),title('GeyserHeadFixer',48,205,79),title('Custom heads. Across editions.',48,271,47),
 label('Discover custom player heads automatically.',50,331,31),label('Keep a texture catalog. Register it with Geyser.',50,376,31));
 d.add(line(50,425,776,425),strong('Learn once',50,469,28),label('Persistent catalog',50,503,25),strong('Register safely',315,469,28),label('Clear startup path',315,503,25),strong('No forced kicks',570,469,28),label('Voluntary rejoin',570,503,25));
 d.add(box(836,87,715,480,Z.inset,12));
 dither(d,api,848,100,690,432);
 d.add(label('TEXTURE CATALOG',865,125,21),d.text('ILLUSTRATION',1520,125,{size:19,fill:Z.dim,anchor:'end'}));
 for(let i=0;i<3;i++){let x=917+i*194,y=224+(i===1?-23:25);d.add(d.move(head(x,y,106,i),{pos:t=>[0,7*Math.sin(TAU*t/6+i*1.4)]}));}
 d.add(box(867,410,652,116,Z.panel,10),strong('Java',890,455,25),label('Discovery',890,487,21),line(1059,468,1319,468),strong('Bedrock',1350,455,25),label('Registration',1350,487,21));
 for(let k=0;k<4;k++)d.add(d.move(rect(0,0,9,9,Z.teal,2),{pos:t=>[1062+244*((t/6+k/4)%1),464],opacity:t=>Math.sin(Math.PI*((t/6+k/4)%1))}));
 u.footer('Read-only discovery  /  Persistent texture hashes','Stock: cold restart   |   Supported fork: runtime refresh');return {d};
}
export function discovery(panel,project,api){
 const d=api.draw.doc(1600,620,panel.alt,6),u=ui(d,api.draw); const {box,title,label,strong,badge,line,arrow,rect}=u;
 u.shell('Discovery pipeline','01 / SCAN');
 d.add(title('Your server is the catalog.',48,124,49),label('Collect the textures players actually encounter, without changing inventories.',48,166,28));
 const cols=[{x:48,w:454,title:'Observe',sub:'Paper backend'},{x:572,w:454,title:'Deduplicate',sub:'Persistent catalog'},{x:1096,w:456,title:'Register',sub:'Geyser extension'}];
 cols.forEach(c=>{d.add(box(c.x,205,c.w,320,Z.panel,12),label(c.sub,c.x+24,244,22),title(c.title,c.x+24,290,39));});
 const names=['Player inventory','Open containers / menus','Dropped items'];
 names.forEach((s,i)=>{let y=315+i*60;d.add(box(70,y,410,47,Z.inset,5),rect(87,y+15,16,16,i===0?Z.teal:Z.dim,2),label(s,119,y+32,24));});
 d.add(arrow(514,371),arrow(1037,371));
 ['a87e...be19','c340...0f82','f2b1...78ad'].forEach((s,i)=>{let y=315+i*60;d.add(box(594,y,410,47,Z.inset,5),rect(611,y+15,16,16,palettes[i][2],2),strong(s,646,y+32,23),d.text('unique',984,y+31,{size:20,fill:Z.teal,anchor:'end'}));});
 for(let i=0;i<3;i++)d.add(d.move(head(1145+i*128,370,53,i),{pos:t=>[0,4*Math.sin(TAU*t/6+i)]}));
 d.add(label('Register learned hashes',1120,482,25));
 for(let i=0;i<3;i++){d.add(d.move(rect(72,317+i*60,406,43,'none',5,'stroke="'+Z.teal+'" stroke-width="2"'),{opacity:t=>.13+.87*Math.pow(Math.max(0,Math.cos(TAU*t/6-i*TAU/3)),4)}));}
 u.footer('Bounded scanning  /  No forced chunk loads','Illustrative hashes and textures');return {d};
}
export function lifecycle(panel,project,api){
 const d=api.draw.doc(1600,605,panel.alt,6),u=ui(d,api.draw);const {box,title,label,strong,badge,line,arrow,rect}=u;
 u.shell('Registration lifecycle','02 / PUBLISH');
 d.add(title('Two paths. One clear boundary.',48,124,49),label('New textures follow the registration capabilities of your Geyser build.',48,165,28));
 const rows=[{y:209,h:155,tag:'STOCK GEYSER',color:Z.warn,steps:['Discover','Cold restart','Next login'],detail:'Ordinary reload and relog alone cannot rebuild the stock registry.'},{y:384,h:155,tag:'RUNTIME-REFRESH FORK',color:Z.teal,steps:['Discover','Verify new pack','Voluntary rejoin'],detail:'A compatible third-party API rebuilds and verifies a new generation.'}];
 rows.forEach((row,k)=>{
  const {y,h,color}=row;
  d.add(box(48,y,1504,h,Z.panel,12),badge(row.tag,70,y+20,color),label(row.detail,70,y+113,24));
  row.steps.forEach((s,i)=>{let x=730+268*i;d.add(box(x,y+22,239,53,Z.inset,6),d.text(s,x+119,y+56,{size:23,wght:600,fill:Z.fg,anchor:'middle'}));if(i<2)d.add(line(x+239,y+48,x+268,y+48,Z.dim));d.add(d.move(rect(x+1,y+23,237,51,'none',6,'stroke="'+color+'" stroke-width="2"'),{opacity:t=>.14+.86*Math.pow(Math.max(0,Math.cos(TAU*t/6-i*TAU/3)),4)}));});
 });
 u.footer('No automatic restart or disconnect','Client rendering requires real-client validation');return {d};
}
export function repair(panel,project,api){
 const d=api.draw.doc(1600,580,panel.alt,6),u=ui(d,api.draw); const {box,title,label,strong,badge,line,arrow,rect}=u;
 u.shell('Configuration repair','03 / QUICK SOLVE');
 d.add(title('Custom content disabled? Fix it in one command.',48,125,46),label('Operators get an actionable warning instead of silent failure.',48,169,28));
 d.add(box(48,204,748,302,Z.panel,12),box(820,204,732,302,Z.panel,12),rect(49,205,746,49,Z.soft,8),rect(821,205,730,49,Z.soft,8),strong('Server console / chat',73,238,24),strong('config.yml',846,238,24));
 d.add(badge('PREREQUISITE ERROR',73,275,Z.red),label('Geyser custom content is disabled.',73,343,31,Z.fg),box(73,366,696,56,Z.inset,6),strong('/ghf enable-custom-content',94,403,29,Z.teal),label('Operator or fixconfig permission required',73,465,23));
 d.add(label('gameplay:',846,303,28,Z.sub),label('enable-custom-content:',876,359,28,Z.fg));
 const x=1260;
 d.add(d.move(badge('false',x,334,Z.red),{opacity:t=>1-api.draw.inOut(api.draw.span(t,1.7,.5))+api.draw.inOut(api.draw.span(t,5.1,.5))}),d.move(badge('true',x,334,Z.ok),{opacity:t=>api.draw.inOut(api.draw.span(t,1.7,.5))*(1-api.draw.inOut(api.draw.span(t,5.1,.5)))}));
 d.add(line(846,391,1525,391),rect(846,416,13,13,Z.ok,2),label('Saves a backup; preserves other values',877,429,25),label('Cold restart Geyser to apply the setting.',846,474,25,Z.warn));
 u.footer('Permission-gated  /  Backup-preserving edit','No automatic restart');return {d};
}
