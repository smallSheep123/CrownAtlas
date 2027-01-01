package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.BirchWorks.*;
import static cn.crownatlas.BirchWorks.Act.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;

/** End-to-end ledger, quote, price and cargo checks, with no running client. */
public final class BirchReliefCheck {
    private static final UUID OWNER=new UUID(135,1),OTHER=new UUID(135,2),SMITH=new UUID(135,3);
    private static final long START=9200,DAY=24000,MORNING=DAY+1500;
    private static int checks,reloads,rejected;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook reload(VoyageBook b){
        var raw=save(b);
        var copy=VoyageBook.read(raw.copy());
        check(!copy.locked()&&raw.equals(save(copy)),"changed balances or receipt on rejoin");
        reloads++;
        return copy;
    }
    private static void reject(VoyageBook b,Consumer<CompoundTag> edit){
        var raw=save(b);
        edit.accept(raw.getCompound("bridgeRoad"));
        try{
            new BridgeJourney().unwrap(raw,12);
            throw new AssertionError("invalid relief shipment accepted");
        }catch(IllegalArgumentException invalid){rejected++;}
    }
    private static View view(VoyageBook b,long when){
        return b.works.view(OWNER,when,b.ironSupply(),b.grainPrice(when));
    }
    private static void order(VoyageBook b,long when,Act a){
        var seen=view(b,when);
        long cash=b.coins(OWNER);
        b.setDirty(false);
        check(b.works.act(b,OWNER,when,seen,cash,a)&&b.isDirty()&&
                view(b,when).revision()==seen.revision()+1,"no "+a);
        check(!b.works.act(b,OWNER,when,seen,b.coins(OWNER),a),"stale "+a);
    }
    private static void refuse(VoyageBook b,UUID who,long when){
        var raw=save(b);
        check(!b.works.act(b,who,when,view(b,when),b.coins(who),RELIEVE)&&save(b).equals(raw),
                "unearned relief or changed balances");
    }
    private static VoyageBook serve(){
        var b=new VoyageBook();
        var e=b.escorts;
        for(var a:new EscortLedger.Act[]{EscortLedger.Act.START,EscortLedger.Act.WOODS,EscortLedger.Act.GIVE}){
            var w=a==EscortLedger.Act.START?EscortLedger.Place.FARM:EscortLedger.Place.SHELTER;
            check(e.act(b,OWNER,w,a,0,e.view(OWNER).revision,b.coins(OWNER),START,2,true)==EscortLedger.Answer.OK,
                    "escort failed");
            if(a==EscortLedger.Act.START)e.live(OWNER).advance(EscortLedger.Stage.FORK);
            if(a==EscortLedger.Act.WOODS)e.live(OWNER).advance(EscortLedger.Stage.ARRIVED);
        }
        b.credit(OWNER,PRICE+2-b.coins(OWNER));
        order(b,START,BUY);order(b,START,TAKE);
        refuse(b,OWNER,START);
        return reload(b);
    }
    private static VoyageBook drive(VoyageBook b,long when,int guards,int mode,boolean rob){
        var j=b.bridge.journey;
        long start=when/DAY*DAY+1000;
        check(j.schedule(start,when/DAY*DAY+1500,guards,false),"no dispatch");
        var id=j.trip().plan().batch();
        boolean returning=false;
        for(long now=start+1;now<start+6500&&!j.finished();now++){
            boolean near=rob||mode==1||mode==2&&now%70<35;
            if(!near&&now%20!=0)continue;
            j.tick(now,when,guards,near,true);
            var t=j.trip();
            if(rob&&t.stage()==INTERCEPTED)
                check(b.bridge.take(b,OWNER,t.ticket(),now),"cannot take cargo");
            if(t.stage()==RETURNING&&!returning){
                returning=true;
                refuse(b,OWNER,when);
            }
        }
        check(j.finished()&&j.trip().plan().batch().equals(id)&&j.robbed()==rob,"lost cart");
        check(!save(b).getCompound("bridgeRoad").getCompound("shipment").contains("distributed"),
                "rewrote a legacy cargo receipt");
        return reload(b);
    }
    private static BirchWorksWire.Pending quote(VoyageBook b,long when){
        var service=b.works.office;
        var page=new BirchWorksWire.Page(77,18,OWNER,33,SMITH,9,b.coins(OWNER),view(b,when),
                BirchWorksWire.forecast(b,when),service.status(b,OWNER),service.aid(b,OWNER,when));
        var wire=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(wire);
            check(page.equals(BirchWorksWire.Page.read(wire))&&!wire.isReadable(),"relief wire mismatch");
            wire.setByte(wire.writerIndex()-1,0xf3);wire.readerIndex(0);
            try{BirchWorksWire.Page.read(wire);throw new AssertionError("unknown relief flag");}
            catch(IllegalArgumentException invalid){rejected++;}
        }finally{wire.release();}
        return new BirchWorksWire.Pending(page,800,b.bridge.journey.trip());
    }
    private static void trial(long at,int guards,int mode){
        var b=drive(serve(),at,guards,mode,false);
        var old=b.bridge.journey.trip();
        int before=at==START?2:3,today=b.grainPrice(at);
        var q=quote(b,at);var p=q.page();
        check(old.stage()==RETREATED&&old.stolen()==2&&old.ledger().cart().units()==2&&
                b.tomorrowGrain(at)==before&&p.aid().before==before&&BirchWorksWire.allowed(p,RELIEVE),
                "did not offer actual two sacks");
        var option=new BirchWorksWire.Choice(77,33,SMITH,9,p.view().revision(),RELIEVE);
        check(q.permits(OWNER,option,799)&&!q.permits(OWNER,option,800)&&!q.permits(OTHER,option,12)&&
                q.currentAid(b,at)&&!q.currentAid(reload(b),at)&&!q.currentAid(b,at+DAY),"wrong audience or day");
        refuse(b,OTHER,at);refuse(b,OWNER,at+DAY);refuse(b,OWNER,at-1);
        var r=reload(b);r.credit(OWNER,-1);
        refuse(r,OWNER,at);
        check(!BirchWorksWire.allowed(quote(r,at).page(),RELIEVE),"offered with one coin");
        r=reload(b);order(r,at,LEAVE);refuse(r,OWNER,at);
        check(!q.currentAid(r,at),"stale role");
        order(b,at,RELIEVE);
        var t=b.bridge.journey.trip();
        check(t.stage()==RETREATED&&t.plan().equals(old.plan())&&t.distributed()==2&&
                t.ledger().cart().units()==0&&t.sold()==0&&t.stolen()==2&&t.distribute()==t&&
                t.ledger().source().equals(old.ledger().source())&&t.ledger().destination().equals(old.ledger().destination())&&
                t.ledger().cart().coins()==old.ledger().cart().coins()&&b.bridge.journey.loaded()==1,
                "sack or cash not conserved");
        check(!q.currentAid(b,at)&&b.coins(OWNER)==0&&view(b,at).stock()==2&&view(b,at).till()==0&&
                b.works.office.issued()==0&&b.tomorrowGrain(at)==before-1&&b.grainPrice(at)==today&&
                b.grainPrice(at+DAY)==before-1,"wrong price or double debit");
        b=reload(b);
        b.credit(OWNER,2);
        check(quote(b,at).page().aid()==BirchOffice.Aid.PAID&&!BirchWorksWire.allowed(quote(b,at).page(),RELIEVE),
                "reload reopened donation");
        refuse(b,OWNER,at);
        order(b,at,LEAVE);order(b,at,TAKE);refuse(b,OWNER,at);
        reject(b,x->x.getCompound("shipment").remove("distributed"));
        reject(b,x->x.getCompound("shipment").putLong("distributed",1));
        reject(b,x->x.getCompound("shipment").getCompound("ledger").getCompound("cart").putLong("units",2));
        reject(b,x->x.putBoolean("taken",true));
        reject(b,x->x.getCompound("price").putLong("pending",2));
        b=drive(b,at+DAY,guards,mode,false);
        check(b.bridge.journey.loaded()==2&&b.bridge.journey.trip().plan().woods()&&
                b.bridge.journey.trip().sold()==4&&b.bridge.journey.trip().distributed()==0&&
                b.coins(OWNER)==2&&b.grainPrice(at+DAY)==before-1,"replayed load or forgot the robbery");
        refuse(b,OWNER,at+DAY);
    }
    private static void capped(VoyageBook b){
        var q=quote(b,MORNING);
        check(q.currentAid(b,MORNING),"missing initial offer");
        // The old quote is still affordable after another escort is lost,
        // but the post-aid price now hits the ceiling of three silver too.
        var e=b.escorts;
        for(var action:new EscortLedger.Act[]{EscortLedger.Act.START,EscortLedger.Act.ABORT}){
            boolean start=action==EscortLedger.Act.START;
            check(e.act(b,OTHER,start?EscortLedger.Place.FARM:EscortLedger.Place.FIELD,action,0,
                    e.view(OTHER).revision,b.coins(OTHER),MORNING,2,true)==EscortLedger.Answer.OK,"other escort");
            if(start)e.live(OTHER).advance(EscortLedger.Stage.FORK);
        }
        check(q.current(view(b,MORNING),b.coins(OWNER))&&b.tomorrowGrain(MORNING)==3&&
                !q.currentAid(b,MORNING)&&quote(b,MORNING).page().aid()==BirchOffice.Aid.NONE,
                "stale proposal survived a capped forecast");
        refuse(reload(b),OWNER,MORNING);
    }
    public static void main(String[] args){
        for(int mode=0;mode<3;mode++)for(int guards=2;guards<=3;guards++){
            trial(START,guards,mode);trial(MORNING,guards,mode);
        }
        var b=drive(serve(),MORNING,3,1,true);
        refuse(b,OWNER,MORNING);
        check(b.coins(OWNER)==4&&b.bridge.journey.trip().ledger().cart().units()==2,"private theft relief");
        b=serve();order(b,START,FIT);b=drive(b,MORNING,3,0,false);
        refuse(b,OWNER,MORNING);
        check(b.bridge.journey.trip().sold()==3&&b.tomorrowGrain(MORNING)==1,"fitting changed");
        var ordinary=drive(serve(),MORNING,3,0,false);
        capped(reload(ordinary));
        var aid=reload(ordinary);
        order(aid,MORNING,RELIEVE);order(aid,MORNING,LEAVE);
        long later=DAY*2+1500;
        ordinary.settleWorks(later);aid.settleWorks(later);
        check(ordinary.grainPrice(later)==3&&view(ordinary,later).stock()==1&&aid.grainPrice(later)==2&&
                view(aid,later).stock()==2&&view(aid,later).till()==2&&view(aid,later).made()==1&&
                aid.coins(OWNER)==0&&aid.grainPrice(later+DAY)==2,"dawn effect or smith's account");
        System.out.println("BIRCH_RELIEF_OK checks="+checks+" reloads="+reloads+" rejected="+rejected+
                " price=3->2/2->1 lost=2 distributed=2 cart=0");
    }
}
