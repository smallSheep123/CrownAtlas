package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The burnt signal post above the red cut on the Goldvale road.
 * Its stairs, empty sight lines, hearth and barrel all fit one chunk.
 * Nothing is placed at load time, on a clock, or in a player's inventory. */
final class RidgeBeacon {
    private RidgeBeacon(){}
    static final int X=10672,Z=8544,LOW=151,HIGH=177;
    static final BlockPos CASK=new BlockPos(X+6,168,Z+8);
    static final String SEAL="crownatlas:ridge_beacon";
    static final int BREAD=2;
    enum Part { CLEAR, ROUGH, RED, CARVED, PALE, STAIR, CRACK, SLAB, SOOT,
        UPRIGHT, CROSS, JOIST, LINK, LIGHT, DROPLIGHT, EMBER, BARREL_SEAT }

    static Part at(int x,int y,int z){
        if(((x-X|z-Z)&~15)!=0||y<LOW||y>HIGH)return null;
        return Plan.parts[((y-LOW)<<8)|((z-Z)<<4)|(x-X)];
    }
    private static final class Plan {
        static final Part[] parts=new Part[(HIGH-LOW+1)*256];
        private static void put(int u,int y,int v,Part p){
            if(((u|v)&~15)!=0||y<LOW||y>HIGH)throw new IllegalStateException("signal post layout");
            parts[(y-LOW)<<8|v<<4|u]=p;
        }
        private static void stack(int u,int v,int a,int b,Part part){
            for(int y=a;y<=b;y++)put(u,y,v,part);
        }
        private static int ground(int u,int v){return Atlas.at(X+u,Z+v).y();}
        private static void wall(int u,int v,int top){
            int floor=ground(u,v);
            for(int y=min(floor-1,top);y<=top;y++){
                int stone=(u*47+v*71+y*11)%23;
                put(u,y,v,y==161||y==166?Part.PALE:stone<4?Part.CRACK:stone<11?Part.ROUGH:Part.RED);
            }
        }
        // Treads are specified in half-blocks at the feet. The western
        // stairs are recessed in the cliff; only those two rows are cut.
        private static void stair(int u,int v,int half){
            int y=half/2,rock=ground(u,v);
            stack(u,v,min(rock-1,y-2),y-2,Part.ROUGH);
            put(u,y-1,v,(u+v)%5==0?Part.PALE:Part.RED);
            put(u,y,v,(half&1)==0?Part.CLEAR:Part.STAIR);
            stack(u,v,y+1,max(y+3,rock+2),Part.CLEAR);
        }
        static {
            // Native red earth leads from the road to these first steps.
            for(int u=11;u<=12;u++)for(int v=9;v<=15;v++)stair(u,v,316-max(0,v-10));
            for(int v=9;v<=10;v++)for(int u=3;u<=10;u++)stair(u,v,316+min(7,11-u));
            for(int u=3;u<=4;u++)for(int v=4;v<=8;v++)stair(u,v,323+min(4,9-v));
            for(int v=4;v<=5;v++)for(int u=5;u<=9;u++)stair(u,v,327+min(4,u-4));
            for(int u=8;u<=9;u++)for(int v=6;v<=8;v++)stair(u,v,331+v-5);

            // Weathered mile stones on the spur, off the wheel tracks.
            for(int v=10;v<=14;v++){
                wall(13,v,157-(v-10)/2);
                if((v&1)==0)put(13,158-(v-10)/2,v,Part.SLAB);
            }
            wall(10,14,157);put(10,157,14,Part.CARVED);put(10,158,14,Part.LIGHT);
            wall(13,10,159);put(13,159,10,Part.CARVED);put(13,160,10,Part.LIGHT);

            // Broken west and north walls hug the higher ground.
            for(int v=4;v<=10;v++)wall(2,v,max(ground(2,v),169-(v-4)/2));
            for(int u=3;u<=9;u++)wall(u,3,max(ground(u,3),u<=5?170:167));
            wall(2,4,173);wall(2,5,172);wall(3,3,172);wall(4,3,171);
            for(int u=7;u<=9;u++){
                wall(u,3,u==8?166:171);
                if(u==8)stack(u,3,167,169,Part.CLEAR);
                put(u,170,3,Part.CROSS);
            }
            // Truncated inner pier. The surviving timber arm still hangs
            // out over the eastern steps, visibly clear of the fire basket.
            for(int u=5;u<=7;u++)for(int v=6;v<=7;v++)wall(u,v,172-2*(u-5));
            stack(5,7,172,176,Part.UPRIGHT);put(5,171,7,Part.CARVED);
            for(int u=6;u<=9;u++)put(u,175,7,Part.CROSS);
            put(6,173,7,Part.UPRIGHT);put(6,174,7,Part.CROSS);put(7,174,7,Part.CROSS);
            put(9,174,7,Part.LINK);put(9,173,7,Part.LINK);put(9,172,7,Part.DROPLIGHT);

            // East entrance and southern face with open, uneven embrasures.
            for(int v=4;v<=8;v++)wall(10,v,v==4?172:v==5?170:v==8?169:167);
            wall(10,11,169);
            for(int v=9;v<=10;v++){
                put(10,162,v,Part.JOIST);
                stack(10,v,163,167,Part.RED);
                put(10,168,v,Part.SLAB);
            }
            put(10,161,9,Part.DROPLIGHT);
            for(int u=3;u<=9;u++){
                wall(u,11,u==3?169:167);
                if(u==6||u==8)stack(u,11,163,165,Part.CLEAR);
                put(u,166,11,Part.CROSS);
                if(u==5||u==9)put(u,168,11,Part.CARVED);
                if(u==4||u==7||u==8)put(u,168,11,Part.SLAB);
            }
            for(int u:new int[]{4,7,10}){
                wall(u,12,u==4?166:u==7?164:162);
                put(u,u==4?167:u==7?165:163,12,Part.SLAB);
            }
            put(3,169,11,Part.SOOT);put(3,170,11,Part.EMBER);

            // The walkable ledge spans the entry tunnel, leaving both the
            // original rock shelf and the downhill slope visible through it.
            for(int u=5;u<=9;u++)for(int v=8;v<=10;v++){
                if(u>=8&&v==8)continue;
                put(u,166,v,Part.JOIST);
                put(u,167,v,(u+v)%4==0?Part.PALE:Part.RED);
                if(u>=8&&v==9)put(u,167,v,Part.STAIR);
                stack(u,v,168,170,Part.CLEAR);
            }
            for(int v=8;v<=10;v++)put(5,168,v,v==9?Part.SLAB:Part.CRACK);
            put(5,169,8,Part.LIGHT);put(6,168,8,Part.BARREL_SEAT);
        }
    }

    private static BlockState state(Part p){
        return switch(p){
            case CLEAR -> AIR.defaultBlockState();
            case ROUGH -> RED_SANDSTONE.defaultBlockState();
            case RED -> CUT_RED_SANDSTONE.defaultBlockState();
            case CARVED -> CHISELED_RED_SANDSTONE.defaultBlockState();
            case PALE -> CUT_SANDSTONE.defaultBlockState();
            case STAIR -> CUT_RED_SANDSTONE_SLAB.defaultBlockState();
            case CRACK -> CRACKED_STONE_BRICKS.defaultBlockState();
            case SLAB -> SANDSTONE_SLAB.defaultBlockState();
            case SOOT -> POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case UPRIGHT -> STRIPPED_DARK_OAK_LOG.defaultBlockState();
            case CROSS -> HouseFrame.axis(DARK_OAK_LOG,Direction.EAST);
            case JOIST -> HouseFrame.axis(DARK_OAK_LOG,Direction.SOUTH);
            case LINK -> CHAIN.defaultBlockState();
            case LIGHT -> LANTERN.defaultBlockState();
            case DROPLIGHT -> LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true);
            case EMBER -> CAMPFIRE.defaultBlockState();
            case BARREL_SEAT -> throw new IllegalStateException("use the sealed cask");
        };
    }

    static void paint(Painter p){
        if(p.x0!=X||p.z0!=Z||!p.localState(CASK.getX(),CASK.getY(),CASK.getZ()).isAir())return;
        for(int i=0;i<Plan.parts.length;i++){
            var piece=Plan.parts[i];
            if(piece!=null&&piece!=Part.BARREL_SEAT)p.set(X+(i&15),LOW+(i>>8),Z+(i>>4&15),state(piece));
        }
        p.stockBarrel(CASK,Direction.SOUTH,SEAL,new ItemStack(Items.BREAD,BREAD));
    }
    static boolean marked(CompoundTag data){
        return data.contains(SEAL,Tag.TAG_LONG)&&data.getLong(SEAL)==CASK.asLong();
    }
    static BarrelBlockEntity barrel(ServerLevel level){
        var c=level.getChunkSource().getChunkNow(X>>4,Z>>4);
        if(c==null||!c.getBlockState(CASK).is(BARREL))return null;
        return c.getBlockEntity(CASK,LevelChunk.EntityCreationType.CHECK) instanceof BarrelBlockEntity b&&
                marked(b.getPersistentData())?b:null;
    }
    static boolean protects(ServerLevel l,BlockPos pos){
        Part p=at(pos.getX(),pos.getY(),pos.getZ());
        return p!=null&&p!=Part.CLEAR&&barrel(l)!=null;
    }
}
