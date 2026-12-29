package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

import static cn.crownatlas.Freight.*;
import static cn.crownatlas.Freight.Good.*;
import static cn.crownatlas.Freight.Cord.*;
import static cn.crownatlas.Freight.Result.*;
import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** The private pack, ship and silver all go through the same binary world
 * ledger. Only physical loading and work are fixtures, as in SeaLedgerCheck. */
public final class FreightLedgerCheck {
    private static final UUID A=new UUID(15,1),B=new UUID(15,2);
    private static int tests,snapshots,locked,forfeits;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        tests++;
    }
    private static CompoundTag binary(CompoundTag t)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,bytes);
        var copy=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        check(copy.equals(t),"NBT round trip");
        snapshots++;
        return copy;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var copy=VoyageBook.read(binary(save(b)));
        check(!copy.locked()&&copy.coins(A)==b.coins(A)&&copy.coins(B)==b.coins(B),"lost silver");
        var a=b.market();var c=copy.market();
        check(c.revision==a.revision&&c.period==a.period&&c.packs.equals(a.packs),"changed private pack");
        for(var g:GOODS)for(int p=FIRST;p<FIRST+PORTS;p++)
            check(c.counter(g,p).equals(a.counter(g,p)),"changed port "+p+" "+g);
        return copy;
    }
    private static ShipRecord offer(VoyageBook b,int port){
        var v=new ShipRecord(port);check(b.offer(v),"offer at "+port);return v;
    }
    private static Bale buy(VoyageBook b,UUID id,Good g,Cord cord){
        var before=b.market();long cash=b.coins(id);
        check(b.trade(id,before.revision,g.home,g,0,cord)==BOUGHT,"buy "+g);
        var lots=b.market().pack(id);var bale=lots.get(lots.size()-1);
        check(bale.good()==g&&bale.cord()==cord&&bale.serial()==before.revision+1&&
                b.coins(id)==cash-g.cost&&b.onFoot(id)==stamp(lots),"wrong pack or purchase price");
        return bale;
    }
    private static void refuse(VoyageBook b,UUID who,long revision,int at,Good g,long serial,Result outcome){
        var before=save(b);
        check(b.trade(who,revision,at,g,serial,RED)==outcome&&save(b).equals(before),"changed ledger on "+outcome);
    }
    private static void packed(VoyageBook b,UUID who,List<Bale> lots,long cash){
        var v=b.contract(who);int mark=stamp(lots);
        check(b.coins(who)==cash&&b.market().pack(who).equals(lots),"private goods or balance changed");
        check(v==null?b.onFoot(who)==mark:b.onFoot(who)==0&&b.hold(v)==mark,"misplaced parcel");
        int receipt=b.market().receipt(who,v!=null);
        check(worn(receipt)==b.onFoot(who),"leaked aboard cargo");
        for(int i=0;i<lots.size();i++)check(note(receipt,i)==lots.get(i).rumour(),"lost purchase note");
    }
    // Branch off the actual unpaid snapshot. Losing the passage returns
    // ownership of private goods once, never an earned wage or used ticket.
    private static void abandon(VoyageBook src,Bale bale,long cash)throws IOException{
        var b=reload(src);var v=b.contract(A);
        check(!b.forfeit(src.contract(A),A)&&!b.forfeit(v,B)&&b.forfeit(v,A),"forfeit owner");
        check(!b.forfeit(v,A)&&!b.cancel(v,A)&&!b.settle(v,A)&&b.contract(A)==null&&b.hold(v)==0,"double claim");
        b=reload(b);
        packed(b,A,List.of(bale),cash);
        check(b.trade(A,b.market().revision,7,SALT,bale.serial(),RED)==SOLD&&b.coins(A)==cash+5,"lost cargo");
        refuse(b,A,b.market().revision,7,SALT,bale.serial(),STALE);
        forfeits++;
    }
    private static void travel(ShipRecord v,boolean arrive){
        v.course=v.course.order(false,2,0,false);
        while(arrive?!v.course.arrived():v.course.progress()<165){
            v.course=v.course.tick();
            if(++v.sailingTicks>60000)throw new AssertionError("route stalled");
        }
        if(arrive)v.stage=ARRIVAL;
    }
    private static void voyage(ShipRecord.Job job,int pay)throws IOException{
        var b=reload(new VoyageBook());
        check(b.coins(A)==6&&save(b).getInt("version")==1&&!save(b).contains(FreightSave.KEY),"new world");
        var salt=buy(b,A,SALT,BLUE);
        check(b.coins(A)==4&&salt.rumour()==5&&save(b).getInt("version")==2,"first trade");
        var v=offer(b,6);
        check(b.bookPassage(v,A,job,7),"sign "+job);
        long cash=job==PASSAGE?1:4;
        b=reload(b);v=b.contract(A);
        packed(b,A,List.of(salt),cash);
        check(!b.cancel(v,B)&&!b.forfeit(v,A)&&b.cancel(v,A)&&!b.cancel(v,A)&&b.hold(v)==0,"refund once");
        b=reload(b);
        packed(b,A,List.of(salt),4);
        v=offer(b,6);
        check(b.bookPassage(v,A,job,7)&&v.load==0,"rebook with private salt");
        packed(b,A,List.of(salt),cash);
        refuse(b,A,b.market().revision,6,SALT,salt.serial(),AWAY);
        if(job==HAND||job==CAPTAIN)v.load=1;
        v.stage=SAILING;
        travel(v,false);
        abandon(b,salt,cash);
        b=reload(b);v=b.contract(A);
        check(v.stage==SAILING&&v.course.anchor()&&v.job==job&&!b.cancel(v,A),"resume voyage");
        packed(b,A,List.of(salt),cash);
        travel(v,true);
        abandon(b,salt,cash);
        refuse(b,A,b.market().revision,7,SALT,salt.serial(),AWAY);
        if(job==HAND||job==CAPTAIN){
            check(v.load==1&&!b.settle(v,A),"must unload public cargo");
            v.load--;v.delivered++;
        }
        b=reload(b);v=b.contract(A);
        check(v.port()==7&&v.wage()==pay&&!b.settle(v,B)&&b.settle(v,A)&&!b.settle(v,A)&&b.hold(v)==0,"pay "+job);
        b=reload(b);
        packed(b,A,List.of(salt),cash+pay);
        var market=b.market();
        check(market.counter(SALT,7).units()==0&&market.price(SALT,7)==5,"public cargo affected salt");
        check(b.trade(A,market.revision,7,SALT,salt.serial(),RED)==SOLD,"sale");
        b=reload(b);
        packed(b,A,List.of(),cash+pay+5);
        check((job!=PASSAGE||b.coins(A)==6)&&b.market().counter(SALT,7).units()==1&&
                b.market().price(SALT,7)==4&&save(b).getInt("version")==2,"sale, repricing and persistence");
        refuse(b,A,b.market().revision,7,SALT,salt.serial(),STALE);
    }
    private static void wire(VoyageBook b,List<Bale> lots){
        var rows=FreightWire.lines(b.market(),A,7);
        check(rows.size()==4&&rows.get(0).buying()&&rows.get(1).buying(),"four-row offer");
        for(int i=0;i<2;i++){
            var line=rows.get(i+2);var lot=lots.get(i);
            check(line.serial()==lot.serial()&&line.cord()==lot.cord()&&line.good()==SALT&&line.unit()==5,"wrong row");
        }
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            var offer=new FreightWire.View(8,B,13,294,7,b.coins(A),OPEN,rows);
            offer.write(buf);
            check(offer.equals(FreightWire.View.read(buf))&&!buf.isReadable(),"wire view");
            new FreightWire.View(8,B,13,294,7,3,OPEN,Collections.nCopies(5,rows.get(0))).write(buf);
            try{FreightWire.View.read(buf);throw new AssertionError("accepted a fifth row");}
            catch(IllegalArgumentException expected){/* the client only supports four lines */}
        }finally{buf.release();}
    }
    private static ListTag list(CompoundTag t,String key){return t.getList(key,Tag.TAG_COMPOUND);}
    private static void broken(CompoundTag src,Consumer<CompoundTag> edit)throws IOException{
        var bad=src.copy();edit.accept(bad);var before=binary(bad);
        var b=VoyageBook.read(bad);
        bad.remove(FreightSave.KEY);
        check(b.locked()&&b.contract(A)==null&&!b.offer(new ShipRecord(4))&&
                b.trade(A,0,6,SALT,0,BLUE)==AWAY,"partial corrupt ledger became playable");
        b.atMarket(TURN);save(b).remove("version");
        check(save(b).equals(before),"rewrote damaged world");locked++;
    }
    private static void malformed(CompoundTag src)throws IOException{
        var logger=(Logger)LogManager.getLogger(VoyageBook.class);
        var filter=new AbstractFilter(){
            @Override public Result filter(LogEvent e){
                return VoyageBook.class.getName().equals(e.getLoggerName())&&e.getThrown() instanceof IllegalArgumentException
                        &&e.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")?Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(filter);
        try{
            broken(src,t->t.putInt("version",1));
            broken(src,t->t.putInt("version",3));
            broken(src,t->t.remove(FreightSave.KEY));
            broken(src,t->t.getCompound(FreightSave.KEY).putInt("version",2));
            broken(src,t->list(t,"vessels").getCompound(0).putString("job","HAND"));
            broken(src,t->list(t.getCompound(FreightSave.KEY),"carriers").getCompound(0).putUUID("player",B));
            broken(src,t->{
                var lots=list(list(t.getCompound(FreightSave.KEY),"carriers").getCompound(0),"lots");
                lots.getCompound(0).putLong("serial",lots.getCompound(1).getLong("serial"));
            });
            broken(src,t->t.getCompound(FreightSave.KEY).putLongArray("SALT",new long[2]));
        }finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(filter);}
    }
    private static void capacity()throws IOException{
        var b=new VoyageBook();var one=buy(b,A,SALT,BLUE);var two=buy(b,A,SALT,GREEN);
        var lots=List.of(one,two);
        wire(b,lots);
        refuse(b,A,b.market().revision,6,SALT,0,FULL);
        var v=offer(b,6);
        check(!b.bookPassage(v,A,PASSAGE,7)&&v.free(),"unfunded passenger");
        b.credit(A,1);
        for(var role:List.of(HAND,WATCH,CAPTAIN))
            check(!b.bookPassage(v,A,role,7)&&v.free()&&b.coins(A)==3,"overloaded crew "+role);
        check(b.bookPassage(v,A,PASSAGE,7),"two passenger parcels");
        b=reload(b);v=b.contract(A);
        packed(b,A,lots,0);
        malformed(save(b));
        check(b.cancel(v,A)&&b.trade(A,b.market().revision,6,SALT,one.serial(),RED)==RETURNED,"return one by serial");
        packed(b,A,List.of(two),4);
        check(b.bookPassage(v,A,WATCH,7),"rehire after return");
        packed(reload(b),A,List.of(two),4);
    }
    private static void migration()throws IOException{
        var b=new VoyageBook();var v=offer(b,6);
        check(b.bookPassage(v,A,PASSAGE,7),"legacy ticket");
        var t=binary(save(b));
        check(t.getInt("version")==1&&!t.contains(FreightSave.KEY),"premature upgrade");
        b=VoyageBook.read(t);
        var cloth=buy(b,B,CANVAS,GREEN);
        check(b.bookPassage(offer(b,4),B,HAND,5),"independent role");
        b=reload(b);
        check(save(b).getInt("version")==2&&b.contract(A).id.equals(v.id)&&b.coins(A)==3&&b.hold(b.contract(A))==0,
                "v1 passenger lost in upgrade");
        packed(b,B,List.of(cloth),4);
        check(!b.cancel(b.contract(B),A)&&b.cancel(b.contract(A),A)&&b.coins(A)==6,"mixed refunds");
        packed(reload(b),B,List.of(cloth),4);
    }
    private static void competing()throws IOException{
        var b=new VoyageBook();var first=buy(b,A,SALT,RED);
        refuse(b,B,0,6,SALT,0,STALE);
        refuse(b,B,b.market().revision,7,SALT,first.serial(),STALE);
        refuse(b,A,b.market().revision,7,AMBER,first.serial(),STALE);
        refuse(b,A,b.market().revision,7,SALT,-1,STALE);
        refuse(b,A,b.market().revision,7,SALT,0,AWAY);
        var second=buy(b,B,SALT,BLUE);
        long quote=b.market().revision;
        b=reload(b);
        check(b.trade(A,quote,7,SALT,first.serial(),BLUE)==SOLD,"first sale");
        refuse(b,B,quote,7,SALT,second.serial(),STALE);
        b=reload(b);
        packed(b,B,List.of(second),4);
        check(note(b.market().receipt(B,false),0)==5&&b.market().price(SALT,7)==4,"quote replaced old note");
        check(b.trade(B,b.market().revision,7,SALT,second.serial(),BLUE)==SOLD,"second sale");
        b=reload(b);
        check(b.coins(A)==9&&b.coins(B)==8&&b.market().counter(SALT,7).units()==2,"shared market");
    }
    public static void main(String[] args)throws IOException{
        voyage(PASSAGE,0);voyage(HAND,7);voyage(WATCH,5);voyage(CAPTAIN,8);
        capacity();migration();competing();
        System.out.printf("FREIGHT_LEDGER_OK jobs=4 passenger=6->4->1->4->1->6 checks=%d binary=%d forfeits=%d locked=%d%n",
                tests,snapshots,forfeits,locked);
    }
}
