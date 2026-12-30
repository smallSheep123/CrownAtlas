package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.CarrierDesk.Action.*;
import static cn.crownatlas.Consignment.*;
import static cn.crownatlas.Consignment.Stage.*;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.Freight.Good.*;
import static cn.crownatlas.Freight.Result.*;

/** No level, chunk tickets, movement shortcuts or client. All prices, transfers,
 * stock reservations and receipts go through the real server ledger. */
public final class ConsignmentCheck {
    private static final UUID A=new UUID(35,1),B=new UUID(35,2);
    private static int checks,roundTrips,corrupt;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static void stock(Freight f){
        int[] total=new int[GOODS.length];var ids=new HashSet<Long>();
        for(var lots:f.packs.values())for(var lot:lots){
            check(ids.add(lot.serial()),"duplicate hand lot");total[lot.good().ordinal()]++;
        }
        for(var lot:f.custody.values()){
            check(ids.add(lot.serial()),"duplicate freight lot");total[lot.good().ordinal()]++;
        }
        for(var g:GOODS){
            int n=total[g.ordinal()];
            for(int i=FIRST;i<FIRST+PORTS;i++)n+=Math.toIntExact(f.counter(g,i).units());
            check(n==QUANTITY,"stock "+g);
        }
    }
    private static VoyageBook again(VoyageBook b)throws IOException{
        stock(b.market());
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(save(b),bytes);
        var copy=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!copy.locked()&&copy.consignment.revision()==b.consignment.revision(),"lost carrier save");
        check(copy.market().packs.equals(b.market().packs)&&copy.market().custody.equals(b.market().custody)
                &&copy.market().orders.equals(b.market().orders),"lost original bales");
        check(copy.goods.write().equals(b.goods.write()),"unloading queue");
        for(var e:b.consignment.entries())check(e.equals(copy.consignment.active(e.owner()))&&
                copy.coins(e.owner())==b.coins(e.owner()),"changed cargo or owner");
        for(var e:b.consignment.receipts())check(e.equals(copy.consignment.report(e.owner()))&&
                copy.coins(e.owner())==b.coins(e.owner()),"changed proceeds");
        stock(copy.market());roundTrips++;
        return copy;
    }
    private static Bale buy(VoyageBook b,UUID who,Good good,Cord cord){
        var before=b.coins(who);
        check(b.trade(who,b.market().revision,good.home,good,0,cord)==BOUGHT&&b.coins(who)==before-good.cost,"purchase");
        var bag=b.market().pack(who);
        return bag.get(bag.size()-1);
    }
    private static Entry sign(VoyageBook b,UUID who,Bale lot,long now){
        long cash=b.coins(who),revision=b.consignment.revision();
        var old=b.market();
        check(b.consign(who,lot.good().home,SIGN,lot.serial(),revision,now),"signature");
        var e=b.consignment.active(who);
        check(e.stage()==OUT&&e.bale().equals(lot)&&e.number()>lot.serial()&&e.signed()==now&&
                lot.equals(b.market().custody.get(who))&&!b.market().pack(who).contains(lot)&&b.coins(who)==cash,"custody");
        check(!b.consign(who,e.home(),SIGN,lot.serial(),revision,now)&&
                !b.consign(who,e.home(),CANCEL,e.number(),revision,now),"stale confirmation");
        check(b.trade(who,old.revision,e.home(),lot.good(),0,lot.cord())==STALE&&
                b.trade(who,b.market().revision,e.buyer(),lot.good(),lot.serial(),lot.cord())==STALE,"stale cargo sale");
        return e;
    }
    private static boolean action(VoyageBook b,Entry e,CarrierDesk.Action op,long now){
        return b.consign(e.owner(),e.home(),op,e.number(),b.consignment.revision(),now);
    }
    private static int pilot(int from,int to){
        var course=VesselCourse.start(from,to).order(false,2,0,false);
        int ticks=0;
        while(!course.arrived()){
            course=course.tick();
            if(++ticks>60000)throw new AssertionError("pilot stalled");
        }
        return ticks;
    }
    private static void route(Good g)throws IOException{
        check(pilot(g.home,g.buyer)==duration(g),"duration "+g);
        long start=TURN-7;
        var b=new VoyageBook();b.credit(A,20);
        b.atMarket(start);
        var lot=buy(b,A,g,Cord.BLUE);
        check(save(b).getInt("version")==2&&!save(b).contains(ConsignmentSave.KEY),"old freight upgraded early");
        b=again(b);
        check(!b.consign(B,g.home,SIGN,lot.serial(),0,start)&&!b.consign(A,g.buyer,SIGN,lot.serial(),0,start),"other desk");
        var e=sign(b,A,lot,start);
        check(b.onFoot(A)==0&&!b.consign(B,g.home,CANCEL,e.number(),b.consignment.revision(),start),"foreign cancel");
        var extra=List.of(buy(b,A,g,Cord.RED),buy(b,A,g,Cord.GREEN));
        check(!b.consign(A,g.home,SIGN,extra.get(0).serial(),b.consignment.revision(),start),"second live job");
        long cash=b.coins(A);
        check(!action(b,e,CANCEL,e.depart()),"departure boundary");
        b=again(b);
        var ferry=new ShipRecord(g.home);
        check(b.offer(ferry)&&b.bookPassage(ferry,A,ShipRecord.Job.PASSAGE,g.buyer)&&
                b.hold(ferry)==stamp(extra),"unable to leave origin with two other lots");
        b.atMarket(e.arrival()-1);check(e.equals(b.consignment.active(A)),"early sale");
        b.atMarket(e.arrival());
        var back=b.consignment.active(A);
        check(back.stage()==BACK&&back.price()==g.cost+3&&back.fee()==1&&b.goods.held(g,g.buyer)==1&&
                b.goods.first(g.buyer).serial()==lot.serial()&&b.goods.first(g.buyer).accepted()==e.arrival()&&
                b.market().counter(g,g.buyer).coins()==CASH-back.price()&&b.market().custody.isEmpty(),"sale amount or queue");
        b=again(b);
        b.atMarket(e.back()-1);
        check(b.coins(A)==cash-VoyageBook.FARE&&b.market().counter(g,g.buyer).units()==1,"early payment or consumed reservation");
        b.atMarket(e.back());
        var paid=b.consignment.report(A);
        check(b.consignment.active(A)==null&&paid.stage()==PAID&&paid.loss()==back.loss()&&
                paid.payout()==paid.price()-1-paid.loss()&&b.coins(A)==cash-VoyageBook.FARE+paid.payout(),"return");
        b=again(b);
        for(int i=0;i<50;i++)b.atMarket(e.back()+i);
        check(b.coins(A)==cash-VoyageBook.FARE+paid.payout()&&b.market().pack(A).equals(extra)&&
                b.goods.held(g,g.buyer)==1,"duplicate payment or overwritten hand");
        check(!b.goods.distant(g.buyer,e.back(),true)&&b.goods.distant(g.buyer,e.back()+HarbourGoods.GRACE,true)&&
                !b.goods.complete(g.buyer,lot.serial()),"repeated off-site unloading");
        b=again(b);
        check(b.atMarket(e.back()+TURN).counter(g,g.buyer).units()==0&&paid.equals(b.consignment.report(A)),"backlog retained");
    }
    private static void cancellations()throws IOException{
        var b=new VoyageBook();b.credit(A,30);
        var first=buy(b,A,SALT,Cord.BLUE);
        var other=buy(b,A,SALT,Cord.RED);
        var e=sign(b,A,first,0);
        check(action(b,e,CANCEL,599)&&b.market().pack(A).equals(List.of(other,first))&&
                b.consignment.report(A).cancelled()&&b.consignment.report(A).stage()==TAKEN,"cancel did not restore exact lot");
        b=again(b);
        var next=sign(b,A,first,599);
        check(!action(b,e,CANCEL,599)&&next.number()!=e.number()&&b.consignment.report(A).number()==e.number(),"old slip cancelled new one");
        var extra=buy(b,A,SALT,Cord.GREEN);
        check(action(b,next,CANCEL,600)&&b.consignment.active(A).stage()==READY&&
                b.market().pack(A).equals(List.of(other,extra))&&!action(b,next,TAKE,700),"full cancellation");
        b=again(b);b.atMarket(next.back());
        check(b.consignment.active(A).cancelled()&&b.goods.empty(),"cancelled lot sold");
        check(b.trade(A,b.market().revision,SALT.home,SALT,other.serial(),other.cord())==RETURNED,"clear space");
        check(!b.consign(A,SALT.buyer,TAKE,next.number(),b.consignment.revision(),next.back()),"foreign desk");
        long stamp=b.consignment.revision();
        check(action(b,next,TAKE,next.back())&&b.market().pack(A).equals(List.of(extra,first))&&
                !b.consign(A,SALT.home,TAKE,next.number(),stamp,next.back())&&!action(b,next,TAKE,next.back()),"repeat collection");
        again(b);
    }
    private static void batch()throws IOException{
        var b=new VoyageBook();
        var users=new UUID[]{A,B,new UUID(35,3),new UUID(35,4)};
        var e=new Entry[4];
        for(int i=0;i<users.length;i++)e[i]=sign(b,users[i],buy(b,users[i],SALT,CORDS[i%3]),15);
        b=again(b);
        b.atMarket(e[0].back()+TURN);
        check(b.market().counter(SALT,7).units()==3&&b.goods.held(SALT,7)==3&&
                b.market().counter(SALT,7).coins()==CASH-12,"batch stock or money");
        for(int i=0;i<3;i++){
            var r=b.consignment.report(users[i]);
            check(r!=null&&r.number()==e[i].number()&&r.price()==5-i&&b.coins(users[i])==4+r.payout(),"same-tick ordering");
        }
        b=again(b);
        var refused=b.consignment.active(users[3]);
        check(refused.stage()==READY&&!refused.cancelled()&&refused.price()==0&&refused.fee()==0&&refused.loss()==0&&
                b.market().pack(users[3]).isEmpty()&&b.coins(users[3])==4,"low bid confiscated stock");
        check(!b.consign(A,6,TAKE,refused.number(),b.consignment.revision(),refused.back()+TURN),"foreign pickup");
        check(action(b,refused,TAKE,refused.back()+TURN)&&!action(b,refused,TAKE,refused.back()+TURN)&&
                b.market().pack(users[3]).equals(List.of(e[3].bale()))&&b.coins(users[3])==4,"free return of original lot");
        for(int i=0;i<3;i++)check(b.goods.complete(7,e[i].bale().serial()),"quay order");
        again(b);
    }
    private static int risk(){
        int lost=0;
        for(int i=1;i<=6000;i++){
            var bale=new Bale(i,SALT,Cord.BLUE,5);
            var sold=new Entry(A,i+1,bale,0,PAID,3,false);
            var retried=new Entry(A,i+5,bale,100,PAID,3,false);
            check(sold.loss()==retried.loss()&&sold.payout()-SALT.cost==-sold.loss(),"reroll or excess loss");
            lost+=sold.loss();
        }
        check(lost>850&&lost<1150,"unexpected fraction of sea losses");
        return lost;
    }
    private static void ceiling()throws IOException{
        var b=new VoyageBook();
        var e=sign(b,A,buy(b,A,WICK,Cord.RED),1);
        b.credit(A,Long.MAX_VALUE-b.coins(A));
        b.atMarket(e.back());
        check(b.consignment.active(A).stage()==DUE&&b.coins(A)==Long.MAX_VALUE&&b.consignment.report(A)==null,"lost overflow");
        b=again(b);b.atMarket(e.back());
        b.credit(A,-15); b.atMarket(e.back()+40);
        var paid=b.consignment.report(A);
        check(paid.stage()==PAID&&b.coins(A)==Long.MAX_VALUE-15+paid.payout(),"pending credit");
        b=again(b);b.atMarket(e.back()+1000);
        check(paid.equals(b.consignment.report(A))&&b.coins(A)==Long.MAX_VALUE-15+paid.payout(),"retried payment twice");
    }
    private static void broken(CompoundTag root,VoyageBook book,Consumer<CompoundTag> change){
        var edited=root.copy();change.accept(edited);
        try{
            ConsignmentSave.read(edited,book.market(),book.goods,Map.of(A,4L));
            throw new AssertionError("accepted damaged record");
        }catch(IllegalArgumentException expected){corrupt++;}
    }
    private static void damage()throws IOException{
        var b=new VoyageBook();var e=sign(b,A,buy(b,A,SALT,Cord.GREEN),0);
        var data=save(b);
        check(data.getInt("version")==9&&data.getCompound(FreightSave.KEY).getInt("version")==3,"unmarked escrow");
        broken(data,b,t->t.remove(ConsignmentSave.KEY));
        broken(data,b,t->t.getCompound(ConsignmentSave.KEY).putLong("revision",4));
        broken(data,b,t->t.getCompound(ConsignmentSave.KEY).getList("active",Tag.TAG_COMPOUND).getCompound(0).putUUID("owner",B));
        broken(data,b,t->t.getCompound(ConsignmentSave.KEY).getList("active",Tag.TAG_COMPOUND).getCompound(0).putString("cord","BLUE"));
        var market=data.getCompound(FreightSave.KEY).copy();
        var holders=market.getList("custody",Tag.TAG_COMPOUND);
        holders.add(holders.getCompound(0).copy());
        try{FreightSave.read(market);throw new AssertionError("duplicate original");}
        catch(IllegalArgumentException expected){corrupt++;}
        b.atMarket(e.arrival());
        broken(save(b),b,t->t.getCompound(ConsignmentSave.KEY).getList("active",Tag.TAG_COMPOUND).getCompound(0).putInt("price",3));
        b.elapsed=1200;
        b=again(b);
        // The sale has left custody. Losing the return manifest must not
        // turn this save into a valid solo time jump and erase the debt.
        check(b.consignment.active(A).stage()==BACK&&b.market().custody.isEmpty(),"missing return fixture");
        var lost=save(b);lost.remove(ConsignmentSave.KEY);
        TravelTime.unwrap(lost,new VoyageBook());
        try{
            TravelTime.verify(lost,new Consignment());
            throw new AssertionError("missing sold cargo notice accepted");
        }catch(IllegalArgumentException expected){corrupt++;}
        var clean=new VoyageBook();clean.elapsed=900;
        check(again(clean).elapsed==900,"elapsed without consignments");
        for(String key:List.of("passageElapsed","beforePassage","consignmentRevision")){
            var tagged=save(clean);tagged.remove(key);
            try{
                TravelTime.unwrap(tagged,new VoyageBook());
                throw new AssertionError("missing time field "+key);
            }catch(IllegalArgumentException expected){corrupt++;}
        }
    }
    private static VoyageBook quay(){
        var b=new VoyageBook();
        buy(b,A,SALT,Cord.BLUE);buy(b,A,SALT,Cord.RED);
        b.atMarket(31887);
        for(var lot:b.market().pack(A))
            check(b.trade(A,b.market().revision,7,SALT,lot.serial(),lot.cord())==SOLD,"sale on arrival");
        return b;
    }
    private static void passage()throws IOException{
        // Two sales in port 7, then take the reverse boat to the warning.
        // At the berth neither lot is 2,600 ticks old. By the warning both
        // must have cleared before the buyer's outstanding demand is priced.
        var awake=quay();
        var slept=again(awake);
        var local=again(awake);
        var course=VesselCourse.start(7,6).order(false,2,0,false);
        for(int i=0;i<1810;i++)course=course.tick();
        var trip=PassengerPlan.plan(course,false,true);
        check(trip!=null&&trip.stop()==PassengerPlan.Stop.DANGER,"warning fixture");
        long begin=31887+1810,end=begin+trip.elapsed();
        for(long t=begin-begin%40+40;t<=end;t+=40)awake.goods.distant(7,t,true);
        awake.atMarket(end);
        slept.elapsed=local.elapsed=trip.elapsed();
        slept.passageMarket(begin,begin,p->true);
        local.passageMarket(begin,begin,p->false);
        check(awake.goods.empty()&&slept.goods.empty()&&awake.market().price(SALT,7)==4&&
                FreightSave.write(awake.market()).equals(FreightSave.write(slept.market())),"sleep changed bid");
        check(local.goods.held(SALT,7)==2&&local.market().price(SALT,7)==3,"stole a local delivery");
        long pulse=end-end%40+40;
        local.goods.passage(end,pulse+239,p->true);
        check(local.goods.held(SALT,7)==2,"no grace after leaving");
        local.goods.passage(pulse+239,pulse+240,p->true);
        check(local.goods.held(SALT,7)==1&&local.goods.first(7).cord()==Cord.RED,"FIFO or pulse");
        local.goods.passage(pulse+240,pulse+479,p->true);
        check(local.goods.held(SALT,7)==1,"second lot too early");
        local.goods.passage(pulse+479,pulse+480,p->true);
        check(local.goods.empty(),"second hand-off");
        again(slept);
    }
    private static void crossedOrders()throws IOException{
        var b=new VoyageBook();
        var third=new UUID(35,3);
        long first=45000-GRACE-duration(SALT);
        b.atMarket(first);
        var one=sign(b,A,buy(b,A,SALT,Cord.RED),first);
        sign(b,B,buy(b,B,SALT,Cord.BLUE),first);
        long start=first+3000;
        b.atMarket(start);
        var last=sign(b,third,buy(b,third,SALT,Cord.GREEN),start);
        var reference=again(b);
        var local=again(b);
        // Two bales unload at 47,600 and 47,840 before the 48,000 bid.
        // The third starts a new absence timer at the next pulse.
        for(long t=start-start%40+40;t<=last.back();t+=40){
            reference.goods.distant(7,t,true);
            if(t==one.arrival()||t==last.arrival())reference.atMarket(t);
        }
        reference.atMarket(last.back());
        b.elapsed=local.elapsed=last.back()-start;
        int[] probes={0};
        b.passageMarket(start,start,p->{probes[0]++;return true;});
        check(probes[0]==1,"repeated quay scan");
        local.passageMarket(start,start,p->false);
        check(b.goods.empty()&&b.consignment.report(third).price()==4&&
                FreightSave.write(b.market()).equals(FreightSave.write(reference.market())),"late bid used stale queue");
        check(local.goods.held(SALT,7)==3&&local.consignment.report(third).price()==3,"watched quay advanced");
        b=again(b);b.atMarket(start);
        for(var who:List.of(A,B,third))
            check(reference.coins(who)==b.coins(who)&&reference.consignment.report(who).equals(b.consignment.report(who)),
                    "crossed return settled out of order or twice");
    }
    public static void main(String[] args)throws Exception{
        for(var g:GOODS)route(g);
        cancellations();batch();ceiling();damage();passage();crossedOrders();
        int losses=risk();
        System.out.printf(Locale.ROOT,"CONSIGNMENT_OK routes=6 checks=%d nbt=%d rejected=%d losses=%d/6000%n",checks,roundTrips,corrupt,losses);
    }
}
