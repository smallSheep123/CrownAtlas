package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** A magistrate works at a bench, chapter table, map or chair, according to
 * the city. The last two blocks before the seat stay clear for a visitor. */
final class PalaceHall {
    static void paint(PalaceBuildings b){
        var p=b.p;int w=b.w,h=b.h;
        for(int s:Palace.BOTH){
            for(int d=-b.len+6;d<=0;d+=6){
                if(b.q==PalacePlan.ABBEY&&abs(d+25)<=3)continue;
                int i=s*(b.width(d)-3);
                if(abs(i)<=4)continue;
                if(b.form==PalaceBuildings.Form.AISLES||b.q==PalacePlan.EXCHANGE||b.q==PalacePlan.SHIP){
                    b.pole(i,d,1,h-1,p.frame);
                    b.box(i-1,1,d-1,i+1,2,d+1,p.stone);
                    b.box(i-1,h-4,d-1,i+1,h-3,d+1,p.light);
                    b.put(i-s,4,d,SHROOMLIGHT);
                    b.put(i-s,5,d,p.light);
                }
            }
            for(int d=-b.len+4;d<=-5;d+=6){
                int a=b.width(d)-2;
                switch(b.q){
                    case ABBEY,REFUGE -> {
                        if(abs(d+25)>3)for(int k=4;k<=a-3;k++)bench(b,k*s,d,0,-1);
                        if(b.q==PalacePlan.REFUGE)b.put(a*s,1,d,LECTERN);
                    }
                    case LIBRARY -> {
                        b.box(6*s,1,d,a*s,6,d,BOOKSHELF);
                        b.put(5*s,1,d,LECTERN);b.put(6*s,7,d,LANTERN);
                    }
                    case ASSAY,GARRISON -> {
                        b.box((a-2)*s,1,d,a*s,3,d+2,p.stone);
                        b.put((a-2)*s,2,d+1,SHROOMLIGHT);
                        b.put((a-1)*s,4,d+1,b.q==PalacePlan.ASSAY?RAW_IRON_BLOCK:ANVIL);
                        b.put((a-3)*s,1,d+1,SMITHING_TABLE);
                    }
                    case STARS -> {
                        b.pole((a-1)*s,d,1,4,BOOKSHELF);
                        b.put((a-2)*s,1,d,CARTOGRAPHY_TABLE);
                        b.put((a-1)*s,5,d,LANTERN);
                    }
                    case APIARY,CARAVAN -> {
                        b.box((a-2)*s,1,d,a*s,1,d+1,p.wood);
                        b.put(a*s,2,d,POTTED_FERN);
                        b.put((a-2)*s,2,d+1,LANTERN);
                        bench(b,(a-3)*s,d,-s,0);
                    }
                    default -> {
                        b.box(5*s,1,d,a*s,1,d+1,p.wood);
                        b.put(5*s,2,d,LANTERN);
                        if(b.q==PalacePlan.SHIP)b.put(7*s,2,d+1,CAKE);
                        else b.put((a-1)*s,1,d+1,b.q==PalacePlan.SHEAF?BARREL:CARTOGRAPHY_TABLE);
                        for(int k=5;k<a;k+=2)bench(b,k*s,d-1,0,-1);
                    }
                }
            }
        }
        switch(b.q){
            case AMBER,EXCHANGE,SALT,SHEAF,CLOTH -> {
                // The clerk sits behind a return counter; barrels and ledgers
                // are close to hand. No raised royal throne here.
                b.box(-6,1,2,6,1,2,p.wood);
                for(int s:Palace.BOTH){
                    b.box(s*6,1,-2,s*6,1,1,p.wood);
                    b.box(s*3,1,5,s*6,4,5,BOOKSHELF);
                    b.put(s*5,2,2,LANTERN);b.put(s*4,1,2,LECTERN);
                }
                b.put(1,1,2,CARTOGRAPHY_TABLE);bench(b,0,4,0,1);
                scale(b,0,5,7);
            }
            case SHIP,SIGNAL,GARRISON -> {
                chair(b);
                for(int s:Palace.BOTH){
                    b.pole(4*s,4,1,10,p.frame);b.pole(5*s,4,4,9,p.flag);
                    b.box(3*s,2,3,5*s,2,3,p.metal);
                    b.put(4*s,3,3,LANTERN);b.put(3*s,1,1,CARTOGRAPHY_TABLE);
                }
                if(b.q==PalacePlan.SHIP){
                    for(int a=-7;a<=7;a++){
                        int y=9+a*a/13;
                        b.pole(a,-17,y,y+1,p.wood);
                        if(abs(a)<6)b.put(a,y+2,-17,p.frame);
                    }
                    b.box(-6,13,-17,6,13,-17,p.frame);
                    b.pole(0,-17,12,16,p.light);
                    for(int a=-5;a<=5;a++)b.pole(a,-17,14,16,abs(a)%3==0?p.flag:WHITE_WOOL);
                }
            }
            case STARS -> {
                b.box(-3,1,2,3,1,3,p.light);b.put(0,2,2,LECTERN);
                for(int a=-8;a<=8;a++)for(int y=1;y<=17;y++){
                    int d=a*a+(y-9)*(y-9);
                    if(d>42&&d<=64||y==9||a==0)b.put(a,y,5,p.metal);
                    if(d<7)b.put(a,y,4,SHROOMLIGHT);
                }
            }
            case ASSAY -> {
                b.box(-6,1,2,6,1,3,POLISHED_BLACKSTONE_BRICKS);
                for(int s:Palace.BOTH){
                    b.put(3*s,2,2,ANVIL);b.put(6*s,2,2,LANTERN);
                    b.pole(5*s,5,1,10,p.frame);
                    b.pole(4*s,5,2,9,SHROOMLIGHT);
                    b.pole(4*s,4,2,9,IRON_BARS);
                }
                scale(b,0,4,9);
            }
            case LIBRARY,REFUGE,APIARY -> {
                b.box(-4,1,2,4,1,2,p.wood);
                b.put(0,1,2,LECTERN);b.put(2,2,2,LANTERN);bench(b,0,4,0,1);
                for(int s:Palace.BOTH){
                    b.box(3*s,1,5,6*s,7,5,BOOKSHELF);
                    b.put(4*s,2,2,POTTED_ALLIUM);
                }
            }
            case CARAVAN -> {
                for(int s:Palace.BOTH){
                    b.box(2*s,1,2,6*s,1,3,p.flag);
                    b.box(2*s,2,3,6*s,2,3,RED_WOOL);
                    b.put(4*s,1,0,JUNGLE_SLAB);
                }
                b.box(-6,7,2,6,7,4,p.flag);
                b.pole(-6,2,1,6,p.frame);b.pole(6,2,1,6,p.frame);
            }
            case ABBEY -> {
                chair(b);
                for(int a=-7;a<=7;a++){
                    int top=h-4-abs(a);
                    b.pole(a,5,7,top,abs(a)%3==0?p.light:p.window);
                    b.put(a,top,5,p.metal);
                }
                for(int s:Palace.BOTH){
                    b.pole(4*s,1,1,16,p.light);b.put(3*s,4,1,SEA_LANTERN);
                }
                b.box(-5,16,0,5,16,4,p.roof);
            }
        }
    }
    static void bench(PalaceBuildings b,int a,int d,int lateral,int along){
        b.put(a,1,d,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,b.heading(lateral,along)));
    }
    private static void chair(PalaceBuildings b){
        b.box(-1,1,2,1,2,3,b.p.wood);
        b.box(-1,3,3,1,5,3,b.p.frame);
        b.pole(0,3,3,6,b.p.flag);
        b.put(0,7,3,b.p.metal);
        b.put(-1,3,2,b.p.light);b.put(1,3,2,b.p.light);
    }
    private static void scale(PalaceBuildings b,int a,int d,int h){
        b.pole(a,d,2,h+1,b.p.metal);
        b.box(a-5,h,d,a+5,h,d,b.p.metal);
        for(int s:Palace.BOTH){
            b.pole(a+s*4,d,h-3,h-1,CHAIN);
            b.box(a+s*4-1,h-3,d,a+s*4+1,h-3,d,b.p.metal);
        }
    }
}
