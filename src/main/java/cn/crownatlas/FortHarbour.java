package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** The harbour machinery is carried by the two cheeks of the existing
 * gate. Dispatch is by permanent harbour, not by a per-chunk variant.
 * The two rails at z=-6 and z=8 flank the through walk. */
final class FortHarbour {
    private static final int[] SIDES={-1,1};
    private static final int[] RAILS={-6,8};
    private final Fortifications f;
    private final FortMasonry m;

    private FortHarbour(Fortifications f){this.f=f;m=f.m;}
    static boolean paint(Fortifications f){
        var works=new FortHarbour(f);
        switch(f.city.t.id()){
            case 19 -> works.saltBridge();
            case 40 -> works.shipCradle();
            case 50 -> works.balance();
            case 94 -> works.cage();
            default -> {return false;} // Twin Masts retains its original crane.
        }
        return true;
    }
    private void b(int x,int y,int z,Block block){f.b(x,f.h+y,z,block);}
    private void post(int x,int z,int low,int high,Block block){f.post(x,z,f.h+low,f.h+high,block);}
    private void box(int x,int y,int z,int x2,int y2,int z2,Block block){
        f.box(x,f.h+y,z,x2,f.h+y2,z2,block);
    }
    private void along(int x1,int x2,int y,int z){
        for(int x=max(x1,f.left);x<=min(x2,f.right);x++)f.b(x,f.h+y,z,f.beam);
    }
    private void across(int x,int y,int z1,int z2){
        for(int z=max(z1,f.lo);z<=min(z2,f.hi);z++)f.b(x,f.h+y,z,f.rafter);
    }
    private void lit(int x,int z,int y,int high){f.light(x,z,f.h+y,f.h+high);}

    /** Salt is unloaded under a roof. The exposed treadwheel turns the
     * winding drum at the inland end of a braced transfer bridge. */
    private void saltBridge(){
        for(int z:RAILS){
            for(int x=-15;x<=15;x++){
                int pitch=floorMod(x+15,6);
                if(pitch==0)post(x,z,1,13,m.post);
                else{
                    int rise=min(pitch,6-pitch);
                    post(x,z,5+rise,9,m.post);
                    post(x,z,10,13,pitch==3?IRON_BARS:CALCITE);
                }
                b(x,2,z,m.boards);
            }
            along(-15,15,9,z);along(-15,15,13,z);
        }
        box(-15,9,-6,15,9,8,m.boards);
        for(int z=-8;z<=10;z++){
            int rise=(9-abs(z-1))/2;
            box(-16,13+rise,z,16,14+rise,z,abs(z-1)>7?YELLOW_TERRACOTTA:m.tile);
            for(int x:new int[]{-15,15})if(abs(z-1)<=7){
                post(x,z,abs(z)<=3?6:1,8,abs(z-1)==7?m.post:m.boards);
                post(x,z,10,13+rise,m.post);
            }
        }
        along(-16,16,19,1);
        // Wheel, hub and bearing reach back into the covered floor.
        box(-15,2,8,-5,9,8,CALCITE);
        box(-11,5,6,-9,7,11,m.post);
        for(int x=-6;x<=6;x++)for(int y=-6;y<=6;y++){
            int r=x*x+y*y;
            if(r>40)continue;
            boolean spoke=x*y==0||abs(x)==abs(y)||abs(x)==abs(y)+1;
            if(r>=24||spoke){
                box(x-10,y+6,10,x-10,y+6,11,r>=24?m.post:STRIPPED_OAK_LOG);
                if(r>=24&&spoke)b(x-10,y+6,12,WAXED_CUT_COPPER);
            }
            if(r<=2)b(x-10,y+6,12,WAXED_EXPOSED_CUT_COPPER);
        }
        // A pallet of bagged salt hangs clear of the road to the right.
        for(int x:new int[]{7,13}){
            across(x,10,6,14);across(x,11,6,14);
            for(int i=0;i<5;i++)post(x,9+i,5+i,6+i,m.post);
            post(x,13,-4,9,CHAIN);
        }
        box(6,-6,11,14,-5,15,m.boards);
        box(8,-4,12,12,-2,14,WHITE_WOOL);
        box(9,-1,12,11,-1,14,CALCITE);
        for(int x:new int[]{7,13})across(x,-4,11,15);
        along(6,14,10,14);lit(10,14,6,9);
        for(int x:new int[]{-9,0,9}){across(x,8,-9,-6);lit(x,-9,4,7);}
    }

    /** A balance beam hangs from two A frames on a common pivot. The
     * ore hopper is lower than the pan of stamped reference weights. */
    private void balance(){
        for(int z:RAILS){
            along(-16,16,2,z);
            for(int x=-16;x<=16;x+=4)post(x,z,1,3,m.post);
            for(int s:SIDES)for(int i=0;i<=7;i++){
                int x=s*(7-i);
                post(x,z,1+i*2,4+i*2,m.post);
                if(i>=4)post(x,z+Integer.signum(z),2+i*2,3+i*2,m.trim);
            }
            along(-5,5,7,z);
        }
        box(-1,15,-9,1,16,11,m.post);
        post(0,8,17,20,m.post);
        b(0,21,8,WAXED_CUT_COPPER);
        for(int i=-13;i<=13;i++){
            int y=15+floorDiv(i+2,5);
            post(i,11,y,y+1,m.post);
            if(i%4==0)b(i,y,12,WAXED_CUT_COPPER);
        }
        box(-1,14,12,1,17,12,WAXED_EXPOSED_CUT_COPPER);
        b(0,16,13,SHROOMLIGHT);
        post(0,12,10,13,CHAIN);
        box(-1,7,11,1,9,13,ORANGE_STAINED_GLASS);
        b(0,8,12,SHROOMLIGHT);
        b(0,6,12,WAXED_CUT_COPPER);
        for(int s:SIDES){
            int x=s*11,y=15+floorDiv(x+2,5),base=y-10;
            along(x-3,x+3,y-1,11);
            for(int k:SIDES)post(x+3*k,11,base+2,y-2,CHAIN);
            box(x-3,base+2,9,x+3,base+2,13,WAXED_CUT_COPPER);
            box(x-2,base+1,9,x+2,base+1,13,WAXED_EXPOSED_CUT_COPPER);
            box(x-1,base,10,x+1,base,12,m.post);
            if(s<0){
                box(x-2,base+3,10,x+2,base+4,12,ORANGE_TERRACOTTA);
                box(x-1,base+5,10,x+1,base+5,11,HONEYCOMB_BLOCK);
            }else{
                box(x-1,base+3,10,x+1,base+5,12,POLISHED_DEEPSLATE);
                along(x-1,x+1,base+4,9);
            }
            int u=13*s;
            post(u,9,-17,1,m.post);
            for(int j=0;j<7;j++)b(u,-5-j*2,10,j%2==0?m.thread:m.trim);
            across(u,3,8,11);lit(u,11,0,2);
        }
    }

    /** Paired sheer legs lift the curved ribs of a half-built hull. The
     * keel runs parallel to the curtain on the outside of the arch. */
    private void shipCradle(){
        for(int z:RAILS){
            for(int s:SIDES){
                for(int i=0;i<=12;i++){
                    int x=s*(14-i),y=i*3/2;
                    post(x,z,y,y+3,m.post);
                    post(x,z+Integer.signum(z),y+1,y+2,m.boards);
                }
                post(s*14,z,1,6,m.post);
                post(s*10,z,1,8,m.post);
            }
            along(-15,15,2,z);
            along(-14,14,12,z);
            along(-4,4,20,z);
            along(-3,3,21,z);
        }
        for(int x:new int[]{-12,-6,0,6,12})across(x,12,-6,14);
        for(int x:new int[]{-2,2})across(x,20,-6,8);
        for(int side:SIDES){
            int x=side*6;
            post(x,13,2,12,CHAIN);
            post(x,-7,3,12,CHAIN);
            // Filled rope lockers on the city side.
            box(x-2,1,-8,x+2,3,-6,m.boards);
            across(x,12,-8,-6);
        }
        // Rising prow and stern, continuous keel and eight visible ribs.
        for(int x=-14;x<=14;x++){
            int a=abs(x),rise=a<8?0:(a-7)*(a-7)/8;
            int y=rise+1,reach=a>11?1:2;
            box(x,y,11,x,y+1,13,m.post);
            for(int j=-reach;j<=reach;j++){
                int z=12+j;
                if(abs(j)==reach){
                    post(x,z,y+1,y+4,abs(x)%4<2?STRIPPED_OAK_LOG:m.post);
                    b(x,y+4,z,m.thread);
                }else if(x%3==0)post(x,z,y+1,y+2,m.boards);
            }
            if(x%3==0&&reach==2){
                post(x,15,y+2,y+4,m.post);
                b(x,y+3,15,x%2==0?m.cloth:m.thread);
            }
            if(a==14)post(x,12,y+2,y+7,m.post);
        }
        for(int x:new int[]{-12,12})lit(x,14,10,11);
        // Under the hull, alternate pale and tarred timber knees.
        for(int s:SIDES)for(int i=0;i<5;i++){
            int x=(14-i)*s;
            post(x,9,-13+i,-9+i,m.post);
            post(x,10,-11+i,-10+i,m.trim);
        }
    }

    /** An enclosed goods lift runs beside the exposed northern ramp. The
     * low timber racks hold the next load, under a steep weather roof. */
    private void cage(){
        for(int z:RAILS){
            along(-16,16,2,z);
            for(int x=-16;x<=16;x+=4)post(x,z,1,4,m.post);
        }
        for(int x:new int[]{-15,-5}){
            for(int z:new int[]{-6,8,13})post(x,z,z==13?-15:1,17,m.post);
            for(int y:new int[]{7,12,17})across(x,y,-6,13);
            for(int y:new int[]{-14,-7,0,7,14}){
                across(x,y,8,13);
                for(int i=0;i<=4;i++)post(x,9+i,y+i,y+i+1,m.boards);
            }
            for(int z:new int[]{9,13})b(x,17,z,WAXED_CUT_COPPER);
        }
        for(int z:new int[]{-6,8,13})for(int y:new int[]{7,12,17})along(-15,-5,y,z);
        for(int x=-16;x<=-4;x++){
            int y=18+(6-abs(x+10));
            box(x,y-1,-7,x,y,14,m.tile);
            if(x>=-15&&x<=-5){
                post(x,13,18,y-1,m.boards);
                if(x%2==0)b(x,19,14,m.trim);
            }
        }
        for(int x:new int[]{-13,-7}){
            post(x,12,2,16,CHAIN);
            across(x,16,8,13);
            box(x,-9,10,x,1,13,IRON_BARS);
        }
        box(-14,1,10,-6,2,14,m.post);
        box(-14,-10,10,-6,-9,14,m.boards);
        for(int y=-8;y<=-6;y++)for(int x=-12;x<=-8;x++)
            if(y<-6||abs(x+10)<=1){
                across(x,y,10,13);
                b(x,y,13,STRIPPED_BIRCH_LOG);
            }
        for(int x:new int[]{-13,-7})post(x,14,-9,1,m.post);
        along(-13,-7,-4,14);
        // Four snow hoods over racks of stacked logs.
        for(int x=0;x<=15;x++){
            int r=floorMod(x,4);
            for(int z:new int[]{-6,8}){
                if(r==0)post(x,z,1,6,m.post);
                else for(int y=1;y<=3;y++)across(x,y,z-1,z+1);
            }
            for(int z=-7;z<=9;z++){
                int y=6+min(z+7,9-z)/2;
                post(x,z,y-1,y,r==0?m.post:m.tile);
            }
        }
        for(int x:new int[]{0,8,12}){
            across(x,6,8,11);
            lit(x,11,2,5);
        }
        for(int x=7;x<=11;x++){
            b(x,0,9,m.post);
            for(int j=0;j<8-abs(x-9);j++)b(x,-1-j,9,f.device(x-9,j));
        }
    }
}
