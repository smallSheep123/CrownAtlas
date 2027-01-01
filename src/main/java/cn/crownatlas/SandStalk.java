package cn.crownatlas;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import org.joml.Vector3f;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Two original animals, not a repeating contract. No visit beacon or respawn
 * timer. Vanilla owns their identity, health, inventory drops and offspring. */
final class SandStalk {
    private SandStalk(){}
    static final BlockPos ORIGIN=new BlockPos(11546,91,8267),OTHER=new BlockPos(11545,90,8263);
    static final BlockPos SIGN=new BlockPos(11582,99,8303);
    static final int GRAZE=17;
    private static final String TAG="crownatlas:sand_flock",TEXT="journey.crownatlas.stalk.";
    static void register(){MinecraftForge.EVENT_BUS.addListener(SandStalk::joined);}
    static boolean birthChunk(int cx,int cz){return cx==ORIGIN.getX()>>4&&cz==ORIGIN.getZ()>>4;}

    static void paint(Painter p){
        if(birthChunk(p.x0>>4,p.z0>>4)){
            // Two small patches on full-height ledges in the red sandstone.
            // Leave every natural half-step and the animal's grazing AI alone.
            for(var feet:new BlockPos[]{ORIGIN,OTHER}){
                int x=feet.getX(),z=feet.getZ(),y=feet.getY()-1;
                for(int u=-2;u<=2;u++)for(int v=0;v<=1;v++){
                    var b=p.localState(x+u,y,z+v);
                    if((b.is(TERRACOTTA)||b.is(ORANGE_TERRACOTTA)||b.is(RED_SANDSTONE))&&
                            p.localState(x+u,y+1,z+v).isAir())p.set(x+u,y,z+v,GRASS_BLOCK);
                }
            }
        }
        int x=SIGN.getX(),z=SIGN.getZ(),y=SIGN.getY();
        if(!p.intersects(x,z,x,z)||!p.localState(x,y,z).isAir())return;
        p.box(x,y-2,z-1,x,y,z-1,STRIPPED_ACACIA_LOG);
        p.set(x,y+1,z-1,WAXED_WEATHERED_CUT_COPPER);
        p.set(x,y+2,z-1,LANTERN);
        p.roadSign(x,y,z,SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH),
                RoadBoard.panel(Component.translatableWithFallback(TEXT+"trail","西北有褐羊踪"),
                        Component.translatableWithFallback(TEXT+"quiet","轻行勿惊羊群"),Component.empty()));
    }

    // SPAWN runs once before promotion to a LevelChunk. Inspect the centre
    // protochunk only. Never repair or backfill an old, partial or empty save.
    static void seed(WorldGenRegion r){
        var pos=r.getCenter();
        if(!birthChunk(pos.x,pos.z)||r.getLevel().dimension()!=Level.OVERWORLD||
                !(r.getChunk(pos.x,pos.z,ChunkStatus.FEATURES,false) instanceof ProtoChunk c)||
                c instanceof ImposterProtoChunk||c.getStatus().isOrAfter(ChunkStatus.SPAWN)||
                c.getBelowZeroRetrogen()!=null)return;
        for(var n:c.getEntities())if(n.getCompound("ForgeData").contains(TAG))return;
        for(var feet:new BlockPos[]{ORIGIN,OTHER}){
            if(!c.getBlockState(feet.below()).is(GRASS_BLOCK)||!c.getBlockState(feet).isAir()||
                    !c.getBlockState(feet.above()).isAir())continue;
            var sheep=EntityType.SHEEP.create(r.getLevel());
            if(sheep==null)continue;
            sheep.moveTo(feet.getX()+.5,feet.getY(),feet.getZ()+.5,feet==ORIGIN?45:-120,0);
            sheep.setColor(DyeColor.BROWN);
            sheep.setPersistenceRequired();
            sheep.getPersistentData().putUUID(TAG,sheep.getUUID());
            r.addFreshEntity(sheep);
        }
    }
    static boolean marked(CompoundTag n,UUID id){return n.hasUUID(TAG)&&n.getUUID(TAG).equals(id);}
    static boolean nativeSheep(Sheep s){return marked(s.getPersistentData(),s.getUUID());}
    static boolean alert(Sheep s){
        for(var q:s.goalSelector.getAvailableGoals())if(q.getGoal() instanceof Wary g&&g.isRunningAway())return true;
        return false;
    }
    private static void joined(EntityJoinLevelEvent e){
        if(!(e.getEntity() instanceof Sheep s)||!(e.getLevel() instanceof ServerLevel l)||
                l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !nativeSheep(s))return;
        for(var q:s.goalSelector.getAvailableGoals())if(q.getGoal() instanceof Wary)return;
        s.restrictTo(ORIGIN,GRAZE);
        // FloatGoal, PanicGoal and existing breeding take precedence.
        s.goalSelector.addGoal(2,new Wary(s,l));
        s.goalSelector.addGoal(5,new MoveTowardsRestrictionGoal(s,1));
    }

    enum Response { NONE, WATCH, FLEE }
    static Response reaction(double d2,boolean sneak,boolean rush,boolean handling,boolean seen){
        if(!Double.isFinite(d2)||d2<0||d2>21*21||handling&&!rush)return Response.NONE;
        if(rush&&(d2<=12*12||seen))return Response.FLEE;
        if(!seen)return Response.NONE;
        if(d2<(sneak?2.5*2.5:10*10))return Response.FLEE;
        if(!sneak&&d2<=16*16)return Response.WATCH;
        return Response.NONE;
    }

    static boolean escape(Vec3 from,Vec3 player,Vec3 end){
        return end!=null&&end.subtract(from).horizontalDistanceSqr()>=16&&
                end.subtract(player).horizontalDistance()>=from.subtract(player).horizontalDistance()+3&&
                !BowLesson.lane(end);
    }
    record Print(Vec3 feet,Vec3 to,long at){
        boolean near(Vec3 eye,long now,boolean learned){
            return now>=at&&now-at<=900&&feet.distanceToSqr(eye)<=(learned?9*9:5*5);
        }
        String direction(){return CompanionBearing.octant(to.x-feet.x,to.z-feet.z);}
    }
    static final class Trail {
        private final ArrayDeque<Print> prints=new ArrayDeque<>();
        private Vec3 last;
        void sample(Vec3 here,long now){
            if(last!=null){
                var d=here.subtract(last);
                if(d.horizontalDistanceSqr()<1.6*1.6)return;
                if(d.lengthSqr()<=6*6){
                    if(prints.size()==8)prints.removeLast();
                    prints.addFirst(new Print(last,here,now));
                }else prints.clear();
            }
            last=here;
        }
        Print read(Vec3 eye,long now,boolean learned){
            for(var mark:prints)if(mark.near(eye,now,learned))return mark;
            return null;
        }
    }

    private static final class Wary extends Goal {
        private static final DustParticleOptions CLAY=new DustParticleOptions(new Vector3f(.76f,.47f,.22f),.62f);
        private static final Map<ServerPlayer,Long> messageAfter=new WeakHashMap<>();
        private final Sheep sheep;
        private final ServerLevel level;
        private final Trail trail=new Trail();
        private ServerPlayer threat;
        private Path away;
        private Vec3 start,checkpoint;
        private long after,until,nextLook,stamp,review;
        private boolean heard;
        Wary(Sheep sheep,ServerLevel level){
            this.sheep=sheep;this.level=level;
            setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK));
        }
        private void tell(ServerPlayer p,String key,Object...args){
            long now=level.getGameTime();
            if(now<messageAfter.getOrDefault(p,0L))return;
            messageAfter.put(p,now+110);
            p.displayClientMessage(Component.translatable(TEXT+key,args),true);
        }
        private void spoor(long now){
            if(!sheep.onGround()||now<stamp)return;
            stamp=now+6;
            trail.sample(sheep.position(),now);
            for(var p:level.players()){
                if(!p.isShiftKeyDown()||p.isSpectator()||!p.isAlive()||p.distanceToSqr(sheep)>40*40)continue;
                boolean learned=BowLesson.progress(p.getPersistentData(),p.getUUID())==BowLesson.LEARNED;
                var mark=trail.read(p.getEyePosition(),now,learned);
                if(mark==null)continue;
                var ground=mark.feet.add(0,.09,0);
                if(level.clip(new ClipContext(p.getEyePosition(),ground,ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;
                var d=mark.to.subtract(mark.feet).normalize();
                for(int i:new int[]{-1,1})
                    level.sendParticles(p,CLAY,false,ground.x+.12*i*d.z,ground.y,ground.z-.12*i*d.x,2,.035,.01,.035,0);
                // Do not cover the live range readout while the bow is drawn.
                if(!p.getMainHandItem().is(Items.BOW)||!learned)
                    tell(p,"fresh",CompanionWire.msg(mark.direction()));
            }
        }
        @Override public boolean canUse(){
            long now=level.getGameTime();
            if(now<after||!sheep.onGround()||sheep.isPassenger()||sheep.isLeashed())return false;
            after=now+6;
            spoor(now);
            ServerPlayer watch=null,risk=null;
            double best=Double.POSITIVE_INFINITY;
            for(var p:level.players()){
                double d2=sheep.distanceToSqr(p);
                if(d2>21*21||p.isCreative()||p.isSpectator()||!p.isAlive()||p.hasDisconnected())continue;
                boolean handling=sheep.isInLove()||p.isHolding(Items.WHEAT)||p.isHolding(Items.SHEARS);
                var act=reaction(d2,p.isShiftKeyDown(),p.isSprinting()||p.isPassenger(),handling,sheep.hasLineOfSight(p));
                if(act==Response.FLEE&&d2<best){best=d2;risk=p;}
                if(act==Response.WATCH&&now>=nextLook)watch=p;
            }
            if(risk!=null){
                var feet=sheep.blockPosition();
                if(!level.hasChunksAt(feet.offset(-20,0,-20),feet.offset(20,0,20)))return false;
                // A target beyond a ledge may yield a path that ends at the
                // foot of the ledge. Accept only an actual retreat on foot.
                after=now+12;
                for(int i=0;i<2;i++){
                    var target=DefaultRandomPos.getPosAway(sheep,12,5,risk.position());
                    if(!escape(sheep.position(),risk.position(),target))continue;
                    var route=sheep.getNavigation().createPath(BlockPos.containing(target),1);
                    if(route==null||!route.canReach()||route.getEndNode()==null||
                            !escape(sheep.position(),risk.position(),Vec3.atBottomCenterOf(route.getEndNode().asBlockPos())))continue;
                    threat=risk;away=route;return true;
                }
            }
            if(watch==null)return false;
            threat=watch;away=null;return true;
        }
        @Override public void start(){
            start=sheep.position();heard=false;
            var nav=sheep.getNavigation();
            long now=level.getGameTime();
            if(away!=null){
                nav.moveTo(away,1.55);
                checkpoint=start;review=now+14;
                until=now+70;
            }else{
                nav.stop();
                until=now+14;nextLook=now+95;
            }
        }
        boolean isRunningAway(){return threat!=null&&away!=null&&!sheep.getNavigation().isDone();}
        @Override public boolean canContinueToUse(){
            return level.getGameTime()<until&&threat!=null&&threat.level()==level&&threat.isAlive()&&
                    !threat.hasDisconnected()&&!sheep.isLeashed()&&!sheep.isPassenger()&&(away==null||isRunningAway());
        }
        @Override public void tick(){
            long now=level.getGameTime();
            spoor(now);
            if(away==null){sheep.getLookControl().setLookAt(threat,30,30);return;}
            if(now>=review){
                // A neighbour may have stepped into the only exit. Release
                // the path early so the next goal choice can seek another.
                if(checkpoint.subtract(sheep.position()).horizontalDistanceSqr()<.25){
                    sheep.getNavigation().stop();return;
                }
                checkpoint=sheep.position();review=now+14;
            }
            if(!heard&&start.subtract(sheep.position()).horizontalDistanceSqr()>2.25){
                heard=true;
                if(sheep.distanceToSqr(threat)<25*25)tell(threat,"startled");
            }
        }
        @Override public void stop(){
            if(away!=null)sheep.getNavigation().stop();
            away=null;threat=null;
        }
    }
}
