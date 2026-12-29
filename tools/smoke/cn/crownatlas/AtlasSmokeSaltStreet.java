package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SaltStreet.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** A single continuous walk from the pier, followed by separate observations
 * of the same two residents in changing weather and across a range unload.
 * No commands, forced chunks, resident overrides or clock changes here. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSaltStreet {
    private static final double X=-16368.5,Z=11773.5;
    private static final int[][] ROAD={
            {-14,200},{-28,200},{-28,188},{-28,176},{-28,170},{-15,170},{-3,170},
            {-1,168},{-1,155},{-1,147},{-7,147},{-20,146},{-30,146},{-40,146},
            {-40,136},{-47,133},{-60,131},{-58,128},{-62,124},{-62,119},{-62,124},
            {-58,128},{-49,131},{-38,134},{-26,134},{-13,134},{0,134},{13,134},{13,139}};
    private static final AABB PORT=new AABB(X-75,60,Z+108,X+30,82,Z+207);
    private static volatile AtlasSmokeSaltStreet active;
    private static int saltBody,bookBody;
    private final MinecraftServer host;
    private final UUID walker;
    private final String scene;
    private final Resident salter=new Resident(PAN),factor=new Resident(CRANE);
    private volatile String failure;
    private volatile boolean ready,boarded,ashore;
    private Vec3 prior;
    private double walked;
    private int samples,stable;
    private int index,age,ticks,pause,photos;
    private CompletableFuture<Boolean> picture;

    private AtlasSmokeSaltStreet(Minecraft mc,View view){
        host=mc.getSingleplayerServer();
        walker=mc.player.getUUID();
        scene=view.name().substring(view.name().lastIndexOf('_')+1);
    }
    static boolean matches(View v){return v.name().contains("_saltstreet_");}
    static boolean drive(Minecraft mc,Mark m){
        if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null||mc.isPaused())return false;
        if(active==null){
            if(!mc.player.onGround()||mc.player.position().distanceToSqr(m.position())>.4)return false;
            active=new AtlasSmokeSaltStreet(mc,m.view());
        }
        AtlasSmokeSaltStreet q=active;
        check(q.failure==null,q.failure);
        mc.options.hideGui=true;
        mc.options.keyUp.setDown(false);
        if(++q.age<32||!AtlasSmokeWeather.ready(mc,m.view()))return false;
        if(q.scene.equals("route"))return q.follow(mc);
        return q.ready&&q.photo(mc,q.scene);
    }
    static int arrive(ServerPlayer p){
        var q=active;
        check(q!=null&&q.ready&&p.getUUID().equals(q.walker),"missing salt street coverage");
        check(q.failure==null,q.failure);
        if(q.scene.equals("night")){
            saltBody=q.salter.body;
            bookBody=q.factor.body;
        }
        log("SALT_END scene="+q.scene+" samples="+q.samples+" walked="+q.walked+" boarded="+q.boarded+
                " ashore="+q.ashore+" photos="+q.photos+" "+q.salter+" "+q.factor);
        active=null;
        return q.photos;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent event){
        var q=active;
        if(q==null||event.phase!=TickEvent.Phase.END||event.getServer()!=q.host||q.failure!=null)return;
        try{q.observe(q.host.getPlayerList().getPlayer(q.walker));}
        catch(RuntimeException e){q.failure="salt "+q.scene+" "+e;}
    }
    private void observe(ServerPlayer p){
        check(p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.getAbilities().flying,"player left dry ground");
        samples++;
        var level=p.serverLevel();
        check(level.getForcedChunks().isEmpty(),"unexpected forced chunk");
        if(samples%20==1){
            var people=level.getEntitiesOfClass(Wayfarer.class,PORT,w->job(w.identity())!=null);
            for(var route:new Job[]{PAN,CRANE}){
                int count=0;
                for(var w:people)if(w.identity().equals(route.id())){
                    check(w.getUUID().equals(Wayfarer.stableId(level,route.id())),"wrong street UUID");
                    check(++count==1,"duplicate "+route.id());
                }
            }
        }
        if(scene.equals("route")){
            if(prior!=null){
                double step=p.position().subtract(prior).horizontalDistance();
                check(step<.95&&p.getY()>=65.95,"broken walk "+prior+" -> "+p.position());
                walked+=step;
            }
            prior=p.position();
            if(!boarded&&p.getY()>66.95&&p.onGround())
                for(var ship:level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(10)))
                    if(ship.aboard(p))boarded=true;
            if(boarded&&p.getX()<X-24&&p.getY()<66.05&&p.onGround())ashore=true;
        }
        boolean a=salter.sample(p,scene,saltBody),b=factor.sample(p,scene,bookBody);
        if(scene.equals("route"))ready=boarded&&ashore&&walked>=253&&a&&b;
        else{
            stable=a&&b?stable+1:0;
            ready=stable>=48;
        }
        if(samples%250==0)log("SALT_TRACE scene="+scene+" player="+p.position()+" metres="+walked+" "+
                salter+" "+factor);
    }
    private static final class Resident {
        final Job job;
        Vec3 previous;
        String state="absent";
        int body;
        double metres,loaded,empty;
        boolean bag,picked,dropped,away,returned;
        Resident(Job job){this.job=job;}
        boolean sample(ServerPlayer p,String scene,int original){
            var level=p.serverLevel();
            var actor=level.getEntity(Wayfarer.stableId(level,job.id()));
            if(scene.equals("away"))return actor==null&&original>0;
            if(!(actor instanceof Wayfarer w)){
                check(body==0,"vanished "+job.id());
                return false;
            }
            check(w.isAlive()&&!w.isInWaterOrBubble()&&w.identity().equals(job.id()),"unsafe "+job.id());
            check(body==0||body==w.getId(),"unexpected body change "+job.id());
            body=w.getId();
            double u=w.getX()-X,v=w.getZ()-Z;
            var act=w.activity();
            if(previous!=null){
                double step=w.position().subtract(previous).horizontalDistance();
                check(step<.6,"resident jumped "+previous+" -> "+w.position());
                metres+=step;
                if(w.hauling())loaded+=step;else empty+=step;
            }
            previous=w.position();
            state=act+"@"+round(u)+","+round(v);
            boolean ledger=job==CRANE&&(act==WORK||act==WALK);
            check(w.getOffhandItem().isEmpty()&&(ledger?w.getMainHandItem().is(Items.PAPER):
                    w.getMainHandItem().isEmpty()),"wrong hands "+job.id()+" "+act);
            if(job==CRANE)check(!w.hauling(),"factor carrying freight");
            if(!scene.equals("route")){
                boolean rain=scene.equals("cover");
                var stop=rain?job.point(0):job.rest();
                if(act!=(rain?SHELTER:REST)||hypot(stop.u()-u,stop.v()-v)>.52)return false;
                check(!w.hauling()&&!level.canSeeSky(w.blockPosition()),"uncovered "+job.id()+" "+state);
                return !scene.equals("return")||original>0&&original!=body;
            }
            var far=job.point(job.away());
            var home=job.point(0);
            boolean atFar=hypot(far.u()-u,far.v()-v)<.55,atHome=hypot(home.u()-u,home.v()-v)<.55;
            if(atFar&&act==WORK)away=true;
            if(away&&atHome&&act==WORK)returned=true;
            if(bag!=w.hauling()){
                bag=w.hauling();
                check(bag?atFar:atHome,"salt handed over outside work area "+state);
                if(bag)picked=true;else dropped=true;
            }
            return returned&&(job==PAN?picked&&dropped&&loaded>23&&empty>23:metres>148);
        }
        @Override public String toString(){
            return job.id()+"#"+body+" "+state+" metres="+round(metres)+" loaded="+round(loaded)+
                    " picked="+picked+" dropped="+dropped+" away="+away+" returned="+returned;
        }
    }
    private boolean follow(Minecraft mc){
        var p=mc.player;
        ++ticks;
        if(ticks%200==0)log("SALT_WALK index="+index+" age="+ticks+" feet="+p.position());
        check(ticks<3600,"blocked at "+index+" feet="+p.position());
        if(index==0){
            var gate=mc.level.getBlockState(SeaBerth.gate(6));
            if(!gate.is(Blocks.SPRUCE_FENCE_GATE)||!gate.getValue(BlockStateProperties.OPEN))return false;
        }
        int[] point=ROAD[index];
        double dx=X+point[0]-p.getX(),dz=Z+point[1]-p.getZ();
        if(pause==0&&hypot(dx,dz)>.32){
            look(mc,dx,-.06*hypot(dx,dz),dz);
            mc.options.keyUp.setDown(true);
            return false;
        }
        pause++;
        if(pause<4)return false;
        if(index==0){
            look(mc,-14,-1.75,0);
            if(!boarded||pause<18||!photo(mc,"deck"))return false;
        }else if(index==3){
            look(mc,5,-.35,0);
            if(!ashore||pause<16||!photo(mc,"crane"))return false;
        }else if(index==16||index==ROAD.length-1){
            boolean salt=index==16;
            if(picture==null){
                Wayfarer actor=null;
                for(var e:mc.level.entitiesForRendering())
                    if(e instanceof Wayfarer w&&w.identity().equals(salt?SALTER:FACTOR))actor=w;
                if(actor==null||actor.distanceTo(p)>14)return false;
                look(mc,actor.getX()-p.getX(),actor.getY()+1.05-p.getEyeY(),actor.getZ()-p.getZ());
                if(salt?(!actor.hauling()||actor.activity()!=WALK||actor.getZ()-Z<125||actor.distanceTo(p)>5.0):
                        (!ready||actor.activity()!=WORK||actor.actingFor(actor.tickCount)<26||
                                !actor.getMainHandItem().is(Items.PAPER)))return false;
            }
            if(!photo(mc,salt?"bundle":"ledger"))return false;
            if(!salt)return true;
        }else if(index==19){
            look(mc,-1,-.8,-3);
            if(pause<16||!photo(mc,"store"))return false;
        }
        index++;ticks=pause=0;
        return false;
    }
    private static void look(Minecraft mc,double dx,double dy,double dz){
        var p=mc.player;
        p.setYRot((float)toDegrees(atan2(-dx,dz)));
        p.setYHeadRot(p.getYRot());
        p.setXRot((float)-toDegrees(atan2(dy,hypot(dx,dz))));
    }
    private boolean photo(Minecraft mc,String label){
        if(picture==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-saltstreet_"+label+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe salt photo");
            var done=new CompletableFuture<Boolean>();
            picture=done;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    message->done.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!picture.isDone())return false;
        check(picture.join(),"missing salt screenshot");
        picture=null;
        photos++;
        return true;
    }
}
