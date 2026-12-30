package cn.crownatlas;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.Half;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static cn.crownatlas.ReedVault.Part.*;

/** Reed Bay's west farm lane leads to the old sluice. Keep every moving
 * part in chunk (46,7). The stair and stone shell never depend on a
 * neighbouring chunk having been generated. No mutable world state here. */
final class ReedVault {
    private ReedVault(){}
    static final BlockPos WEST=new BlockPos(737,61,118);
    static final BlockPos EAST=new BlockPos(744,61,122);
    static final BlockPos RETURN=new BlockPos(746,61,120);
    static final BlockPos RELIC=new BlockPos(748,60,126);
    static final BlockPos SIGNATURE=new BlockPos(740,57,119);
    static final List<BlockPos> GATE=List.of(new BlockPos(741,60,124),new BlockPos(741,61,124),
            new BlockPos(742,60,124),new BlockPos(742,61,124));
    static final List<BlockPos> SHORTCUT=List.of(new BlockPos(745,60,118),new BlockPos(745,61,118));
    static final List<BlockPos> WATER=List.of(new BlockPos(740,59,119),new BlockPos(741,59,119),
            new BlockPos(742,59,119),new BlockPos(740,59,120),new BlockPos(741,59,120),new BlockPos(742,59,120));

    // The caller also checks the map preset and buried seal. Old saves
    // without the structure must not acquire an invisible protected area.
    static boolean protectedBlock(BlockPos p){
        int x=p.getX(),y=p.getY(),z=p.getZ();
        if(x>=736&&x<=750&&z>=115&&z<=130&&y>=57&&y<=65)return true;
        int h=175-z;
        return x>=737&&x<=741&&z>=105&&z<=115&&y>=h-1&&y<=h+4;
    }

    // The offline route check consumes the exact same block plan without
    // bootstrapping a registry. Only the painter resolves block states.
    enum Part {
        VOID,ASHLAR,WORN,MOSS,BROKEN,TRIM,KEYSTONE,DEEP,VEIN,MARBLE,CAP,
        FRAME,SHUT,SEAL,FLUID,POOL_LIGHT,LAMP,SOUL,HANG,DROP,RUBBLE,
        STEP_IN,STEP_UP,ARCH_E,ARCH_W,HANDLE_E,HANDLE_W,PLINTH;

        BlockState state(){
            return switch(this){
                case VOID->AIR.defaultBlockState();
                case ASHLAR->STONE_BRICKS.defaultBlockState();
                case WORN->PACKED_MUD.defaultBlockState();
                case MOSS->MOSSY_STONE_BRICKS.defaultBlockState();
                case BROKEN->CRACKED_STONE_BRICKS.defaultBlockState();
                case TRIM->POLISHED_ANDESITE.defaultBlockState();
                case KEYSTONE->CHISELED_STONE_BRICKS.defaultBlockState();
                case DEEP->DEEPSLATE_BRICKS.defaultBlockState();
                case VEIN->DARK_PRISMARINE.defaultBlockState();
                case MARBLE->CALCITE.defaultBlockState();
                case CAP->STONE_BRICK_SLAB.defaultBlockState();
                case FRAME->WAXED_WEATHERED_CUT_COPPER.defaultBlockState();
                case SHUT->WAXED_OXIDIZED_CUT_COPPER.defaultBlockState();
                case SEAL->CRYING_OBSIDIAN.defaultBlockState();
                case FLUID->net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
                case POOL_LIGHT->SEA_LANTERN.defaultBlockState();
                case LAMP->LANTERN.defaultBlockState();
                case SOUL->SOUL_LANTERN.defaultBlockState();
                case HANG->LANTERN.defaultBlockState().setValue(HANGING,true);
                case DROP->CHAIN.defaultBlockState();
                case RUBBLE->MOSSY_COBBLESTONE.defaultBlockState();
                case STEP_IN->stairs(Direction.NORTH,false);
                case STEP_UP->stairs(Direction.SOUTH,false);
                case ARCH_E->stairs(Direction.EAST,true);
                case ARCH_W->stairs(Direction.WEST,true);
                case HANDLE_E,HANDLE_W->LEVER.defaultBlockState().setValue(ATTACH_FACE,AttachFace.WALL)
                        .setValue(HORIZONTAL_FACING,this==HANDLE_E?Direction.EAST:Direction.WEST);
                case PLINTH->LODESTONE.defaultBlockState();
            };
        }
        private static BlockState stairs(Direction direction,boolean top){
            return STONE_BRICK_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,direction)
                    .setValue(HALF,top?Half.TOP:Half.BOTTOM);
        }
    }

    interface Plan {
        void set(int x,int y,int z,Part part);
        default void put(BlockPos p,Part part){set(p.getX(),p.getY(),p.getZ(),part);}
        default void box(int x,int y,int z,int x2,int y2,int z2,Part part){
            for(int i=x;i<=x2;i++)for(int k=z;k<=z2;k++)for(int j=y;j<=y2;j++)set(i,j,k,part);
        }
    }
    static void paint(Painter p){
        if(!p.intersects(735,47,750,130))return;
        draw(p.x0,p.z0,(x,y,z,part)->p.set(x,y,z,part.state()));
    }
    static void draw(int x0,int z0,Plan out){
        Plan p=(x,y,z,part)->{
            if(((x-x0|z-z0)&~15)==0)out.set(x,y,z,part);
        };
        if(z0<=104)lane(p);
        if(z0+15>=115)chambers(p);
        if(z0+15>=105&&z0<=115)descent(p);
    }

    private static void lane(Plan p){
        // One riser on the existing dirt track. Keep the street, house
        // frontages, field gates and the lane's cross paths entirely open.
        p.box(738,70,48,740,70,48,STEP_UP);
        for(int z:new int[]{47,63,88}){
            int x=z==63?741:737;
            p.set(x,71,z,RUBBLE);p.set(x,72,z,FRAME);
            p.set(x,73,z,z==47?LAMP:CAP);
        }
        for(int z=92;z<=104;z++){
            p.set(739,70,z,z%4==0?MOSS:WORN);
            if(z%3!=0)p.set(738,70,z,z%4==1?BROKEN:WORN);
            if(z%4!=1)p.set(740,70,z,z%3==0?TRIM:WORN);
        }
        // A broken lintel and twin lights repeat the copper collar of
        // the submerged entrance. The eastern return has fallen away.
        for(int x=735;x<=743;x++)for(int z=101;z<=104;z++)
            p.set(x,70,z,x==739?TRIM:(x+z)%3==0?MOSS:ASHLAR);
        for(int x:new int[]{736,742}){
            p.box(x,71,102,x,73,103,ASHLAR);
            p.set(x,71,102,MOSS);p.set(x,72,102,FRAME);
            p.set(x,74,102,KEYSTONE);p.set(x,74,103,TRIM);
            p.set(x,75,102,x==736?BROKEN:CAP);
            p.set(x,71,101,RUBBLE);p.set(x,72,101,LAMP);
        }
        p.box(737,75,102,741,75,102,TRIM);
        p.set(737,74,102,ARCH_W);p.set(741,74,102,ARCH_E);
        p.set(739,75,102,FRAME);p.set(739,76,102,KEYSTONE);
        p.set(738,76,102,CAP);p.set(740,76,102,CAP);
        p.set(735,71,103,MOSS);p.set(735,72,103,BROKEN);p.set(743,71,104,CAP);
    }
    private static void descent(Plan p){
        // RelicVault's three-wide stair, mirrored for a southward descent.
        // Leave at least three full blocks above every upper tread.
        for(int i=0;i<11;i++){
            int z=105+i,h=70-i;
            p.box(737,h-1,z,741,h-1,z,ASHLAR);
            p.box(738,h,z,740,h+3,z,VOID);
            p.box(738,h,z,740,h,z,STEP_IN);
            for(int x:new int[]{737,741}){
                p.box(x,h,z,x,i<4?71:h+4,z,i%3==1?FRAME:ASHLAR);
                if(i<4)p.set(x,72,z,i==0?LAMP:CAP);
                else p.set(x,h+1,z,i%2==0?MOSS:TRIM);
            }
            if(i>=4){
                p.box(738,h+4,z,740,h+4,z,i%3==1?FRAME:TRIM);
                if(i==5||i==9)p.set(i==5?737:741,h+2,z,POOL_LIGHT);
            }
        }
    }

    private static void chambers(Plan p){
        // Sealed perimeter, lined crown and a dry circuit like Crypt.
        // Leave solid rock above the vault, including under the fields.
        p.box(736,57,115,750,59,130,DEEP);
        p.box(736,60,115,750,65,130,ASHLAR);
        p.box(737,60,116,744,64,123,VOID);
        p.box(746,60,116,749,64,123,VOID);
        p.box(737,60,125,749,64,129,VOID);
        p.box(746,60,124,749,64,124,VOID);
        for(int x=737;x<=749;x++)for(int z=116;z<=129;z++){
            p.set(x,59,z,(x*3+z*7)%11<2?BROKEN:TRIM);
            if(z==117||z==122||z==127)p.set(x,64,z,FRAME);
        }
        for(int x:new int[]{736,745,750})for(int z=116;z<=123;z++){
            p.set(x,60,z,z%3==0?MOSS:VEIN);
            p.set(x,61,z,z%4==0?BROKEN:FRAME);
        }
        // Two distinct marks in the discoloured masonry identify the
        // handles. The same narrow bands run down to the water's edge.
        for(int x:new int[]{736,745}){
            int z=x==736?118:122;
            p.box(x,61,z,x,63,z,TRIM);
            p.set(x,61,z,KEYSTONE);p.set(x,62,z,VEIN);
            if(x==745)p.set(x,63,z,VEIN);
        }
        p.box(737,59,118,739,59,118,VEIN);
        p.box(743,59,122,744,59,122,VEIN);
        p.box(743,59,120,743,59,121,VEIN);
        for(var pos:WATER){
            p.put(pos.below(),pos.getX()==741?VEIN:POOL_LIGHT);
            p.put(pos,FLUID);
        }
        p.put(SIGNATURE,SEAL);
        for(int x:new int[]{740,743}){
            p.box(x,60,124,x,63,124,TRIM);p.set(x,61,124,FRAME);
        }
        p.box(741,62,124,742,62,124,KEYSTONE);
        p.set(745,62,118,KEYSTONE);
        for(var pos:GATE)p.put(pos,SHUT);
        for(var pos:SHORTCUT)p.put(pos,SHUT);
        p.put(RETURN.west(),KEYSTONE);
        p.put(WEST,HANDLE_E);p.put(EAST,HANDLE_W);p.put(RETURN,HANDLE_E);

        // Stone biers with calcite lids flank an unobstructed cross aisle.
        for(int x:new int[]{738,742,747}){
            p.box(x-1,60,128,x+1,60,128,DEEP);
            p.box(x-1,61,128,x+1,61,128,MARBLE);
            p.set(x-1,62,128,CAP);p.set(x+1,62,128,CAP);
            p.set(x,62,128,SOUL);p.set(x,62,130,KEYSTONE);
        }
        p.box(749,60,125,749,62,127,VEIN);
        p.set(749,61,126,KEYSTONE);
        p.set(748,59,126,FRAME);p.put(RELIC,PLINTH);
        p.set(748,60,125,CAP);p.set(748,60,127,CAP);
        for(int[] light:new int[][]{{739,117},{743,122},{748,117},{747,122},{741,127},{748,127}}){
            p.set(light[0],63,light[1],DROP);p.set(light[0],62,light[1],HANG);
        }
    }
}
