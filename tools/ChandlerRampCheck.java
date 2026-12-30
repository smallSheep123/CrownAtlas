package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.GuestWalk.Phase.*;
import static java.lang.Math.*;

/** Real ledger and vessel serialisation. No player or client is required.
 * Exercise either side of the gate, refunds, reload and a different hull. */
public final class ChandlerRampCheck {
    private static final UUID CUSTOMER=new UUID(13,7);
    private static int ledgerReads,refunds,footsteps;
    private static void check(boolean condition,String why){if(!condition)throw new AssertionError(why);}
    private static VoyageBook reload(VoyageBook source){
        ledgerReads++;
        var copy=VoyageBook.read(source.save(new CompoundTag()));
        check(!copy.locked()&&copy.visitor!=null&&copy.visitor.city()==7&&
                copy.coins(CUSTOMER)==source.coins(CUSTOMER),"bad reload");
        return copy;
    }
    private static VoyageBook fresh(){
        var b=new VoyageBook();
        var t=new CompoundTag();
        t.putInt("city",7);t.putLong("date",3);t.putLong("landed",74400);
        b.visitor=GuestPresence.read(t);return b;
    }
    private static void attach(VoyageBook b,ShipRecord s,int origin,GuestWalk walk)throws Exception{
        var guest=s.crew.guest;
        check(b.visitor.offer(guest,s.id,7,6,true,99000,24000),"unexpected actor");
        // Only wire in the same plain state used by a live guest. Exercise
        // the real release, guest.save and unload paths without a level.
        for(var entry:java.util.Map.<String,Object>of("path",walk,"origin",origin,"owner",b.visitor).entrySet()){
            var field=ShipGuest.class.getDeclaredField(entry.getKey());
            field.setAccessible(true);field.set(guest,entry.getValue());
        }
    }
    private static void equal(GuestWalk actual,GuestWalk expected){
        check(actual!=null&&actual.u()==expected.u()&&actual.v()==expected.v()&&actual.y()==expected.y(),
                "jump to a different foot");
    }
    private static void withdraw(VoyageBook b,ShipRecord s){
        check(b.coins(CUSTOMER)==3&&b.cancel(s,CUSTOMER)&&b.coins(CUSTOMER)==6&&
                !b.cancel(s,CUSTOMER)&&b.coins(CUSTOMER)==6,"wrong or repeated refund");
        refunds++;
    }
    private static void home(double u,double v)throws Exception{
        var b=fresh();var s=new ShipRecord(7);
        check(b.offer(s)&&b.bookPassage(s,CUSTOMER,ShipRecord.Job.PASSAGE,6),"return booking");
        var w=GuestWalk.embark(u,v);attach(b,s,7,w);
        int steps=0;
        while(!w.aboard()){
            s.crew.guest.remember(s);
            var copy=reload(b);var trip=copy.find(s.id);
            var plank=copy.visitor.ramp;
            check(plank!=null&&!trip.crew.guest.seated()&&plank.matches(trip)&&
                    !copy.visitor.offer(new Object(),s.id,7,6,true,100000,0),"invented duplicate");
            var again=plank.resume(trip);
            equal(again,w);check(again.phase()==BOARD,"lost signed direction");
            var other=new ShipRecord(7);
            check(plank.resume(other).phase()==MISSED,"stole another departure");
            withdraw(copy,trip);
            var canceled=reload(copy);
            if(w.u()<=-5.5){
                check(canceled.visitor.visit!=null&&canceled.visitor.ramp==null&&
                        canceled.visitor.visit.way.feet.equals(plank.position()),"lost refund outside the gate");
            }else{
                check(canceled.visitor.ramp!=null&&canceled.visitor.ramp.resume(other).phase()==MISSED,
                        "lost refund in the gate");
                equal(canceled.visitor.ramp.resume(other),w);
            }
            check(canceled.offer(other)&&canceled.bookPassage(other,CUSTOMER,ShipRecord.Job.HAND,8)&&
                    !other.crew.guest.seated(),"blocked Amber or transferred seat");
            w.tick(true,false,false,true,false,false,false,false,0);
            check(++steps<140,"boarding stalled");
        }
        s.crew.guest.remember(s);
        check(reload(b).find(s.id).crew.guest.seated()&&b.visitor.ramp==null,"no seat on reaching the deck");
        for(int i=0;i<16&&w.phase()!=DECK;i++)w.tick(true,false,false,true,false,false,false,false,0);
        check(w.phase()==DECK,"not at seat");
        withdraw(b,s);
        lifecycle(b,s,7,w);
    }
    private static void landing()throws Exception{
        var b=fresh();var s=new ShipRecord(6);
        check(b.offer(s)&&b.bookPassage(s,CUSTOMER,ShipRecord.Job.PASSAGE,7),"crossing");
        s.stage=ShipRecord.Stage.SAILING;s.course=s.course.order(false,2,0,false);
        while(!s.course.arrived())s.course=s.course.tick();
        s.stage=ShipRecord.Stage.ARRIVAL;
        var w=GuestWalk.onRamp(DECK,3,-.5);attach(b,s,6,w);
        check(b.settle(s,CUSTOMER)&&b.coins(CUSTOMER)==3&&!b.settle(s,CUSTOMER),"settlement");
        lifecycle(b,s,6,w);
    }
    private static void lifecycle(VoyageBook b,ShipRecord s,int origin,GuestWalk w){
        for(int t=0;t<100;t++){
            var reload=reload(b);var ramp=reload.visitor.ramp;
            check(ramp!=null&&reload.find(s.id)==null,"visiting disappeared with released ship");
            var ferry=new ShipRecord(7);
            equal(ramp.resume(ferry),w);
            check(!reload.visitor.claimRamp(ferry.crew.guest,new ShipRecord(6))&&
                    reload.visitor.claimRamp(ferry.crew.guest,ferry)&&
                    !reload.visitor.claimRamp(s.crew.guest,ferry),"overlapping ramp owners");
            w=ramp.resume(ferry);
            w.tick(origin==7,origin==6,false,true,false,false,false,false,0);
            if(w.beyondGate(origin)){
                check(abs(w.u())>=5.5&&abs(w.u())<5.6,"late hand-over");
                s.crew.guest.dismiss();
                return;
            }
            b.visitor.ramp=ChandlerRamp.capture(s,origin,w);
        }
        throw new AssertionError("never left gangway");
    }
    private static void onward(){
        var b=fresh();var pier=SailingLane.berth(7);
        var other=new ShipRecord(7);
        check(b.offer(other)&&b.bookPassage(other,CUSTOMER,ShipRecord.Job.HAND,8),"other voyage");
        other.stage=ShipRecord.Stage.SAILING;other.course=other.course.order(false,2,0,false);
        for(boolean canceled:new boolean[]{false,true}){
            for(int n=0;n<=850;n++){
                double x=5.5+n*.01;
                var at=new Vec3(pier.x()+x,GuestWalk.height(x),pier.z()+(canceled?1:-1));
                b.visitor.visit=new ChandlerVisit(new ChandlerWay(at,canceled));
                var copy=reload(b);
                check(copy.visitor.visit!=null&&copy.visitor.visit.way.feet.equals(at)&&copy.visitor.ramp==null&&
                        copy.find(other.id).onDuty()&&!copy.find(other.id).crew.guest.seated(),"pier moved with ship");
                other.course=other.course.tick();footsteps++;
            }
        }
        var bad=new ChandlerRamp(other.id,other.run,7,BOARD,-8,1).write();
        for(double u:new double[]{0,-20,Double.NaN,Double.NEGATIVE_INFINITY,6}){
            bad.putDouble("u",u);check(ChandlerRamp.read(bad)==null,"invalid plank");
        }
    }
    private static void refundOnThreshold()throws Exception{
        // BOARD is already over the rail for a few steps before phase DECK.
        // A refund during those steps must reverse the walk at that point.
        for(int step=0;step<11;step++){
            var b=fresh();var ship=new ShipRecord(7);
            check(b.offer(ship)&&b.bookPassage(ship,CUSTOMER,ShipRecord.Job.PASSAGE,6),"threshold booking");
            var guest=GuestWalk.embark(-4+step*GuestWalk.STEP,1);
            attach(b,ship,7,guest);
            check(guest.aboard()&&guest.phase()==BOARD,"not on the threshold");
            withdraw(b,ship);
            var ramp=reload(b).visitor.ramp;
            check(ramp!=null,"missing refunded step");
            var restored=ramp.resume(new ShipRecord(7));
            equal(restored,guest);
            for(int i=0;i<40&&!restored.beyondGate(7);i++)
                restored.tick(true,false,false,true,false,false,false,false,0);
            check(restored.beyondGate(7),"refund stuck at "+guest.u()+" after rejoin, actual "+restored.u());
        }
    }
    public static void main(String[] args)throws Exception{
        landing();refundOnThreshold();
        home(-13.06,.682);home(-12.75,1);home(-12.79,1.26);onward();
        System.out.printf("CHANDLER_RAMP_OK ledger=%d refunds=%d pierFeet=%d%n",ledgerReads,refunds,footsteps);
    }
}
