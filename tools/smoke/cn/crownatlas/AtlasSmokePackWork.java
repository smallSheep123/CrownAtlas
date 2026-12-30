package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** From one normal field mark, let the actual timetable bring the pack
 * train past us. Server callbacks observe only; no generated task or pay. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePackWork {
    private static volatile AtlasSmokePackWork active;
    private final UUID player,leader,animal;
    private volatile ServerLevel level;
    private final boolean reload,shelter;
    private volatile int parked;
    private int beforeBreak,walkedBefore;
    private volatile AtlasSmokePackResume resume;
    private int missing;
    private boolean normal,bridge,receipt;
    private final int jumps;
    private volatile Vec3 last;
    private Vec3 source;
    private volatile RuntimeException fault;
    private volatile int h=-1,m=-1,left=72,paid,accepts;
    private volatile boolean warned,quit,asked;
    private boolean returned,read;
    private int ticks,marks,apart;
    private volatile boolean waited;
    private final ArrayDeque<Vec3> trail=new ArrayDeque<>();
    private double metres;
    private enum Stage { INTRO, ROAD, ANSWER, REOPEN, TAKE, RECALL, LEAVE, RETRY, ACCEPT, WAIT, TRAIL, DEFER, APPROACH, CLAIM, PAID }
    private volatile Stage stage=Stage.INTRO;
    private boolean jumped;
    private int age,shots;
    private CompletableFuture<Boolean> capture;

    private AtlasSmokePackWork(ServerPlayer p,Mark at){
        level=p.serverLevel();player=p.getUUID();last=at.position();
        reload=at.view().name().equals("sky_hire_resume");
        shelter=at.view().name().equals("rain_hire_pause");
        if(shelter)AtlasSmokePackBay.clock(p,66,true);
        leader=Wayfarer.stableId(level,PackRoad.GUIDE);animal=Wayfarer.stableId(level,PackRoad.BEAST);
        jumps=p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
    }
    static boolean matches(View v){return v.name().equals("sky_hire_walk")||v.name().equals("sky_hire_resume")||v.name().equals("rain_hire_pause");}
    static void begin(ServerPlayer p,Mark at){active=new AtlasSmokePackWork(p,at);}
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppedEvent e){
        var s=active;
        if(s!=null&&e.getServer()==s.level.getServer()&&(s.resume==null||!s.resume.offline()))active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void joined(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event){
        var s=active;
        if(s==null||s.fault!=null||s.resume==null||!s.resume.offline()||
                !(event.getEntity() instanceof ServerPlayer p))return;
        try{
            s.resume.login(p);
            check(s.level.getServer()!=p.serverLevel().getServer()&&s.h>=0&&s.m>=0&&
                    s.leader.equals(Wayfarer.stableId(p.serverLevel(),PackRoad.GUIDE))&&
                    s.animal.equals(Wayfarer.stableId(p.serverLevel(),PackRoad.BEAST)),"different route identities");
            s.h=s.m=-1;s.missing=0;
            s.level=p.serverLevel();
        }catch(RuntimeException bad){s.fault=bad;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event){
        var s=active;
        if(s==null||s.resume!=null&&s.resume.offline()||s.level.getServer()!=event.getServer()||event.phase!=TickEvent.Phase.END||s.fault!=null)return;
        try{s.sample(event.getServer().getPlayerList().getPlayer(s.player));}
        catch(RuntimeException bad){s.fault=bad;}
    }
    private void sample(ServerPlayer p){
        check(++ticks<3400,"job timeout "+stage+" pos="+last+" left="+left);
        check(p!=null&&level==p.level()&&p.isAlive()&&!p.getAbilities().flying&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&level.getForcedChunks().isEmpty(),"left the road");
        var d=p.position().subtract(last);
        check(d.horizontalDistance()<.75&&abs(d.y)<.75,"moved instantly "+last+" -> "+p.position());
        metres+=d.horizontalDistance();last=p.position();
        var a=(Wayfarer)level.getEntity(leader);var b=(PackMule)level.getEntity(animal);
        if(a==null||b==null){
            check(h<0&&a==null&&b==null&&(resume!=null&&resume.awaitingPair()?++missing<=44:ticks<380),
                    "missing pair at "+last+" wait="+missing);
            return;
        }
        if(h<0){
            h=a.getId();m=b.getId();
            if(resume!=null&&resume.awaitingPair())resume.pair(p,a,b);
            else check(a.getX()<(shelter?80:373),"late start "+a.position());
        }
        check(a.getId()==h&&b.getId()==m&&b.handler()==h&&b.grain()&&!p.getBoundingBox().intersects(a.getBoundingBox())
                &&!p.getBoundingBox().intersects(b.getBoundingBox()),"changed pack or clipping "+p.position()+" "+b.position());
        var book=VoyageBook.get(level);var job=book.packWork;long silver=book.coins(player);
        check(!book.locked()&&!book.assigned(p)&&book.onFoot(player)==0,"shifted cargo or ship work");
        if(silver!=6||paid>0){
            check(asked&&left==0&&silver==8&&job.helper()==null&&
                    job.offer(player,PackTrain.present(level).leg(),(int)(a.getX()*100),true)==null,"wrong pay");
            if(paid++==0)log("PACK_JOB_PAYMENT cash=6->8 feet="+last+" moved="+metres);
            return;
        }
        if(ticks%140==1)log("PACK_JOB t="+ticks+" stage="+stage+" feet="+last+" ahead="+a.position()+
                " gap="+b.distanceTo(p)+" left="+left+" metres="+metres);
        boolean owed=job.owes(player);
        if(job.helper()==null&&!owed){
            if(accepts==1)quit=true;
            check(accepts<2,"lost live job "+stage+" "+last);return;
        }
        check(job.mayCall(player)&&a.getUUID().equals(leader)&&(!reload||normal),"wrong or unsolicited work");
        if(owed){
            check(job.helper()==null&&book.coins(player)==6,"claimed or kept working");
            if(reload&&!waited){
                if(a.distanceToSqr(p)>100&&b.distanceToSqr(p)>100)apart++;else apart=0;
                if(apart>PackWork.GRACE+12){
                    var copy=VoyageBook.read(book.save(new CompoundTag()));
                    var claim=copy.packWork.offer(player,PackTrain.present(level).leg(),(int)(a.getX()*100),true);
                    check(!copy.locked()&&copy.coins(player)==6&&claim!=null&&claim.leg()==1&&
                            claim.choice()==PackWork.Choice.CLAIM,"lost deferred wage");
                    log("PACK_JOB_DEFER outside="+apart+" gap="+b.distanceTo(p)+" wallet=6");
                    waited=true;
                }
            }
        }
        if(accepts==0||accepts==1&&quit){
            source=last;
            accepts++;
            log("PACK_JOB_START n="+accepts+" actor="+a.position()+" player="+source);
        }
        if(accepts!=2)return;
        if(shelter&&PackTrain.present(level).atShelter()){
            var stamp=new CompoundTag();job.write(stamp);
            int walked=stamp.getCompound(PackWork.KEY).getInt("walked");
            if(++parked==1){
                beforeBreak=job.left();walkedBefore=walked;
                log("PACK_JOB_BAY start remaining="+beforeBreak+" cm="+walkedBefore+" feet="+last);
            }
            check(!owed&&beforeBreak>0&&beforeBreak<72&&beforeBreak==job.left()&&walkedBefore==walked&&
                    !level.canSeeSky(b.blockPosition().above())&&level.isRaining()&&silver==6,"work during stop");
        }
        if(!returned){
            var root=new CompoundTag();job.write(root);
            boolean trailing=root.getCompound(PackWork.KEY).getBoolean("warned");
            if(trailing){check(job.left()==72,"earned while waiting");warned=true;}
            else if(warned)returned=true;
        }
        int remaining=owed?0:job.left();
        if(left!=remaining){
            check(returned&&left-remaining==12&&last.x-source.x>=(marks+1)*12-7,"false checkpoint");
            left=remaining;marks++;
            if(marks==3){
                var root=book.save(new CompoundTag());var restored=VoyageBook.read(root);
                check(!restored.locked()&&player.equals(restored.packWork.helper())&&restored.packWork.left()==36&&
                        restored.coins(player)==6,"failed readback");
                read=true;
            }
            log("PACK_JOB_MARK "+marks+" feet="+last+" metres="+metres+" wallet="+silver);
        }
    }
    static boolean drive(Minecraft mc,Path save,String scratch,long seed){
        try{return driveChecked(mc,save,scratch,seed);}
        catch(IOException bad){throw new UncheckedIOException(bad);}
    }
    private static boolean driveChecked(Minecraft mc,Path save,String scratch,long seed)throws IOException{
        var s=active;
        if(s==null)return false;
        if(s.fault!=null)throw s.fault;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        if(s.resume!=null&&s.resume.reloading(mc))return false;
        if(mc.player==null||mc.level==null||mc.gameMode==null||mc.getOverlay()!=null)return false;
        if(s.reload&&s.resume==null)s.resume=new AtlasSmokePackResume(mc,save,scratch,seed);
        if(!(mc.level.getEntity(s.h) instanceof Wayfarer a)||!(mc.level.getEntity(s.m) instanceof PackMule b))return false;
        if(s.resume!=null){
            if(s.resume.holding(s.left,s.waited,s.receipt)){s.resume.pause(mc,s.last);return false;}
            if(s.resume.shown()){
                if(s.resume.ready(mc,a,b,s.leader,s.animal)&&s.photo(mc,s.resume.label()))s.resume.seen();
                return false;
            }
            if(s.resume.complete())return true;
        }
        return s.client(mc,a,b);
    }
    private void next(Stage step){stage=step;age=0;}
    private boolean photo(Minecraft mc,String label){
        if(capture==null)capture=AtlasSmokePackTurn.capture(mc,"job_"+label);
        if(!capture.isDone())return false;
        check(capture.join(),"missing "+label);capture=null;shots++;return true;
    }
    private boolean client(Minecraft mc,Wayfarer a,PackMule b){
        var p=mc.player;age++;
        check(age<(stage==Stage.DEFER?825:stage==Stage.TRAIL?2000:stage==Stage.INTRO?1150:stage==Stage.WAIT?440:150),
                "job input "+stage+" at "+p.position()+" actors="+a.position()+" "+b.position());
        if(stage==Stage.ROAD||stage==Stage.ANSWER){
            if(!(mc.screen instanceof TravellerClient.Conversation ui)||age<8)return false;
            check(ui.talkingTo(a)&&a.activity()==Wayfarer.Activity.TALK&&!ui.isPauseScreen()&&accepts==0,"forced work");
            if(stage==Stage.ROAD){AtlasSmokeTalk.click(ui,"askMuleWay");next(Stage.ANSWER);return false;}
            for(var child:ui.children())if(child instanceof TravellerClient.Reply button)
                check(!button.getMessage().getString().equals(TravellerClient.text("askMuleWay").getString()),"stale answer");
            if(!photo(mc,"road"))return false;
            AtlasSmokeTalk.click(ui,"stop");normal=true;next(Stage.REOPEN);return false;
        }
        if(stage==Stage.TAKE||stage==Stage.LEAVE||stage==Stage.ACCEPT||stage==Stage.CLAIM){
            if(!(mc.screen instanceof TravellerClient.Conversation ui)||age<8)return false;
            check(ui.talkingTo(a)&&a.activity()==Wayfarer.Activity.TALK&&!ui.isPauseScreen(),"wrong conversation");
            if(stage==Stage.TAKE&&!photo(mc,"offer")||stage==Stage.CLAIM&&!photo(mc,"claim"))return false;
            if(stage==Stage.CLAIM)asked=true;
            AtlasSmokeTalk.click(ui,"packWork."+(stage==Stage.CLAIM?"claim":stage==Stage.LEAVE?"leave":"take"));
            next(switch(stage){
                case TAKE -> Stage.RECALL;
                case LEAVE -> Stage.RETRY;
                case ACCEPT -> Stage.WAIT;
                case CLAIM -> Stage.PAID;
                default -> throw new IllegalStateException();
            });
            return false;
        }
        if(mc.screen!=null)return false;
        if(stage==Stage.TRAIL&&left==0)next(reload?Stage.DEFER:Stage.APPROACH);
        boolean follow=stage==Stage.TRAIL||stage==Stage.WAIT||stage==Stage.DEFER||stage==Stage.APPROACH||stage==Stage.PAID;
        var target=follow?(net.minecraft.world.entity.Mob)b:a;
        var diff=target.getEyePosition().subtract(p.getEyePosition());
        double chase=diff.horizontalDistance();
        if(shelter&&stage==Stage.TRAIL&&b.getX()>107&&b.getX()<151){
            // Real hoofprints lead around the posts. No path or position
            // is sent to the server, only the normal forward key below.
            if(trail.isEmpty()||trail.peekLast().distanceToSqr(b.getEyePosition())>.28)
                trail.addLast(b.getEyePosition());
            while(!trail.isEmpty()&&trail.peekFirst().subtract(p.getEyePosition()).horizontalDistance()<1.34)
                trail.removeFirst();
            if(!trail.isEmpty()&&(parked<1||a.activity()!=Wayfarer.Activity.WORK))
                diff=trail.peekFirst().subtract(p.getEyePosition());
            if(a.activity()==Wayfarer.Activity.WORK)diff=a.getEyePosition().subtract(p.getEyePosition());
        }
        // Observe the animal's real turn along the plank bridge. Once it
        // has left us behind, retrace those bends with normal walking input.
        if(stage==Stage.DEFER){
            if(trail.isEmpty()||trail.peekLast().distanceToSqr(b.getEyePosition())>.7)
                trail.addLast(b.getEyePosition());
            if(waited){
                while(!trail.isEmpty()&&trail.peekFirst().subtract(p.getEyePosition()).horizontalDistance()<1.45)
                    trail.removeFirst();
                if(diff.horizontalDistance()<3.8)next(Stage.APPROACH);
                else if(!trail.isEmpty())diff=trail.peekFirst().subtract(p.getEyePosition());
            }
        }
        float yaw=(float)toDegrees(atan2(-diff.x,diff.z));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,20));p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(-diff.y,diff.horizontalDistance())));
        if(stage==Stage.PAID){
            if(paid>30&&!receipt)receipt=photo(mc,"paid");
            return receipt&&!reload;
        }
        if(stage==Stage.WAIT){
            if(warned&&photo(mc,"behind"))next(Stage.TRAIL);
            return false;
        }
        if(stage==Stage.DEFER){
            if(waited&&abs(Mth.wrapDegrees(p.getYRot()-yaw))<5)mc.options.keyUp.setDown(true);
            return false;
        }
        if(stage==Stage.TRAIL||stage==Stage.APPROACH){
            if(!bridge&&(shelter?parked>=65:p.getX()>430))bridge=photo(mc,shelter?"feed":"bridge");
            boolean walking=chase>(stage==Stage.TRAIL?3.2:1.72);
            if(walking&&abs(Mth.wrapDegrees(p.getYRot()-yaw))<5){
                mc.options.keyUp.setDown(true);
                if(!jumped&&p.getX()>(shelter?95:382)&&p.onGround()){mc.options.keyJump.setDown(true);jumped=true;}
            }
            if(stage==Stage.TRAIL||a.distanceToSqr(p)>21.8)return false;
            mc.options.keyUp.setDown(false);
        }else if(a.getX()<(shelter?85.5:377.5)||stage==Stage.RECALL&&accepts<1||stage==Stage.RETRY&&!quit)return false;
        if(a.activity()==Wayfarer.Activity.TALK||p.distanceToSqr(target)>2.85*2.85||
                !p.hasLineOfSight(target)||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=target)return false;
        var result=mc.gameMode.interact(p,target,InteractionHand.MAIN_HAND);
        check(target==b||result.consumesAction(),"interaction rejected");
        p.swing(InteractionHand.MAIN_HAND);
        next(stage==Stage.INTRO&&reload?Stage.ROAD:stage==Stage.INTRO||stage==Stage.REOPEN?Stage.TAKE:stage==Stage.RECALL?Stage.LEAVE:stage==Stage.RETRY?Stage.ACCEPT:Stage.CLAIM);
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=active;active=null;
        if(s.fault!=null)throw s.fault;
        var after=VoyageBook.read(VoyageBook.get(s.level).save(new CompoundTag()));
        check(s.shots==(s.reload?9:5)&&(!s.reload||s.normal&&s.waited&&s.resume.complete())&&s.bridge&&s.receipt&&s.marks==6&&s.read&&s.returned&&s.quit&&s.paid>25&&s.metres>71&&
                s.player.equals(p.getUUID())&&p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP))>s.jumps&&
                !after.locked()&&after.packWork.helper()==null&&after.coins(s.player)==8,"incomplete hired passage");
        if(s.shelter){
            check(s.parked>150&&s.beforeBreak>0&&s.walkedBefore>2000,"did not stop on paid walk");
            log("PACK_JOB_BAY_OK held="+s.parked+" preserved="+s.walkedBefore+" cm");
        }
        log("PACK_JOB_OK t="+s.ticks+" marks=6 metres="+s.metres+" jump=1 caughtUp=true logins="+(s.reload?3:0)+" wallet=8 photos="+s.shots);
        return s.shots;
    }
}
