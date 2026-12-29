// Regenerate the two ordinary baked models for a hanging net with real openings.
// The line y = +/-x + 8k clips at each block boundary. The two families
// overlap in depth without sharing faces. At y=4 and y=12 they meet the ties.
'use strict';
const fs=require('node:fs'),path=require('node:path');
const root=path.resolve(__dirname,'../../src/main/resources/assets/crownatlas/models/block');
const check=process.argv.includes('--check');
function model(head) {
    const elements=[];
    const round=x=>Math.round(x*10000)/10000;
    const box=(a,b,material,rotation)=>{
        const faces=Object.fromEntries(['up','down','north','south','east','west'].map(d=>
            [d,{uv:[2,4,14,10],texture:'#'+material}]));
        elements.push({from:a.map(round),to:b.map(round),rotation,faces});
    };
    const lo=head?0:4,hi=head?12:16;
    for(const sign of [-1,1])for(let k=-2;k<=4;k++){
        const start=Math.max(0,sign*((sign>0?lo:hi)-8*k));
        const end=Math.min(16,sign*((sign>0?hi:lo)-8*k));
        if(end<=start)continue;
        const x=(start+end)/2,y=sign*x+8*k,z=8+sign*.21,w=(end-start)/Math.SQRT2;
        box([x-w,y-.35,z-.29],[x+w,y+.35,z+.29],sign===1?'twine':'wax',
            {origin:[x,y,z],axis:'z',angle:45*sign});
    }
    const y=head?12:4;
    box([0,y-.72,7.22],[16,y+.72,8.78],'cord');
    for(const x of [4,12]){
        if(head){
            box([x-.6,12,7.36],[x+.6,16,8.64],'cord');
            box([x-1.7,10.6,6.49],[x+1.7,13.4,9.51],'cork');
        }else{
            box([x-.45,1.6,7.52],[x+.45,4,8.48],'cord');
            box([x-1.2,.15,6.8],[x+1.2,2.36,9.2],'lead');
        }
    }
    const textures={particle:'#cord',twine:'minecraft:block/stripped_spruce_log',
        wax:'minecraft:block/stripped_oak_log',cord:'minecraft:block/dark_oak_log',
        cork:'minecraft:block/stripped_birch_log',lead:'minecraft:block/polished_deepslate'};
    return {ambientocclusion:false,textures,elements};
}
for(const half of ['top','bottom']){
    const dest=path.join(root,'drying_net_'+half+'.json'),data=JSON.stringify(model(half==='top'))+'\n';
    if(check){
        if(fs.readFileSync(dest,'utf8').replaceAll('\r','')!==data)throw Error(dest);
    }else fs.writeFileSync(dest,data);
}
