package cn.crownatlas;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Final, chunk-local fittings for the occupied stalls in Red Ridge. This
 * runs only during terrain generation, never on loading a player's street. */
final class RedWorkshops {
    private RedWorkshops(){}

    static void paint(Painter p){
        if(!p.intersects(-96,-1577,-41,-1517))return;

        // The normal display puts the anvil on a tall plinth. Keep its horn
        // along the counter, but bring its working face down to waist level.
        if(p.intersects(-41,-1528,-41,-1528)
                &&p.localState(-41,160,-1528).is(POLISHED_ANDESITE)
                &&p.localState(-41,161,-1528).is(STRIPPED_DARK_OAK_LOG)){
            var head=p.localState(-41,162,-1528);
            if(head.is(ANVIL)){
                p.set(-41,162,-1528,AIR);
                p.set(-41,161,-1528,head);
            }
        }

        // The weaver stands on the western side, outside the cloth awning.
        if(p.intersects(-76,-1517,-76,-1517)){
            var loom=p.localState(-76,161,-1517);
            if(loom.is(LOOM)&&loom.getValue(HORIZONTAL_FACING)==NORTH)
                p.set(-76,161,-1517,loom.setValue(HORIZONTAL_FACING,WEST));
        }

        // Borrow the end of the linen counter for the scribe's chart and
        // paper. The gap between the two shop posts is a pedestrian alley.
        if(p.intersects(-96,-1577,-96,-1577)
                &&p.localState(-96,169,-1577).is(COBBLESTONE)
                &&p.localState(-96,170,-1577).is(SPRUCE_PLANKS)
                &&p.localState(-96,171,-1577).is(WHITE_WOOL)){
            p.set(-96,171,-1577,AIR);
            p.set(-96,170,-1577,CARTOGRAPHY_TABLE);
        }
    }
}
