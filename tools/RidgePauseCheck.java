package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.RidgePause.*;
import static java.lang.Math.*;

/** No world, renderer or client. Repeat the actual route projection, branch
 * disk format and yield condition, including time spent out of simulation. */
public final class RidgePauseCheck {
    private static final PilgrimWay ROAD=PilgrimWay.reed();
    private static final double MAIN=ROAD.phase(ROAD.at(FORK),false);
    private static final double RATE=PilgrimWay.pace(WALKER);
    private static int states,encounters,reloads;
    private static void check(boolean ok,String s){if(!ok)throw new IllegalStateException(s);}
    public static void main(String[] args){
        var start=ROAD.point(FORK);
        check(abs(start.x()-1595.36)<.01&&abs(start.z()-37.68)<.01,"fork moved");
        check(abs(SPUR.length()-29)<2&&SPUR.point(SPUR.last()).equals(new PilgrimWay.Point(1595.5,65.5)),"wrong mat");
        for(int i=0;i<PilgrimWay.COUNT+GreenWay.COUNT;i++){
            check(candidate(i,FORK,false,start.x(),start.z())==(i==WALKER),"wrong walker");
            check(!candidate(i,FORK,true,start.x(),start.z()),"eastbound detour");
        }
        for(double speed:new double[]{.043,.059,.071,.093,.118}){
            int shortStop=simulate(speed,0,false),after=simulate(speed,128,true),longStop=simulate(speed,900,true);
            check(shortStop<after&&after<longStop,"weather timing");
        }
        var mat=new Vec3(1595.5,137.0625,65.5);
        var key=new CompoundTag();
        new RidgePause(SPUR.length()+1).save(key);
        check(load(key,MAIN,mat)!=null,"mat load");
        check(load(key,MAIN+1,mat)==null&&load(key,MAIN,mat.add(1.9,0,0))==null&&
                load(key,MAIN,mat.add(0,4,0))==null,"forged footprint");
        check(load(new CompoundTag(),MAIN,mat)==null,"v1 file");
        for(double invalid:new double[]{END,-1,Double.NaN,Double.POSITIVE_INFINITY}){
            key.putDouble("ridge",invalid);
            check(load(key,MAIN,mat)==null,"bad stamp");
        }
        for(long day:new long[]{0,1,10,200,800}){
            long at=round((MAIN-ROAD.start(WALKER)+day*ROAD.period())/RATE);
            var plan=ROAD.locate(ROAD.start(WALKER)+at*RATE);
            check(abs(plan.along()-ROAD.at(FORK))<.03&&!plan.east(),"lost schedule");
        }
        System.out.println("RIDGE_PAUSE_OK fork="+FORK+" approachTick="+round((MAIN-ROAD.start(WALKER))/RATE)
                +" trail="+SPUR.length()+" states="+states+" encounters="+encounters+" reloads="+reloads);
    }
    private static int simulate(double speed,int rainTicks,boolean block){
        var trip=new RidgePause(0);
        var start=SPUR.point(0);
        double x=start.x()+.09,z=start.z()+.13,previousZ=z;
        int work=0,under=0,waiting=0,ticks=0;
        boolean downhill=false;
        while(++ticks<2400){
            if(!trip.advance(x,z,under<rainTicks))break;
            var here=trip.at();
            var feet=new Vec3(x,expectedY(z),z);
            var tag=new CompoundTag();
            trip.save(tag);
            var restored=load(tag,MAIN,feet);
            check(restored!=null&&restored.at().equals(here),"lost branch "+here+" "+feet);
            trip=restored;states++;
            if(ticks%7==0){
                for(long dt:new long[]{0,90,101,250,420,777,1500,2500}){
                    var later=trip.later(dt);
                    check((later==null)==(dt>=trip.remaining()),"bad time credit");
                    if(later!=null){
                        var at=later.at();
                        check(abs(later.remaining()+dt-trip.remaining())<.0001,"branch clock drift");
                        check(hypot(at.x()-here.x(),at.z()-here.z())<=RATE*dt+.001,"shortcut after unload");
                    }
                    reloads++;
                }
            }
            if(here.pause()>0){
                check(z>65&&abs(x-1595.5)<.28,"missed mat");
                if(activity(here.pause(),true)==Wayfarer.Activity.WORK)work++;
                check(activity(here.pause(),false)==Wayfarer.Activity.IDLE,"herbs in rain");
                under++;
                previousZ=z;
                continue;
            }
            downhill|=!here.east();
            check(!downhill||z<=previousZ+.001,"doubled back");
            previousZ=z;
            var goal=SPUR.point(here.next());
            var d=new Vec3(goal.x()-x,0,goal.z()-z);
            var forward=d.normalize();
            var bystander=feet.add(1.25,0,0);
            if(z>43&&z<61){
                var crossing=feet.add(forward.scale(.65));
                check(!StreetLifeGround.crossing(feet,forward,d.length(),bystander,false),"side viewer");
                check(!StreetLifeGround.crossing(feet,forward,d.length(),crossing,true),"spectator");
                check(!StreetLifeGround.crossing(feet,forward,d.length(),crossing.add(0,4,0),false),"other floor");
                if(d.length()>1){
                    check(StreetLifeGround.crossing(feet,forward,d.length(),crossing,false),"missed second player");
                    encounters++;
                    if(block&&waiting<18){waiting++;continue;}
                }
            }
            double step=min(speed,d.length());
            x+=forward.x*step;z+=forward.z*step;
            check(hypot(x-1593.5,z-66.5)>1.6,"overlaps resident");
            if(z>=44&&z<=60)check(abs(x-1593.5)<.25,"off ramp");
        }
        check(downhill&&ticks<2400&&hypot(x-start.x(),z-start.z())<.28,"fork not regained");
        check(under>=45&&under<=475&&work>=44&&waiting==(block?18:0),"pause invalid "+under+" "+work);
        check(ROAD.locate(MAIN+RATE).next()==FORK-1,"reversed");
        return ticks;
    }
}
