// Exercise the actual local page script, including its buttons and file URLs.
const assert=require('node:assert/strict'),vm=require('node:vm'),path=require('node:path'),fs=require('node:fs');
const base=process.argv[2]||'release/0.6.2',preview=process.argv.includes('--preview');
const html=fs.readFileSync(path.join(base,'journey.html'),'utf8');
class Element {
  value='';children=[];dataset={};style={setProperty(k,v){this[k]=v;}};
  setAttribute(k,v){this[k]=v}
  replaceChildren(){this.children.length=0}
  append(n){this.children.push(n)}
}
const dom=Object.fromEntries([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>[m[1],new Element()]));
const document={getElementById:k=>dom[k],createElement:()=>new Element()};
const test=hash=>vm.runInNewContext(html.split('<script>')[1].split('</script>')[0]+
 ';({sites,notes,groups,coord,setMode,select,pins,shops})',{document,location:{hash}});
const seen=new Set();
function photo(file) {
 assert.match(file,/^photos\/[a-z0-9_-]+\.jpg$/);
 if(!preview)assert(fs.statSync(path.join(base,file)).size>8000,file);
 seen.add(file);
}
const {sites,notes,groups,coord,select,pins,shops}=test('#pack');
assert.equal(dom.right.textContent,'石灰与亚麻');
assert.equal(sites.length,13);
assert.equal(new Set(sites.map(p=>p.id)).size,13);
assert.equal(sites.reduce((n,p)=>n+p.total,0),759);
assert.equal(sites.filter(p=>p.group==='墓穴').reduce((n,p)=>n+p.total,0),127);
assert.equal(pins.length,26);
assert.equal(dom.modes.children.length,4);
for(const [m,[group,views]] of groups.entries()){
 const b=dom.modes.children[m];assert.equal(b.textContent,group);b.onclick();
 assert.equal(dom.sets.children.length,views.length);
 for(const [n,[key,label]] of views.entries()){
  dom.sets.children[n].onclick();
  assert.equal(dom.title.textContent,label);
  assert.equal(dom.before.src,dom.older.href);
  assert.equal(dom.after.src,dom.newer.href);
  assert.equal(dom.before.src,'photos/'+['previous_','plain_','earlier_','prior_'][m]+key+'.jpg');
  assert.equal(dom.after.src,'photos/'+(m===1?'flax_':'')+key+'.jpg');
  photo(dom.before.src);photo(dom.after.src);
 }
}
assert.equal(groups[0][1].length,12);
assert.equal(groups[1][1].length,8);
assert.equal(groups[2][1].length,8);
assert.equal(groups[3][1].length,12);
assert.equal(seen.size,80);
dom.slider.value=76;dom.slider.oninput();assert.equal(dom.stage.style['--at'],'76%');
let angles=0;
for(const [k,p] of sites.entries()){
 const button=pins[2*k];button.onclick();
 assert.match(notes[p.id],/[\u4e00-\u9fff]{2,}/);
 assert.equal(dom.notes.textContent,notes[p.id]);
 assert(p.xy.every(u=>Math.abs(u)<1780));
 assert.equal(dom.cross.textContent,coord(p.foot));
 assert(dom.door.textContent.includes(coord(p.door)));
 assert.equal(button['aria-pressed'],'true');
 assert.equal(pins.filter(b=>b['aria-pressed']==='true').length,2);
 const views=new Set();
 for(let j=0;j<dom.angles.children.length;j++){
  dom.angles.children[j].onclick();angles++;
  const f=dom.fieldPhoto.src;
  photo(f);views.add(f);
  assert.equal(dom.spot.href,f);
  assert(dom.fieldPhoto.alt.startsWith(p.label));
  if(f.endsWith('/stop_'+p.far+'.jpg'))assert(dom.shotlabel.textContent.includes(coord(p.remote)));
 }
 assert.equal(views.size,dom.angles.children.length);
}
select(0);dom.prev.onclick();assert(dom.place.textContent.endsWith(sites.at(-1).label));
dom.next.onclick();assert(dom.place.textContent.endsWith(sites[0].label));
assert.equal(angles,50);
assert.equal(shops.length,12);
assert.equal(new Set(shops.map(x=>x.icon)).size,12);
assert.equal(dom.marks.children.length,12);
for(const [i,v] of shops.entries()){
 dom.marks.children[i].onclick();
 assert.equal(dom.shopPhoto.src,'photos/sign_'+v.key+'.jpg');
 assert.equal(dom.shopLook.href,dom.shopPhoto.src);
 assert.equal(dom.address.textContent,coord(v.door));
 assert(v.city&&v.label);
 assert(dom.shopName.textContent.includes(v.city));
 assert.match(v.icon,/^data:image\/png;base64,iVBORw0KGgo/);
 photo(dom.shopPhoto.src);
}
test('#cliff119');assert.equal(dom.after.src,'photos/cliff119.jpg');
test('#wild-stop_51');assert.equal(dom.before.src,'photos/earlier_stop_51.jpg');
test('#wild');assert.equal(dom.after.src,'photos/stop_222.jpg');
test('#rock');assert.equal(dom.before.src,'photos/prior_scree_2.jpg');
test('#rock-viaduct_426');assert.equal(dom.after.src,'photos/viaduct_426.jpg');
test('#pack-row_bay');assert.equal(dom.after.src,'photos/flax_row_bay.jpg');
test('#field');assert.equal(dom.after.src,'photos/cut115.jpg');
console.log('PASS journey: 40 comparisons, 12 trades, 13 stops, '+angles+' views, '+seen.size+' photos, map and navigation');
