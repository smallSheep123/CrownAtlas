'use strict';
// The field guide is generated from the same route geometry, place names,
// board coordinates and client cameras as the released game. No web server.
const path=require('node:path'),fs=require('node:fs'),assert=require('node:assert/strict');
const [folder,report,earlier,bridges,offshore,shallows]=process.argv.slice(2);
const read=require('./ReadText.cjs');
const template=read(path.join(__dirname,'coasts.html'));
const data=read(path.join(folder,'itinerary.html')).match(/<script type="application\/json" id="records">([\s\S]+?)<\/script>/)[1];
const {towns,ports,roads,water,crossings,offing,shoals}=JSON.parse(data),names=towns.map(t=>t[0]);
const letters={
  "A": "官道用石料铺得很宽，路中间已被磨平，两侧边缘留着修补痕迹。",
  "B": "车道土路留有两条车辙，中间容易长草。",
  "C": "山口石径从积雪或红砂岩间穿过。",
  "D": "森林里的猎径很窄，覆土和落叶模糊了路缘。",
  "E": "湿地里的木栈道架在水上，顺路走到换成压实的土和横木处，就知道已经上了干岸。",
  "F": "高架路从山谷上方经过，在谷地一带很显眼，桥墩下的陡面上还能看出不同的石层。",
  "G": "沿湖走时看见灯心草就是到了浅湾，有野花生长的地方则多半是背风处。",
  "H": "水边露出细小砾石和石肋的地方正是向风石滩。",
  "I": "北边出海河的河边有一处小船残留的肋骨露在水上。",
  "J": "南边出海河的河口附近有海蚀拱。",
  "K": "东边出海河的入海处立着并排石峰。",
  "L": "霜帆城到北岬城的航线上，有一座能透见天空的石拱和单独一片刀刃形陡岩可供认路。",
  "M": "从盐崖城去双桅城途中会遇到沉船残骸。",
  "N": "从双桅城去琥珀城会先看见双石拱，随后再望见一簇石峰。",
  "O": "从青禾村往东走，过苇湾，翻过山脊就到了白帆港。沿栈桥走上商船，船头朝着镜潮内海。",
  "P": "石木台阶末端紧挨水面。想上商船，请从横栈桥按「商船泊位」的箭头走。",
  "Q": "新版城镇沿路细节只在新生成区块出现，旧存档不会重建，推荐新建山河行记世界探路。",
  "R": "旅行靠步行。离线路书可查路，九港的商船固定停靠，暂不开航。",
  "S": "对比照片均采用同一地点与相同朝向和时辰，仅个别地方脚下高度随地形有所变化。",
  "guideA": "沿途看里程牌，只有官道和车辙土路立着两块相邻的木牌。站在路上面向木牌读，左右分别是两头的地名，格数顺着弯路量到聚落入口，不是直线。",
  "guideB": "离线图能查两地之间该走哪些路，上面的格数从一处出口算到另一处入口，不包括城内路程，也不会在游戏里指路或传送。",
  "guideC": "镜潮内海有三条出海河。河上各立岩灯，一盏在北出河，两盏在南出河，三盏在东出河。",
  "guideD": "北岸水道连接霜帆城与北岬城，南岸从盐崖城经双桅城到琥珀城。三段航线都留给以后的大船。",
  "guideE": "临水台阶可以下到水边。商船在栈桥另一头，沿跳板可上甲板。",
  "guideF": "平时认路多留意脚下，走山路要一直踩着碎石才不致走岔，到了湿地栈道，连那些修补木板也能帮人确认正路。",
  "guideG": "湖岸边有时能见到零散的晾网绳或分鱼台，换一处地方，又可能遇上搁着船肋骨的木台，或是卸下的短桅杆。",
  "guideH": "河道拐弯的地方很好分辨，外弯那边往往多石头，内弯一侧则大多是泥沙草滩。",
  "guideP0": "白帆港从水上很好认，堤上有三片三角形的晾帆，岸上还摆着裁帆的长桌。",
  "guideP1": "在船上认寒钟港，要找那座横跨堤上小径的钟架，架子中间能直接过人。",
  "guideP2": "琥珀津岸边有座低矮的渡亭，亭下的台阶直通水边。",
  "guideP3": "还没进堤就能从船上认出南汐湾，这处港口的堤外立着错落的高脚小屋。",
  "guideP4": "从海上望去，霜帆城最显眼的是山墙很高的尖顶船棚，棚下还搁着船骨架。",
  "guideP5": "防波堤拐角处立着一座方基高灯塔，认准这个轮廓便是北岬城。",
  "guideP6": "驶近盐崖城时，船上能辨出高低不同的圆形盐仓，上面都盖着锥形屋顶。",
  "guideP7": "两头各竖着信号桅的港口就是双桅城，从船上很好找，岸上连廊底下还有路回城。",
  "guideP8": "圆顶商馆和它前方的拱廊是琥珀城独有的形状，船行在水面上很容易认出来。"
};
const groups=[
 ['track','官道与小径'],['marsh','湿地栈道'],['pass','山口与石桥'],['sign','沿途里程牌'],
 ['shore','镜潮内海'],['shallows','湖中旧迹'],['river','三条出海河'],['arch','桥下今昔'],['ocean','外海航线'],['offing','沿线岛礁'],['town','四处镇港'],['city','五座海港']
];
const kinds=['官道','车辙土路','山隘石径','水岸栈道','猎径'];
const index=new Map(),frames=[];
function poses(file,paired){
 for(const line of read(path.join(__dirname,file+'.tsv')).trim().split(/\r?\n/)){
  if(!line.trim()||line.startsWith('#'))continue;
  const [key,x,y,z,heading,pitch,sky,f1,walk]=line.trim().split(/\s+/);
  assert(!index.has(key)&&/^[a-z0-9_-]+$/.test(key)&&f1==='F1',key);
  index.set(key,{x:+x,z:+z,y,heading:+heading,pitch:+pitch,sky:+sky,walk:+walk,paired:paired||(file==='bridges'&&key.startsWith('under_'))});
 }
}
poses('tidings',true);poses('seatrials',false);poses('bridges',false);poses('offing',false);poses('shoals',false);poses('capes',false);
const actual=report?[...new Set([report,bridges,offshore,shallows])].map(read).join('\n'):'',previous=earlier?read(earlier):'';
if(report)assert(actual&&previous);
const blocks=n=>Math.floor(n);
function field(log,key,n){
 const rx=new RegExp('READY view='+key+' xyz=\\(([^)]+)\\) time=(\\d+) F1=true radius=(\\d+)','g');
 const matches=Array.from(log.matchAll(rx)),ref=index.get(key);
 assert.equal(matches.length,n,key);
 return matches.map(([,point,sky,range],i)=>{
  const [x,y,z]=point.split(', ').map(Number);
  assert([x,y,z].every(Number.isFinite),key);
  if(!i)assert(Math.hypot(x-ref.x,z-ref.z)<.9,key+' centre');
  assert.equal(+sky,ref.sky,key+' time');
  assert.equal(+range,12,key+' range');
  return [blocks(x),blocks(z)];
 });
}
function add(key,group,title,desc,link,word){
 const p=index.get(key);
 assert(p&&groups.some(t=>t[0]===group)&&desc&&title&&link&&word,key);
 let entry={key,group,title,desc,link,word,paired:p.paired,at:[blocks(p.x),blocks(p.z)]};
 if(actual){
  const [start,end]=field(actual,key,p.walk?2:1);
  entry.at=start;
  if(p.paired){
   const [old]=field(previous,key,1);
   assert.deepEqual(start,old,key);
   const re=new RegExp('MARK name='+key+' feet=.+? sky=.+? heading=([-0-9.]+) pitch=([-0-9.]+) ');
   for(const log of [actual,previous]){
    const m=re.exec(log);
    assert(m&&Math.abs(((+m[1]-p.heading+540)%360)-180)<.02&&Math.abs(+m[2]-p.pitch)<.02,key+' orientation');
   }
  }
  if(p.walk){
   const m=new RegExp('(BOAT|WALK) name='+key+' pass=true .+? distance=([0-9.]+) ').exec(actual);
   assert(m&&actual.includes('INPUT view='+key+' pass=true'),key+' missing trip');
   entry.end=end;entry.distance=+Number(m[2]).toFixed(1);
  }
 }else if(p.walk){entry.end=entry.at;entry.distance=null}
 frames.push(entry);
}
function near(key){
 const {x,z}=index.get(key);
 let dist=Infinity,match=null;
 for(const r of roads){
  const p=r[6];
  for(let i=2;i<p.length;i+=2){
   const a=p[i-2],b=p[i-1],dx=p[i]-a,dz=p[i+1]-b,sq=dx*dx+dz*dz;
   const t=sq?Math.max(0,Math.min(1,((x-a)*dx+(z-b)*dz)/sq)):0;
   const d=Math.hypot(x-a-t*dx,z-b-t*dz);
   if(d<dist){dist=d;match=r}
  }
 }
 assert(dist<(key==='ledge_gorge'?110:key==='ledge_twins'?28:5),key);
 return match;
}
const terrain={
  king_meadow:'河谷',king_dune:'砂地',cart_field:'田野',cart_wood:'林地',
  pass_snow:'雪线',pass_dune:'红岩',hunt_wood:'树林',hunt_rock:'岩坡',
  causeway:'堤道',rushes:'芦苇',lagoon:'水湾',foot:'滩头'
};
for(const [name,label] of Object.entries(terrain)){
 const wet=!name.includes('_'),prefix=wet?'fen_':'road_',key=prefix+name;
 const [a,b,k]=near(key),group=wet?'marsh':'track';
 const caption=letters[['A','B','C','E','D'][k]];
 const link='land/'+a+'/'+b,road=names[a]+'至'+names[b];
 assert.equal(k===3,wet);
 add(key,group,kinds[k]+'　'+label,caption,link,road);
 add(wet?key+'_walk':'stride_'+name,group,kinds[k]+'徒步　'+label,caption,link,road);
}
for(const [name,title] of Object.entries({twins:'双桅城东坡',rill:'双桅城山脚',foot:'双桅城近郊',silver:'白尖塔城山口',gorge:'峡谷高架桥'})){
 const key='ledge_'+name,[a,b]=near(key);
 add(key,'pass',title,name==='gorge'?letters.F:letters.guideF,'land/'+a+'/'+b,names[a]+'至'+names[b]);
}
for(const [key] of index)if(key.startsWith('mile_')){
 const [a,b,k,,,,,boards]=near(key);
 const mark=boards.find(([x,z])=>key==='mile_'+x+'_'+z);
 assert(mark,key+' sign');
 const [x,z,left,l,r]=mark,right=left===a?b:a;
 add(key,'sign',names[a]+'至'+names[b],letters.guideA,'land/'+a+'/'+b,kinds[k]+'路书');
 frames.at(-1).legend='← '+names[left]+' '+l+' 格　'+names[right]+' '+r+' 格 →';
}
function portRoute(i,part){
 const arriving=part==='berth'||part==='boat_home';
 if(i<4){
  const other=(i+1)%4;
  return [arriving?'lake/'+other+'/'+i:'lake/'+i+'/'+other,'水域参考图'];
 }
 const id=i<6?3:i===6?4:5;
 const [a,b,title]=water[id];
 const back=arriving?i===a:i===b;
 return ['sea/'+id+(back?'/back':''),back?names[ports[b][0]]+'至'+names[ports[a][0]]:title];
}

function shoreRoute(key){
 // Choose a surveyed lake crossing with this stretch of shore in view.
 const lines={
  rush_west:'0/1',rush_inner:'0/1',rock_north:'0/1',net_east:'0/1',rib_north:'0/1',
  grit_splay:'2/3',ochre_south:'2/3',spar_south:'2/3',
  isle_rib:'1/2',flower_north:'1/2',sort_north:'1/2',
  flower_west:'0/3',grass_head:'0/3'
 };
 if(!lines[key])throw Error('Unknown lake view '+key);
 return ['lake/'+lines[key],'水域参考图'];
}
const coast={
 rush_west:['西岸浅滩','G'],rush_inner:['内湾水草','G'],grit_splay:['湖东砾滩','H'],
 ochre_south:['南岸赭土','H'],isle_rib:['岛上石脊','H'],rock_north:['北岸石滩','H'],
 flower_west:['西岸花地','G'],flower_north:['北岸花地','G'],grass_head:['湖岬草坡','G'],
 net_east:['晾网绳','guideG'],rib_north:['船肋木架','guideG'],sort_north:['分鱼台','guideG'],spar_south:['短桅杆','guideG']
};
for(const [key,[title,caption]] of Object.entries(coast))
 add(key,'shore',title,key==='net_east'?'镜潮内海的湖岸边，两根木柱间挂着晾晒的渔网，沉子垂落，一旁放着鱼篓与木凳。':letters[caption],...shoreRoute(key));
const sea=[
 [0,'reach_north','北出河石岸','guideH'],[0,'reach_eddy','北出河回水湾','guideH'],
 [0,'voy_north','北出河一盏岩灯','guideC'],[0,'boat_one','北岸岩灯近景','guideC'],
 [0,'voy_ribs','船肋残骸','I'],[0,'boat_ribs','船骸近景','I'],
 [1,'reach_rust','南出河红岸','guideH'],[1,'reach_reeds','南出河芦滩','guideH'],
 [1,'voy_south','南出河两盏岩灯','guideC'],[1,'boat_pair','南岸岩灯近景','guideC'],
 [1,'voy_estuary','河口石拱','J'],[1,'boat_estuary','南河口水面','J'],
 [2,'reach_east','东出河石岸','guideH'],[2,'reach_wash','东出河滩地','guideH'],
 [2,'voy_east','东出河三盏岩灯','guideC'],[2,'boat_trio','东岸岩灯近景','guideC'],
 [2,'voy_columns','海上石柱','K'],[2,'boat_needles','东河口水面','K'],
 [3,'voy_window','北海石拱','L'],[3,'boat_northarch','石拱近景','L'],[3,'voy_spire','海中孤峰','L'],
 [4,'boat_cargo','越过沉船','M'],[5,'voy_joint','双石拱','N'],[5,'boat_twins','转向灯近景','N'],
 [5,'voy_honey','琥珀城外的石峰','N'],[5,'boat_amber','近看石峰','N']
];
for(const [i,key,title,caption] of sea)
 add(key,i<3?'river':'ocean',title,letters[caption],'sea/'+i,water[i][2]);
for(const [id,river,x,z,a,b,title,note] of crossings){
 const row=roads.find(r=>r[0]===a&&r[1]===b||r[0]===b&&r[1]===a);
 assert(row&&Math.hypot(index.get('under_'+id).x-x,index.get('under_'+id).z-z)<96,title);
 for(const [key,label] of [['under_',title],['boat_under_',title+'　桥孔水面视角'],['crest_',title+'　走过桥面']]){
  const foot=key==='crest_';
  add(key+id,'arch',label,note,foot?'land/'+row[0]+'/'+row[1]:'sea/'+river,foot?names[a]+'至'+names[b]:water[river][2]);
  frames.at(-1).crossing=id;
 }
}
// Find the closest point on an actual navigable line, even where a
// river doubles back. Port 7 participates in both southern routes.
function courseFor(x,z){
 let best=-1,err=130**2;
 water.forEach((row,id)=>{
  const line=row[4];
  for(let i=2;i<line.length;i+=2){
   const a=line[i-2],b=line[i-1],dx=line[i]-a,dz=line[i+1]-b;
   const t=Math.min(1,Math.max(0,((x-a)*dx+(z-b)*dz)/(dx*dx+dz*dz||1)));
   const d=(x-a-t*dx)**2+(z-b-t*dz)**2;
   if(d<err){best=id;err=d}
  }
 });
 assert(best>=0,'unknown course '+x+','+z);
 return best;
}
assert.equal(offing.length,27);
for(const [id,x,z,title,desc] of offing){
 const key='offing_'+id,other='inshore_'+id,waterId=courseFor(x,z);
 const view=index.get(other);
 assert(view&&!view.walk&&index.get(key)?.y==='64',key);
 add(key,'offing',title,desc,'sea/'+waterId+'/mark/'+id,water[waterId][2]);
 const close=actual?field(actual,other,1)[0]:[blocks(view.x),blocks(view.z)];
 if(actual)assert(actual.includes('OFFING id='+id+' pass=true '),key);
 const {at}=frames.at(-1);
 assert(Math.hypot(x-at[0],z-at[1])>Math.hypot(x-close[0],z-close[1]));
 Object.assign(frames.at(-1),{near:close,reef:[x,z]});
 index.delete(other);
}
assert.equal(shoals.length,8);
for(const [id,x,z,title,desc,a,b] of shoals){
 const key='shoal_'+id,other='bank_'+id,route='lake/'+a+'/'+b+'/'+id;
 const view=index.get(other);
 assert(view&&!view.walk&&index.get(key)?.y==='64',key);
 add(key,'shallows',title,desc,route,'水域参考图');
 const close=actual?field(actual,other,1)[0]:[blocks(view.x),blocks(view.z)];
 if(actual)assert(actual.includes('SHOAL id='+id+' pass=true '),key);
 const {at}=frames.at(-1);
 assert(Math.hypot(x-at[0],z-at[1])>Math.hypot(x-close[0],z-close[1]));
 Object.assign(frames.at(-1),{near:close,reef:[x,z]});
 index.delete(other);
 add('boat_glow_'+id,'shallows',title+'　暮色近景',desc,route,'水域参考图');
 frames.at(-1).reef=[x,z];
}
const vessels=["白帆港西堤立着三副晾帆架，靠岸一船船头吊着大木臂、备用桁杆卷着帆布，另一船挂单张白黄帆。","寒钟港钟架下是老岸堤，停着的两条渔船，一条挂着褐色渔网，另一条甲板上堆着鱼篓。","琥珀津八角渡亭前停着宽窄两条船，宽船撑黄白布棚、底下摆着成排座板，旁边是条窄敞船。","南汐湾堤外建着高脚屋，货船上码着黄草捆，旁边打鱼小船的两根挑杆直伸向水面。","霜帆城高尖顶船棚旁，近处小船横搭木梁搁着备用桅杆，对面停着条巨帆海船。","北岬城方基大灯塔底下停着蓝白舷侧的警戒船，帆布都卷收在横桁上。","盐崖城岸上立着锥顶盐仓，靠岸船里用淡色布盖着盐货，上头还压着木条。","双桅城堤头竖着信号桅，泊船的两副桅杆都收了帆，木箱就码在两桅中间。","琥珀城长廊上方是圆顶商馆，底下停着条支红黄布篷的小船，里头排着座板。"];
const wharves=[
 {
  "yard": "棚边布垛",
  "yardText": "白帆港主路与裁帆棚之间有一小垛白帆布，旁边放着灰布和蓝色盖布。",
  "works": "一侧是奶白色拱孔长堤，尽头立着三幅高低不等的白帆，另一侧堤身较短。"
 },
 {
  "yard": "鱼市木案",
  "yardText": "寒钟港鱼市边那张卸货木案上摆着干海带，木案外面连着一条土路。",
  "works": "高大的钟楼架在临水厚岩堤上，正对着一条低矮的短石堤，走到近处很容易认出来。"
 },
 {
  "yard": "弯道砖土",
  "yardText": "琥珀津靠近弯道的位置堆叠着红砖和陶土，从路边绕过时正好能看到。",
  "works": "浅色台阶直接伸进水里，旁边是一道弯弧长堤，岸边立着红白相间的亭子。"
 },
 {
  "yard": "红土坡下",
  "yardText": "南汐湾的红土坡下面堆着草捆和晒干的海带，紧贴着坡脚排开。",
  "works": "岸边立着三栋高脚仓，仓底留有拱洞，正对面的岸边是一排木桩栈堤。"
 },
 {
  "yard": "土路木排",
  "yardText": "霜帆城拖运土路旁分排码着修船木材，能看到原木和剥去树皮的长木。",
  "works": "这里的堤身用原木框住石块垒成，靠岸上方建着陡顶船棚，轮廓很清楚。"
 },
 {
  "yard": "车辙煤石",
  "yardText": "北岬城货场里有低矮的黑煤堆和深灰石堆，紧挨着它们能看到车辙。",
  "works": "黑石高脊上立着一座高塔，对面是一条低矮的石堤，从水面望过去很醒目。"
 },
 {
  "yard": "锥顶仓前",
  "yardText": "盐崖城几座锥顶仓门前立着白盐垛，从仓前经过就能看见。",
  "works": "岸边排着白石盐池和晾盐楼，高一点的岸上能看到锥顶盐仓。"
 },
 {
  "yard": "谷仓空场",
  "yardText": "双桅城谷仓边码着成摞的粮捆，旁边留出一块用来转车的空场。",
  "works": "港边立着两根信号桅，堤身有木石两种路段，岸上能看到两具不等高的起重绞架。"
 },
 {
  "yard": "路边石场",
  "yardText": "琥珀城路边的石料场里摆有红砂岩和浅砂岩，路过时都能看清。",
  "works": "暖红砖与浅砂岩堤两侧各有方形和半圆望台，岸上是大商馆的铜绿穹顶。"
 }
];
const work=['晾帆架','堤上钟架','水边渡亭','高脚小屋','尖顶船棚','方基灯塔','圆形盐仓','信号桅','圆顶商馆'];
for(let i=0;i<ports.length;i++){
 const [t,x,z]=ports[i],town=names[t],lake=i<4;
 for(const [part,title] of Object.entries({harbour:'全景',berth:'从水上进港',mole:'沿岸实景',cape:'防波堤实景',yard:wharves[i].yard,craft:work[i],pier:'沿堤步行',slip:'临水台阶',boat_home:'从水面看港口'})){
  const caption={berth:vessels[i],cape:wharves[i].works,yard:wharves[i].yardText,pier:'商船固定停靠，走栈桥、过跳板就能上甲板。',slip:letters.P,boat_home:'临水台阶位于防波堤内，最低一级的木板略高于水面。'}[part]||letters['guideP'+i];
  add(part+'_'+i,lake?'town':'city',town+'　'+title,caption,...portRoute(i,part));
  Object.assign(frames.at(-1),{port:i,town:t,slip:[x,z]});
 }
}
const order=groups.map(g=>g[0]);
frames.sort((a,b)=>order.indexOf(a.group)-order.indexOf(b.group));
assert.equal(frames.length,index.size);
assert.equal(new Set(frames.map(x=>x.key)).size,index.size);
const records={groups,frames,titles:ports.map(([t])=>names[t]),hint:letters.S};
assert(template.includes('@RECORDS@'));
fs.writeFileSync(path.join(folder,'coasts.html'),template.replace('@RECORDS@',JSON.stringify(records).replace(/</g,'\\u003c')));
console.log('Guide',frames.length,'scenes,',frames.filter(x=>x.paired).length,'matching pairs,',frames.filter(x=>x.end).length,'short journeys',actual?'measured':'preview');
