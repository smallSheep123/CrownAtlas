package cn.crownatlas;

import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseRooms.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The stair is on the right looking in plan, behind a clear landing.
 * All beds have an empty aisle alongside their two vanilla bed parts. */
final class HouseInn {
    private HouseInn(){}
    static void taproom(HouseHall h){
        HouseFrame f=h.f;
        int a=h.a,b=h.b,back=1-b,bar=back+2;
        // From the threshold the counter faces the street, with an open
        // service passage to the hearth at its left and the stairs at right.
        for(int u=-1;u<=a-2;u++){
            f.put(u,1,back,barrel(f));
            f.put(u,2,back,u%3==0?BOOKSHELF.defaultBlockState():barrel(f));
            f.put(u,3,back,top(f.slab));
            if((u&1)==0)f.put(u,4,back,FLOWER_POT);
        }
        f.fill(-2,1,bar,a-3,1,bar,f.wood);
        f.put(-2,1,bar,barrel(f));f.put(a-3,1,bar,barrel(f));
        f.candle(-2,2,bar,3);
        f.put(0,2,bar,CAKE);
        f.put(1,2,bar,FLOWER_POT);
        f.put(a-3,2,bar,BREWING_STAND);
        f.railU(-2,4,bar,a-3);
        f.light(-1,3,bar);f.light(a-4,3,bar);
        for(int u=-1;u<=a-3;u+=2)f.put(u,1,bar+1,stair(f.stairs,f.front,false));
        f.put(-a+1,1,-1,barrel(f));
        f.put(-a+1,2,-1,barrel(f));
        f.put(-a+1,1,0,CRAFTING_TABLE);
        int table=b>=8?0:1;
        bench(f,-3,0,table,b>=7);
        lamp(f,-3,0,table);
        if(b>=7)bench(f,a-2,0,b-3,false);
        for(int i=0;i<=b-2;i++)f.put(0,1,i,i%3==0?YELLOW_CARPET:RED_CARPET);
        // A cask and a cake stand on the apron, out of the doorway.
        f.put(2,1,b+1,barrel(f));f.put(2,2,b+1,CAKE);
        f.put(-2,1,b+1,barrel(f));f.put(-2,2,b+1,FLOWER_POT);
    }
    static void guestRooms(HouseHall h){
        HouseFrame f=h.f;
        int back=1-h.b,screen=back+3;
        // Two small private rooms opposite the landing. The chimney stays
        // behind the left bedside cabinet. No partitions on the stair run.
        int divide=-1;
        f.fill(1-h.a,6,screen,2,9,screen,f.wood);
        f.fill(divide,6,back,divide,9,screen,f.wood);
        f.fill(2,6,back,2,9,screen,f.wood);
        for(int x:new int[]{-2,0}){
            f.door(x,6,screen,f.front,x<0);
            f.put(x,9,screen,f.pane);
        }
        f.bed(h.a>=6?-3:-2,6,back,RED_BED);
        f.bed(1,6,back,BLUE_BED);
        f.light(0,9,back+1);
        f.light(-2,9,back+1);
        // Front bunkroom opens directly onto the hall and balcony.
        int west=1-h.a;
        f.fill(west,6,0,-2,9,0,f.wood);
        f.fill(-2,6,1,-2,9,h.b-1,f.wood);
        f.door(-3,6,0,f.front,true);
        f.bed(west,6,2,CYAN_BED);
        if(h.a>=6)f.bed(west+2,6,2,BROWN_BED);
        chest(f,west,6,h.b-1);
        f.light(-3,9,2);
        f.put(-2,8,2,f.sidePane);
        for(int v=screen+1;v<=h.b-2;v++)f.put(0,6,v,v%3==0?WHITE_CARPET:BLUE_CARPET);
    }
}
