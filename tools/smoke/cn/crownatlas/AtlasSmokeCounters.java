package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Only the visitor moves between scenes. All sellers have to arrive through
 * the ordinary visibility gate and travel under their own movement control. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCounters {
    private AtlasSmokeCounters(){}
    private static volatile Visit active;
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent e){
        var s=active;
        if(s!=null&&s.level.getServer()==e.getServer())active=null;
    }
    static void visit(ServerPlayer p,View v){
        var last=active;
        if(last!=null){
            if(last.failure!=null)throw last.failure;
            check(last.done,"unfinished counter "+last.name);
        }
        active=v.name().contains("_counter_")?new Visit(p,v.name(),last):null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event){
        var s=active;
        if(s==null||s.failure!=null||s.done||event.phase!=TickEvent.Phase.END||s.level.getServer()!=event.getServer())return;
        try{s.observe();}catch(RuntimeException fail){s.failure=fail;}
    }

    // One observer per city. No camera turn until all sellers have arrived
    // off-screen, their client identities agree and every leg is passable.
    private static final class Census {
        final CounterFolk.Member[] sellers;
        final HashSet<Integer> towns;
        final int[] bodies;
        int total,nodes;
        boolean complete;
        Census(int town,Visit prior){
            sellers=CounterFolk.ALL.stream().filter(m->m.town()==town).toArray(CounterFolk.Member[]::new);
            bodies=new int[sellers.length];
            var c=prior==null?null:prior.census;
            towns=c==null?new HashSet<>():new HashSet<>(c.towns);
            check(towns.add(town),"repeated census district "+town);
            total=(c==null?0:c.total)+sellers.length;
            nodes=c==null?0:c.nodes;
        }
        boolean observe(Visit v,int count,CounterDistrict.Budget b){
            if(v.ticks<40||b.districts()!=1||count!=sellers.length||b.live()!=count)return false;
            for(int i=0;i<sellers.length;i++){
                var m=sellers[i];
                var e=v.level.getEntity(Wayfarer.stableId(v.level,m.id()));
                if(!(e instanceof Wayfarer a)||!a.identity().equals(m.id()))return false;
                if(complete)check(a.getId()==bodies[i],"replaced seller "+m.id());
                bodies[i]=a.getId();
            }
            if(complete)return true;
            int observed=0,initial=v.checks;
            for(var m:sellers){
                var route=m==v.seller?v.path:CounterRoute.at(m);
                if(m!=v.seller&&!v.ground(route)){v.checks=initial;return false;}
                observed+=route.stops().length;
            }
            nodes+=observed;
            check(b.made()==total&&b.retired()==total-count,"unexpected churn "+b);
            if(towns.size()==24)check(total==50&&nodes==333,"incomplete markets");
            complete=true;
            return true;
        }
        boolean tracked(Minecraft mc){
            for(int i=0;i<sellers.length;i++){
                if(!(mc.level.getEntity(bodies[i]) instanceof Wayfarer a)||!a.identity().equals(sellers[i].id()))return false;
                check(!a.line("name").getString().startsWith("journey."),"missing name "+a.identity());
            }
            return true;
        }
    }

    private static final class Visit {
        final ServerLevel level;
        final ServerPlayer player;
        final CounterFolk.Member seller;
        final StreetLifeRoutes.Route path;
        final String name,phase;
        final UUID uuid;
        final boolean same;
        final Census census;
        final AtlasSmokeCounterFrames frames;
        volatile RuntimeException failure;
        volatile int body=-1,talking,ticks;
        volatile boolean done,working,action,requested,released;
        volatile String report;
        Vec3 last,held;
        int still,checks,oldCrew;
        double walked;
        // Client only.
        int asked,aimed;
        CompletableFuture<Boolean> saved;
        Visit(ServerPlayer player,String name,Visit previous){
            this.player=player;this.name=name;level=player.serverLevel();
            var fields=name.split("_");
            seller=CounterFolk.member("stall/"+fields[2]+"/"+fields[3]);
            phase=fields[4];path=CounterRoute.at(seller);
            frames=phase.equals("frames")?new AtlasSmokeCounterFrames(seller):null;
            uuid=Wayfarer.stableId(level,seller.id());
            same=previous!=null&&previous.seller==seller;
            if(same)body=previous.body;
            census=phase.equals("census")?new Census(seller.town(),previous):null;
        }
        boolean ground(StreetLifeRoutes.Route path){
            var stops=path.stops();
            for(var p:stops){
                for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2)
                    if(!level.hasChunk((p.x()+i)>>4,(p.z()+j)>>4))return false;
            }
            for(int i=1;i<stops.length;i++){
                var a=stops[i];var b=stops[a.parent()];
                double y=a.y();
                for(int j=0;j<=8;j++){
                    var p=StreetLifeGround.footing(level,a.x()+.5+(b.x()-a.x())*j/8.,y,a.z()+.5+(b.z()-a.z())*j/8.);
                    check(p!=null&&abs(p.y-y)<=.601,"counter obstruction "+name+" leg="+i+" sample="+j);
                    y=p.y;checks++;
                }
            }
            return true;
        }
        boolean at(Wayfarer a,int index){
            var p=path.stops()[index];
            return a.onGround()&&abs(a.getY()-p.y())<.85&&hypot(a.getX()-p.x()-.5,a.getZ()-p.z()-.5)<.35&&
                    abs(Mth.wrapDegrees(a.getYRot()-p.facing()))<12;
        }
        boolean talking(Wayfarer a){
            if(a.speakingTo(player)){
                check(requested&&a.activity()==TALK,"unrequested conversation");
                if(held==null)held=a.position();
                else check(a.distanceToSqr(held)<.015,"left conversation");
                talking++;
                return false;
            }
            return released&&talking>=24&&!a.busy()&&a.activity()==WALK&&a.distanceToSqr(held)>.15;
        }
        void observe(){
            check(++ticks<1600,"counter timeout "+name+" at="+last+" talk="+talking+" report="+report);
            var budget=CounterDistrict.budget(level);
            int count=0;
            var ids=new HashSet<String>();
            Wayfarer a=null;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer w){
                var m=CounterFolk.member(w.identity());
                if(m==null){
                    if(w.identity().startsWith("redwork/"))oldCrew|=switch(w.identity()){
                        case "redwork/0"->1;case "redwork/1"->2;case "redwork/2"->4;default->0;
                    };
                    continue;
                }
                check(ids.add(m.id())&&w.isAlive()&&!w.isInWaterOrBubble(),"duplicate or invalid "+m.id());
                if(ticks>40)check(m.town()==seller.town(),"remote seller "+m.id());
                count++;
                if(m==seller)a=w;
            }
            check(level.getForcedChunks().isEmpty()&&budget.peak()<=3&&budget.made()-budget.retired()==budget.live(),
                    "counter budget "+budget);
            if(ticks%160==0)log("COUNTER_TRACE view="+name+" age="+ticks+" pos="+last+" talk="+talking+
                    " state="+(a==null?"absent":a.activity())+" shift="+level.isRaining()+" "+budget);
            if(a==null){check(body<0&&ticks<460,"missing "+name+" "+budget);return;}
            check(uuid.equals(a.getUUID())&&(body<0||a.getId()==body),"replaced "+seller.id());
            body=a.getId();
            if(last!=null){
                var d=a.position().subtract(last);
                double step=d.horizontalDistance();
                check(step<.45&&abs(d.y)<.76,"counter jump "+name+" delta="+d);
                still=a.activity()==WALK&&step<.008?still+1:0;
                check(still<70,"counter blocked "+name+" at="+last);
                walked+=step;
            }
            last=a.position();
            if(checks==0&&!ground(path))return;
            working=a.activity()==WORK&&at(a,seller.counter());
            boolean ok=switch(phase){
                case "census" -> census.observe(this,count,budget);
                case "lane" -> a.activity()==WALK&&walked>.35&&count==3;
                case "work","frames" -> working;
                case "talk" -> talking(a);
                case "in" -> {
                    if(a.activity()!=SHELTER||!at(a,seller.wet())||!level.isRaining())yield false;
                    var head=BlockPos.containing(a.getEyePosition());
                    int h=level.getHeight(Heightmap.Types.MOTION_BLOCKING,head.getX(),head.getZ());
                    check(seller.roof()&&h>head.getY()&&h<=head.getY()+5&&!level.isRainingAt(head),"exposed shelter "+name);
                    yield !same||walked>.6;
                }
                case "coat" -> !seller.roof()&&working&&level.isRainingAt(BlockPos.containing(a.getEyePosition()));
                case "out" -> same&&!level.isRaining()&&working&&walked>.6;
                case "rest" -> same&&a.activity()==REST&&at(a,0)&&walked>1.5;
                default -> throw new IllegalArgumentException(name);
            };
            if(ok&&ticks>=40){
                check(budget.districts()==1&&budget.live()==count,"empty or stale district "+budget);
                if(seller.town()==2&&phase.equals("work")){
                    int other=2-seller.index();
                    if((oldCrew&(1<<other))==0)return;
                    var neighbour=level.getEntity(Wayfarer.stableId(level,"redwork/"+other));
                    if(neighbour==null)return;
                    check(neighbour.distanceToSqr(a)>2.5,"counter overlaps craft worker");
                }
                if(phase.equals("rest"))check(budget.retired()>=7&&budget.probes()>0,"no turnover "+budget);
                report="view="+name+" id="+seller.id()+" feet="+last+" state="+a.activity()+" ticks="+ticks+
                        " walked="+walked+" checks="+checks+" talk="+talking+" "+budget;
                action=true;
            }
        }
    }

    private static Wayfarer actor(Minecraft mc,Visit s){
        return mc.level!=null&&mc.level.getEntity(s.body) instanceof Wayfarer a&&
                s.uuid.equals(a.getUUID())&&s.seller.id().equals(a.identity())?a:null;
    }
    static boolean ready(Minecraft mc,View v){
        var s=active;
        if(s==null||!s.name.equals(v.name()))return true;
        if(s.failure!=null)throw s.failure;
        var a=actor(mc,s);
        if(a==null||s.ticks<40)return false;
        if(s.census!=null&&(!s.action||!s.census.tracked(mc)))return false;
        var d=a.position().add(s.frames==null?0:.32,1.08,0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)toDegrees(atan2(-d.x,d.z)));
        mc.player.setYHeadRot(mc.player.getYRot());
        mc.player.setXRot((float)-toDegrees(atan2(d.y,d.horizontalDistance())));
        if(s.phase.equals("talk")&&!s.requested&&s.working&&++s.aimed>6&&a.activity()==WORK&&
                mc.hitResult instanceof EntityHitResult h&&h.getEntity()==a&&mc.player.distanceToSqr(a)<8&&mc.player.hasLineOfSight(a)){
            s.requested=true;
            check(mc.gameMode.interact(mc.player,a,InteractionHand.MAIN_HAND).consumesAction(),"refused counter");
            mc.player.swing(InteractionHand.MAIN_HAND);
            return false;
        }
        return true;
    }
    static boolean framed(Minecraft mc,View v){
        var s=active;
        if(s==null||!s.name.equals(v.name()))return true;
        if(s.failure!=null)throw s.failure;
        if(!s.action)return false;
        var a=actor(mc,s);
        if(a==null||!mc.player.hasLineOfSight(a))return false;
        var wanted=switch(s.phase){
            case "lane","talk" -> WALK;
            case "rest" -> REST;
            case "in" -> SHELTER;
            default -> WORK;
        };
        if(s.census==null&&a.activity()!=wanted)return false;
        if(s.frames!=null&&!s.frames.complete(a))return false;
        if(s.frames==null&&s.census==null&&wanted==WORK){
            if(s.phase.equals("coat")&&!RainWrap.wearing(a))return false;
            int number=s.seller.number(),period=CounterHands.period(number);
            float elapsed=a.actingFor(a.tickCount);
            float cycle=(elapsed+CounterHands.offset(number))%period*(168f/period);
            if(elapsed<10||cycle>116||cycle%62<10||cycle%62>40)return false;
            check(a.getMainHandItem().is(s.seller.hand(WORK)),"wrong wares "+s.name);
        }
        for(var field:new String[]{"name","title","question","talk"})
            check(!a.line(field).getString().startsWith("journey."),"missing "+s.name+" "+field);
        if(s.census!=null)log("COUNTER_CENSUS view="+s.name+" local="+s.census.sellers.length+
                " cities="+s.census.towns.size()+" sellers="+s.census.total+" stops="+s.census.nodes);
        log("COUNTER_BUDGET "+s.report+" client="+a.activity()+" fps="+mc.getFps());
        s.done=true;
        return true;
    }
    static boolean dialogue(Minecraft mc,View v){
        var s=active;
        if(s==null||!s.name.equals(v.name()))return false;
        if(s.failure!=null)throw s.failure;
        if(!(mc.screen instanceof TravellerClient.Conversation ui))return false;
        var a=actor(mc,s);
        check(s.requested&&ui.talkingTo(a)&&a.line("name").getString().equals(ui.getTitle().getString()),"wrong seller");
        if(s.talking>=8&&s.asked==0){click(ui,s.seller.stem()+".question");s.asked=s.talking;}
        if(s.asked>0&&s.talking>=s.asked+18&&s.saved==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-"+s.name+"-answer.png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"answer exists "+file);
            s.saved=new CompletableFuture<>();
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->s.saved.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(s.saved!=null&&s.saved.isDone()&&!s.released){
            check(s.saved.join(),"missing answer image");
            log("COUNTER_TALK seller="+s.seller.id()+" held="+s.talking);
            s.released=true;
            click(ui,"stop");
        }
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
}
