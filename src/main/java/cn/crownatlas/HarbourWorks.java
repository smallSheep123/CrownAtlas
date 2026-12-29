package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Port.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Landmarks are laid out in the harbour frame, never relative to
 * a neighbouring chunk. Reserve the long promenade at V=147..149. */
final class HarbourWorks {
    private HarbourWorks(){}
    static void build(Port b){
        switch(b.variant){
            case 0 -> {
                if(b.near(39,121,22,14))PortYards.sailLoft(b);
                if(b.near(-51,232,15,5))sails(b);
            }
            case 1 -> {if(b.near(-49,230,8,10))bell(b,-49,230);}
            case 2 -> {if(b.near(43,146,19,18))pavilion(b);}
            case 3 -> {if(b.near(66,181,12,27))stiltRow(b);}
            case 4 -> {if(b.near(60,118,16,19))PortYards.boathouse(b);}
            case 5 -> {if(b.near(63,185,9,26))watch(b);}
            case 6 -> {if(b.near(-45,117,31,19))PortYards.salt(b);}
            case 7 -> {if(b.near(0,121,22,16))PortYards.exchange(b);}
            case 8 -> {if(b.near(38,121,26,19))PortYards.amber(b);}
        }
    }
    private static void sails(Port b){
        // A row of diverging triangular sheets seen above the west arm.
        for(int i=0;i<3;i++){
            int x=-65+i*8,v=235,h=76+3*i;
            b.post(x,v,66,h+1,STRIPPED_DARK_OAK_LOG);
            b.set(x,67,v,STONE_BRICKS);
            b.set(x,h+2,v,LANTERN);
            b.beam(x,h-1,v,x+7,STRIPPED_SPRUCE_LOG);
            for(int u=1;u<=7;u++){
                int len=1+(7-u)*(h-71)/6;
                b.post(x+u,v,h-1-len,h-2,u==2&&i==1?LIGHT_GRAY_WOOL:WHITE_WOOL);
            }
            b.set(x+1,h-2,v,b.dye);
            b.lamp(x+7,h-2,v);
        }
    }
    private static void bell(Port b,int x,int v){
        // The free line through the bell frame runs along the breakwater.
        for(int sign:BOTH){
            int z=v+sign*5;
            b.box(x-2,66,z-1,x+2,70,z+1,COBBLED_DEEPSLATE);
            b.box(x-2,71,z-1,x+2,71,z+1,POLISHED_ANDESITE);
            for(int d:BOTH){
                b.post(x+d*2,z,72,84,STRIPPED_DARK_OAK_LOG);
                b.post(x+d,z,72,84,SPRUCE_LOG);
                b.set(x+d*2,74,z,WAXED_CUT_COPPER);
                b.set(x+d*2,81,z,WAXED_CUT_COPPER);
                for(int j=1;j<=3;j++)b.set(x+d*2,79+j,z-sign*j,STRIPPED_SPRUCE_LOG);
            }
            b.beam(x-3,75,z,x+3,STRIPPED_SPRUCE_LOG);
            b.beam(x-3,81,z,x+3,STRIPPED_SPRUCE_LOG);
            b.lamp(x+3,74,z);b.lamp(x-3,74,z);
            b.girder(x+sign*2,83,v-7,v+7,SPRUCE_LOG);
            b.girder(x+sign,84,v-6,v+6,DARK_OAK_LOG);
        }
        b.beam(x-3,82,v,x+3,STRIPPED_SPRUCE_LOG);
        b.box(x-1,80,v-1,x+1,81,v+1,POLISHED_BLACKSTONE);
        b.box(x-1,76,v-1,x+1,79,v+1,WAXED_CUT_COPPER);
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)if(oct(i,j,3)){
            b.set(x+i,75,v+j,WAXED_EXPOSED_CUT_COPPER);
            if(oct(i,j,2))b.post(x+i,v+j,76,77,WAXED_COPPER_BLOCK);
            if(abs(i)+abs(j)==4||max(abs(i),abs(j))==3)b.set(x+i,74,v+j,WAXED_CUT_COPPER_SLAB);
        }
        b.post(x,v,73,74,CHAIN);b.set(x,72,v,GOLD_BLOCK);
        for(int i=-8;i<=8;i++)for(int j=-4;j<=4;j++){
            int y=89-abs(j);
            if(abs(i)==5)b.post(x+j,v+i,84,y-1,SPRUCE_PLANKS);
            b.set(x+j,y-1,v+i,b.axis(STRIPPED_DARK_OAK_LOG,false));
            if(j==0)b.set(x,y,v+i,DEEPSLATE_TILES);
            else b.set(x+j,y,v+i,RoofTile.pitch(DEEPSLATE_TILE_STAIRS,j<0?b.right:b.left));
        }
    }

    private static void pavilion(Port b){
        int x=44,z=137;
        // Cut a sheltered staircase into the low bank. It stops before
        // the cutter berth. The three full paving files stay open above.
        for(int i=-14;i<=14;i++)for(int j=150;j<=161;j++){
            int u=x+i;
            if(!b.owns(u,j))continue;
            int width=14-(j-150)/2;
            if(abs(i)>width)continue;
            int h=j<154?66:j<158?65:64;
            b.post(u,j,h+1,69,AIR);
            b.post(u,j,min(b.ground(u,j),h),h-1,CUT_SANDSTONE);
            b.set(u,h,j,(j%4==2||abs(i)==width)?POLISHED_DIORITE:SMOOTH_SANDSTONE);
            if(j==154||j==158)b.stair(u,h+1,j,SMOOTH_SANDSTONE_STAIRS,b.in);
            if(abs(i)==width&&j%4==0){
                b.set(u,h+1,j,CUT_SANDSTONE);
                b.set(u,h+2,j,LANTERN);
            }
        }
        for(int i=-8;i<=8;i++)for(int j=-8;j<=8;j++){
            if(!oct(i,j,8)||!b.owns(x+i,z+j))continue;
            int a=max(abs(i),abs(j)),r=max(a,(2*(abs(i)+abs(j))+2)/3);
            b.post(x+i,z+j,min(66,b.ground(x+i,z+j)),65,CUT_SANDSTONE);
            b.post(x+i,z+j,67,71,AIR);
            b.set(x+i,66,z+j,r==6?RED_TERRACOTTA:SMOOTH_SANDSTONE);
            if(a==6&&abs(i)+abs(j)==9){
                b.post(x+i,z+j,67,73,CUT_RED_SANDSTONE);
                b.set(x+i,67,z+j,POLISHED_DIORITE);
                b.set(x+i,72,z+j,CHISELED_SANDSTONE);
            }
            int h=78-r/2;
            b.set(x+i,h-1,z+j,SMOOTH_SANDSTONE);
            b.set(x+i,h,z+j,r==8?WAXED_OXIDIZED_CUT_COPPER:r%2==0?WAXED_CUT_COPPER_SLAB:WAXED_CUT_COPPER);
            if(r==6)b.set(x+i,73,z+j,SMOOTH_RED_SANDSTONE);
            if(a==5&&(i==0||j==0))b.lamp(x+i,h-2,z+j);
        }
        b.post(x,z,75,78,STRIPPED_ACACIA_LOG);
        b.post(x,z,72,74,CHAIN);b.set(x,71,z,OCHRE_FROGLIGHT);
        b.set(x,79,z,WAXED_COPPER_BLOCK);b.set(x,80,z,LIGHTNING_ROD);
        for(int s:BOTH)for(int j=-2;j<=2;j++)b.stair(x+s*5,67,z+j,ACACIA_STAIRS,s>0?b.right:b.left);
    }

    private static void stiltRow(Port b){
        int[] depth={163,180,197},heights={5,9,7};
        for(int k=0;k<depth.length;k++){
            int z=depth[k],x=k==0?70:71,h=heights[k];
            if(!b.near(x,z,14,8))continue;
            // Open the inboard rail only at the three crosswalks.
            b.box(62,67,z-1,67,69,z+1,AIR);
            b.box(61,66,z-1,x+1,66,z+1,SPRUCE_PLANKS);
            for(int s:BOTH)for(int a:BOTH){
                int u=x+3*s,v=z+5*a;
                if(!b.owns(u,v))continue;
                b.post(u,v,b.ground(u,v),66+h,STRIPPED_MANGROVE_LOG);
            }
            for(int i=-4;i<=4;i++)for(int j=-6;j<=6;j++){
                int u=x+i,v=z+j;
                if(!b.owns(u,v))continue;
                b.set(u,66,v,b.axis(STRIPPED_OAK_LOG,j%5!=0));
                if(abs(i)==3&&abs(j)<5&&!(i<0&&abs(j)<=1)){
                    b.post(u,v,67,66+h,SPRUCE_PLANKS);
                    if(abs(j)==3)b.post(u,v,68,69,GLASS_PANE);
                }
                if(abs(j)==5&&abs(i)<3){
                    b.post(u,v,67,70+h-abs(i),STRIPPED_BIRCH_WOOD);
                    if(i==0)b.post(u,v,68,69,CYAN_STAINED_GLASS);
                }
                int y=71+h-abs(i);
                b.set(u,y-1,v,b.axis(STRIPPED_MANGROVE_LOG,false));
                if(i==0)b.set(u,y,v,DARK_OAK_PLANKS);
                else b.set(u,y,v,RoofTile.pitch(k==1?BAMBOO_MOSAIC_STAIRS:SPRUCE_STAIRS,i<0?b.right:b.left));
            }
            for(int s:BOTH){
                b.girder(x+s*3,67+h,z-6,z+6,SPRUCE_LOG);
                b.lamp(x+s*3,66+h,z+6);
                b.box(x+1,67,z+s*3,x+2,68,z+s*3,k==0?HAY_BLOCK:STRIPPED_OAK_WOOD);
            }
            b.post(x,z,70,69+h,CHAIN);b.lamp(x,69,z);
            b.set(x+2,67,z,k==0?LOOM:k==1?CARTOGRAPHY_TABLE:FLETCHING_TABLE);
        }
    }

    private static void watch(Port b){
        // A low, open watch with a view across the turn of the fairway.
        for(int j=0;j<3;j++){
            int z=164+j*21,u=b.plan.stem(1,z)-3;
            b.box(u-2,66,z-3,u+2,66,z+3,STONE_BRICKS);
            for(int i:BOTH)for(int s:BOTH){
                int v=z+2*s,x=u+i;
                if(b.owns(x,v))b.post(x,v,min(66,b.ground(x,v)),71,COBBLED_DEEPSLATE);
            }
            b.box(u-2,72,z-3,u+2,72,z+3,SPRUCE_PLANKS);
            for(int d=-2;d<=2;d++)for(int a=-3;a<=3;a++){
                b.set(u+d,75-abs(d),z+a,d==0?DEEPSLATE_TILES.defaultBlockState():
                    RoofTile.pitch(DEEPSLATE_TILE_STAIRS,d<0?b.right:b.left));
            }
            b.lamp(u-2,71,z);
        }
    }
}
