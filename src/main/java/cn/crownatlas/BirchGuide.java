package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CompanionWire.msg;
import static net.minecraft.world.level.block.Blocks.*;

/** Local knowledge, not a quest. A travelling companion only knows the
 * next leg of this footpath. All cues read the player's actual world. */
final class BirchGuide {
    static final BlockPos LAMP=new BlockPos(71,103,-566), TABLE=new BlockPos(72,102,-570);
    private boolean arrived,mentioned,offered;
    private BlockPos pointing;
    private long until;

    // Use the very same posts that WildReach draws. Keep terrain queries
    // out of class initialisation until a visitor actually reaches the path.
    private static final class Path {
        static final BlockPos[] POSTS=WildReach.TRAIL.stream()
                .map(b->new BlockPos(b.x(),Atlas.at(b.x(),b.z()).y()+2,b.z())).toArray(BlockPos[]::new);
    }
    static boolean near(Vec3 p){
        return p.x>=-12&&p.x<=78&&p.z>=-575&&p.z<=-471&&p.y>=86&&p.y<=112;
    }

    /** Project onto the nearest part of the winding trail, rather than
     * just pointing at the endpoint or the nearest post behind a walker. */
    static BlockPos next(Vec3 p){
        if(!near(p)||inside(p))return null;
        var marks=Path.POSTS;
        BlockPos choice=null;
        double best=Double.POSITIVE_INFINITY;
        for(int i=0;i<marks.length;i++){
            var a=marks[i];var b=i==marks.length-1?LAMP:marks[i+1];
            double dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ();
            double x=p.x-a.getX()-.5,z=p.z-a.getZ()-.5;
            double t=Mth.clamp((x*dx+z*dz)/(dx*dx+dz*dz),0,1);
            double d=Math.hypot(x-t*dx,z-t*dz);
            if(d>=best||d>(i==0&&t==0?14:7))continue;
            if(Math.abs((p.y+1.5)-Mth.lerp(t,a.getY()+.5,b.getY()+.5))>4)continue;
            best=d;
            choice=i==0&&t==0&&d>4.5?a:
                    Math.hypot(x-dx,z-dz)>4.5?b:(i+2<marks.length?marks[i+2]:LAMP);
        }
        if(choice==null)return null;
        double range=horizontal(p,choice);
        return range<=21&&(!choice.equals(LAMP)||range>3)?choice:null;
    }
    private static double horizontal(Vec3 p,BlockPos at){
        return Math.hypot(at.getX()+.5-p.x,at.getZ()+.5-p.z);
    }
    static Component bearing(Vec3 p,BlockPos at){
        var dir=CompanionBearing.octant(at.getX()+.5-p.x,at.getZ()+.5-p.z);
        return msg(at.equals(LAMP)?"trail.roof":"trail.cloth",msg(dir),Math.round(horizontal(p,at)));
    }
    private static boolean there(ServerLevel l,BlockPos at){
        var chunk=l.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        if(chunk==null)return false;
        if(at.equals(LAMP))return chunk.getBlockState(at).is(LANTERN)&&chunk.getBlockState(at.above(2)).is(ORANGE_WOOL);
        if(at.equals(TABLE))return chunk.getBlockState(at).is(CAKE)&&chunk.getBlockState(at.below().north()).is(CRAFTING_TABLE);
        return chunk.getBlockState(at).is(ORANGE_WOOL)&&chunk.getBlockState(at.below()).is(MOSSY_COBBLESTONE);
    }
    private static boolean together(ServerPlayer p,Wayfarer w){
        return w!=null&&!w.busy()&&w.isAlive()&&w.level()==p.level()&&p.distanceToSqr(w)<=25&&
                p.onGround()&&!p.isPassenger()&&!p.isSleeping()&&!p.isInWaterOrBubble()&&
                !w.isInWaterOrBubble()&&w.onGround()&&p.hurtTime==0&&p.hasLineOfSight(w);
    }
    private void point(ServerPlayer p,BlockPos to){
        pointing=to;
        until=p.serverLevel().getGameTime()+80;
    }

    /** At most two spontaneous lines per outing. Further directions require
     * an explicit party-key request, never a marker or a minimap reveal. */
    void pass(ServerPlayer p,Wayfarer w){
        if((mentioned&&offered)||p.tickCount%5!=0)return;
        var here=p.position();
        // Loading back into the lodge or right at the turning is not a
        // fresh approach. A partial cake may still be edible after login.
        if(!arrived){
            arrived=true;
            offered=inside(here);
            mentioned=near(here)&&horizontal(here,Path.POSTS[0])<13;
        }
        if(!near(here))return;
        var l=p.serverLevel();
        if(!mentioned&&horizontal(here,Path.POSTS[0])<13&&Atlas.at(p.getBlockX(),p.getBlockZ()).road()&&
                together(p,w)&&there(l,Path.POSTS[0])){
            mentioned=true;
            point(p,Path.POSTS[0]);
            tell(p,msg("trail.turn",Component.keybind("journey.crownatlas.roadJob.key")));
        }else if(!offered&&inside(here)&&p.canEat(false)&&together(p,w)&&there(l,TABLE)){
            offered=true;
            point(p,TABLE);
            tell(p,msg("trail.meal"));
        }
    }
    private static void tell(ServerPlayer p,Component words){
        p.sendSystemMessage(Component.translatable("chat.type.text",msg("name"),words));
    }
    static boolean inside(Vec3 p){
        return p.x>=70&&p.x<73&&p.z<=-566&&p.z>=-572&&p.y>=101&&p.y<102;
    }
    Component ask(ServerPlayer p,Wayfarer w){
        if(!near(p.position())||!together(p,w))return null;
        var mark=BirchCache.trace(p,w);
        if(mark!=null){
            point(p,mark);
            return msg(mark.equals(BirchCache.CASK)?"trail.cache":"trail.wood");
        }
        var at=next(p.position());
        if(at==null||!there(p.serverLevel(),at))return null;
        point(p,at);
        return bearing(p.position(),at);
    }
    void clear(){pointing=null;}
    boolean gesture(ServerPlayer p,Wayfarer w){
        if(pointing==null)return false;
        if(p.serverLevel().getGameTime()>=until||p.distanceToSqr(w)>25||!near(p.position())){
            clear();return false;
        }
        BirchCache.chips(p,w,pointing,until-p.serverLevel().getGameTime());
        double dx=pointing.getX()+.5-w.getX(),dz=pointing.getZ()+.5-w.getZ();
        float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
        w.setYRot(Mth.approachDegrees(w.getYRot(),yaw,18));
        w.setYHeadRot(w.getYRot());w.setYBodyRot(w.getYRot());
        w.getLookControl().setLookAt(pointing.getX()+.5,pointing.getY()+.5,pointing.getZ()+.5,18,10);
        w.setActivity(Wayfarer.Activity.WORK);
        return true;
    }
}
