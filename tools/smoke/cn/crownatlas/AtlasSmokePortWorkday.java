package cn.crownatlas;

import java.util.UUID;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Watch the actual StreetLife shifts. No NPC spawning, repositioning or AI commands. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePortWorkday {
    private AtlasSmokePortWorkday(){}
    private static volatile Shift current;

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){
        var prior=current;
        if(prior!=null&&prior.level.getServer()==event.getServer())current=null;
    }
    static void visit(ServerPlayer player,AtlasSmokeViews.View view){
        var previous=current;
        if(previous!=null)check(previous.passed&&previous.failure==null,"unfinished "+previous.name);
        String name=view.name();
        current=name.contains("_workday_")?new Shift(player.serverLevel(),name,previous):null;
    }
    static boolean ready(AtlasSmokeViews.View view){
        var s=current;
        if(s==null||!view.name().equals(s.name))return true;
        if(s.failure!=null)throw s.failure;
        boolean delivery=s.phase.equals("loop");
        if(!s.passed&&(!delivery||s.people[0].body<0||s.people[1].body<0||s.people[2].body<0))return false;
        // The observer stays on the public quay. Only turn the camera once
        // the actors are already present, so spawning still honours sight.
        var mc=Minecraft.getInstance();
        var target=s.people[s.phase.equals("night")||s.phase.equals("loop")?0:1];
        if(!(mc.level.getEntity(target.body) instanceof Wayfarer w)||!w.getUUID().equals(target.id))return false;
        var d=w.position().add(0,1.2,0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)toDegrees(atan2(-d.x,d.z)));
        mc.player.setYHeadRot(mc.player.getYRot());
        mc.player.setXRot((float)-toDegrees(atan2(d.y,d.horizontalDistance())));
        if(delivery)s.photo(mc,w);
        return s.passed;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent event){
        var s=current;
        if(s==null||s.failure!=null||event.phase!=TickEvent.Phase.END||s.level.getServer()!=event.getServer())return;
        try{s.observe();}catch(RuntimeException failure){s.failure=failure;}
    }

    private static final class Shift {
        final ServerLevel level;
        final String name,phase;
        final int port;
        final Person[] people=new Person[3];
        final Person[] departed;
        volatile RuntimeException failure;
        volatile boolean passed;
        int ticks,feet;
        double gap=Double.POSITIVE_INFINITY;
        int photos;
        CompletableFuture<Boolean> saving;
        void photo(Minecraft mc,Wayfarer w){
            if(saving!=null){
                if(!saving.isDone())return;
                check(saving.join(),"failed to save delivery");
                saving=null;photos++;
            }
            if(photos==2)return;
            check(!passed,"missing delivery image "+photos);
            if(w.activity()!=WALK||w.hauling()!=(photos==0)||!mc.player.hasLineOfSight(w))return;
            double distance=mc.player.distanceTo(w);
            if(distance>4.1)return;
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            String label=photos==0?"loaded":"return";
            var file=dir.resolve("atlas-hauler-"+label+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"existing image "+file);
            var pending=new CompletableFuture<Boolean>();
            saving=pending;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->pending.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
            log("WORKDAY_SHOT "+label+" distance="+distance);
        }
        Shift(ServerLevel level,String name,Shift previous){
            this.name=name;this.level=level;
            var keys=name.split("_");phase=keys[3];port=Integer.parseInt(keys[2]);
            int index=port-4;
            var jobs=PortWorkday.workers();
            boolean same=previous!=null&&previous.port==port;
            check(same!=day(),"start each port at day");
            departed=previous!=null&&!same?previous.people:null;
            for(int i=0;i<3;i++){
                var route=i==2?PortLifeRoutes.workers()[index]:jobs[2*index+i];
                people[i]=new Person(level,route,same?previous.people[i]:null);
            }
        }
        boolean day(){return phase.equals("day")||phase.equals("loop");}
        void observe(){
            ticks++;
            if(departed!=null&&ticks==80)for(var old:departed)
                check(level.getEntity(old.id)==null,"previous port still active "+old.route.id());
            boolean complete=true;
            for(int i=0;i<people.length;i++){
                var person=people[i];
                person.sample(this);
                if(!person.done)complete=false;
                if(person.last==null)continue;
                for(int j=0;j<i;j++)if(people[j].last!=null){
                    gap=min(gap,person.last.subtract(people[j].last).horizontalDistance());
                    check(gap>=.70,"workers collided "+name+" gap="+gap);
                }
            }
            if(passed||!complete)return;
            if(!phase.equals("rain"))for(int i=0;i<2;i++){
                var route=people[i].route;
                int start=day()?1:route.outward()+1;
                int end=day()?route.outward():route.night();
                for(int k=start;k<=end;k++){
                    var a=route.stops()[k];var b=route.stops()[a.parent()];
                    ground(a,b);ground(b,a);
                }
            }
            log("WORKDAY_PASS view="+name+" ticks="+ticks+" gap="+gap+" footings="+feet+" workers="+people.length);
            passed=true;
        }
        void ground(Stop a,Stop b){
            int count=(int)ceil(4*hypot(a.x()-b.x(),a.z()-b.z()));
            double y=a.y();
            for(int i=0;i<=count;i++){
                double x=a.x()+.5+(b.x()-a.x())*(double)i/count;
                double z=a.z()+.5+(b.z()-a.z())*(double)i/count;
                var step=StreetLifeGround.footing(level,x,y,z);
                check(step!=null&&abs(step.y-y)<.601,"no dry step "+x+" "+y+" "+z);
                y=step.y;feet++;
            }
            check(abs(y-b.y())<.1,"wrong stair exit "+b);
        }
    }
    private static final class Person {
        final UUID id;
        final Route route;
        volatile int body=-1;
        int dwell,stalled;
        Vec3 last;
        double distance,carried,emptyReturn,atWork,earlyReturn;
        boolean done,dropped;
        Person(ServerLevel level,Route route,Person prior){
            this.route=route;
            id=Wayfarer.stableId(level,route.id());
            if(prior!=null){
                body=prior.body;last=prior.last;
                // The server keeps walking while a day screenshot waits
                // for rendering. Count that *observed* part of the way
                // back from the workstation, without adding the outbound leg.
                if(prior.atWork>0){
                    distance=earlyReturn=prior.distance-prior.atWork;
                    emptyReturn=prior.emptyReturn;
                }
            }
        }
        void sample(Shift s){
            if(!done)check(s.ticks<1900,"workday timeout "+s.name+" "+route.id()+" at "+last);
            var actual=s.level.getEntity(id);
            if(actual==null){
                check(body==-1&&s.ticks<360,"absent worker "+route.id()+" "+s.name);
                return;
            }
            var mob=(Wayfarer)actual;
            boolean porter=route.role()==Wayfarer.Role.PORTER;
            boolean loop=porter&&s.phase.equals("loop");
            if(body<0)body=mob.getId();
            check(body==mob.getId()&&mob.identity().equals(route.id())&&mob.role()==route.role()
                    &&mob.isAlive()&&!mob.isInWaterOrBubble(),"worker lost "+route.id());
            if(last!=null){
                var delta=mob.position().subtract(last);
                double length=delta.horizontalDistance();
                check(length<.50&&abs(delta.y)<.75,"jump "+route.id()+" "+last+" "+delta);
                distance+=length;
                if(porter&&mob.activity()==WALK){
                    if(mob.hauling()&&s.day()&&!dropped)carried+=length;
                    if((atWork>0||dropped||s.phase.equals("rain"))&&!mob.hauling()
                            &&mob.getMainHandItem().isEmpty()&&mob.getOffhandItem().isEmpty())emptyReturn+=length;
                }
                stalled=mob.activity()==WALK&&length<.01?stalled+1:0;
                check(stalled<80,"blocked worker "+route.id()+" "+last);
            }
            last=mob.position();
            if(done)return;
            if(s.ticks%240==0)log("WORKDAY_TRACE view="+s.name+" id="+route.id()+" feet="+last+" state="+mob.activity());
            var goal=switch(s.phase){
                case "day","loop" -> WORK;
                case "rain" -> SHELTER;
                case "night" -> REST;
                default -> throw new IllegalArgumentException(s.phase);
            };
            var target=route.stops()[goal==WORK&&!dropped?route.outward():goal==REST?route.night():0];
            boolean at=mob.distanceToSqr(target.x()+.5,target.y(),target.z()+.5)<.8;
            dwell=at&&mob.activity()==goal?dwell+1:0;
            if(dwell<6)return;
            if(goal==WORK){
                check(distance>14,"short shift "+route.id()+" "+distance);
                if(porter){
                    check(carried>8,"cargo was not carried "+route.id()+" "+carried);
                    if(loop&&!dropped){dropped=true;dwell=0;return;}
                    if(loop)check(emptyReturn>8,"empty return missing "+emptyReturn);
                }else check(mob.getMainHandItem().is(route.role()==Wayfarer.Role.NETTER?
                        Items.SHEARS:Items.WRITABLE_BOOK),"wrong tool "+route.id());
                if(!loop)atWork=distance;
            }else{
                check(!s.level.canSeeSky(mob.blockPosition())&&!s.level.isRainingAt(mob.blockPosition()),"exposed "+last);
                check(!mob.hauling()&&mob.getMainHandItem().isEmpty(),"tool in shelter "+route.id());
                if(porter&&goal==SHELTER)check(emptyReturn>5,"empty return missing "+route.id()+" "+emptyReturn);
                check(goal==REST?distance>.55:s.level.isRaining()&&distance>8,"shift change "+route.id()+" "+distance);
            }
            int copies=s.level.getEntitiesOfClass(Wayfarer.class,mob.getBoundingBox().inflate(104),
                    w->w.identity().equals(route.id())).size();
            check(copies==1,"duplicate "+route.id());
            log("WORKDAY_JOB view="+s.name+" id="+route.id()+" body="+body+" distance="+distance+
                    " carried="+carried+" emptyReturn="+emptyReturn+" beforeRain="+earlyReturn+
                    " at="+last+" state="+mob.activity()+" item="+mob.getMainHandItem());
            done=true;
        }
    }
}
