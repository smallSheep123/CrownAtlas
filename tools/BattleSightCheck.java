package cn.crownatlas;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import static cn.crownatlas.BattleSight.*;

/** No simulated battle state. Feed just the subset of banners which a
 * personal chart has already seen. Removed bodies and hidden terrain are
 * represented by the absence of a sighting, never by a second source. */
public final class BattleSightCheck {
    private static int checks;
    private static void check(boolean value){
        if(!value)throw new AssertionError("field marks #"+checks);
        checks++;
    }
    private static final double X=11742.5,Y=70,Z=8209.5;
    private static BattleSight.Tally company(Site site,int left,int right,boolean fighting){
        var t=new Tally(site);
        for(int j=0;j<left;j++)t.count(3,site.x()+j,site.y()+1,site.z()+10,false,fighting&&j==0);
        for(int j=0;j<right;j++)t.count(4,site.x()+j,site.y()+2,site.z()-10,false,false);
        return t;
    }
    private static Report tally(BattleSight eye,long now,int left,int right,boolean exchange){
        var t=company(SAND,left,right,exchange);
        t.count(1,11750,70,8201,false,true); // east gate banners
        t.count(2,11760,70,8216,false,true);
        t.count(3,11750,70,8194,true,true); // withdrawing
        t.count(4,11460,78,8024,false,true); // same colours elsewhere
        t.count(3,11754,100,8205,false,true);
        eye.record(t,now,now,X,Y,Z,64);
        return eye.view(now,X,Y,Z,64);
    }
    private static void observations(){
        check(SandField.center().x==SAND.x()+.5&&SandField.center().z==SAND.z()+.5&&
                SandField.center().y==SAND.y());
        check(nearby(X,Y,Z,24)==SAND&&nearby(X,Y,Z,22)==null&&nearby(X,Y,Z,0)==null);
        check(nearby(11700,70,8209,96)==null&&nearby(X,Y-30,Z,64)==null);
        var eye=new BattleSight();
        check(eye.view(0,X,Y,Z,64)==null);
        check(tally(eye,0,0,0,false)==null&&tally(eye,4,6,0,false)==null&&tally(eye,8,0,7,true)==null);
        for(int n=1;n<=24;n++)for(int m=1;m<=24;m++){
            var report=tally(eye,10,n,m,false);
            check(report.site()==SAND&&!report.fighting()&&report.left()<=n&&report.right()<=m&&
                    n-report.left()<=1&&m-report.right()<=1&&report.left()>0&&report.right()>0);
        }
        var a=tally(eye,100,12,12,false);
        for(int d=0;d<PERIOD;d++)check(eye.reusable(SAND,100+d,X,Y,Z,64)&&eye.view(100+d,X,Y,Z,64)==a);
        check(!eye.reusable(SAND,100+PERIOD,X,Y,Z,64)&&eye.view(100+PERIOD,X,Y,Z,64)==null);
        check(eye.view(101,X+3,Y,Z,64)==null&&eye.view(102,X,Y,Z,48)==null);
        check(eye.view(99,X,Y,Z,64)==null&&eye.view(100,X,Y,Z,64)==null);
        check(tally(eye,104,11,9,true).fighting());
        for(int elapsed=PERIOD;elapsed<=EXCHANGE;elapsed+=PERIOD)
            check(tally(eye,104+elapsed,11,8,false).fighting()==(elapsed<EXCHANGE));
        check(tally(eye,168,7,7,true).fighting());
        eye.invalidate();
        check(eye.view(168,X,Y,Z,64)==null&&!eye.reusable(SAND,168,X,Y,Z,64));
        check(tally(eye,169,6,7,false).fighting()&&tally(eye,170,0,1,true)==null);
    }
    private static void expiration(){
        var eye=new BattleSight();
        check(tally(eye,10,2,4,true).fighting()&&tally(eye,11,1,0,false)==null);
        check(!tally(eye,12,1,1,false).fighting());
        check(tally(eye,16,5,3,true).fighting()&&!tally(eye,30,5,3,false).fighting());
        check(tally(eye,34,3,2,true).fighting()&&!tally(eye,1,3,2,false).fighting());
        eye.clear();
        check(eye.view(1,X,Y,Z,64)==null&&!eye.reusable(SAND,1,X,Y,Z,64));
        var west=WEST;
        var old=tally(eye,2,5,6,true);
        eye.record(westRank(3,6,false),3,41500,11465,78,8028,64);
        var area=eye.view(3,11465,78,8028,64);
        check(area.site()==west&&!area.fighting()&&area.left()==3&&area.right()==6&&
                old.site()==SAND&&old.fighting()&&eye.view(3,X,Y,Z,64)==null);
        check(area.day()==2&&area.time().equals("23:30")&&old.day()==1&&old.time().equals("06:00"));
        check(tally(eye,18000,8,11,false).time().equals("00:00")&&tally(eye,23999,3,4,false).time().equals("05:59"));
        eye.record(company(SAND,2,4,true),24001,24001,X,Y,Z,96);
        check(eye.view(24001,X,Y,Z,96)==null);
    }
    private static Tally westRank(int left,int right,boolean fighting){
        var lines=new Tally(WEST);
        for(int i=0;i<12;i++){
            double depth=12+4*(i%3),z=8030.5-4*(i/3);
            if(i<left)lines.count(3,11460.5-depth,78,z,false,fighting&&i==0);
            if(i<right)lines.count(4,11460.5+depth,79,z,false,false);
        }
        return lines;
    }
    private static Report westWatch(BattleSight eye,Tally sight,long tick){
        eye.record(sight,tick,tick,11460.5,76,8008.5,64);
        return eye.view(tick,11460.5,76,8008.5,64);
    }
    private static void west(){
        check(nearby(11460.5,76,8008.5,24)==WEST&&WEST.title().equals("journey.crownatlas.west.place"));
        var eye=new BattleSight();
        var passing=new Tally(WEST);
        var road=CoachMotion.route(134,123);
        for(int i=0;i<=270*4;i++){
            var pose=road.at(134,i*.25);
            double angle=Math.toRadians(pose.yaw());
            for(int side:new int[]{-1,1}){
                double x=pose.x()+side*1.43*Math.cos(angle),z=pose.z()+side*1.43*Math.sin(angle);
                check(!WEST.deployed(x,78,z));
                passing.count(side<0?3:4,x,78,z,false,true);
            }
        }
        for(double x=11426.5;x<=11480.5;x+=.5)passing.count(3,x,78,7992.5,false,true);
        passing.count(3,11440.5,78.75,8013,false,true);
        passing.count(4,11480.5,74.25,8009.125,false,true);
        passing.count(3,11566.5,75,7996.5,false,true);
        passing.count(4,11356.5,81,8024.5,false,true);
        check(westWatch(eye,passing,90)==null);
        var one=westRank(12,0,false);
        one.count(4,11480.5,79,8009.125,false,true);
        one.count(4,11475.5,79,8024.5,true,true);
        one.count(4,11475.5,94,8024.5,false,true);
        check(westWatch(eye,one,94)==null);
        var flags=westWatch(eye,westRank(12,12,false),98);
        check(flags!=null&&flags.site()==WEST&&flags.left()==12&&flags.right()==12&&!flags.fighting());
        var few=westRank(3,1,true);
        few.count(3,11455,76,7997,false,true);
        few.count(4,11765.5,68,8209.5,false,true);
        var clash=westWatch(eye,few,102);
        check(clash.fighting()&&clash.left()==3&&clash.right()==1);
        for(int scale:new int[]{1,2,4}){
            var v=new ChartView(0,0,96,96,11460.5,8008.5,scale);
            var icon=BattleInk.place(clash,v,48,48,(l,t,r,b)->true);
            check(icon!=null&&icon.y()>48&&!icon.over(48,48));
        }
        check(westWatch(eye,passing,106)==null&&westWatch(eye,one,110)==null);
        check(!westWatch(eye,westRank(1,1,false),114).fighting());
    }
    private static Report readGate(BattleSight eye,Tally file,long tick){
        eye.record(file,tick,tick,1111.5,91,69.5,48);
        return eye.view(tick,1111.5,91,69.5,48);
    }
    private static void gate(){
        var arch=ReedGate.center().north(5);
        check(REED.x()==arch.getX()&&REED.y()==arch.getY()&&REED.z()==arch.getZ());
        check(REED.first().equals(new Side(1,RealmAtlas.RED))&&REED.second().equals(new Side(2,RealmAtlas.BAY)));
        check(REED.title().equals("journey.crownatlas.front.place")&&nearby(1111.5,91,69.5,48)==REED);
        check(nearby(1109.5,91,11,100)==null&&nearby(1109.5,115,75.5,48)==null);
        for(int side=1;side<=2;side++){
            var stone=ReedGate.post(side);
            check((stone.getX()>>4)==(arch.getX()>>4)&&(stone.getZ()>>4)==(arch.getZ()>>4));
            check(!gateFile(side,-1,0,false,false)&&!gateFile(side,ReedField.LIMIT,0,false,false));
        }
        var point=net.minecraft.world.phys.Vec3.atBottomCenterOf(arch);
        check(!REED.deployed(point.x,point.y+6,point.z)&&!REED.deployed(point.x,point.y-6,point.z));
        check(!REED.deployed(point.x,point.y,40.5)&&!REED.deployed(point.x+21,point.y,point.z));
        check(!REED.deployed(point.x+20,point.y+1,point.z)&&REED.deployed(point.x+20,point.y,point.z));
        for(int owner:new int[]{1,2}){
            var eye=new BattleSight();
            var flags=new Tally(REED);
            var clash=new Tally(REED);
            var retreat=new Tally(REED);
            var watch=new Tally(REED);
            for(int slot:ReedField.ALL){
                int side=ReedFront.formationSide(slot);
                check(gateFile(side,slot,0,false,false)&&!gateFile(3-side,slot,0,false,false));
                check(!gateFile(0,slot,0,false,false)&&!gateFile(side,slot,side,false,false)&&
                        !gateFile(side,slot,0,true,false)&&!gateFile(side,slot,0,false,true));
                var at=ReedGate.muster(slot,owner);
                var arriving=ReedField.reserve(slot)?ReedField.approach(point,slot,owner):at;
                var ordered=ReedCommand.target(slot,owner,side);
                for(var p:java.util.List.of(at,arriving,ordered))
                    check(ReedGate.inside(p)&&REED.deployed(p.x,p.y,p.z));
                if(ReedFront.side(slot)!=0)flags.count(side,at.x,at.y,at.z,false,false);
                clash.count(side,ordered.x,ordered.y,ordered.z,false,slot==2);
                boolean gone=side!=owner||ReedField.reserve(slot);
                retreat.count(side,at.x,at.y,at.z,gone,gone);
                if(!gone)watch.count(side,at.x,at.y,at.z,false,false);
                else if(!ReedField.reserve(slot)){
                    var end=at.add(0,0,-11);
                    check(!REED.deployed(end.x,end.y,end.z));
                    watch.count(side,end.x,end.y,end.z,false,true);
                }
            }
            // Two local uniforms, road raiders and distant battles cannot
            // turn the surviving garrison into a new clash.
            for(int other:new int[]{0,3,4,5})watch.count(other,point.x,point.y,point.z,false,true);
            var r=readGate(eye,flags,50);
            check(r!=null&&r.site()==REED&&r.left()==2&&r.right()==2&&!r.fighting());
            var fight=readGate(eye,clash,54);
            check(fight.fighting()&&fight.left()==6&&fight.right()==6);
            for(int scale:new int[]{1,2,4}){
                var v=new ChartView(0,0,96,96,1111.5,69.5,scale);
                var icon=BattleInk.place(fight,v,48,48,(l,t,b,rim)->true);
                check(icon!=null&&!icon.over(48,48)&&icon.report()==fight);
            }
            check(readGate(eye,retreat,58)==null&&readGate(eye,watch,62)==null);
            check(!readGate(eye,flags,66).fighting()&&eye.view(67,1109.5,91,11,48)==null);
        }
    }
    private static void paper(){
        var eye=new BattleSight();
        var report=tally(eye,650,12,12,false);
        for(int span:new int[]{64,82,132,360})for(int scale:new int[]{1,2,4}){
            int mid=span/2;
            for(int offset=-mid;offset<mid;offset++){
                var v=new ChartView(0,0,span,span,SAND.x()+.5-offset*scale,SAND.z()+.5,scale);
                var a=BattleInk.place(report,v,mid,mid,(l,t,r,b)->true);
                check(a!=null&&a.report()==report&&a.over(a.x(),a.y())&&!a.over(mid,mid)&&
                        a.left()>0&&a.top()>0&&a.bottom()<span&&a.right()<span&&
                        (Math.abs(mid-a.x())>16||Math.abs(mid-a.y())>14));
                var spare=BattleInk.place(report,v,mid,mid,(l,t,r,b)->t>a.y()||b<a.y());
                check(spare!=null&&!spare.over(a.x(),a.y()));
            }
        }
        var paper=new ChartView(0,0,160,160,X,Z,1);
        check(BattleInk.place(null,paper,80,80,(l,t,r,b)->true)==null);
        check(BattleInk.place(report,paper,80,80,(l,t,r,b)->false)==null);
        check(BattleInk.place(report,new ChartView(0,0,320,160,X,Z,64),160,80,(l,t,r,b)->true)==null);
        check(BattleInk.place(report,new ChartView(0,0,160,160,0,0,1),80,80,(l,t,r,b)->true)==null);
    }
    public static void main(String...args)throws Exception{
        observations();expiration();west();gate();paper();
        for(var name:java.util.List.of("zh_cn","en_us")){
            var json=JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/crownatlas/lang/"+name+".json"))).getAsJsonObject();
            for(var k:new String[]{"flags","clash","seen","time"}){
                String pattern=json.get("chart.crownatlas.battle."+k).getAsString();
                String result=String.format(pattern,"aa","bb");
                check(result.contains("aa")&&result.contains("bb")==(k.equals("seen")||k.equals("time")));
            }
            for(var site:java.util.List.of(SAND,WEST,REED))
                check(json.has(site.title())&&json.has("journey.crownatlas."+site.first().realm().key)&&
                        json.has("journey.crownatlas."+site.second().realm().key));
        }
        System.out.println("BATTLE_SIGHT_OK checks="+checks+" banners=3/4 ranks=1..24 fog=local only gate=1/2");
    }
}
