package cn.crownatlas;

import net.minecraft.core.Direction;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The customs house has a loggia on two sides of an open exchange. The
 * tall square pilot tower marks the gate, not the axis of the council. */
final class WaterSeatsBay extends WaterSeats {
    WaterSeatsBay(Painter p,int x,int y,int z){
        super(p,x,y,z,-40,56,54,127,QUARTZ_PILLAR,CALCITE,GOLD_BLOCK,BLUE_WOOL);
    }
    @Override void build(){
        if(left>right||front>back)return;
        floor(-40,56,54,127,0,SMOOTH_SANDSTONE);
        rim(-39,57,53,126,0,0,POLISHED_DIORITE);
        floor(-27,69,33,87,0,CALCITE);
        for(int u=max(-26,left);u<=min(32,right);u++)for(int v=max(69,front);v<=min(87,back);v++){
            int dx=u-1,dz=v-78,r=dx*dx+dz*dz;
            if(r>75&&r<96||r<75&&(dx==0||dz==0||abs(dx)==abs(dz)))
                put(u,v,0,(dx==0||dz==0)?accent:BLUE_TERRACOTTA);
            else if((u+v)%8==0||(u-v)%8==0)put(u,v,0,POLISHED_DIORITE);
        }
        for(int s:BOTH){
            floor(30+s*4,56,30+s*4,78,0,BLUE_TERRACOTTA);
            floor(-12+s*4,79,-12+s*4,107,0,BLUE_TERRACOTTA);
        }
        loggia();council();house();watch();promenade();
    }
    private void loggia(){
        if(!hit(-39,57,35,87))return;
        // The short side opens directly towards the hall and quayside.
        floor(-37,58,20,68,0,POLISHED_DIORITE);
        floor(-37,58,-27,87,0,POLISHED_DIORITE);
        for(int v:new int[]{59,67})arcade(-36,v,true,7,8,12,BRICKS,SMOOTH_SANDSTONE);
        for(int u:new int[]{-36,-28})arcade(u,67,false,2,10,12,BRICKS,SMOOTH_SANDSTONE);
        box(-36,59,1,20,59,9,BRICKS);box(-36,59,1,-36,87,9,BRICKS);
        for(int i=-32;i<=16;i+=8){
            box(i-1,59,3,i+1,59,7,LIGHT_BLUE_STAINED_GLASS);
            lamp(i,65,7,13);
            if(i%16==0)desk(i-2,62,5,true);
            else{
                floor(i-2,62,i+2,62,1,SPRUCE_PLANKS);
                put(i-2,62,2,BARREL);put(i+1,62,2,CARTOGRAPHY_TABLE);
                put(i-2,61,1,HAY_BLOCK);
            }
        }
        for(int v=70;v<=86;v+=4){
            post(-36,v,3,7,LIGHT_BLUE_STAINED_GLASS);
            put(-35,v,1,BARREL);put(-35,v+1,1,BARREL);
            lamp(-32,v,7,13);
        }
        floor(-38,57,21,69,13,light);floor(-38,57,-26,87,13,light);
        for(int k=0;k<=6;k++){
            floor(-38+k,57+k,21-k,69-k,14+k,k==6?SMOOTH_RED_SANDSTONE:BRICKS);
            floor(-38+k,58+k,-26-k,87,14+k,k==6?SMOOTH_RED_SANDSTONE:BRICKS);
        }
        // Independently stepped gate jambs frame the tower at street level.
        arcade(24,59,true,1,12,16,POLISHED_DIORITE,SMOOTH_SANDSTONE);
        for(int s:BOTH){
            box(30+6*s,58,1,30+7*s,60,18,light);
            post(30+6*s,57,1,17,frame);
            post(30+6*s,58,19,22,BRICKS);put(30+6*s,58,23,accent);
            lamp(30+4*s,59,7,15);
        }
        box(23,58,17,37,60,18,BRICKS);
        floor(23,57,37,61,19,light);
        pennant(30,59,20,-1);
    }
    private void council(){
        if(!hit(-33,85,9,117))return;
        floor(-29,88,5,114,0,POLISHED_DIORITE);
        rim(-29,88,5,114,1,26,light);
        for(int u:new int[]{-29,5})for(int i=0;i<=26;i++){
            int v=88+i,d=min(i%6,6-i%6);
            if(d==0||i==26)post(u,v,1,27,frame);
            else{
                post(u,v,4,10+d,LIGHT_BLUE_STAINED_GLASS);
                post(u,v,17,20+d,BLUE_STAINED_GLASS);
            }
        }
        for(int v:new int[]{88,114})for(int i=-16;i<=16;i++){
            int u=-12+i;
            if(i%4==0)post(u,v,1,26,frame);
            else{
                post(u,v,4,11-abs(i%2),LIGHT_BLUE_STAINED_GLASS);
                post(u,v,17,22-abs(i%2),CYAN_STAINED_GLASS);
            }
        }
        box(-15,88,1,-9,88,11,AIR);
        for(int s:BOTH){
            box(-12+10*s,114,1,-12+13*s,114,7,AIR);
            for(int v=91;v<=112;v+=7){
                int u=-12+9*s;
                box(u-1,v-1,1,u+1,v+1,2,BRICKS);
                post(u,v,3,24,frame);
                box(u-1,v-1,23,u+1,v+1,25,SMOOTH_SANDSTONE);
                lamp(u-2*s,v,9,27);
            }
            for(int v:new int[]{95,102})desk(-12+s*6-2,v,5,true);
            floor(-12+s*3,89,-12+s*3,109,0,accent);
            post(-12+s*4,113,1,20,cloth);
            post(-12+s*4,113,8,10,light);
        }
        floor(-14,88,-10,109,0,cloth);
        chair(-12,108);
        // A two-storey arcade with an open south gallery and a gilt balance.
        arcade(-30,86,true,4,9,14,BRICKS,SMOOTH_SANDSTONE);
        for(int i=-30;i<=6;i+=9){
            // Lift the central pier clear of the main doorway.
            if(i==-12)post(i,86,1,13,AIR);
            post(i,86,16,25,frame);
        }
        box(-16,86,11,-8,86,13,light);
        box(-15,86,1,-9,86,10,AIR);
        rim(-30,86,6,115,14,15,BRICKS);
        floor(-30,86,6,88,15,light);
        for(int u=-29;u<=5;u++)if((u+30)%3==0)post(u,86,16,17,SMOOTH_SANDSTONE);
        floor(-30,86,6,86,18,light);
        post(-12,85,18,26,accent);
        floor(-19,85,-5,85,23,accent);
        for(int s:BOTH){
            int u=-12+s*6;
            post(u,85,20,22,CHAIN);
            floor(u-2,85,u+2,85,19,accent);
        }
        floor(-30,86,6,115,26,light);
        // A pitched tile roof with a roundel and narrow ridge lantern.
        for(int d=0;d<=16;d++){
            int h=27+d;
            floor(-32,85+d,8,85+d,h-1,RED_TERRACOTTA);
            floor(-32,117-d,8,117-d,h-1,RED_TERRACOTTA);
            floor(-32,85+d,8,85+d,h,d%5==0?RED_TERRACOTTA:BRICKS);
            floor(-32,117-d,8,117-d,h,d%5==0?RED_TERRACOTTA:BRICKS);
            for(int u:new int[]{-29,5})floor(u,85+d,u,117-d,h,light);
        }
        for(int u:new int[]{-29,5})for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++)
            if(i*i+j*j<=16)put(u,101+i,33+j,i*i+j*j<=9?BLUE_STAINED_GLASS:accent);
        floor(-32,101,8,101,44,SMOOTH_RED_SANDSTONE);
        for(int u:new int[]{-24,0}){
            box(u-2,99,41,u+2,103,47,light);
            rim(u-2,99,u+2,103,44,46,CYAN_STAINED_GLASS);
            for(int k=3;k>=0;k--)floor(u-k,101-k,u+k,101+k,51-k,BRICKS);
            put(u,101,52,accent);
        }
    }
    private void house(){
        if(!hit(14,89,46,114))return;
        floor(18,92,42,111,0,BIRCH_PLANKS);
        rim(18,92,42,111,1,12,BRICKS);
        for(int i=20;i<42;i+=4)for(int v:new int[]{92,111})box(i-1,v,3,i+1,v,9,LIGHT_BLUE_STAINED_GLASS);
        for(int v=94;v<111;v+=4)for(int u:new int[]{18,42})box(u,v-1,3,u,v+1,8,LIGHT_BLUE_STAINED_GLASS);
        for(int v:new int[]{92,111})box(28,v,1,32,v,7,AIR);
        for(int u:new int[]{16,44})arcade(u,91,false,3,7,12,BRICKS,SMOOTH_SANDSTONE);
        arcade(16,91,true,3,9,12,BRICKS,SMOOTH_SANDSTONE);
        floor(15,90,45,113,13,light);
        for(int k=0;k<=11;k++)rim(15+k,90+k,45-k,113-k,13+k,14+k,k%4==0?RED_TERRACOTTA:BRICKS);
        floor(26,101,34,102,25,SMOOTH_RED_SANDSTONE);
        bunk(22,106,BLUE_BED);desk(33,104,7,true);
        box(41,97,1,41,108,3,BOOKSHELF);
        for(int v=95;v<=109;v+=7)for(int u:new int[]{23,36})lamp(u,v,6,13);
        floor(28,93,32,110,0,LIGHT_BLUE_WOOL);
        for(int u:new int[]{21,23,25}){
            put(u,96,1,CARTOGRAPHY_TABLE);put(u,97,1,BARREL);
        }
    }
    private void watch(){
        if(!hit(32,58,54,83))return;
        int u=43,v=71;
        floor(36,64,50,78,0,STONE_BRICKS);
        rim(36,64,50,78,1,60,BRICKS);
        for(int s:BOTH)for(int t:BOTH){
            int a=u+7*s,b=v+7*t;
            box(a,b,1,a+s,b+t,62,light);
            post(a+s,b+t,1,10,POLISHED_DIORITE);
        }
        for(int i:new int[]{12,28,44,60}){
            rim(35,63,51,79,i,i+1,light);
            floor(36,64,50,78,i,SPRUCE_PLANKS);
            for(int s:BOTH){
                box(u-1,v+s*7,i-8,u+1,v+s*7,i-3,LIGHT_BLUE_STAINED_GLASS);
                box(u+s*7,v-1,i-8,u+s*7,v+1,i-3,LIGHT_BLUE_STAINED_GLASS);
            }
        }
        box(36,69,1,36,73,8,AIR);
        floor(33,61,53,81,62,light);
        rim(33,61,53,81,63,63,BRICKS);
        for(int s:BOTH){
            arcade(35,v+s*8,true,2,8,62,74,BRICKS,SMOOTH_SANDSTONE);
            arcade(u+s*8,63,false,2,8,62,74,BRICKS,SMOOTH_SANDSTONE);
        }
        floor(34,62,52,80,75,light);
        for(int i=0;i<=10;i++){
            rim(33+i,61+i,53-i,81-i,75+i,76+i,i%3==0?RED_TERRACOTTA:BRICKS);
        }
        box(42,70,66,44,72,69,SEA_LANTERN);
        post(43,71,63,65,frame);post(43,71,70,74,CHAIN);
        ladder(40,74,62);
        pennant(43,71,87,-1);
    }
    private void promenade(){
        if(!hit(-39,116,53,127))return;
        floor(-39,118,53,126,0,POLISHED_DIORITE);
        floor(-39,126,53,126,1,SMOOTH_SANDSTONE);
        for(int u=-39;u<=53;u+=6){
            post(u,126,1,2,BRICKS);put(u,126,3,LANTERN);
            if(u<49)for(int i=0;i<3;i++)stairs(u+i,119,1,SPRUCE_STAIRS,Direction.SOUTH);
        }
        for(int u:new int[]{-31,9,49}){
            post(u,124,1,2,frame);put(u,124,3,LIGHTNING_ROD);
            put(u+1,124,1,CARTOGRAPHY_TABLE);
        }
    }
}
