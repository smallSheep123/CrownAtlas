package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

/** Captain identity, station geometry, repeat use and legacy patrol saves.
 * No client, terrain generation, time provider or economy is needed. */
public final class ReedOrderCheck {
    private static final UUID WHO=new UUID(113,71),LEFT=new UUID(113,72),RIGHT=new UUID(113,73);
    private static int checks,reads;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    private static ReedPatrol roundTrip(CompoundTag original)throws IOException{
        var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(original,bytes);
        var p=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!p.isDirty()&&original.equals(p.save(new CompoundTag())),"changed patrol data");reads++;
        return p;
    }
    private static Vec3 at(int metres){
        var p=CoachMotion.route(3,158).at(3,metres);
        return new Vec3(p.x(),Atlas.at((int)p.x(),(int)p.z()).y()+1,p.z());
    }
    private static ReedOrder post(Vec3 at){
        var v=ReedPatrolMarch.across(at);
        check(v!=null,"missing road "+at);return new ReedOrder(at.subtract(v),at.add(v));
    }
    private static void orders(int side)throws IOException{
        long start=300,war=start+ReedFront.MUSTER,end=war+ReedFront.BATTLE;
        var f=PatrolOrderFixture.prior(WHO,side,start);
        var p=new ReedPatrol();
        Vec3 a=at(99),b=at(101);
        var hold=post(at(96));
        check(!p.direct(f,LEFT,WHO,0,hold)&&!p.issue(f,WHO,side,f.batch(),LEFT,RIGHT,a,b),"early order");
        check(f.step(end,false,0)&&f.phase()==Phase.TRUCE,"no natural truce");
        check(!p.issue(f,LEFT,side,f.batch(),WHO,RIGHT,a,b)&&!p.issue(f,WHO,3-side,f.batch(),LEFT,RIGHT,a,b),
                "wrong captain");
        check(p.issue(f,WHO,side,f.batch(),LEFT,RIGHT,a,b),"no patrol");
        UUID run=p.run();
        var legacy=p.save(new CompoundTag());p=roundTrip(legacy);
        check(p.active()&&!p.locked()&&p.order()==null&&!legacy.contains("watch"),"old patrol");
        check(!p.direct(f,run,WHO,0,null)&&!p.direct(f,LEFT,WHO,0,hold)&&!p.direct(f,run,LEFT,1,hold)&&
                !p.direct(f,run,WHO,2,hold)&&!p.direct(f,run,WHO,3,hold)&&!p.direct(f,run,WHO,-1,hold)&&
                !p.direct(new ReedFront(),run,WHO,0,hold),"foreign sender, courier or raider");
        check(p.direct(f,run,WHO,0,hold)&&!p.direct(f,run,WHO,1,post(at(130))),"repeated hold");
        for(int i=0;i<2;i++){
            var spot=hold.post(i);
            check(hold.covers(i,spot,spot.add(7,0,0))&&!hold.covers(i,spot,spot.add(7.01,0,0))&&
                    !hold.covers(i,spot.add(-8,0,0),spot)&&!hold.covers(i,spot,spot.add(0,10,0)),
                    "guard range");
        }
        check(!hold.covers(2,a,b)&&!hold.covers(3,a,b),"wrong fighter");
        var active=p.save(new CompoundTag());p=roundTrip(active);
        check(p.inService(f)&&p.order().equals(hold)&&p.run().equals(run)&&p.feet(0).equals(a)&&p.feet(1).equals(b)&&
                p.rescue()==ReedPatrol.Rescue.WAITING&&p.hp(0)==20&&p.hp(1)==20,"shifted saved station");
        for(String key:new String[]{"x0","x1","z0","z1","y0","y1"}){
            var bad=active.copy();bad.getCompound("watch").putDouble(key,Double.POSITIVE_INFINITY);
            check(roundTrip(bad).locked(),"corrupt "+key);
        }
        var mixed=active.copy();mixed.getCompound("watch").putDouble("x1",hold.second().x+1);
        check(roundTrip(mixed).locked(),"bent line");
        mixed=active.copy();mixed.putString("state","HOME");
        check(roundTrip(mixed).locked(),"left a watch on handover");
        check(!p.direct(f,run,LEFT,0,null)&&p.direct(f,run,WHO,1,null)&&!p.direct(f,run,WHO,0,null)&&
                legacy.equals(p.save(new CompoundTag())),"revoked other captain or mutated balance");
        check(p.direct(f,run,WHO,1,hold)&&p.remember(run,0,a,0,p.reserve(0))&&
                !p.direct(f,run,WHO,0,null)&&p.direct(f,run,WHO,1,null)&&
                p.direct(f,run,WHO,1,hold),"survivor and dead guard");
        check(p.end(run,true)&&!p.active()&&p.order()==null&&!p.direct(f,run,WHO,1,hold)&&
                !p.available(f.batch())&&p.hp(0)==0&&p.hp(1)==20,"duplicated issue");
        check(!roundTrip(p.save(new CompoundTag())).locked(),"bad home record");
    }
    public static void main(String[] args)throws Exception{
        for(int d=20;d<=160;d++){
            var at=at(d);var pair=post(at);
            check(pair.first().z<at.z&&pair.second().z>at.z&&pair.first().x==pair.second().x,"cross-road spacing");
            check(ReedPatrolMarch.across(at.add(0,0,-5))==null&&ReedPatrolMarch.across(at.add(0,18,0))==null,
                    "off-road or airborne");
        }
        var north=post(new Vec3(1109.5,ReedGate.center().getY(),60.5));
        check(north.first().x<north.second().x&&north.first().z==north.second().z,"spur spacing");
        check(ReedPatrolMarch.across(at(0))==null&&ReedPatrolMarch.across(Vec3.atBottomCenterOf(ReedGate.center()))==null,
                "desk obstruction");
        orders(1);orders(2);
        System.out.println("REED_ORDER_OK sides=2 points=141 reads="+reads+" checks="+checks);
    }
}
