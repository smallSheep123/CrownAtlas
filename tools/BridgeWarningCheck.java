package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.BridgeConsignment.Stage.*;
import static cn.crownatlas.GroundTrail.Heading.E;

/** Deterministic check of the real scheduler and both persisted records.
 * Run with the main compile classpath and JDK 17. No server or bootstrapped items. */
public final class BridgeWarningCheck {
    private static final UUID OWNER=new UUID(1,2),TRACK=new UUID(3,4);
    private static int checks,cycles;
    private static void check(boolean value,String detail){
        checks++;
        if(!value)throw new AssertionError(detail);
    }
    private static CompoundTag disk(CompoundTag tag)throws Exception{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        cycles++;
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static BridgeJourney clone(BridgeJourney source)throws Exception{
        var data=new CompoundTag();
        data.putInt("version",11);
        source.wrap(data);
        var restored=new BridgeJourney();
        check(restored.unwrap(disk(data))==11,"bridge version changed");
        check(source.trip().snapshot().equals(restored.trip().snapshot()),"different journey on disk");
        return restored;
    }
    private static BridgeWarning clone(BridgeWarning source)throws Exception{
        var data=source.save(new CompoundTag());
        var restored=BridgeWarning.read(disk(data));
        check(restored.save(new CompoundTag()).equals(data),"receipt changed");
        return restored;
    }
    private static BridgeJourney fresh(){
        var run=new BridgeJourney();
        check(run.schedule(540,1500,3,false)&&run.trip().plan().departure()==840,"first departure");
        return run;
    }
    private static FieldSigns.Report mark(long made,long read){
        return new FieldSigns.Report(OWNER,TRACK,made,read,E);
    }
    private static void loaded()throws Exception{
        var j=fresh();
        var w=new BridgeWarning();
        var print=mark(588,622);
        var seen=w.offer(j,OWNER,print,700,1500);
        var before=j.trip();
        check(seen!=null&&seen.target().departure()==840,"not loaded");
        check(j.trip()==before&&!w.isDirty()&&w.save(new CompoundTag()).isEmpty(),"mere conversation had an effect");
        check(!w.accept(seen,fresh(),OWNER,print,730,1500),"foreign world");
        check(!w.accept(seen,j,TRACK,print,730,1500)&&!w.accept(seen,j,OWNER,mark(589,622),730,1500),"prompt swap");
        check(!w.accept(seen,j,OWNER,print,840,1500)&&!w.accept(seen,j,OWNER,print,1200,1500),"late extension");
        check(j.trip()==before&&!w.isDirty(),"failed request changed cart");
        check(w.accept(seen,j,OWNER,print,839,1500)&&w.isDirty(),"last tick");
        check(j.trip().time()==2040&&j.trip().plan().departure()==2040&&j.trip().revision()==0&&
                j.trip().ledger()==before.ledger()&&j.trip().crew().equals(before.crew())&&
                j.trip().plan().batch().equals(before.plan().batch()),"loaded twice or switched crew");
        j=clone(j);w=clone(w);
        check(w.waiting(j,1030,1500).departure()==2040,"lost departure");
        check(!w.accept(seen,j,OWNER,print,1030,1500)&&w.offer(j,OWNER,mark(1870,1880),1890,1500)==null,
                "extend the same cart twice");
        check(!j.tick(2040,1500,3,true,true)&&j.tick(2041,1500,3,true,true)&&j.trip().progress()==1,"hold boundary");
        check(w.waiting(j,2041,1500)==null&&w.offer(j,OWNER,mark(1870,1880),2041,1500)==null,"chased departure");
    }
    private static void invalid(){
        var j=fresh();var w=new BridgeWarning();
        for(var print:new FieldSigns.Report[]{null,mark(-1,0),mark(80,79),mark(800,1501),
                new FieldSigns.Report(OWNER,OWNER,900,910,E),new FieldSigns.Report(OWNER,null,900,910,E),
                new FieldSigns.Report(OWNER,TRACK,900,910,null),new FieldSigns.Report(TRACK,OWNER,900,910,E),
                new FieldSigns.Report(OWNER,new UUID(0,0),900,910,E),mark(839,900),mark(840,910)})
            check(w.offer(j,OWNER,print,1500,1500)==null,"invalid or departed observation "+print);
        check(w.offer(new BridgeJourney(),OWNER,mark(900,925),1500,1500)==null,"no batch identity");
        var print=mark(1100,1452);
        var seen=w.offer(j,OWNER,print,4100,1500);
        check(seen!=null&&w.offer(j,OWNER,mark(1100,4101),4101,1500)==null,"reread refreshed a print");
        check(!w.accept(seen,j,OWNER,print,4101,1500)&&!w.isDirty(),"late warning");
        check(w.offer(j,OWNER,print,4100,-1)==null&&w.offer(j,OWNER,print,Long.MAX_VALUE,1500)==null,"bad clock");
    }
    private static void next(int guards)throws Exception{
        var j=fresh();
        var w=new BridgeWarning();
        var print=mark(1100,1452);
        j.tick(1452,1600,guards,false,false);
        var seen=w.offer(j,OWNER,print,1452,1600);
        var first=j.trip();
        check(seen!=null&&seen.target().departure()==0&&seen.target().morning()==1,"tomorrow");
        check(w.accept(seen,j,OWNER,print,1960,2000)&&j.trip()==first,"changed underway shipment");
        check(!w.accept(seen,j,OWNER,print,1961,2001)&&w.waiting(j,1961,2001).equals(seen.target()),"not once");
        for(int now=1980;now<7000&&!j.finished();now+=20)j.tick(now,now,guards,false,false);
        check(j.finished()&&j.trip().stage()==(guards<2?DELIVERED:RETREATED),"unforced first outcome");
        check(w.waiting(j,7100,7100).equals(seen.target()),"settlement changed reservation");
        w=clone(w);j=clone(j);
        var plain=clone(j);
        check(plain.schedule(24000,24000,guards,false)&&plain.trip().time()==24300,"ordinary schedule changed");
        check(!j.schedule(23980,23000,guards,false,w)&&!j.schedule(24000,24000,guards,true,w),"premature cart");
        check(j.schedule(24020,24020,guards,false,w)&&j.trip().time()==25520,"reserved hold");
        check(j.trip().plan().batch().equals(seen.target().batch())&&j.trip().plan().woods()==(guards!=0)&&
                j.trip().plan().woods()==plain.trip().plan().woods()&&j.trip().ledger().equals(plain.trip().ledger()),
                "forced route, cost or shipment");
        j=clone(j);w=clone(w);
        check(w.waiting(j,24780,24400).departure()==25520&&w.offer(j,OWNER,mark(25400,25401),25410,24800)==null,
                "hold lost or renewed");
        var local=clone(j);var far=clone(j);
        for(int t=24021;t<=25520;t++){
            check(!local.tick(t,t,guards,true,true)&&local.trip().progress()==0,"moved in scene before departure");
            if(t%20==0)check(!far.tick(t,t,guards,false,false)&&far.trip().progress()==0,"remote movement while waiting");
        }
        for(int t=25521;t<=25580;t++){
            local.tick(t,t,guards,true,true);
            if(t%20==0)far.tick(t,t,guards,false,false);
        }
        check(local.trip().progress()==60&&far.trip().progress()==60&&local.trip().ledger().equals(far.trip().ledger()),
                "scene and distance advanced differently");
        check(!w.accept(seen,local,OWNER,print,25580,25580),"spent ticket accepted after rejoin");
        check(w.offer(local,OWNER,mark(25542,25570),25580,25580)!=null,"blocked a genuinely new report");
        for(int now=25600;now<32500&&!far.finished();now+=20)far.tick(now,now,guards,false,false);
        check(far.finished()&&far.schedule(48000,48000,guards,false,w)&&far.trip().time()==48300,"warning leaked to third cart");
    }
    private static void missed()throws Exception{
        var j=fresh();var w=new BridgeWarning();var print=mark(1100,1452);
        var offer=w.offer(j,OWNER,print,1500,1500);
        check(w.accept(offer,j,OWNER,print,1500,1500),"no warning");
        var saved=w.save(new CompoundTag());
        check(saved.size()==6&&!saved.contains("body")&&!saved.contains("observer"),"saved a trail");
        for(int i=0;i<6;i++){
            var data=saved.copy();
            switch(i){
                case 0->data.putInt("v",2);
                case 1->data.putInt("made",1100);
                case 2->data.remove("batch");
                case 3->data.putLong("filed",1099);
                case 4->data.putLong("morning",-1);
                case 5->data.putString("unrecognised","keep");
            }
            var bad=BridgeWarning.read(disk(data));
            check(bad.waiting(j,1510,1510)==null&&bad.offer(j,OWNER,print,1510,1510)==null&&
                    data.equals(bad.save(new CompoundTag())),"bad receipt not preserved "+i);
        }
        for(int now=1520;!j.finished()&&now<6900;now+=20)j.tick(now,now,0,false,false);
        var refreshed=clone(w);var next=clone(j);var newer=mark(33012,33036);
        check(refreshed.waiting(next,33040,33040)==null&&refreshed.offer(next,OWNER,print,33040,33040)==null,
                "an old report followed a missed departure to another morning");
        var again=refreshed.offer(next,OWNER,newer,33040,33040);
        check(again!=null&&again.target().morning()==2&&again.target().batch().equals(offer.target().batch())&&
                refreshed.accept(again,next,OWNER,newer,33041,33041),"missed morning barred the new reading");
        check(next.schedule(48000,48000,0,false,clone(refreshed))&&next.trip().time()==49500,
                "replacement should delay only one minute");
        var other=clone(j);
        var slept=clone(j);
        check(slept.schedule(2810,24000,0,false)&&new BridgeWarning().offer(slept,OWNER,mark(820,835),2812,24000)==null,
                "an old report jumped a departure after sleep");
        var late=clone(w);
        var last=clone(w);var lastLoad=clone(j);
        check(j.schedule(25000,48000,0,false,w)&&j.trip().time()==25300&&
                clone(w).offer(j,OWNER,mark(25002,25004),25020,48020)!=null,"rescheduled on wrong day");
        check(other.schedule(25600,24000,0,false,late)&&other.trip().time()==25900&&
                late.isDirty()&&clone(late).waiting(other,25610,24010)==null,"announced an expired hold");
        check(lastLoad.schedule(25500,24000,0,false,last)&&lastLoad.trip().time()==27000&&
                clone(last).waiting(lastLoad,26990,25490).departure()==27000,"late countdown vanished");
    }
    private static VoyageBook reload(VoyageBook source)throws Exception{
        var raw=source.save(new CompoundTag());
        var restored=VoyageBook.read(disk(raw));
        check(!restored.locked()&&raw.equals(restored.save(new CompoundTag())),"commission or public cart changed");
        return restored;
    }
    private static void escort(VoyageBook book,long at,EscortLedger.Act act){
        var e=book.escorts;
        var place=act==EscortLedger.Act.GIVE?EscortLedger.Place.SHELTER:EscortLedger.Place.FARM;
        check(e.act(book,OWNER,place,act,0,e.view(OWNER).revision,book.coins(OWNER),at,book.grainPrice(at),true)
                ==EscortLedger.Answer.OK,"private convoy "+act);
    }
    // Run a private grain commission, an optional private escort and the
    // independent dispatch together. No rushing the calendar through dawn.
    private static void commission(boolean skip)throws Exception{
        var book=new VoyageBook();var w=new BridgeWarning();
        var quote=book.orders.quote(book,OWNER,0);
        check(book.orders.act(book,OWNER,0,quote,GrainOrders.Act.SIGN)==GrainOrders.Result.OK,"commission not signed");
        var signed=book.orders.view(OWNER);
        var run=book.bridge.journey;
        check(run.schedule(540,540,3,false,w),"first public load");
        var saved=book.save(new CompoundTag());
        var print=mark(1100,1452);
        var prompt=w.offer(run,OWNER,print,1460,1460);
        check(prompt!=null&&!w.isDirty()&&book.save(new CompoundTag()).equals(saved),"closing the offer changed the order");
        check(!w.accept(null,run,OWNER,print,1480,1480)&&w.waiting(run,1480,1480)==null,
                "cancel created a warning");
        check(w.accept(w.offer(run,OWNER,print,1500,1500),run,OWNER,print,1520,1520)&&
                saved.equals(book.save(new CompoundTag())),"report granted grain or rewrote public ledger");
        for(int t=1540;t<=7000&&!run.finished();t+=20)run.tick(t,t,3,false,false);
        check(run.finished()&&run.trip().stolen()==2,"prior independent load forced to win");
        book=reload(book);w=clone(w);run=book.bridge.journey;
        escort(book,7020,EscortLedger.Act.START);
        int stop=skip?48_000:24_360;
        for(int t=7040;t<stop;t+=20){
            check(book.escorts.active(OWNER)&&!run.schedule(t,t,3,book.escorts.active(OWNER),w),
                    "public dispatch overtook active private job");
        }
        check((w.waiting(run,stop,stop)==null)==skip,"wrong morning after independent escort");
        escort(book,stop,EscortLedger.Act.ABORT);
        check(!book.escorts.active(OWNER)&&book.coins(OWNER)==6&&book.orders.view(OWNER).equals(signed),
                "cancel counted as delivery or repriced order");
        check(run.schedule(stop,stop,3,book.escorts.active(OWNER),w)&&
                run.trip().plan().departure()==stop+300+(skip?0:1200),"late hold or lost same-morning appointment");
        book=reload(book);w=clone(w);run=book.bridge.journey;
        check((w.waiting(run,stop+5,stop+5)==null)==skip,"rejoin replayed a missed day");
        escort(book,stop+10,EscortLedger.Act.START);
        // Model arrival exactly as in GrainOrdersCheck. The wage and
        // receipt must come from the actual private handover, never the tip.
        var c=book.escorts.live(OWNER);
        c.woods=true;c.advance(EscortLedger.Stage.ARRIVED);
        escort(book,stop+20,EscortLedger.Act.GIVE);
        book=reload(book);
        var order=book.orders.quote(book,OWNER,stop+40);
        check(book.coins(OWNER)==12&&order.view().done()==1&&order.view().bonus()==signed.bonus(),
                "private receipt was blocked, repriced or duplicated");
        check(book.orders.act(book,OWNER,stop+40,order,GrainOrders.Act.CANCEL)==GrainOrders.Result.OK&&
                book.orders.view(OWNER).stage()==GrainOrders.Stage.OPEN&&book.coins(OWNER)==12,
                "unfinished village order cannot be withdrawn");
    }
    public static void main(String[] args)throws Exception{
        loaded();invalid();missed();
        commission(false);commission(true);
        for(int guards=0;guards<=3;guards++)next(guards);
        System.out.println("BRIDGE_WARNING_OK checks="+checks+" compressed="+cycles+" delay=1200 scenes=4 remote=4 commissions=2");
    }
}
