'use strict';
// Run on the shipped HTML with no browser, network access or dependencies.
const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs'),path=require('node:path');
const html=fs.readFileSync(process.argv[2],'utf8'),root=path.dirname(process.argv[2]);
assert(!/取船|橡木船|自行划船|临水放船|船桨|自划|\b(?:supplies|launch)_\d/.test(html),'outdated water travel instructions');
assert(html.includes('客运与驾驶尚未开放')&&html.includes('商船泊位'),'missing harbour status');
const dataset=html.match(/<script type="application\/json" id="records">([\s\S]+?)<\/script>/)[1];
const {towns,roads,water,ports,rowing,crossings,offing=[],shoals=[]}=JSON.parse(dataset),n=towns.length;
assert.equal(n,168);assert.equal(new Set(towns.map(t=>t[0])).size,n);
assert(towns.every(t=>/^[\u3400-\u9fff]{2,5}$/.test(t[0])), 'unlabelled settlement');
assert.equal(roads.length,239);assert.equal(ports.length,9);assert.equal(water.length,6);
const names=towns.map(t=>t[0]);
// The two former posts on the new bridge approaches no longer have
// dry foundations. Each king's road and cart road still has a sign.
assert.equal(roads.reduce((a,r)=>a+r[7].length,0),362);
assert.equal(roads.filter(r=>r[7].length>0).length,143);
const dir=fs.readFileSync(path.join(root,'directory.html'),'utf8');
for(const id in names)assert(dir.includes('{id:'+id+',name:"'+names[id]+'"'),names[id]);
for(const f of ['relief.jpg','sea-relief.jpg','valley-relief.jpg'])assert(fs.statSync(path.join(root,f)).size>30000,f);
const dist=Array.from({length:n},(_,a)=>Array.from({length:n},(_,b)=>a===b?0:Infinity));
for(const [a,b,kind,metres,dirA,dirB,points,posts] of roads){
 assert(metres>0&&dist[a][b]===Infinity);
 assert.equal(posts.length>0,kind===0||kind===1);
 assert(points.length>10&&points.length%2===0);
 assert(dirA>=0&&dirA<4&&dirB>=0&&dirB<4);
 for(const [x,z,left,dl,dr] of posts){
  assert(left===a||left===b);
  assert.equal(metres,dl+dr);
  assert(Math.min(dl,dr)>0);assert(Number.isInteger(x)&&Number.isInteger(z));
 }
 dist[a][b]=dist[b][a]=metres;
}
for(let k=0;k<n;k++)for(let a=0;a<n;a++)for(let b=0;b<n;b++)
 dist[a][b]=Math.min(dist[a][b],dist[a][k]+dist[k][b]);
for(const [i,[a,b,title,d,pts]] of water.entries()){
 assert(pts.length>120&&d>1000);
 if(i<3){assert.equal(a,-1);assert.equal(b,-1)}
 else{assert(a>=4&&b>=4&&a<9&&b<9);assert.equal(title,names[ports[a][0]]+'至'+names[ports[b][0]])}
}
const shots=fs.readFileSync(path.join(root,'coasts.html'),'utf8');
const {frames}=JSON.parse(shots.match(/<script type="application\/json" id="guide">([\s\S]+?)<\/script>/)[1]);
const keys=['under','boat_under','crest'];
assert.equal(crossings.length,11);
assert.equal(new Set(crossings.map(c=>c[6])).size,11);
const riverIds=[[],[],[]],bridged=new Map(),positions=[-1,-1,-1];
const roadKey=(a,b)=>a<b?a+'/'+b:b+'/'+a;
function projection(x,z,p){
 let error=Infinity,at=-1;
 for(let k=0;k<p.length-2;k+=2){
  const dx=p[k+2]-p[k],dz=p[k+3]-p[k+1],d=dx*dx+dz*dz;
  const u=d?Math.min(1,Math.max(0,((x-p[k])*dx+(z-p[k+1])*dz)/d)):0;
  const delta=Math.hypot(x-p[k]-dx*u,z-p[k+1]-dz*u);
  if(delta<error){error=delta;at=k/2+u}
 }
 assert(error<=1,'crossing outside surveyed line at '+x+','+z+' by '+error);
 return at;
}
for(const [i,c] of crossings.entries()){
 const [id,r,x,z,a,b,name,note]=c;
 assert.equal(c.length,8);assert(c.slice(0,6).every(Number.isInteger));
 assert.equal(id,i);assert.equal(r,i<4?0:i<8?1:2);
 assert(typeof name==='string'&&name.length&&typeof note==='string'&&note.length&&!/[<>&]/.test(name+note));
 const key=roadKey(a,b),road=roads.find(([u,v])=>roadKey(u,v)===key);
 assert(road&&!bridged.has(key));bridged.set(key,id);projection(x,z,road[6]);
 const station=projection(x,z,water[r][4]);
 assert(station>positions[r]);positions[r]=station;riverIds[r].push(id);
 for(const prefix of keys)assert.equal(frames.filter(f=>f.key===prefix+'_'+id).length,1,prefix+'_'+id);
}
function expected(legs){
 return Array.from(legs,l=>{
  if(l.kind===5){
   const ids=riverIds[l.source],p=water[l.source][4];
   return l.pts[0]===p[0]&&l.pts[1]===p[1]?ids:ids.slice().reverse();
  }
  const id=bridged.get(roadKey(l.from,l.to));
  return id===undefined?[]:[id];
 }).flat();
}
function assertItinerary(legs){
 assert.deepEqual(Array.from(context.api.stopsOn(legs),s=>s.row[0]),expected(legs));
}
class El{
 constructor(){this.children=[];this.attributes={};this.dataset={};this.clientWidth=920;this.clientHeight=531;this.offsetHeight=70;this.offsetTop=0;this.scrollTop=0}
 get firstChild(){return this.children[0]}
 replaceChildren(){this.children=[]}
 append(el){el.offsetTop=this.children.length*70;this.children.push(el)}
 setAttribute(k,v){this.attributes[k]=v}
 addEventListener(name,handler){this["on"+name]=handler}
}
const tags=Object.fromEntries([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>[m[1],new El()]));
tags.records.textContent=dataset;
const context={document:{getElementById:id=>tags[id],createElement:()=>new El()},window:new El(),location:{hash:'#land/0/158'},console};
// Bind built-ins once. VM context lookups on every projected vertex
// would dominate the checks across all screen sizes.
const builtin="'use strict';const {Math,Number,String,Set,Array,Object,JSON,isFinite}=globalThis;\n";
vm.runInNewContext(builtin+html.split('<script>')[1].split('</script>')[0]+'\nthis.api={sight:()=>sight,stopsOn,path,choose,read,draw,getLegs:()=>legs,rowingPath,course,choices,nodes};',context);
for(let a=0;a<n;a++)for(let b=0;b<n;b++)if(a!==b){
 const p=context.api.path(a,b);assertItinerary(p);
 assert(p.length&&p[0].from===a&&p.at(-1).to===b);
 assert.equal(p.reduce((s,l)=>s+l.length,0),dist[a][b]);
}
function valid(){
 assert(!/NaN|undefined|Infinity/.test(tags.map.innerHTML+tags.focus.innerHTML+tags.title.textContent));
 assert(tags.map.innerHTML.includes('<polyline'));
 assert(tags.map.innerHTML.includes('relief.jpg'));
}
function go(hash){context.location.hash=hash;context.api.read();valid()}
for(const w of [360,990]){
 tags.map.clientWidth=w;
 for(const [a,b] of [[0,1],[0,158],[10,157],[130,87],[105,6]]){
  go('#land/'+a+'/'+b);
  context.api.getLegs().forEach((l,i)=>{
   context.api.choose(i);valid();
   if(l.marks.length){context.api.choose(i,0);valid()}
   assert(tags.focus.innerHTML.includes('directory.html#town/'+l.to));
  });
  tags.all.onclick();valid();tags.fit.onclick();valid();
 }
 for(let j=0;j<water.length;j++)for(const reverse of [false,true]){
  go('#sea/'+j+(reverse?'/back':''));
  assert.equal(context.api.getLegs()[0].pts[0],reverse?water[j][4].at(-2):water[j][4][0]);
  for(let k=0;k<3;k++){context.api.choose(0,k);valid()}
 }
}
go('#land/0/158');tags.goal.value='';tags.land.onsubmit({preventDefault(){}});assert(tags.warning.textContent);
console.log(n+' settlements, '+roads.length+' roads, '+n*(n-1)+' directed routes, '+water.length+' water passages, '+ports.length+' quays.');
const exact=(x,z)=>String(x).replace('-','−')+' / '+String(z).replace('-','−');
const len=v=>v.toLocaleString('zh-CN')+' 格';
let directed=0,mCount=0;
for(const [a,b,k,dist,da,db,pts,posts] of roads){
 for(const rev of [false,true]){
  const u=rev?b:a,v=rev?a:b;
  context.location.hash='#land/'+u+'/'+v;context.api.read();
  const route=context.api.getLegs();
  assert.equal(route.length,1);
  context.api.choose(0);
  const p=route[0],out=rev?db:da,into=rev?da:db;
  assert.equal(p.outDir,out);assert.equal(p.inDir,into);
  const [x,z,X,Z]=rev?[pts.at(-2),pts.at(-1),pts[0],pts[1]]:[pts[0],pts[1],pts.at(-2),pts.at(-1)];
  assert(tags.focus.innerHTML.includes(names[u]+'东南西北'[out]+'侧出口　'+exact(x,z)));
  assert(tags.focus.innerHTML.includes('从'+'东南西北'[into]+'侧进入'+names[v]+'　'+exact(X,Z)));
  const boards=rev?posts.slice().reverse():posts;
  for(const [idx,[x,z,l,dl,dr]] of boards.entries()){
   const r=l===u?v:u;
   const button=tags.turns.children[idx+1].innerHTML;
   assert(button.includes('← '+names[l]+' '+len(dl)+'　'+names[r]+' '+len(dr)+' →'));
   assert(button.includes(exact(x,z)));mCount++;
  }
  directed++;
 }
}
console.log('Navigator direction checks='+directed+' sign pairs='+mCount);
const {nodes,choices,rowingPath,course}=context.api;
assert.equal(choices.length,15);assert.equal(nodes.length,29);assert.equal(rowing.length,45);
const stations=Array(nodes.length),matrix=Array.from({length:nodes.length},(_,i)=>Array.from({length:nodes.length},(_,j)=>i===j?0:Infinity));
const checkStation=(a,pt)=>{
 if(stations[a])assert.deepEqual(stations[a],pt);
 stations[a]=pt;
 assert(pt[0]>=-21420&&pt[0]<23460&&pt[1]>=-18615&&pt[1]<18615);
};
for(const [a,b,kind,key,coords] of rowing){
 const p=kind===5?water[key][4]:coords;
 checkStation(a,p.slice(0,2));checkStation(b,p.slice(-2));
 assert(p.length>=4&&p.length%2===0&&p.every(Number.isInteger));
 if(kind===6)assert(a>=24&&b>=24&&key>=3);
 if(kind===7)assert(a<=8&&Math.hypot(p[0]-ports[a][1],p[1]-ports[a][2])===2);
 let length=0;
 for(let i=2;i<p.length;i+=2)length+=Math.hypot(p[i]-p[i-2],p[i+1]-p[i-1]);
 matrix[a][b]=matrix[b][a]=Math.round(length);
}
for(let k=0;k<matrix.length;k++)for(let i=0;i<matrix.length;i++)for(let j=0;j<matrix.length;j++)
 matrix[i][j]=Math.min(matrix[i][j],matrix[i][k]+matrix[k][j]);
let trips=0,waypoints=0;
for(const a of choices)for(const b of choices)if(a!==b){
 const legs=rowingPath(a,b);assertItinerary(legs);
 assert.equal(legs.reduce((x,y)=>x+y.length,0),matrix[a][b]);
 assert.equal(legs[0].a,a);assert.equal(legs.at(-1).b,b);
 assert.equal(legs.filter(l=>l.kind===7).length,(a<9?1:0)+(b<9?1:0));
 if(a<4&&b<4)assert.equal(legs.length,3);
 for(const l of legs){
  const indices=course(l);
  assert(indices[0]===0&&indices.at(-1)===l.pts.length-2&&new Set(indices).size===indices.length);
  assert.deepEqual([...l.pts.slice(0,2)],stations[l.a]);assert.deepEqual([...l.pts.slice(-2)],stations[l.b]);
 }
 trips++;
}
for(const width of [320,1140]){
 tags.map.clientWidth=width;
 for(const [a,b] of [[0,1],[1,0],[0,5],[8,3],[1,23],[2,21],[4,8],[6,8],[19,23],[23,5],[8,23],[6,4]]){
  go('#lake/'+a+'/'+b);
  const leg=context.api.getLegs();
  assert(tags.focus.innerHTML.includes('coasts.html#'));
  assert.equal(tags.title.textContent,nodes[a]+' 至 '+nodes[b]);
  for(let i=0;i<leg.length;i++){
   context.api.choose(i);valid();
   const positions=course(leg[i]);
   assert.equal(tags.turns.children.length,leg.length+positions.length);
   for(const k of [0,1,positions.length-1]){
    context.api.choose(i,k);valid();waypoints++;
    assert(tags.map.innerHTML.includes('data-id="'+i+'/'+k+'"'));
   }
  }
  tags.all.onclick();valid();tags.fit.onclick();valid();
 }
}
go('#lake/0/1');
tags.landfall.value='0';tags.lake.onsubmit({preventDefault(){}});assert(tags.warning.textContent);
console.log(trips+' waterway reference routes, '+waypoints+' waypoint views, all lines joined.');

// Check rendered arch controls in both directions. Narrow layouts include
// the minimum SVG viewport and the chart inside a 320px-wide phone.
let focuses=0;
function crossButtons(ids,labels){
 assert.equal(tags.crossings.hidden,ids.length===0);
 const buttons=tags.crossings.children;
 assert.equal(buttons.length,ids.length);
 const locations=[];
 ids.forEach((id,k)=>{
  const [,,x,z,,,name]=crossings[id];
  const button=buttons[k];assert(button.innerHTML.includes(name));assert.equal(button.title,exact(x,z));
  const needle='data-cross="'+k+'"';
  const pin=tags.map.innerHTML.split(needle)[1];
  assert(pin&&pin.startsWith(' aria-label="'+name+'"'),needle+' '+name+' '+context.location.hash);
  if(labels)assert(pin.includes('>'+name+'</text>'),name+' '+context.location.hash+' width='+tags.map.clientWidth);
  const [,px,py]=pin.match(/translate\((\d+) (\d+)\)/);
  assert(+px>=14&&+py>=14&&+px<=tags.map.clientWidth-14&&+py<=tags.map.clientHeight-14);
  for(const [u,v] of locations)assert(Math.hypot(px-u,py-v)>=26);
  locations.push([+px,+py]);
 });
}
function focused(k,id){
 const [,,x,z,,,name,note]=crossings[id];
 const info=tags.focus.innerHTML;
 assert(info.includes(name)&&info.includes(note)&&info.includes(exact(x,z)));
 for(const prefix of keys)assert(info.includes('href="coasts.html#'+prefix+'_'+id+'"'));
 assert.equal(tags.crossings.children[k].attributes['aria-pressed'],'true');
 const pin=tags.map.innerHTML.split('data-cross="'+k+'"')[1];
 assert(pin&&pin.includes('translate('+Math.round(tags.map.clientWidth/2)+' '+Math.round(tags.map.clientHeight/2)+')'));
 valid();focuses++;
}
function tap(k,id,keyboard=false){
 const event={key:'Enter',preventDefault(){},target:{closest:()=>({dataset:{cross:String(k)}})}};
 if(keyboard)tags.map.onkeydown(event);else tags.map.onclick(event);
 focused(k,id);
}
for(const [w,h] of [[260,280],[290,355],[990,531]]){
 tags.map.clientWidth=w;tags.map.clientHeight=h;
 for(const a of choices)for(const b of choices)if(a!==b){
  go('#lake/'+a+'/'+b);crossButtons(expected(context.api.getLegs()),false);
 }
 for(const [a,b] of [[0,154],[18,121],[18,132],[18,143]]){
  go('#land/'+a+'/'+b);crossButtons(expected(context.api.getLegs()),false);
 }
 for(let r=0;r<6;r++)for(const back of [false,true]){
  go('#sea/'+r+(back?'/back':''));
  const order=(riverIds[r]||[]).slice();if(back)order.reverse();
  crossButtons(order,true);
  for(const [k,id] of order.entries()){
   tags.crossings.children[k].onclick();focused(k,id);
   tags.fit.onclick();tap(k,id,back);tags.fit.onclick();
   assert(!tags.focus.innerHTML.includes('coasts.html#under_'));
  }
  if(r<3){
   const lo=18+r,hi=21+r;
   go('#lake/'+(back?hi:lo)+'/'+(back?lo:hi));crossButtons(order,true);
   for(const [k,id] of order.entries()){tap(k,id);tags.fit.onclick()}
  }
 }
 for(const [id,,,,a,b] of crossings)for(const back of [false,true]){
  go('#land/'+(back?b:a)+'/'+(back?a:b));
  crossButtons([id],false);tap(0,id,back);
  context.api.choose(0);assert(tags.focus.innerHTML.includes('directory.html#town/'));
 }
}
go('#lake/0/1');crossButtons([],false);go('#land/0/1');crossButtons(expected(context.api.getLegs()),false);
console.log(crossings.length+' road/river crossings, '+keys.length*crossings.length+' photo anchors, '+focuses+' bridge selections.');

// The guide follows a surveyed line in both directions, including shared
// harbour reaches. Compute the expected side from east/south unit vectors.
assert.equal(new Set(offing.map(v=>v[0])).size,offing.length);
for(const row of offing){
 const [id,x,z,name,note]=row;
 assert(row.length===5&&row.slice(0,3).every(Number.isInteger)&&id>=0);
 assert(typeof name==='string'&&name.length&&typeof note==='string'&&note.length&&!/[<>&]/.test(name+note));
 assert.equal(frames.filter(v=>v.key==='offing_'+id).length,1,'offing_'+id);
}
function stationsOn(p,rows=offing,limit=130){
 const seen=[];
 for(const row of rows){
  const [,x,z]=row;
  let closest=Infinity,at=0,side=0,sum=0;
  for(let k=2;k<p.length;k+=2){
   const a=p[k-2],b=p[k-1],distance=Math.hypot(p[k]-a,p[k+1]-b);
   if(!distance)continue;
   const east=(p[k]-a)/distance,south=(p[k+1]-b)/distance;
   const run=(x-a)*east+(z-b)*south,across=(z-b)*east-(x-a)*south;
   const step=Math.max(0,Math.min(run,distance)),error=Math.hypot(run-step,across);
   if(error<closest-1e-8){
    closest=error;at=sum+step;side=Math.abs(across)<1e-8?0:Math.sign(across);
   }
   sum+=distance;
  }
  if(closest<=limit+1e-8)seen.push({row,at,side,sum});
 }
 return seen.sort((a,b)=>a.at-b.at||a.row[0]-b.row[0]);
}
const sample=water.map(w=>stationsOn(w[4]));
let visits=0;
for(const [width,height] of [[260,280],[290,355],[990,531]]){
 tags.map.clientWidth=width;tags.map.clientHeight=height;
 for(let j=0;j<water.length;j++){
  go('#sea/'+j);
  assert.equal(tags.shoreTabs.hidden,!sample[j].length);
  assert(tags.sights.hidden&&!tags.map.innerHTML.includes('data-offing='));
  if(!sample[j].length)continue;
  tags.shoreTab.onclick();
  for(const back of [false,true]){
   const order=back?sample[j].slice().reverse():sample[j];
   if(back){
    // Turning back with a landmark selected keeps it in view.
    go('#sea/'+j+'/back');
    assert.equal(context.api.sight().row[0],order[0].row[0]);
   }
   assert(tags.turns.hidden&&tags.crossings.hidden&&!tags.sights.hidden);
   assert.equal(tags.sights.children.length,order.length);
   for(const [k,{row,at,side,sum}] of order.entries()){
    const [id,x,z,name,note]=row,arm=back?-side:side,button=tags.sights.children[k];
    button.onclick();valid();visits++;
    const view=context.api.sight();
    assert(view.row[0]===id&&view.side===arm);
    assert(Math.abs(view.at-(back?sum-at:at))<=1.001);
    let length=0;
    for(let i=2;i<view.line.length;i+=2)length+=Math.hypot(view.line[i]-view.line[i-2],view.line[i+1]-view.line[i-1]);
    assert(Math.abs(length-(Math.min(300,at)+Math.min(300,sum-at)))<1e-5);
    for(const field of [name,len(Math.round(view.at)),arm>0?'右舷':arm<0?'左舷':'航道中线']){
     assert(button.innerHTML.includes(field)&&tags.focus.innerHTML.includes(field));
    }
    assert(tags.focus.innerHTML.includes(note)&&tags.focus.innerHTML.includes(exact(x,z)));
    assert(tags.focus.innerHTML.includes('href="coasts.html#offing_'+id+'"'));
    assert.equal(button.attributes['aria-pressed'],'true');
    const svg=tags.map.innerHTML;
    assert(!svg.includes('data-cross=')&&!svg.includes('data-id='));
    assert.equal(svg.split('data-offing=').length,2);
    assert(svg.includes('data-offing="'+id+'"')&&svg.includes(' rotate('));
   }
  }
  tags.voyageTab.onclick();valid();assert(!tags.turns.hidden&&tags.sights.hidden);
  assert(!tags.map.innerHTML.includes('data-offing='));
  if(j<3){crossButtons([...riverIds[j]].reverse(),true);tap(0,riverIds[j].at(-1))}
 }
}
for(const hash of ['#land/159/166','#lake/21/18']){
 go(hash);assert(tags.shoreTabs.hidden&&tags.sights.hidden);
 assert(!tags.map.innerHTML.includes('data-offing='));
 if(hash.startsWith('#lake')){context.api.choose(0);assert(tags.focus.innerHTML.includes('itinerary.html#sea/0/back'))}
}
const shown=new Set(sample.flat().map(t=>t.row[0]));
console.log(shown.size+'/'+offing.length+' offing landmarks, passages='+sample.map(s=>s.length).join('/')+', '+visits+' directional views.');
assert.equal(shown.size,offing.length,'Offing mark outside the sailed lines');
const offingLinks=frames.filter(f=>f.near&&f.key.startsWith('offing_'));
assert.equal(offingLinks.length,offing.length);
for(const item of offingLinks){
 const [,course,mark,id]=item.link.split('/');
 assert.equal(mark,'mark');
 for(const prefix of ['mark','back']){
  go('#sea/'+course+'/'+prefix+'/'+id);valid();
  assert.equal(context.api.sight().row[0],+id,'Landmark link '+id);
  assert(tags.focus.innerHTML.includes('coasts.html#'+item.key));
 }
}
for(const id of Array.from({length:9},(_,i)=>i)){
 go('#lake/'+((id+1)%9)+'/'+id);
 const route=context.api.getLegs();
 context.api.choose(route.length-1);valid();
 assert(tags.focus.innerHTML.includes('商船泊位')&&tags.focus.innerHTML.includes('coasts.html#slip_'+id),'landing '+id);
}

// A shallow-water point is selected by the actual polyline, not restricted
// to the recommended pair used for the field guide's return link.
const shoreShots=frames.filter(f=>/^shoal_\d+$/.test(f.key));
assert.equal(shoreShots.length,shoals.length);
if(shoals.length){
 assert.equal(shoals.length,8);
 for(const [i,row] of shoals.entries()){
  const [id,x,z,name,note,a,b]=row;
  assert(row.length===7&&[id,x,z,a,b].every(Number.isInteger)&&id===i+1);
  assert(name&&note&&!/[<>&]/.test(name+note));
  assert(choices.includes(a)&&choices.includes(b)&&a!==b);
  const entry=shoreShots.find(f=>f.key==='shoal_'+id);
  assert.equal(entry?.link,'lake/'+a+'/'+b+'/'+id);
  go('#'+entry.link);assert.equal(context.api.sight()?.row[0],id);
 }
}
function metresOf(points){
 let sum=0;
 for(let k=2;k<points.length;k+=2)sum+=Math.hypot(points[k]-points[k-2],points[k+1]-points[k-1]);
 return sum;
}
function lakeStops(trip){
 let start=0;const result=[];
 for(const leg of trip){
  if(leg.kind===8)for(const v of stationsOn(leg.pts,shoals,135))result.push({...v,start});
  start+=metresOf(leg.pts);
 }
 return result;
}
let lakeTrips=0,lakeMarks=0,lakeViewsChecked=0;
for(const [width,height] of [[260,280],[990,531]]){
 tags.map.clientWidth=width;tags.map.clientHeight=height;
 for(const a of choices)for(const b of choices)if(a!==b){
  const trip='lake/'+a+'/'+b;
  go('#'+trip);const list=lakeStops(context.api.getLegs());
  assert.equal(tags.shoreTabs.hidden,!list.length,trip);
  assert.equal(tags.sights.children.length,list.length,trip);
  assert(tags.sights.hidden&&!tags.map.innerHTML.includes('data-shoal='));
  if(!list.length)continue;
  if(width===260){lakeTrips++;lakeMarks+=list.length}
  tags.shoreTab.onclick();
  assert(tags.turns.hidden&&tags.crossings.hidden&&!tags.sights.hidden);
  for(const [k,{row,at,sum,side,start}] of list.entries()){
   const [id,x,z,name,note]=row,button=tags.sights.children[k],arm=side>0?'右舷':side<0?'左舷':'航道中线';
   button.onclick();valid();lakeViewsChecked++;
   const hit=context.api.sight(),svg=tags.map.innerHTML;
   assert(hit.row[0]===id&&hit.side===side&&Math.abs(hit.at-at-start)<1e-5,trip+' #'+id);
   assert(Math.abs(metresOf(hit.line)-Math.min(300,at)-Math.min(300,sum-at))<1e-5);
   for(const text of [name,arm,len(Math.round(at+start))]){
    assert(button.innerHTML.includes(text)&&tags.focus.innerHTML.includes(text),trip+' '+text);
   }
   assert(tags.focus.innerHTML.includes(note)&&tags.focus.innerHTML.includes(exact(x,z)));
   assert(tags.focus.innerHTML.includes('href="coasts.html#shoal_'+id+'"'));
   assert(svg.includes('data-shoal="'+id+'"')&&svg.includes(' rotate('));
   assert(!/data-(?:cross|offing|id)=/.test(svg));
   assert.equal(svg.split('stroke-width="8"').length,2,'one highlighted reach');
   if(width===260){
    tags.swapOar.onclick();
    const back='lake/'+b+'/'+a+'/'+id;
    assert.equal(context.location.hash.replace(/^#/,''),back);
    go('#'+back);
    const reverse=context.api.sight();
    assert(reverse.row[0]===id&&reverse.side===-side);
    assert.equal(reverse.line.length,hit.line.length);
    for(let k=0;k<hit.line.length;k+=2){
     const v=hit.line.length-2-k;
     assert(reverse.line[v]===hit.line[k]&&reverse.line[v+1]===hit.line[k+1]);
    }
    go('#'+trip+'/'+id);assert.equal(context.api.sight().row[0],id);
   }
  }
  tags.voyageTab.onclick();assert(!tags.turns.hidden&&tags.sights.hidden);
  assert(!tags.map.innerHTML.includes('data-shoal='));
 }
}
go('#lake/0/1/999');assert.equal(context.api.sight(),null);
go('#lake/21/18/1');assert.equal(context.api.sight(),null);
console.log(lakeTrips+' waterways with shoals, '+lakeMarks+' sightings, '+lakeViewsChecked+' checked lake views.');
