package cn.crownatlas;

import static cn.crownatlas.Civic.SIDES;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;
import static java.lang.Math.*;

/** Stables for riding, haulage and changes of mount. Every box has a
 * three-file opening. The main track can be ridden up to the rear steps. */
final class RemountYard {
    private RemountYard(){}
    static void paint(PublicCourt q){
        var s=q.s;
        int k=q.high,r=q.rear;
        switch(q.style){
            case RIVER -> {
                // Tow horses drink on the lower bank opposite a long stable.
                q.wing(k,-11,7,false);
                bays(q,k,-11,7);
                q.basin(-k*8,4,3,3);
                hitch(q,-k,-10,-4);
                q.hoist(-3*k,-9,-4*k,8,HAY_BLOCK);
                s.put(-3*k,1,6,CAULDRON);
            }
            case FIR -> {
                // Paired short ranges face a gatehouse for the mountain post.
                q.wing(k,-9,2,true);
                bays(q,k,-9,1);
                q.wing(-k,-9,-3+q.tier*2,true);
                bays(q,-k,-9,-4);
                for(int side:SIDES){
                    q.post(side*3,-8,r+9);q.post(side*3,-12,r+9);
                    s.column(side*3,-8,r+1,r+3,QUARTZ_PILLAR);
                    s.box(side*3,r+8,-12,side*3,r+8,-8,s.aligned(q.wood,false));
                    s.box(side*3,r+9,-12,side*3,r+9,-8,s.aligned(q.wood,false));
                    s.hang(side*3,r+7,-10);
                }
                Civic.helm(s,0,-10,r+10,4,true);
                s.put(0,r+17,-10,LANTERN);
                hitch(q,-k,2,7);
                straw(q,7*k,6);
            }
            case IRON -> {
                // Pack saddles face a stepped loading dock under a winding drum.
                q.wing(-k,-11,7,true);
                bays(q,-k,-10,6);
                q.hoist(12*k,-9,-6*k,11+2*q.tier,COAL_BLOCK);
                for(int i=0;i<3;i++){
                    s.box((6+i)*k,1,1,(12-i)*k,1+i,4,POLISHED_ANDESITE);
                    for(int x=6+i;x<=12-i;x++)s.stair(x*k,1+i,1+i,POLISHED_ANDESITE_STAIRS,NORTH);
                }
                for(int i=0;i<4;i++)s.column(k*(8+i),2,4,4+s.roll(i,3,1,2),COAL_BLOCK);
                hitch(q,k,-6,0);
                q.rack(k*8,7,3,BROWN_WOOL);
            }
            case FROST -> {
                // The sleeping loft is above the rear stalls, out of the wind.
                int w=9+q.tier;
                q.hall(0,w,-12,7,true);
                for(int side:SIDES)bays(q,side,-10,6);
                s.box(1-w,r+5,-11,w-1,r+5,-6,SPRUCE_PLANKS);
                for(int x=1-w;x<w;x++){
                    if(abs(x)>1)s.rail(x,r+6,-6,SPRUCE_FENCE,true);
                    if(abs(x)>3)s.column(x,-10,r+6,r+6+s.roll(x,4,0,3),HAY_BLOCK);
                }
                s.column(0,-7,r+1,r+5,q.wood);
                s.ladder(0,-6,r+1,r+6,SOUTH);
            }
            case BAY -> {
                // Wagon stands under two sail shades, with the stable behind.
                q.canopy(7*k,3,4,4,BLUE_WOOL);
                q.canopy(-7*k,4,4,3,WHITE_WOOL);
                CivicMarket.dray(s,-8,4);
                CivicMarket.dray(s,6,3);
                q.wing(k,-12,-4,false);
                bays(q,k,-12,-5);
                hitch(q,-k,-10,-3);
                q.rack(-7*k,-12,4,BLUE_WOOL);
                straw(q,4*k,-9);
            }
            case SAND -> {
                // A watering trough across the back opens to twin shade courts.
                q.basin(0,-10,8,3);
                for(int side:SIDES){
                    q.canopy(8*side,0,5,5,side==k?ORANGE_WOOL:YELLOW_WOOL);
                    hitch(q,side,-4,4);
                    for(int i=0;i<3;i++){
                        s.column(side*(9+i),-10,r+1,r+2+i,CUT_SANDSTONE);
                        s.put(side*(9+i),r+3+i,-10,i==2?LANTERN:FLOWER_POT);
                    }
                }
                straw(q,k*9,7);
                s.put(-6*k,1,6,COMPOSTER);
            }
            case MAPLE -> {
                // Long exercise ring, shaded at one end by a small tack shed.
                q.wing(k,-12,-2,false);
                bays(q,k,-11,-3);
                for(int j=-9;j<=9;j++){
                    if(abs(j)>2)rail(q,j,8,true);
                    if(j*k<=4)rail(q,j,-8,true);
                }
                for(int z=-7;z<=7;z++){
                    rail(q,-10*k,z,false);
                    if(z>0)rail(q,10*k,z,false);
                }
                s.box(k*4,1,3,k*6,1,3,s.aligned(STRIPPED_OAK_LOG,true));
                q.post(-7*k,3,5);s.put(-7*k,6,3,LANTERN);
                for(int i=-2;i<=2;i++)s.put(-6*k+i,r+1,-11,WATER_CAULDRON);
            }
            case GRAIN -> {
                // A hay carrier can pass directly under the open threshing barn.
                int a=8;
                q.hall(-a*k,4,-12,5,false);
                for(int i=0;i<4;i++)for(int z=-10;z<-7;z++)
                    s.column((-a-2+i)*k,z,r+1,r+1+s.roll(i,z,1,3),HAY_BLOCK);
                q.hoist(-(a+3)*k,5,4*k,6,HAY_BLOCK);
                q.wing(k,-10,2,true);bays(q,k,-10,1);
                CivicMarket.dray(s,k*7,6);
                q.rack(0,-10,3,YELLOW_WOOL);
            }
            case RED -> throw new IllegalArgumentException("Tournament ground already assigned");
        }
    }
    private static void rail(PublicCourt q,int x,int z,boolean along){
        var s=q.s;
        int y=q.level(z);
        if((along?x:z)%4==0){
            s.column(x,z,y+1,y+2,q.wood);
            if(abs(x)==8&&z==8)s.put(x,y+3,z,LANTERN);
        }else s.rail(x,y+1,z,MANGROVE_FENCE,along);
    }
    private static void hitch(PublicCourt q,int k,int a,int b){
        var s=q.s;
        for(int z=a;z<=b;z++){
            int y=q.level(z);
            if(z==a||z==b||z==(a+b)/2)q.post(7*k,z,y+2);
            else s.rail(7*k,y+1,z,OAK_FENCE,false);
            if(z==a+1)s.put(9*k,y+1,z,WATER_CAULDRON);
            if(z==b-1)s.put(9*k,y+1,z,HAY_BLOCK);
        }
    }
    private static void bays(PublicCourt q,int k,int a,int b){
        var s=q.s;
        for(int z=a;z<=b;z++){
            int y=q.level(z);
            if((z-a)%5==0||z==b){
                s.box(6*k,y+1,z,11*k,y+1,z,s.aligned(q.wood,true));
                for(int u=6;u<=11;u++)s.rail(u*k,y+2,z,SPRUCE_FENCE,true);
                s.put(6*k,y+2,z,q.wood);
            }else{
                s.rail(11*k,y+1,z,SPRUCE_FENCE,false);
                int dx=q.style==Tradition.FROST?8:10;
                s.put(dx*k,y+1,z,(z-a)%5==2?WATER_CAULDRON:HAY_BLOCK);
            }
        }
    }
    private static void straw(PublicCourt q,int x,int z){
        var s=q.s;
        for(int i=-1;i<=1;i++){
            s.column(x+i,z,q.level(z)+1,q.level(z)+1+(i==0?1:0),HAY_BLOCK);
            s.put(x+i,q.level(z+1)+1,z+1,s.aligned(HAY_BLOCK,true));
        }
    }
}
