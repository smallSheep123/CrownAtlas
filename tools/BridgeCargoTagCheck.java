package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger;
import cn.crownatlas.trade.TradeLedger.Account;
import cn.crownatlas.trade.TradeLedger.Quote;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import static cn.crownatlas.BridgeConsignment.*;
import static cn.crownatlas.BridgeConsignment.Decision.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;
import static cn.crownatlas.trade.TradeLedger.Side.BUY_AT_SOURCE;

/** Compressed local NBT, with real purchases, thefts and delivery proposals. */
public final class BridgeCargoTagCheck {
    private static final UUID WORLD=id(1),BATCH=id(2),OWNER=id(3);
    private static final long EVENT=(1L<<36)+107;
    private static final TradeLedger.Key KEY=new TradeLedger.Key("greenfield","pack","bridge","grain");
    private static final TradeLedger OPEN=new TradeLedger(KEY,9,EVENT-7,
            new Account(18,24,130),new Account(0,9,77),new Account(3,21,223));
    private static final Quote LOAD=new Quote(KEY,EVENT,9,BUY_AT_SOURCE,6,7);
    private static final EnumSet<Stage> visited=EnumSet.noneOf(Stage.class);
    private static int checks,reloads,rejected;

    private static UUID id(int i){return new UUID(24,i);}
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static BridgeConsignment start(boolean woods,int count){
        var crew=new ArrayList<Member>();
        for(int i=0;i<count;i++)crew.add(new Member(id(10+i),20+i));
        return load(new Plan(WORLD,BATCH,OWNER,woods,840,1200,woods?2044:1810,crew,LOAD,11),OPEN);
    }
    private static CompoundTag disk(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static BridgeConsignment reopen(BridgeConsignment trip)throws IOException{
        var tag=disk(BridgeCargoTag.write(trip));
        var copy=BridgeCargoTag.read(WORLD,tag);
        check(copy.snapshot().equals(trip.snapshot())&&BridgeCargoTag.write(copy).equals(tag),"round trip");
        check(copy.ticket()!=trip.ticket()&&copy.release(trip.ticket(),9999)==copy&&
                copy.takeOver(trip.ticket(),9999,null)==copy,"stale authority");
        var ledger=copy.ledger();
        long sold=copy.sold();
        check(ledger.key().equals(KEY)&&copy.snapshot().opening().equals(OPEN),"wrong ledger");
        check(ledger.source().equals(new Account(12,24,172)),"duplicate purchase");
        check(ledger.cart().equals(new Account(6-copy.stolen()-sold,9,35+sold*11)),"cart");
        check(ledger.destination().equals(new Account(3+sold,21,223-sold*11)),"destination");
        check(ledger.revision()==(sold>0?11:10)&&ledger.lastEvent()==(sold>0?EVENT+1:EVENT),"event replay");
        tag.getCompound("ledger").getCompound("cart").putLong("coins",-1);
        check(copy.snapshot().equals(trip.snapshot()),"mutable tag retained");
        visited.add(copy.stage());
        reloads++;
        return copy;
    }
    private static void journey(boolean woods)throws IOException{
        var loaded=reopen(start(woods,2));
        var scene=reopen(loaded.takeOver(loaded.ticket(),840,null));
        var stopped=reopen(scene.move(scene.ticket(),850,0));
        var moved=reopen(stopped.move(stopped.ticket(),852,2));
        var distant=reopen(moved.release(moved.ticket(),900));
        var gate=reopen(distant.takeOver(distant.ticket(),2098,null));
        check(gate.stage()==INTERCEPTED&&gate.progress()==1200&&gate.side()==Side.SCENE,"gate");
        var injuries=List.of(new Member(id(10),0),new Member(id(11),10.625f));
        var hit=reopen(gate.report(gate.ticket(),2100,new Outcome(injuries,2,HOLD)));
        var away=reopen(hit.release(hit.ticket(),2102));
        var pass=new Outcome(loaded.crew(),0,CONTINUE);
        var clear=reopen(away.advance(away.ticket(),2103,pass));
        var sold=reopen(clear.advance(clear.ticket(),9999,null));
        check(sold.stage()==DELIVERED&&sold.sold()==4&&sold.crew().equals(injuries),"lost wounds");
        check(sold.advance(sold.ticket(),10000,pass)==sold&&sold.takeOver(sold.ticket(),10000,pass)==sold,"second sale");
        var turn=reopen(hit.report(hit.ticket(),2103,new Outcome(injuries,2,RETREAT)));
        var back=reopen(turn.move(turn.ticket(),2104,1199));
        var far=reopen(back.release(back.ticket(),2105));
        var home=reopen(far.advance(far.ticket(),9999,null));
        check(home.stage()==RETREATED&&home.progress()==0&&home.sold()==0,"wrong return");
        var lost=reopen(hit.report(hit.ticket(),2105,new Outcome(injuries,6,CONTINUE)));
        check(lost.stage()==LOST&&lost.sold()==0,"lost all cargo");
        var dead=List.of(new Member(id(10),0),new Member(id(11),0));
        var noCrew=reopen(hit.report(hit.ticket(),2105,new Outcome(dead,2,CONTINUE)));
        check(noCrew.stage()==LOST&&noCrew.ledger().cart().units()==4,"empty roster was paid");
    }
    private static void reject(Runnable action){
        try{action.run();}catch(IllegalArgumentException expected){rejected++;return;}
        throw new AssertionError("malformed cargo accepted");
    }
    private static void bad(CompoundTag original,Consumer<CompoundTag> edit)throws IOException{
        var tag=original.copy();
        edit.accept(tag);
        var broken=disk(tag);
        reject(()->BridgeCargoTag.read(WORLD,broken));
    }
    // Every field matters, even a zero counter or an empty cart. Walk a
    // copy of the key set because the local fixture is restored each time.
    private static void required(CompoundTag root,CompoundTag tag)throws IOException{
        for(String name:List.copyOf(tag.getAllKeys())){
            var value=tag.get(name);
            tag.remove(name);
            var broken=disk(root);
            reject(()->BridgeCargoTag.read(WORLD,broken));
            tag.put(name,value);
            if(value instanceof CompoundTag fields)required(root,fields);
            if(value instanceof ListTag slots)for(int i=0;i<slots.size();i++)required(root,slots.getCompound(i));
        }
    }
    private static void corrupt()throws IOException{
        var t=BridgeCargoTag.write(start(false,2));
        required(t,t);
        reject(()->BridgeCargoTag.read(null,t));
        reject(()->BridgeCargoTag.read(id(9),t));
        reject(()->BridgeCargoTag.read(WORLD,null));
        reject(()->BridgeCargoTag.write(null));
        bad(t,v->v.putInt("v",2));
        bad(t,v->v.putLong("v",1));
        bad(t,v->v.putInt("progress",0));
        bad(t,v->v.putByte("woods",(byte)2));
        bad(t,v->v.putLong("extraWallet",42));
        bad(t,v->v.putIntArray("world",new int[]{1,2,3}));
        bad(t,v->v.putUUID("owner",new UUID(0,0)));
        bad(t,v->v.putString("side","SCENE"));
        bad(t,v->v.putString("stage","NOT_A_STAGE"));
        bad(t,v->v.putString("stage","DELIVERED"));
        bad(t,v->v.putLong("stolen",1));
        bad(t,v->v.putLong("time",839));
        bad(t,v->v.putLong("sellPrice",Long.MAX_VALUE));
        bad(t,v->v.getCompound("buy").putLong("revision",8));
        bad(t,v->v.getCompound("buy").putLong("unitPrice",Long.MAX_VALUE));
        bad(t,v->v.getCompound("buy").putString("cart","greenfield"));
        bad(t,v->v.getCompound("opening").getCompound("cart").putLong("coins",78));
        bad(t,v->v.getCompound("ledger").putLong("lastEvent",EVENT+1));
        bad(t,v->v.getCompound("ledger").getCompound("source").putLong("coins",173));
        bad(t,v->v.getCompound("ledger").getCompound("cart").putLong("units",7));
        bad(t,v->v.getCompound("ledger").getCompound("destination").putInt("coins",223));
        bad(t,v->v.getCompound("ledger").getCompound("destination").putLong("other",0));
        bad(t,v->v.getList("crew",Tag.TAG_COMPOUND).remove(1));
        bad(t,v->v.getList("crew",Tag.TAG_COMPOUND).getCompound(0).putUUID("id",id(88)));
        bad(t,v->v.getList("initialCrew",Tag.TAG_COMPOUND).getCompound(0).putUUID("id",id(11)));
        bad(t,v->v.getList("crew",Tag.TAG_COMPOUND).getCompound(0).putDouble("hp",20));
        for(float hp:new float[]{21,-1,Float.NaN,Float.POSITIVE_INFINITY})
            bad(t,v->v.getList("crew",Tag.TAG_COMPOUND).getCompound(0).putFloat("hp",hp));
        bad(BridgeCargoTag.write(start(false,16)),v->{
            for(String key:List.of("initialCrew","crew")){
                var slots=v.getList(key,Tag.TAG_COMPOUND);
                var extra=slots.getCompound(0).copy();
                extra.putUUID("id",id(150));
                slots.add(extra);
            }
        });
        reject(()->BridgeCargoTag.write(start(true,17)));
    }
    public static void main(String[] args)throws IOException{
        journey(false);
        journey(true);
        reopen(start(false,1));
        reopen(start(true,16));
        corrupt();
        check(visited.equals(EnumSet.allOf(Stage.class)),"missed a phase");
        System.out.println("BRIDGE_CARGO_TAG_OK checks="+checks+" reloads="+reloads+" rejected="+rejected+" stages="+visited.size());
    }
}
