package cn.crownatlas;

import java.util.List;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.WildReach.Part.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A hunter's shelter east of the first King's Road. Each blaze and the
 * entire shelter belong to a single chunk. Only new terrain is painted. */
final class WildReach {
    private WildReach(){}
    record Blaze(int x,int z,boolean lamp){}
    static final List<Blaze> TRAIL=List.of(
            new Blaze(2,-484,true),new Blaze(7,-495,false),
            new Blaze(17,-506,false),new Blaze(27,-516,false),
            new Blaze(38,-527,true),new Blaze(46,-539,false),
            new Blaze(56,-549,false),new Blaze(61,-557,true));

    // The block plan can be surveyed without starting a level or a registry.
    enum Part {
        CLEAR, PLINTH, FOOTING, UPRIGHT, CROSS, JOIST, CLOTH, CAP, LAMP,
        BOARD, ROOF_E, ROOF_W, BRACE_E, BRACE_W, SEAT, MAT,
        PILLOW, BLANKET, BENCH, RATIONS, LOGS, CACHE, STUMP;
        BlockState state(){
            return switch(this){
                case CLEAR -> AIR.defaultBlockState();
                case PLINTH -> COBBLESTONE.defaultBlockState();
                case FOOTING -> MOSSY_COBBLESTONE.defaultBlockState();
                case UPRIGHT -> STRIPPED_SPRUCE_LOG.defaultBlockState();
                case CROSS -> axis(DARK_OAK_LOG,EAST);
                case JOIST -> axis(SPRUCE_LOG,NORTH);
                case CLOTH -> ORANGE_WOOL.defaultBlockState();
                case CAP -> DARK_OAK_SLAB.defaultBlockState();
                case LAMP -> LANTERN.defaultBlockState().setValue(HANGING,true);
                case BOARD -> SPRUCE_PLANKS.defaultBlockState();
                case ROOF_E -> stair(DARK_OAK_STAIRS,EAST,false);
                case ROOF_W -> stair(DARK_OAK_STAIRS,WEST,false);
                case BRACE_E -> stair(SPRUCE_STAIRS,EAST,true);
                case BRACE_W -> stair(SPRUCE_STAIRS,WEST,true);
                case SEAT -> stair(SPRUCE_STAIRS,EAST,false);
                case MAT -> BROWN_CARPET.defaultBlockState();
                case PILLOW,BLANKET -> ORANGE_BED.defaultBlockState().setValue(HORIZONTAL_FACING,NORTH)
                        .setValue(BED_PART,this==PILLOW?BedPart.HEAD:BedPart.FOOT);
                case BENCH -> CRAFTING_TABLE.defaultBlockState();
                case RATIONS -> CAKE.defaultBlockState();
                case LOGS -> axis(BIRCH_LOG,NORTH);
                case STUMP -> BIRCH_LOG.defaultBlockState();
                case CACHE -> BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING,WEST);
            };
        }
    }
    interface Plan {
        void set(int x,int y,int z,Part part);
        default void box(int x1,int y1,int z1,int x2,int y2,int z2,Part part){
            for(int x=x1;x<=x2;x++)for(int z=z1;z<=z2;z++)
                for(int y=y1;y<=y2;y++)set(x,y,z,part);
        }
    }
    static void paint(Painter p){
        if(!p.intersects(2,-573,74,-484))return;
        draw(p.x0,p.z0,p::ground,(x,y,z,part)->{
            if(part==CACHE)BirchCache.stock(p);
            else p.set(x,y,z,part.state());
        });
        BirchCache.pen(p);
    }
    static void draw(int x0,int z0,IntBinaryOperator ground,Plan p){
        for(var b:TRAIL){
            int x=b.x,z=b.z;
            if(((x-x0|z-z0)&~15)!=0)continue;
            int y=ground.applyAsInt(x,z);
            p.set(x,y+1,z,FOOTING);
            p.set(x,y+2,z,CLOTH);
            if(b.lamp){
                p.set(x,y+3,z,UPRIGHT);
                // The first lantern faces the road. From the west its own
                // pillar used to hide the only light at the turning.
                int beam=b==TRAIL.get(0)?x-1:x+1;
                p.set(x,y+4,z,CROSS);p.set(beam,y+4,z,CROSS);
                p.set(beam,y+3,z,LAMP);
            }else p.set(x,y+3,z,CAP);
        }
        if(x0==64&&z0==-576)shelter(p);
    }
    private static void shelter(Plan p){
        // Solid earth tops are 99 or 100 here. The southern threshold meets
        // the level 100 approach without a stair, pit or change to the slope.
        p.box(69,100,-572,73,100,-566,BOARD);
        p.box(69,101,-572,73,104,-566,CLEAR);
        p.box(69,100,-566,73,100,-566,CROSS);
        p.box(69,101,-572,73,101,-572,FOOTING);
        p.box(69,102,-572,73,103,-572,BOARD);
        for(int x=69;x<=73;x+=4){
            p.box(x,101,-571,x,101,-568,JOIST);
            p.box(x,104,-572,x,104,-567,JOIST);
            for(int z=-572;z<=-567;z+=5){
                p.set(x,101,z,PLINTH);
                p.box(x,102,z,x,103,z,UPRIGHT);
            }
        }
        for(int z=-572;z<=-567;z+=5){
            p.box(69,104,z,73,104,z,CROSS);
            p.set(70,103,z,BRACE_W);
            p.set(72,103,z,BRACE_E);
            p.box(70,105,z,72,105,z,BOARD);
        }
        // Two overhanging gables, with the same orange flash as the trail.
        for(int x=68;x<=74;x++){
            int y=107-Math.abs(x-71);
            p.box(x,y,-573,x,y,-566,x<71?ROOF_E:x>71?ROOF_W:CAP);
            if(x==71)p.box(x,y-1,-573,x,y-1,-566,JOIST);
        }
        p.set(71,104,-566,CROSS);
        p.set(71,103,-566,LAMP);
        p.set(71,105,-566,CLOTH);
        p.set(70,101,-571,PILLOW);
        p.set(70,101,-570,BLANKET);
        p.set(72,101,-571,BENCH);
        p.set(72,101,-570,BOARD);
        // One vanilla cake per generated shelter. Its bites and the bed are
        // normal saved blocks; approaching or rejoining never restocks them.
        p.set(72,102,-570,RATIONS);
        p.set(72,101,-568,SEAT);
        p.box(71,101,-569,71,101,-568,MAT);
        p.set(69,101,-566,STUMP);
        p.set(68,101,-571,LOGS);
        p.set(68,101,-570,CACHE);
        p.set(68,101,-569,LOGS);
        p.set(68,102,-570,LOGS);
    }
}
