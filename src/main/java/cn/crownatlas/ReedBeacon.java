package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import static java.lang.Math.*;

/** Weathered way up to the abandoned signal post. These are generation
 * coordinates, never a required navigation path for player or infantry. */
final class ReedBeacon {
    static final BlockPos CASK=new BlockPos(1061,97,86);
    private static final BlockPos PIER=new BlockPos(1064,100,87);

    static boolean present(ServerLevel l){
        // Also works after the barrel has been emptied. Do not advertise
        // the ruins in an older save or request a chunk to look for them.
        return l.hasChunkAt(PIER)&&l.getBlockState(PIER).is(Blocks.STRIPPED_DARK_OAK_LOG)&&
                l.getBlockState(PIER.below()).is(Blocks.CHISELED_STONE_BRICKS);
    }

    /** Ground plus a few worn half-steps. Heights are in half-blocks below
     * the feet. The two openings in the forest are not a second king's road. */
    static int tread(int x,int z){
        if(abs(x-1080)<=1&&z>=46&&z<=85){
            if(x==1079&&z>=83)return 179;
            if(z<55)return 166+max(0,z-46);
            return z<58?174:z==58?175:z<68?176:z==68?177:178;
        }
        if(abs(x-1008)<=1&&z>=46&&z<=85)
            return z<50?148:z==50?149:z<54?150:z==54?151:152;
        if(abs(x-1072)<=1&&z>=85&&z<=109)
            return z<92?186-(z-84):z<101?178:z==101?177:z<107?176:z==107?175:174;
        if(abs(z-84)<=1&&x>1009&&x<1079)
            return x<=1055?min(192,max(152,x-863)):192-max(0,x-1066);
        return -1;
    }

    static boolean leaveOpen(int x,int z){
        if(x<1002||x>1085||z<40||z>115)return false;
        if(z<=89&&(abs(x-1080)<=5||abs(x-1008)<=5)||abs(z-84)<=5||
                z>=84&&abs(x-1072)<=5||x>=1052&&x<=1072&&z>=76&&z<=92)return true;
        // Narrow the trees directly below the broken, north-west embrasure.
        return z<=80&&abs(x-(1030+(z-40)*.71))<5;
    }

    static void paint(Painter p){
        if(!p.intersects(1005,46,1083,109))return;
        for(int x=p.x0;x<p.x0+16;x++)for(int z=p.z0;z<p.z0+16;z++){
            int h=tread(x,z);
            if(h<0)continue;
            int y=h/2,old=p.ground(x,z);
            if(old!=y)p.box(x,min(old,y),z,x,y,z,Blocks.DIRT);
            p.box(x,y+1,z,x,y+3,z,Blocks.AIR);
            if(old!=y)p.set(x,y,z,Blocks.GRASS_BLOCK);
            if((h&1)!=0)p.set(x,y+1,z,(x+z)%3==0?Blocks.MOSSY_COBBLESTONE_SLAB:Blocks.ANDESITE_SLAB);
        }
        // A matched pair of old cairns on the uphill side of the highway.
        cairn(p,1082,49);cairn(p,1006,49);
        cairn(p,1082,82);cairn(p,1006,85);
        if(p.x0!=1056||p.z0!=80||p.localState(1061,97,86).is(Blocks.BARREL))return;
        crown(p);
    }

    private static void cairn(Painter p,int x,int z){
        if(!p.intersects(x,z,x,z))return;
        int y=p.ground(x,z);
        p.set(x,y+1,z,Blocks.MOSSY_COBBLESTONE);
        p.set(x,y+2,z,Blocks.CHISELED_STONE_BRICKS);
        p.set(x,y+3,z,Blocks.LANTERN);
    }

    private static void crown(Painter p){
        // One chunk owns the post, both gaps, and its one set of stores.
        for(int x=1056;x<=1066;x++)for(int z=80;z<=88;z++){
            if(abs(x-1061)+abs(z-84)>7)continue;
            p.box(x,p.ground(x,z),z,x,95,z,Blocks.COBBLESTONE);
            p.set(x,96,z,(x+3*z)%5==1?Blocks.CRACKED_STONE_BRICKS:
                    (x+z)%4==0?Blocks.MOSSY_STONE_BRICKS:Blocks.STONE_BRICKS);
            p.box(x,97,z,x,99,z,Blocks.AIR);
        }
        // Short staircase on the inside, no jump needed. The north-west
        // slit looks down on the original sentry, not a marker or a copy.
        for(int x=1057;x<=1066;x++){
            int rise=min(6,1067-x);
            for(int z=81;z<=82;z++){
                if(rise>1)p.box(x,97,z,x,96+rise/2,z,Blocks.STONE_BRICKS);
                if((rise&1)!=0)p.set(x,97+rise/2,z,Blocks.STONE_BRICK_SLAB);
            }
        }
        p.box(1058,97,80,1062,99,80,Blocks.MOSSY_STONE_BRICKS);
        p.set(1058,100,80,Blocks.STONE_BRICK_SLAB);
        p.set(1059,100,80,Blocks.STONE_BRICK_SLAB);
        p.box(1060,100,80,1061,101,80,Blocks.STONE_BRICKS);
        p.box(1056,97,82,1056,100,82,Blocks.MOSSY_STONE_BRICKS);
        p.set(1056,101,82,Blocks.COBBLESTONE_WALL);
        p.box(1063,97,80,1064,100,80,Blocks.CRACKED_STONE_BRICKS);
        p.set(1063,101,80,Blocks.LANTERN);
        p.box(1066,97,86,1066,99,86,Blocks.MOSSY_STONE_BRICKS);
        p.box(1057,97,86,1057,100,86,Blocks.STONE_BRICKS);
        p.box(1058,97,87,1058,99,87,Blocks.CRACKED_STONE_BRICKS);
        p.box(1059,97,88,1061,97,88,Blocks.MOSSY_STONE_BRICKS);
        p.set(1059,98,88,Blocks.STONE_BRICK_SLAB);
        p.set(1060,97,86,Blocks.SPRUCE_STAIRS);
        p.set(1062,97,86,Blocks.OAK_LOG);
        p.set(1062,98,86,Blocks.LANTERN);
        p.box(1064,97,87,1064,98,87,Blocks.MOSSY_STONE_BRICKS);
        p.set(1064,99,87,Blocks.CHISELED_STONE_BRICKS);
        p.box(1064,100,87,1064,105,87,Blocks.STRIPPED_DARK_OAK_LOG);
        p.box(1065,104,87,1067,104,87,Blocks.ORANGE_WOOL);
        p.box(1065,103,87,1066,103,87,Blocks.RED_WOOL);
        p.set(1065,102,87,Blocks.ORANGE_WOOL);
        p.set(1064,106,87,Blocks.LANTERN);
        p.stockBarrel(CASK,Direction.NORTH,new ItemStack(Items.BREAD,2),new ItemStack(Items.ARROW,4));
    }
}
