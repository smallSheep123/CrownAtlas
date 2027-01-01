package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Same purchase, food issue and compressed account as the world interaction. */
public final class ReedPledgeCheck {
    private static final UUID A=new UUID(55,1),B=new UUID(55,2);
    private static int checks,loads,broken;
    private static void check(boolean good,String name){
        if(!good)throw new AssertionError(name);
        checks++;
    }
    private static CompoundTag copy(CompoundTag data)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(data,bytes);
        loads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook read(VoyageBook b)throws IOException{
        var tag=save(b);
        var fresh=VoyageBook.read(copy(tag));
        check(!fresh.locked()&&!fresh.isDirty()&&save(fresh).equals(tag),"account read");
        return fresh;
    }
    private static void bad(VoyageBook b,Consumer<CompoundTag> damage)throws IOException{
        var tag=save(b);damage.accept(tag);
        var fresh=VoyageBook.read(copy(tag));
        check(fresh.locked()&&fresh.pledge.side(new UUID(0,0))==0&&save(fresh).equals(tag),"damaged data preserved");
        broken++;
    }
    private static long buy(VoyageBook b,UUID id){
        var e=b.escorts;
        check(e.act(b,id,EscortLedger.Place.FARM,EscortLedger.Act.FOOD,0,e.view(id).revision,
                b.coins(id),100,b.grainPrice(100),true)==EscortLedger.Answer.OK,"buy rations");
        return e.live(id).revision;
    }
    private static void run(int side,boolean signed)throws IOException{
        var b=new VoyageBook();
        var f=new ReedFront();
        check(f.step(100,false,0),"muster");
        var battle=f.batch();
        if(signed){
            var q=b.orders.quote(b,A,100);
            check(b.orders.act(b,A,100,q,GrainOrders.Act.SIGN)==GrainOrders.Result.OK,"grain order");
        }
        long rev=buy(b,A);
        check(b.coins(A)==4&&b.escorts.live(A).food==3,"6 silver -> 4 and 3 food");
        b=read(b);
        var old=save(b);
        check(old.getInt("version")<17&&!old.contains("reedSupplies"),"no pledge migration");
        check(!b.pledge.send(b,f,A,null,side,rev)&&!b.pledge.send(b,f,A,battle,side,rev-1)&&
                !b.pledge.send(b,f,A,battle,0,rev)&&!b.pledge.send(b,f,A,B,side,rev)&&
                !b.pledge.send(b,f,B,battle,side,rev)&&old.equals(save(b))&&f.supplied()==0,"refused unchanged");
        var without=f.save(new CompoundTag());
        check(b.pledge.send(b,f,A,battle,side,rev)&&b.isDirty()&&f.supplied()==side,"delivery");
        check(b.escorts.live(A).food==0&&b.coins(A)==4&&b.escorts.live(A).revision==rev+1,"single debit");
        check(!b.pledge.send(b,f,A,battle,side,rev),"duplicate");
        b=read(b);
        check(b.pledge.side(battle)==side&&b.pledge.side(B)==0&&b.escorts.live(A).food==0,"reload");
        check(save(b).getInt("version")==17&&save(b).getInt("beforeReedSupplies")==old.getInt("version"),"order layer");
        var before=ReedFront.read(copy(without));
        check(before.supply(battle,b.pledge.side(battle))&&!before.supply(battle,3-side)&&
                before.save(new CompoundTag()).equals(f.save(new CompoundTag())),"recover prior scene");
        if(signed){
            check(b.orders.view(A).done()==0&&save(b).getInt("beforeReedSupplies")==16,"no escort award");
            bad(b,t->t.remove("reedSupplies"));
            bad(b,t->t.putInt("beforeReedSupplies",17));
            bad(b,t->t.putInt("version",16));
            bad(b,t->t.getCompound("reedSupplies").putInt("side",3));
            bad(b,t->t.getCompound("reedSupplies").putUUID("donor",B));
            bad(b,t->t.getCompound("reedSupplies").putUUID("batch",new UUID(0,0)));
            bad(b,t->t.getCompound("reedSupplies").putLong("revision",Long.MAX_VALUE));
            bad(b,t->t.getCompound("reedSupplies").putInt("extra",0));
        }
        long other=buy(b,B);
        check(!b.pledge.send(b,f,B,battle,3-side,other)&&b.escorts.live(B).food==3,"opposing delivery blocked");
        check(f.incoming(side==1?0:3,4)==3&&f.incoming(side==2?0:3,4)==4,"only aided company");
        f.step(4200,false,0);
        check(f.phase()==Phase.TRUCE&&f.owner()==side&&f.supplied()==side,"distant outcome");
        f.step(52200,false,0);
        check(f.phase()==Phase.STANDOFF&&!battle.equals(f.batch())&&f.supplied()==0,"new muster");
        check(!b.pledge.send(b,f,B,battle,3-side,other)&&!b.pledge.send(b,f,A,f.batch(),side,rev+1),"stale or empty");
        check(f.join(B,side)&&!b.pledge.send(b,f,B,f.batch(),3-side,other)&&f.withdraw(B)
                &&!b.pledge.send(b,f,B,f.batch(),3-side,other),"volunteer cannot pay opposition");
        long next=buy(b,A);
        check(b.pledge.send(b,f,A,f.batch(),3-side,next),"new action only");
        b=read(b);
        check(b.pledge.side(battle)==0&&b.pledge.side(f.batch())==3-side&&b.escorts.live(B).food==3,"bounded latest receipt");
    }
    public static void main(String... args)throws IOException{
        run(1,false);run(2,true);
        System.out.println("REED_PLEDGE_OK checks="+checks+" compressed="+loads+" rejected="+broken);
    }
}
