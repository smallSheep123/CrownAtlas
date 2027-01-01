package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import static java.lang.Math.abs;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING;

/** The west pool has a one-block-deep sill. Both passages keep the
 * original mud bed and water height. Only the loan berth needs two deep. */
final class FenWatch {
    private FenWatch(){}
    static final BlockPos CASK=new BlockPos(524,68,362);
    static final BlockPos BEACON=new BlockPos(550,68,221);
    static final int GATE=305;
    private static final int[] WEST={211,562,235,554,267,534,292,520,318,520,342,514,360,513};
    private static final int[] EAST={278,544,294,531,316,531,338,515,360,513};
    private static final int[] STAKES={546,242,525,269,514,289,510,330,508,348,539,293,553,268};

    static boolean waterway(int x,int z){
        if(x<508||x>590||z<207||z>363)return false;
        if(z>=266&&z<=282&&x>=540&&x<=589)return true;
        return abs(x-CreekLanding.line(WEST,z))<=4||z>=274&&abs(x-CreekLanding.line(EAST,z))<=4;
    }
    static boolean leaveOpen(int x,int z){
        return x>=505&&x<=545&&z>=284&&z<=371;
    }
    static boolean southbound(ServerLevel l,ServerPlayer p,BridgeSkiff skiff){
        if(skiff.getZ()<194||skiff.getZ()>217||skiff.getX()<552||skiff.getX()>570||
                skiff.getLookAngle().z<.3||!l.isPositionEntityTicking(BEACON))return false;
        return l.getBlockState(BEACON).is(YELLOW_WOOL)&&l.getBlockState(BEACON.above()).is(LANTERN)&&
                l.getBlockState(BEACON.below()).is(CHISELED_STONE_BRICKS)&&StoneFerry.reachable(p,BEACON);
    }

    static void paint(Painter p){
        if(!p.intersects(508,221,553,365))return;
        if(p.intersects(550,221,550,221)){
            p.box(550,64,221,550,66,221,STRIPPED_DARK_OAK_LOG);
            p.set(550,67,221,CHISELED_STONE_BRICKS);
            p.set(550,68,221,YELLOW_WOOL);p.set(550,69,221,LANTERN);
        }
        for(int i=0;i<STAKES.length;i+=2){
            int x=STAKES[i],z=STAKES[i+1];
            if(!p.intersects(x,z,x,z))continue;
            p.set(x,64,z,STRIPPED_DARK_OAK_LOG);p.set(x,65,z,YELLOW_WOOL);p.set(x,66,z,LANTERN);
        }
        if(p.intersects(513,GATE-2,539,GATE+2))arches(p);
        if(p.x0==512&&p.z0==352)watch(p);
    }

    // Eight clear columns under each arch. The hanging lights are above
    // head height, including when a rider turns broadside under the gate.
    private static void arches(Painter p){
        for(int x:new int[]{515,526,537}){
            p.box(x-1,64,GATE-1,x+1,68,GATE+1,MOSSY_STONE_BRICKS);
            p.box(x-1,66,GATE-1,x+1,66,GATE+1,STONE_BRICKS);
            p.box(x-1,69,GATE-1,x+1,70,GATE+1,CRACKED_STONE_BRICKS);
            for(int z:new int[]{GATE-2,GATE+2}){
                p.box(x,64,z,x,67,z,COBBLESTONE);
                p.set(x,68,z,CHISELED_STONE_BRICKS);p.set(x,69,z,LANTERN);
            }
            p.box(x,71,GATE-1,x,x==526?73:71,GATE+1,MOSSY_STONE_BRICKS);
            if(x==526){p.set(x,74,GATE,YELLOW_WOOL);p.set(x,75,GATE,LANTERN);}
        }
        for(int base:new int[]{517,528}){
            for(int i=0;i<8;i++){
                int edge=Math.min(i,7-i);
                int bottom=edge==0?67:edge==1?68:69;
                p.box(base+i,bottom,GATE-1,base+i,70,GATE+1,STONE_BRICKS);
                if((i+base)%3!=0)p.set(base+i,71,GATE,MOSSY_STONE_BRICK_SLAB);
            }
            p.set(base+3,68,GATE,CHAIN);
            p.set(base+3,67,GATE,LANTERN.defaultBlockState().setValue(HANGING,true));
        }
    }

    // The loan, stair, upper platform and its only stock fit in one
    // generation chunk. No placement or repair runs when an old save loads.
    private static void watch(Painter p){
        for(int x=517;x<=522;x++){
            int y=64+(x-517)/2;
            p.box(x,64,358,x,y,362,MOSSY_STONE_BRICKS);
            if((x&1)==0)p.box(x,y+1,358,x,y+1,362,STONE_BRICK_SLAB);
            for(int z:new int[]{358,362}){
                p.set(x,y+1,z,STONE_BRICKS);
                if((x&1)==0)p.set(x,y+2,z,MOSSY_STONE_BRICK_SLAB);
            }
        }
        p.box(523,65,355,527,67,365,MOSSY_STONE_BRICKS);
        p.box(523,67,355,527,67,365,STONE_BRICKS);
        for(int z:new int[]{355,365}){
            p.box(523,68,z,527,68,z,CRACKED_STONE_BRICKS);
            for(int x:new int[]{523,527}){
                p.box(x,64,z,x,71,z,MOSSY_STONE_BRICKS);
                p.set(x,70,z,CHISELED_STONE_BRICKS);
            }
        }
        p.box(527,68,356,527,68,364,STONE_BRICKS);
        p.box(523,68,356,523,68,358,STONE_BRICKS);
        p.box(523,68,362,523,68,364,STONE_BRICKS);
        p.box(524,68,363,524,71,363,STRIPPED_DARK_OAK_LOG);
        p.box(523,72,355,527,72,365,WAXED_WEATHERED_CUT_COPPER_SLAB);
        p.box(524,72,356,526,72,364,WAXED_WEATHERED_CUT_COPPER);
        p.box(525,73,356,525,73,364,WAXED_OXIDIZED_CUT_COPPER_SLAB);
        p.box(526,73,361,526,76,361,DARK_OAK_FENCE);
        p.set(526,77,361,YELLOW_WOOL);p.set(526,78,361,LANTERN);
        p.set(525,71,358,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
}
