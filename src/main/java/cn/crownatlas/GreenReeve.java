package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/** Greenfields has no council hall. The reeve takes visitors on the south
 * side of its grain store. The eastern doors and centre aisle stay clear. */
final class GreenReeve {
    static final String ID="civic/green/reeve";
    // Surveyed doorstep, independent of world generation on the map client.
    private static final BlockPos DOOR=new BlockPos(23,84,48);
    private static final BlockPos DESK=DOOR.offset(-10,0,1);
    private static final PilgrimWay.Point RECORDS=new PilgrimWay.Point(DESK.getX()+.5,DESK.getZ()+.5);
    private static final PilgrimWay.Point BINS=new PilgrimWay.Point(RECORDS.x()+4,RECORDS.z());
    private static final Map<ServerLevel,GreenReeve> shifts=new WeakHashMap<>();

    static BlockPos door(){return DOOR;}
    static boolean daytime(long dayTime){return HouseholdPlan.daytime(dayTime);}
    private final UUID uuid;
    private final StreetLifeGround gait=new StreetLifeGround();
    private WeakReference<Wayfarer> body;
    private boolean atBins;
    private int wait;
    private long awayUntil;

    private GreenReeve(ServerLevel level){uuid=Wayfarer.stableId(level,ID);}
    static void tick(ServerLevel level){
        // Called in Travellers.population's nearby-player scope. A quiet
        // village costs a proximity test once per second, no chunk tickets.
        var shift=shifts.get(level);
        if(shift==null||shift.body==null){
            if(level.getGameTime()%20!=0||!daytime(level.getDayTime())||!near(level,48))return;
            if(shift==null){shift=new GreenReeve(level);shifts.put(level,shift);}
        }
        shift.update(level);
    }
    private static boolean near(ServerLevel level,int metres){
        for(var p:NearbyPlayers.around(level,DESK.getX(),DESK.getZ()))
            if(!p.isSpectator()&&p.isAlive()&&p.distanceToSqr(RECORDS.x(),DESK.getY(),RECORDS.z())<metres*metres)return true;
        return false;
    }

    private void admit(ServerLevel level){
        if(level.getGameTime()<awayUntil||!level.isPositionEntityTicking(DESK)||
                !level.getBlockState(DESK.below()).is(Blocks.PACKED_MUD))return;
        var foot=StreetLifeGround.footing(level,RECORDS.x(),DESK.getY(),RECORDS.z());
        if(foot==null||foot.y!=DESK.getY()||StreetLifeGround.visible(level,foot))return;
        var w=Wayfarer.create(level,Wayfarer.Role.FOREMAN,ID);
        w.moveTo(foot.x,foot.y,foot.z,-90,0);
        w.setYHeadRot(-90);w.setYBodyRot(-90);
        w.setActivity(Wayfarer.Activity.WORK);
        if(!level.noCollision(w)||!level.getEntities(w,w.getBoundingBox(),
                e->e instanceof LivingEntity&&e.isAlive()&&!e.isSpectator()).isEmpty()||!level.addFreshEntity(w))return;
        body=new WeakReference<>(w);
        atBins=false;
        wait=90;
    }

    private void update(ServerLevel level){
        var entity=level.getEntity(uuid);
        var old=body==null?null:body.get();
        if(old!=null&&old!=entity&&!old.isRemoved())old.discard();
        if(entity==null){
            body=null;
            if(daytime(level.getDayTime())&&near(level,48))admit(level);
            return;
        }
        if(!(entity instanceof Wayfarer w)||!ID.equals(w.identity()))return;
        if(old!=w)body=new WeakReference<>(w);
        if(!w.isAlive()){
            if(awayUntil<=level.getGameTime())awayUntil=level.getGameTime()+24000;
            return;
        }
        if(!near(level,64)){gait.stop(w);w.discard();body=null;return;}
        if(w.busy()||w.hurtTime>0){gait.stop(w);return;}
        boolean day=daytime(level.getDayTime());
        // Finish an exchange even if dusk falls. Do not disappear in
        // front of a visitor while closing the store.
        if(!day&&w.tickCount%20==0&&!StreetLifeGround.visible(level,w.position())){
            gait.stop(w);w.discard();body=null;return;
        }
        if(!level.isPositionEntityTicking(w.blockPosition()))return;
        if(!day)atBins=false;
        var dest=atBins?BINS:RECORDS;
        if(w.distanceToSqr(dest.x(),DESK.getY(),dest.z())>.05){
            float heading=w.getX()>dest.x()?90:-90;
            if(Math.abs(net.minecraft.util.Mth.wrapDegrees(heading-w.getYRot()))>25){
                gait.stop(w);
                HouseholdLife.Shift.face(w,heading,20);
            }else if(!gait.onSteps(level,w,dest))gait.stop(w);
            return;
        }
        gait.stop(w);
        w.setActivity(day?Wayfarer.Activity.WORK:Wayfarer.Activity.REST);
        HouseholdLife.Shift.face(w,atBins?0:-90,10);
        if(day&&--wait<=0){
            atBins=!atBins;
            wait=atBins?70:116;
        }
    }
}
