package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.UUID;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** tools/life.tsv only. Observe the server after movement, including between
 * photographs. Never move a resident, call its controller or grant a ticket. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeLife {
    private AtlasSmokeLife(){}
    private static volatile Trial active;
    private static UUID reedId;
    private static int reedBody;
    private static boolean departed;

    static void visit(ServerPlayer player,View view){
        String name=view.name();
        if(!name.startsWith("sky_life_")&&!name.startsWith("rain_life_")){
            active=null;
            return;
        }
        String[] parts=name.split("_");
        Route route=switch(parts[2]){
            case "nets" -> NETS;
            case "quay" -> QUAY;
            case "ridge" -> RIDGE;
            default -> throw new IllegalArgumentException(name);
        };
        if(active!=null)check(active.passed&&active.failure==null,"unfinished "+active.view+" "+active.failure);
        var watch=new Trial(player,route,name,parts[3]);
        if(active!=null&&active.route==route)watch.walk=active.walk;
        active=watch;
    }

    static boolean ready(View view){
        Trial t=active;
        if(t==null||!t.view.equals(view.name()))return true;
        if(t.failure!=null)throw t.failure;
        return t.passed;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent event){
        var t=active;
        if(t==null||t.failure!=null||event.phase!=TickEvent.Phase.END||
                t.player.serverLevel().getServer()!=event.getServer())return;
        try{t.observe();}catch(RuntimeException failure){t.failure=failure;}
    }

    private static final class Walk {
        Vec3 last;
        int entity=-1,steps,collisions,frozen,longest;
        double peak,distance;
        void sample(Wayfarer mob){
            if(entity==-1)entity=mob.getId();
            check(entity==mob.getId(),"replaced resident in sight");
            if(last!=null){
                double step=mob.position().subtract(last).horizontalDistance();
                peak=Math.max(step,peak);
                check(step<.60&&Math.abs(mob.getY()-last.y)<.75,"discontinuous resident "+last+" -> "+mob.position());
                distance+=step;
                if(mob.horizontalCollision)collisions++;
                if(mob.activity()==WALK){
                    steps++;
                    frozen=step<.01?frozen+1:0;
                    longest=Math.max(frozen,longest);
                    check(frozen<80,"resident walking in place "+last);
                }else frozen=0;
            }
            last=mob.position();
            check(!mob.isInWaterOrBubble()&&mob.isAlive(),"wet or dead resident "+last);
            check(mob.getDeltaMovement().y<.25,"unnecessary jump on graded street "+last);
        }
    }

    private static final class Trial {
        final ServerPlayer player;
        final Route route;
        final String view,step;
        final UUID id;
        final long start;
        volatile boolean passed;
        volatile RuntimeException failure;
        Walk walk=new Walk();
        double begin=-1;
        boolean detour;
        int dwell;

        Trial(ServerPlayer p,Route route,String view,String step){
            this.player=p;this.route=route;this.view=view;this.step=step;
            start=p.serverLevel().getGameTime();
            id=Wayfarer.stableId(p.serverLevel(),route.id());
        }
        void observe(){
            var level=player.serverLevel();
            long ticks=level.getGameTime()-start;
            if(route!=NETS&&reedId!=null&&level.getEntity(reedId)==null)departed=true;
            if(!passed)check(ticks<1600,"timeout "+view+" at "+walk.last+" distance="+walk.distance+" collisions="+walk.collisions);
            var entity=level.getEntity(id);
            if(entity==null){
                check(walk.last==null&&ticks<320,"missing "+route.id()+" after "+ticks);
                return;
            }
            check(entity instanceof Wayfarer,view+" unexpected UUID owner");
            var mob=(Wayfarer)entity;
            check(mob.identity().equals(route.id())&&mob.role()==route.role(),"wrong resident "+mob.identity());
            walk.sample(mob);
            if(begin<0)begin=walk.distance;
            if(passed)return;
            if(ticks%100==0)report("TRACE",mob,ticks);
            boolean at=switch(step){
                case "pass" -> {
                    // A real player stands on the centreline at z=56.5.
                    if(Math.abs(mob.getZ()-player.getZ())<.4&&Math.abs(mob.getX()-player.getX())>.75)detour=true;
                    yield detour&&mob.getZ()>player.getZ()+.7&&mob.activity()==WALK;
                }
                case "start" -> mob.activity()==WALK&&walk.distance>=2;
                case "day" -> !level.isRaining()&&near(mob,route.outward())&&mob.activity()==route.atWork(route.outward());
                case "home","back" -> level.isRaining()&&near(mob,0)&&mob.activity()==SHELTER
                        &&!level.canSeeSky(mob.blockPosition())&&!level.isRainingAt(mob.blockPosition());
                case "night" -> near(mob,route.night())&&mob.activity()==REST&&!level.canSeeSky(mob.blockPosition());
                default -> throw new IllegalArgumentException(step);
            };
            dwell=at?dwell+1:0;
            if(dwell<5)return;
            int count=level.getEntitiesOfClass(Wayfarer.class,mob.getBoundingBox().inflate(128),
                    e->e.identity().equals(route.id())).size();
            check(count==1,"duplicate resident "+route.id()+" count="+count);
            if(step.equals("day")||step.equals("home")){
                double minDistance=route==QUAY?66:route==RIDGE?46:54;
                double walked=step.equals("day")?walk.distance:walk.distance-begin;
                check(walked>=minDistance&&walk.steps>140,"short "+view+" walked="+walked);
            }
            if(route==NETS&&step.equals("home")){
                reedId=id;reedBody=mob.getId();departed=false;
            }
            if(step.equals("back"))check(departed&&id.equals(reedId)&&mob.getId()!=reedBody,
                    "did not rebuild original resident departed="+departed+" body="+reedBody+"->"+mob.getId()+" uuid="+reedId+"->"+id);
            report("PASS",mob,ticks);
            passed=true;
        }
        boolean near(Wayfarer mob,int index){
            var n=route.stops()[index];
            return mob.distanceToSqr(n.x()+.5,n.y(),n.z()+.5)<1.1;
        }
        void report(String status,Wayfarer mob,long ticks){
            log(String.format(Locale.ROOT,"LIFE %s view=%s uuid=%s body=%d activity=%s at=%s t=%d distance=%.2f row=%.2f steps=%d peak=%.3f stalled=%d collisions=%d sidestep=%s",
                    status,view,id,mob.getId(),mob.activity(),mob.position(),ticks,walk.distance,walk.distance-begin,
                    walk.steps,walk.peak,walk.longest,walk.collisions,detour));
        }
    }
}
