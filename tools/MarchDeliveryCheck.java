package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.MarchDelivery.*;
import static cn.crownatlas.MarchDelivery.Action.*;
import static cn.crownatlas.MarchDelivery.Kind.*;

/** Offline only. No player movement, server clock mutation or game client. */
public final class MarchDeliveryCheck {
    private static final UUID A=new UUID(61,1),B=new UUID(61,2),H=new UUID(61,3);
    private static final long DAY=24000;
    private static int checks,reloads;
    private static void check(boolean yes,String reason){
        if(!yes)throw new AssertionError(reason);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook reload(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        var b=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!b.locked()&&!b.isDirty()&&t.equals(save(b)),"account changed on load");
        reloads++;
        return b;
    }
    private static Quote ask(VoyageBook b,String actor,long time){
        return b.parcels.quote(b,A,actor,true,time);
    }
    private static void act(VoyageBook b,String actor,long time,Action action){
        var q=ask(b,actor,time);
        long old=b.coins(A);
        check(q!=null&&q.action()==action,"expected "+action+" at "+actor+", got "+q);
        var offer=new MarchWire.Offer(q.ticket(),action,999);
        var bytes=new FriendlyByteBuf(Unpooled.buffer());
        try{
            MarchWire.Offer.write(bytes,offer);
            check(MarchWire.Offer.read(bytes).equals(offer)&&!bytes.isReadable(),"offer round trip");
            var owner=new FreightWire.Pack(7,A,1<<10,q.ticket());
            owner.write(bytes);
            owner.publicView().write(bytes);
            check(FreightWire.Pack.read(bytes).equals(owner),"personal ticket round trip");
            var observer=FreightWire.Pack.read(bytes);
            check(observer.parcel()==null&&observer.shape()==q.ticket().kind()&&
                    observer.stamp()==Rations.visible(owner.stamp())&&!bytes.isReadable(),"public cargo hides the fee");
        }finally{bytes.release();}
        check(!b.parcels.commit(b,B,actor,true,time,q)&&b.coins(B)==6,"another account");
        check(!b.parcels.commit(b,A,"roads/123",true,time,q),"a map seller");
        b.setDirty(false);
        check(b.parcels.commit(b,A,actor,true,time,q)&&b.isDirty(),"commit");
        long expected=old+(action==DELIVER?q.ticket().pay():0);
        var after=save(b);
        check(!b.parcels.commit(b,A,actor,true,time,q)&&b.coins(A)==expected&&after.equals(save(b)),"replay");
    }
    private static void journey(Kind k,Kind other)throws IOException{
        var b=new VoyageBook();
        var initial=save(b);
        check(b.parcels.quote(b,A,k.stall,false,1).action()==CLOSED,"outside working hours");
        check(ask(b,k.driver,1)==null&&ask(b,k.stall,1).action()==TAKE&&initial.equals(save(b))&&!b.account(A),"look only");
        var old=ask(b,k.stall,1);
        check(!b.parcels.commit(b,A,k.stall,false,1,old)&&!b.parcels.commit(b,A,k.stall,true,DAY,old),"closed or stale");
        act(b,k.stall,1,TAKE);
        check(b.coins(A)==6&&b.parcels.ticket(A).kind()==k&&b.parcels.ticket(A).pay()==k.pay,"no deposit");
        check(ask(b,other.stall,1).action()==BUSY&&ask(b,other.driver,1)==null,"wrong seller or station");
        check(ask(b,Waystation.id(k.city,k.destination),1)==null,"cannot hand over at source");
        check(RoadLoad.parcels(b,A)==k.grams&&SaddleFreight.handSlots(b,A)==1,"carry weight and space");
        var refused=ask(b,k.driver,10);
        act(b,k.stall,11,RETURN);
        check(!b.parcels.carrying(A)&&b.coins(A)==6&&RoadLoad.parcels(b,A)==0,"free return");
        check(!b.parcels.commit(b,A,k.stall,true,12,old),"old take after return");
        act(b,k.stall,20,TAKE);
        check(!b.parcels.commit(b,A,k.driver,true,21,refused),"cancelled delivery offer");
        b=reload(save(b));
        int out=Waystation.fare(k.city,k.destination),back=Waystation.fare(k.destination,k.city);
        check(out==3&&back==3,"local tariffs");
        b.credit(A,-out);
        b=reload(save(b));
        check(b.coins(A)==3&&b.parcels.ticket(A).pay()==k.pay&&RoadLoad.parcels(b,A)==k.grams,"ticket is not delivery");
        act(b,k.driver,DAY*4+1,DELIVER);
        b.credit(A,-back);
        b=reload(save(b));
        check(b.coins(A)==k.pay&&b.coins(A)>6&&RoadLoad.parcels(b,A)==0,"round trip balance");
        check(ask(b,k.driver,DAY*4+2)==null&&ask(b,k.stall,DAY*4+2).action()==DONE,"one daily handover");
        check(ask(b,k.stall,1).action()==DONE&&ask(b,k.stall,DAY*5).action()==TAKE,"rewind or new dawn");
        check(b.parcels.quote(b,B,k.stall,true,DAY*4+2).action()==TAKE,"independent purse");
        act(b,other.stall,DAY*4+3,TAKE);
        act(b,other.driver,DAY*4+4,DELIVER);
        check(reload(save(b)).coins(A)==k.pay+other.pay,"two different markets");
    }
    private static VoyageBook ticket(VoyageBook b,int from,int to,long left)throws IOException{
        int fare=Waystation.fare(from,to);
        check(fare>0&&b.coins(A)>=fare&&Waystation.Board.at(from,to).here()!=null,"missing or unaffordable seat");
        var held=b.parcels.ticket(A);
        b.credit(A,-fare);
        b=reload(save(b));
        check(b.coins(A)==left&&java.util.Objects.equals(held,b.parcels.ticket(A)),"seat changed cargo or charged twice");
        return b;
    }
    private static void relay()throws IOException{
        var b=new VoyageBook();
        act(b,SEED.stall,1,TAKE);
        b=ticket(b,115,123,3);
        // The second driver in Goldvale may sell a ticket, never sign for
        // the seeds. A detour leaves their original receipt outstanding.
        var seed=ask(b,SEED.driver,2);
        var detour=ticket(reload(save(b)),123,134,0);
        check(ask(detour,Waystation.id(134,123),3)==null&&RoadLoad.parcels(detour,A)==SEED.grams,
                "detour lost or handed in seeds");
        for(int[] pair:new int[][]{{123,134},{134,123},{134,135},{135,134}}){
            var id=Waystation.id(pair[0],pair[1]);
            check(ask(b,id,2)==null&&!b.parcels.commit(b,A,id,true,2,seed),"wrong relay driver");
        }
        act(b,SEED.driver,3,DELIVER);
        check(b.coins(A)==10,"Goldvale earnings");
        b=ticket(b,123,134,7);
        b=ticket(b,134,135,3);
        act(b,PAD.stall,DAY+4,TAKE);
        check(ask(b,Waystation.id(135,134),DAY+4)==null,"wrong gate at Copperbell");
        b=ticket(b,135,136,0);
        act(b,PAD.driver,DAY+5,DELIVER);
        check(reload(save(b)).coins(A)==8&&!b.parcels.carrying(A),"no grant needed between capitals");
    }
    private static void conflicts()throws IOException{
        var b=new VoyageBook();
        var vessel=new ShipRecord(6);
        check(b.offer(vessel)&&b.bookPassage(vessel,A,ShipRecord.Job.PASSAGE,7),"ship passage");
        check(ask(b,SEED.stall,0).action()==BUSY&&b.cancel(vessel,A),"already sailing");
        act(b,SEED.stall,1,TAKE);
        check(!b.bookPassage(vessel,A,ShipRecord.Job.PASSAGE,7),"overlapping passage");
        check(b.escorts.act(b,A,EscortLedger.Place.FARM,EscortLedger.Act.START,0,0,b.coins(A),1,b.grainPrice(1),true)
                ==EscortLedger.Answer.BUSY,"overlapping escort");
        check(b.rations.check(b,A,Rations.Kind.APPLE.seller,true,1)==Rations.Action.FULL,"second handover");
        check(b.trade(A,b.atMarket(0).revision,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,
                "remaining shoulder");
        check(b.trade(A,b.market().revision,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==Freight.Result.FULL,"overload");
        b=reload(save(b));
        check(RoadLoad.parcels(b,A)==SEED.grams+11000,"combined weight");
        b.credit(A,Long.MAX_VALUE-b.coins(A));
        check(ask(b,SEED.driver,5).action()==OVERFLOW&&b.parcels.carrying(A),"overflow holds goods");
        act(b,SEED.stall,6,RETURN);
        check(b.coins(A)==Long.MAX_VALUE,"return at purse limit");
        var rider=new VoyageBook();rider.credit(A,6);
        check(rider.mounts.buy(rider,A,H,12),"buy saddle horse");
        act(rider,PAD.stall,10,TAKE);
        var post=LandLedger.Stop.NORTH;
        var offer=rider.land.preview(A,H,post,1,0,rider.grainPrice(1));
        check(!LandLedger.transaction(rider,A,H,post,1,offer,0,LandLedger.Action.ACCEPT),"overlapping horse order");
        act(rider,PAD.stall,12,RETURN);
        check(LandLedger.transaction(rider,A,H,post,1,offer,0,LandLedger.Action.ACCEPT)&&
                ask(rider,PAD.stall,12).action()==BUSY,"horse order already on board");
    }
    private static void nested()throws IOException{
        var b=new VoyageBook();
        b.credit(A,BirchWorks.PRICE);
        var at=b.works.view(A,1,b.ironSupply(),b.grainPrice(1));
        check(b.works.act(b,A,1,at,b.coins(A),BirchWorks.Act.BUY)&&save(b).getInt("version")==15,"forge");
        b=reload(save(b));
        check(b.orders.act(b,A,10,b.orders.quote(b,A,10),GrainOrders.Act.SIGN)==GrainOrders.Result.OK&&
                save(b).getInt("version")==16,"grain order");
        b=reload(save(b));
        var f=new ReedFront();
        check(f.step(100,false,0)&&b.escorts.act(b,A,EscortLedger.Place.FARM,EscortLedger.Act.FOOD,0,
                b.escorts.view(A).revision,b.coins(A),100,b.grainPrice(100),true)==EscortLedger.Answer.OK,"buy food");
        check(b.pledge.send(b,f,A,f.batch(),1,b.escorts.live(A).revision)&&save(b).getInt("version")==17,"gate pledge");
        b=reload(save(b));
        act(b,PAD.stall,200,TAKE);
        var tag=save(b);
        check(tag.getInt("version")==18&&tag.getInt("beforeMarchParcels")==17,"version wrapper");
        tag.getList("marchParcels",Tag.TAG_COMPOUND).getCompound(0).putInt("pay",11);
        b=reload(tag);
        check(b.parcels.ticket(A).pay()==11&&b.pledge.side(f.batch())==1&&b.orders.view(A).done()==0&&
                A.equals(b.works.owner()),"original terms, other accounts preserved");
        long balance=b.coins(A);
        act(b,PAD.driver,300,DELIVER);
        b=reload(save(b));
        check(b.coins(A)==balance+11&&b.orders.view(A).done()==0,"historical tariff, no grain credit");
        for(int n=0;n<7;n++){
            var bad=tag.copy();
            var list=bad.getList("marchParcels",Tag.TAG_COMPOUND);
            var row=list.getCompound(0);
            switch(n){
                case 0->bad.putInt("version",17);
                case 1->bad.remove("beforeMarchParcels");
                case 2->row.putInt("pay",-1);
                case 3->row.putString("kind","other");
                case 4->list.add(row.copy());
                case 5->row.putUUID("player",B);
                case 6->row.putLong("revision",2);
            }
            var broken=VoyageBook.read(bad.copy());
            check(broken.locked()&&save(broken).equals(bad)&&!broken.parcels.carrying(A),"preserve damaged file "+n);
        }
    }
    private static void directions(Kind k){
        var trail=new ChartTrail();
        var at=PostDirections.Place.valueOf(k.name()).pos();
        var first=trail.delivery(k,at.getX(),at.getZ());
        check(first!=null&&first.next()==k.destination,"route from stand");
        check(trail.delivery(k,0,0)==null,"no cross-realm directions");
        var car=CoachMotion.route(k.city,k.destination);
        int previous=Integer.MAX_VALUE;
        for(int d=0;d<car.length()-10;d+=5){
            var p=car.at(k.city,d);
            var step=trail.delivery(k,(int)p.x(),(int)p.z());
            check(step!=null&&step.next()==k.destination&&step.metres()<previous,"walk toward coach "+d);
            check(Math.hypot(step.pointer().getX()-p.x(),step.pointer().getZ()-p.z())<27,"no shortcut");
            previous=step.metres();
        }
        var end=car.stop(k.destination);
        check(trail.delivery(k,(int)end.x(),(int)end.z())==null,"driver reached");
    }
    public static void main(String[] args)throws IOException{
        journey(SEED,PAD);journey(PAD,SEED);relay();conflicts();nested();directions(SEED);directions(PAD);
        System.out.println("MARCH_DELIVERY_OK checks="+checks+" reloads="+reloads+" fares=3+3 seed=7 pad=8");
    }
}
