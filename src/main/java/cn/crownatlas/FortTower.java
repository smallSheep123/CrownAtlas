package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** A flank tower is drawn as a series of occupied cross sections. The
 * shell, firing room, wall passage and upper storeys are independent.
 * A blind side has a single watch keep instead of a breach in the wall. */
final class FortTower {
    private static int ring(FortMasonry m,int x,int z,int r){
        int a=abs(x),d=abs(z);
        return switch(m){
            case RED,FIR -> max(max(a,d),a+d-r/2);
            case FROST -> max(max(a,d),a+d-r+2);
            case BAY -> max(a,d);
            case MAPLE -> max(max(a,d),a+d-r+1);
            case RIVER -> max(a,max(-z,z-2));
            case IRON -> max(max(a,-z),z+max(0,a-1)/2-2);
            case SAND,GRAIN -> (int)floor(sqrt(a*a+d*d)+.5);
        };
    }
    private static int gallery(Fortifications f,int center,boolean blind){
        int side=center<0?-1:1;
        if(f.purpose==FortPurpose.MARKET){
            int levels=switch(f.m){
                case IRON -> 7;
                case FIR,GRAIN,FROST -> 11;
                case RIVER,MAPLE -> 14;
                default -> 16;
            };
            return f.h+levels+f.importance;
        }
        int base=blind?10:switch(f.m){
            case FIR -> 29;
            case RED -> 12;
            case IRON -> 8;
            case BAY -> side==1?28:8;
            case MAPLE -> 7;
            case RIVER -> side==1?8:17;
            case FROST -> 11;
            case SAND -> 18;
            case GRAIN -> side==1?17:10;
        };
        return f.h+base+(blind?0:f.importance);
    }
    static boolean flank(Fortifications f,int u,int v,int center,int r,boolean blind){
        var m=f.m;
        int x=u-center,a=abs(x),z=v-(blind?1:m==FortMasonry.IRON?3:2);
        int k=ring(m,x,z,r);
        if(k>r)return false;
        int g=f.ground(u,v),h=f.h,cap=gallery(f,center,blind);
        boolean edge=k==r,inside=k<=r-2,walk=abs(v)<=2;
        boolean forward=z>0&&abs(z)>=a;
        int front=switch(m){case RIVER -> r+2;case IRON -> r+2-max(0,a-1)/2;default -> r;};
        boolean slit=abs(z)>a?a==3||a==0:abs(z)==3;
        if(edge){
            f.facing(u,v,g,h);
            f.post(u,v,h-2,h,m.trim);
            f.b(u,h-13,v,m.carving);
        }else if(inside){
            f.post(u,v,g+1,h-17,m.stone);
            f.b(u,h-9,v,m.boards);f.b(u,h,v,m.stone);
        }else f.post(u,v,g+1,h,m.field);
        if(!inside&&slit){
            for(int low=h-14;low<h-3;low+=8){
                f.post(u,v,low,low+2,m==FortMasonry.FIR?LIGHT_BLUE_STAINED_GLASS:IRON_BARS);
                if(edge)f.b(u,low+3,v,m.carving);
            }
        }
        if(edge){
            if(m==FortMasonry.FROST){
                f.post(u,v,h-14,h,(u&1)==0?m.post:m.boards);
                f.b(u,h-11,v,m.trim);f.b(u,h-4,v,m.trim);
            }
            if(m==FortMasonry.MAPLE){
                f.post(u,v,h-12,h-3,(u+v)%4==0?m.post:m.carving);
            }
            if(m==FortMasonry.IRON){
                for(int j=3;j<20;j+=5)f.b(u,h-j,v,j==13?WAXED_CUT_COPPER:m.trim);
            }
            if(m==FortMasonry.SAND||m==FortMasonry.GRAIN){
                for(int j=4;j<=17;j+=9)f.b(u,h-j,v,m==FortMasonry.SAND?WAXED_CUT_COPPER:m.post);
            }
            if(forward&&a<=2&&z==front){
                f.b(u,h-4,v,f.beam);
                for(int j=0;j<10-a;j++)f.b(u,h-5-j,v,f.device(x,j));
            }
        }
        // The gallery has five clear files across the wall on both sides.
        if(edge){
            int start=walk?h+6:h+1;
            boolean open=m.gallery()||m==FortMasonry.BAY&&center<0;
            boolean support=a>=r-1&&abs(z)>=r-2||a==0||z==0||floorMod(a+abs(z),4)==0;
            if(open){
                if(!walk)f.b(u,h+1,v,m.boards);
                if(support)f.post(u,v,start,cap-1,m.post);
                for(int j=h+6;j<cap;j+=5)f.b(u,j,v,m.boards);
            }else{
                Block material=m==FortMasonry.FIR&&(a+abs(z))%3==0?m.trim:m.stone;
                f.post(u,v,start,cap-1,material);
                for(int j=h+2;j<cap-2;j+=8){
                    if(slit&&j>=start){
                        boolean light=m==FortMasonry.FIR||m==FortMasonry.BAY||m==FortMasonry.SAND;
                        f.post(u,v,j,j+3,light?LIGHT_BLUE_STAINED_GLASS:IRON_BARS);
                        f.b(u,j+4,v,m.carving);
                    }
                    if(j+5<cap)f.b(u,j+5,v,m.trim);
                }
            }
            f.b(u,cap-1,v,m.carving);
        }
        for(int j=h+8;j<cap-1;j+=8)if(!edge)f.b(u,j,v,m.boards);
        f.b(u,cap,v,edge?m.trim:m.boards);
        // A ladder on the inner side of the exposed rear wall links all
        // floors to the parade walk. The ladder never cuts the walking strip.
        if(x==0&&z==-r)f.post(u,v,h-16,cap,m.post);
        if(x==0&&z==1-r){
            for(int y=h-16;y<=cap;y++)f.b(u,y,v,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,f.out));
        }
        if(x==1&&z==0)f.light(u,v,h+6,min(cap,h+8)-1);
        return true;
    }
    private static void crenel(Fortifications f,int u,int v,int y,int a,int d){
        f.post(u,v,y+1,y+(floorMod(a+d,5)<3?3:1),f.m.stone);
        if(floorMod(a+d,5)<3)f.b(u,y+4,v,f.m.trim);
    }
    static void finish(Fortifications f,int center,int r,boolean blind){
        int base=gallery(f,center,blind);
        var m=f.m;
        int shift=blind?1:m==FortMasonry.IRON?3:2;
        int sign=center<0?-1:1;
        boolean beacon=m==FortMasonry.BAY&&center>0&&f.purpose!=FortPurpose.MARKET;
        boolean covered=m!=FortMasonry.IRON&&!(m==FortMasonry.BAY&&!beacon);
        for(int u=max(f.left,center-r);u<=min(f.right,center+r);u++)
            for(int v=f.lo;v<=f.hi;v++){
                int x=u-center,z=v-shift,a=abs(x),d=abs(z);
                int k=ring(m,x,z,r),in=r-k;
                if(in<0)continue;
                if(!covered){
                    if(k==r)crenel(f,u,v,base,a,d);
                    continue;
                }
                switch(m){
                    case RED -> {
                        int roof=base+5+in;
                        if(k==r){
                            f.b(u,base+1,v,m.stone);
                            if(a==0||d==0||a+d==r+r/2)f.post(u,v,base+2,base+5,m.post);
                        }
                        f.post(u,v,roof-1,roof+1,k%3==0?BRICKS:m.tile);
                    }
                    case RIVER -> {
                        int roof=base+6+min(r-a,r+1-abs(z-1))/2;
                        if(k==r){
                            if(a==r&&abs(z-1)>=r-1||a%5==0&&z!=0)f.post(u,v,base+1,base+5,m.post);
                            f.b(u,base+1,v,m.boards);
                        }
                        f.post(u,v,roof-1,roof,m.tile);
                    }
                    case FIR -> {
                        // Slender open bell cage, stepped stone ribs and a
                        // steep copper spire. Quarter points carry pinnacles.
                        int roof=base+10+in*3;
                        if(k==r){
                            if(a==0||d==0||a>=r-1||d>=r-1)f.post(u,v,base+1,base+9,
                                a==0||d==0||a+d==r+r/2?m.trim:LIGHT_BLUE_STAINED_GLASS);
                            f.b(u,base+1,v,m.trim);
                        }
                        f.post(u,v,roof-3,roof,a==0||d==0?WAXED_WEATHERED_COPPER:m.tile);
                        if(a+d==r+r/2&&max(a,d)==r)f.post(u,v,roof+1,roof+6,m.trim);
                    }
                    case FROST -> {
                        int y=base+4+(r-a)*3/2;
                        if(k==r)f.post(u,v,base+1,y-1,a%3==0?m.post:m.boards);
                        f.post(u,v,y-2,y,a==r?m.post:m.tile);
                        if(d==r&&a<=4)f.b(u,y+1,v,m.trim);
                    }
                    case SAND -> {
                        int radius=r-2;
                        if(k==r)f.post(u,v,base+1,base+((a+d)%3==1?3:1),m.trim);
                        int ds=a*a+d*d;
                        if(ds<=radius*radius){
                            int y=base+5+(int)sqrt(radius*radius-ds);
                            if(ds>=(radius-1)*(radius-1))f.post(u,v,base+1,base+4,m.carving);
                            f.post(u,v,base+5,y,a*d==0?WAXED_WEATHERED_CUT_COPPER:m.tile);
                        }
                    }
                    case MAPLE -> {
                        int y=base+4+in/2+(a+d>=2*r-2?2:0);
                        if(k==r)f.post(u,v,base+1,y-1,m.post);
                        f.post(u,v,y-2,y,m.tile);
                        int n=r-2-max(a,d);
                        if(n>=0){
                            int top=base+11+n/2+(a+d>=2*r-5?1:0);
                            if(n==1)f.post(u,v,y,top-1,m.trim);
                            f.post(u,v,top-2,top,m.tile);
                        }
                    }
                    case GRAIN -> {
                        if(k==r)f.post(u,v,base+1,base+3,(a+d)%3==0?m.post:m.boards);
                        int y=base+4+in+min(3,in);
                        f.post(u,v,y-2,y,a*d==0||in%3==0?YELLOW_TERRACOTTA:m.tile);
                    }
                    case BAY -> {
                        if(k==r)f.b(u,base+1,v,m.trim);
                        int radius=r-2,l=max(a,d);
                        if(l<=radius){
                            if(l==radius)f.post(u,v,base+1,base+8,a==d?m.post:LIGHT_BLUE_STAINED_GLASS);
                            if(l<=1)f.post(u,v,base+1,base+8,SEA_LANTERN);
                            int y=base+9+(radius-l);
                            f.post(u,v,y-1,y,m.tile);
                        }
                    }
                    default -> throw new AssertionError(m);
                }
            }
        // Pennant height is analytic; neighbouring chunks do not have to
        // encounter the roof apex in their own loop.
        int cap=base+switch(m){
            case RED -> r+6;case FIR -> 10+r*3;case IRON -> 0;
            case GRAIN -> r+7;case FROST -> 4+r*3/2;case BAY -> beacon?7+r:0;
            case MAPLE -> 11+(r-2)/2;case SAND -> r+3;case RIVER -> 6+r/2;
        };
        if(m==FortMasonry.IRON){
            for(int s:new int[]{-1,1}){
                int x=center+s*4,z=shift+2,h=base+(s==sign?14:9);
                f.box(x-1,base+1,z-1,x+1,h,z+1,BRICKS);
                f.box(x-2,h-1,z-2,x+2,h-1,z+2,POLISHED_BLACKSTONE_BRICKS);
                f.b(x,h,z,AIR);
            }
        }
        if(m==FortMasonry.BAY&&beacon){
            f.post(center,shift,cap+1,cap+4,GOLD_BLOCK);
        }else if(m==FortMasonry.FIR){
            f.post(center,shift,cap+1,cap+5,m.thread);
        }else f.standard(center,shift,cap,sign);
    }
}
