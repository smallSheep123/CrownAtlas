// Static 3D signboards. Artwork comes from ShopPaint.java.
const fs=require('node:fs'),path=require('node:path');
const root=path.resolve(__dirname,'../../src/main/resources/assets/crownatlas');
function put(name,obj) {
 const p=path.join(root,name+'.json');
 fs.mkdirSync(path.dirname(p),{recursive:true});
 fs.writeFileSync(p,JSON.stringify(obj)+'\n');
}
const names='lodge bake forge weave barn stable hall bell store fish academy armoury'.split(' ');
const elements=[];
function timber(from,to,tex,paint=false){
 const faces={};
 for(const side of ['south','north','up','down','west','east']){
  faces[side]=paint&&['south','north'].includes(side)?{texture:'#board',uv:[0,0,16,16]}:{texture:'#'+tex};
 }
 elements.push({from,to,faces});
}
// The chain ends are bolted into the lintel. Shadow gaps at the ends
// keep the brass straps and the painted timber legible at oblique angles.
timber([1,.5,6.6],[15,12.5,9.4],'oak',true);
timber([.75,12.5,6.4],[15.25,13,9.6],'brass');
timber([.75,0,6.4],[15.25,.5,9.6],'iron');
for(const x of [3.75,12.25]){
 timber([x-.5,13,7.45],[x+.5,16,8.55],'iron');
 timber([x-1,13.25,7.25],[x+1,14,8.75],'brass');
 timber([x-1.25,15.25,7],[x+1.25,16,9],'iron');
}
for(const x of [1,14.6])timber([x,.5,6.25],[x+.4,12.5,9.75],'oak');
put('models/block/sign/frame',{ambientocclusion:false,textures:{oak:'minecraft:block/dark_oak_planks',brass:'minecraft:block/copper_block',iron:'minecraft:block/polished_blackstone',particle:'#board'},elements});
const variants={};
for(const name of names){
 const model='crownatlas:block/sign/'+name;
 put('models/block/sign/'+name,{parent:'crownatlas:block/sign/frame',textures:{board:model}});
 for(const axis of ['z','x'])variants['axis='+axis+',trade='+name]={model,y:axis==='z'?0:90};
}
put('blockstates/shop_board',{variants});
for(const locale of ['zh_cn','en_us']){
 const rel=path.join(root,'lang/'+locale+'.json');
 const data=JSON.parse(fs.readFileSync(rel,'utf8'));
 data['block.crownatlas.shop_board']=locale==='zh_cn'?'行会木招牌':'Hanging shop board';
 fs.writeFileSync(rel,JSON.stringify(data,null,2)+'\n');
}
