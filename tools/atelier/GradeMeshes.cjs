// Shared mesh library for sloping city streets. No client mesh generation.
const fs=require('fs'),path=require('path');
const root=path.resolve(__dirname,'../../src/main/resources/assets/crownatlas');
const materials={
 andesite:'安山岩',stone_bricks:'石砖',bricks:'红砖',polished_andesite:'磨制安山岩',cobblestone:'圆石',
 mud_bricks:'泥砖',packed_mud:'泥坯',polished_diorite:'磨制闪长岩',polished_granite:'磨制花岗岩',
 spruce_planks:'云杉木',dark_oak_planks:'深色橡木',oak_planks:'橡木',deepslate_bricks:'深板岩砖',
 cobbled_deepslate:'深板岩圆石',sandstone:'砂岩',smooth_sandstone:'平滑砂岩',cut_sandstone:'切制砂岩',
 red_sandstone:'红砂岩',gravel:'砂砾',coarse_dirt:'砂土',rooted_dirt:'缠根泥土',stone:'石块',
 tuff:'凝灰岩',mossy_stone_bricks:'苔石砖',moss_block:'青苔',grass_block:'草地',
 podzol:'灰化土',snow_block:'积雪',calcite:'方解石',terracotta:'陶瓦',orange_terracotta:'橙陶',sand:'黄沙',dirt:'土',clay:'黏土'
};
function write(file,data){
  const p=path.join(root,file);fs.mkdirSync(path.dirname(p),{recursive:true});
  fs.writeFileSync(p,(typeof data==='string'?data:JSON.stringify(data))+'\n');
}
const lib='models/block/street/';
write(lib+'paving.mtl','newmtl street\nKd 1 1 1\nmap_Kd #stone\nnewmtl bank\nKd 0.92 0.92 0.92\nmap_Kd #stone\nnewmtl edge\nKd 0.72 0.72 0.72\nmap_Kd #stone');
const profiles=[null];
for(let band=0;band<2;band++)for(let mask=1;mask<15;mask++)
  profiles.push([0,1,2,3].map(i=>(band+1-((mask>>i)&1))*.5));
for(let band=0;band<2;band++)for(let n=1;n<80;n++){
  const drops=[0,1,2,3].map(i=>Math.floor(n/3**i)%3);
  if(drops.includes(1))profiles.push(drops.map(d=>(band+1)*.5-d*.25));
}
for(let mask=1;mask<15;mask++){
  const row=[0,1,2,3].map(i=>1-((mask>>i)&1));
  const sum=row.reduce((a,b)=>a+b);
  if(sum===1||sum===3){
    const tip=row.indexOf(sum===1?1:0);
    row[(tip+1)%4]=row[(tip+3)%4]=.5;
    if(row[0]+row[2]!==row[1]+row[3])throw Error('Non-planar cliff');
  }
  profiles.push(row);
}
if(profiles.length!==173)throw Error('Profile count');
const codes=Array.from({length:172},(_,i)=>i+1);
for(const code of codes){
  let lines=['mtllib paving.mtl','o street','usemtl street'],count=0;
  function face(v){
    let indices=[];
    for(let [x,y,z,u,w] of v){
      lines.push('v '+[x,y,z].join(' '),'vt '+u+' '+w);
      count++;indices.push(count+'/'+count);
    }
    lines.push('f '+indices.join(' '));
  }
  let pts=[[0,0],[1,0],[1,1],[0,1]].map(([x,z],i)=>[x,profiles[code][i],z,x,z]);
  let centre=[.5,pts.reduce((a,p)=>a+p[1],0)*.25,.5,.5,.5];
  for(let i=0;i<4;i++){
    const a=pts[i],b=pts[(i+1)%4];
    if(code>158)lines.push('usemtl bank');
    face([a,centre,b]);
    // Cull empty sides. Avoid degenerate triangles and their bad normals.
    if(!a[1]&&!b[1])continue;
    let side=[[a[0],a[1],a[2],0,1-a[1]],[b[0],b[1],b[2],1,1-b[1]]];
    if(b[1])side.push([b[0],0,b[2],1,1]);
    if(a[1])side.push([a[0],0,a[2],0,1]);
    if(code>158)lines.push('usemtl edge');
    face(side);
  }
  if(code>158)lines.push('usemtl edge');
  face(pts.map(([x,y,z])=>[x,0,z,x,z]));
  write(lib+code+'.obj',lines.join('\n'));
}
const bindings={};
for(const name of Object.keys(materials)){
  const variants={};
  const source='minecraft:block/'+({smooth_sandstone:'sandstone_top',cut_sandstone:'sandstone_top',
       sandstone:'sandstone_top',red_sandstone:'red_sandstone_top',grass_block:'grass_block_top',
       snow_block:'snow',podzol:'podzol_top'}[name]??name);
  bindings[name]=source;
  // Keep surface UV axes identical across neighbouring blocks. Rotating
  // a single plank material at every bend creates cross-grain seams.
  for(let code of codes){
    let id=name+'_'+code;
    variants['cut='+code]={model:'crownatlas:block/street/'+id};
  }
  write('blockstates/pave_'+name+'.json',{variants});
}
// Gradle expands the small binding table for the client. Source control
// only carries the 172 shared meshes, each blockstate, and these sprites.
fs.writeFileSync(path.join(__dirname,'StreetBindings.json'),JSON.stringify({cuts:codes.length,bindings},null,2)+'\n');
for(const lang of ['en_us','zh_cn']){
  const p='lang/'+lang+'.json',data=JSON.parse(fs.readFileSync(path.join(root,p),'utf8'));
  for(const [name,zh] of Object.entries(materials))data['block.crownatlas.pave_'+name]=
     lang==='zh_cn'?zh+'坡道':'Sloping '+name.replaceAll('_',' ')+' path';
  write(p,JSON.stringify(data,null,2));
}
console.log('Paving',Object.keys(materials).length,'finishes',codes.length,'sections');
