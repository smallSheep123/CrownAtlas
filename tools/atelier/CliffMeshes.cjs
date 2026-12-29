// Offline compiler. A 3D unit cube intersected by two triangles per column.
// All facets stop at block boundaries. Rotations share the same OBJ file.
'use strict';
const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const materials={stone:'石块',andesite:'安山岩',tuff:'凝灰岩',cobbled_deepslate:'深板岩圆石',
  red_sandstone:'红砂岩',orange_terracotta:'橙陶',terracotta:'陶瓦',calcite:'方解石'};
const bindings=Object.fromEntries(Object.keys(materials).map(s=>[s,require('./StreetBindings.json').bindings[s]]));
assert(Object.values(bindings).every(Boolean));
const lerp=(a,b,t)=>a.map((x,i)=>x+(b[i]-x)*t);
const cross=([a,b,c],[d,e,f])=>[b*f-c*e,c*d-a*f,a*e-b*d];
const sub=(a,b)=>a.map((x,i)=>x-b[i]);
const dot=(a,b)=>a.reduce((r,x,i)=>r+x*b[i],0);
const eps=1e-7;
const same=(a,b)=>Math.hypot(...sub(a,b))<eps;
function clip(p,y,sign){
  let out=[];
  for(let i=0;i<p.length;i++){
    const a=p[i],b=p[(i+1)%p.length];
    if((a[1]-y)*sign>=0)out.push(a);
    if((a[1]-y)*(b[1]-y)<0)out.push(lerp(a,b,(y-a[1])/(b[1]-a[1])));
  }
  return out;
}
const fixed=x=>String(+x.toFixed(7));
function slice(corners,j){
  const vertices=[[0,0],[1,0],[1,1],[0,1]].map(([x,z],i)=>[x,corners[i]-j,z]);
  const [a,b,c,d]=corners;
  const ac=Math.abs(a-c),bd=Math.abs(b-d);
  const tris=(Math.max(...corners)===1?ac>bd:ac<bd)?[[0,3,2],[0,2,1]]:[[0,3,1],[1,3,2]];
  let lines=['mtllib rock.mtl','o cliff'],idx=0,volume=0,slope=0;
  const flux=[0,0,0];
  function face(poly){
    let p=poly.filter((v,i)=>!poly.slice(0,i).some(w=>same(v,w)));
    if(p.length<3)return;
    if(p.length>4){for(let i=1;i+1<p.length;i++)face([p[0],p[i],p[i+1]]);return;}
    const normal=cross(sub(p[1],p[0]),sub(p[2],p[0]));
    assert(Math.hypot(...normal)>eps,'degenerate face');
    let [nx,ny,nz]=normal.map(Math.abs);
    if(ny>eps&&nx+nz>eps){assert(normal[1]>0);slope++;}
    for(let i=1;i+1<p.length;i++){
      const v=cross(sub(p[i],p[0]),sub(p[i+1],p[0]));
      assert(dot(v,normal)>0,'wrong winding');
      for(let k=0;k<3;k++)flux[k]+=v[k]/2;
      volume+=dot(p[0],v)/6;
    }
    // Vanilla side shading abruptly changes at 45 degrees. Let the
    // inclination govern diffuse reflectance on the exposed rock instead.
    // Sun, lamps and ambient occlusion are still sampled by the game.
    const up=normal[1]/Math.hypot(...normal);
    const shade=Math.round(100*(up>eps?.746+.245*up:up< -eps?.53:.72));
    lines.push('usemtl face'+shade);
    let ids=[];
    for(const [x,y,z] of p){
      assert(Math.min(x,y,z)>=-eps&&Math.max(x,y,z)<=1+eps);
      const uv=ny>=Math.max(nx,nz)?[x,z]:nx>nz?[z,1-y]:[x,1-y];
      lines.push('v '+[x,y,z].map(fixed).join(' '),'vt '+uv.map(fixed).join(' '));
      idx++;ids.push(idx+'/'+idx);
    }
    lines.push('f '+ids.join(' '));
  }
  for(const tri of tris){
    const raw=tri.map(i=>vertices[i]);
    const above=clip(raw,0,1);
    face(clip(above,1,-1));
    face(clip(raw,1,1).map(([x,y,z])=>[x,1,z]));
    face(above.map(([x,y,z])=>[x,0,z]).reverse());
  }
  for(let i=0;i<4;i++){
    const a=vertices[i],b=vertices[(i+3)%4];
    if(Math.max(a[1],b[1])<=0)continue;
    const t=y=>(y-a[1])/(b[1]-a[1]);
    const left=a[1]<0?t(0):0,right=b[1]<0?t(0):1;
    const at=(u,h)=>{let p=lerp(a,b,u);p[1]=h??Math.min(1,p[1]);return p;};
    let side=[at(left,0),at(right,0),at(right)];
    if((a[1]-1)*(b[1]-1)<0)side.push(at(t(1)));
    side.push(at(left));face(side);
  }
  assert(Math.hypot(...flux)<eps&&volume>0&&volume<1&&slope>0,'unsealed layer '+corners+' #'+j);
  return {obj:lines.join('\n')+'\n',volume,tris};
}
const meshes=[],variants=[],codes=new Map();
const turn=([a,b,c,d])=>[d,a,b,c];
for(let a=0;a<=5;a++)for(let b=0;b<=5;b++)for(let c=0;c<=5;c++)for(let d=0;d<=5;d++){
  const p=[a,b,c,d],size=Math.max(...p);
  if(size===0||Math.min(...p)>0||Math.abs(a+c-b-d)>1)continue;
  let total=0;
  for(let j=0;j<size;j++){
    const {obj,volume,tris}=slice(p,j);
    total+=volume;
    let k=codes.get(p.join('')+j);
    if(k==null){
      k=4*meshes.length;meshes.push(obj);
      let rotated=p;
      for(let r=0;r<4;r++,rotated=turn(rotated))codes.set(rotated.join('')+j,k+r);
    }
    variants.push(k);
    if(j===size-1)assert(Math.abs(total-tris.flat().reduce((s,i)=>s+p[i],0)/6)<eps,'volume mismatch');
  }
}
assert.equal(meshes.length,165);
assert.equal(variants.length,660);
const write=(file,data)=>fs.writeFileSync(file,JSON.stringify(data,null,2)+'\n');
const values=new Set(meshes.flatMap(obj=>Array.from(obj.matchAll(/usemtl face(\d+)/g),m=>Number(m[1]))));
const material=Array.from(values).sort((a,b)=>a-b).map(n=>
  'newmtl face'+n+'\nKd '+[n/100,n/100,n/100].join(' ')+'\nmap_Kd #stone\n').join('');
write(path.join(__dirname,'CliffMeshes.json'),{bindings,variants,material,meshes});
for(const lang of ['zh_cn','en_us']){
  const file=path.resolve(__dirname,'../../src/main/resources/assets/crownatlas/lang/'+lang+'.json');
  const json=JSON.parse(fs.readFileSync(file,'utf8'));
  for(const [s,name] of Object.entries(materials))
    json['block.crownatlas.cliff_'+s]=lang==='zh_cn'?name+'岩坡':'Exposed '+s.replaceAll('_',' ')+' face';
  write(file,json);
}
console.log('Rock',meshes.length,'sealed meshes',variants.length,'cuts',Object.keys(bindings).length,'finishes');
