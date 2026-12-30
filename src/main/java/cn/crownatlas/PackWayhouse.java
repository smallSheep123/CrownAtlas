package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import static net.minecraft.world.level.block.Blocks.*;

/** An open feed shelter outside Green's east gate. The cartway occupies
 * z=-2..2, the trough and the drain face the old stand of trees. */
final class PackWayhouse {
    private PackWayhouse(){}
    private static void rail(Painter p,int a,int b,int y,int z,Block wood){
        p.box(a,y,z,b,y,z,wood.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X));
    }
    static void paint(Painter p){
        if(!p.intersects(124,-10,145,-3))return;
        // Gravel feathers into the wheel tracks. Neither the carriageway
        // nor the trees at (126,-9) and (146,-10) are moved.
        for(int x=124;x<=145;x++)for(int z=-8;z<=-3;z++){
            double d=Math.abs(z+.5-PackHalt.lane(x+.5));
            boolean stall=x>=129&&x<=139;
            if(!stall&&d>1.77)continue;
            int y=x<140?83:82;
            p.box(x,y+1,z,x,stall?91:y+3,z,AIR);
            if(p.ground(x,z)<y)p.set(x,y-1,z,COBBLESTONE);
            int fleck=Math.floorMod(x*23-z*73,13);
            p.set(x,y,z,d<.42?PACKED_MUD:fleck<2?GRAVEL:fleck<7?COARSE_DIRT:ROOTED_DIRT);
            if(x>=140)p.set(x,83,z,MUD_BRICK_SLAB);
        }
        // A stone drip edge on the downhill side, with two missing slabs
        // to carry the runoff under the eave.
        for(int x=129;x<=140;x++){
            int y=p.ground(x,-9);
            p.set(x,y,-9,(x&3)==1?MOSSY_COBBLESTONE:ANDESITE);
            if(x!=132&&x!=137)p.set(x,y+1,-9,COBBLESTONE_SLAB);
        }
        // Bark on the posts, pale braces and a long spruce slope echo
        // the mill. Open gables leave both approaches usable with bags.
        for(int x:new int[]{130,138})for(int z:new int[]{-8,-3}){
            p.box(x,83,z,x,84,z,x==130?COBBLESTONE:MOSSY_COBBLESTONE);
            p.box(x,85,z,x,87,z,STRIPPED_DARK_OAK_LOG);
            p.set(x+(x==130?1:-1),87,z,RoofTile.pitch(SPRUCE_STAIRS,x==130?Direction.WEST:Direction.EAST));
        }
        for(int x:new int[]{130,134,138}){
            p.box(x,87,-8,x,87,-3,STRIPPED_OAK_LOG.defaultBlockState()
                    .setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));
            p.set(x,88,-6,SPRUCE_LOG);
        }
        rail(p,129,139,87,-3,STRIPPED_SPRUCE_LOG);
        rail(p,129,139,87,-8,STRIPPED_SPRUCE_LOG);
        for(int z=-8;z<=-3;z++){
            int h=88+Math.min(z+8,-3-z);
            for(int x=129;x<=139;x++){
                var cut=x==129||x==139||z==-8||z==-3?DARK_OAK_STAIRS:SPRUCE_STAIRS;
                p.set(x,h,z,RoofTile.pitch(cut,z< -5?Direction.SOUTH:Direction.NORTH));
                if(h>88)p.set(x,h-1,z,SPRUCE_PLANKS);
            }
        }
        rail(p,129,139,90,-6,SPRUCE_LOG);
        rail(p,129,139,90,-5,SPRUCE_LOG);
        // A hitching post, bundled straw, two tied canvas sacks and the
        // low feed rail are outside the moving animal's swept volume.
        p.set(132,84,-3,STRIPPED_OAK_LOG);p.set(132,85,-3,SPRUCE_FENCE);
        p.set(134,86,-3,LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true));
        p.set(130,86,-4,LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true));
        p.set(138,86,-4,LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true));
        rail(p,131,137,84,-8,STRIPPED_SPRUCE_LOG);
        rail(p,135,137,85,-8,HAY_BLOCK);
        p.set(137,86,-8,HAY_BLOCK);
        for(int x=131;x<=132;x++){
            p.set(x,85,-8,x==131?WHITE_WOOL:LIGHT_GRAY_WOOL);
            p.set(x,86,-8,OAK_BUTTON.defaultBlockState().setValue(
                    net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock.FACE,
                    net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
        }
    }
}
