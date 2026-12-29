package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** The manor faces its threshing yard rather than the city gate.
 * A high table on the short end of the hall overlooks both feast tables. */
final class WoodSeatsGrain extends WoodSeats {
    WoodSeatsGrain(Painter p,int x,int y,int z){super(p,x,y,z,-52,46,51,113);}
    void build(){
        if(u0>u1||v0>v1)return;
        floor(-45,67,40,75,0,COARSE_DIRT);
        floor(-41,69,33,73,0,PACKED_MUD);
        floor(14,51,20,74,0,PACKED_MUD);
        floor(-41,69,-37,84,0,PACKED_MUD);
        floor(-10,69,-4,84,0,PACKED_MUD);
        floor(29,69,33,86,0,PACKED_MUD);
        for(int i:SIGNS){
            floor(17+i*2,51,17+i*2,68,0,COBBLESTONE);
            floor(-41,71+i*2,33,71+i*2,0,COBBLESTONE);
            box(17+i*4,53,17+i*6,58,1,8,STONE_BRICKS);
            post(17+i*4,52,1,10,STRIPPED_SPRUCE_LOG);
            put(17+i*4,52,11,LANTERN);
            fabric(17+i*5,51,3,7,YELLOW_WOOL);
        }
        box(11,53,23,58,9,10,DARK_OAK_LOG);
        ridge(9,52,25,59,11,true);
        hang(17,55,6,9);
        barn();hall();wing();audit();mill();
    }
    private void wall(int a,int b,int c,int d,int h){
        boolean across=a!=c;
        for(int k=0;k<=max(c-a,d-b);k++){
            int u=a+(across?k:0),v=b+(across?0:k);
            if(!here(u,v))continue;
            post(u,v,1,2,STONE_BRICKS);
            if(k%5==0||u==c&&v==d){post(u,v,3,h,DARK_OAK_LOG);continue;}
            post(u,v,3,h,WHITE_TERRACOTTA);
            for(int y=3;y<=h-3;y+=7){
                if(k%5==2||k%5==3)post(u,v,y,y+3,ORANGE_STAINED_GLASS);
                else put(u,v,y+1,STRIPPED_SPRUCE_LOG);
                put(u,v,y+4,DARK_OAK_LOG);
            }
            put(u,v,h,DARK_OAK_LOG);
        }
    }
    private void shell(int a,int b,int c,int d,int h){
        floor(a,b,c,d,0,SPRUCE_PLANKS);
        wall(a,b,c,b,h);wall(a,d,c,d,h);wall(a,b,a,d,h);wall(c,b,c,d,h);
    }
    private void ridge(int a,int b,int c,int d,int low,boolean east){
        if(!hit(a,b,c,d))return;
        int span=east?d-b:c-a;
        for(int i=0;i<=span;i++){
            int k=min(i,span-i),h=low+k;
            int x=east?a:a+i,u=east?c:x,z=east?b+i:b,v=east?z:d;
            Block tile=k==0||k==span/2?DARK_OAK_PLANKS:k%3==1?BRICKS:ORANGE_TERRACOTTA;
            floor(x,z,u,v,h-1,STRIPPED_SPRUCE_LOG);
            floor(x,z,u,v,h,tile);
            if(k<2)continue;
            for(int s:SIGNS){
                int end=east?(s<0?a+2:c-2):(s<0?b+2:d-2);
                int j=east?end:x,l=east?z:end;
                post(j,l,low,h-2,i%4==0?STRIPPED_SPRUCE_LOG:WHITE_TERRACOTTA);
                put(j,l,h-1,DARK_OAK_LOG);
            }
        }
    }
    private void chimney(int u,int v,int h){
        if(!hit(u-2,v-2,u+2,v+2))return;
        box(u-1,v-1,u+1,v+1,1,h,BRICKS);
        for(int k=0;k<=1;k++)floor(u-2,v-2,u+2,v+2,h-3*k,POLISHED_ANDESITE);
        for(int i:SIGNS)for(int j:SIGNS){
            post(u+i,v+j,h+1,h+3,BRICKS);put(u+i,v+j,h+4,FLOWER_POT);
        }
        post(u,v-1,1,2,AIR);
        put(u,v-1,1,CAMPFIRE);put(u,v-2,1,IRON_BARS);
        floor(u-2,v-2,u+2,v-2,3,STONE_BRICKS);
    }
    private void barn(){
        if(!hit(-51,51,6,67))return;
        shell(-48,54,-13,65,9);
        ridge(-50,52,-11,67,10,true);
        for(int u=-44;u<=-19;u+=12){
            box(u-2,65,u+2,65,1,6,AIR);
            hang(u,61,5,15);
            box(u-2,55,u+2,57,1,3,HAY_BLOCK);post(u,56,4,5,HAY_BLOCK);
            box(u+3,61,u+4,63,1,2,BARREL);
        }
        for(int u:new int[]{-4,4}){
            trim(u-3,56,u+3,62,1,13,STRIPPED_SPRUCE_LOG);
            for(int h=2;h<=12;h+=5)trim(u-3,56,u+3,62,h,h,POLISHED_DEEPSLATE);
            for(int k=0;k<=4;k++)floor(u-k,59-k,u+k,59+k,18-k,BRICKS);
            box(u-1,62,u+1,62,1,4,AIR);
            box(u-2,57,u+2,59,1,5,HAY_BLOCK);
        }
    }
    private void hall(){
        if(!hit(-32,74,21,112))return;
        shell(-29,83,16,109,17);
        ridge(-31,81,18,111,18,true);
        for(int u=-24;u<=11;u+=7){
            for(int s:SIGNS){
                int v=96+s*9;
                post(u,v,1,16,STRIPPED_SPRUCE_LOG);
                post(u,v,1,2,POLISHED_ANDESITE);
                for(int k=0;k<=8;k++){
                    post(u,v-s*k,12+k/2,13+k/2,DARK_OAK_LOG);
                    post(u,v-s*k,22+k,23+k,SPRUCE_LOG);
                }
                hang(u,96+s*5,6,14);
            }
            floor(u,87,u,105,17,DARK_OAK_LOG);
        }
        for(int s:SIGNS){
            int v=96+s*5;
            floor(-12,v-1,8,v+1,1,DARK_OAK_PLANKS);
            for(int i=-12;i<=8;i+=2){
                step(i,v+2,1,SPRUCE_STAIRS,NORTH);step(i,v-2,1,SPRUCE_STAIRS,SOUTH);
                if(i%4==0)candle(i,v,2);
                else put(i,v,2,FLOWER_POT);
            }
            put(-11,v,2,CAKE);put(7,v,2,CAKE);
        }
        for(int u:new int[]{-21,-7,7}){
            int h=u==-7?26:u==7?16:20;
            shell(u-5,78,u+5,83,h);
            ridge(u-7,76,u+7,93,h+1,false);
            box(u-3,83,u+3,83,1,8,AIR);
            if(u==-7){
                box(u-3,78,u+3,78,1,9,AIR);
                for(int s:SIGNS)fabric(u+s*5,77,5,13,YELLOW_WOOL);
                staff(u,78,34,8,YELLOW_WOOL);
                hang(u,80,7,13);floor(u-4,80,u+4,80,13,DARK_OAK_LOG);
            }else{
                box(u-4,79,u-4,82,1,4,BOOKSHELF);
                put(u+2,81,1,LECTERN);put(u+2,79,1,LANTERN);
            }
        }
        // The two feast tables leave a broad central aisle and an unobstructed
        // cross aisle at the porch. Both are part of the survey route.
        box(-8,84,-6,95,1,3,AIR);
        floor(-8,78,-6,97,0,BIRCH_PLANKS);
        floor(-20,95,14,97,0,BIRCH_PLANKS);
        chimney(-16,107,37);chimney(12,107,29);
        box(-22,92,-22,100,1,6,DARK_OAK_PLANKS);
        box(-21,95,-21,97,1,4,YELLOW_WOOL);put(-21,96,5,GOLD_BLOCK);
        step(-20,96,1,DARK_OAK_STAIRS,WEST);
        for(int s:SIGNS){
            post(-20,96+s,1,2,STRIPPED_DARK_OAK_LOG);
            post(-18,96+s*4,1,8,STRIPPED_DARK_OAK_LOG);
            put(-17,96+s*4,1,BARREL);candle(-17,96+s*4,2);
            fabric(-25,96+s*11,4,14,YELLOW_WOOL);
        }
        floor(-22,92,-18,100,9,DARK_OAK_PLANKS);
        floor(-22,92,-18,100,10,YELLOW_WOOL);
        floor(-21,92,-19,100,11,YELLOW_WOOL);
        box(15,94,16,98,1,6,AIR);
    }
    private void wing(){
        if(!hit(-52,76,-27,112))return;
        shell(-49,80,-29,108,14);
        ridge(-51,78,-27,110,15,false);
        floor(-48,81,-30,107,8,SPRUCE_PLANKS);
        box(-41,80,-37,80,1,5,AIR);box(-29,94,-29,98,1,6,AIR);
        for(int v:new int[]{85,101}){
            wall(-49,v,-29,v,8);box(-40,v,-38,v,1,5,AIR);
            hang(-39,v-2,5,8);
        }
        for(int v:new int[]{86,97,105}){
            ridge(-52,v-6,-40,v+6,16,true);
            box(-48,v-1,-48,v+1,1,5,BOOKSHELF);
        }
        chimney(-45,103,31);
        for(int u=-44;u<=-42;u++)bed(u,99,YELLOW_BED);
        put(-45,99,1,CHEST);put(-41,99,1,BARREL);candle(-41,99,2);
        floor(-35,90,-32,91,1,DARK_OAK_PLANKS);
        step(-34,92,1,SPRUCE_STAIRS,NORTH);candle(-32,90,2);put(-35,90,2,FLOWER_POT);
        put(-47,92,1,LOOM);put(-47,93,1,CAULDRON);
        put(-31,105,1,SMOKER);put(-32,105,1,BARREL);
    }
    private void audit(){
        if(!hit(19,74,43,95))return;
        shell(21,76,41,92,11);
        ridge(19,74,43,94,12,true);
        box(29,76,33,76,1,6,AIR);box(30,92,32,92,1,4,AIR);
        for(int u:new int[]{25,37}){
            floor(u-1,79,u+1,87,1,SPRUCE_PLANKS);
            for(int v=80;v<=86;v+=3){
                step(u-2,v,1,SPRUCE_STAIRS,WEST);
                put(u,v,2,v==83?FLOWER_POT:HEAVY_WEIGHTED_PRESSURE_PLATE);
            }
            candle(u+1,85,2);hang(u,84,6,21);
            box(u-2,91,u+2,91,1,4,BOOKSHELF);
            put(u,89,1,LECTERN);
        }
        post(39,78,1,2,BARREL);put(39,79,1,CHEST);
        put(34,89,1,CARTOGRAPHY_TABLE);put(28,89,1,LECTERN);
    }
    private void mill(){
        if(!hit(17,93,46,113))return;
        for(int h=1;h<=33;h++){
            int r=8-h/12;
            for(int i=-r;i<=r;i++){
                int w=min(r,r+3-abs(i));
                if(abs(i)==r||h%11==0||h==23)floor(31+i,104-w,31+i,104+w,h,h%11==0?SPRUCE_PLANKS:BRICKS);
                else for(int s:SIGNS)put(31+i,104+s*w,h,h%10==0?DARK_OAK_PLANKS:CALCITE);
            }
        }
        box(30,96,32,96,1,5,AIR);
        box(30,94,32,104,29,31,DARK_OAK_LOG);
        for(int i=0;i<=8;i++)floor(31-i,104-i,31+i,104+i,42-i,BRICKS);
        put(31,104,43,LIGHTNING_ROD);
        for(int s:SIGNS)for(int i=0;i<=12;i++){
            int j=i/3;
            put(31+s*i,94,30+s*j,STRIPPED_DARK_OAK_LOG);
            put(31-s*j,94,30+s*i,STRIPPED_DARK_OAK_LOG);
            if(i>0&&i%3==0){
                put(31+s*i,94,30+s*(j-1),STRIPPED_DARK_OAK_LOG);
                put(31-s*(j-1),94,30+s*i,STRIPPED_DARK_OAK_LOG);
            }
            if(i<4)continue;
            for(int k=1;k<=3;k++){
                Block b=i%4==0?STRIPPED_SPRUCE_LOG:WHITE_WOOL;
                put(31+s*i,94,30+s*(j+k),b);
                put(31-s*(j+k),94,30+s*i,b);
            }
        }
        put(31,93,30,GOLD_BLOCK);
    }
}
