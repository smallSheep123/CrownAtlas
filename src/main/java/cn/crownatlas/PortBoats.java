package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Port.BOTH;
import static java.lang.Math.*;

/** Rigging and deck fittings on the vessels tied to the existing two
 * gangways. Leave the fairway and each three-wide boarding gap clear.
 * Small lake yards have no deep-sea rigging or raised forecastle. */
final class PortBoats {
    private final Port b;
    private final int x,z;
    private PortBoats(Port b,int x,int z){this.b=b;this.x=x;this.z=z;}

    static void rig(Port b,int x,int z,boolean west){
        var v=new PortBoats(b,x,z);
        if(west)switch(b.variant){
            case 0 -> v.loftBoat();
            case 1 -> v.fishingSmack();
            case 2 -> v.ferry();
            case 3 -> v.reedBarge();
            case 5 -> v.guardship();
            case 6 -> v.saltBarge();
            case 7 -> v.coaster();
            default -> throw new IllegalArgumentException("western berth "+b.variant);
        }
        else switch(b.variant){
            case 0 -> v.lugger();
            case 1 -> v.pots();
            case 2 -> v.wherry();
            case 3 -> v.netBoat();
            case 4 -> v.repair();
            case 7 -> v.pilot();
            case 8 -> v.launch();
            default -> throw new IllegalArgumentException("eastern berth "+b.variant);
        }
    }
    private void tent(int at,int half,int width,int eave,Block cloth,Block stripe){
        for(int i=-width;i<=width;i++){
            int h=eave+(width-abs(i)+1)/2;
            b.box(x+i,h,z+at-half,x+i,h,z+at+half,abs(i)==width?stripe:cloth);
            for(int s:BOTH){
                b.set(x+i,h-1,z+at+s*half,abs(i)%2==0?cloth:stripe);
                if(abs(i)==width)b.post(x+i,z+at+s*half,67,eave-1,STRIPPED_SPRUCE_LOG);
            }
        }
        for(int s:BOTH)b.girder(x+s*width,eave-1,z+at-half,z+at+half,SPRUCE_LOG);
        b.girder(x,eave+(width+1)/2-1,z+at-half,z+at+half,STRIPPED_OAK_LOG);
    }
    private void benches(int v,int end,int width){
        for(int t=v;t<=end;t+=2)for(int s:BOTH){
            if(x>0&&s<0&&t>=-6&&t<=-4)continue; // cutter gangway
            b.box(x+s,67,z+t,x+s*width,67,z+t,OAK_SLAB);
            b.set(x+s*width,67,z+t,SPRUCE_SLAB);
        }
    }
    private void coil(int i,int v){
        b.set(x+i,67,z+v,STRIPPED_OAK_LOG);
        b.set(x+i,68,z+v,BROWN_CARPET);
    }
    private void spar(int at,int high,int width,Block band,boolean bundled){
        b.post(x,z+at,67,high+2,STRIPPED_SPRUCE_LOG);
        b.beam(x-width,high,z+at,x+width,STRIPPED_DARK_OAK_LOG);
        if(bundled)for(int i=1-width;i<width;i++){
            b.set(x+i,high-1,z+at,floorMod(i,3)==0?band:WHITE_WOOL);
            if(i%3!=0)b.set(x+i,high-2,z+at,LIGHT_GRAY_WOOL);
        }
        b.flag(x,z+at,high+3,high+5,1,band);
    }
    private void winch(int i,int k,int side){
        b.post(x+i,z+k,67,75,DARK_OAK_LOG);
        for(int n=1;n<=6;n++){
            int h=69+n;
            b.post(x+i+side*n,z+k,h-1,h,STRIPPED_OAK_LOG);
            b.set(x+i+side*n,75,z+k,b.axis(CHAIN,true));
        }
        b.beam(x+i,76,z+k,x+i+side*6,STRIPPED_SPRUCE_LOG);
        b.post(x+i+6*side,z+k,71,75,CHAIN);
        b.lamp(x+i+6*side,70,z+k);
    }
    // White sail loft. Unbleached canvas is bundled round the spare spars.
    private void loftBoat(){
        tent(-10,2,4,71,WHITE_WOOL,BROWN_WOOL);
        for(int i=-4;i<=2;i+=2){
            b.girder(x+i,67,z-3,z+5,STRIPPED_BIRCH_LOG);
            b.box(x+i,68,z-2,x+i,68,z+4,WHITE_WOOL);
            for(int k:new int[]{-1,3})b.set(x+i,68,z+k,BROWN_WOOL);
        }
        winch(-3,7,1);
        PortSail.hang(b,x,z);
    }
    private void lugger(){
        spar(0,82,5,YELLOW_WOOL,false);
        for(int j=0;j<10;j++){
            int l=-4+j/3,r=4-j/5;
            int k=z+1+(int)round(1.7*sin(j*.35));
            b.box(x+l,81-j,k,x+r,81-j,z+1+(int)round(1.7*sin((j+1)*.35)),j==7?YELLOW_WOOL:WHITE_WOOL);
            b.set(x+l,81-j,k,LIGHT_GRAY_WOOL);
        }
        b.beam(x-4,82,z+1,x+4,STRIPPED_SPRUCE_LOG);
        b.beam(x-1,71,z+1,x+3,STRIPPED_OAK_LOG);
        benches(-8,-2,2);
    }
    // Bell haven. Tubs on the deck, bare poles and nets set out to dry.
    private void fishingSmack(){
        tent(-10,2,3,70,BLUE_WOOL,LIGHT_GRAY_WOOL);
        spar(2,78,6,BLUE_WOOL,true);
        for(int s:BOTH){
            b.post(x-4,z+s*5,67,73,STRIPPED_SPRUCE_LOG);
            for(int j=1;j<=4;j++)coil(3,s*j);
        }
        b.girder(x-4,74,z-5,z+5,STRIPPED_OAK_LOG);
        for(int j=-4;j<=4;j++){
            b.set(x-4,73,z+j,DryingNet.panel(b.out.getAxis(),true));
            b.set(x-4,72,z+j,DryingNet.panel(b.out.getAxis(),false));
        }
    }
    private void pots(){
        for(int i=-2;i<=2;i+=2)for(int j=0;j<=5;j+=2){
            b.set(x+i,67,z+j,COMPOSTER);
            if(i==2)b.set(x+i,68,z+j,SPRUCE_TRAPDOOR);
        }
        b.post(x,z-7,67,72,SPRUCE_LOG);b.set(x,73,z-7,LANTERN);
    }
    private void ferry(){
        tent(1,5,4,71,YELLOW_WOOL,WHITE_WOOL);
        benches(-3,5,3);benches(-10,-8,3);
        for(int i:BOTH){
            b.post(x+i*3,z+7,67,70,STRIPPED_ACACIA_LOG);
            b.set(x+3*i,71,z+7,LANTERN);
        }
        b.girder(x-5,68,z-9,z+4,STRIPPED_OAK_LOG);
    }
    private void wherry(){
        benches(-8,5,2);
        for(int j=-9;j<=4;j+=3)b.set(x+3,67,z+j,STRIPPED_OAK_LOG);
        b.girder(x+3,68,z-9,z+4,STRIPPED_BIRCH_LOG);
    }
    private void reedBarge(){
        for(int i=-4;i<=3;i+=3)for(int j=-3;j<=5;j+=3){
            int top=68+floorMod(i+j,3);
            b.box(x+i,67,z+j,x+i+1,top,z+j+1,HAY_BLOCK);
            b.beam(x+i,top+1,z+j,x+i+1,STRIPPED_MANGROVE_LOG);
        }
        tent(-10,2,3,70,ORANGE_WOOL,RED_WOOL);
        spar(8,75,4,RED_WOOL,true);
    }
    private void netBoat(){
        for(int i:BOTH){
            b.post(x+i*2,z+1,67,74,SPRUCE_LOG);
            for(int j=1;j<=3;j++)b.post(x+i*(2+j),z+1,73-j,74-j,STRIPPED_SPRUCE_LOG);
            b.post(x+i*5,z+1,65,71,CHAIN);
        }
        b.beam(x-2,75,z+1,x+2,STRIPPED_DARK_OAK_LOG);
        for(int j=-6;j<=4;j+=2)coil(2,j);
    }
    // Seaports. A keel under repair, a patrol ship at rest, cargo under
    // hatches, a two-masted coaster, a pilot launch and a covered barge.
    private void repair(){
        for(int k=-8;k<=6;k+=3){
            if(k>=-6&&k<=-4)continue;
            b.beam(x-3,68,z+k,x+3,STRIPPED_OAK_LOG);
            for(int s:BOTH)b.post(x+3*s,z+k,67,69,STRIPPED_DARK_OAK_LOG);
        }
        for(int i=-1;i<=1;i++)b.girder(x+i,69,z-8,z+6,STRIPPED_SPRUCE_LOG);
        b.post(x,z-9,67,71,SPRUCE_LOG);b.set(x,72,z-9,LANTERN);
    }
    private void guardship(){
        spar(1,85,8,BLUE_WOOL,true);
        for(int side:BOTH)for(int j=-3;j<=9;j+=2){
            int u=x+side*6;
            b.post(u,z+j,67,68,j%4==1?BLUE_WOOL:LIGHT_GRAY_WOOL);
            b.set(u,69,z+j,DARK_OAK_SLAB);
        }
        for(int j=-3;j<=7;j+=2)b.beam(x-4,67,z+j,x+4,STRIPPED_SPRUCE_LOG);
        b.flag(x,z-14,71,79,-1,BLUE_WOOL);
    }
    private void saltBarge(){
        for(int j=-3;j<8;j+=4)for(int i=-4;i<=3;i+=4){
            b.box(x+i,67,z+j,x+i+2,68,z+j+2,SMOOTH_QUARTZ);
            b.box(x+i,69,z+j,x+i+2,69,z+j+2,LIGHT_GRAY_WOOL);
            b.girder(x+i+1,69,z+j,z+j+2,STRIPPED_SPRUCE_LOG);
        }
        winch(3,5,-1);
        b.flag(x,z-14,71,76,1,ORANGE_WOOL);
    }
    private void coaster(){
        spar(-3,83,7,BLUE_WOOL,true);
        spar(8,80,6,WHITE_WOOL,true);
        for(int j=0;j<7;j+=2)for(int i:BOTH)PortQuay.crate(b,x+3*i,67,z+j);
    }
    private void pilot(){
        spar(1,78,4,RED_WOOL,true);
        benches(-8,-3,2);
        b.beam(x-3,69,z+1,x+3,STRIPPED_OAK_LOG);
    }
    private void launch(){
        tent(1,4,3,70,YELLOW_WOOL,RED_WOOL);
        benches(-3,4,2);
        for(int k:BOTH){
            b.post(x+2*k,z-7,67,71,STRIPPED_DARK_OAK_LOG);
            b.set(x+2*k,72,z-7,LANTERN);
        }
    }
}
