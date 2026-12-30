package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/** Check the actual shared account and compressed saves, including a previous
 * version with maps, provisions, a hired guard and elapsed travel time. */
public final class SaddleCheck {
    private static final UUID OWNER=new UUID(33,1),OTHER=new UUID(33,2);
    private static final UUID FIRST=new UUID(44,1),SECOND=new UUID(44,2),EMPTY=new UUID(0,0);
    private static int checks,reads,rejected;

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static CompoundTag save(VoyageBook book){return book.save(new CompoundTag());}
    private static VoyageBook round(CompoundTag tag)throws IOException{
        var buffer=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,buffer);
        var nbt=NbtIo.readCompressed(new ByteArrayInputStream(buffer.toByteArray()));
        check(tag.equals(nbt),"binary round trip");
        reads++;
        return VoyageBook.read(nbt);
    }
    private static CompoundTag row(CompoundTag tag,UUID owner){
        for(var entry:tag.getList("purses",Tag.TAG_COMPOUND)){
            var account=(CompoundTag)entry;
            if(owner.equals(account.getUUID("player")))return account;
        }
        throw new AssertionError("missing purse");
    }
    private static void upgrade(VoyageBook prior,int version)throws IOException{
        var before=save(prior);
        check(before.getInt("version")==version,"fixture version "+version);
        var b=round(before);
        check(!b.locked()&&b.mounts.owned(OWNER)==null&&save(b).equals(before),"untouched legacy "+version);
        long cash=b.coins(OWNER);
        check(b.mounts.buy(b,OWNER,FIRST,cash)&&b.isDirty(),"purchase "+version);
        var wanted=before.copy();
        wanted.putInt("version",11);wanted.putInt("beforeSaddles",version);
        row(wanted,OWNER).putUUID("saddleHorse",FIRST);
        row(wanted,OWNER).putLong("silver",cash-SaddleBook.PRICE);
        check(save(b).equals(wanted),"other receipts changed "+version);
        b=round(wanted);
        check(!b.locked()&&FIRST.equals(b.mounts.owned(OWNER))&&b.mounts.owned(OTHER)==null&&
                b.coins(OWNER)==cash-SaddleBook.PRICE&&!b.isDirty()&&save(b).equals(wanted),"restore "+version);
        check(!b.mounts.buy(b,OWNER,FIRST,cash)&&!b.mounts.buy(b,OWNER,SECOND,b.coins(OWNER))&&
                !b.mounts.buy(b,OTHER,FIRST,b.coins(OTHER))&&!b.mounts.lost(b,OTHER,FIRST)&&
                !b.mounts.lost(b,OWNER,SECOND)&&!b.isDirty()&&save(b).equals(wanted),"replay "+version);
        check(b.mounts.lost(b,OWNER,FIRST)&&!b.mounts.lost(b,OWNER,FIRST)&&b.isDirty(),"loss "+version);
        row(before,OWNER).putLong("silver",cash-SaddleBook.PRICE);
        check(before.equals(save(b))&&!round(before).locked(),"loss restores prior wrapping "+version);
        check(b.mounts.buy(b,OWNER,SECOND,b.coins(OWNER))&&!b.mounts.lost(b,OWNER,FIRST)&&
                b.coins(OWNER)==cash-2*SaddleBook.PRICE,"replacement "+version);
        b=round(save(b));
        check(SECOND.equals(b.mounts.owned(OWNER))&&b.mounts.buy(b,OTHER,FIRST,b.coins(OTHER)),"second owner "+version);
        b=round(save(b));
        check(!b.locked()&&SECOND.equals(b.mounts.owned(OWNER))&&FIRST.equals(b.mounts.owned(OTHER)),
                "separate horses "+version);
    }
    private static void oldSaves()throws IOException{
        var b=new VoyageBook();
        b.credit(OWNER,50);b.credit(OTHER,30);
        upgrade(b,1);
        b.atMarket(0);
        check(b.trade(OWNER,0,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,"salt");
        upgrade(b,2);
        var salt=b.market().pack(OWNER).get(0);
        check(b.trade(OWNER,b.market().revision,7,Freight.Good.SALT,salt.serial(),Freight.Cord.RED)==Freight.Result.SOLD,"sale");
        upgrade(b,3);
        check(b.rations.commit(b,OWNER,Rations.Kind.APPLE.seller,true,10,Rations.Action.BUY,0,0,b.coins(OWNER))
                ==Rations.Action.BUY,"apple");
        upgrade(b,7);
        var e=b.escorts;
        check(e.act(b,OWNER,EscortLedger.Place.FARM,EscortLedger.Act.HIRE,0,e.view(OWNER).revision,b.coins(OWNER),
                1,e.quote(1),true)==EscortLedger.Answer.OK,"guard");
        upgrade(b,8);
        b.elapsed=1600;
        upgrade(b,9);
        check(b.buyChart(OWNER,0,b.coins(OWNER)),"map");
        upgrade(b,10);
    }
    private static void splitSaves()throws IOException{
        var b=new VoyageBook();
        b.credit(OWNER,30);
        var before=save(b);
        var seen=new SaddleYard.Sightings();
        check(seen.canSell(b.mounts,OWNER),"empty yard");
        check(b.mounts.buy(b,OWNER,FIRST,b.coins(OWNER)),"first sale");
        var after=save(b);
        seen.saw(FIRST,OWNER);
        check(b.mounts.matches(OWNER,OWNER,OWNER,FIRST),"signed mount");
        check(!b.mounts.matches(OWNER,OTHER,OWNER,FIRST)&&!b.mounts.matches(OWNER,OWNER,OTHER,FIRST)&&
                !b.mounts.matches(OTHER,OWNER,OWNER,FIRST)&&!b.mounts.matches(OWNER,OWNER,OWNER,SECOND)&&
                !b.mounts.matches(OWNER,OWNER,null,FIRST)&&!b.mounts.matches(null,null,null,null),"mismatched parties");
        // Revert only the account. The old body cannot supply an extra saddle
        // or make its owner pay twice, and no new data is written to disk.
        var stale=round(before);
        check(!stale.mounts.matches(OWNER,OWNER,OWNER,FIRST)&&!seen.canSell(stale.mounts,OWNER)&&
                seen.canSell(stale.mounts,OTHER)&&!stale.isDirty()&&before.equals(save(stale)),"stale account");
        seen.killed(SECOND,OWNER);
        seen.killed(FIRST,OTHER);
        check(!seen.canSell(stale.mounts,OWNER),"unrelated losses");
        var later=round(after);
        check(later.mounts.matches(OWNER,OWNER,OWNER,FIRST)&&!later.isDirty()&&after.equals(save(later)),
                "matching backup restored");
        // Revert only the body. Absence cannot clear an existing deed.
        check(!new SaddleYard.Sightings().canSell(later.mounts,OWNER),"unloaded horse");
        seen.killed(FIRST,OWNER);
        check(!seen.canSell(later.mounts,OWNER)&&later.mounts.lost(later,OWNER,FIRST)&&
                seen.canSell(later.mounts,OWNER),"only death reopens sales");
        refuse(before,t->{t.putInt("version",11);t.putString("opaque","external");});
    }
    private static void refuse(CompoundTag source,Consumer<CompoundTag> change)throws IOException{
        var bad=source.copy();
        change.accept(bad);
        var locked=round(bad);
        check(locked.locked()&&locked.mounts.owned(OWNER)==null&&!locked.mounts.buy(locked,OWNER,FIRST,12)&&
                !locked.mounts.lost(locked,OWNER,FIRST)&&save(locked).equals(bad),"damaged ledger");
        rejected++;
    }
    private static void conditions()throws IOException{
        var b=new VoyageBook();
        var before=save(b);
        var salt=Freight.Good.SALT;
        check(b.trade(EMPTY,0,salt.home,salt,0,Freight.Cord.RED)==Freight.Result.AWAY&&
                b.market().trade(EMPTY,50,0,salt.home,salt,0,Freight.Cord.RED).after()==b.market()&&
                !b.account(EMPTY)&&!b.isDirty()&&before.equals(save(b)),"missing cargo owner");
        check(SaddleBook.PRICE==12&&!b.mounts.buy(b,OWNER,FIRST,6)&&!b.mounts.buy(b,OWNER,FIRST,12)&&
                save(b).equals(before)&&!b.isDirty(),"insufficient");
        b.credit(OWNER,6);b.credit(OTHER,6);
        b.setDirty(false);before=save(b);
        check(!b.mounts.buy(b,null,FIRST,12)&&!b.mounts.buy(b,OWNER,null,12)&&!b.mounts.buy(b,OWNER,EMPTY,12)&&
                !b.mounts.buy(b,OWNER,OWNER,12)&&!b.mounts.buy(b,OWNER,FIRST,13)&&!b.mounts.buy(b,OWNER,FIRST,Long.MAX_VALUE)&&
                !b.mounts.buy(new VoyageBook(),OWNER,FIRST,12)&&!b.isDirty()&&before.equals(save(b)),"invalid sale");
        check(b.mounts.buy(b,OWNER,FIRST,12)&&b.coins(OWNER)==0&&b.coins(OTHER)==12,"exact cash");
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
        try{malformed(save(b));splitSaves();}
        finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(expected);}
        check(new VoyageBook().mounts.owned(OWNER)==null,"new world");
    }
    private static void malformed(CompoundTag good)throws IOException{
        refuse(good,t->t.remove("beforeSaddles"));
        refuse(good,t->t.putString("beforeSaddles","1"));
        refuse(good,t->t.putInt("beforeSaddles",11));
        refuse(good,t->t.putInt("beforeSaddles",0));
        refuse(good,t->t.putInt("version",12));
        refuse(good,t->{t.putInt("version",1);t.remove("beforeSaddles");});
        refuse(good,t->row(t,OWNER).remove("saddleHorse"));
        refuse(good,t->row(t,OWNER).putIntArray("saddleHorse",new int[]{1,2,3}));
        refuse(good,t->row(t,OWNER).putUUID("saddleHorse",EMPTY));
        refuse(good,t->row(t,OWNER).putUUID("saddleHorse",OWNER));
        refuse(good,t->row(t,OTHER).putUUID("saddleHorse",FIRST));
    }
    private static void yard(){
        var station=CoachMotion.station(0,1);
        check(station!=null&&Math.abs(station.x()-.5)<.01&&Math.abs(station.z()+119.5)<.01,
                "north station moved");
        for(var site:SaddleYard.PITCHES){
            int z=(int)Math.floor(site.z);
            double floor=Double.NEGATIVE_INFINITY;
            for(int x=2;x<=4;x++)for(int k=z-1;k<=z+1;k++){
                var ground=Atlas.at(x,k);
                check(!ground.water()&&!ground.span(),"unsafe bank");
                floor=Math.max(floor,ground.y()+(ground.step()?1.5:1));
            }
            System.out.println("North stable x=3.5 z="+(z+.5)+" surveyed top="+floor);
            check(site.x==3.5&&Math.abs(floor-site.y)<=.65,"unstable surface "+z);
        }
    }
    public static void main(String...args)throws IOException{
        yard();oldSaves();conditions();
        System.out.println("SADDLE_OK checks="+checks+" compressed="+reads+" rejected="+rejected);
    }
}
