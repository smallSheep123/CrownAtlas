// From CrownAtlas: node tools/CheckDirectory.cjs. No dependencies.
// Exercise the shipped offline directory with a minimal DOM substitute.
const assert=require("node:assert/strict"), fs=require("node:fs"),vm=require("node:vm");
class El {
 value='';children=[];attrs={};
 get firstChild(){return this.children[0];}
 setAttribute(k,v){this.attrs[k]=v}
 append(...es){this.children.push(...es)}
 add(e){this.append(e)}
 replaceChildren(...items){this.children=items}
}
const html=fs.readFileSync(process.argv[2]||'release/0.6.2/directory.html','utf8');
function verifyPicture(name){
 if(!process.argv.includes('--photos'))return;
 const path=require('node:path');
 assert.match(name,/^photos\/[a-z0-9_]+\.jpg$/);
 assert(fs.statSync(path.join(path.dirname(process.argv[2]),name)).size>8000,name);
}
const dom=Object.fromEntries([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>[m[1],new El()]));
const doc={getElementById:k=>dom[k],createElement:()=>new El()};
const js=html.split('<script>')[1].split('</script>')[0];
vm.runInNewContext(js+`
assert.equal(data.length,168);assert.equal(ways.length,1326);
const buildings=data.flatMap(t=>t.lots.filter(p=>p[7]>0));
assert.equal(buildings.length,4482);
const cities=data.filter(t=>t.city);
assert.equal(cities.length,24);
assert.equal(cities.flatMap(t=>t.lots).filter(p=>p[0]==='城门').length,74);
assert.equal(cities.flatMap(t=>t.lots).filter(p=>p[8]?.includes('连排')).length,1671);
const courts=cities.flatMap(t=>t.lots).filter(p=>['马厩院','集市','铁匠院'].includes(p[0]));
assert.equal(courts.length,72);
assert.equal(new Set(courts.map(p=>p[8])).size,72);
assert.equal(ways.filter(t=>t.cue).length,1310);
assert.equal(ways.filter(t=>t.cue==='栈桥挑灯').length,83);
assert.equal(ways.filter(t=>t.cue==='黄黑格旗验货架').length,31);
assert.equal(new Set(ways.map(t=>t.name)).size,27);
assert.equal(ways.filter(t=>['沉水墓室','阶井地宫','地下墓穴','天光石冢'].includes(t.name)).length,127);
const homes=cities.filter(t=>t.estate);
assert.equal(homes.length,24);
assert.equal(new Set(homes.map(t=>t.estate)).size,24);
assert.equal(new Set(homes.map(t=>t.name)).size,24);
for(let t of homes) {
  assert(t.spur && t.stair);
  assert.equal(t.quarters.length,5);
  for(const [,path] of t.quarters)assert(path.startsWith('M')&&!path.includes('NaN'));
  assert.equal(t.lots.filter(p=>p[0]==='接见处').length,1);
}
for(let t of cities){
  assert(t.lanes.length&&t.outline.length&&t.main.length);
  assert.equal(t.lots.filter(p=>p[0]==='街摊').length,({'小城':1,'大城':2,'王都':3})[t.scale]);
}
for(let b of el('towns').children){
  b.onclick();assert(!el('map').innerHTML.match(/NaN|undefined/));
}
const fronts=new Set(),tradeNames=new Set(),yards=new Set(),gates=new Set(),links=[];
for(const [hash,total] of [['#markets',50],['#courts',72],['#gates',74],['#lanes',112],['#yards',167]]){
 visit(hash);
 let n=0;
 assert.equal(el('towns').children.length,hash==='#lanes'?23:24);
 for(const b of el('towns').children){
  b.onclick();
  for(const item of rows){
   item.button.onclick();
   assert(!el('portrait').hidden);
   assert.equal(el('portrait').href,'photos/'+item.p[10]+'.jpg');
   assert.equal(el('preview').src,el('portrait').href);
   assert(el('caption').textContent.includes(item.p[8]));
   if(hash==='#markets')tradeNames.add(item.p[8]);
   if(hash==='#yards')yards.add(item.p[8]);
   if(hash==='#gates')gates.add(item.p[8].slice(2));
   if(hash==='#lanes'){
    const p=item.p;
    const length=Math.abs(p[5]-p[11])+Math.abs(p[6]-p[12]);
    assert.equal(length,Number(p[8].split(' ')[1]));
    assert(el('note').textContent.includes(xy(town.x+p[11],town.z+p[12])));
    assert.equal((p[3]*2+1)*(p[4]*2+1),2*(length-1));
   }
   assert.equal(el('anchor').href,hash+'/'+item.p[10]);
   if(n===total-1)links.push(el('anchor').href);
   verifyPicture(el('portrait').href);
   fronts.add(item.p[10]);n++;
  }
 }
 assert.equal(n,total);
}
assert.equal(fronts.size,475);assert.equal(tradeNames.size,22);
assert.equal(gates.size,74);assert.equal(yards.size,24);
for(const link of links){
 visit(link);assert.equal(el('anchor').href,link);
 assert(!el('focus').hidden);
 const full=el('map').attrs.viewBox;
 el('focus').onclick();assert.notEqual(el('map').attrs.viewBox,full);
 assert(!el('map').innerHTML.match(/NaN|undefined/));
 el('focus').onclick();assert.equal(el('map').attrs.viewBox,full);
}
visit('#lanes/cutway_2_1');
assert(el('note').textContent.includes(xy(-109,-1403)));
assert(el('note').textContent.includes(xy(-99,-1403)));
el('use').value='';
for(const name of [...tradeNames,...yards]){
 el('query').value=name;refresh();
 assert.equal(rows[0].p[8],name);
 assert(!el('portrait').hidden);
}
el('query').value='';
for(let [filter,value,count] of [['scale','王都',9],['use','街摊',24],['ward','贫民区',24],['use','军械库',17],['use','接见处',24],['use','市钟楼',1],['scale','沿途地标',1326]]){
 for(let k of ['scale','use','ward'])el(k).value='';
 el(filter).value=value;el('filters').oninput({target:el(filter)});
 assert.equal(el('towns').children.length,count);
}
for(let k of ['scale','use','ward'])el(k).value='';
for(const c of homes){
  el('query').value=c.estate;
  refresh();
  assert.equal(el('towns').children.length,1);
  assert.equal(town.estate,c.estate);
  assert.equal(rows[0].p[9],'宫城');
  for(const r of rows.filter(r=>r.p[9]==='宫城')){
    r.button.onclick();
    assert(el('note').textContent.includes('浅黄线'));
    assert(el('map').innerHTML.includes(c.spur));
  }
}
console.log('PASS directory: 168 plans, 4482 houses, 50 stalls, 72 courts, 74 gates, 7 filters, 1326 sites, 475 street views, 22 market stalls, 24 home crafts, 112 passages, 167 work yards');
console.log([...new Set(ways.map(t=>t.name))].map(n=>n+' '+ways.filter(t=>t.name==n).length));
`,{assert,document:doc,Option:El,console,verifyPicture});

// Exercise the nine offline photo buttons and compare every printed destination
// against the block coordinates in the generated directory.
const guide=fs.readFileSync(process.argv[3]||'release/0.6.2/index.html','utf8');
const panels=Object.fromEntries([...guide.matchAll(/<article id="(seat-[a-z]+)">([\s\S]*?)<\/article>/g)]
  .map(([,id,html])=>[id,Object.assign(new El(),{html})]));
const controls=[...guide.matchAll(/<button type="button" aria-controls="(seat-[a-z]+)">([^<]+)<\/button>/g)]
  .map(([,id,label])=>({id,label,getAttribute(k){return k==='aria-controls'?id:this[k]},setAttribute(k,v){this[k]=v}}));
const modes=[...guide.matchAll(/data-view="(\w+)"/g)].map(([,id])=>({
  getAttribute(k){return k==='data-view'?id:null},setAttribute(k,v){this[k]=v}}));
assert.equal(modes.length,3);
const group=new El();
const panelNav={hidden:true,querySelectorAll:()=>[...modes,...controls]};
assert.equal(controls.length,9);
assert.equal(Object.keys(panels).length,9);
vm.runInNewContext(guide.split('<script>')[1].split('</script>')[0],{
  document:{querySelector:()=>panelNav,getElementById:id=>id==='palaces'?group:panels[id]}});
assert(!panelNav.hidden);
const plans=vm.runInNewContext(js+';data.filter(t=>t.estate)',{document:doc,Option:El,console});
for (const mode of modes) {
 mode.onclick();
 assert(group.className.includes(mode.getAttribute('data-view')));
 assert.equal(Object.values(panels).filter(p=>!p.hidden).length,9);
}
for (const b of controls) {
 b.onclick();
 assert.equal(b['aria-pressed'],'true');
 assert.equal(Object.values(panels).filter(p=>!p.hidden).length,1);
 const panel=panels[b.id];
 assert(!panel.hidden);
 const t=plans.find(t=>t.estate===b.label);
 const seat=t.lots.find(p=>p[0]==='接见处');
 for (const [x,z] of [t.foot,seat.slice(5,7)]) {
   const xy=(t.x+x)+' / '+(t.z+z);
   assert(panel.html.replaceAll('−','-').includes(xy),b.label+' '+xy);
 }
 for (const prefix of ['roof','gate','hall'])assert(panel.html.includes('src="photos/'+prefix+'_'+b.id.slice(5)+'.jpg"'));
}
console.log('PASS gallery: 3 comparisons, 9 switches, 27 views, 18 gate and audience coordinates');
