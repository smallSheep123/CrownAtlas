package cn.crownatlas;

import cn.crownatlas.combat.ShotLane;
import cn.crownatlas.combat.ShotLane.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.ReedGateDesk.Action.*;
import static cn.crownatlas.ReedPatrol.*;

public final class ReedPatrolBowCheck {
    private static final UUID WHO=new UUID(131,1),A=new UUID(131,2),B=new UUID(131,3);
    private static final Vec3 GATE=Vec3.atBottomCenterOf(ReedGate.center());
    private static final long PERIOD=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST;
    private static int checks,reads;
    private static void ok(boolean good,String why){
        checks++;if(!good)throw new AssertionError(why);
    }
    private static ReedPatrol load(CompoundTag tag)throws Exception{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(tag,out);
        var r=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        ok(!r.isDirty()&&r.save(new CompoundTag()).equals(tag),"altered on load");
        reads++;return r;
    }
    private static ReedPatrol copy(ReedPatrol r)throws Exception{
        var p=load(r.save(new CompoundTag()));
        ok(!p.locked()&&r.run().equals(p.run()),"lost patrol");
        return p;
    }
    private static boolean issue(ReedFront f,ReedPatrol r,int side,boolean bow){
        return r.issue(f,WHO,side,f.batch(),A,B,GATE.add(-1,0,-1),GATE.add(1,0,-1),bow);
    }
    private static ReedGateDesk.Page page(ReedFront f,ReedPatrol r,int side){
        return new ReedGateDesk.Page(22,11,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(WHO),f.supplied(),0,3000,true,ReedGateDesk.Notice.NONE,f.service(WHO,side),
                false,0,0,new ReedPay.View(0,6,6),null,false,r.view(f.batch(),WHO,side));
    }
    private static ReedFront captain(int side){
        var f=new ReedFront();
        var r=new ReedPatrol();
        for(long start:new long[]{50,50+PERIOD}){
            int enemy=ReedCommand.east(3-side);
            long war=start+ReedFront.MUSTER;
            f.step(start,true,0);
            if(start==50)ok(!page(f,r,side).permits(PATROL_BOW)&&f.enlist(WHO,side),"civilian");
            ok(f.join(WHO,side)&&f.step(war,true,0)&&f.witness(WHO,f.batch(),enemy,20,18)&&f.wound(enemy,18)&&
                    f.step(war+ReedFront.BATTLE,true,side)&&!issue(f,r,side,true)&&
                    !page(f,r,side).permits(PATROL_BOW),"junior command");
            if(start==50)ok(f.promote(WHO,side),"promotion");
        }
        ok(f.commission(WHO,side)&&page(f,r,side).permits(PATROL)&&page(f,r,side).permits(PATROL_BOW)&&
                !page(f,r,3-side).permits(PATROL_BOW)&&!issue(f,r,3-side,true),"wrong authority");
        return f;
    }
    private static void fireLane(){
        var centre=new Vec3(1044.5,81,39.9);
        var gap=ReedPatrolMarch.across(centre);
        var watch=new ReedOrder(centre.subtract(gap),centre.add(gap));
        var at=watch.second();var enemy=new Vec3(1030.5,78,40.3);
        ok(!watch.covers(REAR,at,enemy)&&ReedPatrolMarch.cover(watch,at,enemy,8,true)&&
                !ReedPatrolMarch.cover(watch,at,enemy,0,true)&&!ReedPatrolMarch.cover(watch,at,enemy,8,false)&&
                !ReedPatrolMarch.cover(watch,at.add(5,0,0),enemy,8,true)&&
                !ReedPatrolMarch.cover(watch,at,enemy.add(-3,0,0),8,true),"ranged watch limits");
        var frame=new Frame(B,60,1);
        var origin=new Point(at.x,at.y+1.5,at.z);
        var aim=new Point(enemy.x,enemy.y+1,enemy.z);
        var shield=watch.first();
        var beside=new Box(new Point(shield.x-.7,80,shield.z-.7),new Point(shield.x+.7,84,shield.z+.7));
        var crossing=new Box(new Point(1037,79,40),new Point(1039,82,42));
        ok(new ShotLane(frame,origin,List.of(new Leg(aim,true,List.of(beside)))).assess(frame)==Verdict.CLEAR&&
                new ShotLane(frame,origin,List.of(new Leg(aim,true,List.of(beside,crossing)))).assess(frame)==Verdict.HOLD,
                "friendly crossing ignored");
    }
    private static void round(int side)throws Exception{
        var f=captain(side);
        var r=new ReedPatrol();
        var legacy=new ReedPatrol();
        ok(issue(f,legacy,side,false)&&!legacy.save(new CompoundTag()).contains("bowShots"),"changed old save");
        legacy=copy(legacy);
        ok(!legacy.bow(REAR)&&legacy.rank(REAR)==1&&legacy.rank(RUNNER)==2&&!legacy.shot(legacy.run(),REAR,1)&&
                !issue(f,legacy,side,true),"infantry retasked");
        var before=f.save(new CompoundTag());
        ok(issue(f,r,side,true)&&!issue(f,r,side,false)&&!issue(f,r,side,true)&&
                !page(f,r,side).permits(PATROL)&&!page(f,r,side).permits(PATROL_BOW)&&page(f,r,side).permits(RECALL),
                "second loan");
        UUID run=r.run();
        ok(!r.bow(0)&&r.bow(REAR)&&!r.bow(RUNNER)&&!r.bow(BANDIT)&&r.arrows()==8&&
                r.rank(0)==0&&r.rank(REAR)==2&&r.rank(RUNNER)==3,"wrong column");
        var at=GATE.add(1,0,-12);
        ok(!r.shot(B,REAR,1)&&!r.shot(run,0,1)&&!r.shot(run,BANDIT,1)&&!r.shot(run,REAR,2),"false release");
        var full=copy(r);
        var hand=r.reserve(REAR);hand.advance(90,false);
        ok(hand.commit(true)&&r.shot(run,REAR,1)&&!r.shot(run,REAR,1)&&!r.shot(run,REAR,0),"shot deduplication");
        hand.changeWeapon();
        ok(r.remember(run,REAR,at,17,hand),"bowman's wound");
        r=copy(r);
        ok(r.arrows()==7&&r.hp(REAR)==17&&r.feet(REAR).equals(at)&&r.reserve(REAR).keepBlade()&&
                !r.reserve(REAR).canDraw()&&Arrays.equals(hand.save(),r.reserve(REAR).save()),"cooldowns");
        boolean refused=false;
        try{RoadReserve.restore(run,REAR,hand.save());}catch(IllegalArgumentException expected){refused=true;}
        ok(refused,"ordinary swordsman accepted bow state");
        for(int i=0;i<6;i++){
            var bad=r.save(new CompoundTag());
            switch(i){
                case 0->bad.putInt("bowShots",-1);
                case 1->bad.putInt("bowShots",9);
                case 2->bad.putInt("bowShots",0);
                case 3->bad.remove("bowShots");
                case 4->bad.putString("bowShots","1");
                case 5->bad.getCompound("slot0").putLongArray("effort",hand.save());
            }
            var rejected=load(bad);
            ok(rejected.locked()&&!issue(f,rejected,side,true),"invalid quiver "+i);
        }
        var lost=copy(r);
        ok(lost.remember(run,REAR,at,0,hand)&&!lost.shot(run,REAR,2)&&lost.rank(RUNNER)==1&&
                !copy(lost).remember(run,REAR,at,20,hand),"fallen archer returned");
        ok(full.remember(run,0,at,0,full.reserve(0))&&full.rank(REAR)==1&&full.rank(RUNNER)==2,"lost shield");
        for(int n=2;n<=8;n++){
            ok(r.shot(run,REAR,n)&&!r.shot(run,REAR,n),"repeat "+n);
            r=copy(r);
            ok(r.spent()==n&&r.arrows()==8-n,"ammo refund "+n);
        }
        var victim=ground(1020,42);
        var stand=ground(951,39);
        ok(!r.shot(run,REAR,9)&&r.track(run,victim)&&!r.help(run,WHO,victim)&&
                r.remember(run,BANDIT,ground(1030,40),0,r.reserve(BANDIT))&&r.help(run,WHO,victim),"free ammo or aid");
        r=copy(r);
        ok(r.helping()&&r.track(run,stand)&&r.end(run,true,true)&&!r.end(run,true,true),"handover");
        r=copy(r);
        ok(r.rescue()==Rescue.SAFE&&r.arrows()==0&&!r.shot(run,REAR,1)&&
                !issue(f,r,side,false)&&!issue(f,r,side,true)&&before.equals(f.save(new CompoundTag())),"duplicate dispatch");
        f.step(50+2*PERIOD,true,0);
        ok(!issue(f,r,side,true),"called during battle");
        f.step(50+3*PERIOD-ReedFront.REST,false,0);
        ok(issue(f,r,side,false)&&!r.bow(REAR)&&!r.shot(run,REAR,1),"stale bow on next pair");
    }
    private static void resupply(int side)throws Exception{
        var f=captain(side);
        var r=new ReedPatrol();
        ok(issue(f,r,side,true)&&r.needs(4)==0&&r.supplied()==0,"new detail already full");
        UUID id=r.run();
        var post=GATE.add(1,0,-1);
        var enemy=post.add(17,0,0);
        ok(ReedSupply.safe(GATE,post,enemy,false,true)&&ReedSupply.safe(GATE,post,null,false,true)&&
                !ReedSupply.safe(GATE,post,enemy,true,true)&&!ReedSupply.safe(GATE,post,enemy,false,false)&&
                !ReedSupply.safe(GATE,post,post.add(16,0,0),false,true)&&
                !ReedSupply.safe(GATE,post,GATE.add(-16,0,0),false,true)&&
                !ReedSupply.safe(GATE,post.add(3,0,0),null,false,true),"distance, cover or enemy");
        ok(!r.replenish(id,WHO,REAR,0,0,1),"full quiver credited");
        for(int i=0;i<8;i++)ok(r.shot(id,REAR,i+1),"original shot");
        var raw=r.save(new CompoundTag());
        ok(!raw.contains("bowSupply")&&raw.getInt("bowShots")==8,"changed old patrol save");
        r=copy(r);
        ok(r.arrows()==0&&r.needs(0)==0&&r.needs(1)==1&&r.needs(16)==4,"dry patrol needs at most four");
        var offer=new ReedSupply.Offer(new ReedScreen.Offer(id,B,GATE,10),17,2,3,8,0,3);
        ok(offer.matches(r,B,17,GATE,18,2,3)&&offer.matches(r,B,17,GATE,210,2,3)&&
                !offer.matches(r,B,17,GATE,17,2,3)&&!offer.matches(r,B,17,GATE,211,2,3)&&
                !offer.matches(r,A,17,GATE,18,2,3)&&!offer.matches(r,B,22,GATE,18,2,3)&&
                !offer.matches(r,B,17,GATE,18,1,3)&&!offer.matches(r,B,17,GATE,18,2,4)&&
                !offer.matches(r,B,17,GATE.add(0,0,2),18,2,3),"changed quote");
        ok(!r.replenish(id,A,REAR,8,0,1)&&!r.replenish(B,WHO,REAR,8,0,1)&&
                !r.replenish(id,WHO,0,8,0,1)&&!r.replenish(id,WHO,REAR,7,0,1)&&
                !r.replenish(id,WHO,REAR,8,0,5)&&!r.replenish(id,WHO,REAR,8,0,0)&&
                !r.replenish(id,WHO,REAR,8,0,-1)&&r.save(new CompoundTag()).equals(raw),"invalid handoff");
        var exhausted=copy(r);
        ok(exhausted.remember(id,REAR,post,0,r.reserve(REAR))&&!exhausted.replenish(id,WHO,REAR,8,0,2),
                "fallen bowman");
        var hand=r.reserve(REAR);
        hand.advance(40,false);
        ok(hand.commit(true)&&r.remember(id,REAR,post,17,hand),"paid last release");
        ok(r.replenish(id,WHO,REAR,8,0,3)&&!r.replenish(id,WHO,REAR,8,0,3)&&
                !offer.matches(r,B,17,GATE,18,2,3)&&r.needs(5)==1,"replayed supply");
        r=copy(r);
        ok(r.arrows()==3&&r.spent()==8&&r.supplied()==3&&r.hp(REAR)==17&&
                Arrays.equals(r.reserve(REAR).save(),hand.save()),"supply reset health or cooldown");
        ok(!r.shot(id,REAR,8)&&r.shot(id,REAR,9)&&r.replenish(id,WHO,REAR,9,3,1)&&r.needs(64)==0,
                "non-monotone shot or extra credit");
        for(int n=10;n<=12;n++){
            ok(r.shot(id,REAR,n)&&!r.shot(id,REAR,n),"invalid rearmed release");
            r=copy(r);
            ok(r.arrows()+r.spent()==8+r.supplied()&&r.spent()==n,"arrow imbalance");
        }
        ok(r.arrows()==0&&!r.shot(id,REAR,13)&&!r.replenish(id,WHO,REAR,12,4,1),"fifth extra arrow");
        for(int i=0;i<7;i++){
            var invalid=r.save(new CompoundTag());
            switch(i){
                case 0->invalid.remove("bowSupply");
                case 1->invalid.putInt("bowSupply",5);
                case 2->invalid.putInt("bowSupply",-1);
                case 3->invalid.putString("bowSupply","4");
                case 4->invalid.putInt("bowShots",3);
                case 5->invalid.putInt("bowShots",13);
                case 6->invalid.remove("bowShots");
            }
            ok(load(invalid).locked(),"corrupt paid arrows "+i);
        }
        ok(r.end(id,false)&&r.needs(4)==0&&!r.replenish(id,WHO,REAR,12,4,1),"retired bow");
        f.step(50+2*PERIOD,true,0);f.step(50+3*PERIOD-ReedFront.REST,false,0);
        ok(issue(f,r,side,true)&&!id.equals(r.run())&&r.arrows()==8&&r.spent()==0&&r.supplied()==0&&
                !r.save(new CompoundTag()).contains("bowSupply"),"supply carried between patrols");
    }
    private static Vec3 ground(int x,int z){return new Vec3(x+.5,Atlas.at(x,z).y()+1,z+.5);}
    public static void main(String... args)throws Exception{
        fireLane();round(1);round(2);resupply(1);resupply(2);
        System.out.println("REED_PATROL_BOW_OK checks="+checks+" reads="+reads+" quiver=8 sides=2");
    }
}
