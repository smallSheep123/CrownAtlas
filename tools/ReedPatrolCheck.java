package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedGateDesk.Action.*;
import static cn.crownatlas.ReedPatrol.State.*;

public final class ReedPatrolCheck {
    private static final UUID A=new UUID(94,1),OTHER=new UUID(94,2),LEFT=new UUID(94,3),RIGHT=new UUID(94,4);
    private static final long FIRST=71,CYCLE=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST;
    private static final Vec3 GATE=Vec3.atBottomCenterOf(ReedGate.center());
    private static int checks,reads;
    private static void check(boolean ok,String why){
        checks++;
        if(!ok)throw new AssertionError(why);
    }
    private static ReedPatrol load(CompoundTag raw)throws Exception{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(raw,out);
        var patrol=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!patrol.isDirty()&&patrol.save(new CompoundTag()).equals(raw),"edited on load");
        reads++;return patrol;
    }
    private static boolean issue(ReedPatrol p,ReedFront f,int side){
        return p.issue(f,A,side,f.batch(),LEFT,RIGHT,GATE.add(-1,0,-1),GATE.add(1,0,-1));
    }
    private static ReedGateDesk.Page page(ReedPatrol p,ReedFront f,int side){
        var v=p.view(f.batch(),A,side);
        var page=new ReedGateDesk.Page(91,82,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(A),f.supplied(),0,3000,true,ReedGateDesk.Notice.NONE,f.service(A,side),
                false,0,0,new ReedPay.View(0,6,6),null,false,v);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(b);var read=ReedGateDesk.Page.read(b);
            check(!b.isReadable()&&read.equals(page),"approach wire");
            return read;
        }finally{b.release();}
    }
    private static void win(ReedFront f,int side,long start){
        int enemy=ReedCommand.east(3-side);
        long war=start+ReedFront.MUSTER;
        check(f.join(A,side)&&f.step(war,true,0)&&f.witness(A,f.batch(),enemy,20,18)&&f.wound(enemy,18)&&
                f.step(war+ReedFront.BATTLE,true,side)&&f.phase()==Phase.TRUCE&&f.owner()==side,"service win");
    }
    private static void round(int side)throws Exception{
        var f=new ReedFront();var p=new ReedPatrol();
        check(f.step(FIRST,true,0)&&!issue(p,f,side)&&!page(p,f,side).permits(PATROL),"civilian on parade");
        check(f.enlist(A,side),"oath");
        win(f,side,FIRST);
        check(!issue(p,f,side)&&!page(p,f,side).permits(PATROL)&&f.promote(A,side)&&
                !issue(p,f,side)&&!page(p,f,side).permits(PATROL),"lower rank orders");
        f.step(FIRST+CYCLE,true,0);win(f,side,FIRST+CYCLE);
        check(!issue(p,f,side)&&f.commission(A,side)&&page(p,f,side).permits(PATROL),"voluntary commission");
        var id=f.batch();var battle=f.save(new CompoundTag());
        check(!issue(p,f,3-side)&&!page(p,f,3-side).permits(PATROL)&&
                !f.mayPatrol(OTHER,id,side,LEFT,RIGHT)&&!f.mayPatrol(A,OTHER,side,LEFT,RIGHT)&&
                !f.mayPatrol(A,id,side,LEFT,LEFT)&&!f.mayPatrol(A,id,side,A,RIGHT),"wrong patron, post or file");
        check(!p.issue(f,A,side,id,LEFT,RIGHT,GATE,GATE)&&p.available(id),"blocked assembly lost its chance");
        check(issue(p,f,side)&&p.active()&&p.inService(f)&&!issue(p,f,side)&&
                !page(p,f,side).permits(PATROL)&&page(p,f,side).permits(RECALL),"one leave");
        var run=p.run();var point=GATE.add(0,0,-20);
        check(!id.equals(run)&&!run.equals(ReedPatrol.identity(id,A,3-side))&&!run.equals(ReedPatrol.identity(id,OTHER,side)),
                "borrowed roster");
        var effort=p.reserve(1);effort.advance(120,false);check(effort.commit(false),"spent stamina");
        check(p.remember(run,0,point,0,p.reserve(0))&&p.remember(run,1,point,2.5f,effort)&&
                p.remember(run,3,point,0,p.reserve(3)),"battle wounds");
        var tag=p.save(new CompoundTag());
        p=load(tag);var v=p.view(id,A,side);
        check(!p.locked()&&p.active()&&p.run().equals(run)&&v.state()==OUT&&v.living()==1&&v.wounded()==1&&
                v.dead()==1&&p.hp(3)==0&&p.hp(1)==2.5f&&p.reserve(1).recovering()&&point.equals(p.feet(1)),
                "lost health, bandit, effort or location");
        check(!p.remember(run,0,point,20,p.reserve(0))&&!p.remember(run,1,point,20,effort)&&
                !p.remember(OTHER,1,point,0,effort)&&!p.remember(run,1,point,Float.NaN,effort)&&
                !p.remember(run,3,point,20,p.reserve(3)),"revival or stale report");
        check(!p.end(OTHER,true)&&p.end(run,true)&&!p.end(run,true)&&!p.active()&&
                p.view(id,A,side).state()==HOME&&!issue(p,f,side),"surviving soldier couldn't return");
        p=load(p.save(new CompoundTag()));
        check(p.hp(3)==0&&p.hp(1)==2.5f&&!page(p,f,side).permits(PATROL)&&!page(p,f,side).permits(RECALL)&&
                battle.equals(f.save(new CompoundTag())),"reissued patrol or altered career");
        var wiped=load(tag);
        check(wiped.remember(run,1,point,0,effort)&&wiped.end(run,true)&&wiped.view(id,A,side).state()==ENDED&&
                !issue(wiped,f,side),"wiped team remustered");
        for(int n=0;n<8;n++){
            var bad=tag.copy();var soldier=bad.getCompound("slot1");
            switch(n){
                case 0->bad.remove("slot3");case 1->bad.putInt("v",2);case 2->bad.putInt("side",3);
                case 3->soldier.putDouble("x",6000);case 4->soldier.putFloat("hp",20.1f);
                case 5->soldier.putLongArray("effort",new long[0]);case 6->bad.putString("state","NONE");
                case 7->bad.putLong("mint",12);
            }
            var broken=load(bad);
            check(broken.locked()&&!broken.available(id)&&!issue(broken,f,side)&&!page(broken,f,side).permits(PATROL),
                    "corrupt roster trusted");
        }
        var late=load(tag);
        check(f.retire(A,side)&&!late.inService(f)&&!issue(new ReedPatrol(),f,side),"retired commander");
        check(f.enlist(A,side)&&f.step(FIRST+2*CYCLE,true,0)&&!late.inService(f)&&
                !issue(p,f,side)&&!page(p,f,side).permits(PATROL),"war exemption");
        f.step(FIRST+3*CYCLE-ReedFront.REST,false,0);
        check(f.phase()==Phase.TRUCE&&issue(p,f,side)&&!p.run().equals(run)&&p.hp(0)==20&&
                !p.remember(run,0,point,0,effort),"late blow on a different patrol");
    }
    public static void main(String... args)throws Exception{
        round(1);round(2);
        var line=CoachMotion.route(3,158);
        for(double d=0;d<=160;d+=.5){
            var p=line.at(3,d);
            double y=Atlas.at((int)p.x(),(int)p.z()).y()+1;
            check(ReedPatrolMarch.path(new Vec3(p.x(),y,p.z()))&&
                    !ReedPatrolMarch.path(new Vec3(p.x(),y+18,p.z())),"road "+d);
        }
        check(!ReedPatrolMarch.path(new Vec3(746.5,70,42.5))&&!ReedPatrolMarch.path(new Vec3(119,93,-597)),
                "walked beyond the post");
        System.out.println("REED_PATROL_OK checks="+checks+" reads="+reads+" sides=2");
    }
}
