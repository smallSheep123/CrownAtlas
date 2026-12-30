package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import static cn.crownatlas.SaddleFreight.Result.*;

/** Exercises the same market, carrier, deed, food slots and compressed account
 * as a live journey. The player never receives an extra item or a virtual sale. */
public final class SaddleFreightCheck {
    static final UUID P=new UUID(45,1),H=new UUID(45,2),Q=new UUID(45,3),X=new UUID(45,4);
    private static int checks,reads,rejected;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    static CompoundTag cargo(CompoundTag t){return t.getCompound(FreightSave.KEY);}
    static VoyageBook read(CompoundTag t)throws IOException{
        var buffer=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,buffer);
        var nbt=NbtIo.readCompressed(new ByteArrayInputStream(buffer.toByteArray()));
        check(t.equals(nbt),"compressed");
        reads++;
        return VoyageBook.read(nbt);
    }
    static VoyageBook reload(VoyageBook b,int version)throws IOException{
        var t=save(b);
        check(cargo(t).getInt("version")==version,"version "+version);
        var again=read(t);
        check(!again.locked()&&!again.isDirty(),"usable save");
        return again;
    }
    static VoyageBook stable(){
        var b=new VoyageBook();b.credit(P,80);b.credit(Q,80);
        check(!b.mounts.buy(b,P,Q,b.coins(P))&&b.mounts.buy(b,P,H,b.coins(P)),"one deed per animal");
        b.atMarket(0);
        return b;
    }
    static Freight.Bale buy(VoyageBook b,Freight.Good g){
        long cash=b.coins(P);
        check(b.trade(P,b.market().revision,g.home,g,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT&&
                b.coins(P)==cash-g.cost,"buy "+g);
        var hand=b.market().pack(P);
        return hand.get(hand.size()-1);
    }
    static void move(VoyageBook b,Freight.Bale lot,boolean load){
        var old=b.market();
        UUID from=load?P:H,to=load?H:P;
        var before=old.pack(from).stream().filter(lot::equals).findFirst().orElseThrow();
        long cash=b.coins(P);
        b.setDirty(false);
        check(b.moveMountCargo(P,H,old.revision,lot.serial(),load)==MOVED&&b.isDirty(),"commit");
        var f=b.market();
        check(f.revision==old.revision+1&&!f.pack(from).contains(lot)&&f.pack(to).stream().anyMatch(v->v==before)&&
                !f.custody.containsValue(lot)&&b.coins(P)==cash&&f.mounted.contains(H)==!f.pack(H).isEmpty(),"same real lot");
        b.setDirty(false);
        check(b.moveMountCargo(P,H,old.revision,lot.serial(),!load)==STALE&&
                b.moveMountCargo(P,H,f.revision,lot.serial(),load)==STALE&&
                b.moveMountCargo(Q,H,f.revision,lot.serial(),!load)==AWAY&&
                b.moveMountCargo(P,X,f.revision,lot.serial(),!load)==AWAY&&
                b.moveMountCargo(P,H,f.revision,0,!load)==STALE&&!b.isDirty()&&b.market()==f,"refuse replay");
    }
    static void voyage(Freight.Good g)throws IOException{
        var b=stable();long initial=b.coins(P);
        var lot=buy(b,g);int grams=RoadLoad.parcels(b,P);
        check(grams>0&&b.onFoot(P)==lot.stamp(),"foot load "+g);
        move(b,lot,true);
        check(RoadLoad.parcels(b,P)==0&&b.onFoot(P)==0&&b.market().pack(P).isEmpty(),"unburden");
        b=reload(b,4);
        var f=b.market();
        check(f.pack(H).equals(List.of(lot))&&H.equals(b.mounts.owned(P))&&f.pack(P).isEmpty(),"stored "+g);
        check(b.trade(P,f.revision,g.buyer,g,lot.serial(),lot.cord())==Freight.Result.STALE&&
                b.trade(H,f.revision,g.buyer,g,lot.serial(),lot.cord())==Freight.Result.AWAY&&
                !b.consign(P,g.home,CarrierDesk.Action.SIGN,lot.serial(),0,0)&&
                !b.consign(H,g.home,CarrierDesk.Action.SIGN,lot.serial(),0,0)&&
                !b.mounts.lost(b,Q,H)&&!b.mounts.lost(b,P,X)&&!b.isDirty(),"no sale or loss at a distance");
        b.atMarket(Freight.TURN);
        check(b.moveMountCargo(P,H,f.revision,lot.serial(),false)==STALE&&
                b.market().pack(H).equals(List.of(lot)),"market change");
        move(b,lot,false);
        b=reload(b,1);
        check(RoadLoad.parcels(b,P)==grams&&b.onFoot(P)==lot.stamp()&&b.market().pack(H).isEmpty(),"returned weight");
        b.atMarket(Freight.TURN);
        check(b.trade(P,b.market().revision,g.buyer,g,lot.serial(),lot.cord())==Freight.Result.SOLD&&
                b.coins(P)==initial+3&&b.market().packs.isEmpty()&&b.market().counter(g,g.buyer).units()==1,"one sale "+g);
        b=reload(b,2);
        check(b.trade(P,b.market().revision,g.buyer,g,lot.serial(),lot.cord())==Freight.Result.STALE&&
                b.coins(P)==initial+3&&b.market().packs.isEmpty()&&!b.isDirty(),"no replay after sale");
    }
    static void loss()throws IOException{
        var b=stable();var g=Freight.Good.SALT;
        var one=buy(b,g);var two=buy(b,g);
        move(b,two,true);move(b,one,true);
        var third=buy(b,g);
        var f=b.market();
        check(f.pack(H).equals(List.of(two,one))&&f.pack(P).equals(List.of(third))&&
                b.moveMountCargo(P,H,f.revision,third.serial(),true)==FULL,"exact serial, two slots");
        check(b.rations.commit(b,P,Rations.Kind.APPLE.seller,true,10,Rations.Action.BUY,0,0,b.coins(P))
                ==Rations.Action.BUY,"food");
        b=reload(b,4);
        check(SaddleFreight.handSlots(b,P)==1&&b.moveMountCargo(P,H,f.revision,two.serial(),false)==FULL&&
                !b.isDirty(),"apple in second slot");
        long cash=b.coins(P);
        var source=f.counter(g,g.home);
        check(b.mounts.lost(b,P,H)&&!b.mounts.lost(b,P,H)&&b.market().revision==f.revision+1,"exactly one death");
        b=reload(b,1);
        var after=b.market().counter(g,g.home);
        check(b.coins(P)==cash&&b.mounts.owned(P)==null&&b.market().mounted.isEmpty()&&
                b.market().pack(H).isEmpty()&&b.market().pack(P).equals(List.of(third))&&
                after.units()==source.units()+2&&after.coins()==source.coins()-2*g.cost&&
                b.market().counter(g,g.buyer).units()==0&&b.market().orders.isEmpty(),"loss, not a sale");
        check(b.mounts.buy(b,P,X,cash)&&!b.mounts.lost(b,P,H)&&b.market().pack(X).isEmpty(),"replacement is empty");
    }
    // Choose between identical goods by serial, even when an apple takes
    // one hand slot. The port sale must free a place without a second ledger.
    static void sellThenUnload(Freight.Good g,int slots,int sale,int unload)throws IOException{
        var b=stable();
        if(slots==1)check(b.rations.commit(b,P,Rations.Kind.APPLE.seller,true,10,Rations.Action.BUY,0,0,b.coins(P))
                ==Rations.Action.BUY,"apple reserves a hand");
        for(int i=0;i<2;i++)move(b,buy(b,g),true);
        for(int i=0;i<slots;i++)buy(b,g);
        b=reload(b,4);
        var full=b.market();
        var sold=full.pack(P).get(sale);
        var take=full.pack(H).get(unload);
        var left=full.pack(H).get(1-unload);
        long cash=b.coins(P);
        check(b.moveMountCargo(P,H,full.revision,take.serial(),false)==FULL&&
                b.trade(P,full.revision,g.buyer,g,take.serial(),take.cord())==Freight.Result.STALE&&
                b.market()==full&&b.coins(P)==cash&&!b.isDirty(),"full hand, no remote sale");
        check(b.trade(P,full.revision,g.buyer,g,sold.serial(),sold.cord())==Freight.Result.SOLD&&
                b.market().pack(P).size()==slots-1&&b.coins(P)>cash,"one sale frees one place");
        long paid=b.coins(P);
        b=reload(b,4);
        check(b.moveMountCargo(P,H,full.revision,take.serial(),false)==STALE&&
                b.trade(P,full.revision,g.buyer,g,sold.serial(),sold.cord())==Freight.Result.STALE&&
                b.trade(P,b.market().revision,g.buyer,g,sold.serial(),sold.cord())==Freight.Result.STALE&&
                !b.isDirty(),"spent receipt after reload");
        move(b,take,false);
        b=reload(b,4);
        var hand=b.market().pack(P);
        check(b.coins(P)==paid&&hand.size()==slots&&hand.contains(take)&&!hand.contains(sold)&&
                b.market().pack(H).equals(List.of(left)),"unload the requested parcel only");
        check(!b.mounts.lost(b,Q,H)&&!b.mounts.lost(b,P,X)&&!b.isDirty()&&
                b.mounts.lost(b,P,H)&&!b.mounts.lost(b,P,H),"one confirmed death");
        b=reload(b,2);
        check(b.coins(P)==paid&&b.market().pack(P).equals(hand)&&b.market().pack(H).isEmpty()&&
                b.mounts.buy(b,P,X,paid)&&b.moveMountCargo(P,X,b.market().revision,take.serial(),true)==MOVED,
                "hand survives, new horse takes the same receipt");
        b=reload(b,4);
        check(!b.mounts.lost(b,P,H)&&!b.isDirty()&&X.equals(b.mounts.owned(P))&&
                b.market().pack(X).equals(List.of(take)),"old death cannot lose replacement cargo");
    }
    static void sea()throws IOException{
        var b=stable();var g=Freight.Good.SALT;
        var land=buy(b,g);var sea=buy(b,g);
        move(b,land,true);
        check(b.consign(P,g.home,CarrierDesk.Action.SIGN,sea.serial(),0,0),"carrier sign");
        b=reload(b,4);
        check(b.market().pack(H).equals(List.of(land))&&sea.equals(b.market().custody.get(P))&&
                b.market().pack(P).isEmpty()&&b.moveMountCargo(P,H,b.market().revision,sea.serial(),true)==STALE,
                "one horse and one carrier");
        move(b,land,false);
        b=reload(b,3);
        move(b,land,true);
        var ship=new ShipRecord(g.home);
        check(b.offer(ship)&&!b.bookPassage(ship,H,ShipRecord.Job.PASSAGE,g.buyer)&&
                b.bookPassage(ship,P,ShipRecord.Job.PASSAGE,g.buyer)&&b.hold(ship)==0,"horse stays ashore");
        b=reload(b,4);
        check(b.moveMountCargo(P,H,b.market().revision,land.serial(),false)==LOCKED&&
                b.mounts.lost(b,P,H)&&sea.equals(b.market().custody.get(P)),"no ship hand-off");
        reload(b,3);
    }
    static void limit()throws IOException{
        var b=stable();var lot=buy(b,Freight.Good.CANVAS);
        var t=save(b);
        cargo(t).putLong("revision",Freight.LIMIT-1);
        b=read(t);
        check(!b.locked()&&b.moveMountCargo(P,H,Freight.LIMIT-1,lot.serial(),true)==LOCKED&&
                !b.isDirty(),"needs one future unload");
        cargo(t).putLong("revision",Freight.LIMIT-2);
        b=read(t);move(b,lot,true);
        var loaded=save(b);
        b=reload(b,4);
        check(b.atMarket(Freight.TURN).revision==Freight.LIMIT-1&&
                b.trade(P,Freight.LIMIT-1,lot.good().home,lot.good(),0,lot.cord())==Freight.Result.STALE,
                "other work cannot spend the last unload");
        move(b,lot,false);reload(b,1);
        b=read(loaded);
        check(b.mounts.lost(b,P,H)&&b.market().revision==Freight.LIMIT,"death at boundary");
        reload(b,1);
    }
    static void separate()throws IOException{
        var b=stable();
        check(b.mounts.buy(b,Q,X,b.coins(Q)),"second owner");
        var g=Freight.Good.AMBER;var first=buy(b,g);
        move(b,first,true);
        check(b.trade(Q,b.market().revision,g.home,g,0,first.cord())==Freight.Result.BOUGHT,"other buyer");
        var second=b.market().pack(Q).get(0);
        check(b.moveMountCargo(Q,X,b.market().revision,second.serial(),true)==MOVED,"second owner loads");
        b=reload(b,4);
        check(b.moveMountCargo(P,X,b.market().revision,second.serial(),false)==AWAY&&
                b.moveMountCargo(P,H,b.market().revision,second.serial(),false)==STALE&&
                b.moveMountCargo(Q,X,b.market().revision,first.serial(),false)==STALE&&!b.isDirty(),"no cross-owner moves");
        check(b.mounts.lost(b,P,H)&&b.market().pack(X).equals(List.of(second)),"other horse unaffected");
        b=reload(b,4);
        check(b.moveMountCargo(Q,X,b.market().revision,second.serial(),false)==MOVED&&
                b.market().pack(Q).equals(List.of(second)),"other cargo still available");
        reload(b,1);
    }
    static CompoundTag row(CompoundTag t){return cargo(t).getList("carriers",Tag.TAG_COMPOUND).getCompound(0);}
    static void bad(CompoundTag src,Consumer<CompoundTag> change)throws IOException{
        var damaged=src.copy();change.accept(damaged);
        var b=read(damaged);
        check(b.locked()&&b.moveMountCargo(P,H,2,1,false)==LOCKED&&!b.mounts.lost(b,P,H)&&
                !b.isDirty()&&damaged.equals(save(b)),"preserve unknown record");
        rejected++;
    }
    static void broken()throws IOException{
        var b=stable();var lot=buy(b,Freight.Good.WICK);
        var empty=save(b);move(b,lot,true);
        var t=save(b);
        var logger=(Logger)LogManager.getLogger(VoyageBook.class);
        var expected=new AbstractFilter(){
            @Override public Result filter(LogEvent event){
                return VoyageBook.class.getName().equals(event.getLoggerName())&&
                        event.getThrown() instanceof IllegalArgumentException&&
                        event.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")?
                        Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(expected);
        try{
            bad(empty,a->cargo(a).putInt("version",4));
            bad(t,a->cargo(a).putInt("version",1));
            bad(t,a->cargo(a).putInt("version",5));
            bad(t,a->row(a).putUUID("player",P));
            bad(t,a->row(a).putUUID("horse",X));
            bad(t,a->row(a).putUUID("horse",Q));
            bad(t,a->row(a).putIntArray("horse",new int[]{1,2}));
            bad(t,a->cargo(a).putLong("revision",Freight.LIMIT));
            bad(t,a->cargo(a).putLong("revision",lot.serial()));
            bad(t,a->row(a).getList("lots",Tag.TAG_COMPOUND).add(FreightSave.lot(lot)));
            bad(t,a->{
                for(var tag:a.getList("purses",Tag.TAG_COMPOUND)){
                    var r=(CompoundTag)tag;
                    if(r.hasUUID("saddleHorse"))r.putUUID("saddleHorse",Q);
                }
                row(a).putUUID("horse",Q);
            });
        }finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(expected);}
    }
    public static void main(String...args)throws IOException{
        check(SaddleFreight.near(25)&&!SaddleFreight.near(25.0001)&&!SaddleFreight.near(-1)&&
                !SaddleFreight.near(Double.NaN)&&!SaddleFreight.near(Double.POSITIVE_INFINITY),"physical distance");
        int sales=0;
        for(var good:Freight.GOODS){
            voyage(good);
            for(int slots=1;slots<=2;slots++)for(int sale=0;sale<slots;sale++)for(int unload=0;unload<2;unload++){
                sellThenUnload(good,slots,sale,unload);sales++;
            }
        }
        loss();sea();limit();separate();broken();
        System.out.println("SADDLE_FREIGHT_OK checks="+checks+" compressed="+reads+" rejected="+rejected+" sales="+sales);
    }
}
