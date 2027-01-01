package cn.crownatlas;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.EscortLedger.Stage.*;
import static cn.crownatlas.EscortTrail.*;
import static java.lang.Math.*;

/** Replays the blocked fourth delivery at Birch. This is a geometry and
 * steering regression, not a substitute for a live block/physics check. */
public final class EscortPassingCheck {
    private static final double MULE=1.3964844f,PERSON=.6f,PROGRESS=200.870428;
    private static final Vec3 STUCK=new Vec3(134.274,84,-1.351),OWNER=new Vec3(128.992,84,1.100);
    private static final AABB LAMP=new AABB(134.3125,86.0625,-2.6875,134.6875,86.5,-2.3125);
    private static int runs,longest;
    private static double clearance=Double.POSITIVE_INFINITY;
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static Vec3 pos(Point p){return new Vec3(p.x(),84,p.z());}
    private static AABB box(Vec3 foot,double width){
        double r=width*.5;
        return new AABB(foot.x-r,84,foot.z-r,foot.x+r,85.6,foot.z+r);
    }
    private static boolean blocked(Vec3 at,Vec3 target,Vec3 other,double width){
        Vec3 delta=target.subtract(at);
        double d=delta.horizontalDistance();
        return RoadFooting.obstructed(delta.x/d,delta.z/d,d,other.x-at.x,other.z-at.z,(MULE+width)*.5+.07);
    }
    private static boolean lamp(Vec3 at,Vec3 target){
        Vec3 delta=target.subtract(at);
        Vec3 probe=at.add(delta.normalize().scale(min(.83,delta.length())));
        return LAMP.intersects(new AABB(probe.x-.72,84.001,probe.z-.72,probe.x+.72,86.15,probe.z+.72));
    }
    private static AABB sweep(BridgePartyPath a,BridgePartyPath b,boolean pack){
        Vec3 foot=pos(a.mark(pack));
        return BridgeParty.sweep(box(foot,pack?MULE:PERSON),pos(b.mark(pack)).subtract(foot));
    }
    private static AABB post(int i){
        // Include the guard's controller stopping radius and a margin.
        return box(BridgePatrol.withdrawal(i),PERSON).inflate(.4,0,.4);
    }
    private static void returningPatrol(boolean woods){
        double length=route(woods).length();
        int steps=(int)ceil(length*10);
        var old=box(new Vec3(132.5,84,1.5),PERSON);
        int first=-1;
        for(int i=steps-160;i<steps;i++){
            var at=new BridgePartyPath(woods,false,length*i/steps,0);
            var next=at.step(length*(i+1)/steps,0);
            var pack=sweep(at,next,true);
            var driver=sweep(at,next,false);
            if(first<0&&pack.intersects(old))first=i;
            for(int slot=0;slot<2;slot++)
                require(!pack.intersects(post(slot))&&!driver.intersects(post(slot)),"patrol on public lane");
        }
        require(first==(woods?1988:1754),"unreproduced blocked inbound wagon");
    }
    private static void reproduce(){
        var path=route(true);
        var publicPair=new BridgePartyPath(true,true,path.length(),0);
        Vec3 pack=pos(publicPair.mark(true)),goal=pos(EscortMarch.lead(CLEAR,path,PROGRESS));
        Vec3 d=goal.subtract(STUCK).normalize();
        require(PROGRESS<path.length()-1.45&&STUCK.distanceToSqr(pos(END))>3.65,"premature arrival");
        require(blocked(STUCK,goal,pack,MULE),"unladen mule missing");
        require(lamp(STUCK,STUCK.add(d.x*.28+d.z*.9,0,d.z*.28-d.x*.9)),"north probe missed hanging lamp");
        require(blocked(STUCK,STUCK.add(d.x*.28-d.z*.9,0,d.z*.28+d.x*.9),pack,MULE),"south probe clear");
        for(int side:new int[]{-1,0,1}){
            var next=publicPair.step(0,side);
            require(next.side()==0&&sweep(publicPair,next,true).intersects(box(STUCK,MULE)),"public first step clear");
        }
        require(EscortMarch.passing(CLEAR,path,PROGRESS,STUCK,null)==null,"imaginary train");
        require(EscortMarch.passing(ARRIVED,path,PROGRESS,STUCK,pack)==null,"already arrived");
        require(EscortMarch.passing(CLEAR,path,path.length()-7,STUCK,pack)==null,"outside yard");
        require(EscortMarch.passing(CLEAR,path,PROGRESS,STUCK,pack.add(-6,0,0))==null,"train long gone");
    }
    private static void pass(boolean woods,Vec3 initial,int delay,boolean guards){
        var path=route(woods);
        double metres=path.length()-(initial!=null?route(true).length()-PROGRESS:6.55);
        var pair=new BridgePartyPath(!woods,true,route(!woods).length(),0);
        var guard=pos(path.at(path.length()-7.6,1.05));
        Vec3 feet=initial==null?pos(path.at(metres)):initial,velocity=Vec3.ZERO;
        boolean yielded=false;
        for(int tick=0;tick<delay+180;tick++){
            metres=max(metres,min(metres+.5,path.project(feet.x,feet.z,metres)));
            if(metres>=path.length()-1.45&&feet.distanceToSqr(pos(END))<=3.65){
                require(yielded&&pos(pair.mark(true)).x<=132.4,"did not wait for public mule");
                runs++;longest=max(longest,tick-delay);return;
            }
            Vec3 pack=pos(pair.mark(true)),driver=pos(pair.mark(false));
            Vec3 goal=EscortMarch.passing(CLEAR,path,metres,feet,pack);
            if(goal!=null)yielded=true;
            else goal=pos(EscortMarch.lead(CLEAR,path,metres));
            double d=goal.distanceTo(feet);
            velocity=velocity.scale(.546);
            if(d>=.32){
                if(lamp(feet,goal)||blocked(feet,goal,pack,MULE)||blocked(feet,goal,driver,PERSON))
                    throw new AssertionError("blocked private step "+tick+" "+feet+" -> "+goal+" pack "+pack+" driver "+driver);
                double speed=.258*min(1,d*2);
                velocity=velocity.add(goal.subtract(feet).normalize().scale(speed*speed*.98));
            }
            Vec3 nextFeet=feet.add(velocity);
            var privateBox=box(feet,MULE).minmax(box(nextFeet,MULE));
            require(!privateBox.intersects(post(0))&&!privateBox.intersects(post(1)),"patrol on passing bay");
            require(!privateBox.intersects(box(pack,MULE))&&!privateBox.intersects(box(driver,PERSON)),"body crossed train");
            require(!privateBox.intersects(box(OWNER,PERSON))&&(!guards||!privateBox.intersects(box(guard,PERSON))),"body crossed escort");
            clearance=min(clearance,max(abs(feet.x-pack.x),abs(feet.z-pack.z))-MULE);
            feet=nextFeet;
            if(tick>=delay){
                var next=pair.step(0,0);
                var front=sweep(pair,next,true);
                var back=sweep(pair,next,false);
                var now=box(feet,MULE);
                if(!front.intersects(now)&&!back.intersects(now)&&!front.intersects(box(OWNER,PERSON))&&
                        (!guards||!front.intersects(box(guard,PERSON))))pair=next;
            }
        }
        throw new AssertionError("no arrival "+feet+" "+metres);
    }
    public static void main(String[] args){
        reproduce();
        returningPatrol(false);returningPatrol(true);
        for(boolean woods:new boolean[]{false,true})for(boolean guards:new boolean[]{false,true})
            for(Vec3 initial:new Vec3[]{null,STUCK})for(int delay:new int[]{0,15,320})pass(woods,initial,delay,guards);
        // The empty pair may be poised to leave on the very tick a mule
        // pivots out from the eaves. A diagonal shortcut clips its box.
        for(int x=1320;x<=1342;x++)for(int z=-13;z<=16;z++)
            pass(true,new Vec3(x/10.,84,z/10.),0,false);
        System.out.println("ESCORT_PASSING_OK blocked=true patrol=1988/1754 cases="+runs+" grid=690 afterDeparture="+longest+" gap="+clearance);
    }
}
