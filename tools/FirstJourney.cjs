'use strict';
// Turn the one continuous trip into an optional First Walk section of
// the offline handbook. Only actual positions logged by Forge are used.
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const assert=require('node:assert/strict'),read=require('./ReadText.cjs');
const [folder,report]=process.argv.slice(2);
if(!folder||!report)throw Error('FirstJourney.cjs <output> <trek.log>');
const text=read(report);
const guide=path.join(folder,'index.html');
const header=read(path.join(__dirname,'index.html'));
const captions=[["overall","初程总览","从青禾村经苇湾走到白帆港，沿跳板登上商船，去船头看镜潮内海。"],
  ["start","青禾村南口","站在村南口，顺着眼前主街直接向北走。"],
  ["inn","路过村中酒馆","酒馆在街道西侧，从门前经过后继续向北。"],
  ["east","十字路口东转","到第一个十字路口右转，改向东离开主街。"],
  ["village","东口土路","出青禾村东口，踩着带车辙的土路往前。"],
  ["lane","沿土路东行","顺着土路一直向东，留意脚下车辙别走偏。"],
  ["note","路旁里程牌","青禾村 283 格，苇湾 323 格。"],
  ["bend","弯道向前","土路在这里略微拐弯，跟着路形往东走。"],
  ["reedgate","进入苇湾","从西口进苇湾，沿着眼前直街向前。"],
  ["reed","穿过苇湾镇","保持向东，顺着镇中心的直街一直穿出去。"],
  ["bridge","离开苇湾","从苇湾向东先过一段没有水的低石堤，随后顺着铺石官道直走上山。"],
  ["toll","石道与关舍","出镇换走宽石官道，南侧岔路通往路税关舍，直行不拐。"],
  ["mile","南侧路牌","官道南边立着第二组木牌，写着距白帆港 884 格。"],
  ["timber","上坡路标","沿路走到 X 1230 附近，前头有码好的木料和老橡树分在两侧，继续顺官道上坡。"],
  ["hill","白帆港官道","石官道向东微弯偏北后继续向东，别往北拐，顺主路走。"],
  ["snag","山脊下坡处","在山脊拐过弯就开始下坡，路旁空地上能看见被风刮倒的白桦。"],
  ["valley","出林进港","下坡到 X 1783 看见林间空地，右手有老橡树，左手码着木头，顺坡出林就能进港。"],
  ["coast","白帆港西头","石道在镇西头接上街面，顺路进港镇。"],
  ["white","白帆直街","沿东西向直街一路向东，尽头就是码头。"],
  ["sail","白帆港码头","进白帆港沿中间石板路向东过镇口面向湖面，右前方泊在码头的商船帆架高过屋顶。"],
  ["quay","踏上石岸","出镇区走上石岸，朝码头方向往前。"],
  ["fork","栈桥岔口","在「商船泊位」牌前看一眼箭头。走到横栈桥，右转向南。"],
  ["rig","南侧泊位","经过「登船跳板」的牌子，继续往前，到了栈桥的弯角再向左转。"],
  ["gangway","登船跳板","走到船舷的缺口前，右转，沿这排浅色木板上船。"],
  ["deck","甲板","登船后左转，沿着帆布与舷栏之间的空当往前走。"],
  ["bow","白帆港船头","从船头向外望，防波堤外就是镜潮内海。商船留在港里，沿原路可以回到镇上。"]];
const [[,title,summary],...rows]=captions;
const fragment=read(path.join(__dirname,'firstwalk.html'));
const html=s=>String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/"/g,'&quot;');
const coord=s=>{
    const [x,y,z]=s.split(', ').map(Number);
    assert([x,y,z].every(Number.isFinite));
    return 'X '+Math.floor(x)+'　Z '+Math.floor(z);
};
const logMatches=(re,n=1)=>{
    const hits=Array.from(text.matchAll(re));
    assert.equal(hits.length,n,String(re));
    return hits;
};
const trek=logMatches(/TREK pass=true distance=([0-9.]+) walkCm=(\d+) ticks=(\d+).*? wet=0 blocked=0 offFoot=0 .*?pictures=(\d+)/g)[0];
assert(+trek[1]>2400&&+trek[2]>200000);
logMatches(/TREK_DECK gangway=true deck=true bow=true/g);
assert(/ jumps=0 pictures=25\b/.test(trek[0]),'expected a full walk without jumps');
assert(!/MARK name=|SKIP row|pass=false/.test(text),'walk interrupted');
const seen=logMatches(/TREK_VIEW name=(\w+) xyz=\(([^)]+)\) day=(\d+) frame=(\d+)/g,rows.length);
assert.equal(+trek[4],seen.length);
const views=seen.map(([,id,at,t,k],i)=>{
    assert.equal(+k,i+1);
    assert.equal(id,rows[i][0]);
    if(i)assert(+seen[i-1][3]<+t);
    return [at,+t];
});
assert(views[0][0].startsWith('0.5, ')&&views[0][0].endsWith(', 64.5'));
assert.equal(rows.at(-1)[0],'bow');
const [x,y,z]=views.at(-1)[0].split(', ').map(Number);
assert(Math.hypot(x-2372.5,z-77.5)<.47&&Math.abs(y-67)<.06,'walk did not reach the bow');
const list=rows.map(([id,name,note],i)=>{
    const [at,time]=views[i];
    const mins=Math.floor((time*60/1000+360)%1440);
    const clock=[Math.floor(mins/60),mins%60].map(n=>String(n).padStart(2,'0')).join(':');
    const where=coord(at)+'　　 '+clock;
    return '<a href="photos/trek_'+id+'.jpg" data-title="'+html(name)+'" data-note="'+html(note)+
        '" data-where="'+where+'"><span>'+String(i+1).padStart(2,'0')+'</span>'+html(name)+'</a>';
}).join('\n');
const inserted=fragment.replace('@WALK_LIST@',()=>list).replaceAll('@WALK_TITLE@',html(title))
    .replace('@WALK_SUMMARY@',html(summary)).replace('@WALK_FIRST@',html(rows[0][1]));
assert.equal(header.split('<!-- FIRST_WALK -->').length,2);
const rendered=header.replace('<!-- FIRST_WALK -->',()=>inserted);
assert(!/@WALK_[A-Z]+@/.test(rendered));
const links=[...rendered.matchAll(/<a href="(photos\/trek_[^"]+\.jpg)" data-title="([^"]+)" data-note="([^"]+)" data-where="([^"]+)"/g)];
assert.equal(links.length,rows.length);
const items=links.map(([,src,title,note,where],k)=>({
    dataset:{title,note,where},offsetHeight:44,offsetTop:k*44,
    getAttribute:()=>src,setAttribute(key,val){this[key]=val;}
}));
const dom={list:{querySelectorAll:()=>items,scrollTop:0,clientHeight:352}};
const script=inserted.match(/<script id="east-journal">([\s\S]+?)<\/script>/)[1];
vm.runInNewContext(script,{document:{getElementById:id=>dom[id.slice(5)]??={}}});
function verify(n) {
    assert.equal(dom.image.src,links[n][1]);
    assert.equal(dom.full.href,dom.image.src);
    assert.equal(dom.note.textContent,rows[n][2]);
    assert.equal(dom.title.textContent,rows[n][1]);
    assert.equal(dom.prev.disabled,n===0);
    assert.equal(dom.next.disabled,n===items.length-1);
    assert.equal(items.filter(i=>i['aria-current']==='step').length,1);
    assert.equal(items[n]['aria-current'],'step');
}
verify(0);
for(let i=1;i<items.length;i++){dom.next.onclick();verify(i);}
for(let i=items.length-1;i>=0;i--){items[i].onclick({preventDefault(){}});verify(i);}
for(const [key,k] of [['End',items.length-1],['Home',0],['ArrowRight',1],['ArrowLeft',0]]){
    dom.viewer.onkeydown({key,preventDefault(){}});verify(k);
}
fs.writeFileSync(guide,rendered);
console.log('Opening trip: '+rows.length+' first-person views, '+Math.round(+trek[1])+' blocks on foot, '+trek[3]+' server ticks.');
