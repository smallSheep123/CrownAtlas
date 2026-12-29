package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

import static cn.crownatlas.PalaceTower.Top.*;
import static cn.crownatlas.PalaceTower.at;

/** Site-specific plans drawn from the local trade and position on the hill.
 * Features outside the house yard take their own natural datum. */
final class PalaceCourt {
    static void paint(Palace p){
        switch(p.plan){
            case SALT -> {
                // White evaporation pans below the customs house and toll bell.
                for(int i=0;i<3;i++){
                    pool(p,23+i*13,25,5,13,CALCITE);
                    stack(p,-47,14+11*i,CALCITE);
                }
                at(p,-30,105,9,37,DIAL);
                shed(p,33,64,9,7,10,p.flag);
                for(int i=0;i<3;i++)stack(p,30+i*4,63,CALCITE);
                crane(p,-10,64);
                shed(p,-7,15,10,5,8,YELLOW_WOOL);
            }
            case SHIP -> {
                // A ship under repair. The projecting ribs are visible from below.
                hull(p,-16,46);
                at(p,-34,115,6,30,PalaceTower.Top.LIGHT);
                for(int x=-46;x<=24;x+=14)mast(p,x,11,20+abs(x%7));
                crane(p,49,48);
                for(int x=-10;x<=12;x+=6)stack(p,x,115,SPRUCE_WOOD);
            }
            case AMBER -> {
                // A small port whose east and west rooms face the same weighbeam.
                for(int sign:Palace.BOTH){
                    shed(p,sign*24,67,8,5,7,sign>0?p.flag:ORANGE_WOOL);
                    for(int i=-1;i<=1;i++)stack(p,sign*24+i*5,67,i==0?HONEYCOMB_BLOCK:OAK_PLANKS);
                    mast(p,sign*20,20,14);
                }
                at(p,-6,108,5,19,DIAL);
                for(int i=0;i<2;i++)crane(p,35,18+i*19);
            }
            case REFUGE -> {
                at(p,14,112,6,31,SPIRE);
                for(int i=0;i<3;i++){
                    grove(p,-42,12+12*i,14+3*i);
                    grove(p,41,18+11*i,11+2*i);
                }
                pool(p,7,43,14,5,PRISMARINE_BRICKS);
                for(int i=0;i<3;i++)herbs(p,-2,81+i*11,3,4);
            }
            case ASSAY -> {
                // An assay platform, skewed mill sheds and three firing stacks.
                for(int i=0;i<3;i++){
                    at(p,11+i*13,118,5,35+i*9,FLUE);
                    stack(p,9+i*11,68,i==0?RAW_IRON_BLOCK:i==1?COAL_BLOCK:RAW_COPPER_BLOCK);
                }
                at(p,-48,32,7,27,BATTERY);
                for(int i=0;i<2;i++){
                    shed(p,14+i*25,26,9,9,12,DEEPSLATE_TILES);
                    kiln(p,14+i*25,26);
                }
            }
            case ABBEY -> {
                at(p,-34,66,7,45,SPIRE);at(p,33,88,10,56,SPIRE);
                for(int i=0;i<3;i++){
                    grove(p,19+i*13,25,24-i*4);
                    grove(p,-46+i*14,12,17+3*i);
                }
                cloister(p,26,107,39,123,12);
                pool(p,-31,117,12,5,SEA_LANTERN);
            }
            case CLOTH -> {
                for(int i=0;i<4;i++){
                    dye(p,-36+8*i,69,i);
                    loom(p,27+8*i,21,i);
                }
                at(p,36,106,9,35,PalaceTower.Top.LIGHT);
                crane(p,-18,32);
                pool(p,-43,34,12,7,DARK_PRISMARINE);
            }
            case SHEAF -> {
                at(p,-18,101,9,28,MILL);
                for(int j=0;j<2;j++)for(int i=0;i<3;i++)field(p,-43+i*19,16+j*19);
                shed(p,1,64,5,9,8,MUD_BRICKS);
                for(int v:new int[]{58,63,74})stack(p,1,v,HAY_BLOCK);
            }
            case LIBRARY -> {
                at(p,6,62,9,36,SPIRE);
                pool(p,-39,65,9,13,SEA_LANTERN);
                cloister(p,20,52,37,73,9);
                for(int s:Palace.BOTH)for(int i=0;i<3;i++)grove(p,-19+s*17,11+i*12,16+i*4);
            }
            case GARRISON -> {
                at(p,-27,93,5,30,BATTERY);at(p,21,107,9,38,BATTERY);
                at(p,-43,27,8,22,BATTERY);
                for(int i=0;i<4;i++)target(p,8+i*11,44);
                mast(p,-24,66,27);
            }
            case CARAVAN -> {
                // Low enclosure with open pens and one covered well.
                cloister(p,-31,95,-1,110,6);
                pool(p,-19,102,7,3,CUT_SANDSTONE);
                at(p,-29,16,6,19,PalaceTower.Top.LIGHT);
                for(int j=0;j<3;j++){
                    shade(p,39,13+j*16,j%2==1?ORANGE_WOOL:YELLOW_WOOL);
                    stack(p,-40+j*13,46,RED_TERRACOTTA);
                }
            }
            case APIARY -> {
                for(int i=0;i<3;i++)for(int j=0;j<2;j++){
                    int x=-41+i*14,v=14+j*21;
                    herbs(p,x,v,5,7);
                    p.post(x,v,p.ground(x,v)+1,p.ground(x,v)+2,BEEHIVE);
                }
                for(int i=0;i<3;i++)grove(p,33,12+i*13,17+i*2);
                at(p,-19,100,7,21,SPIRE);
                herbs(p,-19,88,9,4);
            }
            case EXCHANGE -> {
                // A covered market arcade and a separate accounting tower.
                cloister(p,-43,48,-1,60,10);
                at(p,33,63,9,39,DIAL);
                for(int i=0;i<4;i++){
                    shade(p,-44+i*13,26,i%2==0?BLUE_WOOL:LIGHT_BLUE_WOOL);
                    stack(p,-39+i*11,112,i%2==0?BLUE_WOOL:WHITE_WOOL);
                }
                mast(p,42,22,30);
            }
            case STARS -> {
                at(p,24,108,12,34,DIAL);
                for(int i=0;i<3;i++)sundial(p,-47+i*25,17,7+i);
                pool(p,-38,46,10,6,WAXED_OXIDIZED_CUT_COPPER);
                for(int i=0;i<3;i++)mast(p,4+i*14,49,14+3*i);
            }
            case SIGNAL -> {
                at(p,26,115,7,45,PalaceTower.Top.LIGHT);
                for(int i=0;i<4;i++)mast(p,5+i*12,21,24+i*5);
                at(p,33,45,7,27,BATTERY);
                for(int i=0;i<3;i++)loom(p,-53+i*12,42,3-i);
            }
        }
    }
    private static int pad(Palace p,int x,int z,int w,int r,Block floor){
        int h=p.ground(x,z);
        for(int i=max(p.x1,x-w);i<=min(p.x2,x+w);i++)
            for(int j=max(p.v1,z-r);j<=min(p.v2,z+r);j++)p.grade(i,j,h,floor);
        return h;
    }
    private static void pool(Palace p,int x,int z,int w,int r,Block floor){
        if(!p.hit(x-w,z-r,x+w,z+r))return;
        int h=pad(p,x,z,w,r,p.light);
        p.box(x-w+1,h-2,z-r+1,x+w-1,h-2,z+r-1,floor);
        p.box(x-w+1,h-1,z-r+1,x+w-1,h,z+r-1,WATER);
        for(int i:Palace.BOTH){
            p.box(x-w,h-2,z+i*r,x+w,h-1,z+i*r,p.stone);
            p.box(x+i*w,h-2,z-r,x+i*w,h-1,z+r,p.stone);
        }
        for(int s:Palace.BOTH)for(int t:Palace.BOTH)p.set(x+s*w,h+1,z+t*r,LANTERN);
    }
    private static void stack(Palace p,int x,int z,Block goods){
        if(!p.hit(x-2,z-2,x+2,z+2))return;
        int h=p.ground(x,z);
        p.box(x-2,h,z-2,x+2,h+2,z+2,goods);
        p.box(x-2,h+3,z-1,x,h+4,z+1,goods);
        p.set(x+2,h+3,z,BARREL);
    }
    private static void mast(Palace p,int x,int z,int height){
        if(!p.hit(x-4,z-2,x+6,z+2))return;
        int h=p.ground(x,z),k=h+height;
        p.box(x-1,h-1,z-1,x+1,h+2,z+1,p.stone);
        p.post(x,z,h+3,k,p.frame);
        p.box(x-4,k-5,z,x+4,k-5,z,p.frame);
        for(int sign:Palace.BOTH)p.lantern(x+4*sign,z,k-8,k-6);
        p.flag(x,z,k,6);
    }
    private static void crane(Palace p,int x,int z){
        if(!p.hit(x-3,z-3,x+9,z+3))return;
        int h=pad(p,x,z,2,2,p.stone);
        p.box(x-1,h+1,z-1,x+1,h+13,z+1,p.frame);
        p.box(x-3,h+13,z-1,x+9,h+14,z+1,p.wood);
        for(int i=0;i<6;i++)p.post(x+i,z,h+7+i,h+9+i,p.frame);
        p.post(x+8,z,h+7,h+12,CHAIN);
        p.box(x+7,h+5,z-1,x+9,h+6,z+1,STRIPPED_OAK_WOOD);
    }
    private static void shed(Palace p,int x,int z,int w,int r,int h,Block b){
        if(!p.hit(x-w-1,z-r-1,x+w+1,z+r+1))return;
        int y=pad(p,x,z,w,r,p.wood);
        for(int a:Palace.BOTH)for(int c:Palace.BOTH){
            p.post(x+a*w,z+c*r,y+1,y+h,p.frame);
            p.set(x+a*w,y+h-3,z+c*r,p.light);
        }
        for(int a=-r-1;a<=r+1;a++){
            int k=y+h+(r+1-abs(a))/2;
            p.box(x-w-1,k==y+h?k:k-1,z+a,x+w+1,k,z+a,a%4==0?p.edge:b);
        }
        p.lantern(x,z,y+h-3,y+h+(r+1)/2-1);
    }
    private static void shade(Palace p,int x,int z,Block b){shed(p,x,z,5,5,6,b);}
    private static void cloister(Palace p,int a,int b,int c,int d,int h){
        for(int i:Palace.BOTH){
            int u=i==1?a:c,v=i==1?b:d;
            p.box(a-2,h,v-2,c+2,h+1,v+2,p.light);
            p.box(u-2,h,b-2,u+2,h+1,d+2,p.light);
            p.box(a-2,h+2,v,c+2,h+2,v,p.roof);p.box(u,h+2,b-2,u,h+2,d+2,p.roof);
            for(int j=b;j<=d;j+=5)p.post(u,j,1,h-1,p.frame);
            for(int j=a;j<=c;j+=5)p.post(j,v,1,h-1,p.frame);
        }
    }
    private static void grove(Palace p,int x,int z,int h){
        if(!p.hit(x-5,z-5,x+5,z+5))return;
        int y=p.ground(x,z);
        p.post(x,z,y+1,y+h-1,SPRUCE_LOG);
        var leaves=SPRUCE_LEAVES.defaultBlockState().setValue(PERSISTENT,true);
        for(int k=4;k<=h;k++){
            int w=min(5,(h-k+1)/2);
            if(k%4==0&&w>2)w-=2;
            for(int i=-w;i<=w;i++)for(int j=-w;j<=w;j++)
                if(abs(i)+abs(j)<=w+1&&(i!=0||j!=0||k==h))p.set(x+i,y+k,z+j,leaves);
        }
    }
    private static void herbs(Palace p,int x,int z,int w,int r){
        if(!p.hit(x-w,z-r,x+w,z+r))return;
        int y=pad(p,x,z,w,r,GRASS_BLOCK);
        for(int i=x-w;i<=x+w;i++)for(int j=z-r;j<=z+r;j++){
            boolean edge=abs(i-x)==w||abs(j-z)==r;
            if(edge)p.set(i,y+1,j,OAK_SLAB);
            else if(i%3!=0)p.set(i,y+1,j,(i+j)%3==0?CORNFLOWER:j%2==0?AZURE_BLUET:OXEYE_DAISY);
        }
    }
    private static void field(Palace p,int x,int z){
        if(!p.hit(x-8,z-8,x+8,z+8))return;
        int y=pad(p,x,z,8,8,PACKED_MUD);
        for(int i=-7;i<=7;i++)for(int j=-7;j<=7;j++){
            if(i==0)p.set(x,y,z+j,WATER);
            else if(abs(i)<=4){
                p.set(x+i,y,z+j,FARMLAND.defaultBlockState().setValue(MOISTURE,7));
                p.set(x+i,y+1,z+j,WHEAT.defaultBlockState().setValue(AGE_7,7));
            }
        }
    }
    private static void hull(Palace p,int x,int z){
        if(!p.hit(x-28,z-10,x+28,z+10))return;
        int h=pad(p,x,z,28,10,GRAVEL);
        for(int i=-26;i<=26;i++){
            int rise=max(0,abs(i)-18),w=min(8,27-abs(i));
            p.post(x+i,z,h+1,h+3+rise,p.frame);
            for(int j=-w;j<=w;j++){
                int y=h+3+rise+abs(j)/2;
                p.post(x+i,z+j,y-1,y,SPRUCE_PLANKS);
                if(abs(j)==w)p.post(x+i,z+j,y+1,y+(i%5==0?6:2),i%5==0?p.frame:p.wood);
            }
        }
    }
    private static void kiln(Palace p,int x,int z){
        if(!p.hit(x-4,z-4,x+4,z+4))return;
        int h=p.ground(x,z);
        p.box(x-3,h+1,z-3,x+3,h+6,z+3,BRICKS);
        p.box(x-2,h+7,z-2,x+2,h+9,z+2,p.stone);
        p.box(x-2,h+2,z-3,x+2,h+3,z-3,SHROOMLIGHT);
        p.box(x-2,h+2,z-4,x+2,h+3,z-4,IRON_BARS);
    }
    private static void dye(Palace p,int x,int z,int i){
        Block b=switch(i){case 0 -> RED_WOOL;case 1 -> CYAN_WOOL;case 2 -> BLUE_WOOL;default -> YELLOW_WOOL;};
        for(int j=-12;j<=12;j+=6){
            p.box(x-2,1,z+j-2,x+2,2,z+j+2,p.frame);
            p.box(x-1,2,z+j-1,x+1,2,z+j+1,b);
        }
    }
    private static void loom(Palace p,int x,int z,int i){
        if(!p.hit(x-3,z-5,x+3,z+5))return;
        int y=pad(p,x,z,3,5,p.wood);
        for(int s:Palace.BOTH)p.post(x,z+s*5,y+1,y+10,p.frame);
        p.box(x,y+10,z-5,x,y+10,z+5,p.frame);
        for(int j=-4;j<=4;j++)p.post(x,z+j,y+2,y+9,(j+i)%4==0?p.flag:WHITE_WOOL);
    }
    private static void target(Palace p,int x,int z){
        if(!p.hit(x-3,z-3,x+3,z+3))return;
        int y=pad(p,x,z,3,3,COARSE_DIRT);
        p.post(x,z,y+1,y+5,p.frame);
        p.box(x-2,y+3,z,x+2,y+7,z,HAY_BLOCK);
        p.set(x,y+5,z-1,TARGET);
    }
    private static void sundial(Palace p,int x,int z,int r){
        if(!p.hit(x-r,z-r,x+r,z+r))return;
        int h=p.ground(x,z);
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            if(i*i+j*j>r*r||!p.owns(x+i,z+j))continue;
            p.grade(x+i,z+j,h,i==0||j==0||abs(i)==abs(j)?p.frame:p.light);
        }
        p.post(x,z,h+1,h+r,p.metal);
    }
}
