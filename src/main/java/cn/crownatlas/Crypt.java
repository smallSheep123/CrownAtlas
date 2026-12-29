package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * A road-facing entrance over a closed, two-wing mortuary. A visitor can
 * descend in a straight line, pass through either side chapel, circle behind
 * the stairs through the scriptorium, and return up the same stair. The
 * entire cavity, including its lined roof and sides, fits the existing lot.
 */
final class Crypt {
    private final RelicSite s;
    private static final int FLOOR=-14;
    private static final int[] SIDES={-1,1};
    private final Block masonry,trim,accent,cap,steps;
    private final int burials;
    private final boolean hot;
    static void paint(RelicSite site){new Crypt(site).build();}
    private Crypt(RelicSite site){
        s=site;
        var region=s.tradition();
        hot=region==Tradition.SAND||region==Tradition.BAY;
        boolean mountain=region==Tradition.FROST||region==Tradition.IRON;
        masonry=hot?SANDSTONE:mountain?DEEPSLATE_BRICKS:STONE_BRICKS;
        trim=hot?CUT_SANDSTONE:mountain?POLISHED_BLACKSTONE_BRICKS:POLISHED_ANDESITE;
        accent=switch(region){
            case BAY,FIR->WAXED_OXIDIZED_CUT_COPPER;
            case SAND,GRAIN->CUT_RED_SANDSTONE;
            case IRON,FROST->POLISHED_BASALT;
            case MAPLE,RED->BRICKS;
            case RIVER->PRISMARINE_BRICKS;
        };
        cap=hot?SMOOTH_SANDSTONE_SLAB:mountain?DEEPSLATE_BRICK_SLAB:STONE_BRICK_SLAB;
        steps=hot?SMOOTH_SANDSTONE_STAIRS:mountain?DEEPSLATE_BRICK_STAIRS:STONE_BRICK_STAIRS;
        burials=s.roll(3,7,2,2)==0?1:-1;
    }

    private void build(){
        if(!s.near(0,0,19))return;
        // Each chamber is cut independently. The uncut central spine carries
        // the surface building. Nothing depends on the order of chunk loads.
        chamber(-8,-16,8,-5,9);
        for(int sign:SIDES)chamber(sign<0?-16:7,-14,sign<0?-7:16,10,7);
        chamber(-8,6,8,15,6);
        for(int sign:SIDES){
            passage(sign,-10);
            passage(sign,8);
            if(sign==burials)loculi(sign);else chapel(sign);
        }
        nave();
        archive();
        exterior();
        stair();
    }
    private void chamber(int x1,int z1,int x2,int z2,int height){
        int ceiling=FLOOR+height;
        s.box(x1,FLOOR-1,z1,x2,FLOOR+1,z2,masonry);
        s.box(x1,ceiling,z1,x2,ceiling,z2,trim);
        for(int i=max(s.x1,x1);i<=min(s.x2,x2);i++)
            for(int k=max(s.z1,z1);k<=min(s.z2,z2);k++){
                if(i==x1||i==x2||k==z1||k==z2){
                    s.column(i,k,FLOOR+1,ceiling-1,masonry);
                    s.put(i,FLOOR+1,k,trim);s.put(i,ceiling-1,k,trim);
                }else{
                    s.cut(i,k,FLOOR+1,ceiling-1);
                    boolean edge=i==x1+1||i==x2-1||k==z1+1||k==z2-1;
                    s.put(i,FLOOR,k,edge?trim:abs(i)==2||abs(k)==10?accent:
                            s.roll(i,1,k,11)<2?COBBLESTONE:POLISHED_ANDESITE);
                }
            }
    }
    // A short lintelled gallery through the double masonry wall.
    private void passage(int sign,int at){
        for(int i=6;i<=9;i++){
            int x=sign*i;
            s.box(x,FLOOR-1,at-2,x,FLOOR,at+2,trim);
            s.box(x,FLOOR+1,at-1,x,FLOOR+4,at+1,AIR);
            for(int offset:SIDES){
                s.column(x,at+offset*2,FLOOR+1,FLOOR+4,masonry);
                s.put(x,FLOOR+3,at+offset*2,accent);
            }
            s.box(x,FLOOR+5,at-2,x,FLOOR+5,at+2,trim);
        }
    }
    private void nave(){
        for(int z:new int[]{-14,-10,-6}){
            for(int i=-5;i<=5;i++){
                int a=abs(i),bottom=FLOOR+(a==5?1:a==4?5:a==3?6:a==2?7:8);
                s.column(i,z,bottom,FLOOR+8,trim);
                if(a==5){
                    s.put(i,FLOOR+1,z,CHISELED_STONE_BRICKS);
                    s.put(i,FLOOR+4,z,accent);
                    s.put(i,FLOOR+5,z,CHISELED_STONE_BRICKS);
                }
                if(a==4)s.hang(i,FLOOR+4,z);
            }
            s.column(0,z,FLOOR+6,FLOOR+7,CHAIN);
            s.hang(0,FLOOR+5,z);
        }
        // Relief of a sun behind the bier at the end of the main aisle.
        for(int i=-4;i<=4;i++)for(int h=1;h<9;h++){
            int d=i*i+(h-5)*(h-5);
            s.put(i,FLOOR+h,-15,d<=1?OCHRE_FROGLIGHT:d<=5?GOLD_BLOCK:d<=10?accent:trim);
        }
        s.box(-2,FLOOR+1,-14,2,FLOOR+1,-13,trim);
        s.box(-1,FLOOR+2,-14,1,FLOOR+2,-13,CHISELED_STONE_BRICKS);
        s.box(-1,FLOOR+3,-14,1,FLOOR+3,-13,SMOOTH_QUARTZ_SLAB);
        for(int side:SIDES)s.put(side*2,FLOOR+2,-13,LANTERN);
    }
    private void loculi(int sign){
        // Stacked burial niches and a continuous service aisle.
        for(int z=-7;z<=5;z++){
            for(int h=1;h<=6;h++){
                boolean band=h%3==1, pier=Math.floorMod(z+7,4)==0;
                s.put(sign*15,FLOOR+h,z,band||pier?trim:BONE_BLOCK);
                if(band||pier)s.put(sign*14,FLOOR+h,z,masonry);
                else if(h%3==2)s.put(sign*14,FLOOR+h,z,cap);
            }
        }
        for(int z:new int[]{-6,0,5}){
            s.box(sign*8,FLOOR+1,z-1,sign*9,FLOOR+1,z+1,trim);
            s.put(sign*9,FLOOR+2,z,CHISELED_STONE_BRICKS);
            s.put(sign*9,FLOOR+3,z,SOUL_LANTERN);
            s.box(sign*8,FLOOR+6,z,sign*15,FLOOR+6,z,accent);
            s.hang(sign*12,FLOOR+5,z);
        }
        for(int i=10;i<=14;i++)s.column(i*sign,-13,FLOOR+1,FLOOR+4,i==12?GILDED_BLACKSTONE:trim);
        s.put(12*sign,FLOOR+5,-13,SOUL_LANTERN);
    }
    private void chapel(int sign){
        for(int z:new int[]{-6,-1,4}){
            s.box(11*sign,FLOOR+1,z-1,12*sign,FLOOR+1,z+1,trim);
            s.box(11*sign,FLOOR+2,z-1,12*sign,FLOOR+2,z+1,CALCITE);
            s.box(11*sign,FLOOR+3,z-1,12*sign,FLOOR+3,z+1,cap);
            s.box(8*sign,FLOOR+6,z,15*sign,FLOOR+6,z,accent);
            for(int i:new int[]{8,15}){
                s.column(i*sign,z,FLOOR+1,FLOOR+5,trim);
                s.put(i*sign,FLOOR+4,z,accent);
                s.hang((i==8?9:14)*sign,FLOOR+5,z);
            }
        }
        s.box(10*sign,FLOOR+1,-13,14*sign,FLOOR+1,-12,accent);
        s.put(12*sign,FLOOR+2,-12,ENCHANTING_TABLE);
        for(int i:new int[]{10,14})s.put(i*sign,FLOOR+2,-12,SOUL_LANTERN);
    }
    private void archive(){
        for(int i=-6;i<=6;i++){
            s.column(i,14,FLOOR+1,FLOOR+4,i%3==0?STRIPPED_DARK_OAK_LOG:BOOKSHELF);
            s.put(i,FLOOR+5,14,accent);
        }
        for(int i:new int[]{-4,0,4}){
            s.box(i-1,FLOOR+1,11,i+1,FLOOR+1,11,DARK_OAK_PLANKS);
            s.put(i,FLOOR+2,11,LANTERN);
            s.put(i-1,FLOOR+2,11,FLOWER_POT);
            s.stair(i,FLOOR+1,10,DARK_OAK_STAIRS,NORTH);
            s.box(i,FLOOR+5,7,i,FLOOR+5,13,trim);
        }
        s.put(-6,FLOOR+1,12,BARREL);
        s.put(6,FLOOR+1,12,CARTOGRAPHY_TABLE);
        s.put(0,FLOOR+1,7,s.face(LECTERN,SOUTH));
    }
    private void exterior(){
        s.pad(0,0,9,12,0,masonry);
        s.path(0,12,19,0,2);
        if(hot||s.roll(1,1,1,3)==0){
            // A stepped funerary pyramid with broken obelisks.
            for(int h=1;h<=9;h++){
                int r=10-h;
                s.box(-r,h,-3-r,r,h,-3+r,h%3==0?accent:masonry);
            }
            s.put(0,10,-3,CHISELED_STONE_BRICKS);
            s.put(0,11,-3,LANTERN);
            for(int sign:SIDES)for(int j:new int[]{-9,6}){
                int x=sign*12,top=j<0?8:5;
                s.pad(x,j,1,1,0,trim);
                s.box(x-1,1,j-1,x+1,2,j+1,masonry);
                s.column(x,j,3,top,trim);s.put(x,top+1,j,accent);
            }
        }else{
            // Turf mound with drystone ribs and a crown of standing stones.
            for(int x=max(s.x1,-14);x<=min(s.x2,14);x++)
                for(int z=max(s.z1,-16);z<=min(s.z2,10);z++){
                    double d=hypot(x,(z+3)*1.05);
                    if(d>13)continue;
                    int height=(int)(8*sqrt(max(0,1-d*d/169.)));
                    s.floor(x,0,z,trim);
                    s.column(x,z,1,height-1,DIRT);
                    if(height>0)s.put(x,height,z,abs(x)%6==0||z==-3?masonry:GRASS_BLOCK);
                    if(d>=12&&height>=1)s.put(x,height,z,s.rock(x,1,z));
                }
            for(int sign:SIDES)for(int j:new int[]{-5,-1}){
                s.column(sign*2,j,7,11,trim);
                s.put(sign*2,12,j,CHISELED_STONE_BRICKS);
            }
            s.box(-2,13,-5,2,13,-5,masonry);s.box(-2,13,-1,2,13,-1,masonry);
        }
        // The gate surrounds a five-wide gap. Its sill is at street grade.
        for(int i=-5;i<=5;i++){
            int a=abs(i);
            int bottom=a>=3?1:a==2?5:a==1?6:7;
            int top=10-a/2;
            s.box(i,bottom,8,i,top,11,a==3?trim:masonry);
            s.box(i,top+1,8,i,top+1,11,cap);
            s.put(i,bottom,11,a==3?CHISELED_STONE_BRICKS:accent);
            if(a==4){
                s.column(i,12,1,4,trim);s.put(i,5,12,LANTERN);
            }
        }
        s.put(0,8,11,OCHRE_FROGLIGHT);s.put(0,9,11,CHISELED_STONE_BRICKS);
        // Staggered archivolts leave the full span and the short return
        // blade clear. Outside niches hold the grave lights below the eaves.
        for(int side:SIDES){
            int x=side*5;
            s.column(x,12,1,7,trim);
            s.put(x,1,12,accent);s.put(x,6,12,CHISELED_STONE_BRICKS);
            s.put(x,8,12,cap);
            for(int i=0;i<4;i++){
                int u=(i+1)*side,h=9-i;
                s.put(u,h,12,i==1?CHISELED_STONE_BRICKS:trim);
                s.put(u,h-1,12,s.face(steps,side>0?EAST:WEST));
            }
            s.column(side*3,12,1,5,accent);
            s.put(side*3,3,12,CHISELED_STONE_BRICKS);
            s.put(side*4,6,12,masonry);
            s.put(side*4,7,12,cap);
        }
        s.put(0,9,12,CHISELED_STONE_BRICKS);s.put(0,10,12,cap);
    }
    private void stair(){
        for(int z=9;z>=-4;z--){
            int h=z-9;
            for(int i=-2;i<=2;i++){
                if(abs(i)==2){
                    s.column(i,z,h-1,max(2,h+5),masonry);
                    if((z+3)%4==0)s.put(i,h+2,z,OCHRE_FROGLIGHT);
                    if((z+3)%4==1)s.put(i,h+3,z,accent);
                }else{
                    s.column(i,z,h-2,h-1,trim);
                    s.cut(i,z,h,h+4);
                    s.stair(i,h,z,steps,SOUTH);
                    s.put(i,h+5,z,h%4==0?accent:masonry);
                }
            }
        }
        s.box(-1,FLOOR+1,-5,1,FLOOR+4,-5,AIR);
        s.box(-1,FLOOR+5,-5,1,FLOOR+5,-5,trim);
    }
}
