package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.COUNT;

/** Late arrival on the ordinary Sandford walk. The only timing controls are
 * waiting to start walking, then two stops on surveyed ground east of camp.
 * No mutation of the clock, ticket budget, campaign or player state. */
final class AtlasSmokeWestCross {
    private final int[] flights=new int[COUNT],debits=new int[COUNT];
    private final long[] lastCost=new long[COUNT];
    private int partial,remote,shield,archer,paid,charged,sprints;
    private long boundary;
    private boolean leaving,staged;

    boolean depart(long tick){
        // The first 8.79 blocks at a sprint take about 34 ticks. Aim for
        // a muster 1..5 ticks after the regular 10-tick road budget poll.
        if(tick%10==0)leaving=true;
        return leaving;
    }
    void muster(long tick){
        boundary=tick+SandFront.MUSTER+WestClash.INTERVAL;
        check(boundary%10>=1&&boundary%10<=5,"missed the natural cross-over window, muster="+tick);
    }
    boolean approach(long tick,long muster,Vec3 at){
        // Stand just outside 66 blocks, then cross between two budget
        // polls. The second one must stage 4..20 soldiers before round 1.
        double radius=at.distanceTo(WestRoute.CENTER);
        check(radius>66.7&&radius<69,"missed the holding point at "+at);
        return tick>=(muster+SandFront.MUSTER+WestClash.INTERVAL)/10*10-14;
    }
    void released(RoadFighter f){flights[f.sandIndex()]++;}
    int remote(){return remote;}
    boolean assembled(long now,WestClash w){
        return remote==8&&w.rounds()==1&&now==boundary-boundary%10+5;
    }
    private static void stored(WestCampaign c){
        var disk=c.save(new CompoundTag());
        var r=WestCampaign.read(disk);
        check(!r.locked()&&r.batch().equals(c.batch())&&disk.equals(r.save(new CompoundTag())),
                "late arrival changed on NBT round trip");
    }
    void track(ServerPlayer p,WestCampaign c,long now,int arrows,boolean quiet,float[] losses){
        if(p.isSprinting())sprints++;
        var w=c.fight();
        if(now<w.opened())return;
        var line=c.scene;
        if(now==boundary-1){
            check(!line.attended(c.batch())&&w.rounds()==0&&p.distanceToSqr(WestRoute.CENTER)<=66*66,
                    "expected an incomplete line one tick before exchange at "+p.position());
            for(int i=0;i<COUNT;i++){
                var f=line.fighter(i);
                if(f==null)continue;
                check(i==partial++&&f.getHealth()==20&&f.arrowsSpent()==0,"damaged or missing first file");
            }
            check(partial==WestColumn.ADD_LIMIT*(boundary%10)&&partial<COUNT,"prior files="+partial);
            shield=line.fighter(0).getId();archer=line.fighter(2).getId();
            stored(c);
            log("WEST_CROSS_BEFORE at="+now+" bodies="+partial+" shield="+shield+" hp=20 archer="+archer+" spent=0");
        }
        if(now==boundary){
            check(partial>0&&w.rounds()==1&&w.hp(0)<20&&w.hp(3)<20&&w.spent(2)==1&&
                    line.fighter(0).getId()==shield&&line.fighter(2).getId()==archer,"changed actor at handoff");
            for(int i=0;i<COUNT;i++){
                int expected=SandFront.bow(i)?1:0;
                check(w.hp(i)>0&&w.spent(i)==expected&&(w.hp(i)<20)==(i%3==0),"remote file "+i);
                remote+=expected;
                // This pre-existing loss has no corresponding Forge impact.
                // All subsequent HP changes need actual damage evidence.
                losses[i]=20-w.hp(i);
            }
            stored(c);
            log("WEST_CROSS_ROUND at="+now+" shield="+shield+" hp="+w.hp(0)+" archer="+archer+
                    " spent="+w.spent(2)+" remote="+remote+" physical="+arrows);
        }
        if(!staged){
            check(quiet&&arrows==0,"hidden live damage or shot while forming");
            staged=line.attended(c.batch());
            if(staged)check(assembled(now,w),"unexpected takeover tick "+now);
        }
        for(int i=0;i<COUNT;i++){
            var f=line.fighter(i);
            int base=remote>0&&SandFront.bow(i)?1:0;
            check(w.spent(i)==flights[i]+base,"unmatched shot slot="+i+" now="+now);
            if(f==null)continue;
            check(f.getHealth()==w.hp(i)&&f.arrowsSpent()==w.spent(i),"stale field slot="+i+" at="+now+
                    " hp="+f.getHealth()+"/"+w.hp(i)+" spent="+f.arrowsSpent()+"/"+w.spent(i));
            var cost=f.effort().save();
            check(cost[2]>=lastCost[i],"lost effort receipt "+i);
            if(!staged)check(cost[2]==0&&cost[0]==100&&!f.pressing()&&!f.isUsingItem(),"unexpected staged action "+i);
            if(flights[i]>debits[i]){
                var ledger=w.effort(i);
                check(flights[i]==debits[i]+1&&cost[2]==lastCost[i]+1&&cost[4]==RoadReserve.RELOAD&&
                        ledger!=null&&java.util.Arrays.equals(ledger.save(),cost),"bad arrow debit "+i+" at "+now);
                debits[i]++;paid++;
                if(i<partial&&flights[i]==1&&charged++==0){
                    check(cost[0]==80&&cost[2]==1&&f.arrowsSpent()==2,
                            "the staged archer did not pay exactly once");
                    stored(c);
                    log("WEST_CROSS_SHOT at="+now+" slot="+i+" archer="+f.getId()+
                            " spent=2 remote=1 physical=1 effort="+cost[0]);
                }
            }
            lastCost[i]=cost[2];
        }
    }
    void finish(WestCampaign c,int arrows){
        check(partial>0&&remote==8&&staged&&charged>0&&arrows==paid&&sprints>0,"missing cross-over evidence");
        stored(c);
        log("REGIONAL_WEST_CROSS_OK west="+c.batch()+" partial="+partial+" remote="+remote+
                " physical="+arrows+" paid="+paid+" sprintTicks="+sprints);
    }
}
