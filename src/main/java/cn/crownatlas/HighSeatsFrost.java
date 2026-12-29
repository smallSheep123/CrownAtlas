package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Open south porch and crosswise timber hall. Smoke escapes through the
 * high ridge while the north wall shelters the family seats from the wind. */
final class HighSeatsFrost extends HighSeats {
    HighSeatsFrost(Painter p,int x,int y,int z){super(p,x,y,z,Tradition.FROST);}

    void build(){
        box(-34,79,1,31,111,2,stone);
        floor(-33,79,30,110,2,planks);
        climb(23,77,0,0,1,2,5);
        floor(19,79,27,89,2,cloth);
        floor(-22,84,23,86,2,cloth);
        floor(-20,84,-18,103,2,cloth);
        if(hit(-46,68,43,115)){
            hall();
            roof();
            hearth();
            yard();
        }
        if(hit(-52,79,-32,114))sideHouse(-1);
        if(hit(29,79,52,114))sideHouse(1);
    }

    private void hall(){
        box(-34,111,3,31,111,20,wall);
        for(int u=-32;u<=28;u+=10){
            box(u-1,80,1,u+1,81,6,stone);
            box(u-1,80,7,u+1,81,17,beam);
            box(u-1,80,14,u+1,81,15,bright);
            box(u-1,79,7,u+1,79,11,cloth);
            set(u,79,8,metal);set(u,79,9,metal);
            post(u,111,3,20,beam);
            floor(u,76,u,114,16,beam);
            for(int i=1;i<=4;i++){
                for(int s:SIGNS){
                    post(u+s*i,80,12+i,16,beam);
                    post(u,95+s*(15-i),16+i,17+i,beam);
                }
            }
            for(int i=2;i<=7&&u+i<31;i++){
                post(u+i,111,5,13-abs(i-5),i==5?beam:glass);
            }
            hang(u,84,9,16);
            hang(u,105,11,16);
        }
        floor(-34,80,31,80,16,beam);
        floor(-34,80,31,80,17,bright);
        floor(-34,111,31,111,16,beam);
        for(int u:new int[]{-31,-13,13,29}){
            for(int j=0;j<=16;j++)for(int s:SIGNS)
                post(u,95+s*j,28-j*4/5,30-j*4/5,beam);
            for(int v:new int[]{90,100}){
                post(u,v,3,25,beam);
                post(u,v,7,8,bright);
                post(u,v,18,19,bright);
                set(u,v-1,8,beam);set(u,v-1,9,LANTERN);
            }
        }
        // The two end walls have a wide passage into the lower houses.
        for(int u:new int[]{-34,31})for(int v=79;v<=111;v++){
            int h=17+(19-abs(v-95))*5/4;
            post(u,v,3,h,(v-79)%4==0?beam:wall);
            if(abs(v-95)<=3)post(u,v,3,11,AIR);
            if(v%4!=0)post(u,v,16,min(25,h-1),glass);
        }
        seat(-19,108,2,2);
        // Clan shields above the north bench.
        for(int u=-29;u<=27;u+=7){
            floor(u-1,110,u+1,110,13,bright);
            for(int j=-1;j<=1;j++)post(u+j,110,14,18-abs(j),cloth);
            set(u,110,15,metal);
        }
    }

    private void roof(){
        // Steep shingles on both slopes, cut back above the fires.
        for(int i=-19;i<=19;i++){
            int h=17+(19-abs(i))*5/4,v=95+i;
            box(-36,v,h,33,v,h+2,abs(i)==19?beam:DEEPSLATE_TILES);
            for(int a:new int[]{-36,-26,-13,13,23,33})post(a,v,h,h+3,beam);
            if(abs(i)<=2)box(-8,v,h,8,v,h+2,AIR);
        }
        for(int s:SIGNS){
            floor(-9,95+3*s,9,95+3*s,39,beam);
            for(int a=-9;a<=9;a+=6)post(a,95+3*s,37,44,beam);
            int u=s<0?-36:33;
            for(int k=0;k<=6;k++){
                post(u+s*k,95,40+k,43+k,beam);
                post(u+s*k,95,41+k,41+k,bright);
            }
            box(u+6*s,94,47,u+9*s,96,50,beam);
            set(u+7*s,94,49,GOLD_BLOCK);set(u+7*s,96,49,GOLD_BLOCK);
            floor(u+8*s,94,u+10*s,96,47,bright);
            post(u+6*s,95,51,53,bright);
        }
        for(int v=90;v<=100;v++){
            int h=42+5-abs(v-95);
            box(-11,v,h,11,v,h+1,DARK_OAK_PLANKS);
        }
        for(int u=-22;u<=18;u+=10){
            box(u-1,75,19,u+1,78,20,beam);
            post(u,75,21,23,bright);
            post(u,74,22,23,beam);
            set(u,74,24,metal);
            hang(u,75,13,19);
        }
    }

    private void hearth(){
        floor(-10,93,10,97,2,POLISHED_ANDESITE);
        for(int i=-8;i<=8;i++){
            for(int s:SIGNS)set(i,95+s,3,STONE_BRICK_SLAB);
            set(i,95,3,i%4==0?CAMPFIRE:BLACKSTONE);
        }
        for(int x:new int[]{-8,0,8}){
            for(int v:new int[]{93,97})post(x,v,3,8,IRON_BARS);
            floor(x,93,x,97,9,beam);
            post(x,95,6,8,CHAIN);
            set(x,95,5,CAULDRON);
        }
        // Banquet leaves two free aisles around the hearth.
        for(int x:new int[]{-10,2}){
            table(x,89,9,2,false);table(x,101,9,2,false);
            for(int v:new int[]{91,103})for(int i=x;i<x+9;i+=2)step(i,v,3,SPRUCE_STAIRS,NORTH);
        }
        table(17,103,8,2,false);
    }

    private void yard(){
        // Standing stones and timber racks. Keep the entry clear for riders.
        for(int u=-30;u<=12;u+=7){
            box(u-1,70,1,u+1,72,2,stone);
            post(u,71,3,6,ANDESITE);post(u,70,3,5,bright);
            set(u,71,7,SOUL_LANTERN);
        }
        for(int u:new int[]{16,30}){
            post(u,72,1,11,SPRUCE_LOG);
            post(u,72,4,5,bright);
            set(u,72,12,metal);
            floor(u-2,72,u+2,72,10,beam);
            for(int s:SIGNS)post(u+s,72,6,9,cloth);
        }
    }

    private void sideHouse(int s){
        boolean bedchamber=s<0;
        int u=bedchamber?-50:50,door=bedchamber?-34:31;
        box(door,81,1,u,110,2,stone);
        floor(door+s,82,u-s,109,2,planks);
        for(int v:new int[]{81,110}){
            box(door+s,v,3,u,v,12,wall);
            for(int k=2;k<abs(u-door);k+=4)post(door+k*s,v,3,12,beam);
        }
        int mid=(door+u)/2;
        for(int v=81;v<=110;v++){
            post(u,v,3,12,v%5==0?beam:wall);
            if(v%5==2)post(u,v,5,9,glass);
        }
        for(int a=min(door,u)-2;a<=max(door,u)+2;a++){
            int h=12+abs(u-mid)+1-abs(a-mid);
            box(a,79,h,a,112,h+2,abs(a-mid)<2?beam:DEEPSLATE_TILES);
            if((a-door)*s>0&&(u-a)*s>=0)for(int v:new int[]{81,110})post(a,v,12,h-1,wall);
        }
        for(int v:new int[]{85,95,105}){
            floor(door,v,u,v,11,beam);
            hang(mid,v,7,11);
        }
        if(bedchamber){
            floor(-48,101,-36,108,2,cloth);
            for(int a:new int[]{-45,-44,-43})bed(a,105,3);
            for(int a:new int[]{-46,-42}){
                post(a,106,3,7,beam);set(a,106,8,LANTERN);
            }
            floor(-46,104,-42,107,7,BLUE_WOOL);
            table(-48,85,8,2,true);
            box(-49,88,3,-49,92,6,BOOKSHELF);
            set(-39,104,3,BARREL);
        }else{
            for(int i=34;i<=47;i+=3){
                box(i,83,3,i+1,86,4,HAY_BLOCK);
                set(i,88,3,BARREL);
                set(i+1,88,3,COMPOSTER);
            }
            table(35,100,9,2,false);
            box(46,103,3,48,107,21,BRICKS);
            set(47,103,3,SMOKER);set(46,103,3,FURNACE);
            floor(46,103,48,107,22,stone);
        }
    }
}
