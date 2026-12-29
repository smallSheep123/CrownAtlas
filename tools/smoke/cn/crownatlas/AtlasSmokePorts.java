package cn.crownatlas;

import java.util.Locale;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Observer for portlife.tsv. The production schedule moves the worker.
 * The survey samples real feet, clearances and shelters, never a mock map. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePorts {
    private AtlasSmokePorts(){}
    private static volatile Trial active;

    static void visit(ServerPlayer player,AtlasSmokeViews.View view){
        String name=view.name();
        var previous=active;
        if(previous!=null)check(previous.passed&&previous.error==null,"unfinished "+previous.name);
        if(!name.startsWith("sky_port_")&&!name.startsWith("rain_port_")){
            active=null;
            return;
        }
        String[] keys=name.split("_");
        int port=Integer.parseInt(keys[2]);
        var trial=new Trial(player,port,name,keys[3]);
        if(previous!=null&&previous.port==port){
            trial.last=previous.last;
            trial.entity=previous.entity;
        }
        active=trial;
    }
    static boolean ready(AtlasSmokeViews.View view){
        var t=active;
        if(t==null||!view.name().equals(t.name))return true;
        if(t.error!=null)throw t.error;
        return t.passed;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var t=active;
        if(t==null||t.error!=null||e.phase!=TickEvent.Phase.END||e.getServer()!=t.level.getServer())return;
        try{t.sample();}catch(RuntimeException ex){t.error=ex;}
    }

    private static final class Trial {
        final ServerLevel level;
        final String name,phase;
        final int port;
        final Route route;
        final UUID id;
        final long start;
        volatile RuntimeException error;
        volatile boolean passed;
        Vec3 last;
        int entity=-1,dwell,stationary,feet;
        double distance,peak;

        Trial(ServerPlayer player,int port,String name,String phase){
            this.port=port;this.name=name;this.phase=phase;
            level=player.serverLevel();
            route=PortLifeRoutes.workers()[port-4];
            check(route.id().equals("harbour/"+port),"wrong route");
            id=Wayfarer.stableId(level,route.id());
            start=level.getGameTime();
        }

        void sample(){
            long ticks=level.getGameTime()-start;
            if(!passed)check(ticks<1850,"port timeout "+name+" at "+last+" travelled="+distance);
            var resident=level.getEntity(id);
            if(resident==null){
                check(entity<0&&ticks<360,"worker missing "+name);
                return;
            }
            check(resident instanceof Wayfarer,"occupant "+name);
            var mob=(Wayfarer)resident;
            check(mob.identity().equals(route.id())&&mob.role()==route.role(),"worker identity "+name);
            if(entity<0)entity=mob.getId();
            check(entity==mob.getId()&&mob.isAlive()&&!mob.isInWaterOrBubble(),"lost worker "+name);
            if(last!=null){
                double step=mob.position().subtract(last).horizontalDistance();
                check(step<.6&&Math.abs(mob.getY()-last.y)<.75,"worker jump "+last+" -> "+mob.position());
                peak=Math.max(peak,step);distance+=step;
                stationary=mob.activity()==WALK&&step<.01?stationary+1:0;
                check(stationary<80,"walking in place "+name+" "+last);
            }
            last=mob.position();
            var plan=HarbourPlan.ALL[port];
            int u=plan.u(mob.getBlockX(),mob.getBlockZ()),v=plan.v(mob.getBlockX(),mob.getBlockZ());
            check(u< -25||Math.abs(v-SailingLane.BERTH_V)>1,"worker in passenger lane "+last);
            if(passed)return;
            if(ticks%180==0)log("PORT_WORK TRACE view="+name+" at="+last+" activity="+mob.activity()+" t="+ticks);
            boolean ready=switch(phase){
                case "day" -> at(mob,route.outward())&&mob.activity()==WORK&&distance>=18;
                case "rain" -> at(mob,0)&&mob.activity()==SHELTER&&distance>=18&&level.isRaining();
                case "night" -> at(mob,route.night())&&mob.activity()==REST&&distance>=(port==4?.6:80);
                default -> throw new IllegalArgumentException(name);
            };
            dwell=ready?dwell+1:0;
            if(dwell<6)return;
            if(!phase.equals("day"))
                check(!level.canSeeSky(mob.blockPosition())&&!level.isRainingAt(mob.blockPosition()),"exposed shelter "+last);
            int count=level.getEntitiesOfClass(Wayfarer.class,mob.getBoundingBox().inflate(112),
                    w->w.identity().equals(route.id())).size();
            check(count==1,"duplicate worker "+name);
            // The station is now inhabited and loaded. Check each branch in
            // both directions, including the change of level on the stair.
            if(!phase.equals("rain")){
                int first=phase.equals("day")?1:route.outward()+1;
                int end=phase.equals("day")?route.outward():route.night();
                for(int i=first;i<=end;i++){
                    var a=route.stops()[i];
                    var b=route.stops()[a.parent()];
                    footing(a,b);footing(b,a);
                }
            }
            log(String.format(Locale.ROOT,"PORT_WORK PASS view=%s body=%d t=%d walked=%.2f peak=%.3f at=%s activity=%s footing=%d",
                    name,entity,ticks,distance,peak,last,mob.activity(),feet));
            passed=true;
        }

        boolean at(Wayfarer mob,int node){
            var p=route.stops()[node];
            return mob.distanceToSqr(p.x()+.5,p.y(),p.z()+.5)<1.05;
        }
        void footing(Stop a,Stop b){
            int n=Math.max(1,(int)Math.ceil(4*Math.hypot(b.x()-a.x(),b.z()-a.z())));
            double y=a.y();
            for(int i=0;i<=n;i++){
                double x=a.x()+.5+(b.x()-a.x())*(double)i/n;
                double z=a.z()+.5+(b.z()-a.z())*(double)i/n;
                var p=StreetLifeGround.footing(level,x,y,z);
                if(p==null||Math.abs(y-p.y)>.601)
                    throw new IllegalStateException("no dry step "+name+" "+x+","+y+","+z);
                feet++;
                y=p.y;
            }
            check(Math.abs(y-b.y())<.1,"wrong stair height "+name);
        }
    }
}
