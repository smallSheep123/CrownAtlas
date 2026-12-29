package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A lock court built on piles. The covered towpath passes through the
 * assembly floor, with a separate north branch to the keeper's quarters. */
final class WaterSeatsRiver extends WaterSeats {
    WaterSeatsRiver(Painter p,int x,int y,int z){
        super(p,x,y,z,-52,53,45,120,DARK_OAK_LOG,STRIPPED_BIRCH_WOOD,WAXED_EXPOSED_CUT_COPPER,CYAN_WOOL);
    }
    @Override void build(){
        if(left>right||front>back)return;
        floor(-52,53,45,120,0,STONE_BRICKS);
        rim(-51,54,44,119,0,0,POLISHED_ANDESITE);
        floor(-48,57,41,116,-3,PRISMARINE_BRICKS);
        box(-48,57,-2,41,116,-1,WATER);
        floor(-48,57,41,116,0,AIR);
        rim(-48,57,41,116,-2,0,MOSSY_STONE_BRICKS);
        floor(-32,53,-24,112,0,SPRUCE_PLANKS);
        floor(-47,76,41,84,0,SPRUCE_PLANKS);
        floor(26,81,36,106,0,SPRUCE_PLANKS);
        for(int s:BOTH){
            for(int v=56;v<=92;v++){
                if(abs(v-80)<5)continue;
                rail(-28+s*4,v,v%6==2);
            }
            for(int u=-47;u<=40;u++){
                if(abs(u+28)<=4||u>=-12&&u<=16||u>=23)continue;
                rail(u,80+s*4,u%6==0);
            }
            for(int v=90;v<=97;v++)rail(31+s*5,v,v==94);
        }
        // Four-sided rest pavilion over the branching bridge.
        for(int s:BOTH)for(int t:BOTH){
            post(-28+4*s,80+4*t,-2,10,frame);
            lamp(-28+3*s,80+3*t,5,10);
        }
        floor(-32,76,-24,84,10,frame);
        hip(-28,80,7,7,11);
        pennant(-28,80,19,1);
        timberHouse(-12,73,16,111,16);
        box(-12,77,1,-12,83,8,AIR);box(16,77,1,16,83,8,AIR);
        floor(-12,77,16,83,0,STRIPPED_SPRUCE_WOOD);
        // The high lantern roof sits over the council benches; side aisles
        // have shallow copper roofs, so the windows light the entire floor.
        for(int s:BOTH){
            for(int k=0;k<=7;k++){
                int u=2+s*(17-k);
                floor(u,71,u,113,15+k/2,frame);
                floor(u,71,u,113,16+k/2,k%2==0?DARK_PRISMARINE:WAXED_OXIDIZED_CUT_COPPER);
            }
            for(int v=73;v<=111;v++){
                int u=2+s*10;
                post(u,v,19,31,(v-73)%6==0||v==111?frame:CYAN_STAINED_GLASS);
                put(u,v,21,frame);put(u,v,30,frame);
            }
            for(int v:new int[]{73,86,94,102,111}){
                int u=2+s*10;
                post(u,v,-2,31,frame);post(u,v,1,2,STONE_BRICKS);
                post(u,v,11,12,accent);
                for(int i=1;i<=4;i++)post(u-i*s,v,23+i,24+i,frame);
                lamp(u-2*s,v,9,25);
            }
            for(int v:new int[]{88,94,100})desk(2+6*s-2,v,5,true);
            floor(2+s*3,84,2+s*3,106,0,accent);
            post(2+s*4,109,2,24,cloth);
            post(2+s*4,109,1,2,accent);
            post(2+s*4,109,23,25,accent);
        }
        for(int v:new int[]{73,111}){
            for(int i=-10;i<=10;i++){
                int top=43-abs(i);
                post(2+i,v,17,top,i%4==0?frame:light);
                if(abs(i)<6)post(2+i,v,22,34-abs(i),i%3==0?frame:CYAN_STAINED_GLASS);
            }
            for(int h:new int[]{19,28,33})floor(-8,v,12,v,h,frame);
            for(int i=-4;i<=4;i++)post(2+i,v==73?72:112,36-abs(i),37-abs(i),accent);
        }
        for(int v:new int[]{73,86,94,102,111})floor(-8,v,12,v,28,frame);
        for(int i=-13;i<=13;i++){
            int h=44-abs(i);
            floor(2+i,70,2+i,114,h-1,frame);
            floor(2+i,70,2+i,114,h,i==0?accent:i%4==0?DARK_PRISMARINE:WAXED_OXIDIZED_CUT_COPPER);
            for(int v:new int[]{70,114})put(2+i,v,h+1,frame);
        }
        pennant(2,73,45,1);
        floor(0,84,4,106,0,cloth);
        floor(-2,109,6,109,25,frame);
        chair(2,106);

        timberHouse(-45,93,-21,113,11);
        box(-30,93,1,-26,93,6,AIR);
        hip(-33,103,14,12,12);
        bunk(-40,108,CYAN_BED);desk(-34,108,7,false);
        box(-44,97,1,-44,104,4,BOOKSHELF);
        floor(-40,97,-35,103,0,cloth);
        put(-37,99,1,CARTOGRAPHY_TABLE);put(-37,100,1,BARREL);
        timberHouse(23,70,41,89,12);
        box(23,78,1,23,82,6,AIR);box(29,89,1,33,89,6,AIR);
        hip(32,80,11,11,13);
        desk(27,74,10,true);desk(27,85,9,true);
        box(40,72,1,40,87,3,BOOKSHELF);
        for(int v=73;v<=87;v+=4)put(39,v,1,CARTOGRAPHY_TABLE);
        wheel();signalTower();
    }
    private void rail(int u,int v,boolean lit){
        if(lit){
            post(u,v,-2,2,frame);put(u,v,3,LANTERN);
        }else put(u,v,1,SPRUCE_PLANKS);
    }
    private void timberHouse(int l,int f,int r,int b,int h){
        if(!hit(l,f,r,b))return;
        floor(l,f,r,b,0,OAK_PLANKS);
        rim(l,f,r,b,1,h,light);
        rim(l,f,r,b,1,2,SPRUCE_PLANKS);
        rim(l,f,r,b,h-1,h,frame);
        for(int u=l;u<=r;u++)for(int v:new int[]{f,b})window(u,v,u-l,r-u,h);
        for(int v=f;v<=b;v++)for(int u:new int[]{l,r})window(u,v,v-f,b-v,h);
        rim(l,f,r,b,h-4,h-4,frame);
        for(int u=l+3;u<r;u+=6)for(int v=f+3;v<b;v+=6){
            put(u,v,0,OCHRE_FROGLIGHT);
            put(u,v,-1,frame);
        }
    }
    private void window(int u,int v,int d,int end,int h){
        if(!local(u,v))return;
        if(d%6==0||end==0){
            post(u,v,-2,h,frame);put(u,v,h-2,accent);
        }else if(d%6>=2&&d%6<=4&&end>1){
            post(u,v,4,h-5,d%6==3?YELLOW_STAINED_GLASS:WHITE_STAINED_GLASS);
        }
    }
    private void hip(int u,int v,int a,int b,int h){
        if(!hit(u-a,v-b,u+a,v+b))return;
        floor(u-a,v-b,u+a,v+b,h-1,frame);
        for(int i=0;i<=min(a,b);i++){
            int e=h+i;
            rim(u-a+i,v-b+i,u+a-i,v+b-i,e-1,e,
                i==min(a,b)?accent:i%5==0?DARK_PRISMARINE:WAXED_OXIDIZED_CUT_COPPER);
        }
    }
    private void wheel(){
        if(!hit(-20,56,23,69))return;
        // Twin undershot wheels set between dressed-stone sluice piers.
        for(int i:new int[]{-16,2,20}){
            box(i-1,59,-2,i+1,67,9,STONE_BRICKS);
            floor(i-1,59,i+1,67,10,POLISHED_ANDESITE);
            post(i,63,11,14,frame);put(i,63,15,LANTERN);
        }
        box(-7,57,7,-7,69,8,frame);box(11,57,7,11,69,8,frame);
        for(int center:new int[]{-7,11}){
            for(int i=-8;i<=8;i++)for(int j=-8;j<=8;j++){
                int d=i*i+j*j;
                if(d>73)continue;
                boolean spoke=i==0||j==0||abs(i)==abs(j)||abs(i)==abs(j)+1;
                if(d>=48||spoke){
                    for(int v:new int[]{61,65})put(center+i,v,7+j,d>=48?frame:SPRUCE_PLANKS);
                    if(spoke&&d>=48)box(center+i,60,7+j,center+i,66,7+j,accent);
                }
                if(d<=3)box(center+i,59,7+j,center+i,67,7+j,accent);
            }
            for(int v:new int[]{58,68}){
                floor(center-8,v,center+8,v,6,frame);
                post(center,v,-2,6,STRIPPED_SPRUCE_LOG);
            }
        }
    }
    private void signalTower(){
        if(!hit(19,92,43,116))return;
        floor(24,97,38,111,0,SPRUCE_PLANKS);
        for(int s:BOTH)for(int t:BOTH){
            int u=31+6*s,v=104+6*t;
            box(u-1,v-1,-2,u+1,v+1,13,STONE_BRICKS);
            post(u,v,14,62,frame);
        }
        for(int h=14;h<=50;h+=12){
            rim(25,98,37,110,h,h+1,frame);
            for(int i=1;i<12;i++)for(int s:BOTH){
                post(31+6*s,98+i,h+i,h+i+1,STRIPPED_SPRUCE_LOG);
                post(31+6*s,110-i,h+i,h+i+1,STRIPPED_SPRUCE_LOG);
                post(25+i,104+6*s,h+i,h+i+1,STRIPPED_SPRUCE_LOG);
                post(37-i,104+6*s,h+i,h+i+1,STRIPPED_SPRUCE_LOG);
            }
            floor(29,102,33,106,h,SPRUCE_PLANKS);
        }
        for(int i=0;i<=2;i++)rim(25-i,98-i,37+i,110+i,59+i,60+i,accent);
        floor(22,95,40,113,63,frame);
        rim(22,95,40,113,64,64,SPRUCE_PLANKS);
        rim(25,98,37,110,64,73,CYAN_STAINED_GLASS);
        box(29,98,64,33,98,69,AIR);
        for(int u=25;u<=37;u+=4)for(int v=98;v<=110;v+=4){
            if(u!=25&&u!=37&&v!=98&&v!=110)continue;
            post(u,v,64,74,frame);put(u,v,72,SEA_LANTERN);
        }
        floor(25,98,37,110,74,frame);
        hip(31,104,10,10,75);
        pennant(31,104,86,-1);
        ladder(31,104,63);
    }
}
