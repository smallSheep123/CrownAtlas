package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Port.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Seaward silhouettes. Keep the landing path open on the shoreward side
 * of the heads and reserve a full opening for the fishing port bell. */
final class HarbourLights {
    private HarbourLights(){}

    static void head(Port b,int x,int z){
        switch(b.variant){
            case 3 -> spindle(b,x,z);
            case 8 -> lantern(b,x,z,14,WAXED_CUT_COPPER,CUT_SANDSTONE);
            case 0 -> lantern(b,x,z,10,DARK_OAK_PLANKS,CALCITE);
            case 4 -> lantern(b,x,z,9,DEEPSLATE_TILES,TUFF);
            default -> cresset(b,x,z,-1);
        }
    }

    static void cresset(Port b,int x,int z,int side){
        int h=b.variant==1&&side<0?7:b.variant==2?5:b.variant==6?6:8;
        Block base=b.variant==6?SMOOTH_QUARTZ:b.variant==2?CUT_SANDSTONE:STONE_BRICKS;
        Block band=b.variant==6?COPPER_BLOCK:POLISHED_BLACKSTONE;
        b.box(x-2,67,z-2,x+2,67,z+2,base);
        for(int k:BOTH)for(int j:BOTH){
            b.set(x+k*2,68,z+j*2,POLISHED_ANDESITE_SLAB);
            b.post(x+k,z+j,68,66+h-1,band);
        }
        b.box(x-1,68,z-1,x+1,66+h-2,z+1,base);
        b.box(x-1,66+h-1,z-1,x+1,66+h-1,z+1,band);
        b.box(x-2,66+h,z-2,x+2,66+h,z+2,band);
        b.box(x-1,67+h,z-1,x+1,68+h,z+1,OCHRE_FROGLIGHT);
        for(int i=-2;i<=2;i++)for(int k=-2;k<=2;k++)if(abs(i)+abs(k)==3){
            b.post(x+i,z+k,67+h,68+h,IRON_BARS);
            b.set(x+i,69+h,z+k,POLISHED_BLACKSTONE_SLAB);
        }
    }

    private static void lantern(Port b,int x,int z,int h,Block roof,Block base){
        int top=QUAY+h;
        for(int i=-4;i<=4;i++)for(int k=-4;k<=4;k++){
            int d=max(abs(i),abs(k));
            if(!oct(i,k,4))continue;
            int u=x+i,v=z+k;
            if(d==4){b.set(u,67,v,POLISHED_ANDESITE_SLAB);continue;}
            if(!oct(i,k,3))continue;
            boolean corner=abs(i)+abs(k)>=4,slit=i==0||k==0;
            b.post(u,v,67,top-2,corner?POLISHED_ANDESITE:base);
            if(d==3&&slit)b.post(u,v,top-4,top-3,GRAY_STAINED_GLASS);
            b.set(u,top-1,v,roof);
            b.set(u,top,v,base);
            if(d<2)b.post(u,v,top+1,top+4,OCHRE_FROGLIGHT);
            if(d==2)b.post(u,v,top+1,top+4,corner?DARK_OAK_LOG:YELLOW_STAINED_GLASS);
            b.post(u,v,top+5,top+8-d,roof);
        }
        b.set(x,top+9,z,LIGHTNING_ROD);
    }
    private static void spindle(Port b,int x,int z){
        b.box(x-2,67,z-2,x+2,68,z+2,STONE_BRICKS);
        for(int s:BOTH)for(int i:BOTH)for(int a=0;a<=2;a++){
            int r=3-a;
            b.post(x+s*r,z+i*r,67+4*a,71+4*a,STRIPPED_MANGROVE_LOG);
            if(a!=2)b.beam(x+s*r,71+4*a,z+i*r,x+s*(r-1),SPRUCE_LOG);
            if(a!=2)b.girder(x+s*(r-1),71+4*a,z+i*r,z+i*(r-1),SPRUCE_LOG);
        }
        for(int a=71;a<=79;a+=4){
            int w=(79-a)/4+1;
            b.box(x-w,a,z-w,x+w,a,z+w,SPRUCE_PLANKS);
        }
        b.post(x,z,69,80,DARK_OAK_LOG);
        b.box(x-1,80,z-1,x+1,82,z+1,SHROOMLIGHT);
        b.box(x-2,83,z-2,x+2,83,z+2,DEEPSLATE_TILE_SLAB);
        b.box(x-1,83,z-1,x+1,84,z+1,DEEPSLATE_TILES);
        b.set(x,85,z,LIGHTNING_ROD);
    }

    static void signal(Port b,int x,int z,int side){
        b.box(x-2,67,z-2,x+2,68,z+2,STONE_BRICKS);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
            if(i*j==0)b.post(x+i,z+j,69,i==0&&j==0?97:81,STRIPPED_SPRUCE_LOG);
        for(int h:new int[]{72,78,81})b.box(x-1,h,z-1,x+1,h,z+1,DARK_OAK_PLANKS);
        b.box(x-2,82,z-2,x+2,82,z+2,SPRUCE_PLANKS);
        for(int s:BOTH){
            b.post(x+s,z,83,85,DARK_OAK_FENCE);
            b.set(x+s,86,z,LANTERN);
            for(int j=0;j<5;j++){
                int a=x+s*(5-j),y=69+3*j;
                if(j==0)b.post(a,z,67,68,STRIPPED_SPRUCE_LOG);
                b.post(a,z,y,y+2,CHAIN);
                b.set(a,y+3,z,b.axis(CHAIN,true));
            }
        }
        b.set(x,98,z,OCHRE_FROGLIGHT);
        b.set(x,99,z,LIGHTNING_ROD);
        // Different hoists let returning crews distinguish the port and
        // starboard masts even when just one of the pair is visible.
        for(int i=1;i<=6;i++)for(int j=0;j<=(6-i)/2;j++){
            b.set(x+side*i,95-j,z,i==2?WHITE_WOOL:BLUE_WOOL);
            if(side>0)b.set(x+side*i,90-j,z,i==2?BLUE_WOOL:YELLOW_WOOL);
        }
    }
}
