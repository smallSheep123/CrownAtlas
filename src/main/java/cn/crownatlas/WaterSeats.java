package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Three palaces organised around water. Coordinates are local east, inland,
 * and height above the arrival paving. The Painter already faces the gate. */
abstract class WaterSeats {
    static final int[] BOTH={-1,1};
    private final Painter p;
    private final int x,y,z;
    final int left,right,front,back;
    final Block frame,light,accent,cloth;

    static void paint(Painter p,CityPlan city,int x,int y,int z){
        if(!p.intersects(x-52,z-127,x+54,z-47))return;
        switch(city.style){
            case RIVER -> new WaterSeatsRiver(p,x,y,z).build();
            case BAY -> new WaterSeatsBay(p,x,y,z).build();
            case SAND -> new WaterSeatsSand(p,x,y,z).build();
            default -> {}
        }
    }
    WaterSeats(Painter p,int x,int y,int z,int west,int south,int east,int north,
               Block frame,Block light,Block accent,Block cloth){
        this.p=p;this.x=x;this.y=y;this.z=z;
        left=max(west,p.x0-x);right=min(east,p.x0+15-x);
        front=max(south,z-p.z0-15);back=min(north,z-p.z0);
        this.frame=frame;this.light=light;this.accent=accent;this.cloth=cloth;
    }
    abstract void build();
    boolean hit(int u,int v,int a,int b){
        return left<=right&&front<=back&&u<=right&&v<=back&&a>=left&&b>=front;
    }
    boolean local(int u,int v){return u>=left&&u<=right&&v>=front&&v<=back;}
    void put(int u,int v,int h,Block block){if(local(u,v))p.set(x+u,y+h,z-v,block);}
    void put(int u,int v,int h,BlockState state){if(local(u,v))p.set(x+u,y+h,z-v,state);}
    void post(int u,int v,int lo,int hi,Block block){
        if(lo<=hi&&local(u,v))p.box(x+u,y+lo,z-v,x+u,y+hi,z-v,block);
    }
    void box(int u,int v,int lo,int a,int b,int hi,Block block){
        int l=max(left,min(u,a)),r=min(right,max(u,a)),f=max(front,min(v,b)),n=min(back,max(v,b));
        if(l<=r&&f<=n&&lo<=hi)p.box(x+l,y+lo,z-n,x+r,y+hi,z-f,block);
    }
    void floor(int u,int v,int a,int b,int h,Block block){box(u,v,h,a,b,h,block);}
    void rim(int u,int v,int a,int b,int lo,int hi,Block block){
        if(a<=u||b<=v+1){
            box(u,v,lo,a,b,hi,block);
            return;
        }
        box(u,v,lo,a,v,hi,block);box(u,b,lo,a,b,hi,block);
        box(u,v+1,lo,u,b-1,hi,block);box(a,v+1,lo,a,b-1,hi,block);
    }
    void lamp(int u,int v,int h,int support){
        if(!local(u,v))return;
        post(u,v,h+1,support-1,CHAIN);
        put(u,v,h,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
    void stairs(int u,int v,int h,Block b,Direction rise){
        if(local(u,v))put(u,v,h,b.defaultBlockState().setValue(HORIZONTAL_FACING,rise));
    }
    void ladder(int u,int v,int end){
        if(!local(u,v))return;
        post(u,v+1,1,end,frame);
        p.box(x+u,y+1,z-v,x+u,y+end,z-v,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH));
    }
    void pennant(int u,int v,int h,int sign){
        post(u,v,h,h+10,DARK_OAK_FENCE);
        put(u,v,h+11,accent);
        for(int i=1;i<=8;i++){
            int height=h+9-i/4;
            post(u+sign*i,v,height-4+max(0,i-5),height,i==2?light:cloth);
        }
    }
    // The sides of each arch are stepped on the intrados. The same moulding
    // can follow either wing of a gallery. Crown height is inclusive.
    void arcade(int u,int v,boolean alongU,int n,int pitch,int h,Block foot,Block cap){
        arcade(u,v,alongU,n,pitch,0,h,foot,cap);
    }
    void arcade(int u,int v,boolean alongU,int n,int pitch,int base,int h,Block foot,Block cap){
        for(int k=0;k<=n*pitch;k++){
            int a=u+(alongU?k:0),b=v+(alongU?0:k);
            if(!local(a,b))continue;
            int d=min(k%pitch,pitch-k%pitch);
            if(d==0){
                post(a,b,base+1,base+2,foot);
                post(a,b,base+3,h-6,frame);
                put(a,b,h-5,cap);
            }
            int spring=h-(d==0?4:d==1?3:d==2?1:0);
            post(a,b,spring,h,light);
            put(a,b,spring,d==pitch/2?accent:cap);
        }
    }
    void desk(int u,int v,int len,boolean books){
        floor(u,v,u+len-1,v+1,1,DARK_OAK_PLANKS);
        for(int i=0;i<len;i++){
            if(i%2==0)stairs(u+i,v-1,1,DARK_OAK_STAIRS,Direction.SOUTH);
            if(i%4==0)put(u+i,v,2,LANTERN);
            if(i%4==1)put(u+i,v+1,2,books?LECTERN:CAKE);
            if(i%4==3)put(u+i,v,2,FLOWER_POT);
        }
    }
    void bunk(int u,int v,Block bed){
        if(!hit(u-1,v-1,u+2,v+2))return;
        for(int i=0;i<2;i++){
            BlockState state=bed.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH);
            put(u+i,v,1,state.setValue(BED_PART,BedPart.FOOT));
            put(u+i,v+1,1,state.setValue(BED_PART,BedPart.HEAD));
        }
        for(int i=-1;i<=2;i+=3){
            post(u+i,v-1,1,4,DARK_OAK_FENCE);post(u+i,v+2,1,4,DARK_OAK_FENCE);
        }
        floor(u-1,v-1,u+2,v+2,5,cloth);
        floor(u-1,v-1,u+2,v-1,5,accent);
        box(u,v+2,1,u+1,v+2,2,frame);
    }
    void chair(int u,int v){
        for(int s:BOTH){
            post(u+s,v+1,1,6,frame);put(u+s,v+1,7,accent);
            put(u+s,v,1,frame);put(u+s,v,2,accent);
            post(u+4*s,v-2,1,2,frame);put(u+4*s,v-2,3,LANTERN);
        }
        put(u,v,1,cloth);post(u,v+1,1,5,cloth);
        put(u,v+1,6,accent);
    }
}
