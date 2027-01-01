package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Both transfer landings can have three independent timetables nearby.
 * Nothing learned on the inland passage grants a ticket on another boat. */
public final class LakeSpanBookCheck {
    private static final UUID A=new UUID(87,11),B=new UUID(87,12);
    private static int checks,reads,rejects;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        checks++;
    }
    private static CompoundTag save(LakeLaunch l){return l.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag tag)throws IOException{
        var mem=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,mem);
        return NbtIo.readCompressed(new ByteArrayInputStream(mem.toByteArray()));
    }
    private static LakeLaunch reload(LakeLaunch l)throws IOException{
        var raw=save(l);
        var m=LakeLaunch.readSpan(zip(raw));reads++;
        check(m.span()&&!m.river()&&!m.locked()&&!m.convoy()&&m.ship().equals(l.ship())&&
                m.tick()==l.tick()&&m.pose().equals(l.pose())&&m.upstream()==l.upstream()&&
                m.hasFoot()==l.hasFoot()&&m.owns(A)==l.owns(A)&&!m.sailing(),"reload");
        if(l.sailing())raw.putString("state","STOPPED");
        check(raw.equals(save(m)),"round trip changed fields");
        return m;
    }
    private static void reject(CompoundTag tag,Consumer<CompoundTag> f){
        var bad=tag.copy();f.accept(bad);
        var l=LakeLaunch.readSpan(bad);
        check(l.locked()&&!l.docked()&&!l.idlePacket()&&!l.start(A)&&!l.advance(A)&&
                !l.pause(A)&&!l.resume(A)&&!l.recall()&&bad.equals(save(l)),"accepted "+bad);
        rejects++;
    }
    private static void footprint(LakeLaunch l){
        var frame=l.pose().frame();
        check(l.remember(A,frame.wx(-.75,2.25),LakeCourse.DECK_Y,frame.wz(-.75,2.25)),"feet");
    }
    private static void sail(boolean bay)throws IOException{
        var from=bay?PacketPier.POINT:PacketPier.HARBOR;
        var to=bay?PacketPier.HARBOR:PacketPier.POINT;
        var l=reload(LakeLaunch.freshSpan(bay));
        var id=l.ship();
        var original=save(l);
        check(PacketPier.berth(l)==from&&l.atSpanBay()==bay&&l.idlePacket()&&l.longReach(),"first berth");
        check(LakeLaunch.read(original).locked()&&LakeLaunch.readSouth(original).locked(),"alien timetable");
        reject(original,t->t.putInt("course",0));
        reject(original,t->t.putInt("v",6));
        reject(original,t->t.putInt("tick",2));
        reject(original,t->t.putString("leg","vine"));
        reject(original,t->t.remove("upstream"));
        reject(original,t->t.putString("origin","west"));
        reject(original,t->t.putBoolean("wings",true));
        reject(original,t->t.putUUID("visitor",A));
        reject(original,t->t.putUUID("ship",new UUID(0,0)));
        reject(original,t->t.putUUID("unexpected",B));
        check(!l.startDownstream(A)&&!l.startSpindle(A)&&!l.start(A,true)&&!l.start(id)&&
                !l.start(null)&&original.equals(save(l)),"foreign controls");
        var token=l.pierToken();
        var run=to.from(from);
        check(run!=null&&run.last()==RiverReach.SPAN&&run.ticks()==l.length()&&run.up()==bay,"schedule");
        for(var other:PacketPier.values())if(!other.span()){
            check(other.from(from)==null&&from.from(other)==null&&
                    !l.callEmpty(token,other,run),"crossed services");
        }
        var preview=l.previewEmpty(token,to,run);
        check(preview!=null&&preview.ship().equals(id)&&preview.pose().equals(run.landing())&&
                PacketPier.berth(preview)==to&&original.equals(save(l)),"quote changed location");
        footprint(l);
        check(!l.callEmpty(token,to,run)&&!l.start(B)&&l.start(A)&&!l.advance(B)&&!l.missBerth(A),"deck rights");
        int steps=0;
        while(SpindleRestPlan.target(l)<0&&steps++<1200)check(l.advance(A),"approach bunk");
        check(l.pause(A)&&!l.resume(B),"pause");
        var plan=l.restPlan(A);
        check(plan!=null&&l.restPlan(B)==null&&!l.rest(B,plan),"rest quote");
        l=reload(l);
        check(!l.rest(A,plan),"quoted before reload");
        plan=l.restPlan(A);
        var foot=l.restFoot(A,plan);
        check(foot!=null&&l.rest(A,plan)&&!l.rest(A,plan)&&l.tick()==plan.to(),"rest twice");
        check(l.rejoin(A,foot.x(),foot.y(),foot.z())!=null&&l.rejoin(B,foot.x(),foot.y(),foot.z())==null&&
                l.rejoin(A,foot.x()+4,foot.y(),foot.z())==null,"rejoin");
        check(l.resume(A),"wake");
        l=reload(l);
        check(l.resume(A),"pause on crash");
        while(l.tick()+1<l.length())check(l.advance(A)&&!l.docked(),"early berth");
        check(SpindleRestPlan.target(l)<0&&!l.missBerth(B),"last approach");
        var diverted=LakeLaunch.readSpan(save(l));
        check(diverted.resume(A)&&diverted.missBerth(A)&&diverted.upstream()!=bay&&
                diverted.tick()==0&&!diverted.docked(),"closed gangway");
        diverted=reload(diverted);
        check(!diverted.abandon(A)&&diverted.stop(A)&&diverted.abandon(A)&&diverted.recall()&&
                PacketPier.berth(diverted)==from&&original.equals(save(diverted)),"recall skipped to wrong bank");
        check(l.advance(A)&&!l.advance(A)&&l.docked()&&!l.owns(A)&&PacketPier.berth(l)==to,"landing");
        l=reload(l);
        check(!l.idlePacket()&&l.clear(A)&&l.idlePacket(),"foot remains until leaving");
        check(l.start(A)&&l.upstream()!=bay&&l.tick()==0,"turnround");
        while(l.sailing())check(l.advance(A),"return");
        check(PacketPier.berth(l)==from&&l.ship().equals(id),"same hull returns");
        check(!l.callEmpty(token,to,run),"stale token reused");
        token=l.pierToken();
        check(l.callEmpty(token,to,run)&&!l.callEmpty(token,to,run)&&PacketPier.berth(reload(l))==to,"empty crossing");
        check(l.callEmpty(l.pierToken(),from,from.from(to))&&PacketPier.berth(reload(l))==from,"empty return");
    }
    public static void main(String[] args)throws Exception{
        sail(false);sail(true);
        reject(save(LakeLaunch.fresh()),t->{});
        reject(save(LakeLaunch.freshSouth(false)),t->{});
        check(LakeLaunch.readSpan(null).locked(),"bad file");
        System.out.println("LAKE_SPAN_BOOK_OK checks="+checks+" reads="+reads+" rejected="+rejects+" trips=4");
    }
}
