package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static java.lang.Math.*;

/** The marker must survive a missed crossing, a parked ship, another world
 * opening and an actual ledger round trip. No actor or body is saved. */
public final class FairwayLedgerCheck {
    private static final UUID OWNER=new UUID(6,7);
    private static int saves;
    private static void check(boolean ok){if(!ok)throw new AssertionError("fairway save "+saves);}
    private static VoyageBook reload(VoyageBook book)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.write(book.save(new CompoundTag()),new DataOutputStream(bytes));
        var copy=VoyageBook.read(NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
        check(!copy.locked());
        saves++;
        return copy;
    }
    public static void main(String[] args)throws IOException{
        int legs=0;
        for(int leg:new int[]{45,54,67,76,78,87})for(var job:ShipRecord.Job.values()){
            int from=leg/10,to=leg%10;
            var b=new VoyageBook();
            var v=new ShipRecord(from);
            check(b.offer(v)&&b.bookPassage(v,OWNER,job,to));
            long fare=b.coins(OWNER);
            v.stage=ShipRecord.Stage.SAILING;
            v.course=v.course.order(false,2,0,false);
            if(job==ShipRecord.Job.CAPTAIN||job==ShipRecord.Job.HAND)v.load=1;
            int at=abs(Fairway.station(from,to));
            while(v.course.progress()<at&&v.sailingTicks<6000){
                v.course=v.course.tick();v.sailingTicks++;
            }
            check(Fairway.ready(v.course));
            // An old manifest has no flag. A training session occupying the
            // meeting window consumes this slot with no world access at all.
            check(!v.write().contains("lighterPassed")&&!reload(b).find(v.id).fairway.passed);
            long rev=v.revision;int loads=v.load;
            v.drillStart=v.sailingTicks;
            v.fairway.tick(null,null,v,b);
            v.stopDrill();
            check(v.fairway.passed&&!v.fairway.active());
            var live=v.course;
            for(int j=0;j<4;j++){
                var other=new VoyageBook();
                var rival=new ShipRecord(from);
                check(other.offer(rival)&&other.bookPassage(rival,OWNER,job,to)&&!rival.fairway.passed);
                b=reload(b);v=b.find(v.id);
                check(v.fairway.passed&&!v.fairway.active()&&OWNER.equals(v.customer)&&v.onDuty());
                check(v.course.anchor()&&v.course.speed()==0&&v.salvaged==0&&v.raidState==0&&v.wage()==0);
                check(v.revision==rev&&v.load==loads&&b.coins(OWNER)==fare);
                // Revisit the exact eligible frame. A second dispatch would
                // need a world, so this is also an assertion of zero queries.
                v.course=live;
                v.fairway.tick(null,null,v,b);
                check(!v.fairway.active());
                v.park();
            }
            long run=v.run;
            v.release();check(!v.fairway.passed&&!v.fairway.active());
            v.commission(OWNER,job,to);
            check(v.run==run+1&&!v.fairway.passed);
            legs++;
        }
        System.out.println("FAIRWAY_LEDGER roles="+legs+" binaryReloads="+saves+" duplicateCrews=0");
    }
}
