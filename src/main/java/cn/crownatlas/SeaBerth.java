package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static cn.crownatlas.SailingLane.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Short gated finger off the inner face of the cargo pier. All five sea
 * ports share this clear interval between the crane and the water ladder. */
final class SeaBerth {
    private SeaBerth(){}

    // Town 6 faces south. A traveller starts on the flat cargo pier, well
    // outside the stair and the moving ship. No login or respawn override.
    static BlockPos start(){return gate(6).offset(-9,-1,0);}
    static BlockPos gate(int port){
        var p=gangway(port);
        return BlockPos.containing(p.x(),DECK_Y,p.z());
    }
    static boolean isGate(int port,BlockPos point){
        if(point.getY()!=DECK_Y)return false;
        var middle=gate(port);
        return point.getX()==middle.getX()&&Math.abs(point.getZ()-middle.getZ())<=1;
    }
    static int side(int port){return (port&1)==0?-1:1;}
    static void paint(Port b){
        if(b.variant<4||!b.near(-20,BERTH_V,3,2))return;
        for(int i=-2;i<=2;i++){
            int v=BERTH_V+i;
            b.beam(-23,65,v,-22,STRIPPED_DARK_OAK_LOG);
            b.stair(-23,66,v,SPRUCE_STAIRS,b.right);
            b.beam(-22,66,v,GATE_U,STRIPPED_SPRUCE_LOG);
            if(Math.abs(i)<2){
                b.set(GATE_U,DECK_Y,v,SPRUCE_FENCE_GATE.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING,b.right)
                        .setValue(BlockStateProperties.OPEN,false));
                continue;
            }
            for(int u:new int[]{-22,GATE_U}){
                if(!b.owns(u,v))continue;
                b.post(u,v,b.ground(u,v),66,DARK_OAK_LOG);
                b.set(u,DECK_Y,v,STRIPPED_DARK_OAK_LOG);
            }
            b.set(-22,DECK_Y+1,v,LANTERN);
            for(int u=-21;u<GATE_U;u++)b.rail(u,DECK_Y,v,SPRUCE_FENCE,true);
        }
    }
}
