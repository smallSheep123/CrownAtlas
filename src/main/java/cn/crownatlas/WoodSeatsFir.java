package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import net.minecraft.world.level.block.Block;

/** The oath is witnessed down the length of the nave. A crossing leads to
 * the chapter house to the west, with a walled cloister garden to the east. */
final class WoodSeatsFir extends WoodSeats {
    WoodSeatsFir(Painter p,int x,int y,int z){ super(p,x,y,z,-30,41,48,128); }
    void build(){
        if(u0>u1||v0>v1)return;
        floor(-4,48,14,57,0,SMOOTH_STONE);
        floor(-28,85,38,91,0,POLISHED_ANDESITE);
        floor(-28,87,38,89,0,CALCITE);
        floor(-8,58,18,120,0,SMOOTH_STONE);
        floor(2,48,8,119,0,CALCITE);
        for(int side:SIGNS){
            int a=5+side*8,b=5+side*13;
            floor(5+side*3,48,5+side*3,120,0,POLISHED_DEEPSLATE);
            box(b,58,b,120,1,16,STONE_BRICKS);
            box(a,58,a,120,18,34,CALCITE);
            for(int n=0;n<=6;n++)box(a+side*n,58,a+side*n,120,22-n,23-n,DARK_PRISMARINE);
            for(int v=64;v<=112;v+=8){
                lancet(a,v,21,31);lancet(b,v,4,14);
                if(v==88)continue;
                int w=v-4;
                box(a-1,w-1,a+1,w+1,1,3,POLISHED_ANDESITE);
                post(a,w,4,34,QUARTZ_PILLAR);
                box(a-1,w-1,a+1,w+1,12,13,CHISELED_STONE_BRICKS);
                for(int k=0;k<4;k++){
                    box(a,w+k,a,w+k,13+k,18,CALCITE);
                    box(a,w-k,a,w-k,13+k,18,CALCITE);
                }
                int pier=b+side*2;
                box(pier-side,w-1,pier,w+1,1,4,ANDESITE);
                post(pier,w,5,22,STONE_BRICKS);post(pier,w,23,27,COBBLESTONE_WALL);
                put(pier,w,28,GOLD_BLOCK);
                for(int k=1;k<=7;k++){
                    int h=29-k;
                    post(a+side*k,w,h,h+1,STONE_BRICKS);
                }
                for(int k=0;k<=8;k++)post(a-side*k,w,26+k,27+k,QUARTZ_BLOCK);
            }
            for(int v=70;v<=81;v+=3)
                for(int i=4;i<=6;i++)step(5+side*i,v,1,DARK_OAK_STAIRS,SOUTH);
            for(int v=96;v<=108;v+=4){
                step(5+side*6,v,1,DARK_OAK_STAIRS,side<0?WEST:EAST);
                post(5+side*7,v,1,4,DARK_OAK_PLANKS);candle(5+side*7,v,5);
            }
            for(int v=72;v<=104;v+=8){
                floor(5+side*5,v,5+side*8,v,29,QUARTZ_BLOCK);
                hang(5+side*5,v,6,29);
            }
        }
        for(int v:new int[]{58,120}){
            box(-8,v,18,v,1,16,STONE_BRICKS);
            for(int i=-8;i<=8;i++)post(5+i,v,17,50-2*abs(i),CALCITE);
            for(int i=-7;i<=7;i++)for(int h=-7;h<=7;h++){
                int r=i*i+h*h;
                if(r<=49)put(5+i,v,25+h,r>36||i*h==0||abs(i)==abs(h)?POLISHED_ANDESITE:
                        r<10?GLOWSTONE:r<22?YELLOW_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS);
            }
            for(int k=-3;k<=3;k++){
                post(5+k,v,1,14-2*abs(k),v==58?AIR:CYAN_STAINED_GLASS);
                post(5+k,v,v==58?15-2*abs(k):36,v==58?16-2*abs(k):45-2*abs(k),QUARTZ_PILLAR);
            }
        }
        for(int i=-9;i<=9;i++){
            int h=50-2*abs(i);
            box(5+i,56,5+i,122,h,h+2,i==0?WAXED_WEATHERED_CUT_COPPER:DARK_PRISMARINE);
        }
        for(int v=68;v<=116;v+=8){
            for(int side:SIGNS)for(int k=1;k<=8;k++)post(5+side*k,v,41-k,42-k,SMOOTH_QUARTZ);
            hang(5,v,11,41);put(5,v,41,QUARTZ_BLOCK);
            for(int side:SIGNS){
                floor(5,v,5+side*2,v,12,GOLD_BLOCK);hang(5+side*2,v,11,12);
            }
        }
        for(int side:SIGNS){
            int b=5+side*13,c=b+side*5;
            box(b,84,b,92,1,11,AIR);
            for(int v:new int[]{82,94})box(b,v,c,v,1,18,CALCITE);
            for(int i=-6;i<=6;i++){
                int h=27-abs(i)*2;
                box(b-side*3,88+i,c+side,88+i,h,h+2,DARK_PRISMARINE);
                post(c,88+i,1,h,CALCITE);
                if(abs(i)<=3)post(c,88+i,1,11-abs(i),AIR);
                post(c,88+i,14,24-2*abs(i),BLUE_STAINED_GLASS);
            }
            hang(b+side*2,88,6,27);
            tower(5+side*11,61,1,51,28);
            tower(5+side*10,116,1,37,21);
            post(5+side*5,56,1,17,QUARTZ_PILLAR);
            fabric(5+side*5,55,8,14,CYAN_WOOL);
            for(int v=50;v<=56;v+=3){
                post(5+side*6,v,1,2,STONE_BRICKS);put(5+side*6,v,3,LANTERN);
            }
        }
        tower(5,88,35,64,32);
        cloister();chapter();chair();
    }
    private void lancet(int u,int v,int a,int b){
        if(!hit(u,v-2,u,v+2))return;
        for(int i=-2;i<=2;i++){
            int h=b-abs(i)*2;
            post(u,v+i,a,h,i==0?QUARTZ_PILLAR:i<0?LIGHT_BLUE_STAINED_GLASS:CYAN_STAINED_GLASS);
            put(u,v+i,h+1,SMOOTH_QUARTZ);
        }
    }
    private void tower(int u,int v,int low,int b,int height){
        if(!hit(u-5,v-5,u+5,v+5))return;
        trim(u-4,v-4,u+4,v+4,low,b,STONE_BRICKS);
        for(int h=low+3;h<=b;h+=12){
            trim(u-5,v-5,u+5,v+5,h,h,SMOOTH_STONE);
            floor(u-4,v-4,u+4,v+4,h,POLISHED_ANDESITE);
            for(int a:SIGNS)for(int i=-1;i<=1;i++){
                Block glass=i==0?QUARTZ_PILLAR:CYAN_STAINED_GLASS;
                post(u+a*4,v+i,h+2,min(b-1,h+9),glass);
                post(u+i,v+a*4,h+2,min(b-1,h+9),glass);
            }
        }
        floor(u-4,v-4,u+4,v+4,b-9,QUARTZ_BLOCK);
        for(int a:SIGNS){
            box(u-2,v+4*a,u+2,v+4*a,b-8,b-3,AIR);
            box(u+4*a,v-2,u+4*a,v+2,b-8,b-3,AIR);
            for(int c:SIGNS){
                post(u+4*a,v+4*c,low,b+3,CALCITE);
                post(u+4*a,v+4*c,b+4,b+8,STONE_BRICK_WALL);
                put(u+4*a,v+4*c,b+9,GOLD_BLOCK);
            }
        }
        post(u,v,b-6,b,DARK_OAK_LOG);floor(u-1,v-1,u+1,v+1,b-7,GOLD_BLOCK);
        put(u,v,b-8,SHROOMLIGHT);
        for(int h=0;h<height;h++){
            int r=(height-h)*5/height;
            floor(u-r,v-r,u+r,v+r,b+h,h%6==0?WAXED_OXIDIZED_CUT_COPPER:DARK_PRISMARINE);
        }
        post(u,v,b+height,b+height+2,GOLD_BLOCK);put(u,v,b+height+3,LIGHTNING_ROD);
    }
    private void cloister(){
        if(!hit(23,64,41,120))return;
        floor(24,64,41,120,0,STONE_BRICKS);
        for(int v:new int[]{64,86,116})arcade(24,v,41,v+4);
        for(int u:new int[]{24,37})arcade(u,64,u+4,120);
        for(int v:new int[]{69,91}){
            int r=v==69?85:115;
            floor(29,v,36,r,0,GRASS_BLOCK);
            trim(29,v,36,r,1,1,MOSS_BLOCK);
            floor(32,v+2,33,r-2,0,WATER);
            for(int w=v+2;w<=r-2;w+=3){
                put(30,w,1,WHITE_TULIP);put(35,w,1,AZURE_BLUET);
            }
        }
    }
    private void arcade(int a,int b,int c,int d){
        floor(a,b,c,d,9,DARK_PRISMARINE);
        for(int k=0;k<=max(c-a,d-b);k+=4){
            int u=a+(c-a==4?0:k),v=b+(d-b==4?0:k);
            for(int i:new int[]{0,4}){
                int m=u+(c-a==4?i:0),n=v+(d-b==4?i:0);
                post(m,n,1,8,QUARTZ_PILLAR);
                if(c-a==4)floor(m,n-1,m,n+1,8,STONE_BRICKS);
                else floor(m-1,n,m+1,n,8,STONE_BRICKS);
            }
        }
    }
    private void chapter(){
        if(!hit(-30,63,-12,124))return;
        arcade(-27,63,-23,99);arcade(-27,86,-13,90);
        floor(-28,99,-14,122,0,SPRUCE_PLANKS);
        trim(-28,99,-14,122,1,15,STONE_BRICKS);
        for(int u=-29;u<=-13;u++){
            int h=24-abs(u+21);
            box(u,98,u,123,h,h+1,DARK_PRISMARINE);
            for(int v:new int[]{99,122})post(u,v,16,h-1,CALCITE);
        }
        for(int v=103;v<=118;v+=5){
            lancet(-28,v,4,13);lancet(-14,v,4,13);hang(-21,v,6,24);
            box(-27,v-1,-27,v+1,1,4,BOOKSHELF);
            if(v<=113){put(-25,v,1,LECTERN);bed(-16,v,WHITE_BED);}
        }
        box(-23,99,-19,99,1,6,AIR);
        floor(-24,114,-18,115,1,DARK_OAK_PLANKS);
        candle(-23,114,2);candle(-19,114,2);put(-21,114,2,FLOWER_POT);
        bed(-17,121,CYAN_BED);put(-16,121,1,CHEST);candle(-16,121,2);
        fabric(-21,121,4,11,CYAN_WOOL);
    }
    private void chair(){
        if(!hit(-1,108,11,119))return;
        for(int side:SIGNS){
            int u=5+side*3;
            post(u,112,1,10,QUARTZ_PILLAR);post(u,116,1,10,QUARTZ_PILLAR);
            post(u,110,1,1,GOLD_BLOCK);candle(u,110,2);
            post(5+side,113,1,2,GOLD_BLOCK);
            fabric(5+side*5,118,4,16,CYAN_WOOL);
        }
        floor(2,112,8,116,11,CHISELED_QUARTZ_BLOCK);
        floor(3,113,7,115,12,GOLD_BLOCK);
        box(4,114,6,114,1,6,CYAN_WOOL);post(5,114,6,8,GOLD_BLOCK);
        step(5,113,1,DARK_OAK_STAIRS,NORTH);put(1,109,1,LECTERN);
    }
}
