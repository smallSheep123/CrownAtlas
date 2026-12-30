package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.Half;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A net mender's shelter in the recess opposite Reed Bay's inn.
 * The single chunk contains the entire footprint. Only the ground finish
 * changes on the verge. Keep the hall's shutters and eastern alley clear. */
final class ReedLane {
    private ReedLane(){}

    static void paint(Painter p){
        if(p.x0!=816||p.z0!=32)return;
        // Reject the whole shelter if a later street plan occupies the site.
        // In particular, never hollow out an existing wall or a shop entrance.
        for(int x=817;x<=824;x++)for(int z=44;z<=47;z++){
            var base=p.localState(x,68,z);
            if(!base.is(GRASS_BLOCK)&&!base.is(GRAVEL)&&!base.is(COARSE_DIRT))return;
            var at=p.localState(x,69,z);
            if(!at.isAir()&&!at.is(GRASS))return;
            for(int y=70;y<=74;y++)if(!p.localState(x,y,z).isAir())return;
        }

        // A worn path from the inn crosses the grass between the kerb and
        // the shelter. Keep the entire eleven-wide street free of props.
        for(int x=819;x<=822;x++)for(int z=42;z<=43;z++){
            if(!p.localState(x,68,z).is(GRASS_BLOCK)||!p.localState(x,69,z).isAir())continue;
            if(x==819&&z==42)continue;
            p.set(x,68,z,x==819||x==822?COARSE_DIRT:x==820&&z==43?ANDESITE:GRAVEL);
        }

        // Two level walking files through the eaves. The wet leading edge
        // is stone, the dry footing at the loom is wood.
        for(int x=818;x<=823;x++){
            p.set(x,68,44,x==820||x==821?ANDESITE:COBBLESTONE);
            p.set(x,68,45,STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
            p.box(x,68,46,x,68,47,SPRUCE_PLANKS);
        }
        p.set(824,69,44,AIR);
        p.set(824,68,44,GRAVEL);
        p.set(823,69,46,AIR);
        for(int x:new int[]{818,823}){
            // Lighter trestles open the sightline from the street to the loom.
            p.set(x,69,45,STONE_BRICK_WALL.defaultBlockState().setValue(UP,true));
            p.set(x,70,45,SPRUCE_FENCE);
            p.set(x,71,45,SPRUCE_STAIRS.defaultBlockState().setValue(HALF,Half.TOP)
                    .setValue(HORIZONTAL_FACING,Direction.SOUTH));
            p.set(x,69,47,STONE_BRICKS);
            p.box(x,70,47,x,71,47,STRIPPED_SPRUCE_LOG);
            p.set(x,72,46,STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
        }
        var beam=STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X);
        for(int z:new int[]{45,47})p.box(817,72,z,824,72,z,beam);

        // The lean-to pitches towards the street. Its gutter turns short
        // of the rain barrel so the cauldron can fill under open sky.
        var tile=BRICK_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH);
        var gutter=DARK_OAK_STAIRS.defaultBlockState().setValue(HALF,Half.TOP)
                .setValue(HORIZONTAL_FACING,Direction.SOUTH);
        p.box(818,72,44,824,72,44,gutter);
        p.box(817,73,45,824,73,45,tile);
        p.box(817,73,46,824,73,46,SPRUCE_PLANKS);
        p.box(817,74,46,824,74,46,BRICK_SLAB);
        p.box(817,73,47,824,73,47,SPRUCE_PLANKS);
        p.box(817,74,47,824,74,47,tile);
        p.box(817,68,44,817,68,45,MOSSY_COBBLESTONE);
        p.set(817,69,44,WATER_CAULDRON.defaultBlockState().setValue(LEVEL_CAULDRON,1));
        p.set(817,69,45,STONE_BRICK_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH));
        p.box(817,70,45,817,71,45,CHAIN);

        // Clear standing positions at (819,69,46) for the loom and
        // (822,69,46) for a visitor. Both reach the street without steps.
        p.set(818,69,46,LOOM.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST));
        for(int x=819;x<=820;x++){
            p.set(x,71,47,DryingNet.panel(Direction.Axis.X,true));
            p.set(x,70,47,DryingNet.panel(Direction.Axis.X,false));
        }
        var seat=SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH);
        p.box(821,69,47,822,69,47,seat);
        p.set(822,71,45,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
}
