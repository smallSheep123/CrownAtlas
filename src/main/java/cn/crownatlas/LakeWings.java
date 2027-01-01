package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import static cn.crownatlas.PassageClearance.Status.*;

/** The launch clock is the sole owner of the formation. An escort is a
 * transient physical deck, never a ticket office or a second saved trip. */
final class LakeWings {
    private static final String[] NAMES={"lake.wingA","lake.wingB","lake.wingC"};
    private static final String[] RIVER_NAMES={"lake.wingRiverA","lake.wingRiverB","lake.wingRiverC"};
    private static LakeCourse.Pose wing(LakeLaunch trip,int tick,int lane){
        if(trip.offshore())return CapeConvoy.wing(tick,lane);
        return trip.river()?SouthConvoy.wing(tick,lane):LakeConvoy.wing(tick,lane);
    }
    private static boolean moving(LakeLaunch trip,int tick){
        if(trip.offshore())return tick>=CapeConvoy.START&&tick<CapeConvoy.STOP;
        return trip.river()?tick>=SouthConvoy.FORM-SouthConvoy.RAMP&&tick<SouthConvoy.BREAK+SouthConvoy.RAMP:
                tick>=LakeConvoy.FORM-LakeConvoy.RAMP&&tick<LakeConvoy.BREAK+LakeConvoy.RAMP;
    }
    private final UUID[] ids=new UUID[3];
    private UUID parent;
    private final WingBowman[] bow={null,new WingBowman(),new WingBowman()};

    static UUID identity(UUID ship,int lane){
        if(ship==null||lane<0||lane>2)throw new IllegalArgumentException("escort");
        return UUID.nameUUIDFromBytes(("crownatlas/whiteport/"+ship+"/"+lane).getBytes(StandardCharsets.UTF_8));
    }
    private void bind(UUID owner){
        if(owner.equals(parent))return;
        parent=owner;
        for(int lane=0;lane<3;lane++)ids[lane]=identity(owner,lane);
    }
    private Windship existing(ServerLevel level,int lane){
        var entity=level.getEntity(ids[lane]);
        return entity instanceof Windship s&&s.wingLane()==lane&&!s.isRemoved()?s:null;
    }
    WingBowman rival(){return bow[RiverDuel.LANE];}
    WingBowman archer(int lane){return bow[lane];}
    void clear(ServerLevel level){
        bow[1].clear();bow[2].clear();
        if(parent==null)return;
        for(int lane=0;lane<3;lane++){
            var ship=existing(level,lane);
            if(ship!=null)ship.discard();
        }
        parent=null;
    }
    /** A ship waiting at its mooring can be outside view. Only the moving
     * section requires all three decks and their water to be physically loaded. */
    PassageClearance.Status next(ServerLevel level,LakeLaunch trip,ServerPlayer p){
        int tick=trip.tick();
        if(!trip.convoy()||!moving(trip,tick))return CLEAR;
        bind(trip.ship());
        for(int lane=0;lane<3;lane++){
            var ship=existing(level,lane);
            var pose=wing(trip,tick+1,lane);
            var at=BlockPos.containing(pose.x(),LakeCourse.DECK_Y,pose.z());
            if(!level.isPositionEntityTicking(at))return UNLOADED;
            if(lane==RiverDuel.LANE&&RiverDuel.active(trip.duel(),tick)&&RiverDuel.fires(tick+1)
                    &&rival().muzzle()==null)return OBSTACLE;
            if(CapeRaid.fires(trip.raid(),lane,tick+1)&&bow[lane].muzzle()==null)return OBSTACLE;
            var status=PassageClearance.physical(level,pose.frame());
            if(status!=CLEAR)return status;
            if(ship==null||LakeFerry.waterTraffic(level,pose.frame(),ship,p))return OBSTACLE;
            if(lane>0&&trip.guard()>=0&&tick+1==CapeGuard.fires(lane)&&!CapeGuard.saved(trip.guard(),lane)){
                var tip=bow[lane].muzzle();
                if(tip==null||tip.distanceToSqr(CapeGuard.worldBolt(trip.pose().frame(),lane,0))>.0001)
                    return OBSTACLE;
            }
        }
        return CLEAR;
    }
    /** Publish every pose from the committed tick. If one lane is blocked
     * all four stay at the previous tick, including after a mid-run save. */
    void present(ServerLevel level,LakeLaunch trip,ServerPlayer p){
        if(!trip.convoy()||trip.docked()){clear(level);return;}
        bind(trip.ship());
        for(int lane=0;lane<3;lane++){
            var pose=wing(trip,trip.tick(),lane);
            var ship=existing(level,lane);
            var d=p.distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z());
            if(ship!=null&&d>118*118){
                if(lane>0)bow[lane].clear();
                ship.discard();continue;
            }
            if(ship==null){
                if(lane>0)bow[lane].clear();
                if(d>98*98||level.getEntity(ids[lane])!=null||
                        !LakeFerry.open(level,pose)||LakeFerry.waterTraffic(level,pose.frame(),null,p))continue;
                ship=new Windship(Voyages.SHIP.get(),level);
                ship.setUUID(ids[lane]);
                ship.setCustomName(trip.raid()>=0&&lane>0?CapeRaid.msg("hull"):
                        trip.duel()>=0&&lane==RiverDuel.LANE?RiverDuel.msg("hull")
                        :SailText.get((trip.river()?RIVER_NAMES:NAMES)[lane]));
                ship.presentWing(lane,pose,trip.sailing());
                level.addFreshEntity(ship);
            }else ship.presentWing(lane,pose,trip.sailing());
            CapeRange.present(trip,p,ship,lane);
            if(lane>0){
                if(lane==RiverDuel.LANE&&trip.duel()>=0)
                    bow[lane].pose(level,ship,lane,RiverDuel.phase(trip.duel(),trip.tick()),true);
                else if(trip.raid()>=0)
                    bow[lane].raider(level,ship,lane,CapeRaid.phase(trip.raid(),lane,trip.tick()));
                else if(trip.guard()<0)bow[lane].clear();
                else bow[lane].pose(level,ship,lane,CapeGuard.phase(trip.guard(),lane,trip.tick()));
            }
        }
    }
    void hold(ServerLevel level,LakeLaunch trip){
        if(parent==null||!trip.convoy())return;
        for(int lane=0;lane<3;lane++){
            var ship=existing(level,lane);
            if(ship!=null)ship.presentWing(lane,wing(trip,trip.tick(),lane),false);
        }
    }
}
