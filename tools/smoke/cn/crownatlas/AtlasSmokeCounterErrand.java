package cn.crownatlas;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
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

/** No NPC fixture, forced clock, visibility bypass or customer input.
 * One observer watches a complete supply run of three existing residents. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCounterErrand {
    private static volatile AtlasSmokeCounterErrand active;
    private final ServerLevel level;
    private final UUID player;
    private final UUID[] actors;
    private final int[] seen={-1,-1,-1};
    private final Vec3 at;
    private final long coins;
    private final boolean block;
    private volatile int yielded,spoken;
    private Vec3 waiting,previous,cameraStep;
    private volatile double walked;
    private int state,age,resume;
    private volatile boolean clear;
    private int ticks,looks,chart,work,stuck,returning;
    private double metres,load,peak;
    private Vec3 last;
    private volatile int phase;
    private volatile int buyerId=-1;
    private volatile RuntimeException failure;
    private volatile int pictures;
    private CompletableFuture<Boolean> photo;

    private AtlasSmokeCounterErrand(ServerPlayer p,AtlasSmokeField.Mark mark){
        level=p.serverLevel();player=p.getUUID();at=mark.position();
        block=mark.view().name().endsWith("_wait");
        coins=VoyageBook.get(level).coins(player);
        actors=new UUID[]{Wayfarer.stableId(level,MarketLife.Job.FLETCHER.id),
                Wayfarer.stableId(level,CounterErrand.TOOLS),Wayfarer.stableId(level,CounterErrand.FEATHERS)};
    }
    static boolean matches(AtlasSmokeViews.View v){return v.name().equals("sky_fletching_lane")||v.name().equals("sky_fletching_wait");}
    static void begin(ServerPlayer p,AtlasSmokeField.Mark mark){active=new AtlasSmokeCounterErrand(p,mark);}
    @SubscribeEvent public static void close(net.minecraftforge.event.server.ServerStoppedEvent event){
        if(active!=null&&active.level.getServer()==event.getServer())active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent e){
        var s=active;
        if(s==null||s.failure!=null||e.phase!=TickEvent.Phase.END||e.getServer()!=s.level.getServer())return;
        try{s.observe(e.getServer().getPlayerList().getPlayer(s.player));}
        catch(RuntimeException failure){s.failure=failure;}
    }
    private Wayfarer watch(int index){
        var e=level.getEntity(actors[index]);
        if(e==null){check(seen[index]<0&&ticks<250,"absent resident "+index);return null;}
        check(e instanceof Wayfarer&&e.isAlive()&&!e.noPhysics&&!e.isInWaterOrBubble()&&!e.isPassenger()&&
                (seen[index]<0||e.getId()==seen[index]),"unsafe/changed resident "+index);
        seen[index]=e.getId();
        return (Wayfarer)e;
    }
    private static boolean counter(Wayfarer buyer,Wayfarer keeper,double z){
        return buyer.activity()==IDLE&&keeper.activity()==IDLE&&buyer.onGround()&&keeper.onGround()&&
                buyer.distanceToSqr(keeper)<=1.96&&buyer.hasLineOfSight(keeper)&&
                abs(buyer.getZ()-z)<.32&&abs(buyer.getX()+43.5)<.27&&abs(keeper.getX()+42.5)<.23&&
                abs(Mth.wrapDegrees(buyer.getYRot()+90))<26&&abs(Mth.wrapDegrees(keeper.getYRot()-90))<26;
    }
    private void pair(Wayfarer buyer,Wayfarer keeper,boolean tools){
        if(!counter(buyer,keeper,tools?-1527.5:-1546.5))return;
        var in=tools?Items.ARROW:Items.STICK;var out=tools?Items.STICK:Items.ARROW;
        if(buyer.getMainHandItem().is(in)&&keeper.getMainHandItem().is(out))looks++;
        if(!buyer.getMainHandItem().is(out)||!keeper.getMainHandItem().is(in))return;
        check(looks>=14&&work>=30,"unobserved handover "+looks+" prior="+work);
        log("MARKET_HANDOFF "+keeper.identity()+" t="+ticks+" buyer="+buyer.position()+" keeper="+keeper.position()+" presented="+looks);
        chart+=looks;looks=0;phase++;
    }
    private void observe(ServerPlayer p){
        check(++ticks<2600&&p!=null&&!p.getAbilities().flying&&(block||p.position().distanceToSqr(at)<.02)&&
                level.getForcedChunks().isEmpty()&&VoyageBook.get(level).coins(player)==coins,
                "errand timeout, camera or purse change t="+ticks+" at="+last+" phase="+phase+" photos="+pictures);
        var a=watch(0);var tool=watch(1);var arrow=watch(2);
        if(a==null||tool==null||arrow==null)return;
        buyerId=a.getId();
        var here=a.position();
        check(!a.getBoundingBox().intersects(tool.getBoundingBox())&&!a.getBoundingBox().intersects(arrow.getBoundingBox())&&
                !level.getBlockCollisions(a,a.getBoundingBox().deflate(.02)).iterator().hasNext(),"blocked customer "+here);
        if(last!=null){
            double step=here.subtract(last).horizontalDistance();
            peak=max(step,peak);metres+=step;
            check(step<.24&&abs(here.y-last.y)<.63,"jumping "+last+" to "+here);
            stuck=a.activity()==WALK&&step<.002?stuck+1:0;
            check(stuck<48,"walking in place "+here);
            if(phase==1&&a.activity()==WALK){
                check(a.getMainHandItem().is(Items.STICK),"lost shaft at "+here);
                load+=step;
            }
        }
        last=here;
        if(block){
            var pos=p.position();
            // A server tick can consume several consecutive client moves.
            // Each input step is bounded in camera(), and their sum bounds
            // the visitor here even when the whole short walk is coalesced.
            if(previous!=null)check(abs(pos.z-at.z)<.1&&pos.x<=previous.x+.01&&
                    at.x-pos.x<=walked+.39&&at.x-pos.x<3.35&&
                    (spoken>=25||pos.distanceToSqr(at)<.02),"unexpected sidestep "+previous+" -> "+pos+" walk="+walked+" spoken="+spoken);
            previous=pos;
            check(!p.getBoundingBox().intersects(a.getBoundingBox()),"customer pushed through visitor");
            if(a.busy()){
                check(yielded>=20&&a.speakingTo(p)&&a.activity()==TALK&&a.position().distanceToSqr(waiting)<.01,"displaced speaker");
                spoken++;
            }else if(!clear&&work>=25&&a.activity()==IDLE&&a.distanceToSqr(p)<8&&here.z<at.z){
                if(++yielded==8)waiting=here;
                if(yielded>8)check(waiting.distanceToSqr(here)<.015,"sliding through visitor");
            }
            if(clear&&resume==0&&here.z>at.z+.60){
                check(spoken>=25&&yielded>=20&&pos.x<at.x-2&&walked>=2&&a.activity()==WALK,"customer never released");
                resume=ticks;
                log("MARKET_CLEAR wait="+yielded+" talk="+spoken+" at="+here+" shifted="+pos);
            }
        }
        if(ticks%140==0)log("MARKET_WALK t="+ticks+" phase="+phase+" at="+here+" "+a.activity()+" hand="+a.getMainHandItem()+
                " tools="+tool.position()+" "+tool.activity()+" feathers="+arrow.position()+" "+arrow.activity()+" m="+metres+" load="+load);
        if(phase==0){
            if(a.activity()==WORK&&a.distanceToSqr(-39.5,164,-1546.5)<1)work++;
            pair(a,tool,true);
        }else if(phase==1){
            pair(a,arrow,false);
        }else if(phase==2){
            if(a.activity()==WALK&&a.getMainHandItem().is(Items.ARROW))returning++;
            if(a.distanceToSqr(-33.5,163,-1541.5)<.77&&a.activity()==IDLE){
                check(returning>115&&load>18&&metres>59&&chart>=28,"abbreviated return "+metres+" / "+load+" / "+returning);
                phase=3;
            }
        }
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null)return false;
        if(s.failure!=null)throw s.failure;
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null||s.buyerId<0)return false;
        return s.camera(mc);
    }
    private boolean camera(Minecraft mc){
        if(photo!=null&&photo.isDone()){check(photo.join(),"missing market evidence");photo=null;pictures++;}
        var p=mc.player;
        if(block){
            var here=p.position();
            if(cameraStep!=null){
                double step=here.subtract(cameraStep).horizontalDistance();
                check(step<.38&&abs(here.y-cameraStep.y)<.63&&abs(here.z-at.z)<.1,
                        "visitor shortcut "+cameraStep+" -> "+here);
                walked+=step;
            }
            cameraStep=here;
        }
        if(pictures==4)return phase==3;
        if(!(mc.level.getEntity(buyerId) instanceof Wayfarer buyer))return false;
        if(block&&!clear&&yielded>=16){question(mc,buyer);return false;}
        if(mc.screen!=null)return false;
        var d=buyer.getEyePosition().subtract(p.getEyePosition()).add(.35,-.51,0);
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,15));p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(-d.y,d.horizontalDistance())));
        if(photo!=null||abs(Mth.wrapDegrees(yaw-p.getYRot()))>2||!p.hasLineOfSight(buyer))return false;
        boolean frame=switch(pictures){
            case 0 -> phase==0&&present(mc,buyer,1);
            case 1 -> phase==1&&buyer.getMainHandItem().is(Items.STICK)&&buyer.activity()==WALK&&
                    abs(buyer.getZ()+1537.5)<1.6;
            case 2 -> phase==1&&present(mc,buyer,2);
            case 3 -> phase==2&&buyer.getMainHandItem().is(Items.ARROW)&&buyer.activity()==WALK&&
                    abs(buyer.getZ()+1541.5)<.48&&buyer.getX()>-43.2&&buyer.getX()<-40;
            default -> false;
        };
        if(frame){
            log("MARKET_FRAME "+(pictures+1)+" at="+p.position()+" buyer="+buyer.position());
            photo=AtlasSmokePackTurn.capture(mc,"supply_"+(pictures+1));
        }
        return false;
    }
    private void question(Minecraft mc,Wayfarer a){
        check(++age<185&&mc.gameMode!=null,"market talk timeout "+state);
        var p=mc.player;
        mc.options.keyUp.setDown(false);
        switch(state){
            case 0 -> {
                var d=a.getEyePosition().subtract(p.getEyePosition());
                float target=(float)toDegrees(atan2(-d.x,d.z));
                p.setYRot(Mth.approachDegrees(p.getYRot(),target,14));p.setYHeadRot(p.getYRot());
                p.setXRot((float)toDegrees(atan2(.12-d.y,d.horizontalDistance())));
                if(yielded<23||a.activity()!=IDLE||p.distanceToSqr(a)>2.9*2.9||!p.hasLineOfSight(a)||
                        !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=a)break;
                check(mc.gameMode.interact(p,a,InteractionHand.MAIN_HAND).consumesAction(),"ordinary conversation failed");
                p.swing(InteractionHand.MAIN_HAND);
                state=1;
            }
            case 1 -> {
                if(!(mc.screen instanceof TravellerClient.Conversation ui)||spoken<13)break;
                check(!ui.isPauseScreen()&&ui.talkingTo(a),"wrong fletcher");
                AtlasSmokeTalk.click(ui,"redwork.2.question");
                state=2;
            }
            case 2 -> {
                if(spoken<34)break;
                check(mc.screen instanceof TravellerClient.Conversation,"lost answer");
                AtlasSmokeTalk.click((TravellerClient.Conversation)mc.screen,"stop");
                state=3;
            }
            case 3 -> {
                if(mc.screen!=null||a.activity()==TALK)break;
                p.setYRot(Mth.approachDegrees(p.getYRot(),90,12));p.setYHeadRot(p.getYRot());
                p.setXRot(4);
                if(abs(Mth.wrapDegrees(p.getYRot()-90))>.1f)break;
                // Stop on the paving. The lamp post at x=-47 lies directly
                // behind it and blocks the view of the first handover.
                if(p.getX()>=at.x-2)mc.options.keyUp.setDown(true);
                else clear=true;
            }
        }
    }
    private boolean present(Minecraft mc,Wayfarer a,int i){
        if(!(mc.level.getEntity(seen[i]) instanceof Wayfarer b))return false;
        return b.activity()==IDLE&&a.activity()==IDLE&&a.getMainHandItem().is(i==1?Items.ARROW:Items.STICK)&&
                b.getMainHandItem().is(i==1?Items.STICK:Items.ARROW)&&mc.player.hasLineOfSight(b);
    }
    static int arrive(ServerPlayer p){
        var s=active;
        check(s!=null&&s.phase==3&&s.failure==null&&s.pictures==4&&(!s.block||s.resume>0)&&s.player.equals(p.getUUID()),"incomplete supply round");
        log("MARKET_ERRAND_OK t="+s.ticks+" visitor="+s.last+" handoffs=2 load="+s.load+" distance="+s.metres+
                " peak="+s.peak+" coins="+s.coins+" photos="+s.pictures);
        active=null;
        return 4;
    }
}
