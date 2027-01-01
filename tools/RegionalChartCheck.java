package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/** The public atlas, purchased ink, personal observations and shared wallet
 * must stay independent. Real compressed NBT, no client or live world. */
public final class RegionalChartCheck {
    private static final UUID OWNER=new UUID(10,1),OTHER=new UUID(10,2),CAPTAIN=new UUID(10,3);
    private static final String WORLD="minecraft:overworld";
    private static final Set<Integer> CAPITALS=Set.of(2,37,39,76,86,94,105,115,135,163,164);
    private static final int COUNT=168;
    private static int checks,binary,locked;

    private static void check(boolean ok,Object why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag round(CompoundTag data)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(data,out);
        var t=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(data.equals(t),"binary NBT");
        binary++;
        return t;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag save(SurveyMap m){return m.save(new CompoundTag());}
    private static BlockPos centre(int id){
        var t=Atlas.graph.towns.get(id);
        return new BlockPos(t.x(),0,t.z());
    }
    private static int edge(int a,int b){return Math.min(a,b)*COUNT+Math.max(a,b);}
    private static Set<Integer> reachable(int start,RealmAtlas within){
        var reached=new HashSet<Integer>();
        var next=new ArrayDeque<Integer>();
        next.add(start);
        while(!next.isEmpty()){
            int id=next.remove();
            if(!reached.add(id))continue;
            for(int d=0;d<4;d++){
                var e=RegionalRoads.at(id,d);
                if(e!=null&&(within==null||RealmAtlas.of(e.to())==within))next.add(e.to());
            }
        }
        return reached;
    }
    private static void realms(){
        check(RealmAtlas.of(-1)==null&&RealmAtlas.of(COUNT)==null,"outside the atlas");
        check(RealmAtlas.values().length==CAPITALS.size(),"two seats per realm");
        check(reachable(2,null).size()==COUNT,"disconnected roads");
        int seats=0,cities=0;
        for(var t:Atlas.graph.towns){
            var r=RealmAtlas.of(t.id());
            check(r!=null&&CAPITALS.contains(r.capital)&&RealmAtlas.of(r.capital)==r,t);
            if(t.kind()==4){
                cities++;
                if(CityPlan.rank(t.id())==CityPlan.Rank.CAPITAL)seats++;
                if(t.id()==115||t.id()==135)check(CityPlan.rank(t.id())==CityPlan.Rank.KEEP,t);
                else check(Tradition.region(t.x(),t.z()).name().equals(r.name()),t);
            }else{
                var course=RegionalRoads.city(t.id());
                for(int stop:course.stops())check(RealmAtlas.of(stop)==r,"cross-border local road "+t);
            }
        }
        check(seats==9&&cities==24,"building ranks changed");
        check(reachable(115,RealmAtlas.WHEAT).equals(Set.of(98,106,114,115,116,117,123,124,125)),"Wheat charter");
        check(reachable(135,RealmAtlas.COPPER).equals(Set.of(134,135,136,145,146,156,157)),"Copper charter");
        var roads=RoadCharts.southeast();
        int[] path={2,1,0,3,158,165,167,161,114,115,123,134,135,146,156,157};
        check(roads.size()==path.length,"east road and spur");
        for(int i=0;i<roads.size();i++){
            var e=roads.get(i);
            int a=i==path.length-1?164:path[i],b=i==path.length-1?161:path[i+1];
            check(e.from()==a&&e.to()==b&&e==RegionalRoads.at(a,e.dir()),"wrong road "+a);
            var start=RoadCharts.town(a);
            var end=RoadCharts.town(b);
            var line=e.line();
            check(line.size()>2&&line.get(0).equals(new Routes.Point(start.x(),start.z()))&&
                    line.get(line.size()-1).equals(new Routes.Point(end.x(),end.z())),"broken outline "+a);
        }
    }
    private static ChartTrail.Step at(ChartTrail trail,BlockPos pin,int town){
        var t=RoadCharts.town(town);
        return trail.step(pin,t.x(),t.z());
    }
    private static void directions(){
        var trail=new ChartTrail();
        for(int goal:CAPITALS){
            var pin=centre(goal);
            int[] remaining=new int[COUNT];
            for(int i=0;i<COUNT;i++){
                var step=at(trail,pin,i);
                if(i==goal){check(step==null,"arrival");continue;}
                check(step!=null&&step.goal()==goal&&step.next()!=i&&step.metres()>0,i+" to "+goal);
                check(step==at(trail,pin,i),"stationary redraw");
                remaining[i]=step.total();
            }
            for(int i=0;i<COUNT;i++)if(i!=goal){
                var step=at(trail,pin,i);
                boolean found=false;
                for(int dir=0;dir<4;dir++){
                    var e=RegionalRoads.at(i,dir);
                    if(e==null)continue;
                    int cost=e.metres()+remaining[e.to()];
                    check(cost>=remaining[i],"unnecessary detour "+i);
                    if(e.to()==step.next())found=step.metres()==e.metres()&&remaining[i]==cost;
                }
                check(found,"no matching sign "+i);
            }
        }
        for(int[] path:new int[][]{{115,123,134,135},{135,134,123,115}}){
            var pin=centre(path[3]);
            check(at(trail,pin,path[0]).total()==7442,"Wheat to Copper road length");
            for(int n=1;n<path.length;n++){
                int from=path[n-1],to=path[n];
                var step=at(trail,pin,from);
                check(step.next()==to,"missed transfer "+from);
                for(int d=0;d<4;d++){
                    var e=RegionalRoads.at(from,d);
                    if(e==null||e.to()!=to)continue;
                    var t=RoadCharts.town(from);
                    var gate=t.entrance(d);
                    int x=(int)gate.x(),z=(int)gate.z();
                    var post=RoadGuide.near(x,Atlas.at(x,z).y()+1,z,d);
                    check(post!=null&&post.gate()&&post.exit()==e,"wrong gate "+from);
                    int previous=step.total();
                    for(var p:e.line()){
                        var q=trail.step(pin,(int)Math.round(p.x()),(int)Math.round(p.z()));
                        if(p.dist(e.line().get(e.line().size()-1))<14)continue;
                        var town=RoadCharts.town(to);
                        boolean inside=Math.abs(Math.round(p.x())-town.x())<=town.edge()&&
                                Math.abs(Math.round(p.z())-town.z())<=town.edge();
                        int expected=inside&&n+1<path.length?path[n+1]:to;
                        check(q!=null&&q.next()==expected&&q.total()<=previous+1,"backtrack at "+p);
                        check(Math.hypot(q.pointer().getX()-p.x(),q.pointer().getZ()-p.z())<=26,"skipped bend");
                        previous=q.total();
                    }
                }
            }
        }
        var start=trail.step(centre(135),0,64);
        check(start.next()==3&&start.total()==22733+64&&start.pointer().getX()==0&&
                start.pointer().getZ()==40,"take village street to Reed Bay");
        check(trail.step(centre(2),0,64).next()==1,"different road at same position");
        check(at(trail,centre(135),115)!=null&&at(trail,null,115)==null,"clear pin");
        check(at(trail,centre(123),115)==null&&at(trail,centre(135).east(),115)==null,"manual pin");
        check(trail.step(centre(135),21000,16000)==null,"open sea");
    }
    private static void waters(){
        check(ChartWater.rivers.size()==3&&ChartWater.ports.size()==9,"public hydrography");
        for(int i=0;i<ChartWater.rivers.size();i++){
            var c=Outflow.channels[i];
            var line=ChartWater.rivers.get(i);
            var start=line.get(0);
            var end=line.get(line.size()-1);
            check(Inland.distance(start.x(),start.z())<0&&Relief.coast(end.x(),end.z())<0,c.name);
            int last=-1;
            for(var p:line){
                int v=c.v(p.x(),p.z());
                check(v>last&&c.x(v)==p.x()&&c.z(v)==p.z()&&p.width()>=Outflow.SHIPPING*2,p);
                if(last>=0)check(Math.max(Math.abs(p.x()-c.x(last)),Math.abs(p.z()-c.z(last)))<=64,"broken river");
                last=v;
            }
        }
        check(ChartWater.weight(110,200)==1&&ChartWater.weight(252,200)==2&&
                ChartWater.weight(252,64)==4,"river weights");
        var expected=new HashSet<>(Set.of(45,67,78));
        for(var path:ChartWater.lanes){
            check(expected.remove(10*path.from()+path.to()),"unscheduled lane");
            var service=SailingLane.between(path.from(),path.to());
            check(service!=null&&SailingLane.between(path.to(),path.from())!=null,"ticket missing");
            int at=0;
            for(var p:path.marks()){
                var berth=service.at(at);
                check(berth.x()==p.x()&&berth.z()==p.z(),"incorrect passage");
                at+=32;
            }
            check(at>=service.length()&&at<service.length()+32,"partial passage");
        }
        check(expected.isEmpty(),"missing lane");
        var blank=new SurveyMap(OWNER,WORLD);
        var ports=new ArrayList<ChartScreen.Symbol>();
        for(var p:ChartWater.ports){
            check(SurveySites.ALL.values().stream().anyMatch(s->s.type()==5&&s.x()==p.x()&&s.z()==p.z()),p);
            check(!blank.mark(new BlockPos(p.x(),0,p.z()),RoadCharts.empty())&&!blank.sheet.known(p.x(),p.z()),p);
            check(ChartWater.tip(p,List.of()).size()==1,"unnamed port");
            ports.add(new ChartScreen.Symbol(p.x()+.5,p.z()+.5,ChartScreen.Kind.PORT,ChartScreen.text("port"),0));
        }
        for(var p:ChartWater.ports){
            int services=p.id()==7?2:p.sea()?1:0;
            check(ChartWater.tip(p,ports).size()==2+services,"wrong ticket office "+p);
        }
    }
    private static void catalogue(){
        var blank=RoadCharts.empty();
        check(!blank.any()&&blank.ids().length==0&&blank.stops().isEmpty()&&blank.routes().isEmpty(),"blank");
        check(Atlas.graph.towns.size()==COUNT&&RoadCharts.capitals().size()==CAPITALS.size(),"atlas size");
        var seen=new HashSet<Integer>();
        for(var t:RoadCharts.capitals())check(t.kind()==4&&seen.add(t.id()),t);
        check(seen.equals(CAPITALS),"capital register");
        for(var t:Atlas.graph.towns){
            int id=t.id();
            check(RoadCharts.centre(t.x(),t.z())==id&&RoadCharts.centre(t.x(),t.z()+1)==-1,t);
            check(blank.allows(t.x(),t.z())==CAPITALS.contains(id)&&!blank.allows(t.x()+1,t.z()),t);
            var page=blank.add(id);
            check(page.bought(id)&&page.add(id)==page&&Arrays.equals(page.ids(),new int[]{id}),id);
            var expected=new HashSet<Integer>();
            var places=new HashSet<>(CAPITALS);
            places.add(id);
            for(int dir=0;dir<4;dir++){
                var exit=RegionalRoads.at(id,dir);
                if(exit==null)continue;
                expected.add(edge(id,exit.to()));
                places.add(exit.to());
                check(page.routes().contains(exit),"wrong-way street "+id+" "+dir);
            }
            var course=RegionalRoads.city(id);
            if(course!=null&&course.stops().size()==3){
                expected.add(edge(course.via(),course.city()));
                places.add(course.city());
            }
            for(var exit:page.routes()){
                check(expected.remove(edge(exit.from(),exit.to())),"extra or repeated road "+id);
                check(exit.from()==id||course!=null&&exit.from()==course.via()&&exit.to()==course.city(),id);
            }
            check(expected.isEmpty(),expected);
            for(var other:Atlas.graph.towns){
                check(page.lists(other.id())==places.contains(other.id()),id);
                check(page.allows(other.x(),other.z())==places.contains(other.id()),id);
                check(!page.allows(other.x(),other.z()+1),id);
            }
            places.removeAll(CAPITALS);
            for(var s:page.stops())check(places.remove(s.id()),s);
            check(places.isEmpty(),places);
        }
        var north=blank.add(0);
        check(north.routes().contains(RegionalRoads.at(0,Routes.N))&&
              north.routes().contains(RegionalRoads.at(1,Routes.N))&&
              RegionalRoads.at(1,Routes.N).to()==2,"first road to the capital");
        check(!blank.any()&&blank.add(-1)==blank&&blank.add(COUNT)==blank&&!blank.lists(-1),"bad purchase");
        int[] ids=IntStream.range(0,COUNT).toArray();
        var all=RoadCharts.restore(ids);
        ids[1]=-1;
        all.ids()[0]=-1;
        check(all.ids()[1]==1&&all.ids()[0]==0&&all.stops().size()==COUNT-CAPITALS.size(),"alias or missing stop");
        var links=new HashSet<Integer>();
        for(var e:all.routes())check(links.add(edge(e.from(),e.to())),e.from());
        check(links.size()==239,"coverage");
    }
    private static void camera(){
        var c=new ChartCamera();
        for(int[] size:new int[][]{{256,128},{432,244},{854,480},{1600,885}}){
            c.layout(11,30,size[0],size[1],false,125,-125);
            c.overview();
            var v=c.view();
            check(!c.follows()&&v.centerX()==0&&v.centerZ()==0,"overview centre");
            for(int x:new int[]{-SurveySheet.HALF_X,SurveySheet.HALF_X-1})
                for(int z:new int[]{-SurveySheet.HALF_Z,SurveySheet.HALF_Z-1})
                    check(v.contains(v.screenX(x+.5),v.screenY(z+.5)),"missing corner");
            for(var t:Atlas.graph.towns){
                double x=v.screenX(t.x()+.5),z=v.screenY(t.z()+.5);
                check(v.contains(x,z)&&v.screenX(t.x()+1)>x&&v.screenY(t.z())<z,t);
                c.press(x,z,0);
                var mark=c.release(x,z,0);
                check(mark!=null&&!mark.clear()&&mark.x()==t.x()&&mark.z()==t.z(),t);
            }
            c.local(134,-567,false);
            check(c.follows()&&c.view().scale()==1&&c.view().centerX()==134&&c.view().centerZ()==-567,"return");
            check(RoadCharts.empty().nearest(0,0)==null,"no unlocked region");
            for(var t:Atlas.graph.towns){
                var sheet=RoadCharts.empty().add(t.id());
                var region=sheet.nearest(t.x(),t.z());
                c.region(region);
                var u=c.view();
                check(region.town()==t.id()&&!c.follows(),"regional sheet");
                for(var e:sheet.routes()){
                    var p=RoadCharts.town(e.to());
                    check(u.contains(u.screenX(p.x()+.5),u.screenY(p.z()+.5)),e.to());
                }
            }
        }
    }
    private static void stands(){
        var seen=new HashSet<Integer>();
        for(var post:CoachStand.ALL){
            var s=CoachMotion.station(post.from(),post.to());
            check(s!=null&&seen.add(COUNT*post.from()+post.to()),post);
            var c=Atlas.at(post.x(),post.z());
            check(!c.road()&&!c.water()&&!c.reserved()&&!c.spur()&&!c.span()&&c.y()+1==post.y(),post);
            boolean cart=post.from()==0&&(post.to()==5||post.to()==3)||
                    post.to()==0&&(post.from()==5||post.from()==3)||
                    post.from()==123&&post.to()==134||post.from()==134&&post.to()==123;
            boolean natural=cart||post.from()==107&&post.to()==115;
            check(post.unpaved()==natural&&c.route()==(cart?Routes.CART:Routes.KING)&&
                  RoadWear.edge(c,post.x(),post.z())==(natural?null:RoadWear.COBBLESTONE),post);
            // Unpaved signs must remain on the natural bed. A neighbour
            // one course lower would cut the bank under the sign.
            if(natural)for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                var n=Atlas.at(post.x()+i,post.z()+j);
                check(!n.water()&&!n.span()&&!n.road()&&n.y()==c.y()&&n.bed()==n.y(),post);
            }
            double a=Math.toRadians(s.yaw()),x=post.x()+.5-s.x(),z=post.z()+.5-s.z();
            double side=x*Math.cos(a)+z*Math.sin(a);
            double along=z*Math.cos(a)-x*Math.sin(a);
            check(side>=4&&side<5&&Math.abs(along)<1.5&&Math.abs(post.y()-s.y())<=.5,post);
            int d=CoachMotion.direction(post.from(),post.to());
            check(d>=0&&Math.cos(a)*Routes.DZ[d]-Math.sin(a)*Routes.DX[d]>.7,"post faces away from the road");
        }
        check(seen.size()==22&&seen.size()==CoachMotion.services().size(),"one sign for each departure");
    }
    private static void survey()throws IOException{
        var m=new SurveyMap(OWNER,WORLD);
        var blank=RoadCharts.empty();
        var paid=blank.add(0);
        var town=centre(1);
        check(!m.mark(town,blank)&&!m.mark(town.above(),paid)&&!m.mark(town.east(),paid),"unlisted pin");
        for(int id:CAPITALS)check(m.mark(centre(id),blank)&&m.pin().equals(centre(id)),id);
        var pos=town.mutable();
        check(m.mark(pos,paid),"new purchase");
        pos.move(1,0,0);
        m.setDirty(false);
        check(town.equals(m.pin())&&m.mark(town,paid)&&!m.isDirty(),"mutable or repeated pin");
        var ink=round(save(m));
        check(ink.getInt("destination")==1&&!ink.contains("pin")&&ink.getInt("format")==1,"v1 compatibility");
        var restored=SurveyMap.read(ink,OWNER,WORLD);
        restored.reconcile(paid);
        check(!restored.locked()&&town.equals(restored.pin())&&!restored.isDirty(),"lost bought pin");
        var arrived=SurveyMap.read(ink,OWNER,WORLD);
        check(arrived.sheet.record(town.getX(),town.getZ(),0x2d130602),"arrival");
        arrived.reconcile(blank);
        var converted=arrived.save(ink.copy());
        check(arrived.isDirty()&&town.equals(arrived.pin())&&!converted.contains("destination")&&
              converted.getLong("pin")==town.asLong(),"lost physical pin after older wallet restore");
        restored.reconcile(blank);
        check(restored.pin()==null&&restored.isDirty(),"missing purchase retained a pin");
        check(SurveyMap.read(ink,OTHER,WORLD).locked()&&SurveyMap.read(ink,OWNER,"other").locked(),"map ownership");
        var all=RoadCharts.restore(IntStream.range(0,COUNT).toArray());
        for(var t:Atlas.graph.towns)check(m.mark(centre(t.id()),all),t);
        for(var site:SurveySites.ALL.values()){
            check(!m.sheet.known(site.x(),site.z())&&!m.visit(site,15),site);
            if(site.type()==5)check(!m.mark(new BlockPos(site.x(),0,site.z()),all),"undiscovered harbour");
        }
        var visited=new ArrayList<SurveySites.Site>();
        m.knownSites(visited::add);
        check(visited.isEmpty()&&m.sheet.pages.isEmpty()&&m.wake.empty(),"bought a visit, terrain or wake");
        check(m.mark(null,all)&&!save(m).contains("destination"),"clear");
        var here=centre(0);
        check(m.sheet.record(here.getX(),here.getZ(),0x2d130602)&&m.mark(here),"personal pin");
        var old=round(save(m));
        check(old.contains("pin",Tag.TAG_LONG)&&!old.contains("destination"),"legacy v1");
        m=SurveyMap.read(old,OWNER,WORLD);
        m.reconcile(blank);
        check(here.equals(m.pin())&&!m.locked()&&old.equals(save(m)),"legacy pin changed");
        for(int id:new int[]{-1,COUNT,1}){
            var bad=old.copy();bad.putInt("destination",id);
            if(id!=1)bad.remove("pin");
            var lockedMap=SurveyMap.read(bad,OWNER,WORLD);
            check(lockedMap.locked()&&!lockedMap.mark(town,paid)&&save(lockedMap).equals(bad),"broken destination");
        }
    }
    private static CompoundTag account(CompoundTag tag){
        for(var row:tag.getList("purses",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)row;
            if(OWNER.equals(t.getUUID("player")))return t;
        }
        throw new AssertionError("missing account");
    }
    private static void upgrade(VoyageBook old,int version)throws IOException{
        var before=round(save(old));
        check(before.getInt("version")==version&&!before.contains("beforeRoadSheets"),version);
        var b=VoyageBook.read(before.copy());
        check(!b.locked()&&!b.charts(OWNER).any()&&save(b).getInt("version")==version,"legacy load "+version);
        // An unattended ship comes to anchor on load. The sale starts after
        // this normalisation and may only change the buyer's account.
        before=save(b);
        long price=b.coins(OWNER);
        check(b.buyChart(OWNER,0,price)&&b.isDirty(),"buy on v"+version);
        var actual=round(save(b));
        var expected=before.copy();
        expected.putInt("version",10);expected.putInt("beforeRoadSheets",version);
        account(expected).putIntArray("roadSheets",new int[]{0});
        account(expected).putLong("silver",price-RoadCharts.PRICE);
        check(expected.equals(actual),"changed unrelated receipts on v"+version);
        b=VoyageBook.read(actual);
        check(!b.locked()&&b.charts(OWNER).bought(0)&&!b.charts(OTHER).any()&&
              b.coins(OWNER)==price-RoadCharts.PRICE&&save(b).equals(expected),"lost purchase on v"+version);
        check(!b.buyChart(OWNER,0,price)&&!b.buyChart(OWNER,0,b.coins(OWNER))&&
              !b.buyChart(OWNER,1,price)&&!b.isDirty()&&save(b).equals(expected),"replay on v"+version);
    }
    // Build successive pre-chart ledgers using the same valid trade and
    // voyage fixtures as LineReceiptCheck, SoundingLedgerCheck and RationCheck.
    private static void legacy()throws IOException{
        var b=new VoyageBook();
        b.credit(OWNER,0);
        upgrade(b,1);
        b.atMarket(0);
        check(b.trade(OWNER,0,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,"freight");
        upgrade(b,2);
        var salt=b.market().pack(OWNER).get(0);
        check(b.trade(OWNER,b.market().revision,7,Freight.Good.SALT,salt.serial(),Freight.Cord.RED)==Freight.Result.SOLD,"sale");
        upgrade(b,3);
        var lead=new ShipRecord(8);
        check(b.offer(lead)&&b.bookPassage(lead,OTHER,ShipRecord.Job.HAND,7),"crew");
        lead.load=1;lead.stage=ShipRecord.Stage.SAILING;
        lead.course=lead.course.order(false,2,0,false);
        var site=SeaEncounterRoute.sites(8,7).get(0);
        while(lead.course.progress()<site.along()&&lead.sailingTicks<50000){
            lead.course=lead.course.tick();lead.sailingTicks++;
        }
        check(b.recover(lead,OTHER,site)==VoyageBook.LinePay.PAID,"salvage");
        upgrade(b,4);
        var escort=new ShipRecord(4);
        check(b.offer(escort)&&b.bookPassage(escort,CAPTAIN,ShipRecord.Job.CAPTAIN,5)&&b.protect(escort,CAPTAIN,true),"protection");
        upgrade(b,5);
        check(lead.sounding.earn(lead),"soundings");
        upgrade(b,6);
        check(b.rations.commit(b,OWNER,Rations.Kind.APPLE.seller,true,10,Rations.Action.BUY,0,0,b.coins(OWNER))==Rations.Action.BUY,"provisions");
        upgrade(b,7);
        var e=b.escorts;
        check(e.act(b,OWNER,EscortLedger.Place.FARM,EscortLedger.Act.HIRE,0,e.view(OWNER).revision,b.coins(OWNER),
              1,e.quote(1),true)==EscortLedger.Answer.OK,"guard");
        upgrade(b,8);
        b.elapsed=1600;
        upgrade(b,9);
    }
    private static void purchases()throws IOException{
        var b=new VoyageBook();
        var clean=save(b);
        check(RoadCharts.PRICE==1&&!b.buyChart(null,0,6)&&!b.buyChart(OWNER,-1,6)&&!b.buyChart(OWNER,COUNT,6)&&
              !b.buyChart(OWNER,1,5)&&!b.isDirty()&&clean.equals(save(b)),"bad quote");
        check(b.buyChart(OWNER,1,6)&&b.buyChart(OTHER,56,6)&&b.buyChart(OWNER,0,5),"multiple purchases");
        b=VoyageBook.read(round(save(b)));
        check(!b.locked()&&b.coins(OWNER)==4&&b.coins(OTHER)==5&&
              Arrays.equals(b.charts(OWNER).ids(),new int[]{0,1})&&Arrays.equals(b.charts(OTHER).ids(),new int[]{56}),"ownership");
        for(int i=2;i<6;i++)check(b.buyChart(OWNER,i,b.coins(OWNER)),i);
        var drained=round(save(b));
        b=VoyageBook.read(drained);
        check(b.coins(OWNER)==0&&!b.buyChart(OWNER,6,0)&&save(b).equals(drained),"negative purse");
        check(!new VoyageBook().charts(OWNER).any(),"leaked world");
    }
    private static void reject(CompoundTag clean,Consumer<CompoundTag> edit)throws IOException{
        var bad=clean.copy();edit.accept(bad);
        var quarantined=VoyageBook.read(round(bad));
        check(quarantined.locked()&&!quarantined.buyChart(OWNER,2,6)&&!quarantined.charts(OWNER).any()&&
              save(quarantined).equals(bad),"partial purchase import "+bad);
        locked++;
    }
    private static void malformed()throws IOException{
        var b=new VoyageBook();
        check(b.buyChart(OWNER,0,6),"corruption fixture");
        var clean=save(b);
        var logger=(Logger)LogManager.getLogger(VoyageBook.class);
        var filter=new AbstractFilter(){
            @Override public Result filter(LogEvent e){
                return VoyageBook.class.getName().equals(e.getLoggerName())&&e.getThrown()!=null&&
                       e.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")?Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(filter);
        try{
            reject(clean,t->t.remove("beforeRoadSheets"));
            reject(clean,t->t.putInt("beforeRoadSheets",10));
            reject(clean,t->t.putInt("beforeRoadSheets",0));
            reject(clean,t->{t.remove("beforeRoadSheets");t.putInt("version",1);});
            reject(clean,t->account(t).remove("roadSheets"));
            reject(clean,t->account(t).putString("roadSheets","wrong"));
            for(int[] ids:new int[][]{{},{-1},{COUNT},{0,0},{1,0},new int[RoadCharts.LIMIT+1]})
                reject(clean,t->account(t).putIntArray("roadSheets",ids));
        }finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(filter);}
    }
    public static void main(String... args)throws IOException{
        catalogue();realms();directions();waters();camera();stands();survey();purchases();legacy();malformed();
        System.out.printf("REGIONAL_CHART_OK settlements=%d capitals=%d links=239 versions=1..10 checks=%d binary=%d locked=%d%n",
                COUNT,CAPITALS.size(),checks,binary,locked);
    }
}
