package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Timetable and v5 cursor tests, independent of the live hull, chunk
 * clearance checks or world clock. No in-game time or positions are set. */
public final class SpindleRestCheck {
    private static final UUID A=new UUID(78,1),B=new UUID(78,2);
    private static final double U=-1.375,V=1.125,Y=LakeCourse.DECK_Y;
    private static int checks,reads;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(LakeLaunch l){return l.save(new CompoundTag());}
    private static LakeLaunch reload(LakeLaunch l)throws IOException{
        var bytes=new ByteArrayOutputStream();var t=save(l);
        NbtIo.writeCompressed(t,bytes);reads++;
        var raw=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        var next=l.river()?LakeLaunch.readSouth(raw):LakeLaunch.read(raw);
        if(l.sailing())t.putString("state","STOPPED");
        check(!next.locked()&&!next.sailing()&&t.equals(save(next)),"persistent clock changed");
        return next;
    }
    private static void walk(LakeLaunch l,double u){
        var frame=l.pose().frame();
        check(l.remember(A,frame.wx(u,V),Y,frame.wz(u,V)),"lost deck");
    }
    private static void run(LakeLaunch l,int to){
        check(l.sailing()&&l.tick()<=to&&to<=l.length(),"wrong destination");
        for(int n=l.tick();n<to;n++)
            check(l.advance(A)&&l.tick()==n+1,"failed single physical step");
    }
    private static LakeLaunch start(boolean up){
        var l=up?LakeLaunch.freshSouth(SpindleLanding.X+.5,SpindleLanding.Z+.5):LakeLaunch.freshSouth(true);
        check(l.docked()&&l.restPlan(A)==null&&(up?l.start(A):l.startSpindle(A))&&
                l.spindle()&&l.upstream()==up,"wrong departure");
        return l;
    }
    private static void windows(boolean up){
        int first=SpindleCourse.bridge(up,0),second=SpindleCourse.bridge(up,1),last=SpindleCourse.last(up);
        for(int n=-1;n<=last+1;n++){
            int limit=n<=first?first-240:n<=second?second-240:last-360;
            int to=SpindleRestPlan.target(up,n);
            check(to==(n>=80&&limit-n>=900?limit:-1),"invalid stop window");
            if(to<0)continue;
            check(to<last&&to-n>=900&&SpindleCourse.at(up,to).openSide()==0&&
                    !(n<=first&&to>=first)&&!(n<=second&&to>=second),"skipped arch or berth");
        }
        check(SpindleRestPlan.target(up,Integer.MIN_VALUE)==-1&&
                SpindleRestPlan.target(up,Integer.MAX_VALUE)==-1,"cursor overflow");
        check(SpindleRestPlan.target(up,second-1140)==second-240&&
                SpindleRestPlan.target(up,second-1139)==-1&&SpindleRestPlan.target(up,second)==-1,
                "exact 900 tick and arch boundary");
    }
    private static void denied(LakeLaunch l,UUID who,SpindleRestPlan plan){
        var t=save(l);var dirty=l.isDirty();
        check((plan==null||!plan.valid(l,who))&&l.restFoot(who,plan)==null&&!l.rest(who,plan)&&
                t.equals(save(l))&&dirty==l.isDirty(),"rejected request mutated boat");
    }
    private static void older(SpindleRestPlan old)throws IOException{
        for(int v=1;v<=4;v++){
            var boat=v<=2?LakeLaunch.fresh():LakeLaunch.freshSouth(false);
            check(boat.start(A,v%2==0),"old launch");
            run(boat,100);walk(boat,U);
            var paused=reload(boat);
            check(save(paused).getInt("v")==v&&paused.hasFoot()&&paused.owns(A)&&paused.restPlan(A)==null,
                    "sleep offered on older trip");
            denied(paused,A,old);
            check(paused.resume(A)&&paused.advance(A)&&paused.tick()==101,"legacy clock stalled");
        }
        var bad=new CompoundTag();bad.putInt("v",6);
        var boat=LakeLaunch.readSouth(bad);
        check(boat.locked()&&boat.restPlan(A)==null,"unknown launch accepted");
        denied(boat,A,old);
    }
    private static void authorization()throws IOException{
        check(SpindleRestPlan.quote(null,A)==null,"missing boat");
        var l=start(false);run(l,79);walk(l,U);
        check(l.pause(A)&&l.restPlan(A)==null&&l.resume(A)&&l.advance(A),"too close to quay");
        walk(l,U);
        check(l.restPlan(A)==null&&l.pause(A),"moving rest");
        l=reload(l);
        var q=l.restPlan(A);
        check(q!=null&&q.from()==80&&q.bridge()==0&&q.valid(l,A)&&!l.isDirty(),"80 should be eligible");
        check(l.restPlan(null)==null&&l.restPlan(B)==null&&l.restPlan(l.ship())==null,"wrong passenger");
        older(q);
        denied(l,A,null);denied(l,B,q);denied(l,null,q);
        denied(l,A,new SpindleRestPlan(B,A,false,q.from(),q.to(),0,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),B,false,q.from(),q.to(),0,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),A,true,q.from(),q.to(),0,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),A,false,81,q.to(),0,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),A,false,80,q.to(),1,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),A,false,80,l.length(),-1,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),A,false,80,SpindleCourse.bridge(false,1)-240,1,q.anchor()));
        denied(l,A,new SpindleRestPlan(l.ship(),A,false,80,q.to(),0,new Object()));
        var other=start(false);run(other,80);walk(other,U);
        check(other.pause(A)&&other.restPlan(A)!=null,"other boat");
        denied(other,A,q);denied(reload(l),A,q);
        walk(l,U);
        check(q.valid(l,A)&&!l.isDirty(),"stationary waiting expired offer");
        walk(l,.5);denied(l,A,q);
        walk(l,U);denied(l,A,q);
        q=l.restPlan(A);
        check(q!=null&&l.resume(A),"resume offered trip");
        denied(l,A,q);
        check(l.pause(A),"pause same cursor");denied(l,A,q);
        q=l.restPlan(A);
        check(q!=null&&l.clear(A)&&l.restPlan(A)==null,"walked off the deck");
        denied(l,A,q);walk(l,U);denied(l,A,q);
        q=l.restPlan(A);
        check(q!=null&&l.stop(A)&&l.restPlan(A)==null,"swimmer");
        denied(l,A,q);
        check(l.abandon(A)&&l.recall()&&l.atVineyard(),"missing home quay");
        denied(l,A,q);
        check(l.startSpindle(A),"new voyage");
        run(l,80);walk(l,U);check(l.pause(A),"second voyage same time");denied(l,A,q);
    }
    private static LakeLaunch rest(LakeLaunch l,int bridge)throws IOException{
        walk(l,U);
        check(l.pause(A),"anchor before choosing rest");
        l=reload(l);
        var before=save(l);
        var plan=SpindleRestPlan.quote(l,A);
        int to=bridge<0?l.length()-360:SpindleCourse.bridge(l.upstream(),bridge)-240;
        check(plan!=null&&plan.ship().equals(l.ship())&&plan.who().equals(A)&&plan.upstream()==l.upstream()&&
                plan.from()==l.tick()&&plan.to()==to&&plan.skipped()==to-l.tick()&&plan.skipped()>=900&&
                plan.bridge()==bridge&&plan.pose().equals(l.at(to)),"wrong rest preview");
        var foot=l.restFoot(A,plan);
        var frame=plan.pose().frame();
        check(foot!=null&&Math.abs(frame.u(foot.x(),foot.z())-U)<1e-7&&
                Math.abs(frame.v(foot.x(),foot.z())-V)<1e-7&&foot.y()==Y&&
                save(l).equals(before)&&!l.isDirty(),"preview moved passenger");
        var prior=l.pose().frame();
        check(l.rest(A,plan)&&l.isDirty()&&l.tick()==to&&l.pose().equals(plan.pose())&&
                l.state()==LakeLaunch.State.STOPPED&&l.owns(A)&&!l.docked()&&!l.advance(A)&&
                !l.start(A)&&!l.startSpindle(A)&&!l.resume(B),"rest failed or arrived");
        before.putInt("tick",to);
        check(before.getInt("v")==5&&before.equals(save(l)),"mutated more than cursor");
        denied(l,A,plan);
        l=reload(l);denied(l,A,plan);
        check(l.rejoin(A,foot.x(),foot.y(),foot.z()).equals(foot)&&l.rejoin(B,foot.x(),foot.y(),foot.z())==null&&
                l.rejoin(A,prior.wx(U,V),Y,prior.wz(U,V))==null,"reached back for a distant passenger");
        check(l.restPlan(A)==null&&l.resume(A)&&l.advance(A)&&l.tick()==to+1,"no single-step wake-up");
        return l;
    }
    private static void traverse(boolean up)throws IOException{
        var l=start(up);var id=l.ship();
        int first=SpindleCourse.bridge(up,0),second=SpindleCourse.bridge(up,1);
        int sailed=112,skipped=0;
        run(l,112);
        if(up){
            walk(l,U);
            check(l.pause(A)&&l.restPlan(A)==null&&l.resume(A),"skip short first arch");
        }else{
            int prior=l.tick();l=rest(l,0);skipped+=l.tick()-prior-1;sailed++;
        }
        int n=first+200;
        sailed+=n-l.tick();run(l,n);
        int prior=l.tick();l=rest(l,1);skipped+=l.tick()-prior-1;sailed++;
        n=second+200;
        sailed+=n-l.tick();run(l,n);
        if(up){
            prior=l.tick();l=rest(l,-1);skipped+=l.tick()-prior-1;sailed++;
        }else{
            walk(l,U);
            check(l.pause(A)&&l.restPlan(A)==null&&l.resume(A),"short approach should remain physical");
        }
        sailed+=l.length()-l.tick();run(l,l.length());
        l=reload(l);
        check(l.ship().equals(id)&&l.docked()&&l.visitor()==null&&l.atSpindle()!=up&&l.atVineyard()==up&&
                l.restPlan(A)==null&&sailed+skipped==l.length()&&sailed>360,"incomplete physical arrival");
        System.out.println("SPINDLE_REST_ROUTE up="+up+" sailed="+sailed+" compressed="+skipped+" last="+l.tick());
    }
    private static void turnBack()throws IOException{
        var l=start(false);
        run(l,112);walk(l,U);check(l.pause(A),"stop for old offer");
        var outbound=l.restPlan(A);
        check(outbound!=null&&l.resume(A),"continue instead");
        run(l,l.length()-1);check(l.missBerth(A)&&l.upstream()&&l.tick()==0&&l.restPlan(A)==null,
                "missed berth granted rest at pier");
        denied(l,A,outbound);
        check(l.resume(A),"departure after refusal");
        run(l,SpindleCourse.bridge(true,0)+200);
        l=rest(l,1);
        check(save(l).getBoolean("diverted")&&l.stop(A)&&l.abandon(A)&&l.recall()&&l.atVineyard(),
                "rest redirected abandoned vessel");
    }
    public static void main(String[] args)throws IOException{
        windows(false);windows(true);authorization();traverse(false);traverse(true);turnBack();
        System.out.println("SPINDLE_REST_OK checks="+checks+" reads="+reads+" version=5");
    }
}
