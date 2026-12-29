package cn.crownatlas;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.StringJoiner;

import static cn.crownatlas.Routes.*;

/** A stand-alone street index. No game runtime, remote assets or browser fetches. */
final class Directory {
    public static void main(String[] args) throws Exception{
        if(args.length!=1)throw new IllegalArgumentException("output directory required");
        write(new File(args[0]));
    }
    private Directory(){}
    private static String quote(String text){
        return "\"" + text.replace("\\","\\\\").replace("\"","\\\"").replace("<","\\u003c")
                .replace("\n","\\n").replace("\r","\\r") + "\"";
    }
    private static String pair(int x,int z){return x+","+z;}
    private static String stall(CityForum.Stall kind){
        return switch(kind){
            case BALANCE->"公秤台"; case ORE->"矿样摊"; case TOOLS->"铁具摊";
            case FLETCHER->"制箭摊"; case BOOKS->"书卷摊"; case SCRIBE->"抄写案";
            case NAVIGATOR->"海图罗盘摊"; case DYER->"染布摊"; case LOOM->"织机摊";
            case FLAGS->"旌旗摊"; case FELT->"毛毡摊"; case FISH->"熏鱼摊";
            case ICE->"切冰摊"; case SALT->"粗盐摊"; case TIMBER->"木料锯台";
            case HERBS->"药草摊"; case CANDLES->"灯烛摊"; case HONEY->"蜂蜡摊";
            case AMBER->"琥珀摊"; case SPICES->"香料摊"; case GRAIN->"粮袋摊"; case PRODUCE->"果蔬摊";
        };
    }
    private static String local(CityPlan c,int x,int z){return pair(c.rx(x,z),c.rz(x,z));}
    private static String shape(CityPlan c){
        var poly=new StringJoiner(" ");
        for(int q=0;q<4;q++){
            int sx=CityPlan.sx(q),sz=CityPlan.sz(q);
            Perimeter wall=c.outline[q];
            for(int i=0;i<wall.span.length;i++){
                int index=q%2==0?i:wall.span.length-1-i;
                int difference=wall.lo+index,total=wall.span[index];
                poly.add(pair(sx*((total+difference)/2),sz*((total-difference+1)/2)));
            }
        }
        return quote(poly.toString());
    }
    /** Use the same two levels of paved street and the same obstacles as the world. */
    private static String lanes(CityStreets streets,CityForum forum,boolean main){
        StringBuilder d=new StringBuilder();
        int r=streets.r;
        for(int z=-r;z<=r;z+=3){
            int start=0;
            boolean inside=false;
            for(int x=-r;x<=r+1;x++){
                int type=forum.tile(x,z);
                boolean road=main?type>=CityForum.WAY:type==CityForum.PATH;
                if(road&&!inside)start=x;
                if(!road&&inside)d.append('M').append(start).append(' ').append(z).append('h').append(x-start);
                inside=road;
            }
        }
        return quote(d.toString());
    }
    private static String craft(YardTrade trade){
        return switch(trade){
            case POTTERY->"陶窑"; case BRINERY->"腌鱼棚"; case WAX_SHED->"蜂蜡棚";
            case BLOOMERY->"炼铁炉"; case WOODSHED->"柴棚"; case OIL_PRESS->"榨油架";
            case SPICE_MILL->"香料臼"; case PAPER_SHED->"晒纸棚"; case GRAIN_CRIB->"小粮仓";
            case FELTING->"擀毡棚"; case HARNESS->"马具棚"; case JOINERY->"木工棚";
            case WHEEL->"拉坯台"; case SALT->"晾盐槽"; case TAPERS->"浇烛台";
            case NAILS->"打钉台"; case SAWBUCK->"锯木架"; case CORK->"压塞台";
            case MORTAR->"石臼"; case LACQUER->"调漆台"; case MEAL->"石磨";
            case CARDING->"梳毛台"; case SADDLERY->"制鞍台"; case CUTTING->"切石台";
        };
    }
    // Keep coordinates local like the other directory entries. The last
    // two values for a shortcut locate its far mouth on the parent street.
    private static void backstreets(CityPlan c,StringJoiner plots){
        int ox=c.t.x(),oz=c.t.z(),id=c.t.id(),order=0;
        for(var a:LanePlan.at(id)){
            String photo=quote(a.photo(id,order++));
            int j=a.reach();
            String edge=pair(a.colX(j,0)-ox,a.colZ(j,0)-oz);
            if(a.through()){
                int l=a.left()-ox,r=a.right()-ox,t=a.top()-oz,b=a.bottom()-oz;
                int x=a.colX(-1,0)-ox,z=a.colZ(-1,0)-oz;
                String walk=(a.dir()==0?"向东走 ":"向南走 ")+(j+1)+" 格";
                plots.add("["+quote("过街巷")+","+(l+r)*.5+","+(t+b)*.5+","+(r-l)*.5+","+(b-t)*.5+
                    ","+pair(x,z)+",0,"+quote(walk)+","+quote(c.district(x,z).label)+","+photo+","+edge+"]");
            }else{
                YardTrade work=YardTrade.choose(a.seed(id),c.style,a.ward(),a.home(),a.large());
                plots.add("["+quote(a.large()?"附屋":"作业台")+","+pair(a.centreX()-ox,a.centreZ()-oz)+","+
                    pair(a.spanX(),a.spanZ())+","+edge+",0,"+quote(craft(work))+","+quote(a.ward().label)+","+photo+"]");
            }
        }
    }
    private static String cityInfo(CityPlan c,CityStreets streets,CityForum forum,StringJoiner plots){
        String foot,stair,spur="",estate="";
        {
            Estate p=c.estate;
            estate=p.name;
            var route=new StringJoiner(" ");
            for(var a:p.approach)route.add(local(c,72+a.u(),-a.v()));
            for(var b:p.audience)route.add(local(c,72+b.u(),-b.v()));
            stair=route.toString();
            var turnoff=new StringJoiner(" ");
            for(var a:p.side)turnoff.add(local(c,72+a.u(),-a.v()));
            spur=turnoff.toString();
            foot=local(c,72+p.entry.u(),-p.entry.v());
            int a=(p.right-p.left)/2,b=(p.back-p.front)/2;
            plots.add("[\"宫城\","+local(c,72+(p.left+p.right)/2,-(p.front+p.back)/2)+","+
                (c.turn%2==0?pair(a,b):pair(b,a))+","+foot+",0,"+quote(p.name+"入口")+",\"宫城\"]");
            for(var room:new RoyalPlan.Stop[]{p.seat,p.room}){
                String pt=local(c,72+room.u(),-room.v());
                plots.add("["+quote(room==p.seat?"接见处":p.annex)+","+pt+",3,3,"+pt+",0,"+quote(p.name)+",\"宫城\"]");
            }
        }
        for(var yard:streets.courts){
            String use=switch(yard.kind()){
                case 1->"马厩院";case 2->"集市";case 3->"铁匠院";
                default->throw new IllegalArgumentException("court "+yard);
            };
            // The paving at (-15,14) in RelicSite's own frame.
            int x=yard.x(),z=yard.z(),d=yard.turn();
            int u=x-15*DX[d]-14*DZ[d],v=z+14*DX[d]-15*DZ[d];
            plots.add("["+quote(use)+","+pair(x,z)+",15,15,"+pair(u,v)+",0,"+quote(CivicForm.label(c,yard.kind()))+","
                +quote(c.district(x,z).label)+","+quote("yard_"+c.t.id()+"_"+yard.kind())+"]");
        }
        for(int d=0;d<4;d++){
            int x=DX[d],z=DZ[d];
            if(!c.hasGate(d))continue;
            plots.add("[\"城门\","+pair(c.gateX(d,0),c.gateZ(d,0))+","+(x==0?"7,9":"9,7")+","+pair(c.gateX(d,18),c.gateZ(d,18))
                +",0,"+quote("东南西北".charAt(d)+"侧"+FortPurpose.label(c,d))+",\"城防\","+quote(DistrictViews.photo(c,d))+"]");
        }
        var q=new StringJoiner(",","[","]");
        for(var ward:CityPlan.Ward.values()){
            StringBuilder mask=new StringBuilder();
            for(int z=-c.limit;z<=c.limit;z+=4){
                int x=-c.limit;
                while(x<=c.limit){
                    if(c.district(x,z)!=ward){x+=2;continue;}
                    int a=x;while(x<=c.limit&&c.district(x,z)==ward)x+=2;
                    mask.append("M").append(a).append(' ').append(z).append("h").append(x-a);
                }
            }
            q.add("["+quote(ward.label)+","+quote(mask.toString())+"]");
        }
        int gate=forum.gate;
        plots.add("["+quote(forum.landmark)+","+pair(forum.x,forum.z)+",2,2,"+
                pair(forum.x-4*DX[gate],forum.z-4*DZ[gate])+",0,\"广场旁\",\"商业街\"]");
        for(int i=0;i<forum.stands.size();i++){
            var spot=forum.stands.get(i);
            plots.add("[\"街摊\","+pair(spot[0],spot[1])+","+(gate%2==0?"3,1":"1,3")+
                    ","+pair(spot[0]-3*DZ[gate],spot[1]+3*DX[gate])+",0,"+quote(stall(forum.procession.get(i)))+
                    ",\"商业街\","+quote("stall_"+c.t.id()+"_"+i)+"]");
        }
        backstreets(c,plots);
        return ",size:"+c.limit+",outline:"+shape(c)+",lanes:"+lanes(streets,forum,false)
                +",main:"+lanes(streets,forum,true)+",foot:["+foot+"],stair:"
                +quote(stair)+",estate:"+quote(estate)+",spur:"+quote(spur)+",market:"+c.market+",quarters:"+q;
    }
    static void write(File outputFolder) throws Exception{
        var album=new StringJoiner(",\n","[","]");
        var terrain=new java.util.HashMap<Integer,int[]>();
        var cameras=java.nio.file.Path.of("tools","production","src","main","resources","qa","atlasproof","terrain.tsv");
        for(String row:Files.readAllLines(cameras,StandardCharsets.UTF_8)){
            if(row.isBlank()||row.startsWith("#"))continue;
            var coords=java.util.Arrays.stream(row.strip().split("\\s+")).mapToInt(Integer::parseInt).toArray();
            if(coords.length!=10||coords[7]<0||coords[7]>3||terrain.put(coords[0],coords)!=null)
                throw new IllegalArgumentException("Bad city camera "+row);
        }
        if(terrain.size()!=24)throw new IllegalArgumentException("Missing city cameras");
        var towns=new StringJoiner(",\n","[","]");
        for(var t:Atlas.graph.towns){
            var plan=SettlementPlan.get(t.id());
            boolean city=t.kind()==4;
            CityPlan c=city?CityPlan.of(t):null;
            String scale=city?c.rank.label:plan.scale.label;
            var plots=new StringJoiner(",","[","]");
            int rowHouses=0,rowCount=0;
            for(var p:plan.plots){
                boolean vertical=DX[p.face()]==0;
                String ward=city?c.district(p.x()-t.x(),p.z()-t.z()).label:"";
                var row=city?plan.streets.row(p):null;
                String tag="null";
                if(row!=null){
                    rowHouses++;
                    if(row.index()==0)rowCount++;
                    tag=quote(p.floors()+" 层，"+row.count()+" 户连排");
                }
                plots.add("["+quote(p.use().label)+","+(p.x()-t.x())+","+(p.z()-t.z())+","
                        +(vertical?p.a():p.b())+","+(vertical?p.b():p.a())+","
                        +(p.doorX()-t.x())+","+(p.doorZ()-t.z())+","+p.floors()+","+tag+","+quote(ward)+"]");
            }
            String detail=city?cityInfo(c,plan.streets,plan.forum,plots):"";
            String title=t.name().isBlank()?scale+"（"+t.x()+"，"+t.z()+"）":t.name();
            if(city){
                var e=c.estate;
                int high=Integer.MIN_VALUE,low=Integer.MAX_VALUE;
                for(int z=-c.limit;z<=c.limit;z++)for(int x=-c.limit;x<=c.limit;x++){
                    if(plan.forum.tile(x,z)<=0)continue;
                    int y=(int)Math.floor(c.height(x,z));
                    high=Math.max(high,y);low=Math.min(low,y);
                }
                String key=e.key.toLowerCase(java.util.Locale.ROOT);
                var photos=new StringJoiner(",","[","]");
                for(String image:new String[]{"street_"+key,"ward_"+key,"street_"+key+"-end","roof_"+key,"hall_"+key,
                        "survey_"+t.id(),"portal_"+key,"outwork_"+key,"lane_"+key,"court_"+key,"slope_"+t.id()})
                    photos.add(quote("photos/"+image+".jpg"));
                var shot=terrain.get(t.id());
                if(shot==null)throw new IllegalArgumentException("Missing city slope "+t.id());
                var doors=new StringJoiner(",","[","]");
                for(int side=0;side<4;side++)if(c.hasGate(side))
                    doors.add("["+quote("东南西北".charAt(side)+"侧"+FortPurpose.label(c,side))+","+
                        pair(t.x()+c.gateX(side,0),t.z()+c.gateZ(side,0))+"]");
                var spots=new StringJoiner(",","[","]");
                for(var station:new DistrictViews.Station[]{DistrictViews.portal(c,true,4),
                        DistrictViews.portal(c,false,-6),DistrictViews.lane(c,1),DistrictViews.court(c,0,-10)})
                    spots.add("["+quote(station.label())+","+pair(station.x(),station.z())+"]");
                var stations=new StringJoiner(",","[","]");
                for(var mark:new RoyalPlan.Stop[]{e.entry,e.seat,e.room})
                    stations.add("["+pair(RoyalPlan.x(c,mark),RoyalPlan.z(c,mark))+"]");
                int d=plan.forum.gate, at=c.capital()?64:52;
                album.add("{name:"+quote(title)+",realm:"+quote(c.style.realm)+",rank:"+quote(scale)
                    +",before:"+quote("photos/previous_slope_"+t.id()+".jpg")+",slope:["+shot[7]+","+pair(shot[8],shot[9])+"]"
                    +",realmId:"+c.style.ordinal()+",key:"+quote(key)+",id:"+t.id()+",estate:"+quote(e.name)
                    +",annex:"+quote(e.annex)+",street:["+pair(t.x()+DX[d]*at-DZ[d]*3,t.z()+DZ[d]*at+DX[d]*3)
                    +"],city:["+pair(t.x(),t.z())+"],stops:"+stations+",images:"+photos+",landmark:"+quote(plan.forum.landmark)
                    +",count:"+plan.plots.size()+",rise:"+(high-low)+",gate:"+quote("东南西北".charAt(d)+"门")
                    +",rows:"+rowCount+",joined:"+rowHouses+",doors:"+doors+",views:"+spots+"}");
            }
            towns.add("{id:"+t.id()+",name:"+quote(title)+",realm:"+quote(plan.land.realm)+",scale:"+quote(scale)
                    +",x:"+t.x()+",z:"+t.z()+",city:"+city+detail+",lots:"+plots+"}");
        }
        var sites=new StringJoiner(",\n","[","]");
        for(var s:Atlas.graph.places){
            String title=WaysidePlan.label(s);
            int x=s.x(),z=s.z(),dx=WaysidePlan.approachX(s)-x,dz=WaysidePlan.approachZ(s)-z;
            sites.add("{name:"+quote(title)+",realm:"+quote(Tradition.region(x,z).realm)+",cue:"+quote(SpurSurvey.hint(s))
                +",scale:\"沿途地标\",x:"+x+",z:"+z+",cross:["+pair(s.footX()-x,s.footZ()-z)
                +"],lots:[["+quote(title)+",0,0,15,15,"+pair(dx,dz)+",0,\"入口\",\"\"]]}");
        }
        Files.createDirectories(outputFolder.toPath());
        var template=Files.readString(java.nio.file.Path.of("tools","cities.html"),StandardCharsets.UTF_8);
        Files.writeString(outputFolder.toPath().resolve("cities.html"),template.replace("@CITIES@",album.toString()),StandardCharsets.UTF_8);
        Files.writeString(outputFolder.toPath().resolve("directory.html"),PAGE.replace("@TOWNS@",towns.toString())
            .replace("@SITES@",sites.toString()),StandardCharsets.UTF_8);
    }

    private static final String PAGE = """
<!doctype html>
<html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>山河行记 | 城镇街巷簿</title>
<style>
:root{color-scheme:dark;--gold:#dfbb76;--pale:#efe6d3;--line:#536158;--muted:#bbbfb3}
*{box-sizing:border-box}
body{max-width:1420px;margin:auto;padding:28px 4% 44px;background:#182421;color:var(--pale);font:16px/1.65 "Microsoft YaHei",sans-serif}
header,.title,.pair{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
small,footer,p,.sub{font-size:14px;color:var(--muted)}small{letter-spacing:.12em}
h1,h2{font-family:"STSong","SimSun",serif;line-height:1.3;margin:.28em 0}
h1{font-size:clamp(36px,5vw,58px);letter-spacing:.08em}h2{font-size:32px;color:var(--gold)}
a,b,output{color:var(--gold)}a{text-underline-offset:5px}
form{display:flex;flex-wrap:wrap;align-items:end;gap:12px;border-block:1px solid var(--line);padding:15px 0 19px;margin:10px 0 22px}
label{flex:1 0 122px;color:var(--muted);font-size:14px}label:first-child{flex-grow:2}.pos{flex-basis:84px}
input,select,button{font:inherit;color:var(--pale);background:#202f2b;border:1px solid var(--line);padding:9px;cursor:pointer}
input,select{width:100%;display:block;margin-top:4px;font-size:16px;min-height:45px}input{cursor:text}
button:hover,button[aria-pressed=true]{color:#ffe0a2;background:#35483e;border-color:var(--gold)}
button:focus-visible,a:focus-visible,input:focus-visible,select:focus-visible{outline:2px solid var(--gold)}
main{display:grid;grid-template-columns:minmax(200px,1fr) minmax(380px,2.6fr) minmax(255px,1.25fr);gap:20px}
article,aside{min-width:0}.scroll{max-height:68vh;overflow:auto;scrollbar-color:#687669 #182421}
.row{display:block;width:100%;text-align:left;border:0;border-bottom:1px solid #394941;background:none;padding:10px 9px}
.row[aria-pressed=true]{box-shadow:inset 3px 0 var(--gold)}.row span{font-size:13px;color:var(--muted)}
.caption{padding:10px 0;border-bottom:1px solid var(--line);color:var(--gold)}
#legend{display:flex;flex-wrap:wrap;gap:6px 13px;margin:6px 0 14px;font-size:13px}
#legend i{display:inline-block;width:11px;height:11px;margin-right:5px}
svg{display:block;width:100%;background:#e7d6af;margin:12px 0;border:5px double #806942}
svg text{font-family:"Microsoft YaHei",sans-serif;fill:#251e15;text-anchor:middle;pointer-events:none}
svg g[data-n]{cursor:pointer}g[data-n]:hover rect{stroke:#993e2c;stroke-width:1.7}
#note{min-height:54px;color:#ffdda0}#none{padding:20px 0}footer{border-top:1px solid var(--line);padding-top:16px;margin-top:20px}
.visits{display:flex;gap:8px 17px;align-items:baseline;flex-wrap:wrap;font-size:15px}
#focus{margin-left:auto;min-height:36px;font-size:14px;padding:4px 9px}
#detail{display:flex;align-items:baseline;gap:9px;justify-content:space-between;flex-wrap:wrap}
#detail a{font-size:13px;white-space:nowrap}#note{flex:1 1 265px}
.visits a[aria-current=true]{color:#ffe7b7;text-decoration-thickness:3px}
#portrait{display:block;text-decoration:none;margin-top:12px}#portrait[hidden]{display:none}
#portrait img{display:block;width:100%;aspect-ratio:16/9;object-fit:cover;border:3px double #bd9d65}
#portrait span{display:block;font-size:14px;padding:4px 0 8px}
#portrait:not([hidden])~#places{max-height:47vh}
@media(max-width:960px){main{grid-template-columns:1fr 1fr}aside:first-child{grid-column:1/-1}#towns{max-height:180px}}
@media(max-width:650px){main{grid-template-columns:1fr}.scroll{max-height:360px}h2{font-size:28px}}
</style>
<header><div><small>CROWN ATLAS &nbsp; / &nbsp; TRAVELLER'S DIRECTORY</small><h1>城镇街巷簿</h1></div><a href="itinerary.html">查路线</a><a href="cities.html">二十四城实景</a><a href="journey.html">驿道与墓穴</a><a href="index.html">旅行手册</a></header>
<p>输入 F3 里的 X 和 Z，按直线距离找最近的入口。试试搜「连排」「药草摊」「沉水墓室」，或选「沿途地标」查看 1,326 处路上的去处。</p>
<nav class="visits" aria-label="实景分类"><small>按实景看</small><a href="#markets" id="markets">50 个街摊</a><a href="#courts" id="courts">72 座院子</a><a href="#gates" id="gates">74 座城门</a><a href="#lanes" id="lanes">112 条过街巷</a><a href="#yards" id="yards">167 处附屋和作业台</a><span class="sub">点照片看大图</span></nav>
<form id="filters">
<label>名称<input type="search" id="query" placeholder="地名、府名或地标"></label>
<label>地区<select id="realm"><option value="">全部地区</option></select></label>
<label>类别<select id="scale"><option value="">全部聚落</option></select></label>
<label>街区<select id="ward"><option value="">全部街区</option></select></label>
<label>用途<select id="use"><option value="">全部用途</option><option>公共院落</option><option>附屋和作业台</option></select></label>
<label class="pos">X<input id="x" type="number" step="any" placeholder="东西"></label>
<label class="pos">Z<input id="z" type="number" step="any" placeholder="南北"></label>
<button type="reset">清空</button>
</form>
<div id="none" role="status" hidden>没有符合条件的地点。请换个地名或放宽筛选条件。</div>
<main>
<aside><div class="caption" id="total"></div><div class="scroll" id="towns"></div></aside>
<article id="current">
<div class="title"><h2 id="name"></h2><span id="region" class="sub"></span><a id="chartLink" href="itinerary.html">查到这里的路</a><button type="button" id="focus" aria-pressed="false">看附近街巷</button></div>
<div id="origin"></div>
<svg id="map" xmlns="http://www.w3.org/2000/svg" aria-label="街区示意图，北向上，东向右"></svg>
<div id="legend"></div>
<p id="hint"></p>
<div id="detail"><div id="note" aria-live="polite"></div><a id="anchor" hidden>此处链接</a></div>
</article>
<aside id="list"><div class="caption" id="count"></div><a id="portrait" hidden target="_blank" rel="noopener"><img id="preview" alt=""><span id="caption"></span></a><div class="scroll" id="places"></div></aside>
</main>
<footer>北在上，东在右。坐标以方块为单位，向北走 Z 减小。街巷与分区只作辨向，入口取自地图生成数据。港口附属建筑不计入本簿。建筑用途不代表已有商人或任务。</footer>
<script>
const data=@TOWNS@;
const ways=@SITES@;
const all=data.concat(ways),outdoor=new Set(ways.map(t=>t.name));
const pigments={'贵族区':'#c6b0d1','平民区':'#c2d1a6','贫民区':'#d5b49c','商业街':'#e8c46d','宫城':'#a47a41'};
const el=id=>document.getElementById(id),val=id=>el(id).value,txt=(id,s)=>el(id).textContent=s;
const fill=(id,arr)=>[...new Set(arr)].sort((a,b)=>a.localeCompare(b,'zh')).forEach(s=>el(id).add(new Option(s,s)));
fill('realm',all.map(t=>t.realm));fill('scale',all.map(t=>t.scale));
fill('ward',data.flatMap(t=>t.lots.map(p=>p[9])).filter(Boolean));
fill('use',all.flatMap(t=>t.lots.map(p=>p[0])));
let town,point,selected,rows,zoom=false;
const xy=(x,z)=>'X '+x+'  /  Z '+z;
const distance=(t,p)=>point?Math.hypot(t.x+(p?p[5]:0)-point[0],t.z+(p?p[6]:0)-point[1]):0;
const metres=d=>point?'　'+Math.round(d)+' 格':'';
const visits={markets:'街摊',courts:'公共院落',gates:'城门',lanes:'过街巷',yards:'附屋和作业台'};
const prefix={markets:'stall_',courts:'yard_',lanes:'cutway_',yards:'annex_'};
const section=p=>p[0]==='城门'?'gates':Object.keys(prefix).find(k=>p[10]?.startsWith(prefix[k]));
const visible=p=>(!val('use')||p[0]===val('use')||val('use')===visits[section(p)])&&(!val('ward')||p[9]===val('ward'));
const button=(target,label,info,click)=>{
 const b=document.createElement('button'),line=document.createElement('span');
 b.type='button';b.className='row';line.textContent=info;
 b.append(label,document.createElement('br'),line);b.onclick=click;el(target).append(b);return b;
};
function refresh(){
 for(const [id,use] of Object.entries(visits))el(id).setAttribute('aria-current',String(val('use')===use));
 point=val('x')!==''&&val('z')!==''?[+val('x'),+val('z')]:null;
 const query=val('query').trim();
 const base=val('scale')==='沿途地标'||outdoor.has(val('use'))?ways:query?all:data;
 const matches=base.filter(t=>(t.name.includes(query)||t.estate?.includes(query)||t.cue?.includes(query)||t.lots.some(p=>visible(p)&&[p[0],p[8],p[9]].some(s=>s?.includes(query))))&&(!val('realm')||t.realm===val('realm'))&&
 (!val('scale')||t.scale===val('scale'))&&t.lots.some(visible))
 .map(t=>({t,d:val('use')||val('ward')||t.cross?Math.min(...t.lots.filter(visible).map(p=>distance(t,p))):distance(t)}))
 .sort((a,b)=>a.d-b.d);
 txt('total',(base===ways?'沿途地标':base===data?'聚落':'地点')+'　'+matches.length+' / '+base.length);
 el('towns').replaceChildren();el('none').hidden=!!matches.length;
 for(const id of ['current','list'])el(id).hidden=!matches.length;
 for(const {t,d} of matches){
  const b=button('towns',t.name+metres(d),t.realm+'　'+(t.cross?xy(t.x,t.z):t.scale),()=>show(t,b));
  b.t=t;
 }
 if(matches.length)show(matches[0].t,el('towns').firstChild);
 el('towns').scrollTop=0;
}
function show(t,b){
 town=t;
 el('chartLink').hidden=t.id==null;
 if(t.id!=null)el('chartLink').href='itinerary.html#land/'+(t.id===0?1:0)+'/'+t.id;
 el('focus').hidden=!t.city;
 if(!t.city)zoom=false;
 for(const row of el('towns').children)row.setAttribute('aria-pressed',row===b);
 txt('name',t.name);txt('region',t.realm+'　'+t.scale+(t.estate?'　'+t.estate:''));
 txt('origin',t.cross?'大路岔口　'+xy(t.x+t.cross[0],t.z+t.cross[1]):'聚落中心　'+xy(t.x,t.z)+metres(distance(t)));
 txt('hint',t.cross?(t.cue?'在岔口找'+t.cue+'，沿小路走到入口。':'沿小路走到入口。')+'红点是入口，虚线只指方向。':val('use')===visits.lanes?'红点和绿点是巷子两头的街口。可以从任一头穿过去。':val('use')===visits.yards?'红点是街边入口。选「看附近街巷」可以找到附屋和作业台。':'数字对应入口表。选中建筑查看门外坐标，红点标出入口。');
 el('legend').innerHTML=t.city?Object.entries(pigments).map(([label,c])=>'<span><i style="background:'+c+'"></i>'+label+'</span>').join(''):'';
 rows=t.lots.map((p,i)=>({p,i,d:distance(t,p)})).filter(r=>visible(r.p)).sort((a,b)=>a.d-b.d);
 const query=val('query').trim();
 if(query&&!t.name.includes(query)&&!t.estate?.includes(query)){
   const exact=p=>[p[0],p[8],p[9]].some(s=>s?.includes(query));
   rows.sort((a,b)=>Number(exact(b.p))-Number(exact(a.p)));
 }
 if(query&&t.estate?.includes(query))rows.sort((a,b)=>Number(b.p[9]==='宫城')-Number(a.p[9]==='宫城'));
 txt('count','入口　'+rows.length+' / '+t.lots.length);
 el('places').replaceChildren();
 for(const r of rows){
  const p=r.p;
  r.button=button('places',(r.i+1)+'　'+p[0]+'　'+(p[8]||p[7]+' 层'),(p[9]?p[9]+'　':'')+xy(t.x+p[5],t.z+p[6])+metres(r.d),()=>mark(r.i));
 }
 el('places').scrollTop=0;mark(rows[0].i);
}
function mark(i){
 selected=i;const p=town.lots[i];
 el('portrait').hidden=!p[10];
  el('anchor').hidden=!p[10];
  if(p[10]){
   el('anchor').href='#'+section(p)+'/'+p[10];
  el('preview').src=el('portrait').href='photos/'+p[10]+'.jpg';
  txt('caption',town.name+'　'+p[8]);
  el('preview').alt=town.name+'的'+p[8]+'实景，打开大图';
 }
 for(const r of rows)r.button.setAttribute('aria-pressed',r.i===i);
 txt('note',(i+1)+'　'+p[0]+'　'+(p[8]||'门外')+'　'+xy(town.x+p[5],town.z+p[6])+metres(distance(town,p))
  +(p[11]!=null?'　另一头在 '+xy(town.x+p[11],town.z+p[12]):'')
 +(town.estate&&p[9]==='宫城'?
   (p[0]==='宫城'?'':'　街口 '+xy(town.x+town.foot[0],town.z+town.foot[1]))+'　浅黄线通往接见处，青线通往偏房。'
   :p[0]==='宫城'?'　从 '+xy(town.x+town.foot[0],town.z+town.foot[1])+' 拾级而上。':''));
 draw();
}
function draw(){
 const t=town,m=el('map'),r=t.city?t.size+10:t.cross?Math.max(35,...t.cross.map(Math.abs))+10:Math.max(74,...t.lots.map(p=>Math.max(Math.abs(p[1])+p[3],Math.abs(p[2])+p[4])+12));
 const close=t.city&&zoom,focus=t.lots[selected];
 el('focus').setAttribute('aria-pressed',String(close));
 txt('focus',close?'看全城':'看附近街巷');
 const scale=close?Math.min(r,47):r;
 const clamp=x=>Math.min(r-scale,Math.max(scale-r,x));
 const left=close?clamp(focus[1])-scale:-r,top=close?clamp(focus[2])-scale:-r;
 m.setAttribute('viewBox',[left,top,2*scale,2*scale].join(' '));
 const size=close?2.55:t.city?8.8:t.cross?r/17:4.5;
 let s='<defs><pattern id="grid" width="16" height="16" patternUnits="userSpaceOnUse"><path d="M16 0H0V16" stroke="#ab9265" stroke-width=".45" fill="none"/></pattern></defs>';
 s+='<rect x="'+left+'" y="'+top+'" width="100%" height="100%" fill="url(#grid)"/>';
 if(t.city){
  s+='<defs><clipPath id="wall"><polygon points="'+t.outline+'"/></clipPath></defs><g clip-path="url(#wall)">';
  t.quarters.forEach(([name,path])=>s+='<path d="'+path+'" stroke="'+pigments[name]+'" stroke-width="4.1" fill="none"/>');
  s+='<path d="'+t.lanes+'" fill="none" stroke="#eee0be" stroke-width="3.2"/>';
  s+='<path d="'+t.main+'" fill="none" stroke="#fff8e3" stroke-width="3.2"/></g>';
  s+='<polygon points="'+t.outline+'" fill="none" stroke="#655642" stroke-width="6"/>';
 }
 if(t.cross){
  const u=t.lots[0][5],v=t.lots[0][6];
  s+='<path d="M'+t.cross.join(' ')+' L'+u+' '+v+'" stroke="#755638" stroke-dasharray="3 2" stroke-width="1.5"/>';
  s+='<circle cx="'+t.cross[0]+'" cy="'+t.cross[1]+'" r="2" fill="#476458"/>';
  s+='<text x="0" y="'+(-r+size*2)+'" font-size="'+size+'">绿点为大路岔口</text>';
 }else if(!t.city)s+='<path d="M-'+r+' 0H'+r+' M0 -'+r+'V'+r+'" stroke="#f8ebca" stroke-width="8"/>';
 s+='<text x="'+(left+2*scale-size*3)+'" y="'+(top+2*size)+'" font-size="'+size+'">↑ 北</text>';
 let picked='';
 for(let i=0;i<t.lots.length;i++){
  const p=t.lots[i],[label,x,z,a,b,u,v]=p,on=selected===i;
  const lane=p[11]!=null,work=p[10]?.startsWith('annex_');
  const fill=on?'#9a4028':lane?'#faf2d7':work?'#79542f':p[0]==='宫城'?pigments['宫城']:!p[7]?'#907345':p[7]===1?'#967049':'#476458';
  const offset=s.length;
  s+='<g '+(visible(p)?'data-n="'+i+'"':label==='宫城'&&t.estate&&t.lots[selected]?.[9]==='宫城'?'':'opacity=".22"')+'><title>'+label+'　'+xy(t.x+u,t.z+v)+'</title>';
  if(work)s+='<path d="M'+u+' '+v+' L'+x+' '+z+'" stroke="'+(on?'#9a4028':'#fff9dd')+'" stroke-width="1.85"/>';
  if(lane)s+='<path d="M'+u+' '+v+' L'+p[11]+' '+p[12]+'" stroke="'+fill+'" stroke-width="'+(on?2.4:1.8)+'"/>';
  else s+='<rect x="'+(x-a-.5)+'" y="'+(z-b-.5)+'" width="'+(2*a+1)+'" height="'+(2*b+1)+'" fill="'+fill+'" stroke="'+(on?'#59281d':'#554836')+'" stroke-width="'+(close ? 0.28:on?1.6:.6)+'"/>';
  if(label==='宫城'){
   s+='<polyline points="'+t.stair+'" stroke="#fff6c9" stroke-width="5" fill="none"/>';
   if(t.spur)s+='<polyline points="'+t.spur+'" stroke="#94ddd9" stroke-width="3.5" fill="none"/>';
  }
  const marker=close?on?1:.65:on?size*.57:lane||work?1.35:size*.34;
  if(lane)s+='<circle cx="'+p[11]+'" cy="'+p[12]+'" r="'+marker+'" fill="#246342" stroke="#ffedb5" stroke-width="'+(close ? 0.27:.85)+'"/>';
  s+='<circle cx="'+u+'" cy="'+v+'" r="'+marker+'" fill="#b22f20" stroke="#ffedb5" stroke-width="'+(close ? 0.27:.85)+'"/>';
  if((!lane&&a>3&&!(label==='宫城'&&t.estate)&&(visible(p)||!val('use'))) || on){
   const inside=t.estate&&p[9]==='宫城';
   s+='<text x="'+(inside?u:x)+'" y="'+(inside?v-size*.8:lane||work?z-size*.85:z+size*.34)+'" font-size="'+size+'" style="fill:#fff5d9;paint-order:stroke;stroke:#513b28;stroke-width:'+(close ? 0.45:1.6)+'px">'+(i+1)+'</text>';
  }
  s+='</g>';
  if(on){picked=s.slice(offset);s=s.slice(0,offset);}
 }
 if(!t.city)s+='<path d="M-2 0H2M0 -2V2" stroke="#442e23" stroke-width="1"/>';
  m.innerHTML=s+picked;
}
el('focus').onclick=()=>{zoom=!zoom;draw()};
el('map').onclick=e=>{
 const g=e.target.closest('g[data-n]');if(!g)return;
 const i=+g.dataset.n;mark(i);
 const b=rows.find(r=>r.i===i).button;
 el('places').scrollTop=b.getBoundingClientRect().top-el('places').getBoundingClientRect().top+el('places').scrollTop;
};
el('filters').oninput=e=>{
 if(e.target===el('use')&&outdoor.has(val('use'))){el('scale').value='沿途地标';el('ward').value='';}
 if(e.target===el('use')&&val('use')&&!outdoor.has(val('use'))&&val('scale')==='沿途地标')el('scale').value='';
 if(e.target===el('scale')&&val('scale')==='沿途地标'){el('ward').value='';if(!outdoor.has(val('use')))el('use').value='';}
 if(e.target===el('scale')&&val('scale')!=='沿途地标'&&outdoor.has(val('use')))el('use').value='';
 refresh();
 };el('filters').onreset=()=>setTimeout(refresh,0);
el('filters').onsubmit=e=>{e.preventDefault();refresh()};
function visit(hash){
 const [view,key]=hash.slice(1).split('/'),use=visits[view];
 let target;
 if(view==='town'&&/^[0-9]+$/.test(key)){
  target=data.find(t=>t.id===Number(key));
  if(target)for(const id of ['query','scale','ward','realm','use'])el(id).value='';
 }else if(typeof use==='string'){
  for(const key of ['query','scale','ward','realm'])el(key).value='';
  el('use').value=use;
  if(key)target=data.find(t=>t.lots.some(p=>p[10]===key&&section(p)===view));
 }
 refresh();
 if(target){
  const row=Array.from(el('towns').children).find(b=>b.t===target);
  if(row){
   row.onclick();
   const hit=rows.find(r=>r.p[10]===key);
   if(hit){hit.button.onclick();el('places').scrollTop=hit.button.offsetTop-el('places').firstChild.offsetTop;}
   el('towns').scrollTop=row.offsetTop-el('towns').firstChild.offsetTop;
  }
 }
}
if(typeof window!=='undefined'){
 window.addEventListener('hashchange',()=>visit(location.hash));
 for(const key of Object.keys(visits))el(key).onclick=e=>{
  if(location.hash==='#'+key){e.preventDefault();visit(location.hash)}
 };
}
visit(typeof location==='undefined'?'':location.hash);
</script></html>
""";
}
