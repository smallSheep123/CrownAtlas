package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;

/** Patrol orders must not issue men, earn promotion, or grant a second life. */
final class ReedAdvanceCheck {
    private static final UUID WHO=new UUID(168,1),FIRST=new UUID(168,2),LAST=new UUID(168,3);
    private static int checks,reads,steps;
    private static void need(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static ReedPatrol reload(CompoundTag raw)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(raw,bytes);
        var c=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        need(!c.isDirty()&&raw.equals(c.save(new CompoundTag())),"changed history");
        reads++;return c;
    }
    private static Vec3 road(int d){
        var p=CoachMotion.route(3,158).at(3,d);
        return new Vec3(p.x(),Atlas.at((int)p.x(),(int)p.z()).y()+1,p.z());
    }
    private static void walk(ReedOrder post,int d){
        // A constant stride only exercises steering. Actual foot contact,
        // obstruction checks and combat are observed in the client survey.
        var pair=new Vec3[]{road(d+3),road(d+6)};
        for(int t=0;t<620;t++){
            if(ReedAdvance.formed(post,pair[0],pair[1])){
                need(t>120,"skipped terrain");return;
            }
            var next=pair.clone();
            for(int i=0;i<2;i++){
                var point=ReedAdvance.step(post,i,pair[i],pair[1-i]);
                var v=point.subtract(pair[i]).multiply(1,0,1);
                need(v.length()<2.4&&point.x<=pair[i].x&&ReedPatrolMarch.path(point),"shortcut or off-road");
                if(v.length()>=.32){
                    var foot=pair[i].add(v.normalize().scale(.19));
                    next[i]=new Vec3(foot.x,Atlas.at((int)foot.x,(int)foot.z).y()+1,foot.z);
                }
            }
            need(next[0].distanceToSqr(next[1])>1,"crossed files");
            pair=next;steps++;
        }
        throw new AssertionError("unreachable end from "+d);
    }
    private static void geometry(){
        var goal=ReedAdvance.goal(v->v);
        need(ReedAdvance.destination(goal)&&goal.first().distanceTo(road(74))<1.4&&
                goal.second().distanceTo(road(74))<1.4,"shoulders");
        need(ReedAdvance.goal(v->null)==null&&ReedAdvance.goal(v->v.add(0,3,0))==null,"unloaded or blocked");
        need(!ReedAdvance.lane(road(159))&&!ReedAdvance.lane(road(109))&&
                !ReedAdvance.lane(road(135).add(0,0,5))&&!ReedAdvance.lane(null),"third-party road");
        var waiting=road(124).add(0,0,-ReedOrder.GAP);
        need(ReedAdvance.step(goal,0,waiting,road(129)).x==waiting.x,"abandoned blocked partner");
        for(int d=115;d<=145;d++){
            need(ReedAdvance.lane(road(d)),"missing local offer "+d);
            walk(goal,d);
        }
    }
    private static void test(int side)throws IOException{
        var front=PatrolOrderFixture.prior(WHO,side,300);
        need(front.step(300+ReedFront.MUSTER+ReedFront.BATTLE,false,0),"truce");
        var a=road(143);var b=road(146);
        var goal=ReedAdvance.goal(v->v);
        var spot=road(140);
        var gap=ReedPatrolMarch.across(spot);
        var old=new ReedOrder(spot.subtract(gap),spot.add(gap));
        var mixed=new ReedPatrol();
        need(mixed.issue(front,WHO,side,front.batch(),FIRST,LAST,a,b,true)&&
                !mixed.advance(front,mixed.run(),WHO,0,goal),"used a mixed detachment");
        var r=new ReedPatrol();
        need(r.issue(front,WHO,side,front.batch(),FIRST,LAST,a,b),"take patrol");
        var run=r.run();
        var original=r.save(new CompoundTag());
        need(!original.contains("advance")&&!reload(original).advancing(),"old save");
        need(!r.advance(front,WHO,WHO,0,goal)&&!r.advance(front,run,FIRST,0,goal)&&
                !r.advance(front,run,WHO,BANDIT,goal)&&!r.advance(new ReedFront(),run,WHO,0,goal)&&
                !r.advance(front,run,WHO,0,old)&&original.equals(r.save(new CompoundTag())),"wrong authority or destination");
        need(r.advance(front,run,WHO,side-1,goal)&&!r.advance(front,run,WHO,0,goal)&&
                !r.direct(front,run,WHO,0,old)&&!r.post(run),"duplicate order or instant arrival");
        var pending=r.save(new CompoundTag());
        var bad=pending.copy();bad.put("watch",old.write());
        need(reload(bad).locked(),"moved target");
        bad=pending.copy();bad.remove("watch");
        need(reload(bad).locked(),"missing target");
        bad=pending.copy();bad.putInt("bowShots",0);
        need(reload(bad).locked(),"swapped infantry");
        var aborted=reload(pending);
        need(aborted.direct(front,run,WHO,0,null)&&!aborted.advancing()&&
                original.equals(aborted.save(new CompoundTag())),"recall changed commission");
        for(int hp:new int[]{0,4}){
            var hurt=reload(pending);
            need(hurt.remember(run,1,b,hp,hurt.reserve(1))&&!hurt.advancing()&&hurt.order()==null&&
                    !hurt.advance(front,run,WHO,0,goal)&&!hurt.remember(run,1,b,20,hurt.reserve(1))&&
                    !reload(hurt.save(new CompoundTag())).locked(),"injury or revival");
        }
        need(r.remember(run,0,road(98),16,r.reserve(0))&&r.remember(run,1,road(100),18,r.reserve(1)),"advance");
        r=reload(r.save(new CompoundTag()));
        need(r.advancing()&&r.order().equals(goal)&&r.run().equals(run)&&r.hp(0)==16&&r.hp(1)==18&&
                r.feet(0).equals(road(98))&&r.feet(1).equals(road(100)),"changed walking party");
        need(r.remember(run,BANDIT,road(81),0,r.reserve(BANDIT))&&
                r.remember(run,0,goal.first(),16,r.reserve(0))&&!r.post(run)&&
                r.remember(run,1,goal.second(),18,r.reserve(1))&&!r.post(FIRST)&&r.post(run)&&!r.post(run),
                "did not reform on both shoulders");
        r=reload(r.save(new CompoundTag()));
        need(!r.advancing()&&r.order().equals(goal)&&r.hp(BANDIT)==0&&
                r.direct(front,run,WHO,1,null)&&!r.advance(front,run,WHO,1,goal)&&r.end(run,true)&&
                !r.available(front.batch())&&front.service(WHO,side).merit()==2,"reissued, rearmed or paid");
    }
    public static void main(String[] args)throws Exception{
        geometry();test(1);test(2);
        System.out.println("REED_ADVANCE_OK sides=2 starts=31 steps="+steps+" reads="+reads+" checks="+checks);
    }
}
