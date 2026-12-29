package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static cn.crownatlas.Port.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The landing is lower than the promenade. The T-head gives pedestrian
 * access to both berths without a bridge across the harbour entrance. */
final class PortQuay {
    private PortQuay(){}
    static void piers(Port b){
        int eastEnd=b.style==2?199:203;
        for(int i=max(-32,b.x1);i<=min(32,b.x2);i++)for(int j=max(150,b.z1);j<=min(216,b.z2);j++){
            boolean stem=abs(i)<=4&&j<=172;
            boolean cross=abs(j-169)<=3&&i>=-30&&i<=32;
            boolean west=abs(i+27)<=3&&j>=166;
            boolean east=abs(i-29)<=3&&j>=166&&j<=eastEnd;
            boolean crane=i>=-25&&i<=-18&&abs(j-179)<=5;
            boolean load=i>=22&&i<=26&&abs(j-190)<=5;
            if(!(stem||cross||west||east||crane||load))continue;
            boolean beam=cross?floorMod(i,6)==0:j%6==0;
            int g=b.ground(i,j);
            if(g>=PIER)b.post(i,j,PIER+1,g+1,AIR);
            if(beam)b.set(i,PIER-1,j,b.axis(STRIPPED_DARK_OAK_LOG,!cross));
            b.set(i,PIER,j,beam?b.axis(STRIPPED_SPRUCE_LOG,!cross):
                    (b.roll(i,2,j,18)==0?OAK_PLANKS:SPRUCE_PLANKS).defaultBlockState());
            if(j==150)b.stair(i,PIER+1,j,SPRUCE_STAIRS,b.in);
        }
        for(int s:BOTH){
            for(int v=152;v<=164;v+=6)mooring(b,4*s,v,v==158);
            for(int x=-30;x<=30;x+=6){
                if(s==1&&(x<=-24||x>=24)||s==-1&&abs(x)<=4)continue;
                mooring(b,x,169+s*3,x%18==0);
            }
            for(int z=174;z<=216;z+=6){
                if(s<0||abs(z-179)>6)mooring(b,-27+3*s,z,z==216);
                if(z<=eastEnd&&(s>0||abs(z-190)>5))mooring(b,29+3*s,z,z>=eastEnd-5);
            }
            for(int z:new int[]{174,184})pile(b,-22+s*3,z);
            for(int z:new int[]{185,195})pile(b,24+s*2,z);
        }
        // The two gangways meet the hull exactly on the open part of the rail.
        for(int z=185;z<=187;z++){
            b.beam(-34,66,z,-32,STRIPPED_SPRUCE_LOG);
            b.stair(-31,66,z,SPRUCE_STAIRS,b.left);
            b.set(-30,66,z,AIR);b.set(-30,67,z,AIR);
        }
        for(int z=178;z<=180;z++){
            b.beam(34,66,z,35,STRIPPED_SPRUCE_LOG);
            b.stair(33,66,z,SPRUCE_STAIRS,b.right);
            b.set(32,66,z,AIR);b.set(32,67,z,AIR);
        }
        // Ladders descend down solid, driven piles to the waterline.
        for(int z:new int[]{204,210}){
            pile(b,-24,z);
            b.set(-24,PIER+1,z,AIR);b.set(-24,PIER+2,z,AIR);
            b.ladder(-23,z,64,PIER,b.right);
        }
        pile(b,26,198);b.post(26,198,66,69,AIR);
        b.ladder(25,198,64,PIER,b.left);
        if(b.near(-25,179,12,6))crane(b,-22,179,-1);
        if(b.variant%4==3&&b.near(28,190,10,6))crane(b,24,190,1);
        else if(b.near(24,190,3,6)){
            b.box(23,66,187,25,67,189,HAY_BLOCK);
            b.box(24,68,187,25,68,188,HAY_BLOCK);
            crate(b,23,66,192);
        }
        if(b.near(-28,207,4,7)){
            crate(b,-30,66,201);crate(b,-30,66,206);
            b.box(-30,66,212,-28,66,213,STRIPPED_OAK_LOG);
        }
    }
    private static void pile(Port b,int x,int v){
        if(b.owns(x,v))b.post(x,v,b.ground(x,v),PIER,SPRUCE_LOG);
    }
    private static void mooring(Port b,int x,int v,boolean light){
        if(!b.owns(x,v))return;
        pile(b,x,v);
        b.set(x,PIER+1,v,STRIPPED_DARK_OAK_LOG);
        if(light){
            b.post(x,v,PIER+2,PIER+3,SPRUCE_FENCE);
            b.set(x,PIER+4,v,LANTERN);
        }
    }
    /** A pair of tread wheels, a stone counterweight, bound spars and a
     * suspended crate. The operator can climb the inboard side of the mast. */
    private static void crane(Port b,int x,int z,int sign){
        for(int side:BOTH){
            b.beam(x-2,66,z+side*2,x+2,STRIPPED_DARK_OAK_LOG);
            b.post(x,z+side*2,67,74,SPRUCE_LOG);
            for(int j=0;j<3;j++)b.set(x+sign*(3-j),67+j,z+side*2,STRIPPED_SPRUCE_LOG);
            for(int i=-3;i<=3;i++)for(int k=-3;k<=3;k++){
                int r=i*i+k*k;
                if(r>=7&&r<=12)b.set(x+i,71+k,z+side*3,DARK_OAK_PLANKS);
                else if(r<7&&(i==0||k==0||abs(i)==abs(k)))
                    b.set(x+i,71+k,z+side*3,i==0?STRIPPED_OAK_LOG.defaultBlockState():b.axis(STRIPPED_OAK_LOG,true));
            }
        }
        b.girder(x,71,z-3,z+3,STRIPPED_DARK_OAK_LOG);
        b.post(x,z,66,80,STRIPPED_DARK_OAK_LOG);
        b.box(x-2,75,z-2,x+2,75,z+2,SPRUCE_PLANKS);
        b.ladder(x,z-1,66,75,b.in);
        b.set(x,81,z,LANTERN);
        b.beam(x-sign*5,77,z,x+sign*10,STRIPPED_DARK_OAK_LOG);
        for(int i=1;i<=9;i++){
            int h=75+(i-1)/4;
            b.set(x+sign*i,h,z,b.axis(SPRUCE_LOG,true));
        }
        for(int i=1;i<=9;i++){
            int h=80-i/4;
            b.set(x+sign*i,h,z,b.axis(CHAIN,true));
            if(i%4==0)b.set(x+sign*i,h+1,z,CHAIN);
        }
        b.box(x-sign*5,75,z-1,x-sign*4,76,z+1,POLISHED_ANDESITE);
        int hook=x+sign*10;
        b.set(hook,77,z,SPRUCE_LOG);
        b.post(hook,z,72,76,CHAIN);
        b.girder(hook,71,z-1,z+1,STRIPPED_DARK_OAK_LOG);
        b.box(hook-1,69,z-1,hook+1,70,z+1,STRIPPED_OAK_WOOD);
        for(int s:BOTH)b.girder(hook+s,69,z-1,z+1,SPRUCE_LOG);
    }
    static void crate(Port b,int x,int y,int z){
        b.box(x,y,z,x+1,y+1,z+1,STRIPPED_OAK_WOOD);
        b.beam(x,y+1,z,x+1,STRIPPED_SPRUCE_LOG);
        b.beam(x,y,z+1,x+1,STRIPPED_SPRUCE_LOG);
    }
    static void market(Port b){
        // Keep the middle of the quay, the stair and both mole entrances clear.
        for(int s:BOTH){
            int x=s*(b.style==1?22:18);
            if(b.near(x,139,9,6))stall(b,x,139,s<0?b.dye:b.style==1?GREEN_WOOL:RED_WOOL);
            if(b.near(s*38,141,8,7)){
                int u=s*38;
                crate(b,u,67,141);crate(b,u+2,67,141);crate(b,u+2,69,141);
                crate(b,u+2,67,139);
                for(int j=0;j<=2;j++)b.girder(u-3-j,67,137,143,SPRUCE_LOG);
                b.girder(u-4,68,137,143,SPRUCE_LOG);
                for(int v:new int[]{138,142})b.beam(u-5,69,v,u-3,DARK_OAK_LOG);
            }
            if(b.near(s*51,139,5,6))rack(b,s*51,139,s);
            if(b.near(s*8,146,4,5)){
                b.post(s*8,146,67,68,STONE_BRICKS);
                b.flag(s*8,146,69,76,s,b.dye);
            }
        }
    }
    private static void stall(Port b,int x,int z,Block cloth){
        for(int side:BOTH){
            b.beam(x-7,71,z+side*3,x+7,SPRUCE_LOG);
            for(int i:BOTH){
                b.post(x+side*6,z+i*3,67,71,STRIPPED_DARK_OAK_LOG);
                b.set(x+side*6,67,z+i*3,STONE_BRICKS);
            }
            b.box(x+side*2,67,z+3,x+side*5,67,z+3,SPRUCE_PLANKS);
            b.lamp(x+side*4,70,z+3);
            b.box(x+side*3,68,z+3,x+side*4,68,z+3,side<0?PUMPKIN:MELON);
        }
        for(int i=-7;i<=7;i++)for(int j=-4;j<=4;j++){
            int h=74-abs(j)/2;
            b.set(x+i,h,z+j,floorMod(i,4)<2?cloth:WHITE_WOOL);
            if(abs(j)==4&&i%2==0)b.set(x+i,h-1,z+j,cloth);
        }
        b.beam(x-7,73,z,x+7,SPRUCE_LOG);
        b.girder(x-6,72,z-2,z+2,SPRUCE_LOG);
        b.girder(x+6,72,z-2,z+2,SPRUCE_LOG);
        crate(b,x-5,67,z-2);crate(b,x+3,67,z-2);
        b.box(x-1,67,z-3,x+1,67,z-2,HAY_BLOCK);
    }
    private static void rack(Port b,int x,int z,int sign){
        for(int s:BOTH){
            b.post(x+4*s,z,67,72,SPRUCE_LOG);
            b.set(x+4*s,67,z,POLISHED_ANDESITE);
        }
        b.beam(x-5,72,z,x+5,STRIPPED_DARK_OAK_LOG);
        b.lamp(x+sign*5,71,z);
        for(int i=-3;i<=3;i++)for(int y=68;y<=71;y++)
            if(y>=69+(i&1)||abs(i)==3)b.rail(x+i,y,z,IRON_BARS,true);
        b.girder(x,67,z+1,z+4,STRIPPED_SPRUCE_LOG);
        b.girder(x+1,67,z+1,z+4,STRIPPED_SPRUCE_LOG);
        b.set(x,68,z+2,LANTERN);
    }
}
