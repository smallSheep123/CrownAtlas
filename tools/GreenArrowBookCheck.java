package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.GreenBounty.*;

/** One persistent purse. Exercise both orders of wrapping and a ready but
 * uncollected commission during an arrow sale. No invented receipt rows. */
public final class GreenArrowBookCheck {
    private static final UUID HERO=new UUID(155,1),GUEST=new UUID(155,2),FIELD=new UUID(155,3);
    private static final int BUYER=1,BODY=55;
    private static final String EAST="greenBounty",WEST="westArrows",FLEECE="sandFleece";
    private static int checks,loads,quarantined;
    private enum Sequence { BOUNTY_FIRST, ARROWS_FIRST, SELL_BEFORE_CLAIM }
    private static void check(boolean test,String label){
        if(!test)throw new AssertionError(label);
        checks++;
    }
    private static CompoundTag zip(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        var restored=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(restored.equals(tag),"compressed NBT changed");
        loads++;
        return restored;
    }
    private static final class Pack implements WestArrows.Stock {
        final int[] slots=new int[36];
        Pack(){slots[1]=5;slots[35]=32;}
        public int arrows(int i){return slots[i];}
        public void remove(int i,int n){
            check(n>0&&n<=slots[i],"arrow stack underflow");
            slots[i]-=n;
        }
    }
    private final Pack pack=new Pack();
    private final SandFront ford=new SandFront();
    private WestCampaign column=new WestCampaign(FIELD);
    private VoyageBook book=new VoyageBook();
    private RoadCamp camp=new RoadCamp();
    private CompoundTag original,legacy,receipt;
    private long now,cleared;
    private int balance=6;
    private boolean signed;
    private CompoundTag purse(){return book.save(new CompoundTag());}
    private CompoundTag post(){return camp.save(new CompoundTag());}

    private void reload()throws IOException{
        var coins=purse();var band=post();
        book=VoyageBook.read(zip(coins));camp=RoadCamp.read(zip(band));
        check(!book.locked()&&!book.isDirty()&&coins.equals(purse()),"purse changed across reload");
        check(camp.count()>=0&&band.equals(post()),"camp changed across reload");
        check(book.account(HERO)&&!book.account(GUEST)&&book.coins(HERO)==balance,"wrong balance or account");
        check(book.fleece.filled(ford)&&book.fleece.quote(book,ford,HERO,now)==null,"v22 reopened");
        check(WestArrows.sold(book,column)==(receipt!=null),"v24 eligibility changed");
        check(pack.slots[1]==(receipt==null?5:0)&&pack.slots[35]==(receipt==null?32:25),"wrong arrow debit");
        check(band.getInt("format")== (signed?3:legacy.getInt("format"))&&
                band.getCompound("watch").equals(legacy.getCompound("watch")),"camp format or patrol lost");
        if(receipt!=null){
            check(coins.getInt("version")==24&&coins.getInt("beforeWestArrows")== (signed?23:22)&&
                    coins.getCompound(WEST).equals(receipt),"wrong v24 parent or altered receipt");
            coins.putInt("version",coins.getInt("beforeWestArrows"));
            coins.remove("beforeWestArrows");coins.remove(WEST);
        }
        if(signed){
            var east=coins.getCompound(EAST);
            check(coins.getInt("version")==23&&coins.getInt("beforeGreenBounty")==22&&
                    east.getUUID("site").equals(band.getUUID("site"))&&east.getLong("raised")==band.getLong("raised")&&
                    (!east.hasUUID("strike")?camp.strike()==null:east.getUUID("strike").equals(camp.strike())),
                    "v23 detached from camp");
            coins.putInt("version",22);coins.remove("beforeGreenBounty");coins.remove(EAST);
        }
        var expected=original.copy();
        expected.getList("purses",Tag.TAG_COMPOUND).getCompound(0).putLong("silver",balance);
        check(expected.equals(coins),"original v22 payload changed beyond silver");
    }

    private void prepare(int format)throws IOException{
        // Same muster and casualty pattern as WestArrowsCheck. Both army
        // receipts arise from this battle, paid out of separate offers.
        check(ford.step(16000,true,0),"muster");
        long war=16000+SandFront.MUSTER;
        column.step(war-WestClash.MUSTER,ford);column.step(war,ford);
        var fight=column.fight();
        check(fight!=null&&fight.updated(0,0,0,null,null)&&fight.updated(3,0,0,null,null)&&
                fight.updated(4,0,0,null,null),"western casualties");
        fight.advance(war+WestClash.LIMIT-1,true,false);
        column.step(war+WestClash.LIMIT,ford);
        column=WestCampaign.read(zip(column.save(new CompoundTag())));
        check(!column.locked()&&column.phase()==WestCampaign.Phase.REST&&column.fight().winner()==1,"west camp");
        now=war+SandFront.BATTLE;
        check(ford.step(now,true,1)&&book.fleece.pay(book,ford,HERO,now,book.fleece.quote(book,ford,HERO,now)),"fleece");
        balance+=FleeceOrder.PRICE;
        if(format==2)check(camp.patrol.deploy(GUEST,now,true),"legacy watch");
        original=purse();legacy=post();
        check(original.getInt("version")==22&&legacy.getInt("format")==format,"wrong baseline");
        reload();
    }
    private void sell()throws IOException{
        var before=purse();var band=post();
        var sale=WestArrows.quote(book,column,HERO,BUYER,BODY,now,pack);
        check(sale!=null&&!sale.lots().isEmpty()&&
                !WestArrows.sell(book,column,HERO,BUYER,BODY,now+7,pack,sale)&&
                !WestArrows.sell(book,column,GUEST,BUYER,BODY,now+8,pack,sale)&&
                before.equals(purse())&&pack.slots[1]==5&&pack.slots[35]==32,"premature or foreign sale");
        now+=8;
        check(WestArrows.sell(book,column,HERO,BUYER,BODY,now,pack,sale),"arrow delivery");
        balance+=WestArrows.PRICE;
        receipt=purse().getCompound(WEST);
        check(band.equals(post())&&before.getCompound(EAST).equals(purse().getCompound(EAST)),"sale touched bounty");
        reload();
        before=purse();
        check(!WestArrows.sell(book,column,HERO,BUYER,BODY,++now,pack,sale)&&
                WestArrows.quote(book,column,HERO,BUYER,BODY,now,pack)==null&&
                before.equals(purse())&&pack.slots[35]==25,"arrow replay");
    }
    private Offer earn()throws IOException{
        var offer=quote(book,camp,HERO);
        ++now;
        check(offer!=null&&!accept(book,camp,GUEST,offer,now)&&accept(book,camp,HERO,offer,now)&&
                !accept(book,camp,HERO,offer,now),"signature");
        signed=true;
        reload();
        check(status(book,camp,HERO)==Status.TAKEN,"missing commission");
        var unhurt=post();
        camp.report(3,17,0,++now);
        check(witness(book,camp,HERO,3,FULL,17,true,now),"personal hit");
        reload();
        camp.report(3,0,0,++now);camp.report(4,0,0,++now);camp.report(5,0,0,++now);
        cleared=now;
        check(witness(book,camp,HERO,5,FULL,0,false,now),"patrol finish");
        reload();
        var due=quote(book,camp,HERO);
        check(due!=null&&status(book,camp,HERO)==Status.READY,"missing payment offer");
        var foreign=post();foreign.putUUID("strike",GUEST);
        var damaged=post();damaged.remove("remaining");
        for(var snapshot:new CompoundTag[]{legacy,unhurt,foreign,damaged}){
            var old=RoadCamp.read(zip(snapshot));
            var before=purse();
            check((snapshot==damaged)==(old.count()==RoadCamp.BROKEN)&&snapshot.equals(old.save(new CompoundTag())),
                    "wrong camp quarantine");
            check(status(book,old,HERO)==Status.CLOSED&&!collect(book,old,HERO,due,now)&&
                    before.equals(purse()),"payment against wrong camp");
        }
        return due;
    }
    private void pay(Offer due)throws IOException{
        var before=purse();var band=post();
        check(!collect(book,camp,HERO,due,cleared-1)&&!collect(book,camp,GUEST,due,now)&&
                before.equals(purse()),"premature or foreign bounty");
        check(collect(book,camp,HERO,due,++now)&&post().equals(band),"collect");
        balance+=PAY;
        reload();
        check(status(book,camp,HERO)==Status.PAID&&!collect(book,camp,HERO,due,++now),"replayed award");
    }
    private void quarantine(Consumer<CompoundTag> damage)throws IOException{
        var raw=purse();damage.accept(raw);
        var broken=VoyageBook.read(zip(raw));
        check(broken.locked()&&!broken.account(HERO)&&!broken.fleece.filled(ford)&&
                !WestArrows.sold(broken,column)&&WestArrows.quote(broken,column,HERO,BUYER,BODY,now,pack)==null&&
                status(broken,camp,HERO)==Status.CLOSED&&raw.equals(broken.save(new CompoundTag())),
                "partial ledger escaped quarantine "+quarantined);
        quarantined++;
    }
    private static CompoundTag escort(CompoundTag tag){
        return tag.getCompound(EscortSave.KEY).getList("records",Tag.TAG_COMPOUND).getCompound(0);
    }
    private void publicTrip()throws IOException{
        // The public branch has no private camp. Its two ambushers must not
        // inherit the private victory if later loaded in single player.
        var ledger=book.escorts;
        check(ledger.act(book,HERO,Place.FARM,Act.START,0,ledger.view(HERO).revision,balance,++now,2,true)==Answer.OK,
                "start public freight");
        var c=ledger.live(HERO);
        c.metres=EscortTrail.route(false).fork();c.advance(Stage.FORK);
        check(ledger.act(book,HERO,Place.FIELD,Act.DIRECT,0,c.revision,balance,++now,2,true)==Answer.OK,"take road");
        c.metres+=12;new RoadWatch().meet(null,c,null);
        var saved=purse();var station=post();
        check(c.publicFight&&escort(saved).getUUID("publicFor").equals(c.run),"public flag");
        book=VoyageBook.read(zip(saved));camp=RoadCamp.read(zip(station));
        var restored=book.escorts.live(HERO);
        check(!book.locked()&&restored!=null&&restored.publicFight&&c.run.equals(restored.run),"public round trip");
        camp.resume(restored,++now);
        check(saved.equals(purse())&&station.equals(post())&&restored.hp[3]==FULL&&restored.hp[4]==FULL&&
                restored.hp[5]==0&&book.coins(HERO)==balance&&status(book,camp,HERO)==Status.PAID&&
                WestArrows.sold(book,column),"public and private encounters crossed");
        quarantine(t->escort(t).putUUID("publicFor",GUEST));
    }
    private void exercise(Sequence sequence,int format)throws IOException{
        prepare(format);
        if(sequence==Sequence.ARROWS_FIRST)sell();
        var stale=WestArrows.quote(book,column,HERO,BUYER,BODY,now,pack);
        var due=earn();
        if(sequence==Sequence.SELL_BEFORE_CLAIM)sell();
        pay(due);
        if(sequence==Sequence.BOUNTY_FIRST){
            var before=purse();
            now+=2;
            check(stale!=null&&now-stale.at()>=8&&now-stale.at()<=200&&
                    stale.cash()!=book.coins(HERO)&&
                    !WestArrows.sell(book,column,HERO,BUYER,BODY,now,pack,stale)&&before.equals(purse()),
                    "sale on obsolete balance");
            sell();
        }
        reload();
        var finalBook=purse();var finalCamp=post();
        check(balance==15&&!collect(book,camp,HERO,due,++now)&&quote(book,camp,HERO)==null&&
                WestArrows.quote(book,column,HERO,BUYER,BODY,now,pack)==null&&
                finalBook.equals(purse())&&finalCamp.equals(post()),"double payment after migration");
        if(sequence==Sequence.ARROWS_FIRST&&format==2){
            quarantine(t->t.getCompound(FLEECE).putLong("paid",-1));
            quarantine(t->t.getCompound(EAST).remove("strike"));
            quarantine(t->t.getCompound(WEST).putUUID("owner",GUEST));
            quarantine(t->t.putInt("beforeWestArrows",22));
            quarantine(t->t.putInt("beforeGreenBounty",23));
            publicTrip();
        }
    }
    public static void main(String[] args)throws IOException{
        for(int version=1;version<=2;version++)
            for(var order:Sequence.values())new GreenArrowBookCheck().exercise(order,version);
        System.out.println("GREEN_ARROW_BOOK_OK orders=3 camps=2 silver=15 compressed="+loads+
                " quarantined="+quarantined+" checks="+checks);
    }
}
