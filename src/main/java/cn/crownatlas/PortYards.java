package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static cn.crownatlas.Port.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Purpose-built shelters and waterside halls. Only grade their footprints.
 * In particular the town road stays open under the Twin Masts exchange. */
final class PortYards {
    private PortYards(){}
    private static void plinth(Port b,int u,int v,Block floor){
        if(!b.owns(u,v))return;
        int g=b.ground(u,v);
        b.post(u,v,min(g,QUAY),QUAY-1,STONE_BRICKS);
        b.post(u,v,QUAY+1,max(g+3,QUAY+5),AIR);
        b.set(u,QUAY,v,floor);
    }
    static void sailLoft(Port b){
        int x=39,z=120;
        for(int i=-20;i<=20;i++)for(int j=-11;j<=11;j++){
            int u=x+i,v=z+j;
            if(!b.owns(u,v))continue;
            plinth(b,u,v,abs(j)<=8&&abs(i)<=18?SPRUCE_PLANKS:STONE_BRICKS);
            boolean post=i%6==0&&abs(j)==8;
            if(abs(i)==18&&abs(j)<=8){
                b.post(u,v,67,79-abs(j)/2,WHITE_TERRACOTTA);
                if(j%4==0)b.post(u,v,67,78-abs(j)/2,STRIPPED_SPRUCE_LOG);
            }
            if(abs(i)<18&&j==-8){
                b.post(u,v,67,74,STRIPPED_BIRCH_WOOD);
                if(i%6!=0)b.post(u,v,70,72,LIGHT_BLUE_STAINED_GLASS);
            }
            if(j==8&&abs(i)<18&&i%6!=0&&abs(i)>6){
                b.post(u,v,70,74,i%3==0?LIGHT_GRAY_WOOL:WHITE_WOOL);
                if(floorMod(i,6)==1)b.post(u,v,68,71,BLUE_WOOL);
            }
            if(post)b.post(u,v,67,75,STRIPPED_DARK_OAK_LOG);
            if(abs(i)<=18&&i%6==0&&abs(j)<=9)b.set(u,74,v,b.axis(SPRUCE_LOG,false));
            int y=80-(abs(j)+1)/2;
            b.set(u,y-1,v,b.axis(STRIPPED_SPRUCE_LOG,true));
            if(j==0)b.set(u,y,v,WAXED_OXIDIZED_CUT_COPPER);
            else b.set(u,y,v,RoofTile.lay(WAXED_WEATHERED_CUT_COPPER_STAIRS,j>0?b.in:b.out,
                    abs(j)%2==1?RoofTile.Profile.HIGH:RoofTile.Profile.LOW));
        }
        // Cloth is pulled across a long cutting table, not hung through a door.
        for(int k=-12;k<=12;k+=6){
            b.girder(x+k,68,z-4,z+3,STRIPPED_BIRCH_LOG);
            b.post(x+k,z-4,67,67,DARK_OAK_FENCE);b.set(x+k,67,z+3,DARK_OAK_FENCE);
            b.box(x+k,69,z-3,x+k,69,z+1,k==0?BLUE_CARPET:WHITE_CARPET);
            b.post(x+k,z+5,72,73,CHAIN);
            b.lamp(x+k,71,z+5);
        }
        for(int s:BOTH){
            b.box(x+s*11,67,z+9,x+s*14,67,z+10,WHITE_WOOL);
            b.girder(x+s*12,68,z+9,z+10,STRIPPED_BIRCH_LOG);
            b.set(x+s*8,67,z+7,LOOM);
            b.beam(x-19,74,z+s*8,x+19,STRIPPED_DARK_OAK_LOG);
        }
        for(int u=22;u<=56;u++)for(int v=132;v<=134;v++)plinth(b,u,v,v==133?POLISHED_ANDESITE:COBBLESTONE);
    }

    static void boathouse(Port b){
        int x=60,z=118;
        for(int i=-14;i<=14;i++)for(int j=-16;j<=16;j++){
            int u=x+i,v=z+j;
            if(!b.owns(u,v))continue;
            plinth(b,u,v,abs(i)==6?STRIPPED_SPRUCE_WOOD:abs(i)<6?SPRUCE_PLANKS:STONE_BRICKS);
            if(abs(j)==14&&(j<0||abs(i)>=8)){
                int eave=89-abs(i);
                b.post(u,v,67,eave,SPRUCE_PLANKS);
                if(i%4==0)b.post(u,v,67,eave,STRIPPED_DARK_OAK_LOG);
                if(j<0&&abs(i)<3)b.post(u,v,78,80,LIGHT_BLUE_STAINED_GLASS);
            }
            if(abs(i)==12&&abs(j)<14){
                b.post(u,v,67,78,STRIPPED_SPRUCE_WOOD);
                if(abs(j)%7<2)b.post(u,v,70,74,LIGHT_BLUE_STAINED_GLASS);
            }
            int h=91-abs(i);
            if(j%7==0&&abs(i)<=12){
                if(abs(i)==12)b.post(u,v,67,78,DARK_OAK_LOG);
                b.set(u,h-2,v,b.axis(SPRUCE_LOG,false));
            }
            b.set(u,h-1,v,b.axis(STRIPPED_DARK_OAK_LOG,false));
            if(i==0)b.set(u,h,v,POLISHED_BLACKSTONE);
            else b.set(u,h,v,RoofTile.pitch(j==-16||j==16?SPRUCE_STAIRS:DEEPSLATE_TILE_STAIRS,i<0?b.right:b.left));
        }
        for(int j=-14;j<=14;j+=7){
            b.beam(x-12,78,z+j,x+12,STRIPPED_SPRUCE_LOG);
            for(int i:BOTH){
                b.post(x+i*7,z+j,75,77,CHAIN);
                b.lamp(x+i*7,74,z+j);
                for(int k=1;k<=5;k++)b.set(x+i*(12-k),77-k,z+j,b.axis(STRIPPED_OAK_LOG,true));
            }
        }
        // An inverted keel on trestles with the new ribs still exposed.
        for(int j=-10;j<=11;j++){
            int w=max(1,min(5,(13-abs(j))/2));
            if(j%3==0){
                b.beam(x-w,67,z+j,x+w,STRIPPED_DARK_OAK_LOG);
                for(int n:BOTH)for(int a=1;a<=w;a++){
                    b.set(x+n*a,68+a/2,z+j,b.axis(STRIPPED_OAK_LOG,true));
                    if(a==w)b.post(x+n*a,z+j,68+a/2,71+a/2,STRIPPED_OAK_LOG);
                }
            }
            b.set(x,68,z+j,b.axis(STRIPPED_DARK_OAK_LOG,false));
        }
        b.post(x,z+11,68,74,STRIPPED_DARK_OAK_LOG);
        b.post(x,z+14,81,89,CHAIN);
        b.set(x,80,z+14,OCHRE_FROGLIGHT);
        for(int s:BOTH)b.flag(x+s*12,131,78,86,-s,b.dye);
    }

    static void salt(Port b){
        // Separate circular stores leave two winding routes between them.
        int[] xs={-62,-43,-25},zs={113,119,124};
        for(int i=0;i<3;i++){
            int x=xs[i],z=zs[i],r=8-i,h=10-2*i;
            for(int a=-r-1;a<=r+1;a++)for(int k=-r-1;k<=r+1;k++){
                int u=x+a,v=z+k;
                if(!b.owns(u,v))continue;
                double rad=hypot(a,k);
                if(rad>r+1.5)continue;
                int range=(int)round(rad);
                plinth(b,u,v,range>=r?CALCITE:SMOOTH_STONE);
                boolean entry=k>0&&abs(a)<=2;
                if(range==r){
                    b.post(u,v,67,QUAY+h,CALCITE);
                    b.set(u,67,v,POLISHED_ANDESITE);b.set(u,QUAY+h,v,CUT_SANDSTONE);
                    if((a==0||k==0)&&!entry)b.post(u,v,66+h-3,66+h-2,GRAY_STAINED_GLASS);
                    if(entry)b.post(u,v,67,71-abs(a)/2,AIR);
                }
                if(range<=r+1){
                    int y=QUAY+h+r+2-range;
                    b.set(u,y-1,v,SMOOTH_QUARTZ);
                    if(range<1)b.set(u,y,v,WAXED_WEATHERED_CUT_COPPER);
                    else b.set(u,y,v,RoofTile.pitch(range==r+1?WAXED_WEATHERED_CUT_COPPER_STAIRS:SMOOTH_SANDSTONE_STAIRS,
                         abs(a)>abs(k)?a<0?b.right:b.left:k<0?b.out:b.in));
                }
                if(range<=r-2&&k<=1&&abs(a)>1)b.post(u,v,67,67+min(2,(r-range)/2),WHITE_CONCRETE_POWDER);
            }
            b.post(x,z,QUAY+h+1,QUAY+h+r+2,STRIPPED_DARK_OAK_LOG);
            b.beam(x-r,QUAY+h,z,x+r,STRIPPED_DARK_OAK_LOG);
            b.girder(x,QUAY+h,z-r,z+r,STRIPPED_DARK_OAK_LOG);
            b.lamp(x,QUAY+h-1,z+2);
            b.flag(x,z,QUAY+h+r+2,QUAY+h+r+4,1,CYAN_WOOL);
            for(int u=x-2;u<=x+2;u++)for(int v=z+r+1;v<=134;v++)plinth(b,u,v,SMOOTH_SANDSTONE);
        }
    }

    static void exchange(Port b){
        // A ship broker's covered gallery crosses the route into town.
        // Three bays leave the central street and both footways open.
        int z=126;
        for(int i=-17;i<=17;i++)for(int j=-7;j<=7;j++){
            if(!b.owns(i,z+j))continue;
            int rise=abs(i)<8?3:0;
            int h=78+rise-(abs(j)+1)/2;
            b.set(i,h-1,z+j,b.axis(STRIPPED_SPRUCE_LOG,true));
            if(j==0)b.set(i,h,z,BRICKS);
            else b.set(i,h,z+j,RoofTile.lay(BRICK_STAIRS,j<0?b.out:b.in,
                abs(j)%2==1?RoofTile.Profile.HIGH:RoofTile.Profile.LOW));
            if(abs(i)<=16&&abs(j)<=5){
                b.set(i,74,z+j,b.axis(STRIPPED_OAK_LOG,false));
                if(abs(i)==7||abs(i)==16)b.post(i,z+j,75,h-2,STRIPPED_BIRCH_WOOD);
                if(abs(j)==5&&abs(i)<=7){
                    b.post(i,z+j,75,h-2,SPRUCE_LOG);
                    if(i%3!=0)b.post(i,z+j,75,76,LIGHT_BLUE_STAINED_GLASS);
                }
            }
        }
        for(int s:BOTH){
            for(int x:new int[]{-16,-7,7,16}){
                int v=z+s*5;
                b.box(x-1,67,v-1,x+1,68,v+1,STONE_BRICKS);
                b.post(x,v,69,74,STRIPPED_DARK_OAK_LOG);
                for(int a=1;a<4;a++)for(int u:BOTH)if(abs(x+u*a)<17)
                    b.set(x+u*a,70+a,v,b.axis(STRIPPED_SPRUCE_LOG,true));
            }
            b.beam(-17,74,z+s*5,17,STRIPPED_DARK_OAK_LOG);
            b.post(0,z+s*5,72,73,CHAIN);
            b.lamp(0,71,z+s*5);
        }
    }

    static void amber(Port b){
        int x=38,z=118;
        for(int i=-18;i<=18;i++)for(int j=-15;j<=16;j++){
            if(!b.owns(x+i,z+j))continue;
            int u=x+i,v=z+j;
            plinth(b,u,v,abs(i)%8==0||j%8==0?POLISHED_GRANITE:SMOOTH_SANDSTONE);
            if(!oct(i,j,14))continue;
            int r=max(max(abs(i),abs(j)),(2*(abs(i)+abs(j))+2)/3);
            if(r>=13){
                boolean portal=abs(i)<=3&&j>0;
                boolean glass=(abs(i)>=4&&abs(i)<=6||abs(j)<=2)&&!portal;
                b.post(u,v,67,79,r==14?SMOOTH_SANDSTONE:CUT_SANDSTONE);
                b.set(u,68,v,POLISHED_GRANITE);
                b.set(u,77,v,CHISELED_SANDSTONE);b.set(u,79,v,RED_TERRACOTTA);
                if(portal)b.post(u,v,67,75-abs(i)*abs(i)/4,AIR);
                if(glass)b.post(u,v,70,75,YELLOW_STAINED_GLASS);
            }
            if(r==11&&abs(i)+abs(j)==16){
                b.post(u,v,67,81,POLISHED_DIORITE);b.set(u,68,v,RED_TERRACOTTA);
            }
            double d=hypot(i,j);
            int level=79+(int)round(13*sqrt(max(0,1-d*d/214.)));
            level=max(level,80);
            if(d>13)b.post(u,v,79,level,RED_TERRACOTTA);
            Block metal=i==0||j==0||abs(i)==abs(j)?WAXED_CUT_COPPER:WAXED_WEATHERED_CUT_COPPER;
            b.post(u,v,level-2,level,metal);
        }
        b.box(x-2,92,z-2,x+2,94,z+2,YELLOW_STAINED_GLASS);
        b.post(x,z,92,94,OCHRE_FROGLIGHT);b.box(x-2,95,z-2,x+2,95,z+2,WAXED_CUT_COPPER);
        b.post(x,z,96,97,WAXED_COPPER_BLOCK);b.set(x,98,z,LIGHTNING_ROD);
        b.post(x,z,80,89,CHAIN);
        b.box(x-1,79,z-1,x+1,79,z+1,OCHRE_FROGLIGHT);
        for(int s:BOTH)for(int j=-6;j<=6;j++){
            b.set(x+7*s,67,z+j,SMOOTH_SANDSTONE);
            b.set(x+7*s,68,z+j,POLISHED_GRANITE_SLAB);
            if(abs(j)==4||j==0)b.set(x+8*s,67,z+j,CARTOGRAPHY_TABLE);
        }
        for(int i=-20;i<=20;i++){
            int u=x+i,v=135;
            b.box(u,75,v-3,u,75,v+3,SMOOTH_SANDSTONE);
            if(abs(i)==20||i%8==4||i%8==-4){
                b.post(u,v+2,67,74,CUT_SANDSTONE);
                b.set(u,68,v+2,RED_TERRACOTTA);b.set(u,74,v+2,POLISHED_DIORITE);
            }
            int d=abs(4-floorMod(i,8));
            if(d<=2)b.post(u,v+2,72+d,74,SMOOTH_SANDSTONE);
            b.set(u,76,v+2,RED_TERRACOTTA);
            if(d==4)b.lamp(u,74,v+3);
        }
    }
}
