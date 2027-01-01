package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.BirchWorks.*;
import static cn.crownatlas.BirchWorks.Act.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;

/** No game or clock fixtures. Exercise both the shop and the actual public
 * shipment, including the handoff between the distant and visible roads. */
public final class BirchOfficeCheck {
    private static final UUID OWNER=new UUID(130,1),OTHER=new UUID(130,2),SMITH=new UUID(130,3);
    private static final long DAY=24000,OPEN=1500;
    private static int checks,reads,trips,rejected;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook reopen(VoyageBook b){
        var tag=save(b);
        var copy=VoyageBook.read(tag.copy());
        check(!copy.locked()&&!copy.isDirty()&&save(copy).equals(tag),"deed or consignment changed on rejoin");
        reads++;
        return copy;
    }
    private static View view(VoyageBook b,UUID who,long at){
        return b.works.view(who,at,b.ironSupply(),b.grainPrice(at));
    }
    private static BirchOffice.Status office(VoyageBook b){
        return b.works.office.status(b,OWNER);
    }
    private static void order(VoyageBook b,long at,Act a){
        var seen=view(b,OWNER,at);
        long cash=b.coins(OWNER);
        var page=new BirchWorksWire.Page(57,56,OWNER,37,SMITH,19,cash,seen,1,office(b));
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(buffer);
            check(BirchWorksWire.Page.read(buffer).equals(page)&&!buffer.isReadable(),"offer changed in transit");
        }finally{buffer.release();}
        var quote=new BirchWorksWire.Pending(page,800);
        var choice=new BirchWorksWire.Choice(57,37,SMITH,19,seen.revision(),a);
        check(quote.permits(OWNER,choice,100)&&!quote.permits(OTHER,choice,100)&&
                !quote.permits(OWNER,choice,800),"wrong audience");
        b.setDirty(false);
        check(b.works.act(b,OWNER,at,seen,cash,a)&&b.isDirty(),"refused "+a);
        var after=view(b,OWNER,at);
        if(a==TAKE||a==LEAVE||a==FIT)check(cash==b.coins(OWNER)&&after.till()==seen.till()&&
                after.stock()==seen.stock()-(a==FIT?1:0)&&after.mode()==seen.mode(),"double charge");
        check(!b.works.act(b,OWNER,at,seen,b.coins(OWNER),a)&&after.revision()==seen.revision()+1,"replay");
    }
    private static void refuse(VoyageBook b,long at,UUID who,Act a){
        var original=save(b);
        check(!b.works.act(b,who,at,view(b,who,at),b.coins(who),a)&&save(b).equals(original),"accepted "+a);
    }
    private static void receipt(VoyageBook b,UUID who){
        var e=b.escorts;
        boolean start=true;
        for(var a:new EscortLedger.Act[]{EscortLedger.Act.START,EscortLedger.Act.WOODS,EscortLedger.Act.GIVE}){
            var place=start?EscortLedger.Place.FARM:EscortLedger.Place.SHELTER;
            check(e.act(b,who,place,a,0,e.view(who).revision,b.coins(who),OPEN,2,true)==EscortLedger.Answer.OK,
                    "failed escort step "+a);
            if(start)e.live(who).advance(EscortLedger.Stage.FORK);
            if(a==EscortLedger.Act.WOODS)e.live(who).advance(EscortLedger.Stage.ARRIVED);
            start=false;
        }
        check(e.live(who).delivered==1,"missing personal receipt");
    }
    private static VoyageBook serve(){
        var b=new VoyageBook();b.credit(OWNER,PRICE-b.coins(OWNER));
        order(b,OPEN,BUY);
        check(!save(b).getCompound("birchWorks").contains("office"),"rewrote ordinary deed");
        b=reopen(b);
        refuse(b,OPEN,OWNER,TAKE);refuse(b,OPEN,OWNER,FIT);
        receipt(b,OTHER);
        refuse(b,OPEN,OWNER,TAKE);refuse(b,OPEN,OTHER,TAKE);
        receipt(b,OWNER);
        refuse(b,OPEN,OWNER,FIT);
        order(b,OPEN,TAKE);
        refuse(b,OPEN,OWNER,TAKE);refuse(b,OPEN,OTHER,FIT);
        return reopen(b);
    }
    private enum Action {NONE,RESCUE,THEFT}
    private static VoyageBook drive(VoyageBook b,int day,int bandits,int mode,Action action,int loss,int sold){
        long start=day*DAY+600,clock=start+900,before=b.coins(OWNER);
        var run=b.bridge.journey;
        if(run.trip()==null||run.finished())check(run.schedule(start,clock,bandits,false),"no morning load");
        var id=run.trip().plan().batch();
        boolean intercepted=false;
        for(long tick=start+1;!run.finished()&&tick<start+8000;tick++){
            boolean visible=mode==1||mode==2&&tick%70<35;
            if(!visible&&tick%20!=0)continue;
            run.tick(tick,tick+900,bandits,visible,true);
            if(run.trip().stage()==INTERCEPTED&&!intercepted){
                intercepted=true;
                b=reopen(b);run=b.bridge.journey;
                if(action==Action.RESCUE)bandits=0;
                if(action==Action.THEFT){
                    var ticket=run.trip().ticket();
                    check(b.bridge.take(b,OWNER,ticket,tick)&&!b.bridge.take(b,OWNER,ticket,tick),"self robbery replay");
                }
            }
            check(run.trip().ledger().cart().units()+run.trip().stolen()+run.trip().sold()==4,"extra sack");
        }
        check(run.finished()&&run.trip().plan().batch().equals(id)&&run.trip().stolen()==loss&&run.trip().sold()==sold&&
                !run.tick(start+9000,clock+9000,bandits,true,true),"lost cargo or second payment");
        check(b.coins(OWNER)==before+(action==Action.THEFT?2:0)&&b.escorts.live(OWNER).delivered==1&&
                run.tomorrow(clock,2)==(sold>0?1:3),"personal reward or market pressure");
        trips++;
        return reopen(b);
    }
    private static void loss(int mode,int guards){
        var b=serve();order(b,OPEN,FIT);refuse(b,OPEN,OWNER,FIT);
        check(office(b).ready()&&!office(b).used(),"missing reserve");
        order(b,OPEN,LEAVE);refuse(b,OPEN,OWNER,LEAVE);
        b=drive(reopen(b),0,guards,mode,Action.NONE,guards==1?0:1,guards==1?4:3);
        check(!office(b).serving()&&!office(b).ready()&&office(b).used(),"reissued gear");
        if(guards>1)b=drive(b,1,guards,mode,Action.NONE,0,4);
        b=drive(b,2,guards,mode,Action.NONE,guards==1?1:2,guards==1?3:0);
        check(!office(b).serving()&&office(b).used(),"role reinstated by dispatch");
    }
    private static void exemptions(){
        var b=serve();
        check(b.bridge.journey.schedule(600,OPEN,3,false),"pre-existing departure");
        order(b,OPEN,FIT);
        b=drive(b,0,3,0,Action.NONE,2,0);
        b=drive(b,1,3,0,Action.NONE,0,4);
        b=drive(b,2,3,1,Action.RESCUE,0,4);
        b=drive(b,3,3,1,Action.THEFT,2,0);
        b=drive(b,4,0,1,Action.NONE,0,4);
        check(office(b).ready(),"used on a loaded cart, detour, rescue, theft or clear road");
        b=drive(b,5,3,2,Action.NONE,1,3);
        check(office(b).used()&&!office(b).ready(),"never used fitting");
        order(b,5*DAY+OPEN,FIT);
        b=reopen(b);
        check(office(b).ready()&&b.works.office.issued()==2,"cannot supply a later convoy");
    }
    private static void transfer(){
        var b=serve();
        order(b,OPEN,ARMS);order(b,OPEN,FIT);
        check(view(b,OWNER,DAY+OPEN).till()==0,"spent iron made weapons");
        order(b,OPEN,SELL);b=reopen(b);
        check(b.works.owner()==null&&b.works.office.protects(1)&&b.coins(OWNER)==30,"sold appointment");
        b.credit(OTHER,PRICE-b.coins(OTHER));
        check(b.works.act(b,OTHER,OPEN,view(b,OTHER,OPEN),PRICE,BUY),"new deed");
        var s=b.works.office.status(b,OTHER);
        check(!s.serving()&&s.ready()&&s.qualified(),"new owner inherited role");
        refuse(b,OPEN,OWNER,TAKE);
        b=drive(reopen(b),0,3,0,Action.NONE,1,3);
        check(view(b,OTHER,OPEN).stock()==2&&!b.works.office.status(b,OTHER).ready(),"charged new owner");
    }
    private static void reject(VoyageBook b,Consumer<CompoundTag> edit){
        var raw=save(b);
        edit.accept(raw.getCompound("birchWorks"));
        var w=new BirchWorks();
        try{
            w.unwrap(raw,raw.getInt("version"));w.verify(b);
            throw new AssertionError("accepted a damaged receipt");
        }catch(IllegalArgumentException expected){rejected++;}
    }
    // Match the real afternoon appointment and next morning while the
    // owner stays at Birch. Let the routine patrol decide its own losses.
    private static void morning(boolean donate){
        long afternoon=9200,morning=25500;
        var b=new VoyageBook();receipt(b,OWNER);
        b.credit(OWNER,PRICE+2-b.coins(OWNER));
        order(b,afternoon,BUY);order(b,afternoon,TAKE);
        if(donate)order(b,afternoon,FIT);
        b=reopen(b);order(b,afternoon,LEAVE);
        var j=b.bridge.journey;
        var camp=new RoadCamp();
        var patrol=camp.patrol;
        long start=14900;
        check(!j.schedule(start,afternoon,camp.count(),false)&&j.schedule(start,morning,camp.count(),false),
                "unexpected afternoon cart");
        var batch=j.trip().plan().batch();boolean waiting=false;
        for(long tick=start+1;!j.finished()&&tick<start+6500;tick++){
            if(tick%20==0)j.tick(tick,morning,camp.count(),false,false);
            if(!waiting&&BridgePatrol.due(j.trip())){
                check(patrol.deploy(batch,tick,j.trip().plan().woods()),"missing existing patrol");
                waiting=true;
            }
            if(waiting)patrol.update(tick,camp,false);
            if(j.trip().stage()==INTERCEPTED)
                check(office(b).ready()==donate&&j.trip().stolen()==0,"premature debit");
        }
        check(waiting&&patrol.done()&&patrol.hp(0)==0&&camp.count()==3,"changed patrol outcome");
        check(j.finished()&&j.loaded()==1&&batch.equals(j.trip().plan().batch())&&
                j.trip().stage()==(donate?DELIVERED:RETREATED)&&j.trip().sold()==(donate?3:0)&&
                j.trip().stolen()==(donate?1:2)&&b.tomorrowGrain(morning)==(donate?1:3),"morning convoy or price");
        b=reopen(b);var v=view(b,OWNER,morning);
        check(v.stock()==(donate?1:2)&&v.revision()==(donate?4:3)&&v.made()==0&&v.till()==0&&
                b.coins(OWNER)==2&&office(b).used()==donate&&!office(b).serving(),"incorrect first morning ledger");
        trips++;
    }
    private static void malformed(){
        var b=serve();order(b,OPEN,FIT);
        reject(b,t->t.putInt("stock",2));
        reject(b,t->t.getCompound("office").putLong("issued",0));
        reject(b,t->t.getCompound("office").putInt("issued",1));
        reject(b,t->t.getCompound("office").putUUID("maker",OTHER));
        reject(b,t->t.getCompound("office").putInt("v",2));
        reject(b,t->t.getCompound("office").putLong("first",2));
        reject(b,t->t.remove("office"));
        for(int bits:new int[]{2,8,13,15,17}){
            try{BirchOffice.Status.read(bits,true);throw new AssertionError("invalid offer flags");}
            catch(IllegalArgumentException expected){rejected++;}
        }
    }
    public static void main(String[] args){
        for(int mode=0;mode<3;mode++)for(int guards=1;guards<=3;guards++)loss(mode,guards);
        exemptions();transfer();morning(false);morning(true);malformed();
        System.out.printf("BIRCH_OFFICE_OK checks=%d reloads=%d trips=%d rejected=%d%n",checks,reads,trips,rejected);
    }
}
