package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Only the live route removes an item. Here we exercise both signing orders
 * in the actual campaign purse, including payroll that predates the order. */
public final class FleeceOrderCheck {
    private static final UUID A=new UUID(96,1),B=new UUID(96,2),ZERO=new UUID(0,0);
    private static int checks,loads,rejected;
    private static final String KEY="sandFleece";
    private static void check(boolean right,String label){
        if(!right)throw new AssertionError(label);
        checks++;
    }
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);loads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var t=b.save(new CompoundTag());
        var next=VoyageBook.read(zip(t));
        check(!next.locked()&&!next.isDirty()&&next.save(new CompoundTag()).equals(t),"round trip");
        return next;
    }
    private static void bad(VoyageBook b,Consumer<CompoundTag> change)throws IOException{
        var t=b.save(new CompoundTag());change.accept(t);
        var data=zip(t);
        var failed=VoyageBook.read(data);
        check(failed.locked()&&!failed.account(A)&&failed.save(new CompoundTag()).equals(data),"quarantine");
        rejected++;
    }
    private static void both(boolean before)throws IOException{
        long war=100+SandFront.MUSTER,end=war+SandFront.BATTLE;
        var f=new SandFront();
        var b=new VoyageBook();
        check(f.step(100,true,0)&&f.join(A,1)&&f.step(war,true,0),"field");
        float hp=f.hp(22);
        check(f.wound(f.batch(),22,0)&&b.wages.witness(b,f,A,f.batch(),22,hp,0,war+8),"wages due");
        check(f.step(end,true,1)&&f.phase()==Phase.TRUCE&&f.owner()==1,"won");
        b=reload(b);
        var offer=b.fleece.quote(b,f,A,end);
        var wages=b.wages.quote(b,f,A,1,end);
        check(offer!=null&&wages!=null,"both options");
        if(before){
            check(b.wages.collect(b,f,A,1,end,wages)&&!b.fleece.pay(b,f,A,end,offer),"pay first");
            b=reload(b);
            check(b.fleece.pay(b,f,A,end,b.fleece.quote(b,f,A,end)),"then wool");
        }else{
            check(b.fleece.pay(b,f,A,end,offer)&&!b.wages.collect(b,f,A,1,end,wages),"wool first");
            b=reload(b);
            check(b.wages.collect(b,f,A,1,end,b.wages.quote(b,f,A,1,end)),"then pay");
        }
        b=reload(b);
        check(b.coins(A)==6+FleeceOrder.PRICE+SandWages.WIN&&b.wages.paid(A,f.batch())&&
                b.fleece.filled(f),"payroll and sale survive");
        check(!b.fleece.pay(b,f,A,end,offer)&&!b.wages.collect(b,f,A,1,end,wages),"both closed");
        bad(b,t->t.remove("beforeSandFleece"));
        bad(b,t->t.putInt("beforeSandFleece",22));
    }
    public static void main(String[] args)throws Exception{
        var b=reload(new VoyageBook());
        var f=new SandFront();
        var untouched=b.save(new CompoundTag());
        check(untouched.getInt("version")<22&&!untouched.contains(KEY),"legacy format");
        FleeceOrder.Offer stale=null;
        long start=700;
        for(int round=0;round<12;round++){
            long war=start+SandFront.MUSTER,end=war+SandFront.BATTLE;
            check(f.step(start,true,0)&&f.phase()==Phase.STANDOFF&&b.fleece.quote(b,f,A,start)==null,"muster");
            check(f.step(war,true,0)&&f.phase()==Phase.WAR&&b.fleece.quote(b,f,A,war)==null,"war");
            check(f.step(end,true,round%3)&&f.phase()==Phase.TRUCE&&f.tick()==end,"truce");
            long balance=b.coins(A);
            var q=b.fleece.quote(b,f,A,end);
            check(q!=null&&q.price()==2&&q.silver()==balance&&q.who().equals(A)&&q.batch().equals(f.batch()),"quote");
            check(b.fleece.quote(b,f,ZERO,end)==null&&b.fleece.quote(b,f,null,end)==null,"owner");
            check(b.fleece.quote(b,f,A,end-1)==null&&b.fleece.quote(b,f,A,end+SandFront.REST)==null,"window");
            check(!b.fleece.pay(b,f,A,end,stale)&&!b.fleece.pay(b,f,B,end,q)&&!b.fleece.pay(new VoyageBook(),f,A,end,q),"binding");
            check(!b.fleece.pay(b,f,A,end,new FleeceOrder.Offer(A,q.batch(),q.silver(),3)),"price");
            check(!b.fleece.pay(b,f,A,end,new FleeceOrder.Offer(A,B,q.silver(),2)),"batch");
            check(b.coins(A)==balance&&!b.fleece.filled(f),"unpaid");
            b.credit(A,-1);
            check(!b.fleece.pay(b,f,A,end,q),"cash changed");
            stale=b.fleece.quote(b,f,A,end);
            check(b.fleece.pay(b,f,A,end+SandFront.REST-1,stale)&&b.isDirty(),"last moment");
            b=reload(b);
            f=SandFront.read(zip(f.save(new CompoundTag())));
            check(!f.locked()&&b.coins(A)==balance+1&&b.fleece.filled(f),"cash");
            check(b.fleece.quote(b,f,B,end)==null&&!b.fleece.pay(b,f,A,end,stale),"one camp order");
            start=end+SandFront.REST;
        }
        check(b.save(new CompoundTag()).getInt("version")==22,"new version");
        bad(b,t->t.putInt("version",21));
        bad(b,t->t.remove(KEY));
        bad(b,t->t.getCompound(KEY).putUUID("owner",B));
        bad(b,t->t.getCompound(KEY).putUUID("batch",B));
        bad(b,t->t.getCompound(KEY).putUUID("field",ZERO));
        bad(b,t->t.getCompound(KEY).putLong("paid",0));
        bad(b,t->t.getCompound(KEY).putLong("ceased",Long.MAX_VALUE));
        bad(b,t->t.getCompound(KEY).putLong("opened",-10));
        bad(b,t->t.getCompound(KEY).putInt("silver",0));
        bad(b,t->t.getCompound(KEY).putDouble("silver",2));
        bad(b,t->t.getCompound(KEY).putInt("other",1));
        var rich=new VoyageBook();rich.credit(A,Long.MAX_VALUE-6);
        check(rich.fleece.quote(rich,f,A,f.tick())==null,"overflow");
        both(true);both(false);
        System.out.println("FLEECE_ORDER_OK checks="+checks+" zip="+loads+" rejected="+rejected+" truces=12");
    }
}
