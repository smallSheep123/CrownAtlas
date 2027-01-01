package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.DeltaLanding.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Follow the bends of the approach without jumping. Inspect the loaded
 * blocks underfoot, including the last step onto the existing highway. */
final class AtlasSmokeDeltaWalk {
    private record Stop(int x,int z){}
    private static final Stop[] FERRY={new Stop(FERRY_X,FERRY_Z),new Stop(FERRY_ROOT+2,FERRY_Z),
            new Stop(5506,10574),new Stop(5509,10552),new Stop(5517,10531),new Stop(5545,10501),
            new Stop(5569,10476),new Stop(5580,10446),new Stop(5585,10416),new Stop(FORK_X,FORK_Z),
            new Stop(FORK_X,FORK_Z-1)};
    private static final Stop[] CAPE={new Stop(CAPE_X,CAPE_Z),new Stop(LOOKOUT,CAPE_Z)};
    private final boolean cape,back;
    private final Stop[] steps;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int next=1;
    private volatile boolean arrived,done;
    private double distance;
    private Vec3 previous;

    AtlasSmokeDeltaWalk(boolean cape,boolean back){
        this.cape=cape;this.back=back;steps=cape?CAPE:FERRY;
    }
    private Stop at(int i){return steps[back?steps.length-1-i:i];}
    private static int height(int x,int z){
        if(deck(x,z))return 2*Y;
        if(z==FORK_Z-1&&abs(x-FORK_X)<=1){
            var c=Atlas.at(x,z);
            return c.road()&&!c.span()&&c.route()==Routes.KING?2*c.y()+2+(c.step()?1:0):0;
        }
        return tread(x,z);
    }
    void sample(ServerPlayer p){
        if(done)return;
        var pos=p.position();
        if(previous==null)check(hypot(pos.x-at(0).x-.5,pos.z-at(0).z-.5)<.7,"wrong footpath start");
        else distance+=pos.subtract(previous).horizontalDistance();
        previous=pos;
        int x=p.getBlockX(),z=p.getBlockZ(),h=height(x,z);
        var l=p.serverLevel();
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        check(h>0&&abs(pos.y-h*.5)<.81&&chunk!=null,"off estuary path "+pos+" h="+h);
        var floor=new BlockPos(x,(h-1)/2,z);
        var b=chunk.getBlockState(floor);
        boolean surface=z==FORK_Z-1?!b.getCollisionShape(l,floor).isEmpty():
                deck(x,z)?b.is(OAK_PLANKS)||b.is(SPRUCE_PLANKS):
                (h&1)!=0?b.is(cape?SMOOTH_SANDSTONE_SLAB:MUD_BRICK_SLAB):
                cape?b.is(CUT_SANDSTONE)||b.is(SMOOTH_SANDSTONE):b.is(PACKED_MUD)||b.is(COARSE_DIRT);
        check(surface&&chunk.getBlockState(floor.above()).isAir()&&chunk.getBlockState(floor.above(2)).isAir(),
                "missing estuary tread "+floor+" "+b);
        var end=at(steps.length-1);
        if(!arrived||!p.onGround()||hypot(pos.x-end.x-.5,pos.z-end.z-.5)>.6)return;
        check(distance>(cape?87:255)&&distance<(cape?91:290),"wrong walking distance "+distance);
        log("DELTA_WALK to="+(cape?(back?"CAPE":"LOOKOUT"):back?"FERRY":"KING")+" metres="+distance+" feet="+pos);
        done=true;
    }
    boolean drive(Minecraft mc){
        if(done)return true;
        var a=at(next);
        if(walk.go(mc,a.x+.5,a.z+.5,.29)&&mc.player.onGround()){
            if(next==steps.length-1)arrived=true;
            else next++;
        }
        return false;
    }
    public static void main(String[] args){
        for(var lane:new AtlasSmokeDeltaWalk[]{new AtlasSmokeDeltaWalk(false,false),
                new AtlasSmokeDeltaWalk(false,true),new AtlasSmokeDeltaWalk(true,false)}){
            double metres=0;int points=0;
            for(int k=1;k<lane.steps.length;k++){
                var a=lane.at(k-1);var b=lane.at(k);
                double d=hypot(a.x-b.x,a.z-b.z);metres+=d;
                int last=height(a.x,a.z),n=(int)ceil(d*12);
                for(int j=0;j<=n;j++){
                    int x=(int)floor(a.x+.5+(b.x-a.x)*(j/(double)n));
                    int z=(int)floor(a.z+.5+(b.z-a.z)*(j/(double)n));
                    int h=height(x,z);
                    if(h<=0||abs(last-h)>1)throw new AssertionError("discontinuous walk "+x+","+z);
                    last=h;points++;
                }
            }
            System.out.println("QA_DELTA_WALK cape="+lane.cape+" back="+lane.back+" points="+points+" metres="+metres);
        }
    }
}
