package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The assay office and the east residence were built on opposite lips
 * of the cut. Ore arrives under the bridge. The enclosed walk is on the
 * second landing, above the polishing floor and the audience chamber. */
final class HighSeatsIron extends HighSeatsTower {
    HighSeatsIron(Painter p,int x,int y,int z){super(p,x,y,z,Tradition.IRON);}
    void build(){
        floor(-11,60,-5,99,0,stone);
        floor(-10,84,4,90,0,bright);
        for(int v=62;v<=85;v+=4)floor(-9,v,-7,v,0,metal);
        if(hit(-43,68,-10,118)){
            keep(-27,14,70,116,6,-1,92);
            assay();
        }
        if(hit(4,77,39,123)){
            keep(22,15,79,121,7,1,92);
            council();
        }
        // Reinforced south flanks: a low, broad gatework below two
        // bartizans. The ore lane between the keeps remains clear.
        if(hit(5,62,39,79)){
            for(int u=6;u<=38;u++)for(int v=64;v<79;v++){
                int d=Math.max(Math.abs(u-22)-12,Math.max(0,77-v));
                int h=41-2*d;
                post(u,v,1,h,v<67||u%5==0?stone:wall);
                set(u,v,h+1,beam);
                if(v==64&&u%4<2)post(u,v,h+1,h+3,stone);
                if(v==64&&u%6==0)post(u,v,4,9,IRON_BARS);
            }
            turret(11,73,5,55,13);
            turret(33,73,5,68,15);
            for(int u=18;u<=26;u++){
                int bottom=42+Math.abs(u-22);
                post(u,77,bottom,74,cloth);
                set(u,77,75,metal);
                if(u==22)post(u,76,54,64,metal);
                set(u,76,64,metal);
            }
        }
        if(hit(-14,60,10,114)){
            bridge();
            for(int u:new int[]{-13,-3}){
                box(u-1,62,1,u+1,64,4,stone);
                post(u,63,5,15,beam);post(u,63,12,13,metal);
                set(u,63,16,SHROOMLIGHT);
            }
            for(int i=-5;i<=5;i++){
                int u=-8+i,h=17-abs(i);
                box(u,62,h,u,64,h+3,beam);
                set(u,62,h,metal);
            }
            box(-10,62,20,-6,64,20,metal);
            set(-8,63,21,LANTERN);
        }
    }
    private void assay(){
        // Blast ovens rise past the parapet. The long western forecourt
        // carries the mechanical arm projecting over the assay floor.
        for(int i=0;i<3;i++){
            int u=-36+9*i,h=88+i*7;
            box(u-3,105,4,u+3,112,10,BRICKS);
            box(u-2,105,5,u+2,105,8,SHROOMLIGHT);
            box(u-2,104,5,u+2,104,8,IRON_BARS);
            set(u,104,4,BLAST_FURNACE);
            box(u-2,107,11,u+2,111,h,BRICKS);
            for(int j=12;j<h;j+=10)box(u-3,106,j,u+3,112,j+1,stone);
            box(u-3,106,h,u+3,112,h+2,beam);
            floor(u-1,108,u+1,110,h+2,BLACKSTONE);
            floor(u-3,106,u+3,112,h-1,metal);
        }
        floor(-40,84,-13,90,3,stone);
        for(int u=-40;u<=-16;u+=6){
            box(u,68,1,u+1,69,32,beam);
            box(u,68,25,u+1,69,27,metal);
            post(u,69,33,39,BRICKS);
        }
        // Cut the opening after the facade bands have been laid.
        box(-14,84,4,-12,90,13,AIR);
        climb(-10,87,0,-1,0,3,3);
        for(int v:new int[]{82,97})table(-29,v,10,3,true);
        for(int u=-38;u<=-18;u+=4){
            set(u,74,4,BARREL);set(u,75,4,SMITHING_TABLE);
            set(u,77,4,ANVIL);
        }
        for(int u:new int[]{-33,-19}){
            post(u,73,76,90,beam);
            box(u-1,70,88,u+1,81,89,beam);
            post(u,80,83,87,CHAIN);
            set(u,80,82,RAW_IRON_BLOCK);
            for(int i=0;i<6;i++)post(u,74+i,81+i,82+i,metal);
        }
        box(-36,81,76,-20,96,77,stone);
        // A gap in the machine deck preserves the top stair landing.
        box(-35,90,76,-24,96,77,AIR);
    }

    private void council(){
        box(6,84,4,8,90,13,AIR);
        climb(4,87,0,1,0,3,3);
        floor(7,85,24,89,3,cloth);
        floor(20,87,24,110,3,cloth);
        for(int s:SIGNS){
            for(int v=84;v<=112;v+=7){
                int u=22+s*13;
                box(u-1,v-1,4,u+1,v+1,14,beam);
                box(u-1,v-1,9,u+1,v+1,10,metal);
                post(u-2*s,v,4,5,stone);
                set(u-2*s,v,6,LANTERN);
            }
        }
        // Keep the center of the approach clear across the colonnade.
        box(7,85,4,18,89,9,AIR);
        table(12,94,6,3,true);
        table(12,102,6,3,true);
        seat(22,117,3,3);
        for(int a=14;a<=30;a+=4){
            post(a,120,7,19,cloth);set(a,120,16,metal);
            post(a,120,20,24,CHAIN);
            set(a,120,25,beam);set(a,120,26,beam);
        }
        // Recessed owner’s apartment, reached at the second landing.
        floor(10,106,33,119,27,planks);
        box(10,106,28,19,106,35,wall);
        box(25,106,28,33,106,35,wall);
        box(11,110,28,11,117,32,BOOKSHELF);
        table(13,115,5,27,true);
        for(int u=25;u<=27;u++)bed(u,115,28);
        set(29,116,28,BARREL);set(24,116,28,BARREL);
        // High open lantern room framed by serrated iron girders.
        for(int a:new int[]{10,34})for(int v:new int[]{83,117}){
            box(a-1,v-1,88,a+1,v+1,100,beam);
            floor(a-1,v-1,a+1,v+1,98,metal);
            box(a-2,v-2,101,a+2,v+2,102,stone);
            post(a,v,103,108,BRICKS);post(a,v,109,110,metal);
        }
        floor(9,82,35,118,100,stone);
        for(int j=0;j<=6;j++){
            int h=101+j;
            floor(10+j,83+j,34-j,117-j,h,j%3==0?WAXED_CUT_COPPER:DEEPSLATE_TILES);
        }
        box(19,95,108,25,105,113,ORANGE_STAINED_GLASS);
        for(int s:SIGNS)for(int t:SIGNS)post(22+s*3,100+t*5,108,113,beam);
        box(21,97,108,23,103,112,SHROOMLIGHT);
        floor(18,94,26,106,114,stone);
        crown(22,100,115,1);
    }
    private void bridge(){
        // Doors and landing are cut last so the two storeys remain connected.
        box(-14,95,28,8,101,34,AIR);
        box(-13,94,25,7,102,27,beam);
        floor(-13,95,7,101,27,planks);
        for(int v:new int[]{94,102}){
            box(-13,v,28,7,v,29,stone);
            box(-13,v,30,7,v,34,glass);
            for(int u=-13;u<=7;u++){
                int d=min(u+13,7-u);
                int depth=max(0,10-2*d);
                post(u,v,25-depth,26,stone);
                post(u,v,24-depth,25-depth,metal);
                if(d%4==0)post(u,v,28,35,beam);
                else set(u,v,29,metal);
                set(u,v,33-abs((u+13)%4-2),beam);
            }
        }
        for(int v=93;v<=103;v++)floor(-13,v,7,v,35,stone);
        for(int u=-11;u<=5;u+=4)hang(u,98,32,35);
    }
}
