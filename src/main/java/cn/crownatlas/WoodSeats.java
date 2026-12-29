package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** U increases east, V north. Height 0 is the finished paving, not the
 * occupant's feet. The caller supplies a view rotated into the court. */
class WoodSeats {
    static final int[] SIGNS={-1,1};
    final Painter p;
    final int x,y,z,u0,u1,v0,v1;
    WoodSeats(Painter p,int x,int y,int z,int west,int east,int south,int north){
        this.p=p;this.x=x;this.y=y;this.z=z;
        u0=max(west,p.x0-x); u1=min(east,p.x0+15-x);
        v0=max(south,z-p.z0-15); v1=min(north,z-p.z0);
    }
    static void paint(Painter p,CityPlan city,int x,int y,int z){
        switch(city.style){
            case FIR -> new WoodSeatsFir(p,x,y,z).build();
            case MAPLE -> new WoodSeatsMaple(p,x,y,z).build();
            case GRAIN -> new WoodSeatsGrain(p,x,y,z).build();
            default -> throw new IllegalArgumentException("Unsupported court "+city.style);
        }
    }
    final boolean hit(int west,int south,int east,int north){
        return west<=u1&&east>=u0&&south<=v1&&north>=v0;
    }
    final boolean here(int u,int v){return u>=u0&&u<=u1&&v>=v0&&v<=v1;}
    final void put(int u,int v,int h,Block b){
        if(here(u,v))p.set(x+u,y+h,z-v,b);
    }
    final void put(int u,int v,int h,BlockState b){
        if(here(u,v))p.set(x+u,y+h,z-v,b);
    }
    final void box(int a,int b,int c,int d,int lo,int hi,Block block){
        int west=max(u0,min(a,c)),east=min(u1,max(a,c)),south=max(v0,min(b,d)),north=min(v1,max(b,d));
        if(west<=east&&south<=north&&lo<=hi)p.box(x+west,y+lo,z-north,x+east,y+hi,z-south,block);
    }
    final void post(int u,int v,int lo,int hi,Block block){
        if(here(u,v)&&lo<=hi)p.box(x+u,y+lo,z-v,x+u,y+hi,z-v,block);
    }
    final void floor(int a,int b,int c,int d,int h,Block block){box(a,b,c,d,h,h,block);}
    final void trim(int a,int b,int c,int d,int lo,int hi,Block block){
        box(a,b,a,d,lo,hi,block);box(c,b,c,d,lo,hi,block);
        box(a,b,c,b,lo,hi,block);box(a,d,c,d,lo,hi,block);
    }
    final void step(int u,int v,int h,Block b,Direction dir){
        if(here(u,v))put(u,v,h,b.defaultBlockState().setValue(HORIZONTAL_FACING,dir));
    }
    final void hang(int u,int v,int light,int beam){
        if(!here(u,v))return;
        post(u,v,light+1,beam-1,CHAIN);
        put(u,v,light,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
    final void bed(int u,int v,Block colour){
        var b=colour.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH);
        put(u,v,1,b.setValue(BED_PART,BedPart.HEAD));
        put(u,v-1,1,b.setValue(BED_PART,BedPart.FOOT));
    }
    final void candle(int u,int v,int h){
        if(here(u,v))put(u,v,h,CANDLE.defaultBlockState().setValue(CANDLES,3).setValue(LIT,true));
    }
    final void fabric(int u,int v,int lo,int hi,Block cloth){
        box(u-1,v,u+1,v,lo+1,hi,cloth);post(u,v,lo,hi,cloth);
        put(u,v,hi-2,GOLD_BLOCK);floor(u-1,v,u+1,v,hi+1,DARK_OAK_PLANKS);
    }
    final void staff(int u,int v,int h,int size,Block colour){
        post(u,v,h,h+size+2,DARK_OAK_FENCE);put(u,v,h+size+3,GOLD_BLOCK);
        for(int i=1;i<=size;i++){
            int top=h+size+1-i/4;
            post(u+i,v,top-max(0,(size-i)/2),top+(i%4==0?1:0),colour);
        }
    }
}
