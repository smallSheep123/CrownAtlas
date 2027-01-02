package cn.crownatlas;

import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestRoute.Plan.PASS;
import static cn.crownatlas.WestYield.*;
import static java.lang.Math.*;

/** Ordinary marches use the original timetable. Walk one stride at a
 * time to check the opening and the return separately, in both directions.
 * An optional completed west rider region supplies real collision heights. */
final class WestYieldCheck {
    private final WestRouteCheck.Saved saved;
    private int checks,meetings,closures;
    private double nearest=99,grade;
    private WestYieldCheck(String[] args){
        saved=args.length==0?null:new WestRouteCheck.Saved(Path.of(args[0]));
    }
    private void check(boolean ok,String message){
        checks++;if(!ok)throw new AssertionError(message);
    }
    private double sole(double x,double z,double radius,double fallback){
        return saved==null?fallback:saved.foot(x,z,radius);
    }
    private Vec3 rider(double x,double offset){
        double z=centre(x)+offset;
        return new Vec3(x,sole(x,z,.7,79.25-(x-11440)*.15),z);
    }
    private void survey(){
        for(double x=WEST;x<=EAST;x+=.125){
            var centre=rider(x,0);
            for(double dz=-2.5;dz<=2.5;dz+=.125){
                double h=sole(x,centre.z+dz,.31,centre.y);
                grade=max(grade,abs(h-centre.y));
            }
        }
        check(grade<=.601,"shoulder step");
        check(passing(rider(11450,0),-1,true)==null&&passing(rider(11450,.11),1,false)==null,"centre");
        check(passing(rider(11450,-.7),.5,true)==null&&passing(rider(11450,-1.4),1,true)==null,"crossing or outside");
        check(passing(new Vec3(11528,71,7996),-1,false)==null,"bridge");
        var p=rider(11455,-.7);
        var ahead=rider(11465,-1.43);
        var pair=passing(p,-1,true);
        check(pair.aim(0,ahead,ahead).z<ahead.z-.8,"trail closed early");
        check(passing(p,-1,false).aim(0,ahead,ahead).z>ahead.z-.4,"unneeded tail");
        check(pair.aim(0,ahead.add(0,12,0),ahead)==ahead,"different level");
        check(pair.aim(0,ahead,p)==p,"pulled central path");
    }
    private void ride(int direction,int bank,double speed,boolean party){
        var feet=new Vec3[24];
        int moved=0,met=0,back=0,conflict=0;
        for(int t=410;t<=990;t++){
            double x=11460.5+(t-706)*direction*speed;
            var horse=x<WEST||x>EAST?null:rider(x,bank*.70);
            var wave=horse==null?null:passing(horse,direction,party);
            for(int i=0;i<24;i++){
                int bit=1<<i;
                var ideal=WestRoute.at(i,PASS,t);
                var p=feet[i]==null?ideal:feet[i];
                var base=WestRoute.goal(i,PASS,t,p);
                var goal=wave==null?base:wave.aim(i,p,base);
                boolean same=(bank<0)==(SandFront.side(i)==1);
                if(!same)check(goal==base,"far file moved");
                if(goal!=base){
                    check(goal.x==base.x&&abs(goal.z-centre(goal.x))<=2.431,"left verge");
                    var y=sole(goal.x,goal.z,.31,p.y);
                    if(abs(y-p.y)>.601)goal=base;
                }
                double len=goal.subtract(p).horizontalDistance();
                Vec3 next=len<.32?p:p.lerp(goal,.16/len);
                if(saved!=null&&next.x>=WEST&&next.x<=EAST){
                    double h=sole(next.x,next.z,.31,next.y);
                    check(abs(h-p.y)<=.601,"walk step");
                    next=new Vec3(next.x,h,next.z);
                }
                feet[i]=next;
                // Keep observing after a fast rider has left the pass.
                if(!same)continue;
                double dx=abs(next.x-x);
                double across=bank*(next.z-centre(next.x));
                if(horse!=null&&abs(ideal.x-x)<1&&abs(ideal.z-horse.z)<1)conflict|=bit;
                if((next.x-x)*direction>3&&across>1.93)moved|=bit;
                if(horse!=null&&dx<1){
                    double clearance=abs(next.z-horse.z);
                    nearest=min(nearest,clearance);
                    check(clearance>1.07,"horse not cleared");
                    if((moved&bit)!=0)met|=bit;
                }
                if((met&bit)!=0&&dx>13&&across<1.65)back|=bit;
            }
            for(int i=0;i<24;i++)for(int k=0;k<i;k++)
                check(feet[i].subtract(feet[k]).horizontalDistance()>1.7,"files merged");
        }
        check(Integer.bitCount(conflict)==12&&met==conflict&&back==met,
                "no meaningful pass "+direction+" "+bank+" "+speed+" "+party+" "+
                Integer.bitCount(conflict)+"/"+Integer.bitCount(met)+"/"+Integer.bitCount(back));
        meetings+=Integer.bitCount(met);closures+=Integer.bitCount(back);
    }
    private void run(){
        survey();
        for(int direction:new int[]{1,-1})for(int bank:new int[]{1,-1})
            for(double speed:new double[]{.40,.51})for(boolean party:new boolean[]{true,false})
                ride(direction,bank,speed,party);
        System.out.printf(Locale.ROOT,"WEST_YIELD_OK checks=%d modes=16 source=%s meetings=%d returns=%d min=%.3f grade=%.3f%n",
                checks,saved==null?"line":"region",meetings,closures,nearest,grade);
    }
    public static void main(String[] args){
        if(args.length>1)throw new IllegalArgumentException("WestYieldCheck [west-rider-region]");
        new WestYieldCheck(args).run();
    }
}
