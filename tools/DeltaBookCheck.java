package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.LakeCourse.DECK_Y;
import static java.lang.Math.*;

/** In-memory v5/v6 passenger, departure and refusal tests. No world,
 * chunk edits, cargo or economy fixtures are needed for these checks. */
public final class DeltaBookCheck {
    private static final UUID A=new UUID(81,1),B=new UUID(81,2),ZERO=new UUID(0,0);
    private static final double U=-2.7,V=-6.65;
    private static int checks,reads,rejected,plans,windows;
    private record Leg(boolean cape,boolean up){
        String name(){return cape?"cape":"west";}
        String origin(){return up?(cape?"cape":"west"):(cape?"west":"spindle");}
        int last(){return DeltaCourse.last(cape,up);}
        int mark(){return cape?DeltaCourse.sea(up):DeltaCourse.bridge(up);}
        Leg reverse(){return new Leg(cape,!up);}
        LakeCourse.Pose at(int n){return DeltaCourse.at(cape,up,n);}
        boolean start(LakeLaunch l){return up?l.start(A):l.startDownstream(A);}
        LakeLaunch fresh(){
            return switch(origin()){
                case "west" -> LakeLaunch.freshSouth(DeltaLanding.FERRY_ROOT-.5,DeltaLanding.FERRY_Z+.5);
                case "cape" -> LakeLaunch.freshSouth(DeltaLanding.CAPE_ROOT+1.5,DeltaLanding.CAPE_Z+.5);
                default -> LakeLaunch.freshSouth(SpindleLanding.ROOT+1.5,SpindleLanding.Z+.5);
            };
        }
    }
    private static final Leg[] LEGS={new Leg(false,false),new Leg(true,false),new Leg(true,true),new Leg(false,true)};
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(LakeLaunch l){return l.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag tag)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static LakeLaunch reload(LakeLaunch l)throws IOException{
        var tag=zip(save(l));
        var next=LakeLaunch.readSouth(tag);
        check(!next.locked()&&!next.sailing()&&l.ship().equals(next.ship())&&
                Objects.equals(l.visitor(),next.visitor())&&l.hasFoot()==next.hasFoot()&&
                next.tick()==l.tick()&&next.length()==l.length()&&l.pose().equals(next.pose())&&
                l.atFerry()==next.atFerry()&&l.atCape()==next.atCape()&&l.atSpindle()==next.atSpindle()&&
                l.atVineyard()==next.atVineyard()&&l.delta()==next.delta()&&l.capeward()==next.capeward()&&
                l.longReach()==next.longReach()&&l.upstream()==next.upstream(),"reload changed passage");
        check(LakeLaunch.read(tag).locked(),"White Sail accepted river identity");
        if(l.sailing())tag.putString("state","STOPPED");
        check(tag.equals(save(next)),"reload changed more than sailing latch");
        return next;
    }
    private static void foot(LakeLaunch l,double u){
        var f=l.pose().frame();
        check(l.remember(A,f.wx(u,V),DECK_Y,f.wz(u,V))&&l.hasFoot(),"lost sleeper");
    }
    private static void rejoin(LakeLaunch l){
        var f=l.pose().frame();
        double x=f.wx(U,V),z=f.wz(U,V);
        var spot=l.rejoin(A,x+.02,DECK_Y,z);
        check(spot!=null&&abs(spot.x()-x)<1e-6&&abs(spot.z()-z)<1e-6&&spot.y()==DECK_Y&&
                l.rejoin(B,x,DECK_Y,z)==null&&l.rejoin(A,x+1.1,DECK_Y,z)==null&&
                l.rejoin(A,x,DECK_Y+1,z)==null,"wrong rejoin passenger or position");
    }
    private static void berth(LakeLaunch l,Leg next){
        String name=next.origin();
        check(l.docked()&&l.visitor()==null&&l.pose().equals(next.at(0))&&!l.atVineyard()&&
                l.atFerry()==name.equals("west")&&l.atCape()==name.equals("cape")&&
                l.atSpindle()==name.equals("spindle")&&l.pose().openSide()==(l.atFerry()?1:-1),
                "wrong boarding edge at "+name);
    }
    private static void cast(LakeLaunch l,Leg leg){
        berth(l,leg);foot(l,U);
        var prior=save(l);
        check(!l.startDownstream(null)&&!l.startDownstream(l.ship())&&!l.startDownstream(ZERO)&&
                !l.start(B)&&!l.startDownstream(B)&&!l.startSpindle(A)&&!l.start(A,true)&&
                (!l.atCape()||!l.startDownstream(A))&&save(l).equals(prior),"unavailable departure accepted");
        check(leg.start(l)&&l.tick()==0&&l.delta()&&l.longReach()&&!l.convoy()&&
                l.capeward()==leg.cape&&l.upstream()==leg.up&&l.owns(A)&&l.pose().equals(leg.at(0))&&
                l.length()==leg.last(),"wrong direction or moved on cast");
        var tag=save(l);
        check(tag.getInt("v")==6&&tag.getInt("course")==DeltaCourse.VERSION&&
                tag.getString("leg").equals(leg.name())&&tag.getString("origin").equals(leg.origin())&&
                !tag.contains("wings")&&!tag.contains("diverted"),"wrong v6 departure");
    }
    private static void run(LakeLaunch l,int to){
        check(l.sailing()&&to>=l.tick()&&to<=l.length(),"bad destination");
        for(int i=l.tick();i<to;i++)check(l.advance(A)&&l.tick()==i+1,"failed physical step");
    }
    private static void window(LakeLaunch l,Leg leg){
        int n=l.tick(),end=n<=leg.mark()?leg.mark()-240:leg.last()-360;
        int target=n>=80&&end-n>=900?end:-1;
        check(l.pause(A)&&SpindleRestPlan.target(l)==target,"rest lead or boundary");
        var q=SpindleRestPlan.quote(l,A);
        check(target<0?q==null:q!=null&&q.from()==n&&q.to()==target&&q.skipped()==target-n&&
                q.pose().equals(leg.at(target))&&q.pose().openSide()==0&&q.valid(l,A),"wrong offer");
        check(l.restPlan(B)==null&&!l.resume(B)&&l.resume(A)&&l.restPlan(A)==null&&
                (q==null||!q.valid(l,A)),"wrong passenger or stale quote");
        windows++;
    }
    private static LakeLaunch cross(LakeLaunch l,Leg leg)throws IOException{
        var id=l.ship();cast(l,leg);
        for(int n=0;n<leg.last();n++){
            check(l.sailing()&&l.tick()==n&&l.pose().equals(leg.at(n))&&id.equals(l.ship())&&
                    !l.atVineyard()&&!l.atSpindle()&&!l.atFerry()&&!l.atCape()&&
                    !l.start(A)&&!l.startDownstream(A)&&!l.startSpindle(A)&&!l.advance(B),"wrong active reach");
            if(n==0||n==1||n==leg.mark()||n+1==leg.last()||n%1997==0){
                l=reload(l);rejoin(l);
                check(l.state()==LakeLaunch.State.STOPPED&&!l.recall()&&!l.abandon(A)&&
                        !l.advance(A)&&l.resume(A),"restart overrode manual hold");
            }
            window(l,leg);
            check(l.advance(A),"lost a tick");
        }
        l=reload(l);
        berth(l,leg.reverse());rejoin(l);
        return l;
    }
    private static void through()throws IOException{
        var l=LakeLaunch.freshSouth(true);
        var id=l.ship();var vine=l.pose();
        foot(l,U);
        var alternate=reload(l);
        check(alternate.startDownstream(A)&&alternate.spindle()&&!alternate.delta()&&
                l.startSpindle(A)&&l.longReach()&&!l.delta()&&save(l).equals(save(alternate))&&
                save(l).getInt("v")==5,"Vineyard key changed");
        run(l,l.length());l=reload(l);rejoin(l);
        check(l.atSpindle()&&save(l).getInt("v")==5,"Spindle transfer upgraded too early");
        for(var leg:LEGS)l=cross(l,leg);
        check(l.atSpindle()&&l.ship().equals(id)&&l.start(A)&&l.spindle()&&l.longReach()&&!l.delta()&&
                !l.capeward()&&save(l).getInt("v")==5&&l.pose().equals(SpindleCourse.at(true,0)),"v6 to v5");
        l=reload(l);rejoin(l);
        check(l.resume(A),"resume old course");run(l,l.length());
        check(l.atVineyard()&&l.pose().equals(vine)&&l.ship().equals(id)&&l.clear(A)&&
                l.start(B)&&save(l).getInt("v")==3,"guest handover northbound");
        check(!LakeLaunch.fresh().startDownstream(A)&&!LakeLaunch.freshSouth(false).startDownstream(A),
                "unrelated service jumped to estuary");
    }
    private static void denied(LakeLaunch l,UUID who,SpindleRestPlan q){
        var prior=save(l);boolean dirty=l.isDirty();
        check(!q.valid(l,who)&&l.restFoot(who,q)==null&&!l.rest(who,q)&&
                prior.equals(save(l))&&dirty==l.isDirty(),"stale offer mutated passage");
    }
    private static int sleep(LakeLaunch l,Leg leg)throws IOException{
        int from=l.tick(),to=from<=leg.mark()?leg.mark()-240:leg.last()-360;
        foot(l,U);check(l.pause(A),"anchor");
        var q=SpindleRestPlan.quote(l,A);
        if(to-from<900){
            check(q==null&&l.resume(A),"short section compressed");return 0;
        }
        check(q!=null&&q.to()==to&&q.valid(l,A)&&q.skipped()==to-from,"bad advance");
        denied(l,B,q);denied(reload(l),A,q);
        var wrong=leg.cape?RiverReach.WEST:RiverReach.CAPE;
        denied(l,A,new SpindleRestPlan(l.ship(),A,leg.up,from,to,q.bridge(),q.anchor(),wrong));
        denied(l,A,new SpindleRestPlan(l.ship(),A,leg.up,from,to,q.bridge(),q.anchor()));
        foot(l,U+.2);foot(l,U);denied(l,A,q);
        q=l.restPlan(A);
        check(q!=null&&l.resume(A)&&l.pause(A),"restart at same cursor");denied(l,A,q);
        q=l.restPlan(A);
        var before=save(l);
        var spot=l.restFoot(A,q);
        var f=leg.at(to).frame();
        check(spot!=null&&abs(f.u(spot.x(),spot.z())-U)<1e-6&&abs(f.v(spot.x(),spot.z())-V)<1e-6&&
                spot.y()==DECK_Y&&save(l).equals(before),"nonlocal bed projection");
        check(l.rest(A,q)&&l.tick()==to&&l.state()==LakeLaunch.State.STOPPED&&l.pose().equals(leg.at(to))&&
                !l.docked()&&l.owns(A)&&!l.advance(A)&&!l.startDownstream(A),"rest caused auto departure");
        before.putInt("tick",to);
        check(before.equals(save(l)),"rest changed identity or leg");
        plans++;denied(l,A,q);
        var restored=reload(l);denied(restored,A,q);rejoin(restored);
        check(l.restPlan(A)==null&&l.resume(A),"repeat quote at wake");
        return to-from;
    }
    private static void rest(Leg leg)throws IOException{
        var l=leg.fresh();cast(l,leg);
        run(l,112);
        int a=sleep(l,leg);
        check(l.tick()<leg.mark(),"skipped landmark");
        run(l,leg.mark()+200);
        int b=sleep(l,leg);
        check(l.tick()<=l.length()-360,"skipped arrival");
        run(l,l.length());
        berth(reload(l),leg.reverse());
        System.out.println("DELTA_REST leg="+leg.name()+" up="+leg.up+" sailed="+(leg.last()-a-b)+" compressed="+a+"+"+b);
    }
    private static void recall(LakeLaunch copy,Leg home,UUID ship)throws IOException{
        var l=reload(copy);
        check(l.stop(A)&&!l.hasFoot()&&!l.abandon(B)&&!l.recall()&&l.abandon(A)&&!l.resume(A),"abandon authority");
        l=reload(l);
        check(l.recall()&&l.tick()==0&&!l.hasFoot()&&ship.equals(l.ship())&&!l.recall(),"abandon recall");
        berth(reload(l),home);
    }
    private static void diversion(Leg leg)throws IOException{
        var l=leg.fresh();var ship=l.ship();
        cast(l,leg);run(l,113);
        check(!l.missBerth(A),"early reversal");
        recall(l,leg,ship);
        run(l,l.length()-1);
        var arrival=l.at(l.length());
        check(!l.missBerth(B)&&l.missBerth(A)&&l.owns(A)&&!l.docked()&&!l.sailing()&&
                l.tick()==0&&l.upstream()!=leg.up&&l.capeward()==leg.cape&&l.pose().equals(arrival)&&
                !l.atSpindle()&&!l.atFerry()&&!l.atCape()&&l.restPlan(A)==null,"closed landing reversal");
        l=reload(l);rejoin(l);
        check(save(l).getBoolean("diverted")&&save(l).getString("origin").equals(leg.origin()),"lost departure bank");
        bad(l,t->t.remove("diverted"));
        recall(l,leg,ship);
        check(l.resume(A),"manual return");
        // Waking on the return track must not turn the rejected landing
        // into a new home, even after the old passenger leaves the deck.
        var back=leg.reverse();
        run(l,back.up?back.mark()+200:112);
        var branch=reload(l);
        check(branch.resume(A)&&sleep(branch,back)>0&&save(branch).getBoolean("diverted"),"diverted sleep");
        recall(branch,leg,ship);
        run(l,l.length()-1);
        var both=reload(l);
        check(both.resume(A)&&both.missBerth(A)&&both.pose().equals(leg.at(0))&&!both.docked()&&
                !save(both).contains("diverted"),"both slips closed");
        recall(both,leg,ship);
        check(l.advance(A)&&l.ship().equals(ship),"return to original landing");berth(reload(l),leg);
    }
    private static void bad(LakeLaunch source,Consumer<CompoundTag> edit)throws IOException{
        var raw=save(source);edit.accept(raw);var tag=zip(raw);
        var l=LakeLaunch.readSouth(tag);
        check(l.locked()&&!l.isDirty()&&l.ship()==null&&!l.docked()&&!l.atFerry()&&!l.atCape()&&!l.atSpindle()&&
                !l.start(A)&&!l.startDownstream(A)&&!l.startSpindle(A)&&!l.advance(A)&&!l.missBerth(A)&&
                !l.resume(A)&&!l.stop(A)&&!l.abandon(A)&&!l.recall()&&l.restPlan(A)==null&&
                !l.remember(A,0,DECK_Y,0)&&save(l).equals(raw),"invalid save changed or opened "+raw);
        tag.putInt("foreign",1);save(l).putInt("foreign",2);
        check(save(l).equals(raw),"locked tag aliases input or output");rejected++;
    }
    private static void damaged(Leg leg)throws IOException{
        var l=leg.fresh();cast(l,leg);run(l,113);
        bad(l,t->t.putInt("v",5));bad(l,t->t.putInt("v",7));bad(l,t->t.putLong("v",6));
        bad(l,t->t.putLong("course",DeltaCourse.VERSION));bad(l,t->t.putInt("course",0));
        bad(l,t->t.putInt("wings",3));bad(l,t->t.putBoolean("diverted",true));
        bad(l,t->t.remove("leg"));bad(l,t->t.putString("leg","spindle"));
        bad(l,t->t.putString("leg",leg.cape?"west":"cape"));
        bad(l,t->t.remove("origin"));bad(l,t->t.putString("origin","vineyard"));
        bad(l,t->t.putString("origin",leg.reverse().origin()));
        bad(l,t->t.remove("upstream"));bad(l,t->t.putBoolean("upstream",!leg.up));
        bad(l,t->t.putInt("tick",-1));bad(l,t->t.putInt("tick",l.length()));
        bad(l,t->t.putString("state","BERTH"));bad(l,t->t.remove("visitor"));
        bad(l,t->t.putUUID("visitor",ZERO));bad(l,t->t.putUUID("visitor",l.ship()));
        bad(l,t->t.getCompound("deck").putUUID("who",B));bad(l,t->t.getCompound("deck").putDouble("v",15));
        bad(l,t->t.putString("unexpected","retain this record"));
    }
    public static void main(String...args)throws IOException{
        through();
        for(var leg:LEGS){rest(leg);diversion(leg);damaged(leg);}
        check(plans==9&&windows==44243,"missing offer or timetable");
        System.out.println("DELTA_BOOK_OK checks="+checks+" crossings=4 windows="+windows+
                " compressed="+reads+" rejected="+rejected+" sleeps="+plans+" versions=3,5,6");
    }
}
