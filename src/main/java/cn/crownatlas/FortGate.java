package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** Load-bearing jambs, soffits, portcullises and individual gatehouse
 * plans. The road always has at least thirteen clear files; the parapet
 * walk passes across it at right angles on the floor h. */
final class FortGate {
    private static final int[] BOTH={-1,1};
    static void portal(Fortifications f,int u,int v){
        FortMasonry m=f.m;
        int a=abs(u),h=f.h;
        int near=switch(m){
            case RED,IRON,SAND -> -8;
            case BAY,RIVER,GRAIN -> -6;
            default -> -5;
        };
        int far=switch(m){
            case RED,IRON -> 10;
            case BAY,SAND,FIR -> 9;
            case RIVER,MAPLE,FROST -> 6;
            case GRAIN -> 8;
        };
        int width=switch(m){
            case MAPLE,RIVER -> 9;
            case IRON,GRAIN,FROST,SAND -> 8;
            default -> 7;
        };
        int d=min(v-near,far-v);
        if(d<0)return;
        boolean side=m==FortMasonry.BAY&&a>=10&&a<=13;
        boolean rib=d==0||v==0||v==near+3||v==far-3;
        boolean open=a<width||side;
        // Small side arcades through the customs gate divide cart and foot traffic.
        int drop=switch(m){
            case RED -> 4+a*a/7;
            case FIR -> 3+a+(a>4?2:0);
            case RIVER -> 7+max(0,a-4);
            case IRON -> 8+max(0,a-5)*2;
            case FROST -> 5+a;
            case BAY -> side?14+abs(2*a-23):5+(a*a+2)/6;
            case SAND -> 4+max(0,a-2)+(a>=6?2:0);
            case MAPLE -> 6+(a>=6?a-5:0);
            case GRAIN -> 7+(a*a+1)/9;
        };
        int g=f.ground(u,v);
        int top=min(h-2,max(g+(side?9:13),h-drop))+(rib?0:1);
        boolean plank=m.gallery()||m==FortMasonry.GRAIN;
        boolean court=m==FortMasonry.SAND&&v<6&&v>-6;
        if(!open){
            if(plank&&(d<2||v==0||a==width)){
                f.post(u,v,g+1,g+4,m.stone);f.post(u,v,g+5,h-1,m.post);
                f.b(u,g+4,v,m.carving);f.b(u,h-9,v,m.trim);
            }else if(court&&a==width)f.facing(u,v,g,h-2);
            else f.facing(u,v,g,h-1);
            if(!plank&&(d==0||a==width)){
                f.b(u,g+2,v,m.trim);f.b(u,h-11,v,m.trim);
                if(m==FortMasonry.IRON&&d==0)for(int j=6;j<=16;j+=5)f.b(u,h-j,v,POLISHED_BLACKSTONE_BRICKS);
            }
            if(d==2&&a==width){
                f.b(u,g+6,v,m.trim);f.b(u,g+5,v,SHROOMLIGHT);
            }
        }else{
            // The two screens of the desert court are separated by a
            // shallow inner vault. Wooden posts have visible knee braces.
            Block material=plank?m.boards:m.stone;
            if(court)top=h-3;
            f.post(u,v,top,h-1,material);
            if(rib){
                if(plank){
                    f.b(u,top,v,f.beam);f.b(u,top+1,v,f.beam);
                    if(a>=width-3)f.b(u,top-1,v,m.trim);
                }else{
                    f.post(u,v,top,top+1,m.trim);
                    if(a==0||m==FortMasonry.SAND&&a%3==0)f.b(u,top,v,m.carving);
                }
            }
            if(!side&&(v==far-1||m==FortMasonry.IRON&&v==near+1)){
                if(m==FortMasonry.RIVER||m==FortMasonry.MAPLE){
                    f.b(u,h-10,v,f.beam);
                    if(a==5)f.post(u,v,h-9,top-1,CHAIN);
                }else if(m!=FortMasonry.BAY){
                    int bottom=top-(m==FortMasonry.IRON?4:2);
                    f.post(u,v,bottom,top-1,m==FortMasonry.FROST?m.post:IRON_BARS);
                    if((a&1)==0)f.b(u,bottom-1,v,m==FortMasonry.FROST?SPRUCE_FENCE:IRON_BARS);
                }
            }
            if((side?a==11:a==4)&&(v==near+3||v==far-3))f.light(u,v,top-3,top-1);
            if(m==FortMasonry.SAND&&court&&a==7){
                if(abs(v)<=3)f.b(u,h-6+abs(v),v,m.trim);
                if(v==0)f.post(u,v,h-6,h-4,m.trim);
            }
        }
        f.b(u,h,v,m.trim);
        if(d==0)f.b(u,h+1,v,plank?m.boards:m.stone);
    }

    static void details(Fortifications f){
        switch(f.m){
            case RED -> courthouse(f);
            case RIVER -> lock(f);
            case FIR -> lancets(f);
            case IRON -> battery(f);
            case FROST -> timber(f);
            case BAY -> customs(f);
            case SAND -> screens(f);
            case MAPLE -> pagoda(f);
            case GRAIN -> granary(f);
        }
    }
    private static void banner(Fortifications f,int width,int k,int v){
        f.box(-width,k,v,width,k,v,f.m.post);
        for(int u=-width;u<=width;u++)for(int j=0;j<10-abs(u);j++)f.b(u,k-1-j,v,f.device(u,j));
    }
    private static void rib(Fortifications f,int u,int v,int bottom,int top){
        if(!f.hit(u,v,u,v))return;
        f.post(u,v,bottom,top,f.m.trim);
        f.b(u,bottom+2,v,f.m.carving);f.b(u,top-1,v,f.m.carving);
    }
    private static void clock(Fortifications f,int y,int v,int r){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)if(i*i+j*j<=r*r)
            f.b(i,y+j,v,i*i+j*j>=(r-1)*(r-1)?f.m.thread:
                    i==0&&j>=0||i==-j&&j<0?BLACKSTONE:CALCITE);
    }
    private static void courthouse(Fortifications f){
        int h=f.h,k=h+13+f.importance;
        for(int s:BOTH){
            int v=s>0?10:-8;
            f.box(-10,h+1,v,10,k,v,STONE_BRICKS);
            for(int u=-9;u<=9;u+=3){
                f.post(u,v,h+3,k-3,u%6==0?CALCITE:IRON_BARS);
                f.b(u,k-2,v,f.m.carving);
            }
            for(int i:BOTH){
                int u=9*i;
                f.box(u-1,f.ground(u,v)+1,v+s,u+1,k+2,v+s,f.m.stone);
                rib(f,u,v+2*s,f.ground(u,v),k+3);
                f.post(u,v+2*s,k+4,k+7,BRICKS);
                f.b(u,k+8,v+2*s,f.m.thread);
            }
            for(int u=-7;u<=7;u++){
                int y=h-3-abs(u)*abs(u)/7;
                f.post(u,v+s,y,y+1,abs(u)%2==1?BRICKS:CALCITE);
                f.b(u,k+1,v+s,f.m.trim);
            }
        }
        clock(f,h+7,11,5);
        f.box(-10,k,-8,10,k,10,f.m.boards);
        for(int u=-11;u<=11;u++){
            int y=k+2+(11-abs(u))*2/3;
            f.box(u,y-2,-10,u,y,12,f.m.tile);
            for(int v:new int[]{-8,10}){
                f.post(u,v,k+1,y+1,BRICKS);f.b(u,y+2,v,CALCITE);
                if(abs(u)<=4&&abs(u)%2==0)f.post(u,v,k+2,y-1,IRON_BARS);
            }
        }
        f.standard(0,1,k+9,1);
    }
    private static void lock(Fortifications f){
        int h=f.h;
        // Exposed counterweight wheels, axle and double chain.
        for(int s:BOTH){
            int x=s*10;
            f.box(x-1,f.ground(x,8),7,x+1,h+3,8,f.m.post);
            for(int u=-3;u<=3;u++)for(int y=-3;y<=3;y++){
                int ring=u*u+y*y;
                if(ring>=5&&ring<=12||u*y==0&&ring<=9)
                    f.b(x+u,h-7+y,9,ring==0?WAXED_COPPER_BLOCK:f.m.boards);
            }
            f.post(s*8,10,h-6,h+2,CHAIN);
            f.b(s*8,h+3,10,f.rafter);
            f.box(x-1,h+1,-6,x+1,h+10,-5,f.m.post);
        }
        f.box(-12,h+2,6,12,h+3,9,f.m.boards);
        f.box(-11,h+1,8,11,h+1,8,f.m.post);
        f.box(-8,h-3,7,8,h-3,7,f.m.post);
        for(int i=-12;i<=12;i+=3){
            f.post(i,6,h+1,h+8,f.m.post);
            f.post(i,-6,h+1,h+8,f.m.post);
            if(i%2==0)f.light(i,5,h+4,h+7);
        }
        for(int v=-7;v<=8;v++){
            int y=h+9+(7-abs(v))/3;
            f.box(-13,y-1,v,13,y,v,f.m.tile);
        }
        f.box(-9,h+7,-5,9,h+7,5,f.m.boards);
        banner(f,2,h+8,7);
    }
    private static void lancets(Fortifications f){
        int h=f.h,k=h+18+f.importance;
        for(int s:BOTH){
            int z=s>0?9:-5;
            for(int a=-10;a<=10;a++){
                int b=abs(a);
                int cap=k+10-b;
                f.post(a,z,h+1,cap,f.m.stone);f.b(a,cap+1,z,f.m.tile);
                if(b<=6&&b%3!=0)f.post(a,z,h+4,k+2-b,LIGHT_BLUE_STAINED_GLASS);
                if(b==0||b==3||b==6)rib(f,a,z+s,h+1,k+5-b);
                else f.b(a,k+3-b,z+s,f.m.trim);
                if(b<=7)for(int j=1;j<=3;j++){
                    int ht=h-4-b-(b>4?2:0)+j;
                    f.post(a,z+s*j,ht,ht+2,j==2?PRISMARINE_BRICKS:CALCITE);
                }
            }
            for(int i:BOTH){
                int a=i*8;
                for(int j=1;j<=4;j++)rib(f,a,z+j*s,f.ground(a,z)+1,k+6-j*4);
                f.post(a,z,k+3,k+9,QUARTZ_PILLAR);
                f.post(a,z,k+10,k+13,f.m.tile);f.b(a,k+14,z,GOLD_BLOCK);
            }
        }
        for(int a=-10;a<=10;a++){
            int cap=k+10-abs(a);
            f.box(a,cap-2,-5,a,cap,9,f.m.tile);
        }
        f.box(0,k+11,-5,0,k+11,9,WAXED_WEATHERED_COPPER);
    }
    private static void battery(Fortifications f){
        int h=f.h,k=h+7+f.importance;
        // Squat forward gun platform with three hooded openings.
        for(int s:BOTH){
            int v=s>0?10:-8;
            f.box(-12,h+1,v,12,k,v,f.m.field);
            for(int a=-7;a<=7;a+=7){
                f.box(a-1,h+3,v,a+1,h+5,v,IRON_BARS);
                f.box(a-2,h+6,v+s,a+2,h+7,v+s,POLISHED_BLACKSTONE_BRICKS);
            }
            for(int i:BOTH){
                int u=i*10,g=f.ground(u,v);
                for(int j=1;j<=3;j++){
                    f.box(u-1,g,v+j*s,u+1,k+1-j,v+j*s,f.m.stone);
                    for(int dy=5;dy<=15;dy+=5)f.box(u-1,h-dy,v+j*s,u+1,h-dy,v+j*s,WAXED_CUT_COPPER);
                }
                f.b(u,h-4,v+s*4,SHROOMLIGHT);f.b(u,h-5,v+s*4,f.inverted);
            }
        }
        f.box(-12,k,-8,12,k,10,f.m.stone);
        for(int u=-12;u<=12;u++){
            f.b(u,h-6,11,f.beam);
            for(int v:new int[]{-9,11})f.post(u,v,k,k+(floorMod(u,6)<3?3:1),f.m.trim);
        }
        banner(f,2,k+1,12);
        f.box(-2,k+2,11,2,k+2,12,f.m.post);
    }
    private static void timber(Fortifications f){
        int h=f.h,top=h+10+f.importance;
        for(int v:new int[]{-5,6}){
            for(int i=-10;i<=10;i+=5)f.post(i,v,h+1,top,f.m.post);
            f.box(-11,top-1,v,11,top,v,f.m.boards);
            f.box(-11,h+4,v,11,h+4,v,f.m.post);
            for(int i:BOTH)for(int j=1;j<=7;j++){
                int a=i*j;
                f.post(a,v+Integer.signum(v),h-j-3,h-j,f.m.post);
                f.b(a,h-j-2,v+2*Integer.signum(v),j%2==0?f.m.thread:f.m.cloth);
            }
        }
        for(int s:BOTH)for(int i=0;i<=12;i++){
            int y=top+12-i;
            f.box(s*i,y-2,-8,s*i,y,9,f.m.tile);
            for(int v:new int[]{-6,7}){
                f.post(s*i,v,top-1,y-2,f.m.boards);
                f.post(s*i,v,y-2,y,f.m.post);
                if(i<4)f.b(s*i,y+1,v,QUARTZ_BLOCK);
            }
        }
        for(int i=0;i<=5;i++){
            f.post(0,7+i,top+11+i,top+13+i,f.m.post);
            f.post(0,-6-i,top+11+i,top+13+i,f.m.post);
        }
        banner(f,2,h+7,7);
        f.box(-2,h+8,6,2,h+8,7,f.m.post);
    }
    private static void customs(Fortifications f){
        int h=f.h,k=h+10+f.importance;
        for(int z:new int[]{-6,9}){
            int s=Integer.signum(z);
            for(int a=-15;a<=15;a++){
                int x=abs(a);
                int ht=x<=7?h-5-x*x/6:h-14-abs(2*x-23);
                if(x<=7||x>=10&&x<=13)f.post(a,z+s,ht,ht+2,f.m.trim);
                if(floorMod(a+15,5)==0){
                    rib(f,a,z,h+1,k);
                    f.b(a,k+1,z,f.m.trim);
                }else{
                    int near=min(floorMod(a+15,5),floorMod(15-a,5));
                    f.post(a,z,k-near,k+1,f.m.trim);
                }
            }
            f.box(-15,k+2,z+s,15,k+2,z,f.m.tile);
            for(int a:new int[]{-14,-8,8,14})rib(f,a,z+s,f.ground(a,z),h+2);
        }
        f.box(-15,k+1,-6,15,k+1,9,f.m.boards);
        for(int v=-8;v<=11;v++){
            int y=k+2+(9-abs(v-2))/3;
            f.box(-16,y-1,v,16,y,v,f.m.tile);
        }
        for(int i=-1;i<=1;i++){
            f.b(i,h+4,9,f.beam);f.light(i,9,h+2,h+3);
        }
        f.standard(0,1,k+4,1);
    }
    private static void screens(Fortifications f){
        int h=f.h;
        for(int z:new int[]{-8,9}){
            int s=Integer.signum(z);
            for(int i=-13;i<=13;i++){
                int a=abs(i),top=h+7+(a<9?4:0);
                f.post(i,z,h+1,top,f.m.stone);
                if(a<9&&i%2==0)f.post(i,z,h+4,top-3,IRON_BARS);
                f.post(i,z+s,top-1,top,f.m.trim);
                if(a%3!=0)f.post(i,z,top+1,top+2,f.m.carving);
                if(a<=7){
                    int y=h-4-max(0,a-2)-(a>=6?2:0);
                    f.post(i,z+s,y,y+2,a%2==0?RED_SANDSTONE:SMOOTH_SANDSTONE);
                    f.b(i,y+3,z+s,WAXED_OXIDIZED_CUT_COPPER);
                }
            }
            for(int a:BOTH){
                f.box(a*8,h-7,z+s,a*10,h+10,z+3*s,f.m.trim);
                f.box(a*8,f.ground(a*8,z),z+s,a*10,h-7,z+3*s,f.m.stone);
                f.post(a*9,z+3*s,h-12,h+8,WAXED_OXIDIZED_CUT_COPPER);
            }
        }
        for(int i=-9;i<=9;i+=3){
            f.box(i,h+6,-8,i,h+6,9,f.m.post);
            if(i%2==0)f.box(i,h+7,-7,i+1,h+7,8,i==0?WHITE_WOOL:ORANGE_WOOL);
        }
    }
    private static void pagoda(Fortifications f){
        int h=f.h;
        for(int v:new int[]{-5,6}){
            for(int i=-12;i<=12;i+=4)f.post(i,v,h+1,h+10,f.m.post);
            f.box(-12,h+4,v,12,h+4,v,f.m.trim);
            for(int s:BOTH)for(int y=0;y<4;y++){
                f.box(9*s,h-8+y,v-y/2, (9-y)*s,h-8+y,v+y/2,f.m.trim);
            }
        }
        f.box(-12,h+7,-5,12,h+7,6,f.m.boards);
        for(int tier=0;tier<3;tier++){
            int width=14-3*tier,depth=8-tier;
            int y=h+9+tier*7;
            for(int u=-width;u<=width;u++)for(int v=-depth;v<=depth;v++){
                int a=abs(u),d=abs(v);
                int top=y+min(width-a,depth-d)/2+max(0,a+d-width-depth+3);
                if(a<=width-3&&d<=depth-3&&tier>0){
                    f.post(u,v,y-5,y,a==width-3||d==depth-3?(a%3==0?f.m.post:f.m.carving):f.m.boards);
                }
                f.post(u,v+1,top-1,top,top>y+2&&d>depth-3?f.m.trim:f.m.tile);
            }
        }
    }
    private static void granary(Fortifications f){
        int h=f.h,k=h+13+f.importance;
        for(int v:new int[]{-6,8}){
            int s=Integer.signum(v);
            f.box(-11,h+1,v,11,k,v,f.m.trim);
            for(int u=-10;u<=10;u++){
                int a=abs(u);
                if(a%5==0)f.post(u,v+s,h+1,k+2,f.m.post);
                if(a%5==2)f.post(u,v,h+4,k-2,GLASS);
                f.b(u,h+3,v+s,f.beam);f.b(u,k-1,v+s,f.beam);
                int roof=k+11-a;
                f.post(u,v,k+1,roof,f.m.boards);
                f.post(u,v+s,roof-1,roof,f.m.post);
            }
        }
        for(int i=-12;i<=12;i++){
            int roof=k+12-abs(i);
            f.box(i,roof-2,-8,i,roof,10,abs(i)%5==0?MUD_BRICKS:f.m.tile);
        }
        f.box(-1,k+4,9,1,k+5,15,f.m.post);
        f.post(0,15,k-7,k+3,CHAIN);
        f.box(-1,k-10,13,1,k-8,15,HAY_BLOCK);
        f.box(-1,k-9,13,1,k-9,15,STRIPPED_OAK_LOG);
    }
}
