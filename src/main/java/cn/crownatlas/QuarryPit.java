package cn.crownatlas;

import net.minecraft.core.BlockPos;
import static cn.crownatlas.QuarryPit.Part.*;

/** The cutting, both flights of steps, the slide and its one inventory share
 * a single terrain chunk. No separate quest/world/player claim to reconcile. */
final class QuarryPit {
    private QuarryPit(){}
    static final int X=12048,Z=11136,Y=80,TRACK=Z+12;
    static final BlockPos CART=new BlockPos(X+7,Y,TRACK), CASK=new BlockPos(X+2,Y+1,Z+5),
            PLATE=new BlockPos(X+9,Y+1,Z+13);
    static final int LAST=3;
    static BlockPos cart(int stage){return CART.west(2*stage);}
    static boolean contains(BlockPos p){
        return (p.getX()>>4)==(X>>4)&&(p.getZ()>>4)==(Z>>4)&&p.getY()>=Y-2&&p.getY()<=Y+9;
    }
    static boolean gate(BlockPos p){
        return p.getZ()==Z+6&&p.getX()>=X+2&&p.getX()<=X+4&&p.getY()>=Y&&p.getY()<Y+3;
    }
    static boolean truck(BlockPos p){
        return p.getZ()==TRACK&&p.getX()>=X+1&&p.getX()<=X+7&&(p.getX()&1)!=0&&
                (p.getY()==Y||p.getY()==Y+1);
    }
    static boolean behind(int stage,double x,double y,double z){
        double d=x-(CART.getX()+.5-2*stage);
        return stage>=0&&stage<LAST&&d>=.79&&d<=2.7&&Math.abs(y-Y)<=.2&&Math.abs(z-TRACK-.5)<=1.15;
    }

    enum Part {
        AIR, STONE, TREAD, HALF, WALL, TIMBER, BEAM, BRACE, ORE, SCRAP, LIGHT, LAMP, CHAIN,
        GATE, STOP, BED, RAIL, COPPER, LOAD, BENCH, HEARTH, WHEEL
    }
    interface Works {
        void put(int u,int y,int v,Part part);
        default void box(int u,int y,int v,int maxU,int maxY,int maxV,Part part){
            for(int x=u;x<=maxU;x++)for(int h=y;h<=maxY;h++)for(int z=v;z<=maxV;z++)put(x,h,z,part);
        }
    }
    // A mixed gate or more than one load is never a valid checkpoint.
    static int stage(java.util.function.Function<BlockPos,Part> at){
        int step=-1;
        for(int i=0;i<=6;i++){
            var pos=CART.west(i);
            var base=at.apply(pos);
            var top=at.apply(pos.above());
            if(base==COPPER&&top==LOAD){
                if(step>=0||(i&1)!=0)return -1;
                step=i/2;
            }else if(base!=RAIL||top!=AIR)return -1;
        }
        for(int u=2;u<=4;u++)for(int h=0;h<3;h++)
            if(at.apply(new BlockPos(X+u,Y+h,Z+6))!=(step==LAST?AIR:GATE))return -1;
        return step;
    }
    static void advance(Works w,int step){
        if(step<0||step>=LAST)throw new IllegalArgumentException("quarry stop "+step);
        int u=7-2*step;
        w.put(u,Y+1,12,AIR);w.put(u,Y,12,RAIL);
        w.put(u-2,Y,12,COPPER);w.put(u-2,Y+1,12,LOAD);
        if(step+1==LAST)w.box(2,Y,6,4,Y+2,6,AIR);
    }
    private static void step(Works w,int u,int v,int rise){
        int top=Y+rise/2;
        w.box(u,Y-1,v,u,top-1,v,STONE);
        w.put(u,top-1,v,TREAD);
        w.box(u,top,v,u,top+3,v,AIR);
        if((rise&1)==1)w.put(u,top,v,HALF);
    }
    /** Local u,v are east/south from the NW corner. y is the actual level. */
    static void paint(Works w){
        // Cut a three-high workshop underneath the existing hillside.
        w.box(0,Y-1,5,11,Y+3,14,STONE);
        w.box(1,Y,7,9,Y+2,13,AIR);
        for(int u=1;u<=9;u++)for(int v=7;v<=13;v++)
            if((u+v)%4==0)w.put(u,Y-1,v,TREAD);
        for(int u:new int[]{1,5,9})w.box(u,Y+3,7,u,Y+3,13,BRACE);
        for(int u:new int[]{1,5,9})for(int v:new int[]{6,14})w.box(u,Y,v,u,Y+2,v,TIMBER);

        // East intake. The last three stone treads remain open to daylight.
        for(int u=9;u<=15;u++){
            int h=Y+(u-9)/2;
            for(int v:new int[]{6,10})w.box(u,Y-1,v,u,h+2,v,u==11||u==14?TIMBER:WALL);
            for(int v=7;v<=9;v++)step(w,u,v,u-9);
            if(u<=12)w.box(u,h+3,6,u,h+3,10,u==11?BRACE:STONE);
            else w.box(u,h+3,6,u,Y+9,10,AIR);
        }
        w.box(14,Y+6,6,14,Y+6,10,BRACE);
        w.put(14,Y+5,6,TIMBER);w.put(14,Y+5,10,TIMBER);
        w.put(14,Y+7,6,LIGHT);w.put(14,Y+7,10,LIGHT);
        w.put(14,Y+5,8,LAMP);
        w.box(15,Y+3,6,15,Y+4,6,ORE);
        w.put(15,Y+5,6,LIGHT);
        w.box(15,Y+3,10,15,Y+5,10,AIR);
        w.put(12,Y+3,6,SCRAP);
        w.put(11,Y+2,10,ORE);

        // North escape and the sheltered, south-facing equipment niche.
        for(int v=0;v<=5;v++){
            int h=Y+(6-v)/2;
            for(int u:new int[]{2,5})w.box(u,Y-1,v,u,h+2,v,v==2?TIMBER:WALL);
            for(int u=3;u<=4;u++)step(w,u,v,6-v);
            if(v>=3)w.box(2,h+3,v,5,h+3,v,v==3?BEAM:STONE);
            else w.box(2,h+3,v,5,Y+9,v,AIR);
        }
        w.box(2,Y+5,2,5,Y+5,2,BEAM);
        w.put(2,Y+6,2,LIGHT);
        w.put(2,Y+1,5,AIR);w.put(2,Y+2,5,AIR);
        w.box(2,Y,6,4,Y+2,6,GATE);
        w.box(2,Y+3,6,4,Y+3,6,BEAM);
        w.put(1,Y+2,7,LAMP);w.put(5,Y+2,7,LAMP);
        w.put(1,Y+2,6,STOP);w.put(5,Y+2,6,STOP);

        // An old forge on the west wall, then the isolated counterweight track.
        w.put(1,Y,8,HEARTH);w.put(1,Y,9,BENCH);w.put(1,Y,10,WHEEL);
        w.put(0,Y+1,8,ORE);w.put(0,Y+1,9,SCRAP);
        w.put(0,Y,12,STOP);w.put(0,Y+1,12,STOP);
        w.box(0,Y+2,7,0,Y+2,12,CHAIN);
        w.put(3,Y+1,14,ORE);w.put(4,Y+1,14,SCRAP);
        w.put(2,Y+2,13,LAMP);w.put(8,Y+2,13,LAMP);
        w.box(1,Y-1,12,7,Y-1,12,BED);
        w.box(1,Y,12,6,Y,12,RAIL);
        w.put(7,Y,12,COPPER);w.put(7,Y+1,12,LOAD);
    }
}
