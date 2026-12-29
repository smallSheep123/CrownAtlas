package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** The short, dry stone causeway east of Reed Bay. Keep the five-wide
 * half-course and the unequal ends of the two parapets on their survey. */
final class ReedBridge {
    private ReedBridge(){}

    static void paint(Painter p){
        if(!p.intersects(934,35,947,41))return;
        for(int z=max(35,p.z0);z<=min(41,p.z0+15);z++){
            int end=z==41?947:945;
            for(int x=max(934,p.x0);x<=min(end,p.x0+15);x++){
                var c=p.cell(x,z);
                if(!c.span()||!c.road()||c.route()!=Routes.KING||c.quay()||c.spur()||c.water())continue;
                int y=c.y()+1;
                var old=p.localState(x,y,z);
                if(z>35&&z<41){
                    // Only the visible bottom slab changes. The rising
                    // flagstones east of it and the foundations stay intact.
                    if(!c.step()||!old.is(ANDESITE_SLAB)||old.getValue(SLAB_TYPE)!=SlabType.BOTTOM
                            ||old.getValue(WATERLOGGED))continue;
                    Block slab=paving(x,z-38);
                    if(slab!=ANDESITE_SLAB)p.set(x,y,z,slab);
                    continue;
                }
                if(!old.is(STONE_BRICK_WALL)&&!old.is(CHISELED_STONE_BRICKS))continue;
                var above=p.localState(x,y+1,z);
                if(!above.isAir()&&!(x==940&&above.is(LANTERN)))continue;
                if(!p.localState(x,y+2,z).isAir())continue;
                parapet(p,x,y,z,end);
            }
        }
    }

    // Setts against the kerb, worn wheel paths and two transverse sills.
    private static Block paving(int x,int lane){
        if(x==934||x==945)return abs(lane)==2?STONE_BRICK_SLAB:POLISHED_ANDESITE_SLAB;
        if(abs(lane)==2){
            if(lane<0?x==937||x==938:x==943||x==944)return MOSSY_COBBLESTONE_SLAB;
            return x==940?STONE_BRICK_SLAB:COBBLESTONE_SLAB;
        }
        if(lane==0||lane<0&&x==942||lane>0&&x==936)return STONE_BRICK_SLAB;
        return ANDESITE_SLAB;
    }

    private static void parapet(Painter p,int x,int y,int z,int end){
        boolean north=z==35;
        boolean pier=x==935||x==end-1;
        Block face=pier?POLISHED_ANDESITE:x==938||x==943?MOSSY_STONE_BRICKS:
                x==940&&!north?CRACKED_STONE_BRICKS:STONE_BRICKS;
        p.set(x,y,z,face);
        if(pier){
            p.set(x,y+1,z,CHISELED_STONE_BRICKS);
            p.set(x,y+2,z,(x==935)==north?LANTERN:POLISHED_ANDESITE_SLAB);
        }else if(x==934||x==end){
            p.set(x,y+1,z,STONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(HORIZONTAL_FACING,x==934?Direction.EAST:Direction.WEST));
        }else if(north){
            if(x==936||x==943)p.set(x,y+1,z,STONE_BRICKS);
            // Protochunks don't recompute the neighbours on placement.
            else p.set(x,y+1,z,STONE_BRICK_WALL.defaultBlockState().setValue(UP,false)
                    .setValue(WEST_WALL,WallSide.LOW).setValue(EAST_WALL,WallSide.LOW));
        }else if(x==945){
            // The southern curb rises one block before the last lamp.
            p.set(x,y+1,z,POLISHED_ANDESITE);
            p.set(x,y+2,z,STONE_BRICK_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST));
        }else if(x==936||x==944){
            p.set(x,y+1,z,STONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(HORIZONTAL_FACING,x==936?Direction.WEST:Direction.EAST));
        }else p.set(x,y+1,z,STONE_BRICK_SLAB);
    }
}
