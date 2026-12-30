package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Observe the same resident going out, inspecting actual lamps, coming
 * home and talking. No tickets, NPC placements, movement or clock controls. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePierWatch {
    private static volatile Visit current;
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppedEvent e){
        var v=current;if(v!=null&&v.level.getServer()==e.getServer())current=null;
    }
    static void visit(ServerPlayer p,View view){
        var last=current;
        if(last!=null){
            if(last.failure!=null)throw last.failure;
            check(last.done,"unfinished pier observation "+last.view);
        }
        if(!view.name().contains("_pierrun_")){current=null;return;}
        var args=view.name().split("_");
        int port=Integer.parseInt(args[2]);
        current=new Visit(p.serverLevel(),view.name(),port,args[3],last);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent event){
        var v=current;
        if(v==null||v.failure!=null||event.phase!=TickEvent.Phase.END||event.getServer()!=v.level.getServer())return;
        try{v.observe();}catch(RuntimeException e){v.failure=e;}
    }

    private static final class Visit {
        final ServerLevel level;
        final String view,stage;
        final PierWatch.Round job;
        final StreetLifeRoutes.Route path;
        final UUID uuid,departed;
        final int target,required;
        volatile RuntimeException failure;
        volatile int body=-1,seen,checks;
        int lostAtCorner;
        volatile double distance;
        volatile boolean done,met;
        Vec3 last;
        int ticks,stuck,frames,talking;
        boolean asked,released;
        Visit(ServerLevel level,String view,int port,String stage,Visit prior){
            this.level=level;this.view=view;this.stage=stage;
            job=PierWatch.round("pierlamp/"+port);
            uuid=Wayfarer.stableId(level,job.id());
            path=job.route();
            target=switch(stage){
                case "lift" -> job.next(0);
                case "low" -> job.next(job.next(0));
                case "roof","ask" -> 0;
                default -> throw new IllegalArgumentException(view);
            };
            int mask=0;
            for(int i=job.next(0);i!=0;i=job.next(i))mask|=1<<i;
            required=mask;
            if(prior!=null&&prior.job==job){
                body=prior.body;seen=prior.seen;checks=prior.checks;
                distance=prior.distance;last=prior.last;
            }
            departed=prior==null||prior.job==job?null:prior.uuid;
        }
        void ground(){
            var stops=path.stops();
            for(int i=1;i<stops.length;i++){
                var a=stops[i];var b=stops[a.parent()];
                if(job.path()[i].inspect())check(job.lit(level,i),"no light "+job.lamp(i));
                int n=(int)ceil(4*hypot(b.x()-a.x(),b.z()-a.z()));
                for(int j=0;j<=n;j++){
                    double x=a.x()+.5+(b.x()-a.x())*j/(double)n;
                    double z=a.z()+.5+(b.z()-a.z())*j/(double)n;
                    var foot=StreetLifeGround.footing(level,x,66,z);
                    check(foot!=null&&abs(foot.y-66)<.01,"blocked pier "+x+" "+z);
                    checks++;
                }
            }
        }
        void observe(){
            ticks++;
            var actor=level.getEntity(uuid);
            if(actor==null){
                check(body<0&&ticks<380,"missing lamp watch "+view);
                return;
            }
            var mob=(Wayfarer)actor;
            if(body<0)body=actor.getId();
            check(body==mob.getId()&&mob.identity().equals(job.id())&&mob.isAlive()&&
                    !mob.isInWaterOrBubble()&&mob.getMainHandItem().isEmpty()&&mob.getOffhandItem().isEmpty(),
                    "lost or equipped lamp watch "+job.id());
            if(last!=null){
                var step=last.subtract(mob.position());
                check(step.horizontalDistance()<.48&&abs(step.y)<.6,"jump "+step);
                distance+=step.horizontalDistance();
                stuck=mob.activity()==WALK&&step.horizontalDistance()<.01?stuck+1:0;
                check(stuck<65,"walking in place "+last);
            }
            last=mob.position();
            if(ticks%20==0){
                if(departed!=null)check(level.getEntity(departed)==null,"previous watch retained");
                int count=level.getEntitiesOfClass(Wayfarer.class,mob.getBoundingBox().inflate(96),
                        m->PierWatch.port(m.identity())!=0).size();
                check(count==1,"watch crowd "+count);
                if(checks==0)ground();
            }
            if(stage.equals("roof")){
                var corner=path.stops()[1];
                boolean nearby=mob.distanceToSqr(corner.x()+.5,66,corner.z()+.5)<4*4;
                if(nearby&&mob.activity()!=SHELTER&&mob.activity()!=REST){
                    check(++lostAtCorner<145,"worker circling the blocked pier corner");
                }else lostAtCorner=0;
            }
            if(mob.activity()==WORK){
                for(int i=job.next(0);i!=0;i=job.next(i)){
                    var s=path.stops()[i];
                    if(mob.distanceToSqr(s.x()+.5,s.y(),s.z()+.5)>.45)continue;
                    if(abs(IEEEremainder(mob.getYRot()-s.facing(),360))<6){
                        check(job.lit(level,i),"inspecting missing light "+job.lamp(i));
                        seen|=1<<i;
                    }
                }
            }
            if(mob.activity()==SHELTER||mob.activity()==REST){
                check(!level.canSeeSky(mob.blockPosition())&&!level.isRainingAt(mob.blockPosition()),"uncovered rest");
            }
            if(mob.activity()==TALK)met=true;
            if(ticks%180==0&&!done)log("PIER_TRACE "+view+" t="+ticks+" act="+mob.activity()+
                    " seen="+seen+"/"+required+" position="+last+" metres="+distance);
            check(done||ticks<2100,"watch timeout "+view+" at "+last+" seen="+seen);
        }
    }
    static boolean dialogue(Minecraft mc,View view){
        var v=current;
        if(v==null||!v.view.equals(view.name())||!v.stage.equals("ask"))return false;
        if(v.failure!=null)throw v.failure;
        if(!(mc.screen instanceof TravellerClient.Conversation ui))return false;
        check(mc.level.getEntity(v.body) instanceof Wayfarer w&&w.getUUID().equals(v.uuid)&&
                ui.getTitle().getString().equals(w.line("name").getString()),"wrong lamp dialogue");
        if(++v.talking==8)click(ui,"pierlamp."+v.job.port()+".question");
        if(v.talking==31){click(ui,"stop");v.released=true;}
        return true;
    }
    private static void click(TravellerClient.Conversation ui,String key){
        String label=TravellerClient.text(key).getString();
        for(var child:ui.children())if(child instanceof TravellerClient.Reply b&&b.getMessage().getString().equals(label)){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(b.visible&&b.active&&ui.mouseClicked(x,y,0),"disabled "+key);
            ui.mouseReleased(x,y,0);return;
        }
        throw new IllegalStateException("missing "+key);
    }
    static boolean framed(Minecraft mc,View view){
        var v=current;
        if(v==null||!v.view.equals(view.name()))return true;
        if(v.failure!=null)throw v.failure;
        if(v.checks==0||!(mc.level.getEntity(v.body) instanceof Wayfarer actor)||!actor.getUUID().equals(v.uuid))return false;
        var s=v.path.stops()[v.target];
        float t=actor.actingFor(actor.tickCount+mc.getFrameTime());
        float lift=PierWatch.lift(t),bend=PierWatch.bend(t);
        boolean carrying=RoadLanternLayer.carried(actor);
        boolean near=actor.distanceToSqr(s.x()+.5,66,s.z()+.5)<.48&&mc.player.hasLineOfSight(actor);
        boolean inspected=actor.activity()==WORK&&carrying&&(v.seen&1<<v.target)!=0;
        boolean frame=near&&switch(v.stage){
            case "lift" -> inspected&&lift>.83&&v.distance>6;
            case "low" -> inspected&&bend>.8&&mc.level.isRaining()&&RainWrap.wearing(actor);
            case "roof" -> actor.activity()==SHELTER&&carrying&&mc.level.isRaining()&&
                    v.seen==v.required&&v.distance>55;
            case "ask" -> actor.activity()==REST&&!carrying;
            default -> false;
        };
        if(v.stage.equals("ask")&&frame){
            if(!v.asked&&mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==actor){
                v.asked=true;
                check(mc.gameMode.interact(mc.player,actor,InteractionHand.MAIN_HAND).consumesAction(),"no answer");
                mc.player.swing(InteractionHand.MAIN_HAND);
            }
            frame=v.released&&v.met;
        }
        if(v.ticks%40==0&&!frame&&actor.activity()!=WALK)
            log("PIER_FRAME "+v.view+" at="+actor.position()+" near="+near+" line="+mc.player.hasLineOfSight(actor)
                    +" lamp="+carrying+" act="+actor.activity()+" dist="+actor.distanceToSqr(s.x()+.5,66,s.z()+.5)
                    +" t="+t+" wet="+mc.level.isRaining());
        v.frames=frame?v.frames+1:0;
        if(v.frames<2)return false;
        for(String key:new String[]{"name","title","question","greet","talk","rain","night"})
            check(!actor.line(key).getString().startsWith("journey."),"missing lamp text "+key);
        log("PIER_PASS "+v.view+" body="+v.body+" inspected="+Integer.bitCount(v.seen)+" metres="+v.distance+
                " samples="+v.checks+" lamp="+carrying+" lift="+lift+" bend="+bend+" asked="+v.released);
        v.done=true;
        return true;
    }
}
