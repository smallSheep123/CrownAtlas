package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

/** Count candidate visits rather than wall time. No player object, world,
 * TPS assumption, generated chunk, save or network is needed. */
public final class NearbyPlayersCheck {
    private static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    private record Player(int id,double x,double z,boolean ghost){
        double distance(double x,double z){double u=x-this.x,v=z-this.z;return u*u+v*v;}
    }
    private static final List<Route> STOPS=new ArrayList<>();
    static {
        STOPS.add(NETS);STOPS.add(QUAY);STOPS.add(RIDGE);
        for(var group:new Route[][]{PortLifeRoutes.workers(),PortWorkday.workers(),
                GreenWay.locals(),MarketLife.workers(),FootTraffic.routes()})STOPS.addAll(List.of(group));
        STOPS.add(salt(SaltStreet.PAN));STOPS.add(salt(SaltStreet.CRANE));
    }
    private final NearbyPlayers<Player> view=new NearbyPlayers<>();
    private final List<Player> all=new ArrayList<>();
    private long old,actual,loads,writes,queries,previous,peak,spent,most;
    private boolean indexed;
    private void begin(){
        indexed=all.size()>=NearbyPlayers.FIRST;
        if(indexed){
            loads+=all.size();
            if(view.bind(all,Player::x,Player::z))writes+=4L*all.size();
        }
    }
    private void end(){
        peak=max(peak,old-previous);previous=old;
        most=max(most,actual-spent);spent=actual;
        view.close();
    }
    private List<Player> query(double x,double z){
        queries++;
        return indexed?view.at(x,z):all;
    }
    private boolean near(double x,double z,int range){
        int prior=-1,now=-1;
        for(var p:all){old++;if(p.distance(x,z)<range*range){prior=p.id;break;}}
        for(var p:query(x,z)){actual++;if(p.distance(x,z)<range*range){now=p.id;break;}}
        check(prior==now,"different nearest check");
        return prior!=-1;
    }
    private void order(double x,double z,int range){
        // Signal, check deck occupancy and avoid friends in the same order.
        var local=query(x,z);
        old+=all.size();actual+=local.size();
        int next=0;
        for(var p:all)if(p.distance(x,z)<=range*range){
            while(next<local.size()&&local.get(next).distance(x,z)>range*range)next++;
            check(next<local.size()&&local.get(next++)==p,"missed/reordered viewer");
        }
        while(next<local.size())check(local.get(next++).distance(x,z)>range*range,"stale player");
    }
    private static RoadApproach.Entry enter(RoadApproach approach,List<Player> people,long time,int track,double x,double z){
        double eyes=Double.POSITIVE_INFINITY,live=Double.POSITIVE_INFINITY;
        for(var p:people)if(p.ghost)eyes=min(eyes,p.distance(x,z));else live=min(live,p.distance(x,z));
        return approach.entry(time,live,eyes,track);
    }
    // Scene demand model only. Use the actual route heads, admission slots,
    // road clocks and berths. Do not infer that a walker could always spawn.
    private enum Scene { AWAY, COAST, SPREAD, CROWD }
    private void run(int n,Scene scene){
        int walkers=NorthWay.FIRST+NorthWay.COUNT;
        var base=new RoadApproach[walkers];var after=new RoadApproach[walkers];
        for(int i=0;i<walkers;i++){base[i]=new RoadApproach();after[i]=new RoadApproach();}
        boolean[] street=new boolean[STOPS.size()],dock=new boolean[5];
        long before=0,retained=0;
        for(int t=0;t<1200;t++){
            all.clear();
            for(int i=0;i<n;i++){
                var port=SailingLane.berth(scene==Scene.SPREAD?4+i%5:6);
                double x=10000+(i%16)*600,z=7800+(i/16)*640;
                if(scene==Scene.CROWD||scene==Scene.COAST&&i==n-1||scene==Scene.SPREAD&&i<5){
                    x=port.x()+sin(t*.016+i)*8;z=port.z()+cos(t*.031+i)*6;
                }else if(scene==Scene.SPREAD&&i<10){
                    var r=STOPS.get((5*i+6)%STOPS.size()).stops()[0];
                    x=r.x()+5;z=r.z()+1;
                }else if(scene==Scene.SPREAD&&i<15){
                    var r=ThroughWay.road().point(ThroughWay.road().sign());
                    x=r.x()+180-t*.34+5*i;z=r.z();
                }
                all.add(new Player(i,x,z,i%9==7));
            }
            begin();
            for(int k=0;k<street.length;k++){
                var route=STOPS.get(k);var a=route.stops()[0];
                var job=MarketLife.job(route.id());var errand=FootTraffic.job(route.id());
                int slot=job!=null?job.slot:errand!=null?errand.slot:0;
                if(job==null&&errand==null||street[k]||t%20==slot)before++;
                if(!street[k]&&t%20!=slot)continue;
                retained++;
                street[k]=near(a.x()+.5,a.z()+.5,street[k]?100:80);
            }
            for(int i=0;i<walkers;i++){
                check(base[i].due(t,i)==after[i].due(t,i),"different recheck time");
                if(!base[i].due(t,i))continue;
                boolean post=i==ThroughWay.NUMBER,reed=i<PilgrimWay.COUNT;int w=i-PilgrimWay.COUNT;
                int lane=i-NorthWay.FIRST;
                var road=lane>=0?NorthWay.road(lane):post?ThroughWay.road():reed?PilgrimWay.reed():GreenWay.road(w);
                double start=lane>=0?NorthWay.start(lane):post?ThroughWay.start():reed?road.start(i):GreenWay.start(w);
                double rate=lane>=0?NorthWay.rate(lane):post?ThroughWay.RATE:reed?PilgrimWay.pace(i):GreenWay.pace(w);
                var a=road.locate(road.cycle(start+t*rate));
                var local=query(a.x(),a.z());old+=n;actual+=local.size();
                check(enter(base[i],all,t,96,a.x(),a.z())==enter(after[i],local,t,96,a.x(),a.z()),"admission changed");
            }
            for(int i=0;i<5;i++){
                var port=SailingLane.berth(4+i);
                if(t%10==0&&near(port.x(),port.z(),82))dock[i]=true;
                if(dock[i]){
                    dock[i]=near(port.x(),port.z(),104);
                    if(!dock[i])continue;
                    order(port.x(),port.z(),17);
                    if(t%10==0)order(port.x(),port.z(),19);
                }
            }
            end();
        }
        check(n<NearbyPlayers.FIRST?actual==old&&loads==0:actual<=old,"unbounded visit count");
        check(n<NearbyPlayers.FIRST||scene!=Scene.AWAY||actual==0,"scanned remote district");
        check(n<NearbyPlayers.FIRST||writes<=4L*n*20,"rebuilt stationary districts");
        if(n>=32)check(old>actual+loads,"no reduction including roster build");
        check(retained<before,"uncovered sleeping street");
        System.out.printf("NearbyPlayersCheck %s players=%d queries=%d original=%d local=%d playerLoads=%d writes=%d peak=%d/%d residentUUID=%d/%d%n",
                scene,n,queries,old,actual,loads,writes,peak,most,before,retained);
    }
    private void limits(){
        var random=new Random(20);
        var road=new RoadApproach();var grid=new RoadApproach();
        for(int tick=0;tick<4096;tick++){
            double x=(random.nextInt(191)-96)*256+(tick%4==0?0:random.nextDouble()*256);
            double z=(random.nextInt(159)-80)*256+(tick%3==0?0:random.nextDouble()*256);
            all.clear();
            boolean biased=tick%2==0;
            for(int i=0;i<24;i++){
                int side=(i&1)==0?1:-1;
                double gap=(i<4?128:i<8?117:i<12?96:i<16?100:random.nextDouble()*175);
                all.add(new Player(i,x+side*gap,z,i%5==0));
                all.add(new Player(i+32,x,z-side*gap,i%9==0));
            }
            all.add(new Player(91,x+(biased?119:100),z,false));begin();
            var seen=view.at(x,z);
            order(x,z,128);
            // Cross a cell after indexing. Real queries still use the actual
            // player, never the pre-motion coordinates stored as predicates.
            for(int d=-5;d<=5;d++){
                order(x+d,z+d,123);
                near(x+d,z-d,104);
            }
            // Keep list positions unchanged, mutate the actual view after
            // sampling it. A deck passenger may step or be pulled inboard.
            var prior=all.get(0);
            all.set(0,new Player(prior.id,prior.x-5,prior.z,prior.ghost));
            order(x,z,123);
            all.set(0,prior);
            double approach=(tick%80)*.8;
            var near=view.at(x+approach,z);
            int track=tick%3==1?64:96;
            check(enter(road,all,tick,track,x+approach,z)==enter(grid,near,tick,track,x+approach,z),
                    "changed race across view boundary");
            check(road.due(tick+1,1)==grid.due(tick+1,1),"recheck changed");
            end();
            check(seen.isEmpty()&&view.at(x,z).isEmpty(),"retained watcher after disconnect");
            var returnees=new ArrayList<Player>();
            for(var p:all)returnees.add(new Player(p.id+100,p.x,p.z,!p.ghost));
            check(!view.bind(returnees,Player::x,Player::z),"rebuilt identical coordinates");
            var fresh=view.at(x,z);
            for(var p:fresh)check(p.id>=100,"stale observer");
            view.close();
            returnees.remove(returnees.size()-1);
            check(view.bind(returnees,Player::x,Player::z),"wrong roster size");
            for(var p:view.at(x,z))check(p.id>=100&&p.id<190,"retained departed player");
            view.close();
        }
        System.out.printf("NearbyPlayersCheck limits=4096 sameTickOffsets=11 orderedChecks=%d residents=%d%n",queries,STOPS.size());
    }
    public static void main(String... args){
        new NearbyPlayersCheck().limits();
        for(int n:new int[]{1,7,8,32,128})for(var scene:Scene.values())new NearbyPlayersCheck().run(n,scene);
    }
}
