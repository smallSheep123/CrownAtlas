package cn.crownatlas;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static java.lang.Math.*;
import static cn.crownatlas.OffingCourseCheck.*;

/** Exercise the original and opt-in branches of the same attachment check.
 * The enclosing ticket is supplied here. These tests never issue a ticket. */
public final class ProtectionResumeCheck {
    private static int restores;
    private static void test(int leg,long completed){
        int from=leg/10,to=leg%10,station=OffingCourse.station(from,to,true);
        var owner=new UUID(18,leg);
        var v=new ShipRecord(from);
        v.commission(owner,ShipRecord.Job.WATCH,to);
        v.stage=ShipRecord.Stage.SAILING;v.protection=true;
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<station){
            v.course=v.course.tick();check(++v.sailingTicks<5000,"station");
        }
        v.raidState=1;
        int company=1+floorMod(Objects.hash(v.id,v.run,owner,completed,station)/11,3);
        var c=ProtectionCourseCheck.begin(v.course,completed==0?20:-20);
        var fight=new RaidFight();
        for(int t=0;t<900;t++){
            int steps=c.handoff()?t-c.beamTick()-(HookCast.LAND-1+OffingCourse.CUT)+1:0;
            if(t%41==0||steps==63||c.hanging()){
                var frame=RaidResume.capture(v,c,company,steps,42f,fight);
                check(frame!=null&&frame.mark().contracted(),"lost task");
                var tag=new CompoundTag();frame.write(tag);
                v.course=v.course.halt();
                var copy=RaidResume.read(v,tag);
                check(copy!=null&&copy.equals(frame)&&copy.attached(v,completed,0),"contract lost on reload");
                check(copy.course().pose().equals(c.pose())&&copy.course().hook()==c.hook(),"geometry changed");
                v.protection=false;
                check(!copy.attached(v,completed,0)&&RaidResume.read(v,tag)==null,"detached ticket");
                v.protection=true;
                var edited=tag.copy();edited.getCompound("intercept").remove("protection");
                check(RaidResume.read(v,edited)==null,"lost protection binding");
                edited=tag.copy();edited.getCompound("intercept").putInt("side",-c.side);
                check(RaidResume.read(v,edited)==null,"reversed bank");
                c=copy.course();v.course=copy.motion();restores++;
            }
            if(steps==63)return;
            if(c.handoff())c.holdForClimb();
            v.course=v.course.tick();v.sailingTicks++;
            check(c.advance(v.course,true,5,OPEN),"early contact lost");
        }
        throw new AssertionError("ladder missing");
    }
    public static void main(String...args){
        for(int leg:LEGS){test(leg,0);test(leg,3);}
        System.out.println("ProtectionResumeCheck legs=6 tickets=12 restores="+restores);
    }
}
