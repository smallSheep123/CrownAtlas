package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.OffingCourseCheck.*;

/** Real sailing ticks and paused in-memory manifests at every pre-contact
 * tick. Entity presence and live clearance belong to the server adapter. */
public final class ProtectionApproachCheck {
    private static final UUID OWNER=new UUID(18,672);
    private static int held,lostBefore,sight,interrupted,reloads,ordinary,rejected;
    private static void reject(CompoundTag tag){
        try{new ShipRecord(tag);}
        catch(IllegalArgumentException bad){rejected++;return;}
        throw new AssertionError("accepted unsafe approach");
    }
    private static void broken(ShipRecord v){
        var tag=v.write();
        check(tag.getDouble("coastSpeed")>0,"missing headway");
        for(double speed:new double[]{Double.NaN,Double.POSITIVE_INFINITY,-.5,0,.500001}){
            var bad=tag.copy();bad.putDouble("coastSpeed",speed);reject(bad);
        }
        var bad=tag.copy();bad.putFloat("coastSpeed",.5f);reject(bad);
        bad=tag.copy();bad.putLong("time",0);reject(bad);
        bad=tag.copy();bad.remove("protection");reject(bad);
        bad=tag.copy();bad.putDouble("x",bad.getDouble("x")+.001);reject(bad);
        bad=tag.copy();bad.putFloat("yaw",bad.getFloat("yaw")+1);reject(bad);
        bad=tag.copy();bad.putInt("pursuit",3);reject(bad);
    }
    private static void prove(VoyageBook source,ShipRecord original,int at,boolean repeat){
        var expected=original.course;
        boolean window=at-expected.progress()<=32;
        var b=VoyageBook.read(source.save(new CompoundTag()));
        var v=b.find(original.id);
        check(!b.locked()&&v!=null&&v.protection&&v.heldApproach()==window,"resume radius");
        check(v.course.equals(expected.halt())&&v.guardingCoast()&&b.completed(OWNER)==0&&
                b.coins(OWNER)==6&&v.protectionPay()==0,"pre-confirmation");
        if(window){
            held++;
            if(rejected==0)broken(v);
            for(int i=0;i<8;i++)check(v.proposedMotion()==v.course,"moved at login");
            if(repeat){
                // Leave during the menu or after RESUME but before the
                // first safe host tick. Either case must be confirmed anew.
                v.course=v.course.order(false,2,0,false);
                check(v.proposedMotion().equals(expected.tick()),"changed candidate");
                b=VoyageBook.read(b.save(new CompoundTag()));v=b.find(original.id);reloads++;
                check(!b.locked()&&v.course.equals(expected.halt())&&v.heldApproach(),"confirmation replayed");
                v.course=v.course.order(false,2,0,false);
                check(v.parkApproach()&&v.proposedMotion()==v.course,"owner left");
                b=VoyageBook.read(b.save(new CompoundTag()));v=b.find(original.id);reloads++;
                check(v.heldApproach()&&v.course.anchor()&&v.sailingTicks==original.sailingTicks,"double pause");
            }
            var old=expected.halt().order(false,2,0,false);
            while(old.progress()<at)old=old.tick();
            if(!EscortCourse.cruising(old))lostBefore++;
            v.course=v.course.order(false,2,0,false);
            var next=v.proposedMotion();
            check(next.equals(expected.tick())&&v.proposedMotion().equals(next)&&
                    v.course.speed()==0&&v.heldApproach(),"approval changed the path");
            v.moved(next);v.sailingTicks++;
            check(!v.heldApproach()&&!v.write().contains("coastSpeed"),"old motion retained");
        }else{
            ordinary++;
            v.course=v.course.order(false,2,0,false);
        }
        for(int n=0;v.course.progress()<at;n++){
            check(n<210,"did not cruise");
            v.moved(v.proposedMotion());v.sailingTicks++;
        }
        check(v.course.progress()<at+.5&&v.sailingTicks>=1200&&EscortCourse.cruising(v.course),"missed full sail");
        check(OffingCourse.begin(v.course,1,true,true,1,.3,OPEN)!=null,"lost contract");
        check(OffingCourse.begin(v.course,1,true,false,1,.3,NEVER)==null,"ordinary first trip");
        check(OffingCourse.begin(v.course.tick(),1,true,true,1,.3,NEVER)==null,"duplicate");
        sight++;
    }
    public static void main(String...args){
        for(int leg:LEGS)for(var role:new ShipRecord.Job[]{ShipRecord.Job.WATCH,ShipRecord.Job.CAPTAIN}){
            int from=leg/10,to=leg%10,at=OffingCourse.station(from,to,true);
            var b=new VoyageBook();var v=new ShipRecord(from);
            check(b.offer(v)&&b.bookPassage(v,OWNER,role,to)&&b.protect(v,OWNER,true),"ticket");
            v.stage=ShipRecord.Stage.SAILING;v.course=v.course.order(false,2,0,false);
            for(int pass=0;pass<2;pass++){
                if(pass==1){v.course=v.course.halt().order(false,2,0,false);interrupted++;}
                var backup=v.course;
                long stamp=v.sailingTicks;
                while(v.course.progress()<at){
                    check(v.sailingTicks<6000,"approach stalled");
                    if(v.course.progress()>at-40)prove(b,v,at,true);
                    v.course=v.course.tick();v.sailingTicks++;
                    if(pass==0&&v.course.progress()<at-39){backup=v.course;stamp=v.sailingTicks;}
                }
                if(pass==0){v.course=backup;v.sailingTicks=stamp;}
            }
            v.protection=false;
            check(!v.parkApproach()&&!v.heldApproach(),"ordinary crossing changed");
        }
        check(lostBefore>=744&&held>lostBefore&&sight==ordinary+held&&rejected==11,"boundary coverage");
        System.out.printf("ProtectionApproachCheck windows=%d missedPreviously=%d triggered=%d repeatLoads=%d "+
                "earlyStops=%d ordinary=%d malformed=%d%n",held,lostBefore,sight,reloads,interrupted,ordinary,rejected);
    }
}
