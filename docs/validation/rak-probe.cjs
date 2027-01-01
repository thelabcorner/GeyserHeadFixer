'use strict';
const {Client}=require('raknet-native');
const {randomBytes}=require('node:crypto');
const hold=Number(process.argv[2]||10);
const port=Number(process.argv[3]||25646);
if(!Number.isFinite(hold)||hold<0||hold>30||![25646,25647].includes(port))throw Error('Fixture only; hold 0..30 seconds');
const host='127.0.0.1'; const start=Date.now();
const log=(event,data)=>console.log(JSON.stringify({event,elapsedMs:Date.now()-start,...data}));
async function metadata(){
 const id=randomBytes(8).readBigUInt64BE().toString();
 const url='http://127.0.0.1:25646/v1/join?version=1.26.70&protocol=2259&platform=-1&id='+id;
 try{let r=await fetch(url,{signal:AbortSignal.timeout(3500),redirect:'error'});let t=await r.text();log('http_metadata',{status:r.status,summary:t.substring(0,300)});}
 catch(e){log('http_metadata_error',{message:e.message});}
}
let c,closed=false,timer,connected=false;
function done(event,data){if(closed)return;closed=true;clearTimeout(timer);log(event,data);try{c?.close()}catch(e){log('close_error',{message:e.message})}setTimeout(()=>process.exit(connected||hold===0?0:2),150);}
async function run(){
 await metadata();
 c=new Client(host,port,{protocolVersion:11});
 c.on('pong',({extra})=>log('raknet_pong',{summary:extra?.toString().slice(0,300)}));
 c.on('connect',()=>{connected=true;log('raknet_transport_connected',{holdSeconds:hold});clearTimeout(timer);timer=setTimeout(()=>done('raknet_hold_completed',{}),hold*1000);});
 c.on('disconnect',data=>done('raknet_disconnected',{reason:data?.reason}));
 c.on('error',e=>done('raknet_error',{message:String(e)}));
 c.on('encapsulated',({buffer})=>log('raknet_received',{id:buffer?.[0],bytes:buffer?.length}));
 c.ping();
 if(hold>0){timer=setTimeout(()=>done('raknet_no_connect',{}),9000);await c.connect();}
 else timer=setTimeout(()=>done('ping_finished',{}),2500);
}
run().catch(e=>done('probe_error',{message:e.message}));
