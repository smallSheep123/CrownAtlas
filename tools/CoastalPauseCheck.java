package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.OffingCourseCheck.*;
import static cn.crownatlas.PassageClearance.Status.*;

/** Compare the old hard halt with the exact post-recovery clearance branch,
 * then require an explicit release through a blocked and reloaded approach. */
public final class CoastalPauseCheck {
    private static final UUID OWNER=new UUID(68,938);
    private static int pauses,missed,unloaded,ordinary,reloaded;
    private static void stop(int at,ShipRecord v,VoyageBook book,PassageClearance.Status trouble){
        var c=v.course;
        long stamp=v.sailingTicks;
        var old=c.halt().order(false,2,0,false);
        while(old.progress()<at)old=old.tick();
        if(!EscortCourse.cruising(old))missed++;
        check(v.awaitClearance(UNLOADED)&&v.course==c&&v.wait==10&&!v.heldApproach(),"load delay");
        unloaded++;
        check(v.awaitClearance(trouble)&&v.course.equals(c.halt())&&v.heldApproach()&&
                v.clearance==trouble&&v.guardingCoast()&&v.wait==10,"obstructed");
        var stored=VoyageBook.read(book.save(new CompoundTag()));
        var copy=stored.find(v.id);
        check(!stored.locked()&&copy!=null&&copy.heldApproach()&&copy.course.equals(c.halt()),"reload");
        reloaded++;
        for(var target:new ShipRecord[]{v,copy}){
            for(int t=0;t<100;t++)check(target.proposedMotion()==target.course&&target.course.anchor(),"auto release");
            target.course=target.course.order(false,2,0,false);
            check(target.awaitClearance(trouble)&&target.heldApproach()&&target.course.anchor(),"still obstructed");
            target.course=target.course.order(false,2,0,false);
            var next=target.proposedMotion();
            check(target.awaitClearance(UNLOADED)&&target.heldApproach()&&target.proposedMotion().equals(next),"pending");
            check(!target.awaitClearance(CLEAR)&&target.clearance==CLEAR&&next.equals(c.tick()),"release");
            target.moved(next);target.sailingTicks++;
            check(!target.heldApproach()&&!target.course.anchor(),"sticky anchor");
            for(int n=0;target.course.progress()<at;n++){
                check(n<130,"stalled");target.moved(target.proposedMotion());target.sailingTicks++;
            }
            check(OffingCourse.begin(target.course,1,true,true,1,.3,OPEN)!=null,"contract lost");
            check(target.protectionPay()==0&&target.raidState==0,"unearned reward");
            pauses++;
        }
        v.course=c;v.wait=0;v.sailingTicks=stamp;
    }
    public static void main(String...args){
        for(int leg:LEGS)for(var role:new ShipRecord.Job[]{ShipRecord.Job.WATCH,ShipRecord.Job.CAPTAIN}){
            int from=leg/10,to=leg%10,at=OffingCourse.station(from,to,true);
            var book=new VoyageBook();var v=new ShipRecord(from);
            check(book.offer(v)&&book.bookPassage(v,OWNER,role,to)&&book.protect(v,OWNER,true),"ticket");
            v.stage=ShipRecord.Stage.SAILING;v.course=v.course.order(false,2,0,false);
            while(v.course.progress()<at){
                check(v.sailingTicks<6000,"stalled");
                if(v.course.progress()>=at-32){
                    stop(at,v,book,GROUND);
                    stop(at,v,book,OBSTACLE);
                    var c=v.course;
                    v.protection=false;
                    check(v.awaitClearance(GROUND)&&v.course.equals(c.halt())&&!v.heldApproach(),"ordinary");
                    v.course=c;v.protection=true;v.wait=0;v.clearance=CLEAR;ordinary++;
                }
                v.course=v.course.tick();v.sailingTicks++;
            }
        }
        check(missed>=1488&&pauses==reloaded*2&&unloaded==reloaded&&ordinary*2==reloaded,"coverage");
        System.out.printf("CoastalPauseCheck previousMisses=%d released=%d reload=%d unloaded=%d ordinary=%d%n",
                missed,pauses,reloaded,unloaded,ordinary);
    }
}
