package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.LandLedger.*;
import static cn.crownatlas.LandLedger.Action.*;
import static cn.crownatlas.LandLedger.Stop.*;

/** Exercises the real purse, deed, escort, port manifest and compressed world ledger. */
public final class LandLedgerCheck {
    private static final UUID R=new UUID(46,1), H=new UUID(46,2), OTHER=new UUID(46,3);
    private static final long DAY=24_000;
    private static int checks,reloads,invalid;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static VoyageBook start(){
        var b=new VoyageBook();
        b.credit(R,SaddleBook.PRICE-b.coins(R));
        check(b.mounts.buy(b,R,H,b.coins(R))&&b.coins(R)==0,"last silver spent on a horse");
        return b;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag compressed(CompoundTag t)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var before=save(b);
        var after=VoyageBook.read(compressed(before));
        check(!after.locked()&&!after.isDirty()&&save(after).equals(before),"compressed round trip");
        reloads++;
        return after;
    }
    private static View view(VoyageBook b,Stop stop,long clock){
        return b.land.preview(R,H,stop,clock,b.market().pack(H).size(),b.grainPrice(clock));
    }
    private static void act(VoyageBook b,Stop stop,long clock,Action action,int delta){
        long cash=b.coins(R);
        var offer=view(b,stop,clock);
        b.setDirty(false);
        check(transaction(b,R,H,stop,clock,offer,cash,action)&&b.isDirty()&&
                b.coins(R)==cash+delta&&view(b,stop,clock).revision()==offer.revision()+1,"commit "+action);
        b.setDirty(false);
        check(!transaction(b,R,H,stop,clock,offer,b.coins(R),action)&&!b.isDirty(),"replay "+action);
    }
    private static void reject(VoyageBook b,Stop stop,long clock,Action action){
        var before=save(b);
        b.setDirty(false);
        check(!transaction(b,R,H,stop,clock,view(b,stop,clock),b.coins(R),action)&&
                !b.isDirty()&&before.equals(save(b)),"reject "+action+" at "+stop);
    }
    private static void roundTrip()throws IOException{
        var b=start();
        check(save(b).getInt("version")==11&&view(b,NORTH,0).revision()==0,"legacy saddle");
        check(b.bridge.journey.schedule(540,1500,3,false)&&save(b).getInt("version")==12,"active bridge");
        b=reload(b);
        reject(b,BRIDGE,0,BUY_IRON);
        reject(b,BRIDGE,0,DELIVER);
        reject(b,NORTH,0,SELL_IRON);
        act(b,NORTH,0,ACCEPT,0);
        check(save(b).getInt("version")==13&&save(b).getInt("beforeLandCargo")==12,"nested ledger");
        b=reload(b);
        check(view(b,NORTH,0).feed()==1&&b.land.count(H)==1&&H.equals(b.mounts.owned(R)),"same horse");
        reject(b,NORTH,0,ACCEPT);
        reject(b,NORTH,0,DELIVER);
        reject(b,BRIDGE,0,RETURN);
        act(b,BRIDGE,0,DELIVER,4);
        reject(b,BRIDGE,0,DELIVER);
        act(b,BRIDGE,0,BUY_IRON,-3);
        b=reload(b);
        check(view(b,ROAD,0).iron()==1&&b.coins(R)==1,"one bar on return");
        act(b,NORTH,0,SELL_IRON,6);
        check(b.coins(R)==7&&b.land.count(H)==0&&b.tomorrowGrain(0)==2,"first circuit");
        act(b,NORTH,0,ACCEPT,0);
        act(b,BRIDGE,0,DELIVER,4);
        act(b,BRIDGE,0,BUY_IRON,-3);
        act(b,BRIDGE,0,BUY_IRON,-3);
        reject(b,BRIDGE,0,BUY_IRON);
        reject(b,NORTH,0,ACCEPT);
        act(b,NORTH,0,SELL_IRON,5);
        act(b,NORTH,0,SELL_IRON,4);
        b=reload(b);
        check(b.coins(R)==14&&b.land.supplied()==3&&b.land.delivered()==2,"total receipts");
        check(b.grainPrice(0)==2&&b.tomorrowGrain(0)==1&&b.grainPrice(DAY)==1&&
                b.tomorrowGrain(DAY)==2&&b.grainPrice(2*DAY)==2,"relief for one day");
        check(view(b,NORTH,DAY).sell()==5&&view(b,NORTH,DAY*2).sell()==6&&
                view(b,NORTH,0).sell()==4&&!b.isDirty(),"read-only demand projection");
        act(b,NORTH,DAY,ACCEPT,0);
        b=reload(b);
        check(b.grainPrice(DAY)==1&&view(b,NORTH,0).sell()==5,"cannot rewind a settled day");
        act(b,NORTH,DAY,RETURN,0);
        reject(b,BRIDGE,DAY,DELIVER);
        check(b.land.delivered()==2&&b.tomorrowGrain(DAY)==2,"no supply on cancellation");
    }
    private static EscortLedger.Answer escort(VoyageBook b,EscortLedger.Act action){
        return b.escorts.act(b,R,EscortLedger.Place.FARM,action,0,b.escorts.view(R).revision,
                b.coins(R),0,b.grainPrice(0),true);
    }
    private static void guards(){
        var b=start();
        var offer=view(b,NORTH,0);
        check(!transaction(b,R,H,BRIDGE,0,offer,0,ACCEPT)&&!transaction(b,R,H,NORTH,DAY,offer,0,ACCEPT)&&
                !transaction(b,OTHER,H,NORTH,0,offer,0,ACCEPT)&&!transaction(b,R,OTHER,NORTH,0,offer,0,ACCEPT)&&
                !transaction(b,R,H,NORTH,0,offer,1,ACCEPT),"stale station, price or deed");
        reject(b,ROAD,0,ACCEPT);
        act(b,NORTH,0,ACCEPT,0);
        check(escort(b,EscortLedger.Act.START)==EscortLedger.Answer.BUSY&&!b.escorts.active(R),"already carrying grain");
        act(b,NORTH,0,RETURN,0);
        check(escort(b,EscortLedger.Act.START)==EscortLedger.Answer.OK&&b.escorts.active(R),"escort available after return");
        reject(b,NORTH,0,ACCEPT);
        check(escort(b,EscortLedger.Act.ABORT)==EscortLedger.Answer.OK,"end escort");
        act(b,NORTH,0,ACCEPT,0);
        var old=view(b,BRIDGE,0);
        b.escorts.today=1;
        check(b.grainPrice(0)==3&&!transaction(b,R,H,BRIDGE,0,old,0,DELIVER),"grain price changed");
        act(b,BRIDGE,0,DELIVER,5);
        act(b,NORTH,0,ACCEPT,0);
        b.credit(R,Long.MAX_VALUE-b.coins(R));
        reject(b,BRIDGE,0,DELIVER);
    }
    private static long salt(VoyageBook b){
        var g=Freight.Good.SALT;
        check(b.trade(R,b.market().revision,g.home,g,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,"buy salt");
        return b.market().pack(R).get(0).serial();
    }
    private static void mixed()throws IOException{
        var b=start();
        b.credit(R,40);
        b.atMarket(0);
        act(b,NORTH,0,ACCEPT,0);
        long first=salt(b);
        var stale=view(b,BRIDGE,0);
        check(b.moveMountCargo(R,H,b.market().revision,first,true)==SaddleFreight.Result.MOVED,"feed + salt");
        check(!transaction(b,R,H,BRIDGE,0,stale,b.coins(R),DELIVER),"manifest changed");
        long second=salt(b);
        check(b.moveMountCargo(R,H,b.market().revision,second,true)==SaddleFreight.Result.FULL,"land first");
        b=reload(b);
        reject(b,BRIDGE,0,BUY_IRON);
        act(b,NORTH,0,RETURN,0);
        check(b.moveMountCargo(R,H,b.market().revision,second,true)==SaddleFreight.Result.MOVED,"two salt");
        reject(b,NORTH,0,ACCEPT);
        reject(b,BRIDGE,0,BUY_IRON);
        check(b.moveMountCargo(R,H,b.market().revision,first,false)==SaddleFreight.Result.MOVED,"first back");
        act(b,BRIDGE,0,BUY_IRON,-3);
        b=reload(b);
        long coins=b.coins(R);
        check(!b.mounts.lost(b,OTHER,H)&&b.mounts.lost(b,R,H)&&!b.mounts.lost(b,R,H),"confirmed loss once");
        b=reload(b);
        check(b.land.count(H)==0&&b.market().pack(H).isEmpty()&&b.market().pack(R).get(0).serial()==first&&
                b.coins(R)==coins&&b.land.supplied()==0,"no payout or loss of hand cargo");
        check(b.mounts.buy(b,R,OTHER,coins)&&b.land.count(OTHER)==0,"replacement empty");
    }
    private static CompoundTag load(CompoundTag t){return t.getList("loads",Tag.TAG_COMPOUND).getCompound(0);}
    private static void bad(VoyageBook b,Consumer<CompoundTag> edit)throws IOException{
        var t=save(b);
        edit.accept(t.getCompound("landCargo"));
        var after=compressed(t);
        var ledger=new LandLedger();
        try{
            ledger.unwrap(after,after.getInt("version"));
            ledger.verify(b);
            throw new AssertionError("accepted invalid land cargo");
        }catch(IllegalArgumentException expected){invalid++;}
    }
    private static void corrupt()throws IOException{
        var b=start();
        act(b,NORTH,0,ACCEPT,0);
        bad(b,t->t.putInt("revision",1));
        bad(b,t->t.putLong("day",-1));
        bad(b,t->t.putLong("supplied",Long.MAX_VALUE));
        bad(b,t->t.putInt("pressure",1));
        bad(b,t->t.putInt("pending",1));
        bad(b,t->t.putBoolean("relief",true));
        bad(b,t->t.putLong("silver",500));
        bad(b,t->load(t).putInt("feed",2));
        bad(b,t->load(t).putInt("iron",2));
        bad(b,t->load(t).putUUID("horse",OTHER));
        bad(b,t->load(t).putUUID("owner",OTHER));
        bad(b,t->t.getList("loads",Tag.TAG_COMPOUND).add(load(t).copy()));
    }
    public static void main(String[] args)throws IOException{
        roundTrip();guards();mixed();corrupt();
        System.out.printf("LAND_LEDGER_OK checks=%d compressed=%d rejected=%d first=7 next=14%n",checks,reloads,invalid);
    }
}
