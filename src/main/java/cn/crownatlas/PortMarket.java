package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Port.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Small trades on the apron. Keep a continuous walking route behind the
 * mooring posts. The open areas form the working fronts of the big halls. */
final class PortMarket {
    private PortMarket(){}
    static void trade(Port b){
        switch(b.variant){
            case 0 -> {
                awning(b,-21,139,BLUE_WOOL,false);PortQuay.rack(b,-47,139,-1);
                cloth(b,19,140,BLUE_WOOL);cloth(b,52,139,LIGHT_GRAY_WOOL);
                sheaves(b,28,140);
            }
            case 1 -> {
                winch(b,-39,141);timber(b,-19);cloth(b,16,139,LIGHT_BLUE_WOOL);
                awning(b,29,140,CYAN_WOOL,true);PortQuay.rack(b,50,139,1);
            }
            case 2 -> {
                awning(b,-41,140,ORANGE_WOOL,true);jars(b,-17,139);
                sheaves(b,-27,142);awning(b,16,139,RED_WOOL,false);
            }
            case 3 -> {
                PortQuay.rack(b,-45,139,-1);PortQuay.rack(b,-30,139,-1);
                awning(b,-16,139,GREEN_WOOL,false);basket(b,20,141);
                timber(b,41);
            }
            case 4 -> {
                timber(b,35);timber(b,-34);winch(b,-17,140);
                ice(b,-47);ice(b,19);
            }
            case 5 -> {
                awning(b,-29,140,DARK_OAK_PLANKS,true);basket(b,-47,140);
                winch(b,39,140);PortQuay.crate(b,23,67,137);
            }
            case 6 -> {
                for(int k:new int[]{-49,-32,-16})evaporator(b,k,140);
                awning(b,23,139,LIGHT_BLUE_WOOL,true);jars(b,41,139);
            }
            case 7 -> {
                for(int side:BOTH){
                    int west=side<0?0:4;
                    awning(b,side*(24+west),139,side<0?BLUE_WOOL:RED_WOOL,side>0);
                    sheaves(b,side*(38+west),141);
                }
                winch(b,-15,139);basket(b,49,141);
            }
            case 8 -> {
                awning(b,-40,141,RED_WOOL,true);jars(b,-19,140);
                basket(b,21,142);cloth(b,50,142,YELLOW_WOOL);
            }
        }
        int side=(b.variant&1)==0?-1:1;
        b.post(side*8,145,67,68,STONE_BRICKS);
        b.flag(side*8,145,69,b.variant==7?77:75,side,b.dye);
    }

    private static void awning(Port b,int x,int z,Block cloth,boolean counting){
        if(!b.near(x,z,6,5))return;
        boolean slate=cloth==DARK_OAK_PLANKS;
        for(int s:BOTH){
            for(int a:BOTH){
                b.post(x+s*4,z+a*2,67,71,STRIPPED_DARK_OAK_LOG);
                b.set(x+s*4,67,z+a*2,STONE_BRICKS);
            }
            b.beam(x-5,71,z+s*2,x+5,SPRUCE_LOG);
            b.girder(x+s*4,72,z-3,z+3,STRIPPED_SPRUCE_LOG);
            b.lamp(x+s*4,71,z+3);
        }
        for(int i=-5;i<=5;i++)for(int j=-3;j<=3;j++){
            int h=74-(abs(j)+1)/2;
            if(slate){
                if(j==0)b.set(x+i,h,z,DEEPSLATE_TILES);
                else b.set(x+i,h,z+j,RoofTile.lay(DEEPSLATE_TILE_STAIRS,j<0?b.out:b.in,
                    abs(j)%2==0?RoofTile.Profile.LOW:RoofTile.Profile.HIGH));
            }else{
                Block face=floorMod(i+1,4)<2?cloth:WHITE_WOOL;
                b.set(x+i,h,z+j,face);
                if(j==3&&(i&1)==0)b.set(x+i,h-1,z+j,face);
            }
        }
        b.beam(x-4,73,z,x+4,STRIPPED_DARK_OAK_LOG);
        b.box(x-3,67,z+2,x+3,67,z+2,SPRUCE_PLANKS);
        if(counting){
            b.set(x,67,z+2,CARTOGRAPHY_TABLE);
            b.set(x-2,68,z+2,LANTERN);
            b.box(x+1,68,z+2,x+2,68,z+2,WHITE_CARPET);
            b.box(x-3,67,z-2,x,68,z-2,BOOKSHELF);
            b.set(x+2,67,z-2,LOOM);
        }else{
            b.set(x,67,z+2,SMOKER);
            b.set(x-2,68,z+2,FLOWER_POT);
            b.set(x+2,68,z+2,DRIED_KELP_BLOCK);
            b.box(x-3,67,z-2,x-2,68,z-1,HAY_BLOCK);
            b.box(x+2,67,z-2,x+3,67,z-2,PUMPKIN);
        }
    }
    private static void timber(Port b,int x){
        for(int i=0;i<4;i++)b.girder(x+i-2,67,137,144,SPRUCE_LOG);
        for(int i=0;i<2;i++)b.girder(x+i-1,68,137,144,STRIPPED_SPRUCE_LOG);
        for(int v:new int[]{138,143}){
            b.beam(x-2,69,v,x+1,DARK_OAK_LOG);
            for(int s:BOTH)b.post(x+(s>0?2:-3),v,67,69,DARK_OAK_FENCE);
        }
    }
    private static void winch(Port b,int x,int z){
        for(int s:BOTH){
            b.girder(x+s*2,67,z-2,z+2,STRIPPED_SPRUCE_LOG);
            b.post(x+s*2,z,68,71,STRIPPED_DARK_OAK_LOG);
        }
        b.beam(x-3,70,z,x+3,STRIPPED_DARK_OAK_LOG);
        b.box(x-1,69,z-1,x+1,71,z+1,STRIPPED_BIRCH_LOG);
        for(int v=-1;v<=1;v++)b.beam(x-1,71,z+v,x+1,STRIPPED_BIRCH_LOG);
        b.girder(x+3,70,z-2,z+2,DARK_OAK_LOG);
        b.post(x+3,z,68,72,STRIPPED_DARK_OAK_LOG);
        b.set(x-2,72,z,LANTERN);
        for(int j=1;j<=3;j++)b.set(x,70-j,z+1+j,CHAIN);
        b.set(x,67,z+5,ANVIL);
    }
    private static void cloth(Port b,int x,int z,Block dye){
        for(int i:BOTH)b.post(x+i*4,z,67,71,DARK_OAK_FENCE);
        b.beam(x-4,72,z,x+4,STRIPPED_SPRUCE_LOG);
        for(int s:new int[]{-3,1})b.box(x+s,69,z,x+s+2,71,z,s<0?WHITE_WOOL:dye);
        b.box(x-2,67,z+1,x+2,67,z+2,STRIPPED_BIRCH_WOOD);
        b.box(x-1,68,z+1,x+1,68,z+2,dye);b.set(x-3,67,z+1,LOOM);
    }
    private static void evaporator(Port b,int x,int z){
        b.box(x-5,67,z-3,x+5,67,z+3,STRIPPED_OAK_WOOD);
        b.box(x-4,67,z-2,x+4,67,z+2,CALCITE);
        b.girder(x,67,z-2,z+2,DARK_OAK_LOG);
        b.box(x+2,68,z-1,x+3,68,z+1,WHITE_CONCRETE_POWDER);
        b.set(x-4,68,z-2,LANTERN);
    }
    private static void sheaves(Port b,int x,int z){
        PortQuay.crate(b,x-2,67,z-2);PortQuay.crate(b,x-2,69,z-2);
        b.box(x,67,z-1,x+3,68,z+1,HAY_BLOCK);
        b.box(x,69,z-1,x+1,69,z,HAY_BLOCK);
    }
    private static void jars(Port b,int x,int z){
        for(int j=-1;j<=1;j++){
            int u=x+j*3;
            b.box(u-1,67,z-1,u+1,67,z+1,POLISHED_GRANITE);
            b.set(u,68,z,j==0?ORANGE_TERRACOTTA:RED_TERRACOTTA);
            b.set(u,69,z,FLOWER_POT);
        }
    }
    private static void basket(Port b,int x,int z){
        for(int s:BOTH){
            b.girder(x+s*2,67,z-2,z+2,STRIPPED_OAK_LOG);
            b.post(x+s*2,z-2,68,70,SPRUCE_FENCE);
        }
        b.beam(x-3,71,z-2,x+3,SPRUCE_LOG);
        b.lamp(x,70,z-2);
        b.box(x-1,67,z-1,x+1,67,z+1,BAMBOO_MOSAIC);
        b.box(x,68,z-1,x+1,68,z+1,DRIED_KELP_BLOCK);
    }
    private static void ice(Port b,int x){
        b.box(x-4,67,136,x+4,67,141,DARK_OAK_PLANKS);
        b.box(x-3,68,137,x+3,68,140,PACKED_ICE);
        b.box(x-2,69,138,x+1,69,139,BLUE_ICE);
        b.box(x-2,70,138,x+1,70,139,WHITE_CARPET);
    }
}
