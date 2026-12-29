package cn.crownatlas;

import static cn.crownatlas.Port.BOTH;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Work on the outer faces: a salt lift, the two cargo cranes, and the
 * customs lookouts. All feet and counterweights lie outside the walk. */
final class MoleYard {
    private MoleYard(){}

    static void saltWorks(Port b){
        if(!b.near(-68,181,7,24))return;
        int x=-69,z=170;
        // Slotted drying loft with a heavy apron and a recessed doorway.
        for(int j=-7;j<=7;j++)for(int i=-4;i<=4;i++){
            int u=x+i,v=z+j,a=abs(i),w=abs(j);
            if(!b.owns(u,v))continue;
            boolean door=i==3&&w<=1;
            if(a<=3&&w<=6){
                b.set(u,66,v,CUT_SANDSTONE);
                if(a==3||w==6){
                    boolean tie=a==3&&j%3==0;
                    b.post(u,v,67,77,tie?STRIPPED_ACACIA_LOG:CALCITE);
                    if(door)b.post(u,v,67,70,AIR);
                    b.set(u,71,v,STRIPPED_ACACIA_LOG);
                    if(!tie&&w<5)b.post(u,v,74,76,ACACIA_FENCE);
                    if(w==6&&a==0)b.post(u,v,74,78,BLUE_STAINED_GLASS);
                    if(w==6)b.post(u,v,78,80-a,CALCITE);
                }else{
                    b.set(u,71,v,ACACIA_PLANKS);
                    if(i==0&&j%4==0)b.lamp(u,70,v);
                    if(i==-1&&abs(j)<=4)b.post(u,v,67,67+b.roll(u,7,v,3),WHITE_CONCRETE);
                }
            }
            int y=81-a;
            if(a>0)b.stair(u,y,v,WEATHERED_CUT_COPPER_STAIRS,i<0?b.right:b.left);
            else b.set(u,y,v,WAXED_CUT_COPPER);
        }
        for(int sign:BOTH){
            b.post(x+3,z+sign*2,67,71,CUT_SANDSTONE);
            b.set(x+4,71,z+sign*2,b.axis(STRIPPED_ACACIA_LOG,true));
            b.lamp(x+4,70,z+sign*2);
        }
        // The brine occupies a solid tray with a continuous stone rim.
        // Supply every neighbouring column before any scheduled fluid tick.
        for(int start:new int[]{181,193}){
            int stop=start==181?189:201;
            for(int u=-71;u<=-66;u++)for(int v=start;v<=stop;v++){
                boolean rim=u==-71||u==-66||v==start||v==stop;
                b.set(u,65,v,QUARTZ_BLOCK);
                b.set(u,66,v,rim?SMOOTH_QUARTZ:WATER);
                if(rim)b.set(u,67,v,SMOOTH_QUARTZ_SLAB);
            }
        }
        b.box(-70,67,190,-67,67,192,CALCITE);
        b.box(-69,68,191,-68,68,192,WHITE_CONCRETE);
    }

    static void windlass(Port b,int side){
        boolean high=side<0;
        int z=high?169:173,base=b.plan.stem(side,z);
        int x=base+4*side,y=high?82:78;
        if(!b.near(x,z,14,6))return;
        int weight=x+4*side,hook=x-(high?12:10)*side;
        // Twin cheeks, an axle with a wooden drum and a short stone tail.
        for(int t:BOTH){
            int v=z+2*t;
            for(int a:BOTH){
                int u=x+a;
                if(b.owns(u,v))b.post(u,v,b.ground(u,v),y-1,DARK_OAK_LOG);
                for(int k=1;k<=4;k++)
                    b.set(u-side*k,y-6+k,v,STRIPPED_SPRUCE_LOG);
            }
            b.beam(hook,y-1,v,weight,SPRUCE_LOG);
            b.beam(x-5*side,y-2,v,x+3*side,STRIPPED_DARK_OAK_LOG);
            b.girder(x,y,z-2,z+2,DARK_OAK_LOG);
            b.girder(hook,y-1,z-2,z+2,SPRUCE_LOG);
            b.box(weight-1,y-4,v,weight+1,y-2,v,TUFF);
            b.set(x,y+1,v,LANTERN);
        }
        b.girder(x,70,z-3,z+3,STRIPPED_OAK_LOG);
        b.box(x-1,69,z-1,x+1,71,z+1,STRIPPED_BIRCH_LOG);
        b.girder(x,70,z-3,z+3,STRIPPED_DARK_OAK_LOG);
        b.post(hook,z,72,y-2,CHAIN);
        b.set(hook,71,z,IRON_BARS);
        b.set(hook-side,71,z,IRON_BARS);
        b.set(hook-side,72,z,IRON_BARS);
    }

    static void redan(Port b,int side){
        if(side<0){
            if(!b.near(-72,194,5,12))return;
            // A square, open-sided watch above the landward battery.
            for(int u=-75;u<=-69;u++)for(int v=189;v<=197;v++){
                if(!b.owns(u,v))continue;
                int a=abs(u+72),j=abs(v-193);
                wall(b,u,v,70);
                if(a==3||j==4){
                    if(j<4||v==197||a==3)b.set(u,71,v,BRICKS);
                    if(a==3&&j%4==0)b.post(u,v,71,75,CUT_SANDSTONE);
                }
                b.set(u,76,v,a==3||j==4?WAXED_WEATHERED_CUT_COPPER:ACACIA_PLANKS);
                if(a<3&&j<4)b.set(u,77,v,WAXED_WEATHERED_CUT_COPPER);
            }
            b.lamp(-72,75,193);
            // Connect the stair foot back to the walk, blending into the
            // outside shoulder before the first rise.
            for(int v=183;v<=185;v++)for(int u=-74;u<=-69;u++){
                wall(b,u,v,66);
                b.post(u,v,67,71,AIR);
            }
            for(int v=186;v<=189;v++)for(int u=-74;u<=-70;u++){
                wall(b,u,v,66+v-186);
                b.post(u,v,68+v-186,71,AIR);
                b.stair(u,67+v-186,v,BRICK_STAIRS,b.out);
            }
        }else{
            if(!b.near(45,241,10,6))return;
            for(int u=37;u<=53;u++)for(int v=238;v<=246;v++){
                int r=(int)ceil(hypot(u-45,v-238));
                if(r>8)continue;
                wall(b,u,v,70);
                if(r==8){
                    b.set(u,71,v,CUT_SANDSTONE);
                    if(floorMod(u+v/3,3)!=0)b.set(u,72,v,BRICKS);
                }
            }
            for(int v=238;v<=241;v++)for(int u=43;u<=47;u++){
                b.post(u,v,67,71,AIR);
                wall(b,u,v,66+v-238);
                b.stair(u,67+v-238,v,BRICK_STAIRS,b.out);
            }
            for(int a:BOTH){
                b.post(45+a*6,241,71,73,CHISELED_SANDSTONE);
                b.set(45+a*6,74,241,LANTERN);
            }
        }
    }
    private static void wall(Port b,int u,int v,int y){
        if(!b.owns(u,v))return;
        b.pierStone(u,v,y);
        b.post(u,v,64,y-1,BRICKS);
        b.set(u,y,v,CUT_SANDSTONE);
        if(y>66)b.set(u,66,v,POLISHED_GRANITE);
    }
}
