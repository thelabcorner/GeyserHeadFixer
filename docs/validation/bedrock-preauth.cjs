'use strict';
const bedrock=require('bedrock-protocol');
const port=25646, host='127.0.0.1';
const started=Date.now();let closed=false,t;
const log=(event,data={})=>console.log(JSON.stringify({event,elapsedMs:Date.now()-started,...data}));
const client=bedrock.createClient({host,port,transport:'raknet',username:'GHFProbe',offline:true,skipPing:true,version:'1.26.70',raknetBackend:'raknet-native',connectTimeout:8000,autoInitPlayer:false,onMsaCode:()=>{throw Error('No account authentication allowed in this fixture')}});
function done(event,data={}){if(closed)return;closed=true;clearTimeout(t);log(event,data);try{client.close()}catch(e){log('close_error',{message:String(e)})};setTimeout(()=>process.exit(0),150);}
for(const name of ['connect_allowed','connect','session','login','join','spawn'])client.on(name,()=>log(name));
client.on('packet', (packet,meta)=>log('packet',{name:meta?.name||packet?.data?.name||'<unknown>'}));
client.on('kick',pkt=>done('kick',{message:String(pkt?.message||pkt).slice(0,300)}));
client.on('error',e=>done('error',{message:String(e).slice(0,300)}));
client.on('close',data=>done('close',{reason:String(data||'').slice(0,200)}));
client.on('resource_packs_info',p=>{ log('resource_packs_info',{packCount:(p.texture_packs||p.texture_pack_infos||[]).length});});
t=setTimeout(()=>done('timeout'),15000);
