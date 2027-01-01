package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe the actual new-world spawn, then walk to the existing public coach.
 * No fixture player, block edit, cash grant or position correction. */
final class AtlasSmokeSoutheast implements AtlasSmokeRegional {
    private final AtlasSmokeMarchRide ride;
    private final AtlasSmokeTrailWalk feet=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Stop stop;
    private final String gate;
    private final Vec3 landmark;
    private final double distance;
    private Vec3 previous;
    private double walked;
    private volatile boolean arrived;
    private int ticks;
    private boolean pictured;

    AtlasSmokeSoutheast(ServerPlayer p,boolean wheat){
        var start=wheat?FirstStop.WHEAT:FirstStop.COPPER;
        var level=p.serverLevel();
        var pos=start.feet();
        int town=wheat?115:135, side=wheat?Routes.E:Routes.S;
        stop=CoachMotion.station(town,wheat?123:136);
        var t=Atlas.graph.towns.get(town);
        var city=CityPlan.of(t);
        int gx=t.x()+city.gateX(side,0),gz=t.z()+city.gateZ(side,0);
        check(p.getPersistentData().getBoolean(start.seen())&&p.blockPosition().equals(pos)&&
                p.getInventory().isEmpty()&&VoyageBook.get(level).coins(p.getUUID())==6,
                "not a fresh traveller at "+start);
        // Inspect real blocks, not just the theoretical road grade. A tree or
        // awning above any of the nine columns invalidates this starting view.
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            var q=pos.offset(x,0,z);
            var c=Atlas.at(q.getX(),q.getZ());
            check(level.hasChunk(q.getX()>>4,q.getZ()>>4)&&
                    level.getHeight(Heightmap.Types.WORLD_SURFACE,q.getX(),q.getZ())==q.getY()&&
                    c.road()&&!c.step()&&!c.water()&&!c.span()&&c.y()+1==q.getY()&&
                    level.getBlockState(q.below()).isFaceSturdy(level,q.below(),Direction.UP),
                    "unsafe gate approach "+q);
        }
        int depth=wheat?26:24;
        check(stop!=null&&city.hasGate(side)&&gx+depth*Routes.DX[side]==pos.getX()&&
                gz+depth*Routes.DZ[side]==pos.getZ(),"missing gate or stop "+town);
        check(level.hasChunk(gx>>4,gz>>4)&&
                level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,gx,gz)>Atlas.at(gx,gz).y()+5,
                "missing gatehouse "+town);
        landmark=new Vec3(gx+.5,pos.getY()+12,gz+.5);
        previous=p.position();
        distance=hypot(stop.x()-previous.x,stop.z()-previous.z);
        check(distance>4&&distance<8,"unreachable station "+stop);
        ride=new AtlasSmokeMarchRide(wheat);
        gate="regional_"+start.id+"_gate";
        log("MARCH_GATE preset="+start.id+" town="+town+" dry=9 depth="+depth+" gate="+gx+","+gz);
    }
    @Override public List<String> frames(){return Stream.concat(Stream.of(gate),ride.frames().stream()).toList();}
    @Override public void sample(ServerPlayer p){
        if(!arrived){
            double stride=p.position().subtract(previous).horizontalDistance();
            check(p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                    !p.getAbilities().mayfly&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                    stride<1.1&&abs(previous.y-p.getY())<=1,"unsafe walk to driver "+p.position());
            previous=p.position();walked+=stride;
            if(hypot(p.getX()-stop.x(),p.getZ()-stop.z())>.7)return;
            check(abs(p.getY()-stop.y())<.7&&abs(walked-distance)<1,"missed coach "+p.position());
            log("MARCH_WALK metres="+walked+" feet="+p.position());
            arrived=true;
        }
        ride.sample(p);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(arrived)return ride.drive(mc,capture);
        check(++ticks<500,"could not walk to station "+stop);
        if(!pictured){
            // The unsteered first frames have already been checked. Look up
            // slightly so the wind tower fits above the gate in the same shot.
            if(feet.face(mc,landmark.x,landmark.y,landmark.z)&&ticks>=30)pictured=capture.test(mc,gate);
        }else feet.go(mc,stop.x(),stop.z(),.45);
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(arrived&&pictured,"missing original gate or walk");
        ride.verify(p);
    }
}
