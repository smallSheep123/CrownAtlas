package cn.crownatlas;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SpindleLanding.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A separate instance for each dry leg. The caller gets the passenger
 * over the rail and only starts this helper once standing on the jetty.
 * The reverse starts on the highway and stops before the rail. */
final class AtlasSmokeSpindleWalk {
    private record Mark(int x,int z){}
    private static final Mark[] ROUTE={
        new Mark(FORK_X,8269),new Mark(FORK_X,FORK_Z),new Mark(5345,8294),
        new Mark(5347,8317),new Mark(5343,8346),new Mark(5350,8373),
        new Mark(5353,8408),new Mark(5350,8435),new Mark(5357,8467),
        new Mark(5364,8491),new Mark(5367,8510),new Mark(ROOT,Z),new Mark(X,Z)
    };
    private static final int LAST=ROUTE.length-1;
    private static final Mark DOCK_POST=new Mark(ROOT+1,Z);
    private static final int[] POSTS={8276,8353,8441,8513};
    private final boolean toPier;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile boolean arrived,confirmed;
    private int point=1,age;
    private int signs,seen;
    private Vec3 previous;
    private double metres;
    AtlasSmokeSpindleWalk(boolean toPier){this.toPier=toPier;}
    private Mark at(int n){return ROUTE[toPier?n:LAST-n];}
    private static double distance(Vec3 pos,Mark m){return hypot(pos.x-m.x-.5,pos.z-m.z-.5);}

    // Loaded sign entities, not a check that a string exists in a resource.
    private void notice(ServerPlayer p,int x,int y,int z,Direction side,String...keys){
        var l=p.serverLevel();var a=new BlockPos(x,y,z);
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null||!(chunk.getBlockEntity(a,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity sign))
            throw new IllegalStateException("no spindle wayboard "+a);
        var state=chunk.getBlockState(a);var data=sign.saveWithoutMetadata();
        check(state.is(SPRUCE_WALL_SIGN)&&state.getValue(HORIZONTAL_FACING)==side&&sign.isWaxed()&&
                data.getCompound("ForgeData").getLong("crownatlas:spindle_landing_v1")==a.asLong(),"unsealed "+a);
        var panel=data.getCompound("front_text").getList("messages",Tag.TAG_STRING).toString();
        for(var key:keys)check(panel.contains("journey.crownatlas.spindle_landing."+key),"wrong board "+key+" at "+a);
        signs++;
    }
    private void inspect(ServerPlayer p){
        if((seen&16)==0&&distance(p.position(),DOCK_POST)<=4){
            check(SpindleLanding.ready(p.serverLevel()),"missing Spindle pier");
            notice(p,ROOT+1,Y+1,Z+2,Direction.WEST,"pier","vineyard");
            seen|=16;
        }
        for(int k=0;k<POSTS.length;k++){
            int z=POSTS[k];
            if((seen&1<<k)!=0||abs(p.getZ()-z-.5)>3)continue;
            int x=centre(z)+3,y=tread(centre(z),z)/2+1;
            notice(p,x,y,z-1,Direction.NORTH,"slope","pier");
            notice(p,x,y,z+1,Direction.SOUTH,"city");
            seen|=1<<k;
        }
    }
    private static int height(int x,int z){
        if(deck(x,z))return 2*Y;
        if(z>=FORK_Z)return tread(x,z);
        if(z<8268||abs(x-FORK_X)>1)return 0;
        var c=Atlas.at(x,z);
        return c.road()&&c.route()==Routes.KING?2*c.y()+2+(c.step()?1:0):0;
    }
    void sample(ServerPlayer p){
        if(confirmed)return;
        var pos=p.position();
        if(previous==null)check(distance(pos,at(0))<1,"wrong Spindle walk start "+pos);
        else{
            double d=pos.subtract(previous).horizontalDistance();
            check(d<1.1&&abs(pos.y-previous.y)<1.1,"skipped a road step "+previous+" -> "+pos);
            metres+=d;
        }
        previous=pos;
        int x=p.getBlockX(),z=p.getBlockZ(),h=height(x,z);
        check(h>0&&abs(pos.y-h*.5)<.81&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&
                !p.isInWaterOrBubble()&&!p.getAbilities().flying,"off Spindle trail "+pos+" half="+h);
        if(z>=FORK_Z){
            var l=p.serverLevel();
            var c=l.getChunkSource().getChunkNow(x>>4,z>>4);
            check(c!=null,"unloaded trail");
            var floor=new BlockPos(x,(h-1)/2,z);
            var state=c.getBlockState(floor);
            boolean surface=deck(x,z)?state.is(OAK_PLANKS)||state.is(SPRUCE_PLANKS):
                    (h&1)!=0?state.is(z<8435?MUD_BRICK_SLAB:SMOOTH_SANDSTONE_SLAB):
                    z<8435?state.is(PACKED_MUD)||state.is(COARSE_DIRT):
                            state.is(CUT_SANDSTONE)||state.is(SMOOTH_SANDSTONE);
            check(surface&&c.getBlockState(floor.above()).isAir()&&c.getBlockState(floor.above(2)).isAir(),
                    "unexpected Spindle tread "+floor+" "+state);
        }
        inspect(p);
        if(!arrived||!p.onGround()||distance(pos,at(LAST))>.7)return;
        check(signs==9&&seen==31&&metres>273&&metres<320,"incomplete Spindle walk "+signs+" / "+metres);
        log(String.format(Locale.ROOT,"SPINDLE_WALK_OK toPier=%s signs=9 metres=%.2f feet=%s",toPier,metres,pos));
        confirmed=true;
    }
    boolean drive(Minecraft mc){
        walk.stop(mc);
        mc.options.keyJump.setDown(false);
        if(confirmed)return true;
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null||mc.screen!=null)return false;
        if(++age>2900)throw new IllegalStateException("Spindle walk timeout "+point+" "+mc.player.position());
        var m=at(point);
        if(walk.go(mc,m.x+.5,m.z+.5,.30)&&mc.player.onGround()){
            if(point==LAST)arrived=true;
            else point++;
        }
        return false;
    }

    public static void main(String...args){
        double distance=0;int points=0;
        for(int i=1;i<ROUTE.length;i++){
            var a=ROUTE[i-1];var b=ROUTE[i];
            double d=hypot(a.x-b.x,a.z-b.z);
            distance+=d;
            int n=(int)ceil(8*d),prev=height(a.x,a.z);
            for(int k=0;k<=n;k++){
                double t=k/(double)n;
                int x=(int)floor(a.x+.5+t*(b.x-a.x)),z=(int)floor(a.z+.5+t*(b.z-a.z));
                int h=height(x,z);
                if(h==0||abs(h-prev)>1)throw new AssertionError("bad Spindle step "+x+","+z+" "+h);
                prev=h;points++;
            }
        }
        System.out.printf(Locale.ROOT,"SPINDLE_WALK_PLAN points=%d metres=%.2f steps=%d signs=%d%n",
                points,distance,LAST,2*POSTS.length+1);
    }
}
