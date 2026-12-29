package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static cn.crownatlas.Civic.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A curtain-facing royal hall between unequal towers. The front stair,
 * floors, wall gallery, balcony and the two roof walks are traversable. */
final class CivicKeep {
    private CivicKeep(){}
    static void paint(RelicSite s){
        pavement(s,-9,7,8,9,0,false);
        for(int x=max(s.x1,-9);x<=min(s.x2,7);x++)
            for(int z=max(s.z1,-11);z<=min(s.z2,6);z++){
                int u=x+1,a=abs(u);
                boolean end=z==-11||z==6,wall=end||a==8;
                s.floor(x,0,z,wall?POLISHED_ANDESITE:(a<=1?colour(s):STONE_BRICKS));
                if(!wall){
                    s.put(x,9,z,SPRUCE_PLANKS);s.put(x,17,z,SPRUCE_PLANKS);
                    continue;
                }
                int top=end?28-a:20;
                stone(s,x,z,1,top);
                for(int h:new int[]{1,8,9,16,17,20})s.put(x,h,z,POLISHED_ANDESITE);
                if(end&&a==6||!end&&(z==1||z==-5)){
                    s.column(x,z,3,6,LIGHT_BLUE_STAINED_GLASS);
                    s.column(x,z,11,14,YELLOW_STAINED_GLASS);
                    s.put(x,7,z,CHISELED_STONE_BRICKS);
                    s.put(x,15,z,CHISELED_STONE_BRICKS);
                }
                if(z==6&&a<=2){
                    s.cut(x,z,1,7-a);
                    s.cut(x,z,10,13-a/2);
                }
                if(end&&a<=4){
                    // A roundel visible above the gate even from the rampart.
                    for(int h=18;h<=25;h++){
                        int d=u*u+(h-21)*(h-21);
                        if(d<=13)s.put(x,h,z,d>10||a==0||h==21?SMOOTH_SANDSTONE:
                            (u<0)^(h<21)?BLUE_STAINED_GLASS:RED_STAINED_GLASS);
                    }
                }
            }
        roof(s,-1,-12,7,9,21,DEEPSLATE_TILE_STAIRS,false);
        upperFloors(s);
        portico(s);
        turrets(s,-10,-9,3,23,true);
        turrets(s,8,-6,5,30,false);
    }

    private static void upperFloors(RelicSite s){
        for(int y:new int[]{8,16,20})for(int z:new int[]{-7,0,4}){
            s.box(-8,y,z,6,y,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            if(y<20)s.hang(-1,y-1,z);
        }
        // Two flights with a full-width landing in between, not a solid
        // stairwell cut through both floors. Clear four blocks over each tread.
        for(int bottom:new int[]{0,9}){
            int steps=bottom==0?9:8;
            for(int j=0;j<steps;j++)for(int x=-6;x<=-5;x++){
                int z=4-j,y=bottom+j+1;
                s.column(x,z,bottom+1,y-1,SPRUCE_PLANKS);
                s.stair(x,y,z,SPRUCE_STAIRS,NORTH);
                s.cut(x,z,y+1,y+4);
            }
            for(int z=-3;z<=1;z++)s.rail(-4,bottom+steps+1,z,DARK_OAK_FENCE,false);
        }
        // Stone dais, royal seat and the runners leading to it.
        s.box(-3,1,-10,1,1,-8,POLISHED_ANDESITE);
        for(int x=-3;x<=1;x++)s.stair(x,1,-7,STONE_BRICK_STAIRS,NORTH);
        s.column(-1,-10,2,5,colour(s));
        s.put(-1,2,-9,colour(s));
        s.put(-1,6,-10,WAXED_CUT_COPPER);
        for(int i:SIDES){
            s.column(-1+i,-10,2,4,DARK_OAK_LOG);
            s.put(-1+i,5,-10,WAXED_CUT_COPPER_SLAB);
            s.put(-1+i,2,-9,DARK_OAK_SLAB);
            s.column(-1+3*i,-8,1,6,STRIPPED_DARK_OAK_LOG);
            s.put(-1+3*i,7,-8,LANTERN);
        }
        // On the first landing there is room to pass on either side of the
        // council table. The top floor contains the charter shelves.
        for(int v=-3;v<=1;v++){
            s.put(-1,10,v,v==-3||v==1?DARK_OAK_PLANKS:SPRUCE_SLAB);
            for(int i:SIDES)s.stair(-1+i,10,v,DARK_OAK_STAIRS,i==1?EAST:WEST);
        }
        s.put(-1,11,-3,LANTERN);
        for(int i=-3;i<=1;i++)s.column(i,-10,18,20,BOOKSHELF);
        s.put(-1,18,-8,CRAFTING_TABLE);s.put(-1,19,-8,LANTERN);
        for(int j:new int[]{0,3}){
            s.box(3,1,j,5,1,j,SPRUCE_SLAB);
            for(int i=3;i<=5;i++)s.stair(i,1,j+1,SPRUCE_STAIRS,SOUTH);
        }
    }

    private static void portico(RelicSite s){
        for(int v=7;v<=9;v++)for(int i=-4;i<=4;i++){
            int x=i-1,h=abs(i)>=3?1:7-abs(i);
            stone(s,x,v,h,8);
            s.put(x,h,v,abs(i)<=2?SMOOTH_SANDSTONE:POLISHED_ANDESITE);
            s.put(x,9,v,POLISHED_ANDESITE);
            if(v==9||abs(i)==4){
                s.put(x,10,v,STONE_BRICKS);
                if((x+v)%2==0)s.put(x,11,v,STONE_BRICK_SLAB);
            }
        }
        for(int i:SIDES){
            int x=-1+i*6;
            colours(s,x,7,9,15);
            s.put(-1+i*3,6,9,CHISELED_STONE_BRICKS);
            s.put(-1+i*3,11,9,LANTERN);
            s.lamp(x,8,0,CHISELED_STONE_BRICKS);
        }
        s.hang(-1,6,8);
        // A covered side walk. It both breaks the long western elevation
        // and connects at the same level as the council chamber.
        for(int z=-3;z<=6;z++){
            int k=(z+3)%3;
            if(k==0){
                s.floor(-13,0,z,STONE_BRICKS);
                stone(s,-13,z,1,8);
                s.put(-13,7,z,CHISELED_STONE_BRICKS);
                s.box(-12,8,z,-10,8,z,s.aligned(STRIPPED_OAK_LOG,true));
            }else s.stair(-13,8,z,STONE_BRICK_STAIRS,k==1?NORTH:SOUTH);
            s.box(-13,9,z,-10,9,z,SPRUCE_PLANKS);
            s.rail(-13,10,z,SPRUCE_FENCE,false);
        }
        for(int v:new int[]{-3,6})for(int i=-13;i<=-10;i++)s.rail(i,10,v,SPRUCE_FENCE,true);
        for(int j=0;j<=2;j++)s.cut(-9,j,10,13);
    }

    private static void turrets(RelicSite s,int cx,int cz,int r,int h,boolean minor){
        if(!s.near(cx,cz,r+1))return;
        int sign=minor?1:-1;
        for(int i=-r-1;i<=r+1;i++)for(int j=-r-1;j<=r+1;j++){
            int x=cx+i,z=cz+j;
            if(!s.owns(x,z)||!RelicSite.oct(i,j,r+1))continue;
            boolean body=RelicSite.oct(i,j,r),inside=RelicSite.oct(i,j,r-1);
            if(body){
                s.floor(x,0,z,inside?SPRUCE_PLANKS:POLISHED_ANDESITE);
                s.cut(x,z,1,h+5);
                if(inside){
                    for(int y=9;y<h-3;y+=8)s.put(x,y,z,SPRUCE_PLANKS);
                }else{
                    stone(s,x,z,1,h-1);
                    for(int y:new int[]{2,9,17,25})if(y<h-1)s.put(x,y,z,POLISHED_ANDESITE);
                    if(i==r*sign&&abs(j)<=1){
                        for(int y:new int[]{0,9,17})s.cut(x,z,y+1,y+4-abs(j));
                    }else if(abs(i)==r&&j==0||abs(j)==r&&abs(i)==1){
                        for(int y=4;y+2<h-2;y+=8){
                            s.column(x,z,y,y+2,YELLOW_STAINED_GLASS);
                            s.put(x,y-1,z,ANDESITE);
                        }
                    }
                }
            }
            if(!body){
                if((i+j)%2==0)s.column(x,z,h-2,h-1,POLISHED_ANDESITE);
                s.put(x,h+1,z,STONE_BRICKS);
                if((i+j)%3==0)s.put(x,h+2,z,CHISELED_STONE_BRICKS);
            }
            s.put(x,h,z,body?SPRUCE_PLANKS:STONE_BRICKS);
        }
        // A solid backing for the ladder, clear of both door and slit glass.
        s.column(cx,cz-r,1,h+1,STONE_BRICKS);
        s.ladder(cx,cz-r+1,1,h+1,SOUTH);
        for(int j:new int[]{0,9,17}){
            s.put(cx,j+1,cz+r-1,CHISELED_STONE_BRICKS);
            s.put(cx,j+2,cz+r-1,LANTERN);
        }
        for(int i:SIDES)for(int j:SIDES){
            int x=cx+i*(r-1),z=cz+j*(r-1);
            if(!RelicSite.oct(x-cx,z-cz,r))z-=j;
            s.column(x,z,h+1,h+4,STRIPPED_DARK_OAK_LOG);
        }
        int peak=helm(s,cx,cz,h+5,r+1,!minor);
        if(!minor){
            s.hang(cx,h+3,cz-r-1);
            s.flag(cx,cz,peak+1,3,-1,colour(s));
        }else{
            s.column(cx,cz,peak+1,peak+3,IRON_BARS);
            s.put(cx,peak+4,cz,WAXED_CUT_COPPER);
        }
    }
}
