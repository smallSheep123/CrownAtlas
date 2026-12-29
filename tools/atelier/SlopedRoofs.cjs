// Five cross sections, four directions and ten finishes. Static meshes only.
// NORTH is the high edge. Coordinates stay inside one real block.
const fs=require('fs'),path=require('path');
const root=path.resolve(__dirname,'../../src/main/resources/assets/crownatlas');
const finishes={
  brick:['bricks','赤陶鱼鳞瓦','Fired Clay'],
  sienna:['red_sandstone_top','赭石瓦','Sienna'],
  spruce:['spruce_planks','云杉木瓦','Spruce'],
  oak:['dark_oak_planks','深色橡木瓦','Dark Oak'],
  black:['polished_blackstone_bricks','黑石板瓦','Blackstone'],
  slate:['deepslate_tiles','青灰板瓦','Deep Slate'],
  verdigris:['oxidized_cut_copper','铜绿屋面','Verdigris'],
  copper:['weathered_cut_copper','斑驳铜屋面','Weathered Copper'],
  sand:['sandstone_top','砂岩檐瓦','Sandstone'],
  straw:['bamboo_mosaic','麦秸屋面','Straw']
};
// [depth, height], clockwise when viewed from the west.
const sections={
  pitch:[[0,0],[0,1],[1,0]],
  low:[[0,0],[0,.5],[1,0]],
  high:[[0,0],[0,1],[1,.5],[1,0]],
  toe:[[0,0],[0,1],[.5,1],[1,0]],
  tip:[[0,0],[0,1],[.5,0]]
};
function write(file,data){
  const p=path.join(root,file);fs.mkdirSync(path.dirname(p),{recursive:true});
  fs.writeFileSync(p,(typeof data==='string'?data:JSON.stringify(data,null,2))+'\n');
}
write('models/block/roof.mtl','newmtl cap\nKd 1 1 1\nmap_Kd #cover\n\nnewmtl edge\nKd 1 1 1\nmap_Kd #cheek');
for(const [tag,points] of Object.entries(sections)){
  let lines=['mtllib roof.mtl','o roof'],slot=0;
  function face(key,vertices){
    let refs=[];
    lines.push('usemtl '+key);
    for(const [x,y,z,u,v] of vertices){
      lines.push('v '+[x,y,z].join(' '),'vt '+u+' '+v);
      slot++;
      refs.push(slot+'/'+slot);
    }
    lines.push('f '+refs.join(' '));
  }
  for(let i=0;i<points.length;i++){
    const [z,y]=points[i], [k,h]=points[(i+1)%points.length];
    let top=k>z;
    face(top?'cap':'edge',[[0,y,z,0,top?z:k<z?z:1-y],[0,h,k,0,top?k:k<z?k:1-h],
                            [1,h,k,1,top?k:k<z?k:1-h],[1,y,z,1,top?z:k<z?z:1-y]]);
  }
  face('edge',points.map(([z,y])=>[1,y,z,z,1-y]));
  face('edge',[...points].reverse().map(([z,y])=>[0,y,z,1-z,1-y]));
  write('models/block/roof_'+tag+'.obj',lines.join('\n'));
}
for(const [name,[texture,zh,en]] of Object.entries(finishes)){
  let variants={};
  for(const profile of Object.keys(sections)){
    const model='roof_'+name+'_'+profile;
    write('models/block/'+model+'.json',{
        loader:'forge:obj', model:'crownatlas:models/block/roof_'+profile+'.obj',
        automatic_culling:true,shade_quads:true,flip_v:false,emissive_ambient:false,
        textures:{cover:'minecraft:block/'+texture,cheek:'minecraft:block/'+texture,particle:'minecraft:block/'+texture}});
    for(const [i,facing] of ['north','east','south','west'].entries())
       variants['facing='+facing+',profile='+profile]={model:'crownatlas:block/'+model,y:i*90};
  }
  write('blockstates/roof_'+name+'.json',{variants});
}
for(const lang of ['en_us','zh_cn']){
  const p='lang/'+lang+'.json',data=JSON.parse(fs.readFileSync(path.join(root,p),'utf8'));
  for(const [name,[texture,zh,en]] of Object.entries(finishes))
     data['block.crownatlas.roof_'+name]=lang==='zh_cn'?zh:en+' Roofing';
  write(p,data);
}
