package cn.crownatlas;

import java.util.HashSet;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CounterShift.*;
import static cn.crownatlas.CounterShift.Job.*;
import static java.lang.Math.*;

/** Geometry contracts for grain/road service, not a substitute for an in-game
 * walk. Live collisions, liquid, block support and visitors are probed in step. */
public final class CounterShiftCheck {
    private static int checks,desks,coach,marks;
    private static void check(boolean ok,Object where){
        if(!ok)throw new AssertionError(where);
        checks++;
    }
    private static void grain(Job job,EscortTrail.Point address,double x,double z,double tolerance){
        Vec3 post=new Vec3(address.x(),address.y(),address.z());
        var c=new Counter(job,post,post,address.yaw(),null);
        for(int i=0;i<4;i++)for(int j=0;j<4;j++)for(int k=0;k<=20;k++){
            var p=c.mark(i).lerp(c.mark(j),k*.05);
            if(job==GRAIN&&p.x-.31<4)p=p.add(0,.5,0);
            check(c.inside(p)&&p.distanceToSqr(post)<9,p);
            // Original rye walk-up scripts aim at the centre of an actor
            // with a .3 m half width, with 3 m survival interaction reach.
            check(hypot(p.x-x,p.z-z)+tolerance<3.25,p);
            if(job==GRAIN)check(p.x>=3.33&&p.x<=4.66&&p.z>=45.45&&p.z<=47.3,p);
            else check(p.x>133.31&&p.z>-2.75&&!PackHalt.occupied(p.x,p.z,.31),p);
        }
        check(!c.inside(post.add(.1,1.5,0))&&!c.inside(post.add(3,0,0)),job);
    }
    private static void charts(){
        for(var t:Atlas.graph.towns){
            var p=WaystationSites.primary(t);
            var post=new Vec3(p.x(),p.y(),p.z());
            for(int d:new int[]{0,1,-1,2,3}){
                var c=new Counter(CHART,post,post.add(0,0,d),p.yaw(),null);
                for(int i=0;i<4;i++){
                    var at=c.mark(i);
                    check(c.inside(at)&&at.distanceToSqr(post)<25,at);
                    check(abs(at.x-post.x)<.16,at);
                    marks++;
                }
                desks++;
            }
        }
    }
    private static void harness(){
        for(var line:CoachMotion.services()){
            var stop=line.stop();
            var centre=new Vec3(stop.x(),stop.y(),stop.z());
            double a=toRadians(stop.yaw());
            var post=centre.add(cos(a)*2.5,0,sin(a)*2.5);
            var sign=CoachStand.ALL.stream().filter(s->s.from()==line.from()&&s.to()==line.to()).findFirst().orElseThrow();
            var c=new Counter(HARNESS,post,post,stop.yaw()+90,sign);
            check(!c.inside(new Vec3(sign.x()+.5,post.y,sign.z()+.5)),sign);
            for(int i=0;i<4;i++){
                var p=c.mark(i);
                check(c.inside(p)&&p.distanceToSqr(post)<25,line+" "+p);
                check(p.distanceTo(centre)+.32<3.25,line);
                double side=(p.x-centre.x)*cos(a)+(p.z-centre.z)*sin(a);
                check(side>2.12&&side<2.51,line);
            }
            coach++;
        }
    }
    public static void main(String... args){
        grain(GRAIN,EscortTrail.HIRER,2.34,47.35,.35);
        grain(GRAIN,EscortTrail.HIRER,2.34,46.9,.28);
        grain(LEDGER,EscortTrail.RECEIVER,132.7,-.25,.46);
        charts();harness();
        var starts=new HashSet<Integer>();
        for(String id:new String[]{"rye/keeper","rye/merchant","roads/0","coach/0/1"}){
            int seed=id.hashCode(),breaks=0;
            starts.add(offset(seed,0,22));
            for(int i=1;i<=96;i++){
                check(!resting(seed,i,0)&&!resting(seed,i,12999)&&!resting(seed,i,23000),id);
                check(resting(seed,i,17000)==resting(seed,i,41000),id);
                if(resting(seed,i,13200))breaks++;
            }
            check(breaks>=8&&breaks<48,id);
        }
        check(starts.size()>=3&&desks==840&&coach==22&&coach==CoachStand.ALL.size()&&marks==3360,"incomplete coverage");
        System.out.printf("COUNTER_SHIFT_OK grain=true ledger=true maps=%d marks=%d coach=%d stagger=%d checks=%d%n",
                desks,marks,coach,starts.size(),checks);
    }
}
