package cn.crownatlas;

import cn.crownatlas.combat.Duelist;
import cn.crownatlas.combat.Duelist.*;
import net.minecraft.nbt.CompoundTag;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import static cn.crownatlas.OffingCourseCheck.*;
import static java.lang.Math.*;

/** Restores from actual paused ShipRecord tags, without opening a world.
 * Compare every subsequent chase tick with an uninterrupted twin, including
 * a moving helm, cast, climb and elapsed boarding time. The hand-authored
 * combat inputs are legal snapshots, not a simulation of player damage. */
public final class RaidResumeCheck {
    private static final UUID PLAYER=new UUID(18,101);
    private static int saved,bad,stepsSaved,duels,manual,delayed,ages;
    private static boolean damaged;
    private static int broken;
    private static RaidFight.State combat(long now,int steps,int side){
        if(steps<64)return null;
        int age=steps-64;
        long t=now-age;
        var pose=age<40?Pose.OPEN:Pose.GUARD;
        var cue=new Cue(PLAYER,pose,age<40?0:1);
        var m=new Memory(cue,age<40?t:t+40,t,-1,true);
        var brain=new Duelist(now,Optional.of(m),age<32?0:t+55);
        int wind=age>=32&&age<50?50-age:0;
        int opening=age>=50?max(0,74-age):0;
        int rest=age<50?max(0,12-age):max(0,60-age);
        long guard=age<43?-100:t+43,hit=age<86?-100:t+86;
        return new RaidFight.State(side*(3-min(.8,age*.03)),RaidLadderPath.FORE,wind,
                opening,age>=50?1:0,age>=86?2:0,age>=140?2:0,age<32?80:60,
                rest,guard,guard,hit,age<41?0:-179.3f,brain,-100);
    }
    private static void corrupt(ShipRecord v,CompoundTag original,Consumer<CompoundTag> mutation){
        var changed=original.copy();
        mutation.accept(changed.getCompound("intercept"));
        check(RaidResume.read(v,changed)==null,"forged checkpoint accepted #"+bad);
        bad++;
    }
    private static void corruptions(ShipRecord v,CompoundTag original,RaidResume frame){
        var empty=original.copy();empty.remove("intercept");
        check(RaidResume.read(v,empty)==null,"missing checkpoint");
        for(var key:original.getCompound("intercept").getAllKeys())
            corrupt(v,original,t->t.remove(key));
        for(var key:original.getCompound("intercept").getCompound("duel").getAllKeys())
            corrupt(v,original,t->t.getCompound("duel").remove(key));
        corrupt(v,original,t->t.putUUID("owner",new UUID(1,2)));
        corrupt(v,original,t->t.putUUID("hull",new UUID(1,2)));
        corrupt(v,original,t->t.putLong("run",v.run+1));
        corrupt(v,original,t->t.putLong("clock",v.sailingTicks+1));
        corrupt(v,original,t->t.putLong("started",v.sailingTicks));
        corrupt(v,original,t->t.putDouble("x",v.course.x()+.001));
        corrupt(v,original,t->t.putDouble("trim",Double.NaN));
        corrupt(v,original,t->t.putDouble("origin",Double.POSITIVE_INFINITY));
        corrupt(v,original,t->t.putDouble("boatX",v.course.x()));
        corrupt(v,original,t->t.putFloat("yaw",Float.NaN));
        corrupt(v,original,t->t.putFloat("boatYaw",Float.NaN));
        corrupt(v,original,t->t.putFloat("helm",1.2f));
        corrupt(v,original,t->t.putInt("elapsed",Integer.MAX_VALUE));
        corrupt(v,original,t->t.putInt("steps",390));
        corrupt(v,original,t->t.putInt("sprint",31000));
        corrupt(v,original,t->t.putInt("side",Integer.MIN_VALUE));
        corrupt(v,original,t->t.putInt("waiting",121));
        corrupt(v,original,t->t.putInt("hook",0));
        corrupt(v,original,t->t.putString("job","PILOT"));
        corrupt(v,original,t->t.putInt("cargo",7));
        corrupt(v,original,t->t.putByte("steps",(byte)64));
        corrupt(v,original,t->t.getCompound("duel").putDouble("u",Double.NaN));
        corrupt(v,original,t->t.getCompound("duel").putDouble("v",31));
        corrupt(v,original,t->t.getCompound("duel").putInt("wounds",3));
        corrupt(v,original,t->t.getCompound("duel").putInt("hits",3));
        corrupt(v,original,t->t.getCompound("duel").putInt("windup",19));
        corrupt(v,original,t->t.getCompound("duel").putInt("breath",-1));
        corrupt(v,original,t->t.getCompound("duel").putLong("press",Long.MAX_VALUE));
        corrupt(v,original,t->t.getCompound("duel").putLong("tick",v.sailingTicks-1));
        corrupt(v,original,t->t.getCompound("duel").putString("pose","MISSING"));
        check(!frame.attached(v,0,0),"first trip");
        var forged=original.copy();forged.getCompound("intercept").putInt("company",frame.company()%3+1);
        var second=RaidResume.read(v,forged);
        check(second==null||!second.attached(v,1,0),"rerolled company");
        v.sailingTicks++;
        check(RaidResume.read(v,original)==null&&!frame.attached(v,1,0),"old frame");
        v.sailingTicks--;
        v.raidState=4;
        check(RaidResume.read(v,original)==null&&!frame.attached(v,1,0),"paid frame");
        v.raidState=1;
        check(RaidResume.read(v,original).equals(frame),"corruption changed original");
    }
    private static void same(OffingCourse a,OffingCourse b){
        check(a.mark().equals(b.mark())&&a.pose().equals(b.pose())&&a.result()==b.result()&&
                a.handoff()==b.handoff()&&a.hanging()==b.hanging()&&a.hook()==b.hook()&&
                a.turnWindow()==b.turnWindow()&&a.beamTick()==b.beamTick(),"timeline diverged");
    }
    private static void watch(ShipRecord v,RaidResume original){
        var d=original.duel();
        for(int age:new int[]{0,6,7,18,44}){
            var contact=new RaidFight.State(d.u(),d.v(),0,max(0,18-age),d.parries(),d.hits(),d.wounds(),
                    d.breath(),max(0,10-age),d.guard(),d.press(),d.hit(),d.locked(),d.brain(),v.sailingTicks-age);
            var frame=new RaidResume(original.owner(),v.id,v.run,v.sailingTicks,v.job,v.load,original.company(),
                    original.steps(),original.yaw(),original.motion(),original.mark(),contact);
            var tag=v.write();
            for(int retry=0;retry<3;retry++){
                frame.write(tag);
                check(tag.getCompound("intercept").getInt("format")==2,"spent blade version");
                frame=RaidResume.read(v,tag);
                check(frame!=null&&frame.attached(v,1,0)&&frame.fight().state().equals(contact)&&
                        frame.fight().disarmed(v.sailingTicks)==(age>=7),"rearmed on reload");
                broken++;
            }
            if(broken==3){
                corrupt(v,tag,t->t.getCompound("duel").remove("covered"));
                corrupt(v,tag,t->t.getCompound("duel").putLong("covered",v.sailingTicks+1));
                corrupt(v,tag,t->t.getCompound("duel").putLong("covered",v.sailingTicks-146));
                corrupt(v,tag,t->t.getCompound("duel").putInt("covered",(int)v.sailingTicks));
                corrupt(v,tag,t->t.putInt("format",1));
            }
        }
    }
    private static void test(VesselCourse start,long pre,int side,int wind,int action){
        var v=new ShipRecord(start.from());
        v.commission(PLAYER,action==0?ShipRecord.Job.HAND:ShipRecord.Job.CAPTAIN,start.to());
        v.stage=ShipRecord.Stage.SAILING;v.course=start;v.load=action==0?6:1;
        v.raidState=1;v.sailingTicks=pre;
        var a=pursuit(start,side,wind);
        var b=pursuit(start,side,wind);
        int company=1+floorMod(Objects.hash(v.id,v.run,v.customer,1L,OffingCourse.station(start.from(),start.to()))/11,3);
        int steps=0;
        for(int i=0;i<1100;i++){
            same(a,b);
            if(action!=0&&i==238){a.ordered();b.ordered();v.course=v.course.order(true,2,0,false);}
            if(action!=0&&i==240){a.ordered();b.ordered();v.course=v.course.order(true,2,side,false);}
            if(action==1&&i==292){a.ordered();b.ordered();v.course=v.course.order(false,2,0,false);}
            boolean sample=i==0||i==1||i%37==0||i==238||i==240||i==291||i==292||
                    abs(i-b.beamTick())<=2||i>=b.beamTick()&&steps<=89||steps==210||steps==389;
            if(sample){
                var fight=combat(v.sailingTicks,steps,side);
                var frame=RaidResume.capture(v,b,company,steps,side*124.5f,RaidFight.restore(fight));
                check(frame!=null,"missing contact");
                var tag=v.write();frame.write(tag);
                var fresh=new ShipRecord(tag);
                check(fresh.course.anchor()&&fresh.course.speed()==0&&fresh.load==v.load,"anchor");
                check(RaidResume.capture(fresh,b,company,steps,0,RaidFight.restore(fight))==null,"anchor replaced active");
                var read=RaidResume.read(fresh,tag);
                if(read==null)throw new AssertionError("unreadable "+start.from()+"->"+start.to()+
                        " side="+side+" t="+i+" steps="+steps+" action="+action+" data="+frame);
                check(read.equals(frame)&&read.attached(fresh,1,0),"owner/time binding");
                check(Objects.equals(read.fight().state(),fight),"combat state reset");
                var twice=new CompoundTag();read.write(twice);
                check(twice.getCompound("intercept").equals(tag.getCompound("intercept")),"reload during grace");
                if(!damaged&&steps==210){corruptions(fresh,tag,read);damaged=true;}
                if(steps==210)watch(fresh,read);
                b=read.course();same(a,b);
                check(v.course.equals(read.motion()),"pilot was reset");
                saved++;
                if(steps>0)stepsSaved++;
                if(fight!=null)duels++;
                if(v.course.manual())manual++;
                if(frame.mark().waiting()>0)delayed++;
                if(b.zone()>=0)ages++;
            }
            if(steps==389)return;
            if(a.handoff()){a.holdForClimb();b.holdForClimb();}
            v.course=v.course.tick();v.sailingTicks++;
            double deck=HookCast.v(floorMod(start.from()+wind,3));
            check(a.advance(v.course,true,deck,OPEN)&&b.advance(v.course,true,deck,OPEN),"contact cancelled");
            if(a.result()==OffingCourse.Result.OUTSAILED){
                check(b.result()==a.result()&&b.pose().equals(a.pose()),"lost evasion");
                return;
            }
            var release=a.returnDue(v.course);check(release==b.returnDue(v.course),"lost manual order");
            if(release)v.course=v.course.order(false,2,0,false);
            if(a.handoff())steps++;
        }
        throw new AssertionError("no outcome");
    }
    public static void main(String...args){
        for(int leg:LEGS){
            var c=VesselCourse.start(leg/10,leg%10).order(false,2,0,false);
            long pre=0;
            while(c.progress()<OffingCourse.station(c.from(),c.to())){c=c.tick();check(++pre<50000,"station");}
            for(int side:new int[]{1,-1})for(int wind:new int[]{-20,0,20})
                for(int action=0;action<=2;action++)test(c,pre,side,wind,action);
        }
        check(manual>0&&ages>0&&duels>0&&bad>0&&broken>=180,"scenario coverage");
        System.out.println("WATCH_RESTORE retained="+broken);
        System.out.printf("RaidResumeCheck pairs=108 reloads=%d manual=%d cast=%d ladder=%d fighting=%d waits=%d forged=%d%n",
                saved,manual,ages,stepsSaved-duels,duels,delayed,bad);
    }
}
