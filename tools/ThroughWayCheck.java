package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static java.lang.Math.*;

/** An existing road save gains one timetable, never a duplicate actor.
 * Check the through stop in both directions and the real NBT codec. */
public final class ThroughWayCheck {
    private static void require(boolean condition,String fault){
        if(!condition)throw new AssertionError(fault);
    }
    private static CompoundTag roundTrip(Method load,CompoundTag src)throws Exception{
        var output=new ByteArrayOutputStream();
        NbtIo.writeCompressed(src,output);
        var tag=NbtIo.readCompressed(new ByteArrayInputStream(output.toByteArray()));
        var actors=(RoadFolk)load.invoke(null,tag);
        return actors.save(new CompoundTag());
    }
    private static int records(PilgrimWay way)throws Exception{
        Method load=RoadFolk.class.getDeclaredMethod("load",CompoundTag.class);
        load.setAccessible(true);
        var root=new CompoundTag();
        root.putInt("version",1);
        root=roundTrip(load,root);
        var id=ThroughWay.ID;
        require(root.getAllKeys().size()==NorthWay.FIRST+NorthWay.COUNT+1&&root.contains(id)&&
                root.contains(NorthWay.POST)&&root.contains(NorthWay.PACK),"wrong roster");
        var old=root.copy();
        old.remove(id);
        require(roundTrip(load,old).equals(root),"old clocks changed");
        var unknown=root.copy();unknown.putInt("version",42);
        require(roundTrip(load,unknown).equals(unknown),"discarded future record");
        var bad=root.copy();bad.getCompound(id).putDouble("phase",Double.NaN);
        require(roundTrip(load,bad).equals(root),"invalid time");
        int count=0;
        for(boolean east:new boolean[]{true,false}){
            for(int destination:new int[]{0,way.sign(),way.last()}){
                for(int delta:new int[]{-186,-9,-1,0,1,32,187,188,189,383}){
                    var next=root.copy();
                    var tag=next.getCompound(id);
                    var phase=way.cycle(way.phase(way.at(destination),east)+ThroughWay.RATE*delta);
                    var live=way.locate(phase);
                    tag.putDouble("phase",phase);tag.putLong("time",17000+delta);
                    tag.putDouble("x",live.x());tag.putDouble("z",live.z());
                    tag.putDouble("y",Atlas.at((int)live.x(),(int)live.z()).y()+1);
                    require(roundTrip(load,next).equals(next),"bad through visit "+next);
                    count++;
                }
            }
        }
        return count;
    }
    private static void admission(){
        var gate=new RoadApproach();
        // Oncoming observer, with a second viewer inside tracking range.
        gate.entry(20,108*108,Double.POSITIVE_INFINITY,96);
        require(gate.entry(23,98*98,90*90,96)==RoadApproach.Entry.WAIT,"appeared in spectator view");
        require(gate.entry(26,97*97,110*110,96)==RoadApproach.Entry.OUTSIDE_TRACKING,"missed approaching player");
        require(gate.entry(29,85*85,110*110,96)==RoadApproach.Entry.NORMAL_VIEW,"missing visibility guard");
        require(gate.entry(32,101*101,1,96)==RoadApproach.Entry.WAIT,"out of range");
        var idle=new RoadApproach();int calls=0;
        for(int i=0;i<24000;i++)if(idle.due(i,ThroughWay.NUMBER))calls++;
        require(calls==1200,"idle budget");
    }
    public static void main(String[] args)throws Exception{
        var r=ThroughWay.road();
        require("askThroughWay".equals(GreenWay.ask(ThroughWay.ID))&&LanternRoad.traveller(ThroughWay.ID),"wrong bag");
        require(r.length()>2330&&r.length()<2400,"wrong terminal");
        require(r.point(0).equals(new PilgrimWay.Point(16.5,11.5))&&
                r.point(r.sign()).equals(new PilgrimWay.Point(780.5,30.5))&&
                r.point(r.last()).equals(new PilgrimWay.Point(2310.5,57.5)),"stops");
        int high=0,wet=0,cells=0,reloads=0;
        for(int i=1;i<=r.last();i++){
            var a=r.point(i-1);var b=r.point(i);
            require(a.distance(b)<=5.51,"jump between roads");
            for(int j=0;j<15;j++){
                var p=a.at(b,j/15.);
                var ground=Atlas.at((int)p.x(),(int)p.z());
                if(p.x()>905&&p.x()<2065)require(ground.road()&&(!ground.water()||ground.span()),"missed pass "+p);
                if(ground.span()&&p.x()<730)wet++;
                high=max(high,ground.y()+1);cells++;
            }
        }
        require(high>138&&wet>15,"flat route or missing wetland");
        for(boolean east:new boolean[]{true,false}){
            double t=r.at(r.sign()),start=r.phase(t,east);
            require(r.locate(r.moving(r.sign(),east,t)).pause()==0,"early handoff");
            require(abs(r.locate(start).pause()/ThroughWay.RATE-ThroughWay.CHECK)<1e-6,"bad rest");
            var out=r.locate(start+ThroughWay.CHECK*ThroughWay.RATE);
            require(out.pause()==0&&out.next()==r.sign()+(east?1:-1),"wrong exit");
        }
        int stops=0,steps=0;
        double start=ThroughWay.start(),phase=start;
        var prev=r.locate(phase);
        for(int i=1;i*ThroughWay.RATE<r.period()*3;i++){
            phase=r.cycle(phase+ThroughWay.RATE);
            var now=r.locate(phase);
            require(hypot(now.x()-prev.x(),now.z()-prev.z())<=ThroughWay.RATE+.00001,"clock jumped");
            require(abs(r.project(now.next(),now.east(),now.x(),now.z())-now.along())<1e-7,"wrong strip");
            if(prev.pause()<=0&&now.pause()>0)stops++;
            if(i%61==0){
                var wake=r.locate(start+i*ThroughWay.RATE);
                require(wake.east()==now.east()&&hypot(now.x()-wake.x(),now.z()-wake.z())<.00001,"clock drift");
                reloads++;
            }
            prev=now;steps++;
        }
        require(stops==12,"duplicate or missed stop");
        admission();
        int count=records(r);
        System.out.printf(Locale.ROOT,"THROUGH_OK length=%.3f spans=%d high=%d cells=%d steps=%d checks=%d stops=%d records=%d%n",
                r.length(),wet,high,cells,steps,reloads,stops,count);
    }
}
