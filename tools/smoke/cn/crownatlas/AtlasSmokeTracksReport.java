package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;

/** Same walker from the public spawn, through the hunter's lesson and first
 * rejoin, back down the real mountain path to the east-road observation.
 * AtlasSmokeWarning continues the trip to Martin and the second rejoin. */
final class AtlasSmokeTracksReport implements AtlasSmokeRegional {
    private enum Leg { LESSON, LEAVE, TRAIL, ROAD, CROSSING, EAST }
    private static final List<Routes.Point> ROAD=RegionalRoads.at(0,Routes.N).line().stream()
            .takeWhile(p->p.z()>-481).toList();
    private final AtlasSmokeTracks north;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private volatile AtlasSmokeRegional east;
    private volatile Leg leg=Leg.LESSON;
    private volatile boolean left;
    private int age,node;
    private Vec3 feet;
    private double walked;

    AtlasSmokeTracksReport(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();north=new AtlasSmokeTracks(p,save,scratch,seed);
    }
    @Override public List<String> frames(){
        return Stream.concat(north.frames().stream(),AtlasSmokeTracksEast.RETURN_SHOTS.stream()).toList();
    }
    @Override public void sample(ServerPlayer p){
        if(leg==Leg.LESSON){north.sample(p);return;}
        if(leg==Leg.EAST){east.sample(p);return;}
        var b=VoyageBook.get(p.serverLevel());
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.getInventory().isEmpty()&&p.containerMenu.getCarried().isEmpty()&&
                p.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS))==0&&!GreyHunter.paid(p)&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                FieldSigns.learned(p.getPersistentData(),owner)&&b.march.signs.last(owner)==null,
                "unexpected change on the return from the hunter");
        if(!left){
            north.verify(p);
            feet=p.position();
            left=true;
        }
        double gap=p.position().subtract(feet).horizontalDistance();
        check(gap<1.5,"return discontinuity "+feet+" -> "+p.position());
        walked+=gap;feet=p.position();
        if(leg==Leg.CROSSING&&east==null&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.02){
            check(Math.hypot(feet.x-.5,feet.z-.5)<1&&walked>640&&walked<690,"missed crossing "+feet+" "+walked);
            log("WARNING_RETURN owner="+owner+" lesson=true fixture=false marks="+(AtlasSmokeWild.blazes().size()+3)+
                    " road="+ROAD.size()+" walked="+walked+" feet="+feet);
            east=AtlasSmokeTracksEast.afterHunter(p);
        }
    }
    private boolean go(Minecraft mc,double x,double z,boolean run){
        boolean arrived=walk.go(mc,x,z,run?.51:.32);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(run);
            mc.options.keyJump.setDown(mc.player.onGround()&&mc.player.horizontalCollision);
        }
        return arrived&&mc.player.onGround();
    }
    private void next(){node=age=0;leg=Leg.values()[leg.ordinal()+1];}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(leg==Leg.LESSON){if(north.drive(mc,photo))next();return false;}
        if(leg==Leg.EAST)return east.drive(mc,photo);
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%320==0)log("WARNING_TRAIL leg="+leg+" node="+node+" feet="+mc.player.position());
        check(age<3800,"return stalled "+leg+" "+node+" "+mc.player.position());
        switch(leg){
            case LEAVE->{if(left)next();}
            case TRAIL->{
                var marks=AtlasSmokeWild.blazes();
                if(node<2){if(go(mc,node==0?71.5:68.5,node==0?-562.5:-558.5,false))node++;}
                else if(node<marks.size()+2){
                    var b=marks.get(marks.size()+1-node);
                    if(go(mc,b.x(),b.z(),false))node++;
                }else if(go(mc,-4.5,-480.5,false))next();
            }
            case ROAD->{
                var target=ROAD.get(ROAD.size()-node-1);
                if(go(mc,target.x()+.5,target.z()+.5,node+1<ROAD.size())&&++node==ROAD.size())next();
            }
            case CROSSING->{if(east!=null)next();}
            default->throw new IllegalStateException("unexpected return step "+leg);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(leg==Leg.EAST&&left&&east!=null&&walked>640&&owner.equals(p.getUUID()),"missing north return");
        east.verify(p);
    }
}
