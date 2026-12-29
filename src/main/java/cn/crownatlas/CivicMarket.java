package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The lower ward. Four clock faces above the arcade and a single bronze
 * bell are visible over the striped textile and produce canopies. */
final class CivicMarket {
    private CivicMarket(){}
    static void paint(RelicSite s){
        if(CivicGoods.paint(s))return;
        // The clock house is the civic emblem of Red Ridge alone.
        if(s.tradition()!=Tradition.RED){
            RegionalMarkets.paint(new PublicCourt(s,false));
            return;
        }
        pavement(s,-13,-12,13,9,0,false);
        for(int x=-13;x<=13;x++)for(int z=-12;z<=9;z++){
            if(!s.owns(x,z))continue;
            int d=max(abs(x),abs(z+4));
            if(d==6||abs(x)==2&&z>1)s.put(x,0,z,POLISHED_ANDESITE);
            if(d==5||abs(x)==3&&z>1)s.put(x,0,z,STONE_BRICKS);
        }
        clock(s);
        stall(s,-10,-4,BLUE_WOOL,0);
        stall(s,10,-4,colour(s),1);
        stall(s,-7,6,GREEN_WOOL,2);
        stall(s,7,6,YELLOW_WOOL,3);
        dray(s,-9,-11);
        for(int i:new int[]{7,8,10,11,12}){
            int h=1+s.roll(i,1,0,3);
            s.column(i,-11,1,h,i%2==0?HAY_BLOCK:STRIPPED_SPRUCE_LOG);
            if(h==1)s.put(i,2,-11,PUMPKIN);
        }
    }
    private static void clock(RelicSite s){
        if(!s.near(0,-4,6))return;
        // Open, four-sided arcade with the stair opening set just behind
        // the centre line. The forward axis remains clear for visitors.
        for(int sign:SIDES)for(int other:SIDES){
            s.column(3*sign,-4+3*other,1,5,POLISHED_ANDESITE);
            s.put(3*sign,5,-4+3*other,CHISELED_STONE_BRICKS);
            s.column(3*sign,-4+3*other,18,23,STRIPPED_DARK_OAK_LOG);
        }
        for(int sign:SIDES){
            for(int i=-2;i<=2;i++){
                int h=6-abs(i)/2;
                s.column(i,-4+sign*3,h,6,STONE_BRICKS);
                s.column(3*sign,-4+i,h,6,STONE_BRICKS);
            }
            s.hang(sign*2,5,-4);
            s.box(-3,23,-4+sign*3,3,23,-4+sign*3,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            s.box(sign*3,23,-7,sign*3,23,-1,s.aligned(STRIPPED_DARK_OAK_LOG,false));
        }
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            if(!s.owns(i,j-4)||!RelicSite.oct(i,j,5))continue;
            int r=max(abs(i),abs(j));
            s.put(i,6,j-4,r>=4?POLISHED_ANDESITE:SPRUCE_PLANKS);
            s.put(i,17,j-4,r>=4?STRIPPED_DARK_OAK_LOG:SPRUCE_PLANKS);
            if(abs(i)==4&&abs(j)==4)continue;
            if(r==3){
                s.column(i,j-4,7,16,(i*j)%3==0?STRIPPED_DARK_OAK_LOG:WHITE_TERRACOTTA);
                if(i==0||j==0)s.put(i,8,j-4,YELLOW_STAINED_GLASS);
            }else if(r==4){
                s.put(i,7,j-4,STONE_BRICK_SLAB);
                int u=abs(i)==4?i>0?-j:j:j>0?i:-i;
                face(s,i,j-4,u);
            }else if(r==5){
                s.put(i,18,j-4,(i+j)%3==0?STRIPPED_OAK_LOG:SPRUCE_SLAB);
            }
        }
        s.column(0,-7,1,18,STRIPPED_OAK_LOG);
        s.ladder(0,-6,1,18,SOUTH);
        s.box(-3,23,-4,3,23,-4,s.aligned(STRIPPED_OAK_LOG,true));
        s.put(0,22,-4,CHAIN);
        s.put(0,21,-4,WAXED_COPPER_BLOCK);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            if(abs(i)+abs(j)<2)s.put(i,20,j-4,WAXED_CUT_COPPER);
            else s.put(i,20,j-4,WAXED_CUT_COPPER_SLAB);
        }
        s.put(0,19,-4,POLISHED_BLACKSTONE);
        int peak=helm(s,0,-4,24,5,true);
        s.column(0,-4,peak+1,peak+3,IRON_BARS);
        s.put(0,peak+4,-4,RAW_GOLD_BLOCK);
    }
    private static void face(RelicSite s,int x,int z,int i){
        for(int j=-3;j<=3;j++){
            int d=i*i+j*j;
            if(d>10)continue;
            Block b=d>=8?WAXED_CUT_COPPER:SMOOTH_SANDSTONE;
            if(i==0&&j>=1||i>0&&i<=2&&j==1)b=POLISHED_BLACKSTONE;
            if(i==0&&j==0)b=RAW_GOLD_BLOCK;
            s.put(x,13+j,z,b);
        }
    }
    private static void stall(RelicSite s,int x,int z,Block cloth,int trade){
        if(!s.near(x,z,3))return;
        for(int sign:SIDES){
            for(int j:new int[]{-2,1}){
                s.column(x+sign*2,z+j,1,4,STRIPPED_OAK_LOG);
            }
            s.box(x+sign*2,4,z-2,x+sign*2,4,z+2,s.aligned(STRIPPED_DARK_OAK_LOG,false));
        }
        s.box(x-3,4,z,x+3,4,z,s.aligned(STRIPPED_OAK_LOG,true));
        s.box(x-2,1,z+1,x+2,1,z+1,s.aligned(STRIPPED_SPRUCE_LOG,true));
        for(int i=-3;i<=3;i++){
            Block b=(i&1)==0?cloth:WHITE_WOOL;
            for(int j=-2;j<=2;j++){
                int h=j==0?6:5;
                s.put(x+i,h,z+j,b);
                if(h==6)s.put(x+i,5,z+j,b);
            }
            s.put(x+i,4,z+2,b);
        }
        s.hang(x,3,z-1);
        s.put(x,4,z-1,s.aligned(STRIPPED_OAK_LOG,false));
        for(int i=-1;i<=1;i++){
            Block goods=switch(trade){
                case 0 -> i==0?LIGHT_BLUE_WOOL:WHITE_WOOL;
                case 1 -> i==0?SMITHING_TABLE:POLISHED_ANDESITE;
                case 2 -> i==0?MELON:PUMPKIN;
                default -> i==0?YELLOW_CARPET:HAY_BLOCK;
            };
            s.put(x+i,2,z+1,goods);
            s.put(x+i,1,z-2,i==0?CRAFTING_TABLE:goods);
        }
    }
    static void dray(RelicSite s,int x,int z){
        s.box(x-2,2,z-1,x+2,2,z+1,s.aligned(SPRUCE_LOG,true));
        for(int i:SIDES)for(int j:SIDES){
            s.floor(x+i,0,z+j*2,COBBLESTONE);
            s.put(x+i,1,z+j*2,DARK_OAK_LOG);
            s.put(x+i,2,z+j*2,s.aligned(STRIPPED_OAK_LOG,false));
            s.put(x+i,3,z+j*2,SPRUCE_SLAB);
        }
        s.box(x-1,3,z-1,x+1,3,z+1,HAY_BLOCK);
        for(int sign:SIDES)s.box(x+3,2,z+sign,x+5,2,z+sign,s.aligned(STRIPPED_SPRUCE_LOG,true));
    }
}
