package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static java.lang.Math.*;

/** The low gallery over the pool deliberately turns twice. The tiered
 * observatory is a separate building, reached from the island hall. */
final class WoodSeatsMaple extends WoodSeats {
    WoodSeatsMaple(Painter p,int x,int y,int z){super(p,x,y,z,-50,50,54,123);}
    void build(){
        if(u0>u1||v0>v1)return;
        garden();
        gallery(-32,54,-32,93);gallery(-32,69,24,69);
        gallery(24,69,24,82);gallery(-4,94,10,94);
        pavilion(-32,69,6,6,10);
        pavilion(24,69,6,6,10);
        pavilion(-4,69,8,6,10);
        home();hall();watch();
    }
    private void garden(){
        for(int u=u0;u<=u1;u++)for(int v=v0;v<=v1;v++){
            double w=(u-1)/47.0,d=(v-84)/26.0;
            double edge=w*w+d*d+.055*cos(.35*u)+.08*sin(.42*v);
            if(edge>.97||u< -21||v>105)continue;
            put(u,v,-1,PRISMARINE);put(u,v,0,edge>.90?MOSS_BLOCK:WATER);
            if(floorMod(17*u+23*v,53)==0&&edge>.60)
                put(u,v,1,edge>.90?ALLIUM:LILY_PAD);
        }
        for(int u:new int[]{-16,2,45})for(int v:new int[]{81,96}){
            int h=3+floorMod(u+v,4);
            floor(u-2,v-1,u+2,v+1,0,MOSS_BLOCK);
            box(u-1,v-1,u+1,v+1,1,h-2,MOSSY_COBBLESTONE);
            post(u,v,h-1,h,TUFF);post(u+1,v,h-1,h-1,ANDESITE);
            put(u-2,v,1,PINK_PETALS);
        }
        for(int u:new int[]{-45,-21,45})for(int v:new int[]{62,88,115})tree(u,v);
        for(int u:new int[]{-14,14,36})tree(u,117);
    }
    private void tree(int u,int v){
        if(!hit(u-5,v-5,u+5,v+5))return;
        floor(u-1,v-1,u+1,v+1,0,MOSS_BLOCK);
        post(u,v,1,9,CHERRY_LOG);
        for(int s:SIGNS){
            floor(u,v,u+3*s,v,5+s,CHERRY_LOG);
            post(u+3*s,v,6+s,7+s,CHERRY_LOG);
        }
        var leaves=CHERRY_LEAVES.defaultBlockState().setValue(PERSISTENT,true);
        for(int i=-5;i<=5;i++)for(int j=-4;j<=4;j++){
            int q=i*i+2*j*j;
            if(q>28)continue;
            int h=11-q/8+Integer.signum(i);
            for(int y=h-1;y<=h;y++)put(u+i,v+j,y,leaves);
        }
    }
    private void gallery(int a,int b,int c,int d){
        boolean across=a!=c;
        if(!hit(a-4,b-4,c+4,d+4))return;
        for(int i=0;i<=max(c-a,d-b);i++){
            int u=a+(across?i:0),v=b+(across?0:i);
            for(int k=-4;k<=4;k++){
                int x=u+(across?0:k),z=v+(across?k:0),n=abs(k);
                if(n<=3){
                    put(x,z,0,n==3?STRIPPED_DARK_OAK_LOG:BIRCH_PLANKS);
                    put(x,z,1,AIR);
                }
                put(x,z,7+(4-n)/2,n==0?WAXED_EXPOSED_CUT_COPPER:DEEPSLATE_TILES);
                if(n==3){
                    boolean gate=i<=4||i>=max(c-a,d-b)-4||across&&abs(u+4)<=4||!across&&abs(v-69)<=3;
                    if(!gate)put(x,z,1,MANGROVE_FENCE);
                    if(!gate&&i%5==0)column(x,z,1,6);
                    put(x,z,6,STRIPPED_MANGROVE_LOG);
                }
            }
            if(i%8==4)hang(u,v,5,9);
        }
    }
    private void column(int u,int v,int low,int hi){
        put(u,v,low,POLISHED_ANDESITE);
        post(u,v,low+1,hi-1,STRIPPED_MANGROVE_LOG);
        put(u,v,hi,GOLD_BLOCK);
        floor(u-1,v,u+1,v,hi+1,MANGROVE_PLANKS);
        floor(u,v-1,u,v+1,hi+1,MANGROVE_PLANKS);
    }
    // Curved corners, straight ridge and copper eaves. Fill between
    // adjacent roof courses so the sloped tiles never leave a skylight.
    private void roof(int u,int v,int w,int d,int eave){
        if(!hit(u-w,v-d,u+w,v+d))return;
        for(int i=max(-w,u0-u);i<=min(w,u1-u);i++)
            for(int j=max(-d,v0-v);j<=min(d,v1-v);j++){
                int a=w-abs(i),b=d-abs(j),k=min(a,b);
                int h=eave+(k*2)/3+max(0,4-a-b)/2;
                Block tile=k==0?WAXED_WEATHERED_CUT_COPPER:
                        a==b||k==min(w,d)?POLISHED_BLACKSTONE:DEEPSLATE_TILES;
                put(u+i,v+j,h-1,DARK_OAK_PLANKS);put(u+i,v+j,h,tile);
                if(a+b==0){
                    put(u+i,v+j,h+1,GOLD_BLOCK);
                    put(u+i,v+j,h+2,LIGHTNING_ROD);
                }
            }
    }
    private void pavilion(int u,int v,int w,int d,int eave){
        if(!hit(u-w,v-d,u+w,v+d))return;
        for(int i:SIGNS)for(int j:SIGNS)
            column(u+i*(w-2),v+j*(d-2),1,eave-1);
        trim(u-w+2,v-d+2,u+w-2,v+d-2,eave,eave,DARK_OAK_LOG);
        roof(u,v,w,d,eave);
        hang(u,v,6,eave+min(w,d)*2/3-1);
    }
    private void screen(int a,int b,int c,int d,int h){
        boolean across=a!=c;
        for(int i=0;i<=max(c-a,d-b);i++){
            int u=a+(across?i:0),v=b+(across?0:i);
            column(u,v,1,h-1);
            if(i%5==0)continue;
            post(u,v,1,2,MANGROVE_PLANKS);
            post(u,v,3,h-3,WHITE_STAINED_GLASS);
            put(u,v,5,STRIPPED_DARK_OAK_LOG);
            post(u,v,h-2,h-1,BIRCH_PLANKS);
        }
    }
    private void hall(){
        if(!hit(6,76,42,110))return;
        floor(7,76,41,108,0,DARK_OAK_PLANKS);
        floor(10,78,38,106,0,STRIPPED_BIRCH_WOOD);
        floor(20,77,28,101,0,CHERRY_PLANKS);
        box(8,77,40,107,1,2,AIR);
        screen(9,81,9,106,14);screen(39,81,39,106,14);
        screen(9,106,39,106,14);screen(9,81,39,81,14);
        box(20,80,28,82,1,9,AIR);box(8,92,10,96,1,7,AIR);
        for(int u=14;u<=34;u+=5){
            if(u!=24)column(u,78,1,13);
            for(int v=85;v<=100;v+=5){
                if(abs(u-24)==10)column(u,v,1,17);
                if(abs(u-24)==5)hang(u,v,7,18);
                if(u!=24&&v<=95){
                    step(u,v,1,CHERRY_STAIRS,SOUTH);
                    put(u,v+1,1,DARK_OAK_SLAB);
                }
            }
        }
        for(int v=85;v<=100;v+=5)floor(14,v,34,v,18,DARK_OAK_LOG);
        roof(24,93,18,17,15);
        trim(14,85,34,101,21,29,MANGROVE_PLANKS);
        for(int u=15;u<=33;u+=3)for(int v:new int[]{85,101})post(u,v,23,26,ORANGE_STAINED_GLASS);
        roof(24,93,13,11,28);
        for(int i:SIGNS){
            int u=24+i*4;
            column(u,98,1,8);column(u,103,1,8);
            hang(u,97,4,10);
            fabric(24+i*8,105,5,12,RED_WOOL);
            post(24+i,99,1,2,WAXED_EXPOSED_CUT_COPPER);
            post(24+i*3,100,1,1,MANGROVE_PLANKS);candle(24+i*3,100,2);
        }
        roof(24,100,6,5,10);
        for(int k=-3;k<=3;k++){
            post(24+k,102,1,7-abs(k),RED_WOOL);
            put(24+k,102,7-abs(k),GOLD_BLOCK);
        }
        post(24,100,1,4,MANGROVE_PLANKS);
        step(24,99,1,MANGROVE_STAIRS,NORTH);
        put(29,103,1,CARTOGRAPHY_TABLE);put(30,103,1,LECTERN);
    }
    private void home(){
        if(!hit(-49,83,-17,122))return;
        floor(-45,88,-20,118,0,CHERRY_PLANKS);
        for(int u:new int[]{-45,-20})screen(u,88,u,118,10);
        for(int v:new int[]{88,118})screen(-45,v,-20,v,10);
        box(-34,87,-30,89,1,7,AIR);
        screen(-45,101,-20,101,10);box(-34,100,-30,102,1,6,AIR);
        roof(-32,95,16,10,11);roof(-32,110,16,11,14);
        trim(-45,101,-20,118,11,14,MANGROVE_PLANKS);
        floor(-44,102,-21,117,11,CHERRY_PLANKS);
        for(int u:new int[]{-41,-25}){
            hang(u,94,5,u==-41?14:16);hang(u,111,6,11);
            floor(u-2,95,u+2,96,1,DARK_OAK_PLANKS);
            put(u,95,2,POTTED_ALLIUM);candle(u+2,95,2);
            for(int k=-1;k<=1;k++)step(u+k,94,1,CHERRY_STAIRS,SOUTH);
        }
        for(int u=-41;u<=-39;u++)bed(u,115,RED_BED);
        box(-43,108,-37,108,1,4,BOOKSHELF);
        floor(-26,108,-23,108,1,MANGROVE_PLANKS);
        put(-25,108,2,FLOWER_POT);put(-25,106,1,LECTERN);
        put(-23,114,1,CHEST);put(-24,114,1,LOOM);
        fabric(-32,117,3,8,PINK_WOOL);
    }
    private void watch(){
        if(!hit(-15,96,7,120))return;
        floor(-12,94,4,117,0,STRIPPED_DARK_OAK_WOOD);
        for(int i=0;i<6;i++){
            int r=8-i/2,h=i*11;
            floor(-4-r,108-r,-4+r,108+r,h,CHERRY_PLANKS);
            trim(-4-r,108-r,-4+r,108+r,h+1,h+8,STRIPPED_MANGROVE_LOG);
            for(int s:SIGNS)for(int k=-r+2;k<=r-2;k++){
                if(k%3==0)continue;
                post(-4+k,108+s*r,h+2,h+5,ORANGE_STAINED_GLASS);
                post(-4+s*r,108+k,h+2,h+5,ORANGE_STAINED_GLASS);
            }
            roof(-4,108,r+3,r+3,h+7);
            hang(-7,108,h+4,h+6+(r+3)*2/3-2);
            put(-7,108,h+6+(r+3)*2/3-2,DARK_OAK_LOG);
        }
        box(-6,99,-2,101,1,5,AIR);
        post(-4,109,1,61,DARK_OAK_LOG);
        for(int h=1;h<=60;h++)if(here(-4,108))
            put(-4,108,h,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
        post(-4,108,68,76,GOLD_BLOCK);put(-4,108,77,LIGHTNING_ROD);
    }
}
