package cn.crownatlas;

import java.util.HashSet;
import static java.lang.Math.*;

/** Use the actual relief, charted obstructions and every possible first
 * tick of a sheer. No Minecraft process, save or terrain edits. */
public final class FairwayWaterCheck {
    private static final HashSet<Long> sampled=new HashSet<>();
    private static final java.util.List<Tidewater.Beacon> lamps=Tidewater.lights();
    private static double nearest=1e9,object=1e9;
    private static int depth=999,poses;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void probe(EscortCourse.Pose p){
        poses++;
        var outline=EscortHull.of(p);
        check(outline.charted(),"chart");
        double x=p.x(),z=p.z();
        for(int i=(int)floor(x-6);i<=x+6;i++)for(int j=(int)floor(z-6);j<=z+6;j++){
            if(!outline.overlaps(i+.5,j+.5,.5,.5,1.04)||!sampled.add(((long)i<<32)^(j&0xffffffffL)))continue;
            int n=LegacyFleetAudit.column(i,j);
            if(n<3||n>=256)throw new AssertionError("shoal or span "+i+","+j+" code="+n);
            depth=min(depth,n);
            for(var b:lamps){
                double w=b.kind()<2?1.5:4.5;
                nearest=min(nearest,hypot(max(0,abs(b.x()-i)-w),max(0,abs(b.z()-j)-w)));
            }
            for(var s:SeaMarks.sites())
                object=min(object,hypot(max(0,abs(s.x()-i)-s.rx()-.5),max(0,abs(s.z()-j)-s.rz()-.5)));
        }
    }
    public static void main(String[] args){
        for(int leg:new int[]{45,54,67,76,78,87}){
            int from=leg/10,to=leg%10;
            int start=Fairway.station(from,to);
            var p=SailingLane.between(from,to).at(abs(start));
            var f=ShipFrame.of(p.x(),p.z(),p.yaw());
            // Park a synthetic observer twelve blocks behind the reference
            // to expose even the last retirement step to the terrain sweep.
            var c=new VesselCourse(from,to,abs(start),f.wx(0,-12),f.wz(0,-12),p.yaw(),0,0,false,0,true);
            for(int delay=0;delay<=134;delay++){
                var route=new Fairway(c);
                var turn=c.order(true,2,-route.side,false);
                do{probe(route.pose());}while(route.advance(route.age()>=delay?turn:c));
                check(route.yielding()==(delay<134),"missed delay");
                check(route.age()==Fairway.LIMIT+1,"short sweep");
            }
            for(boolean aft:new boolean[]{true,false}){
                double u=Fairway.seatU(aft),v=Fairway.seatV(aft);
                check(abs(u)+.30<1.02&&abs(v)<3.2&&abs(v-EscortLines.MAST)>.44,"gunwale or mast");
                check(abs(v-.20)>.82,"freight");
            }
        }
        check(nearest>1.1&&object>55,"insufficient room to marks");
        System.out.printf("FAIRWAY_WATER poses=%d columns=%d minDepth=%d lightClearance=%.2f landmarkClearance=%.2f%n",
                poses,sampled.size(),depth,nearest,object);
    }
}
