package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import static cn.crownatlas.ReedService.Rank.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;

/** Field authority, career, NBT and the actual two-step offer share the same facts. */
public final class ReedRollCheck {
    private static final UUID A=new UUID(56,1),B=new UUID(56,2);
    private static final int START=650,WAR=START+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE,NEXT=END+ReedFront.REST;
    private static int checks,reads,invalid;
    private static void check(boolean b,String s){
        if(!b)throw new AssertionError(s);
        checks++;
    }
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static ReedFront load(ReedFront f)throws IOException{
        var after=ReedFront.read(zip(save(f)));
        check(!after.locked()&&!after.isDirty()&&save(after).equals(save(f)),"canonical roster");
        return after;
    }
    private static CompoundTag row(CompoundTag t){
        return t.getList("service",Tag.TAG_COMPOUND).getCompound(0);
    }
    private static void corrupt(ReedFront f,Consumer<CompoundTag> alter)throws IOException{
        var t=save(f);
        alter.accept(t);
        var after=ReedFront.read(zip(t));
        check(after.locked()&&save(after).equals(t)&&!after.enlist(A,1)&&!after.join(A,1)&&
                !after.promote(A,1)&&!after.retire(A,1)&&!after.step(NEXT,true,1),"bad history");
        invalid++;
    }
    private static void packet(ReedFront f,int side)throws IOException{
        var page=new ReedGateDesk.Page(123L,101L,f.batch(),f.phase(),side,f.owner(),f.attacker(),2,2,
                f.allegiance(A),f.supplied(),3,300,true,ReedGateDesk.Notice.NONE,f.service(A,side),
                f.bows(),f.arrows(1),f.arrows(2),new ReedPay.View(0,ReedPay.AWARD,6),null,false);
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(b);
            check(page.equals(ReedGateDesk.Page.read(b))&&!b.isReadable(),"full page transport");
        }finally{b.release();}
    }
    private static ReedFront fresh(){
        var f=new ReedFront();
        check(!f.enlist(A,1)&&f.step(START,false,0),"first contact");
        return f;
    }
    private static void civilian()throws IOException{
        var f=fresh();
        var before=save(f);
        check(f.service(A,1).rank()==CIVILIAN&&f.service(A,2).merit()==0&&
                f.service(A,1).mayEnlist()&&save(f).equals(before)&&before.getInt("v")==1,"no forced service");
        check(f.join(A,1)&&!f.enlist(A,2)&&f.step(WAR,true,0),"voluntary stand");
        check(!f.enlist(A,1)&&!f.witness(A,f.batch(),3,20,15)&&f.wound(3,15),"not enlisted");
        f.step(END,true,1);
        f=load(f);
        check(f.service(A,1).rank()==CIVILIAN&&!f.service(A,1).won()&&!save(f).contains("service"),"temporary only");
        check(f.enlist(A,1)&&f.service(A,1).merit()==0&&!f.promote(A,1),"no back pay");
        f=load(f);
        check(f.retire(A,1)&&!f.enlist(A,2),"no same-battle turncoat");
    }
    private static void career(int side,boolean won)throws IOException{
        var f=fresh();int enemy=3-side,victim=side==1?3:0;
        var batch=f.batch();
        check(f.enlist(A,side)&&!f.enlist(A,side)&&!f.enlist(A,enemy)&&f.allegiance(A)==0,"service only");
        check(save(f).getInt("v")==2&&!f.retire(A,side)&&!f.promote(A,side)&&!f.mayBack(A,enemy)&&
                !f.join(A,enemy)&&f.service(A,side).rank()==RECRUIT,"defection");
        packet(f,side);
        check(f.join(A,side)&&!f.witness(A,batch,victim,20,19)&&f.step(WAR,true,0),"actual war");
        check(!f.witness(A,batch,side==1?0:3,20,19)&&!f.witness(B,batch,victim,20,18)&&
                !f.witness(A,batch,victim,20,20)&&!f.witness(A,B,victim,20,19),"wrong contact");
        check(f.witness(A,batch,victim,20,19)&&f.wound(victim,19)&&f.service(A,side).pending()&&
                !f.witness(A,batch,victim,19,18),"pending once");
        f=load(f);
        packet(f,side);
        corrupt(f,t->row(t).putUUID("pending",B));
        corrupt(f,t->row(t).putInt("banner",enemy));
        corrupt(f,t->row(t).putBoolean("promoted",true));
        corrupt(f,t->t.putInt("v",1));
        corrupt(f,t->t.getList("service",Tag.TAG_COMPOUND).add(row(t).copy()));
        corrupt(f,t->t.remove("volunteers"));
        check(f.withdraw(A)&&!f.service(A,side).pending()&&!f.witness(A,batch,victim,19,18),"withdraw wipes evidence");
        f=load(f);
        check(f.join(A,side)&&f.witness(A,batch,victim,19,18)&&f.wound(victim,18),"new contact");
        f=load(f);
        f.step(END,true,won?side:enemy);
        check(f.phase()==Phase.TRUCE&&f.allegiance(A)==0&&!f.service(A,side).pending()&&
                f.service(A,side).won()==won&&f.service(A,side).merit()==(won?1:0),"truce");
        f=load(f);
        packet(f,side);
        check(!f.step(END,true,side)&&!f.promote(A,enemy)&&f.promote(A,side)==won&&!f.promote(A,side),"promotion");
        f=load(f);
        check(f.service(A,side).rank()==(won?REGULAR:RECRUIT)&&f.retire(A,side)&&!f.enlist(A,enemy),"retirement");
        f=load(f);
        check(f.enlist(A,side)&&f.service(A,side).rank()==(won?REGULAR:RECRUIT)&&f.retire(A,side),"same service");
        f.step(NEXT,false,0);
        check(f.enlist(A,enemy)&&f.service(A,enemy).rank()==RECRUIT&&f.service(A,enemy).merit()==0,
                "next muster, new colours");
        load(f);
    }
    public static void main(String...args)throws IOException{
        civilian();
        for(int side=1;side<=2;side++){career(side,true);career(side,false);}
        System.out.println("REED_ROLL_OK checks="+checks+" reads="+reads+" rejected="+invalid);
    }
}
