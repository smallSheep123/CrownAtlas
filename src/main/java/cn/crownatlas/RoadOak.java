package cn.crownatlas;

import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.Blocks.*;

/** Oak on the wooded side of a road clearing. +u points towards the road,
 * +v runs along it. Every intersecting chunk rebuilds the same local frame.
 * The trunk stands five or more blocks back from the edge of the road. */
final class RoadOak {
    static final int RADIUS=6;

    static void paint(Painter p,int x,int y,int z,int dir,int seed){
        if(p.intersects(x-RADIUS,z-RADIUS,x+RADIUS,z+RADIUS))
            new RoadOak(p,x,y,z,dir,seed).grow();
    }

    private final Painter p;
    private final int x,y,z,dx,dz,side,seed;
    private final BlockState bark=OAK_WOOD.defaultBlockState();
    private final BlockState leaf=Woodland.leaves(OAK_LEAVES);

    private RoadOak(Painter p,int x,int y,int z,int dir,int seed){
        this.p=p;this.x=x;this.y=y;this.z=z;
        dx=Routes.DX[dir];dz=Routes.DZ[dir];
        this.seed=Relief.hash(seed,x,z);
        side=(this.seed&1)==0?1:-1;
    }
    private int east(int u,int v){return x+u*dx-v*dz*side;}
    private int south(int u,int v){return z+u*dz+v*dx*side;}

    private void grow(){
        int lift=(seed>>1)&1,lean=(seed>>2)&1;
        // A flared base tapers into two uneven stems. The old lower fork
        // reaches away from the road; its short broken spur is left bare.
        foot(0,0,8+lift);
        foot(-1,0,5);
        foot(-2,0,1);
        foot(0,1,2);
        foot(-1,-1,2);
        foot(0,-1,1);
        arm(-2,4,0,-2,-1);
        rise(-2,5,0,7);
        arm(-3,6,0,-3,1);
        rise(-3,7,1,8);
        arm(-3,8,1,-4,1);
        rise(-4,9,1,9+lean);
        arm(-2,7,-1,-2,-2);
        rise(-2,8,-2,10);

        // On the long side a low elbow turns up into two separate sprays.
        arm(0,5,1,0,2);
        rise(0,6,2,7);
        arm(0,7,3,-1,3);
        rise(-1,8,3,9-lean);
        arm(-1,8,3,-1,4);
        arm(1,7,2,2,2);
        rise(2,8,2,8+lean);
        arm(2,8+lean,2,2,3);

        // Keep all wood facing the track at least seven blocks high.
        arm(1,7+lift,0,2,0);
        rise(2,8+lift,0,8+lift);
        arm(3,8+lift,0,4,0);
        rise(4,9+lift,0,9+lift);
        arm(3,8+lift,0,3,-1);
        rise(3,9+lift,-1,10+lift);
        arm(0,7,-1,0,-2);
        rise(0,8,-2,9);
        arm(0,9,-3,0,-4);
        arm(1,9,-3,2,-3);
        rise(2,10,-3,10+lean);

        // The leader wanders off centre instead of ending in a cone.
        arm(-1,8+lift,0,-1,1);
        rise(-1,9+lift,1,11);
        arm(0,11,1,1,1);
        rise(1,12,1,12+lean);

        tuft(-4,9+lean,1);
        tuft(-2,11,-2);
        tuft(-1,8+lift,4);
        tuft(2,10+lean,3);
        tuft(4,9+lift,0);
        tuft(2,11+lift,-2);
        tuft(0,10+lean,-4);
        tuft(-1,11,1);
        tuft(1,12+lean,1);
    }

    private void foot(int u,int v,int top){
        int a=east(u,v),b=south(u,v);
        if(!p.intersects(a,b,a,b))return;
        var c=p.cell(a,b);
        if(c.water()||c.reserved()||c.span()||c.spur()||c.quay()||c.road())return;
        int h=c.y()+1;
        if(h>y+top||Math.abs(c.y()-y)>1)return;
        p.box(a,h,b,a,y+top,b,u==0&&v==0?OAK_LOG.defaultBlockState():bark);
        if(u==0&&v==0)p.set(a,y+top,b,bark);
    }
    private void rise(int u,int h,int v,int end){
        int a=east(u,v),b=south(u,v);
        p.box(a,y+h,b,a,y+end,b,bark);
    }
    private void arm(int u,int h,int v,int endU,int endV){
        boolean alongU=u!=endU;
        Axis axis=(dx!=0)==alongU?Axis.X:Axis.Z;
        p.box(east(u,v),y+h,south(u,v),east(endU,endV),y+h,south(endU,endV),
                bark.setValue(RotatedPillarBlock.AXIS,axis));
    }

    // Overlapping lobes keep daylight below the major forks. Each lobe has
    // a solid heart and a ragged rim. Never replace a limb or another tree.
    private void tuft(int a,int h,int b){
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int u=a+i,v=b+j,r=i*i+j*j;
            if(r>5||u*u+v*v>RADIUS*RADIUS)continue;
            int xx=east(u,v),zz=south(u,v);
            if(!p.intersects(xx,zz,xx,zz))continue;
            int q=Relief.hash(seed+h,u,v);
            if(r==5&&q%3!=0)continue;
            int down=r==0?2:r<5?1:0,up=r<=1?2:r==2?1:0;
            if(up>0&&r>0&&q%3==0)up--;
            if(r>0&&q%7==0)down++;
            for(int k=Math.max(7,h-down);k<=h+up;k++)
                if(p.localState(xx,y+k,zz).isAir())p.set(xx,y+k,zz,leaf);
        }
    }
}
