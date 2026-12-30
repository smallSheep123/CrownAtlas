package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import cn.crownatlas.AtlasSmokeField.Mark;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** A single normal schedule read before the bodies exist. Then natural
 * admission, approach, reloading the packs and turning back in real time. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePackTurn {
    private static final String[] LABELS={"grain","knot","herbs","return"};
    private static volatile AtlasSmokePackTurn active;
    private final UUID player,person,animal;
    private final ServerLevel level;
    private final Vec3 origin;
    private final AtlasSmokePackTalk talk;
    private volatile int h=-1,m=-1,photos;
    private volatile boolean done;
    private volatile String fault;
    private int ticks,handled,eating,swap,stopped,grounded,aimed;
    private double distance,peak,edge;
    private Vec3 hand,hoof;
    private CompletableFuture<Boolean> shot;

    private AtlasSmokePackTurn(ServerPlayer p,Mark at){
        level=p.serverLevel();origin=at.position();player=p.getUUID();
        talk=at.view().name().equals("sky_bale_talk")?new AtlasSmokePackTalk():null;
        person=Wayfarer.stableId(level,PackRoad.GUIDE);
        animal=Wayfarer.stableId(level,PackRoad.BEAST);
        var budget=PackTrain.budget(level);
        check(level.getServer().getWorldData().getLevelName().startsWith("AtlasQA-")&&
                (budget==null||budget.visits()==0&&!budget.present())&&
                level.getEntity(person)==null&&level.getEntity(animal)==null,"requires a fresh QA world");
        var clock=new PackRoad.Clock();
        clock.phase=PackRoad.back()-400;
        try{
            var ctor=PackTrain.class.getDeclaredConstructor(CompoundTag.class);
            ctor.setAccessible(true);
            level.getDataStorage().set(PackTrain.KEY,ctor.newInstance(clock.write(level.getGameTime())));
        }catch(ReflectiveOperationException failure){throw new IllegalStateException(failure);}
        log("PACK_TURN_FIXTURE clockOnly=true phase="+clock.phase+" camera="+origin);
    }
    static boolean matches(View view){return view.name().equals("sky_bale_turn")||view.name().equals("sky_bale_talk");}
    static void begin(ServerPlayer p,Mark at){active=new AtlasSmokePackTurn(p,at);}
    @SubscribeEvent
    public static void stop(net.minecraftforge.event.server.ServerStoppedEvent event){
        if(active!=null&&active.level.getServer()==event.getServer())active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event){
        var s=active;
        if(s==null||s.fault!=null||s.done||s.level.getServer()!=event.getServer()||event.phase!=TickEvent.Phase.END)return;
        try{s.sample(event.getServer().getPlayerList().getPlayer(s.player));}
        catch(RuntimeException failure){s.fault=failure.toString();}
    }
    private void sample(ServerPlayer p){
        check(++ticks<1750,"turn timeout hand="+hand+" hoof="+hoof+" photos="+photos);
        check(p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&origin.distanceTo(p.position())<.16&&
                !p.getAbilities().flying&&level.getForcedChunks().isEmpty(),"camera or tickets changed");
        var a=(Wayfarer)level.getEntity(person);
        var b=(PackMule)level.getEntity(animal);
        if(a==null||b==null){
            check(h==-1&&a==null&&b==null&&ticks<240,"pair missing");
            return;
        }
        if(h<0){h=a.getId();m=b.getId();check(b.grain()&&a.getX()<752,"missed approach");}
        check(a.isAlive()&&b.isAlive()&&a.getId()==h&&b.getId()==m&&b.handler()==h&&
                !b.isVehicle()&&!b.hasChest()&&!b.isLeashed()&&!b.isSaddleable()&&!b.shouldBeSaved(),"pair changed");
        check(!a.noPhysics&&!b.noPhysics&&!a.getBoundingBox().intersects(b.getBoundingBox())&&
                !p.getBoundingBox().intersects(b.getBoundingBox())&&!p.getBoundingBox().intersects(a.getBoundingBox())&&
                !level.getBlockCollisions(a,a.getBoundingBox().deflate(.01)).iterator().hasNext()&&
                !level.getBlockCollisions(b,b.getBoundingBox().deflate(.01)).iterator().hasNext(),"turn clipping");
        if(hand!=null){
            var g=a.position().subtract(hand);var t=b.position().subtract(hoof);
            peak=max(peak,max(g.horizontalDistance(),t.horizontalDistance()));
            check(peak<.185&&abs(g.y)<.62&&abs(t.y)<.62,"warp on turn");
            distance+=t.horizontalDistance();
        }
        if(a.onGround()&&b.onGround())grounded++;
        int offset=PackTrain.budget(level).phase()-PackRoad.back();
        if(talk!=null)talk.sample(p,a,b,offset);
        if(offset>=1&&offset<=PackRoad.REST){
            check(a.position().distanceTo(hand)<.015&&b.position().distanceTo(hoof)<.015,"moving at unload");
            stopped++;
            boolean work=a.activity()==Wayfarer.Activity.WORK;
            if(work&&offset>46){
                float look=(float)toDegrees(atan2(a.getX()-b.getX(),b.getZ()-a.getZ()));
                check(abs(Mth.wrapDegrees(a.getYRot()-look))<3,"facing away from load");
                handled++;
            }
            if(b.isEating())eating++;
            if(!b.grain()&&swap==0){
                check(work&&offset==PackRoad.REST/2+1,"swapped outside knot");
                swap=ticks;
            }
        }
        check(b.grain()==(swap==0),"duplicate swap");
        hand=a.position();hoof=b.position();edge=max(edge,hoof.x);
        if(ticks%100==1)log("PACK_TURN t="+ticks+" offset="+offset+" hand="+hand+" hoof="+hoof+
                " handling="+handled+" eating="+eating+" photos="+photos);
        if(swap!=0&&hoof.x<750&&hand.x<749)done=true;
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null||mc.player==null||mc.level==null||s.talk==null&&mc.screen!=null||mc.getOverlay()!=null)return false;
        check(s.fault==null,s.fault);
        return s.client(mc);
    }
    private boolean client(Minecraft mc){
        mc.options.hideGui=true;
        if(shot!=null&&shot.isDone()){check(shot.join(),"turn photo");photos++;aimed=0;shot=null;}
        if(done&&shot==null){check(photos==4,"incomplete turn shots "+photos);return true;}
        if(!(mc.level.getEntity(h) instanceof Wayfarer a)||!(mc.level.getEntity(m) instanceof PackMule b))return false;
        var p=mc.player;
        check(person.equals(a.getUUID())&&animal.equals(b.getUUID()),"client turn identity");
        if(talk!=null&&talk.client(mc,a,b,photos))return false;
        var target=a.position().lerp(b.position(),.5).add(0,1,0);
        var delta=target.subtract(p.getEyePosition());
        float yaw=(float)toDegrees(atan2(-delta.x,delta.z));
        float face=Mth.approachDegrees(p.getYRot(),yaw,14);
        p.setYRot(face);p.setYHeadRot(face);
        p.setXRot((float)toDegrees(atan2(-delta.y,delta.horizontalDistance())));
        boolean work=a.activity()==Wayfarer.Activity.WORK;
        boolean frame=switch(photos){
            case 0 -> b.grain()&&a.getX()>763.2&&a.getX()<767.9;
            case 1 -> b.grain()&&work&&b.isEating();
            case 2 -> !b.grain()&&work&&!b.isEating();
            case 3 -> !b.grain()&&a.getX()<768&&a.getZ()<37&&b.getZ()<37;
            default -> false;
        };
        aimed=frame&&abs(Mth.wrapDegrees(face-yaw))<3&&p.hasLineOfSight(a)&&p.hasLineOfSight(b)?aimed+1:0;
        if(shot==null&&aimed==6)shot=capture(mc,talk==null?LABELS[photos]:"talk_"+LABELS[photos]);
        return false;
    }
    static CompletableFuture<Boolean> capture(Minecraft mc,String label){
        var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        var file=dir.resolve("atlas-pack_"+label+".png");
        check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"unsafe turn photo");
        var pending=new CompletableFuture<Boolean>();
        Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                result->pending.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        return pending;
    }
    static int arrive(ServerPlayer p){
        var s=active;
        check(s!=null&&s.done&&s.player.equals(p.getUUID())&&s.fault==null,"missing turn scene");
        var budget=PackTrain.budget(s.level);
        check(s.hand.x<s.hoof.x&&s.stopped==PackRoad.REST&&s.handled>125&&s.eating>=63&&s.swap>0&&
                s.photos==4&&s.grounded>630&&s.distance>51&&s.edge>771&&
                budget.visits()==1&&budget.retired()==0&&budget.queries()<300,"bad turnaround "+budget);
        log("PACK_TURN_END ticks="+s.ticks+" photos="+s.photos+" grounded="+s.grounded+
                " work="+s.handled+" rest="+s.stopped+" change="+s.swap+" metres="+s.distance+
                " edge="+s.edge+" peak="+s.peak+" "+budget);
        active=null;return s.photos+(s.talk==null?0:s.talk.finish());
    }
}
