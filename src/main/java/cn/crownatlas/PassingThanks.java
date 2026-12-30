package cn.crownatlas;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Piggyback on PackTrain's existing five-tick list. No pedestrian lookup
 * by chunk, level-wide search, permanent relation or extra entity. */
final class PassingThanks {
    private final RoadSalute signal=new RoadSalute();

    static boolean eligible(Wayfarer w,boolean handler){
        if(!w.isAlive()||w.busy()||w.hauling()||w.isPassenger()||w.isInWaterOrBubble()||w.isSwimming()||
                w.swinging||w.isInvisible()||w.getMainArm()!=HumanoidArm.RIGHT||
                !w.getOffhandItem().isEmpty()||!w.getMainHandItem().isEmpty())return false;
        if(handler)return w.activity()==WALK&&PackRoad.GUIDE.equals(w.identity())&&w.role()==Wayfarer.Role.PORTER;
        return w.activity()==IDLE&&switch(w.identity()){
            case "greenroad/0",ThroughWay.ID->w.role()==Wayfarer.Role.COURIER;
            case "greenroad/1"->w.role()==Wayfarer.Role.TRAVELLER;
            case "greenroad/2"->w.role()==Wayfarer.Role.HERB;
            default->false;
        };
    }
    // One short sight line, only after the signed approach has crossed
    // the trigger. Check all sections it can touch before tracing.
    private static boolean sees(ServerLevel level,Wayfarer a,Wayfarer b){
        if(a.distanceToSqr(b)>=25)return false;
        var p=a.blockPosition();
        var source=level.getChunkSource();
        for(int x=(p.getX()-6)>>4;x<=(p.getX()+6)>>4;x++)
            for(int z=(p.getZ()-6)>>4;z<=(p.getZ()+6)>>4;z++)
                if(source.getChunkNow(x,z)==null)return false;
        return a.hasLineOfSight(b);
    }
    void observe(ServerLevel level,Wayfarer guide,PackRoad.Mark a,List<Mob> nearby){
        if(!BridgeLane.inside(a.x(),a.z())||nearby.isEmpty()||!signal.available(level.getGameTime(),a.x())||
                LanternRoad.dark(level.getDayTime())||!eligible(guide,true))return;
        for(var other:nearby)if(other instanceof Wayfarer walker&&eligible(walker,false)){
            double x=walker.getX(),z=walker.getZ();
            double d=BridgeLane.along(a,x,z),side=BridgeLane.across(a,x,z);
            if(!signal.approaching(walker.getId(),level.getGameTime(),a.x(),d,side))continue;
            if(!sees(level,guide,walker)){signal.clear();return;}
            var head=BlockPos.containing(x,walker.getEyeY(),z);
            boolean wet=level.isRaining()&&level.isRainingAt(head);
            level.broadcastEntityEvent(walker,wet?RoadSalute.HOOD:RoadSalute.WAVE);
            return;
        }
    }
    void follow(ServerLevel level,Wayfarer guide){
        if(!signal.pending())return;
        var other=level.getEntity(signal.partner());
        boolean free=other instanceof Wayfarer w&&eligible(w,false)&&eligible(guide,true)&&
                !LanternRoad.dark(level.getDayTime());
        byte code=signal.answer(level.getGameTime(),free);
        if(code!=0&&sees(level,guide,(Wayfarer)other))level.broadcastEntityEvent(guide,code);
    }
    void clear(){signal.clear();}
}
