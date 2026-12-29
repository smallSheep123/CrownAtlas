// Test the exact offline script using just the small DOM surface it calls.
const fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const assert=require('node:assert/strict');
const folder=process.argv[2]||'release/0.6.2';
const html=fs.readFileSync(path.join(folder,'cities.html'),'utf8');
class Element {
  value='';children=[];open=false;style={setProperty(key,value){this[key]=value}};
  set innerHTML(value){this.markup=value;this.firstChild={};}
  setAttribute(name,value){this[name]=value}
  replaceChildren(){this.children=[]}
  append(node){this.children.push(node)}
  add(node){this.append(node)}
  showModal(){this.open=true}
  close(){this.open=false}
  focus(){}
}
const dom=Object.fromEntries([...html.matchAll(/\bid="([^"]+)"/g)].map(m=>[m[1],new Element()]));
const doc={getElementById:key=>dom[key],createElement:()=>new Element()};
const source=html.split('<script>')[1].split('</script>')[0];
const plans=vm.runInNewContext(source+';data',{document:doc,Option:Element});
assert.equal(plans.length,24);
assert.equal(new Set(plans.flatMap(p=>[...p.images,p.before])).size,288);
assert.equal(new Set(plans.map(t=>t.realm)).size,9);
assert.equal(plans.reduce((v,t)=>v+t.count,0),2365);
assert.equal(plans.reduce((v,t)=>v+t.joined,0),1671);
assert.equal(plans.reduce((v,t)=>v+t.rows,0),570);
assert.equal(plans.flatMap(t=>t.doors).length,74);
assert.equal(new Set(plans.flatMap(t=>t.views.map(v=>v.slice(1).join(',')))).size,96);
assert.equal(dom.cards.children.length,24);
for(const city of plans){
 assert.equal(city.images.length,11);
 assert.equal(city.before,'photos/previous_slope_'+city.id+'.jpg');
 assert.equal(city.images[10],'photos/slope_'+city.id+'.jpg');
 assert.equal(city.slope.length,3);
 assert(city.slope[0]>=0&&city.slope[0]<4);
 if(!process.argv.includes('--preview'))assert(fs.statSync(path.join(folder,city.before)).size>8000);
 assert(city.name&&!city.name.includes('（'));
 assert(city.rise>0);
 for(const photo of city.images)if(!process.argv.includes('--preview'))assert(fs.existsSync(path.join(folder,photo)),photo);
 dom.realm.value=city.realm;dom.realm.onchange();
 assert.equal(dom.cards.children.length,plans.filter(t=>t.realm===city.realm).length);
 dom.rank.value=city.rank;dom.rank.onchange();
 const same=plans.filter(t=>t.realm===city.realm&&t.rank===city.rank);
 const index=same.indexOf(city);
 assert.equal(dom.cards.children.length,same.length);
 dom.cards.children[index].firstChild.onclick({preventDefault(){}});
 assert(dom.viewer.open);
 for(let i=0;i<11;i++){
   dom.switches.children[i].onclick();
   assert.equal(dom.large.src,city.images[i]);
   assert.equal(dom.full.href,city.images[i]);
   assert(dom.cards.children[index].markup.includes(city.images[i]));
   assert(dom.title.textContent.includes(city.name));
   assert.equal(dom.comparison.hidden,i!==10);
   assert.equal(dom.compareLinks.hidden,i!==10);
 }
 assert(dom.cards.children[index].markup.includes(city.before));
 assert.equal(dom.former.src,city.before);
 assert.equal(dom.oldPhoto.href,city.before);assert.equal(dom.newPhoto.href,city.images[10]);
 dom.split.value=68;dom.split.oninput();
 assert.equal(dom.frame.style['--split'],'68%');
 dom.viewer.onkeydown({key:'ArrowRight',target:dom.split});assert.equal(dom.large.src,city.images[10]);
 dom.next.onclick();assert.equal(dom.large.src,same[(index+1)%same.length].images[10]);
 assert.equal(dom.former.src,same[(index+1)%same.length].before);
 dom.viewer.onkeydown({key:'ArrowLeft'});assert.equal(dom.large.src,city.images[10]);
 dom.close.onclick();assert(!dom.viewer.open);
 dom.reset.onclick();assert.equal(dom.cards.children.length,24);
}
vm.runInNewContext(source,{document:doc,Option:Element,location:{hash:'#slopes'}});
assert(dom.summary.textContent.includes('城外地势'));
assert(dom.cards.children[0].markup.includes('previous_slope_'));
console.log('PASS album: 24 cities, 9 realms, 11 viewpoints, 288 images, 24 sliders, filters, viewer, keyboard, reset');
