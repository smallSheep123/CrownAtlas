package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntUnaryOperator;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/** Publish the actual gate-to-gate traces, never straight chords from city
 * centres. The field book is offline. It doesn't change the world, touch a
 * save or collect the player's location. */
final class PassageBook {
    private PassageBook(){}
    private static String q(String s){
        if(!s.matches("[\\p{IsHan}a-zA-Z0-9_\\-]+"))throw new IllegalArgumentException("Bad atlas label "+s);
        return "\""+s+"\"";
    }
    private static String sequence(Collection<String> data){return "["+String.join(",\n",data)+"]";}
    private static String towns(Routes g){
        var result=new ArrayList<String>();
        var distinct=new HashSet<String>();
        for(var t:g.towns){
            if(!distinct.add(t.name())||t.id()!=result.size())throw new IllegalStateException("Settlement "+t);
            var plan=SettlementPlan.get(t.id());
            String scale=t.kind()==4?CityPlan.of(t).rank.label:plan.scale.label;
            result.add("["+q(t.name())+","+t.x()+","+t.z()+","+q(plan.land.realm)+","+q(scale)+"]");
        }
        return sequence(result);
    }

    private record End(int id,int dir){}
    // Preserve the surveyed lengths before rounding any drawing coordinates.
    private static String links(Routes g){
        var gates=new HashMap<Point,End>();
        for(var t:g.towns)for(int d=0;d<4;d++)
            if(gates.put(t.gate(d),new End(t.id(),d))!=null)throw new IllegalStateException("Shared gate "+t);
        var groups=new HashMap<Leg,RoadNotes.Board>();
        for(var m:g.markers){
            var b=g.notes.at(m);
            if(b!=null)groups.put(b.tangent(),b);
        }
        var result=new ArrayList<String>();
        int signs=0;
        for(int i=0;i<g.legs.size();i++){
            var first=g.legs.get(i);
            var start=gates.get(first.a());
            if(start==null||first.offset()!=0)continue;
            var coords=new ArrayList<Integer>();
            var marks=new ArrayList<String>();
            var next=first.a();int kind=first.type();
            // Retain the edge knots. Only extend the polyline along the
            // straight, surveyed part of the gate street outside the wall.
            var out=g.towns.get(start.id).entrance(start.dir);
            if(!out.equals(next)){coords.add((int)out.x());coords.add((int)out.z());}
            coords.add((int)next.x());coords.add((int)next.z());
            double length=0;
            End last;
            do{
                var l=g.legs.get(i++);
                if(l.type()!=kind||abs(length-l.offset())>1e-6||!l.a().equals(next))throw new IllegalStateException("Break "+l);
                length+=l.len();next=l.b();last=gates.get(next);
                var m=groups.get(l);
                if(m!=null){
                    var p=m.marker();
                    marks.add("["+p.x()+","+p.z()+","+m.left().town().id()+","+m.left().distance()+","+m.right().distance()+"]");
                }
                coords.add((int)round(next.x()));coords.add((int)round(next.z()));
            }while(last==null);
            var in=g.towns.get(last.id).entrance(last.dir);
            if(!in.equals(next)){coords.add((int)in.x());coords.add((int)in.z());}
            length+=out.dist(first.a())+in.dist(next);
            i--;
            int[] link=g.links.get(result.size());
            if(link[0]!=start.id||link[1]!=last.id||link[2]!=kind||
                    (kind==KING||kind==CART)!=!marks.isEmpty())throw new IllegalStateException("Link "+start+" "+last);
            signs+=marks.size();
            result.add("["+start.id+","+last.id+","+kind+","+round(length)+","+start.dir+","+last.dir+","+
                    coords.toString().replace(" ","")+","+sequence(marks)+"]");
        }
        if(result.size()!=g.links.size()||signs!=groups.size())throw new IllegalStateException("Missing routes "+result.size()+" "+signs);
        System.out.println("Passage book: "+g.towns.size()+" settlements, "+result.size()+" roads, "+signs+" boards.");
        return sequence(result);
    }

    private static final class Sounding {
        final List<Integer> pts=new ArrayList<>();
        double length;
        // Short chords along the water centre avoid measuring the staircase
        // introduced by rounding the channel coordinates to block columns.
        void add(int x,int z){
            if(!pts.isEmpty())length+=hypot(x-pts.get(pts.size()-2),z-pts.get(pts.size()-1));
            pts.add(x);pts.add(z);
        }
        void follow(int from,int to,IntUnaryOperator x,IntUnaryOperator z){
            int step=from<to?1:-1;
            for(int v=from;v!=to;v+=step){
                int px=x.applyAsInt(v),pz=z.applyAsInt(v);
                if(!Atlas.at(px,pz).water())throw new IllegalStateException("Dry fairway "+px+" "+pz);
                if((v-from)%12==0)add(px,pz);
            }
            add(x.applyAsInt(to),z.applyAsInt(to));
        }
        String json(int a,int b,String label){
            return "["+a+","+b+","+q(label)+","+round(length)+","+pts.toString().replace(" ","")+"]";
        }
    }
    static String waters(SkiffLines rowing){
        var entries=new ArrayList<String>();
        for(var c:Outflow.channels){
            var route=new Sounding();
            route.follow(c.head,c.end,c::x,c::z);
            rowing.river(entries.size(),route.pts);
            entries.add(route.json(-1,-1,c.name));
        }
        // Sea links are independent of the four lake landing places.
        for(var t:Tidewater.cities){
            var channel=new Sounding();
            channel.follow(350,t.riverMouth(),t::channelX,t::waterZ);
            rowing.channel(t.style(),channel.pts);
        }
        for(var pair:Tidewater.lanes){
            var a=Tidewater.cities[pair[0]];var b=Tidewater.cities[pair[1]];
            var route=new Sounding();
            route.follow(350,a.riverMouth(),a::channelX,a::waterZ);
            int first=route.pts.size();
            route.follow(a.x(),b.x(),x->x,x->a.sign()*(int)round(Tidewater.offshore(x)));
            rowing.lane(a.style(),b.style(),entries.size(),route.pts.subList(first,route.pts.size()));
            route.follow(b.riverMouth(),350,b::channelX,b::waterZ);
            entries.add(route.json(a.style(),b.style(),a.name()+"至"+b.name()));
        }
        return sequence(entries);
    }
    private static String ports(){
        var entries=new ArrayList<String>();
        for(var h:HarbourPlan.ALL){
            var t=Atlas.graph.towns.stream().filter(v->h.town.equals(v.name())).findFirst().orElseThrow();
            if((h.id>=4)!=(t.kind()==4)||t.x()!=h.x||abs(t.z()-h.z)!=(h.id<4?0:160))
                throw new IllegalStateException("Bad port "+h.town);
            int slip=HarbourPlan.SLIP,end=HarbourPlan.LIP;
            entries.add("["+t.id()+","+h.x(slip,end)+","+h.z(slip,end)+","+h.x(0,258)+","+h.z(0,258)+"]");
        }
        return sequence(entries);
    }

    // Sorted from the lake downstream. Bridge labels belong to the
    // atlas, locations come from the terrain's own plan.
    private static String shoals(){
        String[][] descriptions={
            {"沙脊磨坊船","浅脊上搁着一艘宽木船，船旁那扇大水轮早就不转了，夜里还能看见船上透出灯光。"},
            {"垂枝老柳洲","低洲那棵老柳的枝条一直垂到水面，水边木踏板上还亮着一盏矮灯，远看也挺显眼。"},
            {"半淹祈祷堂","半截身子泡在水里的小祈祷堂只剩残墙和缺角山墙，大拱窗下沿点着一根蜡烛。"},
            {"疏桩旧鱼梁","两排疏落木桩在浅水里围成尖角，一头搭着小棚，棚下挂着一盏灯。"},
            {"灰石断拱桥","灰石老桥从中间断成两截，两头各剩一道低石拱，桥头壁龛里还挂着一盏灯。"},
            {"草垛芦苇沙","小沙地上堆着三垛高低不一的金黄苇草，熄火的营地旁立着两支蜡烛。"},
            {"灰石鹅卵洲","水面露出一道细长的卵石洲，几块深灰色石头挨在一处，水道绕过了这片浅洲。"},
            {"枯木芦苇滩","水边长着丛丛芦苇，一根老树干倒在岸旁，浅水处还浮着几片睡莲。"}
        };
        // Suggested sample journey per site. These are NOT shipping services.
        int[][] legs={{0,1},{0,2},{1,2},{1,3},{0,2},{0,20},{0,2},{1,3}};
        if(legs.length!=LakeSpot.ALL.length||legs.length!=descriptions.length)
            throw new IllegalStateException("Unlabelled shoal");
        var entries=new ArrayList<String>();
        for(int i=0;i<legs.length;i++){
            var site=LakeSpot.ALL[i];
            String note=descriptions[i][1];
            if(site.id!=i+1||!note.matches("[\\p{IsHan}，。]+"))throw new IllegalArgumentException(note);
            entries.add("["+site.id+","+site.x+","+site.z+","+q(descriptions[i][0])+",\""+
                    note+"\","+legs[i][0]+","+legs[i][1]+"]");
        }
        return sequence(entries);
    }

    private static String offing(){
        String[][] captions={
            {"三叠灰板礁","三片冷灰岩板斜压成叠，背风面挂着薄雪，最高处垒着界石。"},
            {"高低杉子礁","北岬城港口外横着一片石岸，岛上错落立着几棵高低不一的云杉。"},
            {"斑石长短针","一根细长高岩针立在海里，旁侧配截短石桩，岩面带些白斑。"},
            {"弯月渔桩洲","弯月般的细长沙洲浮在浅水里，滩边齐齐插着一排旧渔桩。"},
            {"白纹吊架台","平顶石台横贯几道白盐纹，台面上搭着小棚和一副木吊架。"},
            {"四墩赭黄岩","四块赭黄色小岛散聚在一起，个头高低错开，远看十分扎眼。"},
            {"断阶斜砂岩","整块砂岩顺势斜插进海，坡顶还留着几级磨旧的石阶。"},
            {"破桅双峰礁","两座高低岩峰底部相连，高处峰顶斜插一截折桅，横梁下垂着碎帆。"},
            {"晾网短沙洲","低矮的短沙洲刚露出水面，两根木柱之间正拉着一张渔网。"},
            {"斜缝断砂礁","前缘断开的砂岩露在海面，当中斜斜劈出一道明显的裂缝。"},
            {"歪树红岩坡","暖红色岩坡贴着水面低伏，坡顶孤零零长着一棵歪金合欢。"},
            {"窄窗残墙礁","礁上只剩半截砂岩残墙，墙面中间留着一条细长的窄窗。"},
            {"雪顶长条礁","一道长条冷灰岩横卧在北路西头，岩顶平平盖着一层白雪。"},
            {"孤针断岩礁","海中孤立着一根细高的针峰，底部紧贴着一截矮石柱。"},
            {"宽窄裂灰礁","两片并排灰岩一高一矮，中间裂开大口，底下有海水穿流而过。"},
            {"吊链小杉岛","低矮小岛上长着几棵杉树，岸边木支架上还垂着半截铁链。"},
            {"齐断灰柱礁","成片的深灰色岩柱挤在一起，柱顶像是被人齐齐削断。"},
            {"叠片残雪礁","几层倾斜的片岩高低相叠，背海那一侧还沾着些许残雪。"},
            {"弯边雪礁脊","带雪的礁脊贴着海面低伏，边缘弯弯曲曲一直伸向东段。"},
            {"分尾沙砾洲","一道低矮的沙砾洲斜铺在水面，末端断开一小片独立的浅滩。"},
            {"掏底白纹崖","天然白岩带横穿峭壁，底部留着被潮水冲刷出的凹口。"},
            {"孤杆零散礁","两座海岛相邻，高处立着一根带横木的木杆，杆身可见白色斑点。"},
            {"落坡碎礁岬","冷灰色岩岬顺着一头渐渐放低，外侧水面散着几块碎礁。"},
            {"共脊双灰岩","两块深灰岩石蹲在河口外，底下共用着一道低矮的石脊。"},
            {"红黄双石壁","红黄两块石壁在河口各自立着，其中一侧长出金合欢树。"},
            {"豁口黑岩坑","黑色火山口朝水道一侧豁开，往里看能隐约见着一层暗红。"},
            {"并排黑石柱","东面出海河航道旁立着成片玄武岩柱，柱顶高低不齐。"}
        };
        if(Offing.ALL.length!=captions.length)throw new IllegalStateException("Unlabelled sea stack");
        var entries=new ArrayList<String>();
        for(int i=0;i<captions.length;i++){
            var rock=Offing.ALL[i];
            String caption=captions[i][1];
            if(rock.id!=i+1||!caption.matches("[\\p{IsHan}，。]+"))throw new IllegalArgumentException(caption);
            entries.add("["+rock.id+","+rock.x+","+rock.z+","+q(captions[i][0])+",\""+caption+"\"]");
        }
        return sequence(entries);
    }

    private static String crossings(){
        String[][] names={
            {"寒钟拱桥","出寒钟港最先见到这座冷灰高石拱，浅色拱边下映着一道深色水线。"},
            {"高堰水门桥","粗厚石墩托起云杉木斜撑，桥面正是高堰城通往水门的官道。"},
            {"霜桦长桥","两岸地势低平，云杉木排架接起两侧长引桥，斜斜跨过水面。"},
            {"鲱鱼湾桥","石墩架着云杉木斜撑，正中一孔最宽敞。"},
            {"南汐拱桥","这座拱桥以浅色暖砂石砌成，正中开着大拱，两边小拱紧贴岸边。"},
            {"卵石高桥","全程最高也最窄的一座，细长石柱配斜木撑，凌空托起一条窄山径。"},
            {"麦束官桥","浅色暖石墩与橡木斜撑架起石官道，一头连着纺锤城，一头通往麦束城。"},
            {"青蒲西渡桥","低矮河岸接出缓坡官道，一整排长橡木排架横过水面。"},
            {"琥珀津桥","深色石墩支起木斜撑与浅色木梁，整座桥身斜着通向岬堡与琥珀津。"},
            {"燧石官道桥","黑色石脚浸在水中，上面架起长长的木排架官道，往来黑曜石城与燧石堡。"},
            {"金锚拱桥","深色大石拱镶着浅灰拱圈，此处离入海还有六公里。"}
        };
        var spans=RiverSpan.ordered();
        if(spans.size()!=names.length)throw new IllegalStateException("Missing bridge label");
        List<String> entries=new ArrayList<>();
        for(int i=0;i<spans.size();i++){
            RiverSpan s=spans.get(i);
            int r=Arrays.asList(Outflow.channels).indexOf(s.river);
            String caption=names[i][1];
            if(!caption.matches("[\\p{IsHan}，。]+"))throw new IllegalArgumentException(caption);
            entries.add("["+i+","+r+","+s.x+","+s.z+","+s.a+","+s.b+","+
                    q(names[i][0])+",\""+caption+"\"]");
        }
        return sequence(entries);
    }

    static void write(Path dest)throws Exception{
        var g=Atlas.graph;
        var rowing=new SkiffLines();
        var data="{\"towns\":"+towns(g)+",\"roads\":"+links(g)+",\"water\":"+waters(rowing)
                +",\"ports\":"+ports()+",\"rowing\":"+rowing.json()+",\"crossings\":"+crossings()+",\"offing\":"+offing()+",\"shoals\":"+shoals()+"}";
        Files.createDirectories(dest);
        String template=Files.readString(Path.of("tools","itinerary.html"),StandardCharsets.UTF_8);
        if(!template.contains("@RECORDS@"))throw new IllegalArgumentException("itinerary.html");
        Files.writeString(dest.resolve("itinerary.html"),template.replace("@RECORDS@",data),StandardCharsets.UTF_8);
    }
    public static void main(String[] args)throws Exception{write(Path.of(args[0]));}
}
