'use strict';
const path=require('node:path'),fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const [base='release/0.6.3',flag]=process.argv.slice(2);
const html=fs.readFileSync(path.join(base,'coasts.html'),'utf8');
const json=html.match(/<script type="application\/json" id="guide">([\s\S]+?)<\/script>/)[1];
const {groups,frames,titles,hint}=JSON.parse(json);
const route=fs.readFileSync(path.join(base,'itinerary.html'),'utf8');
const {towns,roads,water,ports}=JSON.parse(route.match(/<script type="application\/json" id="records">([\s\S]+?)<\/script>/)[1]);
assert.equal(groups.length,12);assert.equal(frames.length,233);assert.equal(titles.length,9);
assert.equal(new Set(frames.map(t=>t.key)).size,frames.length);
class El{
 constructor(tagName='div'){
  this.tagName=tagName.toUpperCase();this.children=[];this.clientWidth=710;this.offsetLeft=6;this.offsetWidth=164;this.scrollLeft=0;
  this.style={setProperty(k,v){this[k]=v}};
 }
 append(...nodes){for(const n of nodes){n.offsetLeft=this.children.length*182;this.children.push(n)}}
 setAttribute(k,v){this[k]=v}
 replaceChildren(){this.children=[]}
 addEventListener(k,v){this[k]=v}
 focus(){this.focused=true}
}
const dom=Object.fromEntries([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>[m[1],new El()]));
dom.guide.textContent=json;dom.compare.value=45;
const context={location:{hash:''},document:{getElementById:id=>dom[id],createElement:t=>new El(t)},window:new El()};
vm.runInNewContext(html.split('<script>')[1].split('</script>')[0]+'\nthis.api={go,read,shift,scene};',context);
const {go,read,shift,scene}=context.api;
const photos=new Set();
function photo(key){
 const name='photos/'+key+'.jpg';
 photos.add(name);
 if(flag==='--preview')return;
 const jpg=fs.readFileSync(path.join(base,name));
 assert(jpg.length>3000&&jpg[0]===255&&jpg[1]===216&&jpg.at(-1)===217,name);
}
function valid(){
 for(const field of ['title','pos','desc','route','counter','tip']){
  assert(dom[field].textContent&&!/(undefined|NaN|null|Infinity|@RECORDS@)/.test(dom[field].textContent),field);
 }
}
const activate=hash=>{context.location.hash=hash;read();valid()};
let matched=0,walks=0,boats=0;
for(const item of frames){
 assert(!/^(fork|supplies|launch)_/.test(item.key),'retired departure view '+item.key);
 assert(!/取船|划船|领船|自行下水|船桨|原版船|放船/.test(item.title+item.desc),'obsolete instructions '+item.key);
 const {key,group,link,at,end,port,slip}=item;
 activate('#'+key);scene('new');valid();
 assert(item.desc.length>10&&item.desc.endsWith('。'),key);
 assert.equal(dom.title.textContent,item.title);
 assert.equal(dom.select.value,key);assert.equal(dom.now.src,'photos/'+key+'.jpg');
 assert.equal(dom.route.href,'itinerary.html#'+link);
 assert(at.every(Number.isInteger));
 photo(key);
 const thumb=dom.strip.children.find(t=>t['aria-pressed']==='true').children[0];
 assert.equal(thumb.src,'thumb/'+key+'.jpg');assert.equal(thumb.loading,'lazy');
 if(flag!=='--preview'){
  const jpg=fs.readFileSync(path.join(base,thumb.src));
  assert(jpg.length>700&&jpg[0]===255&&jpg[1]===216&&jpg.at(-1)===217,key+' thumb');
 }
 const [mode,from,to]=link.split('/');
 if(mode==='land'){
  const r=roads.find(r=>r[0]===+from&&r[1]===+to);assert(r,link);
  if(item.legend)assert(r[7].some(([x,z,id,l,t])=>key==='mile_'+x+'_'+z&&item.legend.includes(towns[id][0]+' '+l+' 格')&&item.legend.includes(t+' 格')),key);
 }else if(mode==='lake'){
  assert([0,1,2,3].includes(+from)&&[0,1,2,3,20].includes(+to)&&from!==to);
 }else assert(mode==='sea'&&+from<water.length);
 if(item.paired){
  matched++;photo('priortrip_'+key);
  dom.modes.children[1].onclick();assert.equal(dom.old.src,'photos/priortrip_'+key+'.jpg');
  assert(!dom.compare.hidden&&!dom.old.hidden);assert.equal(dom.tip.textContent,hint);
  for(const v of [0,37,100]){dom.compare.value=v;dom.compare.oninput();assert.equal(dom.stage.style['--split'],v+'%')}
  dom.modes.children[2].onclick();assert(dom.old.hidden);assert.equal(dom.now.src,dom.old.src);
  dom.modes.children[0].onclick();
 }else if(item.near){
  const other=key.replace(/^offing_/,'inshore_').replace(/^shoal_/,'bank_');
  if(group==='offing'){
   assert.equal(to,'mark');assert.equal(link.split('/')[3],key.slice(7));
  }else{
   assert.equal(group,'shallows');assert.equal(mode,'lake');
   assert.equal(link.split('/')[3],key.slice(6));
  }
  assert(item.near.every(Number.isInteger)&&item.reef.every(Number.isInteger));
  photo(other);dom.modes.children[1].onclick();valid();
  assert.equal(dom.now.src,'photos/'+other+'.jpg');
  assert(dom.compare.hidden&&dom.old.hidden&&dom.open.href.endsWith(other+'.jpg'));
  assert(dom.pos.textContent.includes(String(item.near[0]).replace('-','−')));
  dom.modes.children[0].onclick();valid();
 }else if(end){
  photo(key+'-end');
  if(/^boat_/.test(key))boats++;else walks++;
  if(flag!=='--preview')assert(item.distance>1&&Math.hypot(at[0]-end[0],at[1]-end[1])>1,key);
  dom.modes.children[1].onclick();valid();assert(dom.open.href.endsWith('-end.jpg'));
  assert(dom.compare.hidden);assert(dom.pos.textContent.includes(String(end[0]).replace('-','−')));
 }
 if(port!==undefined){
  const arrived=/^(berth_|boat_home_)/.test(key);
  if(mode==='lake')assert.equal(+(arrived?to:from),port);
  else{
   const lane=water[+from];
   assert.equal(lane[+(arrived!==(to==='back'))],port,key+' direction');
   assert.equal(item.word,to==='back'?towns[ports[lane[1]][0]][0]+'至'+towns[ports[lane[0]][0]][0]:lane[2]);
  }
  assert.equal(dom.ports.children.length,9);
  assert.equal(dom.town.href,'directory.html#town/'+ports[port][0]);
  assert.deepEqual(slip,ports[port].slice(1,3));
  for(let i=0;i<9;i++){
   dom.ports.children[i].onclick();assert.equal(context.location.hash.replace(/^#/,''),key.replace(/\d+$/,String(i)));
  }
 }
 const visible=frames.filter(t=>t.group===group).length;
 assert.equal(dom.strip.children.length,visible);assert.equal(dom.select.children.length,visible);
 assert.equal(dom.strip.children.filter(t=>t['aria-pressed']==='true').length,1);
 assert.equal(dom.tabs.children.filter(t=>t['aria-pressed']==='true').length,1);
}
assert.equal(matched,92);assert.equal(walks,41);assert.equal(boats,38);assert.equal(photos.size,439);
for(const key of ['harbour_0','voy_north','voy_south','voy_east','reach_north','reach_rust','reach_east','boat_home_0'])
 assert(frames.some(t=>t.key===key));
activate('#unknown');assert.equal(dom.select.value,frames[0].key);
dom.prev.onclick();assert.equal(context.location.hash,frames.at(-1).key);
activate('#'+frames.at(-1).key);dom.next.onclick();assert.equal(context.location.hash,frames[0].key);
console.log('Field guide',groups.length,'sections,',frames.length,'scenes,',matched,'pairs,',walks,'walks,',boats,'rowing trips,',photos.size,flag==='--preview'?'planned photos':'verified photos');
