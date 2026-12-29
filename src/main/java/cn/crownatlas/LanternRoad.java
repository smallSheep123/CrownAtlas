package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;

/** Cart road and post road only. No volunteer, ship or shop stock changes. */
final class LanternRoad {
    private LanternRoad(){}
    static final BlockPos EAVES=new BlockPos(782,72,30);
    static boolean dark(long time){
        long clock=Math.floorMod(time,24000);
        return clock>=12500&&clock<23000;
    }
    static boolean traveller(String key){
        return key.startsWith("greenroad/")||key.startsWith("dispatch/")||key.startsWith("herbs/");
    }
    static boolean hasLamp(ServerLevel level){
        var section=level.getChunkSource().getChunkNow(EAVES.getX()>>4,EAVES.getZ()>>4);
        if(section==null)return false;
        var state=section.getBlockState(EAVES);
        return state.is(Blocks.LANTERN)&&state.getValue(LanternBlock.HANGING);
    }
    // The arrival is already a measured pause in the timetable. Use its
    // first moments to look up at the existing fixture, then face the road.
    static void rest(ServerLevel level,Wayfarer actor,double left,double rate){
        if(!hasLamp(level)||actor.distanceToSqr(782.5,70,30.5)>14)return;
        boolean glance=lookingUp(left,rate);
        double dx=glance?782.5-actor.getX():.5-Math.signum(actor.getX()-782.5);
        double dz=glance?30.5-actor.getZ():6;
        float bearing=(float)Math.toDegrees(Math.atan2(-dx,dz));
        float facing=Mth.approachDegrees(actor.getYRot(),bearing,5);
        actor.setYRot(facing);
        actor.setYBodyRot(facing);
        if(glance)actor.getLookControl().setLookAt(782.5,72.32,30.5,10,6);
        else actor.setYHeadRot(Mth.approachDegrees(actor.getYHeadRot(),facing,8));
    }
    static boolean lookingUp(double left,double rate){
        return PilgrimWay.WAIT-left<rate*44;
    }
    // Radians. Bob the wrist on the stride, let the suspended weight lag.
    static float elbow(float stride,float speed,float age,boolean lower){
        float walking=Mth.clamp(speed*3,0,1);
        return (lower?-.73f:-1.10f)+Mth.sin(stride*.6662f)*walking*.082f+Mth.sin(age*.094f)*.018f;
    }
    static float sway(float stride,float speed,float age){
        return Mth.sin(stride*.6662f-1.1f)*Mth.clamp(speed*3,0,1)*.146f+Mth.sin(age*.118f)*.018f;
    }
}
