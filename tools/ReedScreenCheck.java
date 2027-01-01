package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import java.util.List;
import cn.crownatlas.combat.ArrowForecast;
import cn.crownatlas.combat.ShotLane;
import cn.crownatlas.combat.ShotLane.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;

/** Both national commissions, the two order shapes and a single arrow
 * purse. Simulated casualties use roster snapshots only. */
final class ReedScreenCheck {
    private static final UUID WHO=new UUID(149,1),SHIELD=new UUID(149,2),ARCHER=new UUID(149,3);
    private static int checks,reads;
    private static void expect(boolean ok,String issue){
        if(!ok)throw new AssertionError(issue);
        checks++;
    }
    private static Vec3 road(double metres){
        var p=CoachMotion.route(3,158).at(3,metres);
        return new Vec3(p.x(),Atlas.at((int)p.x(),(int)p.z()).y()+1,p.z());
    }
    private static ReedPatrol roundTrip(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        var r=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        expect(!r.isDirty()&&tag.equals(r.save(new CompoundTag())),"rewrote a patrol on load");
        reads++;return r;
    }
    private static void geometry(){
        for(int d=25;d<=145;d++){
            var at=road(d);
            var post=ReedScreen.line(at,p->p);
            expect(post!=null&&post.screen()&&post.first().x<at.x&&post.second().x>at.x&&
                    post.first().z<at.z&&post.second().z>at.z,"not staggered on opposite verges "+d);
            expect(ReedOrder.read(post.write()).equals(post),"lost posts");
            expect(ReedScreen.line(at,p->p.x<at.x-1?null:p)==null&&
                    ReedScreen.line(at,p->p.x>at.x+.7?p.add(0,1.5,0):p)==null,"crossed gap or ledge");
        }
        expect(ReedScreen.line(road(19),p->p)==null&&
                ReedScreen.line(new Vec3(1109.5,ReedGate.center().getY(),55),p->p)==null&&
                ReedScreen.line(road(95).add(0,0,4),p->p)==null,"blocked handover, gate or wild path");
        var at=road(105);
        var offer=new ReedScreen.Offer(SHIELD,ARCHER,at,100);
        expect(!offer.matches(SHIELD,ARCHER,at,107)&&offer.matches(SHIELD,ARCHER,at,108)&&
                offer.matches(SHIELD,ARCHER,at,300)&&!offer.matches(SHIELD,ARCHER,at,301)&&
                !offer.matches(SHIELD,ARCHER,at.add(1.26,0,0),110)&&
                !offer.matches(WHO,ARCHER,at,110)&&!offer.matches(SHIELD,WHO,at,110),"invalid confirmation");
        var post=ReedScreen.line(at,p->p);
        var foe=post.first().add(-5,0,ReedOrder.GAP);
        expect(post.covers(0,post.first(),foe)&&!post.covers(REAR,post.second(),foe)&&
                ReedPatrolMarch.cover(post,post.second(),foe,8,true)&&
                !ReedPatrolMarch.cover(post,post.second(),foe,8,false)&&
                !ReedPatrolMarch.cover(post,at,foe,8,true)&&
                !ReedPatrolMarch.cover(post,post.second(),foe,0,true),"no shield or false fire authority");
        var archer=post.second();
        var shield=post.first();
        var frame=new Frame(ARCHER,4136,1);
        var from=new Point(archer.x,archer.y+1.5,archer.z);
        var to=new Point(foe.x,foe.y+1.0,foe.z);
        var guard=box(shield);
        var crossing=box(archer.lerp(foe,.4));
        expect(new ShotLane(frame,from,List.of(new Leg(to,true,List.of(guard)))).assess(frame)==Verdict.CLEAR&&
                new ShotLane(frame,from,List.of(new Leg(to,true,List.of(guard,crossing)))).assess(frame)==Verdict.HOLD,
                "rear shot must clear the shield but not a traveller");
    }
    // The road where a seven-metre charge cut across the actual shot.
    // Re-evaluate all 22 draw ticks against the moving attacker's forecast.
    private static void firstVolley(){
        var front=new Vec3(1038.8492,78.8125,38.54355);
        var rear=new Vec3(1045.3492,79.6875,41.24355);
        var post=new ReedOrder(front,rear,true);
        var oldGuard=new Vec3(1035.0134,78.375,39.38076);
        var captain=new Vec3(1042.0992,79.25,36.5);
        var from=new ArrowForecast.Point(rear.x,rear.y+1.5,rear.z);
        var start=new Vec3(1030.5,77.875,41.2);
        var pace=front.subtract(start).normalize().scale(.19);
        var forecast=ArrowForecast.empty();
        boolean blocked=false;
        for(int t=0;t<=22;t++){
            var man=start.add(pace.scale(t));
            if(post.covers(0,front,man))expect(ReedScreen.brace(post,front,man,rear,8),
                    "shield left early on tick "+t);
            var spot=new ArrowForecast.Point(man.x,man.y+1.08,man.z);
            var step=forecast.sample(t,java.util.Optional.of(new ArrowForecast.Sight(WHO,1,spot)),from,1.8);
            forecast=step.after();
            var flight=step.forecast().orElseThrow();
            var frame=new Frame(ARCHER,t,1);
            expect(lane(frame,flight,front,captain)==Verdict.CLEAR,"screen blocked shot "+t);
            blocked|=lane(frame,flight,oldGuard,captain)==Verdict.HOLD;
        }
        expect(blocked,"failed to reproduce charge obstructing the bow");
        var foe=front.add(-5,0,0);
        var two=new ReedOrder(front,front.add(0,0,2*ReedOrder.GAP));
        expect(two.covers(0,front,foe)&&!ReedScreen.brace(two,front,foe,two.second(),8),
                "ordinary shoulder watch lost reach");
        expect(!ReedScreen.brace(post,front,foe,rear,0)&&!ReedScreen.brace(post,front,foe,null,8)&&
                !ReedScreen.brace(post,front,foe,rear.add(1.1,0,0),8),"waited for unavailable archer");
        expect(!ReedScreen.brace(post,front,front.add(-3,0,0),rear,8)&&
                !ReedScreen.brace(post,front.add(-2,0,0),foe,rear,8)&&
                !ReedScreen.brace(post,front,front.add(4,0,0),rear,8),"ignored breach or close attack");
    }
    private static Verdict lane(Frame frame,ArrowForecast.Flight shot,Vec3 shield,Vec3 captain){
        var src=shot.path().get(0);
        var boxes=List.of(box(shield),box(captain));
        var legs=shot.path().stream().skip(1).map(p->new Leg(new Point(p.x(),p.y(),p.z()),true,boxes)).toList();
        return new ShotLane(frame,new Point(src.x(),src.y(),src.z()),legs).assess(frame);
    }
    private static Box box(Vec3 p){
        return new Box(new Point(p.x-.7,p.y-.4,p.z-.7),new Point(p.x+.7,p.y+2.1,p.z+.7));
    }
    private static void service(int side)throws Exception{
        var f=PatrolOrderFixture.prior(WHO,side,300);
        expect(f.step(300+ReedFront.MUSTER+ReedFront.BATTLE,false,0),"truce");
        var at=road(105);
        var a=at.add(3,0,0);var b=at.add(6,0,0);
        var screen=ReedScreen.line(at,p->p);
        var across=ReedPatrolMarch.across(at);
        var old=new ReedOrder(at.subtract(across),at.add(across));
        var plain=new ReedPatrol();
        expect(plain.issue(f,WHO,side,f.batch(),SHIELD,ARCHER,a,b,false)&&
                !plain.direct(f,plain.run(),WHO,REAR,screen)&&
                plain.direct(f,plain.run(),WHO,REAR,old),"plain order");
        var tag=plain.save(new CompoundTag());
        expect(!tag.getCompound("watch").contains("screen")&&
                !roundTrip(tag).order().screen(),"changed old watch");
        tag.put("watch",screen.write());
        expect(roundTrip(tag).locked(),"two swords used a bow order");

        var r=new ReedPatrol();
        expect(r.issue(f,WHO,side,f.batch(),SHIELD,ARCHER,a,b,true),"mixed issue");
        var run=r.run();
        var before=r.save(new CompoundTag());
        expect(ReedScreen.available(r)&&!r.direct(f,run,WHO,0,screen)&&!r.direct(f,run,SHIELD,REAR,screen)&&
                !r.direct(f,ARCHER,WHO,REAR,screen)&&!r.direct(new ReedFront(),run,WHO,REAR,screen)&&
                r.save(new CompoundTag()).equals(before),"wrong authority");
        expect(r.direct(f,run,WHO,REAR,screen)&&!r.direct(f,run,WHO,0,old)&&
                !r.direct(f,run,WHO,REAR,screen)&&!ReedScreen.available(r),"duplicate order");
        var held=r.save(new CompoundTag());
        r=roundTrip(held);
        expect(r.order().equals(screen)&&r.feet(0).equals(a)&&r.feet(REAR).equals(b)&&
                r.run().equals(run)&&r.spent()==0,"forced relocation or duplicated supply");
        var wrong=held.copy();
        wrong.getCompound("watch").remove("screen");
        expect(roundTrip(wrong).locked(),"untagged line");
        wrong=held.copy();wrong.getCompound("watch").putDouble("x1",screen.first().x);
        expect(roundTrip(wrong).locked(),"bent watch");
        var lone=roundTrip(held);
        expect(lone.remember(run,0,a,0,lone.reserve(0))&&!lone.direct(f,run,WHO,0,null)&&
                lone.direct(f,run,WHO,REAR,null)&&!lone.direct(f,run,WHO,REAR,screen)&&
                lone.direct(f,run,WHO,REAR,old),"recall by surviving soldier");
        var hurt=roundTrip(held);
        expect(hurt.direct(f,run,WHO,REAR,null)&&hurt.remember(run,REAR,b,4,hurt.reserve(REAR))&&
                !hurt.direct(f,run,WHO,REAR,screen),"injured rearguard");
        expect(r.direct(f,run,WHO,0,null)&&!r.direct(f,run,WHO,REAR,null)&&
                r.save(new CompoundTag()).equals(before),"recall not neutral");
        expect(r.direct(f,run,WHO,REAR,screen),"repeat post");
        for(int n=1;n<=EscortLedger.QUIVER;n++)expect(r.shot(run,REAR,n),"real quiver");
        r=roundTrip(r.save(new CompoundTag()));
        expect(!r.locked()&&r.arrows()==0&&r.order().screen()&&r.direct(f,run,WHO,REAR,null)&&
                !r.direct(f,run,WHO,REAR,screen)&&r.direct(f,run,WHO,0,old),"empty bow must still allow old watch");
        expect(r.end(run,true)&&r.order()==null&&!r.available(f.batch()),"reissue");
    }
    public static void main(String[] args)throws Exception{
        geometry();firstVolley();service(1);service(2);
        System.out.println("REED_SCREEN_OK sides=2 road=121 reads="+reads+" checks="+checks);
    }
}
