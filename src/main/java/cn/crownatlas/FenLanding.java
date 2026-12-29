package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/**
 * A net lift on the outside of one bend in the fen. Two working levels:
 * a covered place to wait at road height, and a lower landing one block
 * above the water. The end of the bridge and all fairways stay clear.
 */
final class FenLanding {
    private FenLanding(){}
    private static BlockState beam(Direction.Axis axis){
        return STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS,axis);
    }
    private static BlockState stair(Block b,Direction up){
        return b.defaultBlockState().setValue(HORIZONTAL_FACING,up);
    }
    private static void piles(Painter p,int z,int top,int... xs){
        for(int x:xs){
            if(!p.intersects(x,z,x,z))continue;
            p.box(x,p.cell(x,z).bed(),z,x,top,z,SPRUCE_LOG);
        }
    }

    static void paint(Painter p){
        if(!p.intersects(541,54,561,86))return;
        // Open the span rail only on the outside of the bend. The centre
        // three walking files and the original bridge timbers are untouched.
        for(int x=545;x<=549;x++)for(int z=55;z<=58;z++){
            var c=p.cell(x,z);
            if(c.road()&&c.dist()<1.82)continue;
            p.set(x,67,z,beam(Direction.Axis.X));
            p.set(x,68,z,SPRUCE_PLANKS);
            p.box(x,69,z,x,70,z,AIR);
        }
        for(int z:new int[]{58,63}){
            piles(p,z,72,545,549);
            p.box(544,67,z,550,67,z,beam(Direction.Axis.X));
            p.box(545,72,z,549,72,z,beam(Direction.Axis.X));
            for(int x:new int[]{546,548})p.set(x,71,z,
                    stair(DARK_OAK_STAIRS,x==546?Direction.WEST:Direction.EAST).setValue(HALF,Half.TOP));
        }
        for(int x=544;x<=550;x++)for(int z=58;z<=64;z++){
            boolean post=(x==545||x==549)&&(z==58||z==63);
            if(!post)p.set(x,68,z,x==544||x==550||z==64?DARK_OAK_PLANKS:SPRUCE_PLANKS);
            if(z==60||z==61)p.set(x,67,z,beam(Direction.Axis.X));
            if(x==544||x==550)p.set(x,69,z,SPRUCE_SLAB);
        }
        for(int x:new int[]{545,549}){
            p.box(x,72,57,x,72,64,beam(Direction.Axis.Z));
            p.box(x,69,59,x,69,62,beam(Direction.Axis.Z));
        }
        // Open gables. An offset bell bar and a rusty pennant break up the
        // roof from either direction without placing a wall across the road.
        for(int x=544;x<=550;x++){
            int y=75-Math.abs(x-547);
            BlockState panel=x==547?beam(Direction.Axis.Z):RoofTile.lay(SPRUCE_STAIRS,
                    x<547?Direction.EAST:Direction.WEST,RoofTile.Profile.PITCH);
            p.box(x,y,57,x,y,64,panel);
        }
        p.box(547,73,58,547,77,58,SPRUCE_FENCE);
        p.set(547,78,58,WEATHERED_CUT_COPPER_SLAB);
        p.box(548,77,58,549,77,58,RED_WOOL);
        p.set(550,77,58,ORANGE_WOOL);
        p.set(548,76,58,RED_WOOL);
        p.set(549,76,58,WHITE_WOOL);
        p.box(545,72,61,549,72,61,beam(Direction.Axis.X));
        p.set(546,71,61,LANTERN.defaultBlockState().setValue(HANGING,true));
        p.set(549,71,61,BELL.defaultBlockState().setValue(BELL_ATTACHMENT,BellAttachType.CEILING)
                .setValue(HORIZONTAL_FACING,Direction.EAST));
        for(int z=59;z<=62;z++)p.set(546,69,z,stair(SPRUCE_STAIRS,Direction.WEST));
        p.set(548,69,62,BARREL);
        p.set(548,70,62,FLOWER_POT);
        // Four descending treads with solid curb railings on either side.
        for(int dz=0;dz<4;dz++){
            int y=68-dz,z=65+dz;
            for(int x=545;x<=549;x++){
                boolean curb=x==545||x==549;
                p.set(x,y-1,z,beam(Direction.Axis.X));
                p.set(x,y,z,curb?DARK_OAK_PLANKS.defaultBlockState():stair(SPRUCE_STAIRS,Direction.NORTH));
                if(curb)p.set(x,y+1,z,stair(SPRUCE_STAIRS,Direction.NORTH));
            }
        }
        piles(p,66,67,545,549);
        piles(p,69,65,545,549);
        piles(p,73,65,544,551);
        p.box(544,64,69,551,64,73,SPRUCE_PLANKS);
        p.box(552,64,70,554,64,72,DARK_OAK_PLANKS);
        piles(p,71,64,554);
        for(int z=69;z<=73;z++)p.set(544,64,z,beam(Direction.Axis.Z));
        p.set(545,66,69,LANTERN);
        for(int x:new int[]{550,553})p.box(x,65,70,x,68,70,SPRUCE_FENCE);
        p.box(550,68,70,553,68,70,beam(Direction.Axis.X));
        for(int x=551;x<=552;x++){
            p.set(x,67,70,DryingNet.panel(Direction.Axis.X,true));
            p.set(x,66,70,DryingNet.panel(Direction.Axis.X,false));
        }
        p.set(551,65,70,BARREL);
        p.set(550,65,71,COMPOSTER);
        p.set(545,65,72,stair(DARK_OAK_STAIRS,Direction.WEST));
        p.set(546,65,72,SPRUCE_SLAB.defaultBlockState().setValue(SLAB_TYPE,SlabType.BOTTOM));
        // A narrow funnel of worn stakes, not a second dock or a boat.
        for(int i=0;i<7;i++){
            int z=75+i;
            for(int x:new int[]{543+i/2,553-(i*2)/3}){
                piles(p,z,63,x);
                p.set(x,64,z,i%3==1?DARK_OAK_SLAB:SPRUCE_FENCE);
            }
        }
        piles(p,82,64,547,548);
        p.set(548,65,82,SPRUCE_SLAB);
    }
}
