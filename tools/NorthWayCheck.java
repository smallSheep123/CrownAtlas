package cn.crownatlas;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;
import static java.lang.Math.*;

/** Java 17 timetable test. The full collision check uses the ordinary
 * Forge smoke harness; this test itself does not need a Minecraft world. */
public final class NorthWayCheck {
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static int marks,samples,pauses,reopens,slopes,scans;
    private static double lowest=512,highest;
    private static CompoundTag restore(CompoundTag original)throws Exception{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(original,bytes);
        var data=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        var read=RoadFolk.class.getDeclaredMethod("load",CompoundTag.class);
        read.setAccessible(true);
        reopens++;
        return ((RoadFolk)read.invoke(null,data)).save(new CompoundTag());
    }
    private static void records()throws Exception{
        var old=new CompoundTag();old.putInt("version",1);
        var roster=restore(old);
        check(roster.getAllKeys().size()==NorthWay.FIRST+NorthWay.COUNT+1,"lost ledger entries");
        for(int i=0;i<NorthWay.COUNT;i++)roster.remove(NorthWay.id(i));
        var letter=roster.getCompound(ThroughWay.ID);
        letter.putLong("time",18000);letter.putDouble("phase",823.125);
        var extended=restore(roster);
        for(var key:roster.getAllKeys())check(roster.get(key).equals(extended.get(key)),"old clock "+key);
        for(int i=0;i<NorthWay.COUNT;i++){
            String id=NorthWay.id(i);
            var r=NorthWay.road(i);
            check(extended.contains(id)&&"askNorthWay".equals(GreenWay.ask(id))&&LanternRoad.traveller(id),"voice");
            var malformed=extended.copy();
            malformed.getCompound(id).putDouble("phase",Double.NaN);
            check(restore(malformed).equals(extended),"invalid phase");
            for(int m:new int[]{0,r.sign(),r.last()})for(boolean out:new boolean[]{false,true}){
                for(int t:new int[]{-1,0,1,19,44,99,100,101,211,13819}){
                    var state=extended.copy();
                    var tag=state.getCompound(id);
                    var phase=r.cycle(r.phase(r.at(m),out)+t*NorthWay.rate(i));
                    var loc=r.locate(phase);
                    tag.putDouble("phase",phase);tag.putLong("time",41000L+t);
                    tag.putDouble("x",loc.x());tag.putDouble("z",loc.z());
                    tag.putDouble("y",Atlas.at((int)floor(loc.x()),(int)floor(loc.z())).y()+1);
                    check(restore(state).equals(state),"restore "+id+" stop "+m+" direction "+out);
                }
            }
        }
        extended.putInt("version",4);
        check(restore(extended).equals(extended),"future records");
    }
    private static void road(int i){
        var route=NorthWay.road(i);
        double rate=NorthWay.rate(i);
        check(route.length()>1555&&route.length()<1580&&route.last()>300,"short route");
        boolean gate=false;
        for(int k=0;k<route.last();k++){
            var a=route.point(k);var b=route.point(k+1);
            check(a.distance(b)<=5.51,"curve cut");
            if(abs(a.z()+1370.5)<.01)gate=abs(a.x()+70.5)<=1;
            for(int j=0;j<35;j++){
                var p=a.at(b,j/35.);
                var c=Atlas.at((int)floor(p.x()),(int)floor(p.z()));
                if(p.z()< -103.5&&p.z()> -661.5||p.z()< -869.5&&p.z()> -1345.5)
                    check(c.road()&&c.route()==Routes.KING&&!c.water()&&!c.span(),"lane left highway "+p);
                double height=c.y()+c.grade();
                lowest=min(lowest,height);highest=max(highest,height);
                if(c.grade()>.22&&c.grade()<.78)slopes++;
                marks++;
            }
        }
        check(gate,"missing public arch");
        for(boolean out:new boolean[]{false,true}){
            double exchange=route.at(route.sign()),phase=route.phase(exchange,out);
            int wait=NorthWay.exchange(i);
            check(route.locate(route.moving(route.sign(),out,exchange)).pause()==0,"early pause");
            check(abs(route.locate(phase).pause()-rate*wait)<1e-6,"pause duration");
            var end=route.locate(phase+rate*wait);
            check(end.next()==route.sign()+(out?1:-1)&&end.pause()==0,"wrong platform exit");
        }
        var start=NorthWay.start(i);
        var before=route.locate(start);
        double pos=start;
        int stops=0;
        for(int t=1;t*rate<route.period()*3;t++){
            pos=route.cycle(pos+rate);
            var now=route.locate(pos);
            if(before.pause()==0&&now.pause()>0)stops++;
            check(hypot(now.x()-before.x(),now.z()-before.z())<rate+.0001,"missed step");
            if(t%37==0){
                var away=route.locate(start+t*rate);
                check(away.east()==now.east()&&hypot(away.x()-now.x(),away.z()-now.z())<.00001,"dormant drift");
            }
            before=now;samples++;
        }
        check(stops==12,"extra stop");pauses+=stops;
        var window=new RoadApproach();
        for(int t=0;t<24000;t++)if(window.due(t,NorthWay.FIRST+i)){
            check(window.entry(t,190*190,Double.POSITIVE_INFINITY,96)==RoadApproach.Entry.WAIT,"remote creation");scans++;
        }
        check(window.entry(24001,98*98,6,96)==RoadApproach.Entry.WAIT,"spectator can see spawn");
        check(window.entry(24002,97*97,101*101,96)==RoadApproach.Entry.OUTSIDE_TRACKING,"no oncoming meeting");
        System.out.printf(Locale.ROOT,"NORTH_LANE %s metres=%.2f exchange=%s rest=%d%n",
                NorthWay.id(i),route.length(),route.point(route.sign()),NorthWay.exchange(i));
    }
    public static void main(String[] args)throws Exception{
        for(int i=0;i<NorthWay.COUNT;i++)road(i);
        records();
        check(scans==2400&&slopes>5000&&highest-lowest>70,"budget or grade");
        System.out.printf(Locale.ROOT,
                "NORTH_OK people=2 marks=%d y=%.2f..%.2f slopes=%d ticks=%d stops=%d nbt=%d dormantChecks=%d%n",
                marks,lowest,highest,slopes,samples,pauses,reopens,scans);
    }
}
