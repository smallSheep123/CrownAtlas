package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.conflict.Conflict.Phase.*;

/** Physical station and actual item handling are exercised by
 * regional_sand_supply. Here both witnesses start with the identical battle. */
public final class SandSupplyCheck {
    private static final UUID SELLER=new UUID(116,1),ENEMY=new UUID(116,2);
    private static final long START=500,END=START+MUSTER+BATTLE,NEXT=END+REST,WAR=NEXT+MUSTER;
    private static int tests,wins,losses,changes;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        tests++;
    }
    private static SandFront replay(SandFront old)throws IOException{
        var tag=old.save(new CompoundTag());
        var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(tag,bytes);
        var f=SandFront.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!f.locked()&&tag.equals(f.save(new CompoundTag())),"front on disk");
        return f;
    }
    private static SandFront settled(int winner){
        var f=new SandFront();
        check(f.step(START,true,0)&&f.step(END,true,winner)&&f.owner()==winner,"settlement");
        return f;
    }
    private static void bad(CompoundTag tag){
        var f=SandFront.read(tag);
        check(f.locked()&&tag.equals(f.save(new CompoundTag())),"malformed stock was trusted or overwritten");
    }
    private static SandFront equip(VoyageBook b,int winner,int side)throws IOException{
        var f=replay(settled(winner));
        int post=side==1?123:135;
        var c=b.fleece.station(b,f,SELLER,END,post,134);
        check(c!=null&&f.supply.queued()==null&&f.supply.current()==null,"preview dispatched");
        int wrong=post==123?135:123;
        check(!b.fleece.deliver(b,f,SELLER,END,wrong,134,c)&&
                !b.fleece.deliver(b,f,SELLER,NEXT,post,134,c)&&f.supply.queued()==null,"remote sale");
        check(b.fleece.deliver(b,f,SELLER,NEXT-1,post,134,c)&&!b.fleece.deliver(b,f,SELLER,NEXT-1,post,134,c),
                "last eligible tick");
        f=replay(f);
        var pack=f.supply.queued();
        var cash=b.save(new CompoundTag());
        check(pack!=null&&pack.source().write().equals(cash.getCompound("sandFleece"))&&
                pack.post()==post&&pack.side()==side&&b.coins(SELLER)==6+c.offer().price(),"one receipt");
        var prior=new VoyageBook();
        check(prior.fleece.quote(prior,f,SELLER,NEXT-1)==null,"purse rollback paid twice");
        var malformed=f.save(new CompoundTag());
        malformed.getCompound("outboundCloth").putInt("post",134);bad(malformed);
        malformed=f.save(new CompoundTag());malformed.getCompound("outboundCloth").getCompound("receipt")
                .putLong("paid",NEXT);bad(malformed);
        check(f.step(NEXT,false,0)&&f.phase()==PEACE,"absent witness");
        f=replay(f);
        check(!f.step(NEXT-1,true,0)&&f.step(NEXT,true,0)&&f.phase()==STANDOFF&&
                f.supply.queued()==null&&pack.equals(f.supply.current()),"wrong muster");
        malformed=f.save(new CompoundTag());
        malformed.getCompound("westPadding").putUUID("battle",pack.source().batch());bad(malformed);
        malformed=f.save(new CompoundTag());
        var used=malformed.getCompound("westPadding");
        used.putInt("slot",side==1?0:3);used.putFloat("before",20);used.putFloat("raw",16);
        bad(malformed);
        check(!b.fleece.deliver(b,f,SELLER,NEXT,post,134,c)&&!b.fleece.filled(f)&&
                b.save(new CompoundTag()).equals(cash),"stale delivery");
        return replay(f);
    }
    private static void local(int side,int i,float raw)throws IOException{
        var b=new VoyageBook();
        var f=equip(b,3-side,side);
        var batch=f.batch();
        check(f.join(SELLER,side)&&f.join(ENEMY,3-side)&&f.step(WAR,true,0),"both sides");
        int other=side==1?3:0;
        check(f.wound(batch,other,8)&&f.wound(batch,6+i,8)&&f.wound(batch,i,18)&&
                !f.wound(new UUID(116,0),i,6)&&f.supply.use()==null,"wrong file, light hit or stale actor");
        float expected=raw+Math.min((18-raw)*.5f,4);
        check(f.wound(batch,i,raw)&&f.hp(i)==expected&&expected<18&&f.supply.use().slot()==i&&
                f.supply.use().before()==18&&f.supply.use().raw()==raw&&f.supply.use().after()==expected,"one physical cut");
        check(b.wages.witness(b,f,ENEMY,batch,i,18,f.hp(i),WAR+1),"genuine damage must still count");
        var tag=f.save(new CompoundTag());
        tag.getCompound("westPadding").putInt("slot",other);bad(tag);
        tag=f.save(new CompoundTag());tag.getCompound("westPadding").putFloat("raw",Float.NaN);bad(tag);
        f=replay(f);
        check(f.bandage(batch,SELLER,i,WAR+2,expected,false)&&f.hp(i)==Math.min(20,expected+6),
                "manual aid remains independent");
        f=replay(f);
        check(f.wound(batch,i,1)&&f.hp(i)==1&&f.supply.use().raw()==raw,"second pad");
        check(f.step(WAR+BATTLE,true,3-side)&&f.owner()==3-side&&
                b.wages.quote(b,f,ENEMY,3-side,WAR+BATTLE)!=null,"win still earned");
        f=replay(f);
        long end=f.tick();
        check(b.fleece.deliver(b,f,SELLER,end,side==1?123:135,134,
                b.fleece.station(b,f,SELLER,end,side==1?123:135,134)),"next paid round");
        f=replay(f);
        check(f.supply.use()!=null&&f.supply.queued()!=null&&f.step(end+REST,true,0)&&
                f.supply.current().source().batch().equals(batch)&&f.supply.use()==null&&
                f.supply.queued()==null,"separate consecutive dispatches");
    }
    private static void noBenefit(int side)throws IOException{
        int slot=side==1?0:3;
        var b=new VoyageBook();var local=settled(3-side);
        check(b.fleece.pay(b,local,SELLER,END,b.fleece.quote(b,local,SELLER,END))&&b.coins(SELLER)==8,
                "local choice");
        local=replay(local);
        check(!local.save(new CompoundTag()).contains("outboundCloth")&&local.step(NEXT,true,0)&&
                local.step(WAR,true,0)&&local.wound(local.batch(),slot,12)&&local.hp(slot)==12&&
                local.supply.current()==null,"camp equipped a file");
        var f=equip(new VoyageBook(),0,side);
        check(f.step(WAR,true,0)&&f.wound(f.batch(),slot,0)&&f.hp(slot)==0&&f.supply.use()==null,
                "lethal damage was reversed");
        check(f.step(WAR+BATTLE,true,0)&&f.step(WAR+BATTLE+REST,true,0)&&f.supply.current()==null,
                "unused benefit carried to third battle");
    }
    private static void remote(int side)throws IOException{
        var base=equip(new VoyageBook(),0,side).save(new CompoundTag());
        for(int n=0;n<64;n++){
            var world=new UUID(116,n+1);
            var id=battleId(world,NEXT);
            var t=base.copy();t.putUUID("world",world);t.putUUID("batch",id);
            t.getCompound("westPadding").putUUID("battle",id);
            var f=SandFront.read(t);var live=SandFront.read(t);
            t.remove("westPadding");
            var plain=SandFront.read(t);
            check(f.step(WAR+100,false,0)&&plain.step(WAR+100,false,0)&&live.step(WAR,true,0),
                    "first unseen exchange");
            var pad=f.supply.use();int i=side==1?0:3;
            check(pad!=null&&pad.slot()==i&&pad.raw()==plain.hp(i)&&f.hp(i)>plain.hp(i)&&
                    live.wound(id,i,pad.raw())&&live.hp(i)==f.hp(i)&&live.supply.use().equals(pad),"same contact rule");
            for(int j=0;j<LIMIT;j++)if(j!=i)check(f.hp(j)==plain.hp(j),"an extra soldier or hit");
            var first=n==0?replay(f):SandFront.read(f.save(new CompoundTag()));
            check(first.step(WAR+BATTLE,false,0)&&first.phase()==TRUCE&&first.supply.use().equals(pad)&&
                    plain.step(WAR+BATTLE,false,0)&&f.step(WAR+BATTLE,false,0)&&
                    first.save(new CompoundTag()).equals(f.save(new CompoundTag())),"unseen catch-up replay");
            if(f.owner()==side)wins++;else if(f.owner()!=0)losses++;
            if(f.owner()!=plain.owner())changes++;
            check(first.step(WAR+BATTLE+REST,true,0)&&first.supply.current()==null,"spent pad reissued");
        }
    }
    public static void main(String[] args)throws IOException{
        for(int side:new int[]{1,2}){
            for(int i=0;i<6;i++)if(side(i)==side)for(float raw:new float[]{16,7.5f,.25f})local(side,i,raw);
            noBenefit(side);
            remote(side);
        }
        check(wins>0&&losses>0,"fixed outcome");
        System.out.println("SAND_SUPPLY_OK checks="+tests+" distant=128 won="+wins+" lost="+losses+
                " changed="+changes+" price=unchanged camp=false");
    }
}
