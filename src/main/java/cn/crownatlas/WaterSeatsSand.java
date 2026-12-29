package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The cistern garden, a low screened residence and a separate octagonal
 * audience rotunda. Bronze ribs trace meridians over the hollow domes. */
final class WaterSeatsSand extends WaterSeats {
    private static final Block RED=CHISELED_RED_SANDSTONE,JADE=WAXED_OXIDIZED_CUT_COPPER;
    WaterSeatsSand(Painter p,int x,int y,int z){
        super(p,x,y,z,-50,47,49,122,SMOOTH_SANDSTONE,CUT_SANDSTONE,GOLD_BLOCK,ORANGE_WOOL);
    }
    @Override void build(){
        if(left>right||front>back)return;
        floor(-50,47,49,122,0,SANDSTONE);
        rim(-49,48,48,121,0,0,RED);
        floor(-22,55,22,87,0,SMOOTH_SANDSTONE);
        for(int s:BOTH){
            for(int v:new int[]{61,80}){
                int end=v==61?75:85;
                box(s*3,v,-1,s*16,end,-1,PRISMARINE_BRICKS);
                floor(s*3,v,s*16,end,0,WATER);
                floor(s*2,v-1,s*17,v-1,0,JADE);floor(s*2,end+1,s*17,end+1,0,JADE);
                floor(s*2,v,s*2,end,0,JADE);floor(s*17,v,s*17,end,0,JADE);
            }
            int u=s*10;
            box(u-2,66,0,u+2,70,1,RED);
            post(u,68,2,4,frame);
            floor(u-1,67,u+1,69,4,CHISELED_SANDSTONE);
            put(u,68,5,OCHRE_FROGLIGHT);
            for(int i=0;i<2;i++){
                int a=s*(19+i*4);
                arcade(a,58,false,4,8,12,RED,CHISELED_SANDSTONE);
            }
            floor(s*18,57,s*24,91,13,frame);floor(s*18,57,s*24,91,14,RED);
            for(int v=60;v<90;v+=5)lamp(21*s,v,6,13);
            for(int v:new int[]{59,72,84})palm(s*18,v);
        }
        gate();rotunda();villa();westHall();
        spire(-37,60,58);spire(39,108,72);
        for(int u:new int[]{-44,-32,-23,24,32,42})palm(u,117);
    }
    private void gate(){
        if(!hit(-25,47,25,60))return;
        for(int s:BOTH){
            int u=s*9;
            arcade(s>0?9:-25,50,true,2,8,10,RED,CHISELED_SANDSTONE);
            arcade(s>0?9:-25,56,true,2,8,10,RED,CHISELED_SANDSTONE);
            for(int i=9;i<=25;i++){
                int h=12-abs((i-9)%8-4)/2;
                floor(i*s,49,i*s,57,h,i%4<2?cloth:WHITE_WOOL);
            }
            box(u-2,48,1,u+2,57,24,frame);
            for(int h:new int[]{2,9,18,23})box(u-2,48,h,u+2,57,h,RED);
            post(u,47,1,25,CHISELED_SANDSTONE);
            post(u,47,7,17,JADE);
            dome(u,52,4,25,6,JADE);
        }
        for(int i=-8;i<=8;i++){
            int bottom=19-(int)round(i*i/6.0);
            box(i,49,bottom,i,56,24,frame);
            put(i,48,bottom,JADE);put(i,48,bottom+1,RED);
            put(i,57,bottom,JADE);
        }
        floor(-12,48,12,57,24,RED);
        for(int i=-6;i<=6;i++){
            int h=25+(6-abs(i))/2;
            box(i,49,25,i,56,h,light);
            put(i,49,h,accent);
        }
        lamp(0,52,10,19);
    }
    private void rotunda(){
        if(!hit(-19,85,19,122))return;
        for(int a=max(-18,left);a<=min(18,right);a++)for(int v=max(86,front);v<=min(122,back);v++){
            int b=v-104,i=abs(a),j=abs(b);
            int d=max(max(i,j),i+j-10);
            if(d>18)continue;
            if(d<=16){
                put(a,v,0,(d==13||d==6)?RED:d==12?JADE:frame);
                if(i<=2&&b<=2)put(a,v,0,cloth);
            }
            if(d==16){
                post(a,v,1,24,frame);
                int offset=min(i,j);
                if(offset%5>=1&&offset%5<=3){
                    post(a,v,4,13,ORANGE_STAINED_GLASS);
                    post(a,v,16,21,CYAN_STAINED_GLASS);
                }
                if(offset%5==0)post(a,v,2,23,CHISELED_SANDSTONE);
                for(int h:new int[]{2,14,22})put(a,v,h,RED);
            }
            if(d>=16)post(a,v,23,24,d==18?RED:light);
            if(d<=17&&hypot(i,j)>14)put(a,v,25,frame);
        }
        box(-5,88,1,5,88,13,AIR);
        for(int s:BOTH){
            box(s*16,101,1,s*16,107,8,AIR);
            box(s*7,86,1,s*9,88,23,RED);
            post(s*8,85,1,24,CHISELED_SANDSTONE);
            post(s*8,85,7,19,JADE);
            for(int b:new int[]{-8,8}){
                int u=10*s,v=104+b;
                box(u-1,v-1,1,u+1,v+1,2,RED);
                post(u,v,3,23,frame);
                box(u-1,v-1,22,u+1,v+1,24,CHISELED_SANDSTONE);
                post(u,v,10,11,accent);
                lamp(u-s,v,7,22);
            }
            for(int v=98;v<=103;v++){
                stairs(s*7,v,1,SANDSTONE_STAIRS,s<0?Direction.WEST:Direction.EAST);
                put(s*8,v,1,cloth);
            }
            for(int v:new int[]{97,104,111}){
                post(s*13,v,1,2,RED);put(s*13,v,3,OCHRE_FROGLIGHT);
            }
        }
        for(int i=-7;i<=7;i++){
            int h=20-abs(i);
            box(i,86,h,i,88,24,light);
            put(i,85,h,JADE);put(i,85,h+1,accent);
            put(i,85,23,RED);
        }
        dome(0,104,16,25,23,JADE);
        // A suspended brass wheel over the hearing floor, hung from the cap.
        post(0,104,15,48,CHAIN);
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            double r=hypot(i,j);
            if(r<5.8&&(r>=4.1||i==0||j==0))put(i,104+j,15,WAXED_CUT_COPPER);
            if(i*i+j*j==25)lamp(i,104+j,13,15);
        }
        for(int i=-4;i<=4;i++){
            post(i,110,1,11-abs(i),i%2==0?RED:JADE);
            put(i,110,12-abs(i),accent);
        }
        chair(0,106);
    }
    private void villa(){
        if(!hit(24,63,46,93))return;
        floor(25,65,44,90,0,BIRCH_PLANKS);
        rim(25,65,44,90,1,11,frame);
        for(int u:new int[]{25,44})for(int v=67;v<=88;v+=3){
            post(u,v,3,8,ORANGE_STAINED_GLASS);
            post(u,v+1,3,8,CHISELED_SANDSTONE);
        }
        for(int v:new int[]{65,90})for(int u=27;u<=42;u+=4)box(u,v,4,u+2,v,8,YELLOW_STAINED_GLASS);
        box(25,76,1,25,80,7,AIR);
        floor(24,64,45,91,12,RED);floor(24,64,45,91,13,frame);
        // Partition screens preserve a view of the garden from the divan.
        for(int v:new int[]{74,82}){
            box(26,v,1,32,v,9,light);
            box(37,v,1,43,v,9,light);
            for(int i=28;i<=42;i+=2)if(i<33||i>36)post(i,v,3,6,ORANGE_STAINED_GLASS);
        }
        bunk(39,86,ORANGE_BED);desk(29,69,8,true);
        floor(26,77,39,79,0,ORANGE_WOOL);
        box(43,75,1,43,81,3,BOOKSHELF);
        for(int v:new int[]{69,78,86})lamp(35,v,6,12);
        dome(34,80,9,14,12,WAXED_EXPOSED_CUT_COPPER);
        dome(39,69,5,14,6,JADE);
    }
    private void westHall(){
        if(!hit(-48,71,-24,111))return;
        for(int u:new int[]{-46,-26})arcade(u,74,false,4,8,14,RED,CHISELED_SANDSTONE);
        for(int v:new int[]{74,106})arcade(-46,v,true,2,10,14,RED,CHISELED_SANDSTONE);
        floor(-47,73,-25,107,15,frame);rim(-47,73,-25,107,16,16,RED);
        for(int v:new int[]{81,99}){
            dome(-36,v,8,16,11,WAXED_CUT_COPPER);
            desk(-40,v,9,false);lamp(-36,v,8,15);
        }
        for(int u:new int[]{-44,-28})for(int v=76;v<106;v+=4){
            post(u,v,1,2,RED);put(u,v,3,LANTERN);
        }
        floor(-42,87,-30,93,0,RED);floor(-41,88,-31,92,0,cloth);
    }
    private void dome(int u,int v,int r,int base,int height,Block skin){
        if(!hit(u-r,v-r,u+r,v+r))return;
        for(int a=max(left,u-r);a<=min(right,u+r);a++)for(int b=max(front,v-r);b<=min(back,v+r);b++){
            int du=abs(a-u),dv=abs(b-v);
            double d=hypot(du,dv);
            if(d>r+.45)continue;
            int high=base+(int)round(height*sqrt(max(0,1-pow(max(0,d-.55)/r,2))));
            int low=base+(int)round(height*sqrt(max(0,1-pow((d+.55)/r,2))));
            Block q=(du==0||dv==0||du==dv)?WAXED_CUT_COPPER:skin;
            post(a,b,low,high,q);
            if(low==base){put(a,b,base,RED);put(a,b,base+1,accent);}
        }
        post(u,v,base+height,base+height+3,accent);
        put(u,v,base+height+4,LIGHTNING_ROD);
    }
    private void spire(int u,int v,int height){
        if(!hit(u-8,v-8,u+8,v+8))return;
        for(int a=-5;a<=5;a++)for(int b=-5;b<=5;b++){
            int d=max(max(abs(a),abs(b)),abs(a)+abs(b)-2);
            if(d==5)post(u+a,v+b,1,14,RED);
            if(d==4){
                post(u+a,v+b,1,height,abs(a*b)==0?CHISELED_SANDSTONE:frame);
                for(int i=18;i<height-3;i+=9){
                    put(u+a,v+b,i,RED);
                    if(a*b==0)post(u+a,v+b,i+2,i+6,CYAN_STAINED_GLASS);
                }
            }
        }
        box(u-1,v-5,1,u+1,v-3,6,AIR);
        for(int i=0;i<=2;i++)rim(u-4-i,v-4-i,u+4+i,v+4+i,height-2+i,height-2+i,RED);
        floor(u-7,v-7,u+7,v+7,height+1,frame);
        rim(u-7,v-7,u+7,v+7,height+2,height+2,RED);
        for(int s:BOTH){
            arcade(u-5,v+5*s,true,2,5,height+1,height+11,RED,CHISELED_SANDSTONE);
            arcade(u+5*s,v-5,false,2,5,height+1,height+11,RED,CHISELED_SANDSTONE);
        }
        floor(u-5,v-5,u+5,v+5,height+12,light);
        dome(u,v,6,height+13,9,JADE);
        ladder(u,v,height+1);
    }
    private void palm(int u,int v){
        post(u,v,1,8,JUNGLE_LOG);
        // Solid canopy blocks need no leaf decay updates.
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)if(i*j==0||abs(i)+abs(j)<=4){
            int r=max(abs(i),abs(j));
            post(u+i,v+j,r<=2?9:8,r<=1?10:9,MOSS_BLOCK);
        }
        put(u,v,9,MOSS_BLOCK);
    }
}
