package cn.crownatlas;

import static net.minecraft.world.level.block.Blocks.*;

/**
 * A low stage for the player's boat. Only the cargo gangways need full
 * quay height. The skiff can land in the gap between the crane and the
 * fairway; the last lip is a dry slab just half a metre above the water.
 */
final class WaterStairs {
    private WaterStairs(){}
    static void landing(Port b){
        final int x=HarbourPlan.SLIP,end=HarbourPlan.LIP;
        if(!b.near(x,175,3,6))return;
        for(int i=-2;i<=2;i++){
            int u=x+i;
            b.set(u,64,173,b.axis(STRIPPED_DARK_OAK_LOG,true));
            b.stair(u,65,173,SPRUCE_STAIRS,b.in);
            b.set(u,64,174,b.axis(STRIPPED_SPRUCE_LOG,true));
            b.stair(u,64,175,SPRUCE_STAIRS,b.in);
            for(int v=174;v<=end;v++){
                b.set(u,63,v,b.axis(STRIPPED_DARK_OAK_LOG,v==174||v==end));
                if(v>=176)b.set(u,64,v,v==end?DARK_OAK_SLAB:SPRUCE_SLAB);
            }
            if(Math.abs(i)!=2)continue;
            for(int v:new int[]{174,end}){
                b.post(u,v,b.ground(u,v),65,STRIPPED_SPRUCE_LOG);
                b.set(u,66,v,DARK_OAK_SLAB);
                if(v!=end||i>0)continue;
                b.post(u,v,66,67,STRIPPED_SPRUCE_LOG);
                b.set(u,68,v,DARK_OAK_FENCE);
                b.set(u,69,v,WAXED_CUT_COPPER);
                b.set(u,70,v,LANTERN);
            }
        }
    }
}
