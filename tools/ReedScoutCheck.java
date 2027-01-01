package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.ReedScout.Course.*;
import static java.lang.Math.*;

public final class ReedScoutCheck {
    private static final UUID WHO=new UUID(128,1),A=new UUID(128,2),B=new UUID(128,3);
    private static final long PERIOD=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST;
    private static int checks;
    private static void ok(boolean good,String why){checks++;if(!good)throw new AssertionError(why);}
    private static Vec3 ground(int x,int z){
        int h=ReedBeacon.tread(x,z);
        return new Vec3(x+.5,(h<0?Atlas.at(x,z).y():h*.5)+1,z+.5);
    }
    private static void grades(){
        // Both approaches and the short hike beyond the southern limit.
        int[][] corners={{1080,46},{1080,84},{1072,84},{1072,109},{1072,84},{1008,84},{1008,46}};
        var trail=new FreeMarchTrail();
        for(int j=1;j<corners.length;j++){
            int x=corners[j-1][0],z=corners[j-1][1],u=corners[j][0],v=corners[j][1];
            while(x!=u||z!=v){
                Vec3 feet=ground(x,z),next=ground(x+Integer.signum(u-x),z+Integer.signum(v-z));
                String where=x+"/"+z;
                ok(abs(next.y-feet.y)<=.5&&ReedBeacon.tread(x,z)>0&&ReedBeacon.leaveOpen(x,z),"footing "+where);
                var cell=Atlas.at(x,z);
                ok(!cell.water()&&!cell.reserved()&&abs(feet.y-cell.y()-1)<=2,"large cut "+where);
                if(z<=101){
                    ok(!ReedScout.course(feet,true,false,false,false).stopped(),"missing link "+where);
                    if(z>=60)ok(!ReedPatrolMarch.path(feet)&&ReedPatrolMarch.across(feet)==null,"road post "+where);
                }else ok(ReedScout.course(feet,true,false,false,false)==EDGE,"boundary "+where);
                ok(hypot(x-1030,z-40)>19,"sentry reached "+where);
                trail.mark(feet);x+=Integer.signum(u-x);z+=Integer.signum(v-z);
            }
        }
        ok(trail.size()==64&&trail.latest().metres()>190,"gaps in grounded footsteps");
        // From the actual slit at the top of the short stair to the original sentry.
        var eye=new Vec3(1059.5,101.62,81.5);
        var q=CoachMotion.route(3,158).at(3,80);
        var target=new Vec3(q.x(),Atlas.at((int)q.x(),(int)q.z()).y()+2.62,q.z()+.7);
        for(int k=0;k<=192;k++){
            var a=eye.lerp(target,k/192.);
            int x=(int)a.x,z=(int)a.z;
            ok(a.y>Atlas.at(x,z).y()+1&&ReedBeacon.leaveOpen(x,z),"lookout blocked at "+x+"/"+z);
        }
    }
    private static void bounds(){
        var hill=ground(1061,84);
        var spur=ground(1046,68); // deliberately not on a prepared tread
        ok(ReedBeacon.tread(1046,68)<0&&ReedScout.course(spur,true,false,false,false)==FIELD,"paving required");
        ok(ReedScout.course(hill,true,false,false,true)==RUNNER&&
                ReedScout.course(hill,true,true,false,false)==WAIT&&
                ReedScout.course(hill,false,false,false,false)==WAIT&&
                ReedScout.course(hill,true,false,true,false)==WAIT,"broken guardrails");
        for(Vec3 a:new Vec3[]{null,new Vec3(Double.NaN,0,0),ground(977,85),ground(1080,103),
                hill.add(0,20,0),hill.add(0,-20,0)})
            ok(!ReedScout.hillside(a)&&ReedScout.course(a,true,false,false,false).stopped(),"outside "+a);
        var road=ground(1008,39);
        ok(ReedScout.course(road,true,false,false,true)==ROAD&&ReedPatrolMarch.across(road)!=null,
                "runner or watch barred at road");
    }
    private static boolean take(ReedFront f,ReedPatrol r,int side){
        var gate=Vec3.atBottomCenterOf(ReedGate.center());
        return r.issue(f,WHO,side,f.batch(),A,B,gate.add(-1,0,-1),gate.add(1,0,-1));
    }
    private static ReedPatrol reload(ReedPatrol r)throws Exception{
        var raw=r.save(new CompoundTag());
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(raw,out);
        var copy=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        ok(!copy.locked()&&!copy.isDirty()&&copy.save(new CompoundTag()).equals(raw),"rollback");
        return copy;
    }
    private static void march(int side)throws Exception{
        var f=new ReedFront();
        var r=new ReedPatrol();
        for(long start:new long[]{50,50+PERIOD}){
            int enemy=ReedCommand.east(3-side);
            long war=start+ReedFront.MUSTER;
            f.step(start,true,0);
            if(start==50)ok(f.enlist(WHO,side),"oath");
            ok(f.join(WHO,side)&&f.step(war,true,0)&&f.witness(WHO,f.batch(),enemy,20,18)&&f.wound(enemy,18)&&
                    f.step(war+ReedFront.BATTLE,true,side)&&f.owner()==side&&!take(f,r,side),"early authority");
            if(start==50)ok(f.promote(WHO,side),"promotion");
        }
        ok(f.commission(WHO,side)&&take(f,r,side),"commission");
        UUID run=r.run();
        var point=ground(1080,41);
        var across=ReedPatrolMarch.across(point);
        var order=new ReedOrder(point.subtract(across),point.add(across));
        ok(r.direct(f,run,WHO,1,order)&&reload(r).order().equals(order)&&r.direct(f,run,WHO,1,null),"hold and recall");
        ok(r.track(run,ground(1020,42))&&!r.help(run,WHO,r.feet(ReedPatrol.RUNNER)),"free rescue");
        var history=f.save(new CompoundTag());
        int first=side==1?20:0,second=side==1?20:3;
        ok(r.remember(run,0,ground(1064,84),first,r.reserve(0))&&
                r.remember(run,1,ground(1066,84),second,r.reserve(1)),"ascent");
        r=reload(r);
        var edge=ground(1072,99);
        ok(r.remember(run,1,edge,second,r.reserve(1))&&r.inService(f),"edge");
        for(int n=0;n<3;n++){
            r=reload(r);
            ok(!take(f,r,side)&&!take(f,r,3-side)&&run.equals(r.run())&&r.feet(1).equals(edge)&&
                    r.hp(0)==first&&r.hp(1)==second&&r.hp(ReedPatrol.BANDIT)==20,"duplicate at edge");
            if(first==0)ok(!r.remember(run,0,edge,20,r.reserve(0))&&!r.remember(run,1,edge,20,r.reserve(1)),"healing");
        }
        ok(r.remember(run,1,ground(1008,39),second,r.reserve(1))&&r.end(run,true)&&!r.end(run,true),"return");
        r=reload(r);
        var v=r.view(f.batch(),WHO,side);
        ok(v.state()==ReedPatrol.State.HOME&&v.living()==(side==1?2:1)&&r.rescue()==ReedPatrol.Rescue.PASSED&&
                r.hp(ReedPatrol.BANDIT)==20&&!take(f,r,side)&&history.equals(f.save(new CompoundTag())),"bypass outcome");
    }
    public static void main(String... args)throws Exception{
        grades();bounds();march(1);march(2);
        System.out.println("ReedScout OK checks="+checks+" sides=2 crossing=both margin=stop casualties=retained");
    }
}
