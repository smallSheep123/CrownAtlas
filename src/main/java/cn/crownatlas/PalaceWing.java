package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

import net.minecraft.world.level.block.state.properties.BedPart;

/** Workshop, storage and private quarters in the side buildings. */
final class PalaceWing {
    static void paint(PalaceBuildings b){
        var p=b.p;
        for(int s:Palace.BOTH){
            for(int d=-b.len+4;d<=-2;d+=5){
                int a=s*(b.width(d)-2);
                switch(b.q){
                    case ABBEY,LIBRARY -> {
                        b.box(a,1,d,5*s,5,d,BOOKSHELF);
                        b.put(4*s,1,d,LECTERN);
                        b.put(5*s,6,d,LANTERN);
                        if(b.q==PalacePlan.ABBEY)for(int i=4;i<=6;i++)b.put(s*i,1,d+2,NOTE_BLOCK);
                    }
                    case CARAVAN,REFUGE -> {
                        b.box(a,1,d,a-s,1,d+2,p.wood);
                        b.put(a,2,d,LANTERN);
                        if(b.q==PalacePlan.REFUGE){
                            b.put(a-s,2,d+1,BREWING_STAND);
                            b.put(a,2,d+2,POTTED_BLUE_ORCHID);
                            b.put(a-2*s,1,d,WATER_CAULDRON);
                        }else bed(b,a-2*s,d+1);
                    }
                    case GARRISON,ASSAY,SHIP -> {
                        b.box(a,1,d,a,3,d+2,p.stone);
                        b.put(a,2,d+1,b.q==PalacePlan.SHIP?BARREL:BLAST_FURNACE);
                        b.put(a-s,1,d+2,b.q==PalacePlan.GARRISON?FLETCHING_TABLE:SMITHING_TABLE);
                        b.put(a-s,1,d,b.q==PalacePlan.SHIP?CRAFTING_TABLE:ANVIL);
                        b.put(a,4,d+1,LANTERN);
                    }
                    case CLOTH,SIGNAL -> {
                        for(int k=0;k<=2;k++)b.pole(a,d+k,1,4,k==1?WHITE_WOOL:p.flag);
                        b.put(a-s,1,d+1,LOOM);
                        b.put(a-s,1,d,BARREL);
                    }
                    case SALT,SHEAF,AMBER -> {
                        Block load=b.q==PalacePlan.SHEAF?HAY_BLOCK:b.q==PalacePlan.SALT?CALCITE:HONEYCOMB_BLOCK;
                        b.box(a,1,d,a-s,3,d+2,load);
                        b.put(a-2*s,1,d,BARREL);
                        b.put(a-s,4,d+1,LANTERN);
                    }
                    case APIARY -> {
                        b.box(a,1,d,a-s,1,d+2,p.wood);
                        b.put(a,2,d,CANDLE);b.put(a-s,2,d+1,YELLOW_CANDLE);
                        b.put(a,2,d+2,HONEYCOMB_BLOCK);b.put(a-2*s,1,d,CAULDRON);
                    }
                    case STARS,EXCHANGE -> {
                        b.box(a,1,d,5*s,1,d+1,p.wood);
                        b.pole(a,d,2,6,BOOKSHELF);
                        b.put(5*s,1,d,CARTOGRAPHY_TABLE);
                        b.put(5*s,2,d+1,LANTERN);PalaceHall.bench(b,4*s,d,-s,0);
                    }
                }
            }
        }
        b.box(-1,1,4,1,1,4,p.wood);
        b.put(0,2,4,LANTERN);
        b.put(-1,1,4,BARREL);
        bed(b,3,3);
        b.box(-4,1,4,-3,4,5,BOOKSHELF);
    }
    private static void bed(PalaceBuildings b,int x,int d){
        BlockState state=WHITE_BED.defaultBlockState().setValue(HORIZONTAL_FACING,b.heading(0,1));
        b.put(x,1,d,state.setValue(BED_PART,BedPart.FOOT));
        b.put(x,1,d+1,state.setValue(BED_PART,BedPart.HEAD));
    }
}
