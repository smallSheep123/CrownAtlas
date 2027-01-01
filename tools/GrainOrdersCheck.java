package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.GrainOrders.*;
import static cn.crownatlas.GrainOrders.Act.*;
import static cn.crownatlas.GrainOrders.Result.*;
import static cn.crownatlas.LandLedger.Action.*;
import static cn.crownatlas.LandLedger.Stop.*;

/** Coordinates, times and arrival are fixtures. Commit real land / escort
 * receipts, compress both ledgers and verify that a receipt has only one use. */
public final class GrainOrdersCheck {
    private static final UUID A=new UUID(53,1),B=new UUID(53,2),H=new UUID(53,3);
    private static final long DAY=24_000;
    private static int checks,reloads,damaged;
    private static void check(boolean ok,String why){
        checks++;
        if(!ok)throw new AssertionError(why);
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var tag=save(b);
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        var loaded=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!loaded.locked()&&!loaded.isDirty()&&save(loaded).equals(tag),"order save changed");
        reloads++;
        return loaded;
    }
    private static Quote offer(VoyageBook b,UUID id,long at){return b.orders.quote(b,id,at);}
    private static void stale(VoyageBook b,UUID id,long at,Quote q,Act act){
        var old=save(b);
        check(b.orders.act(b,id,at,q,act)==STALE&&save(b).equals(old),"accepted stale "+act);
    }
    private static void sign(VoyageBook b,UUID id,long at){
        long cash=b.coins(id);
        var q=offer(b,id,at);
        check(q.view().stage()==Stage.OPEN&&q.view().bonus()==q.demand().bonus,"quote");
        check(b.orders.act(b,id,at,q,SIGN)==OK&&b.coins(id)==cash&&b.orders.view(id).done()==0,"signup");
        stale(b,id,at,q,SIGN);
    }
    private static void escort(VoyageBook b,UUID id,boolean give,long clock){
        var e=b.escorts;
        var start=EscortLedger.Act.START;
        var farm=EscortLedger.Place.FARM;
        check(e.act(b,id,farm,start,0,e.view(id).revision,b.coins(id),clock,b.grainPrice(clock),true)
                ==EscortLedger.Answer.OK,"take escort");
        var c=e.live(id);
        if(give){c.woods=true;c.advance(EscortLedger.Stage.ARRIVED);}
        var act=give?EscortLedger.Act.GIVE:EscortLedger.Act.ABORT;
        long rev=c.revision,cash=b.coins(id);
        check(e.act(b,id,EscortLedger.Place.SHELTER,act,0,rev,cash,clock,b.grainPrice(clock),true)
                ==EscortLedger.Answer.OK,"end escort");
        var after=save(b);
        check(e.act(b,id,EscortLedger.Place.SHELTER,act,0,rev,cash,clock,b.grainPrice(clock),true)
                !=EscortLedger.Answer.OK&&save(b).equals(after),"repeat escort");
    }
    private static void land(VoyageBook b,LandLedger.Stop stop,LandLedger.Action act,long clock){
        var v=b.land.preview(A,H,stop,clock,0,b.grainPrice(clock));
        long cash=b.coins(A);
        check(LandLedger.transaction(b,A,H,stop,clock,v,cash,act),"land "+act);
        var snapshot=save(b);
        check(!LandLedger.transaction(b,A,H,stop,clock,v,cash,act)&&snapshot.equals(save(b)),"repeat "+act);
    }
    private static void normal()throws IOException{
        var b=new VoyageBook();
        var empty=save(b);
        var q=offer(b,A,1);
        check(save(b).equals(empty)&&!b.isDirty()&&!b.account(A)&&q.view().bonus()==4,"looking costs money");
        check(offer(b,null,0)==null&&offer(b,A,-1)==null,"invalid customer or date");
        stale(b,B,1,q,SIGN);
        stale(b,A,DAY,q,SIGN);
        stale(b,A,1,q,CLAIM);
        sign(b,A,20);
        b=reload(b);
        check(b.escorts.live(A)==null&&save(b).getInt("version")==16,"independent commission");
        escort(b,A,false,30);
        check(b.orders.view(A).done()==0,"aborted trip counted");
        var before=offer(b,A,40);
        escort(b,A,true,50);
        check(b.coins(A)==12&&b.orders.view(A).done()==1&&b.tomorrowGrain(50)==1,"escort price change");
        stale(b,A,51,before,CANCEL);
        check(offer(b,B,52).view().bonus()==2,"cheap local grain");
        sign(b,B,53);
        check(b.mounts.buy(b,A,H,12)&&offer(b,H,54)==null,"ride");
        land(b,NORTH,ACCEPT,60);
        land(b,NORTH,RETURN,61);
        check(b.orders.view(A).done()==1,"returned sacks counted");
        land(b,NORTH,ACCEPT,70);
        b=reload(b);
        check(b.orders.view(A).bonus()==4&&b.land.carryingFeed(H),"lost signed quote");
        land(b,BRIDGE,DELIVER,90);
        check(b.coins(A)==4&&b.orders.view(A).stage()==Stage.READY&&b.orders.view(B).done()==0,"wrong owner");
        var claim=offer(b,A,91);
        stale(b,A,92,claim,CANCEL);
        stale(b,B,92,claim,CLAIM);
        land(b,BRIDGE,BUY_IRON,93);
        land(b,NORTH,SELL_IRON,94);
        check(b.coins(A)==7&&b.grainPrice(94)==2&&b.tomorrowGrain(94)==1,"extra money or market relief");
        b=reload(b);
        stale(b,A,DAY+1,claim,CLAIM);
        claim=offer(b,A,DAY+1);
        check(b.orders.act(b,A,DAY+1,claim,CLAIM)==OK&&b.coins(A)==11,"signed premium replaced");
        b=reload(b);
        stale(b,A,DAY+1,claim,CLAIM);
        check(offer(b,A,0).view().stage()==Stage.PAID&&offer(b,A,DAY+5).view().stage()==Stage.PAID,"clock reopened orders");
        sign(b,A,DAY*2);
        check(b.orders.view(A).done()==0,"old receipt replay");
        check(b.orders.act(b,B,DAY*2,offer(b,B,DAY*2),CANCEL)==OK&&b.coins(B)==6,"cancellation");
        reload(b);
    }
    private static void split()throws IOException{
        var b=new VoyageBook();
        sign(b,A,1);
        escort(b,A,true,10);
        check(b.orders.act(b,A,15,offer(b,A,15),CANCEL)==OK&&b.coins(A)==12&&
                !save(b).contains("grainOrders")&&save(b).getInt("version")!=16,"cancel left order");
        sign(b,A,30);
        escort(b,A,true,40);
        check(b.orders.view(A).done()==1&&b.coins(A)==18,"used pre-signing receipt");
        escort(b,A,true,45);
        escort(b,A,true,55);
        b=reload(b);
        check(b.orders.view(A).done()==2&&b.coins(A)==30&&b.orders.view(A).bonus()==2,"paid a third premium");
        b.credit(A,Long.MAX_VALUE-b.coins(A));
        var saved=save(b);
        check(b.orders.act(b,A,80,offer(b,A,80),CLAIM)==FULL&&saved.equals(save(b)),"overflow consumed order");
        b.credit(A,-2);
        check(b.orders.act(b,A,90,offer(b,A,90),CLAIM)==OK&&b.coins(A)==Long.MAX_VALUE,"retry failed");
        reload(b);
    }
    private static void convoy()throws IOException{
        var b=new VoyageBook();
        var q=offer(b,A,600);
        var j=b.bridge.journey;
        check(j.schedule(600,600,3,false),"convoy");
        for(long now=620;now<7000&&!j.finished();now+=20)j.tick(now,now,3,false,false);
        check(j.finished()&&j.trip().stolen()==2,"expected lost grain");
        check(offer(b,A,7100).view().bonus()==6&&b.tomorrowGrain(7100)==3,"no shortage");
        stale(b,A,7100,q,SIGN);
        sign(b,A,7100);
        b=reload(b);
        check(offer(b,A,DAY*3).view().bonus()==6,"order expired");
    }
    private static void damaged(VoyageBook book,Consumer<CompoundTag> edit){
        var bad=save(book);
        edit.accept(bad);
        var broken=VoyageBook.read(bad);
        check(broken.locked()&&save(broken).equals(bad)&&offer(broken,A,5)==null,"damaged ledger touched");
        damaged++;
    }
    private static CompoundTag first(CompoundTag t){return t.getList("grainOrders",Tag.TAG_COMPOUND).getCompound(0);}
    private static void preservation()throws IOException{
        var b=new VoyageBook();
        sign(b,A,1);
        damaged(b,t->t.remove("beforeGrainOrders"));
        damaged(b,t->t.remove("grainOrders"));
        damaged(b,t->t.putInt("version",1));
        damaged(b,t->first(t).putBoolean("paid",true));
        damaged(b,t->first(t).putInt("bonus",-1));
        damaged(b,t->first(t).putShort("bonus",(short)4));
        damaged(b,t->first(t).putInt("escorted",1));
        damaged(b,t->first(t).putInt("hauled",1));
        damaged(b,t->first(t).putUUID("owner",B));
        damaged(b,t->t.getList("grainOrders",Tag.TAG_COMPOUND).add(first(t).copy()));
        var old=save(b);
        first(old).putInt("bonus",8);
        var read=VoyageBook.read(old);
        check(!read.locked()&&read.orders.view(A).bonus()==8,"old price no longer supported");
        reload(read);
    }
    public static void main(String[] args)throws Exception{
        normal();split();convoy();preservation();
        System.out.println("GRAIN_ORDERS_OK checks="+checks+" binary="+reloads+" damaged="+damaged);
    }
}
