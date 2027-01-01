package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/** Two successive battles, the actual roll and the live desk packet. No client required. */
public final class ReedBowCheck {
    private static final UUID WHO=new UUID(59,1),OTHER=new UUID(59,2);
    private static final long START=700,FIRST=START+ReedFront.MUSTER,END=FIRST+ReedFront.BATTLE;
    private static final long NEXT=END+ReedFront.REST,WAR=NEXT+ReedFront.MUSTER,FINISH=WAR+ReedFront.BATTLE;
    private static int checks,reads,rejected;
    private static void check(boolean valid,String why){
        if(!valid)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static ReedFront load(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reads++;
        return ReedFront.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
    }
    private static ReedFront back(ReedFront f)throws IOException{
        var g=load(save(f));
        check(!g.locked()&&save(f).equals(save(g))&&!g.isDirty(),"noncanonical resume");
        return g;
    }
    private static void reject(ReedFront f,Consumer<CompoundTag> change)throws IOException{
        var t=save(f);
        change.accept(t);
        var g=load(t);
        check(g.locked()&&save(g).equals(t)&&!g.step(FINISH,false,0)&&!g.callBows(WHO,f.batch(),1,NEXT),
                "accepted malformed bow history "+t);
        rejected++;
    }
    private static void page(ReedFront f,int side,boolean allowed)throws IOException{
        var p=new ReedGateDesk.Page(91,87,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(WHO),f.supplied(),3,200,true,ReedGateDesk.Notice.NONE,
                f.service(WHO,side),f.bows(),f.arrows(1),f.arrows(2),new ReedPay.View(0,ReedPay.AWARD,6),null,false);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            p.write(b);
            check(p.equals(ReedGateDesk.Page.read(b))&&!b.isReadable()&&p.mayCall()==allowed,"wrong offer "+p);
        }finally{b.release();}
    }
    private static ReedFront promoted(int side)throws IOException{
        var f=new ReedFront();
        check(f.step(START,false,0)&&f.join(WHO,side)&&!f.callBows(WHO,f.batch(),side,START),"visitor called");
        check(!f.bows()&&f.red()==2&&f.bay()==2&&save(f).getInt("v")==1,"ordinary roster");
        f=back(f);
        check(f.enlist(WHO,side)&&!f.callBows(WHO,f.batch(),side,START+1)&&!f.promote(WHO,side),"recruit called");
        page(f,side,false);
        int target=side==1?3:0;
        var first=f.batch();
        check(f.step(FIRST,true,0)&&f.witness(WHO,first,target,20,19)&&f.wound(target,19),"initial service");
        check(f.step(END,true,side)&&f.promote(WHO,side)&&!f.callBows(WHO,first,side,END),"first victory");
        f=back(f);
        check(f.step(NEXT,true,0)&&f.owner()==side&&!first.equals(f.batch())&&save(f).getInt("v")==2,"second muster");
        check(!f.bows()&&!f.callBows(WHO,f.batch(),side,NEXT)&&!f.join(WHO,3-side),"enlistment alone");
        check(f.join(WHO,side)&&!f.callBows(OTHER,f.batch(),side,NEXT)&&!f.callBows(WHO,first,side,NEXT)&&
                !f.callBows(WHO,f.batch(),3-side,NEXT)&&!f.callBows(WHO,f.batch(),side,WAR),"invalid reinforcement");
        page(f,side,true);page(f,3-side,false);
        return f;
    }
    private static ReedFront called(int side)throws IOException{
        var f=promoted(side);
        var id=f.batch();
        check(f.callBows(WHO,id,side,NEXT+80)&&f.batch().equals(id)&&f.remaining(NEXT+80)==ReedFront.MUSTER-80&&
                !f.callBows(WHO,id,side,NEXT+81)&&save(f).getInt("v")==3,"deadline or repeated order");
        f=back(f);page(f,side,false);
        check(f.red()==3&&f.bay()==3&&f.arrows(1)==8&&f.arrows(2)==8&&!f.shot(id,2,1),"reinforcements");
        check(f.withdraw(WHO)&&!f.callBows(WHO,id,side,NEXT+82)&&f.bows()&&f.allegiance(WHO)==-side,"withdrawal");
        f=back(f);
        reject(f,t->t.remove("hp2"));
        reject(f,t->t.putInt("v",2));
        reject(f,t->t.putUUID("caller",OTHER));
        reject(f,t->t.remove("volunteers"));
        reject(f,t->t.putInt("spent2",1));
        reject(f,t->t.getList("service",Tag.TAG_COMPOUND).getCompound(0).putBoolean("promoted",false));
        check(f.step(WAR,true,0)&&f.bows()&&f.phase()==Phase.WAR&&!f.callBows(WHO,id,side,WAR),"clock");
        for(int slot=0;slot<6;slot++){
            var point=ReedGate.muster(slot,side);
            check(f.hp(slot)==20&&ReedGate.inside(point)&&!ReedGate.occupies(point)&&
                    !f.opposing(id,slot,WHO),"neutrality or staging");
            for(int target=0;target<6;target++)check(f.opposing(id,slot,target)==(slot<3!=target<3)&&
                    (target==slot||point.distanceToSqr(ReedGate.muster(target,side))>2),"friendly fire or collision");
        }
        return f;
    }
    private static void handoff(int side)throws IOException{
        var f=called(side);var id=f.batch();
        check(!f.shot(id,0,1)&&!f.shot(OTHER,2,1)&&!f.shot(id,2,2),"wrong archer or missing volley");
        for(int slot:new int[]{2,4}){
            var bar=new RoadReserve(id,slot);
            bar.advance(WAR+8,false);
            check(bar.commit(true)&&f.shot(id,slot,1)&&!f.shot(id,slot,1),"one paid release");
            bar.changeWeapon();
            var spot=ReedGate.muster(slot,side);
            f.remember(id,slot,spot,bar);
            f=back(f);
            var restored=f.effort(slot);
            check(f.last(slot).equals(spot)&&Arrays.equals(bar.save(),restored.save())&&
                    restored.keepBlade()&&!restored.canDraw()&&f.spent(slot)==1,"lost blade or bow cooldown");
            reject(f,t->t.putInt("spent"+slot,0));
            reject(f,t->t.putInt("spent"+slot,9));
            if(slot==2){
                boolean held=false;
                try{RoadReserve.restore(id,2,bar.save());}catch(IllegalArgumentException ok){held=true;}
                check(held,"escort swordsman inherited bow permissions");
            }
        }
        check(!f.service(WHO,side).pending()&&f.arrows(1)==7&&f.arrows(2)==7,"NPC award");
        check(f.step(WAR+99,true,0)&&f.step(WAR+100,false,0)&&f.spent(2)==1&&f.spent(4)==1,"double charge");
        check(f.step(WAR+200,false,0)&&f.spent(2)==2&&f.spent(4)==2,"unseen exchange");
        var sparse=back(f);
        for(long now=WAR+201;now<=FINISH;now++)f.step(now,false,0);
        sparse.step(FINISH,false,0);
        check(save(sparse).equals(save(f))&&f.spent(2)==8&&f.spent(4)==8&&
                f.service(WHO,side).merit()==1&&!f.service(WHO,side).won(),"mixed simulation");
        f=back(f);
        check(f.retire(WHO,side)&&back(f).bows(),"retirement erased history");
        check(f.step(FINISH+ReedFront.REST,true,0)&&!f.bows()&&f.hp(2)==0&&f.hp(4)==0&&
                f.red()==2&&f.bay()==2&&save(f).getInt("v")==2,"volley leaked to next campaign");
        back(f);
    }
    private static void casualties(int side)throws IOException{
        var f=called(side);
        int own=side==1?2:4,other=side==1?4:2;
        var id=f.batch();
        check(f.join(WHO,side)&&!f.opposing(id,own,WHO)&&f.opposing(id,other,WHO)&&
                !f.witness(WHO,id,own,20,17)&&f.witness(WHO,id,other,20,17)&&f.wound(other,17),"archer target");
        for(int slot:new int[]{0,1,3,5})check(f.wound(slot,0),"infantry loss");
        f=back(f);
        f.step(WAR+50,true,0);
        check(f.phase()==Phase.WAR&&f.red()==1&&f.bay()==1,"last archer excluded");
        check(f.wound(other,0)&&!f.shot(id,other,1)&&f.arrows(3-side)==0&&!f.opposing(id,own,other),"dead archer fired");
        check(f.step(WAR+51,true,0)&&f.owner()==side&&f.service(WHO,side).merit()==2&&
                !f.shot(id,own,1)&&back(f).phase()==Phase.TRUCE,"victory or double award");
    }
    public static void main(String...args)throws IOException{
        for(int side=1;side<=2;side++){handoff(side);casualties(side);}
        System.out.println("REED_BOW_OK checks="+checks+" compressed="+reads+" rejected="+rejected);
    }
}
