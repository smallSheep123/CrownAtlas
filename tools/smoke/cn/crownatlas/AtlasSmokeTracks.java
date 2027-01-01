package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;

/** A fresh, unarmed walker. The observer never requests a lesson or creates a print. */
final class AtlasSmokeTracks implements AtlasSmokeRegional {
    private enum Step { FOREST,ENTRY,ASK,SCOUT,STILL,WALK,LOOK,READ,RISE,AGAIN,REPEAT,CONFIRM,SAVE,LOGIN,BACK,END }
    private static final List<String> SHOTS=List.of("regional_tracks_turn","regional_tracks_trail",
            "regional_tracks_shelter","regional_tracks_bench","regional_tracks_meal","regional_tracks_scout",
            "regional_tracks_standing","regional_tracks_learned","regional_tracks_again");
    private static final String KEY="crownatlas:read_tracks";
    private final AtlasSmokeWild forest;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner,hunter;
    private final Thread original;
    private volatile Step step=Step.FOREST;
    private volatile boolean entered,learned,again,back;
    private volatile Vec3 print;
    private volatile int still,looked;
    private Vec3 previous,start,rest;
    private Tag awarded;
    private int repeated,age,replies,awaitGuide;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeTracks(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();hunter=Wayfarer.stableId(p.serverLevel(),GreyHunter.ID);
        original=p.serverLevel().getServer().getRunningThread();
        forest=new AtlasSmokeWild(p,GameType.SURVIVAL);
        previous=p.position();
        check(!receipt(p.getPersistentData(),owner)&&p.getInventory().isEmpty(),"not a fresh pupil");
    }
    @Override public List<String> frames(){return SHOTS;}

    // Independently read the exact player receipt, including its type and owner.
    private static boolean receipt(CompoundTag root,UUID id){
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        check(!data.contains("crownatlas:grey_arrows")&&WoodlandWatch.health(root,id)==RoadFighter.HEALTH,
                "the lesson touched the hunter's reward or the sentry");
        if(!data.contains(KEY))return false;
        var tag=data.getCompound(KEY);
        check(tag.size()==2&&tag.contains("version",Tag.TAG_INT)&&tag.getInt("version")==1&&
                tag.hasUUID("owner")&&id.equals(tag.getUUID("owner")),"invalid lesson receipt "+tag);
        return true;
    }
    static void disk(CompoundTag player,UUID owner){
        check(receipt(player.getCompound("ForgeData"),owner)&&player.contains("Inventory",Tag.TAG_LIST)&&
                player.get("Inventory") instanceof ListTag items&&items.isEmpty(),"wrong saved lesson or inventory");
    }
    private static boolean looking(ServerPlayer p,Vec3 at){
        var eye=p.getEyePosition();var ray=p.getLookAngle();
        return ray.y<0&&at.distanceToSqr(eye)<=16&&
                eye.add(ray.scale(at.distanceTo(eye))).distanceToSqr(at)<.4*.4;
    }
    // Server END follows the ordinary level tick that samples real feet.
    @Override public void sample(ServerPlayer p){
        var s=step;
        if(s==Step.SAVE)return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var feet=p.position();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                p.getInventory().isEmpty()&&p.containerMenu.getCarried().isEmpty()&&
                !GreyHunter.paid(p)&&p.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS))==0&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&!b.march.free.travelling(owner),
                "unexpected gear, purse, combat or travel "+s+" "+feet);
        double stride=feet.subtract(previous).horizontalDistance();
        check(stride<(entered?1.5:4),"walk discontinuity "+stride);
        previous=feet;
        boolean has=receipt(p.getPersistentData(),owner);
        check(has==learned||has&&s==Step.READ,"unexpected lesson transition "+s+" at "+feet);
        if(!entered){
            forest.sample(p);
            if(s!=Step.ENTRY)return;
            forest.verify(p);
            entered=true;
        }
        long now=l.getGameTime();
        var entity=l.getEntity(hunter);
        if(s==Step.LOGIN&&!back){
            check(l.getServer().getRunningThread()!=original&&has&&again&&rest.distanceToSqr(feet)<.0001,
                    "invalid return during hunter startup "+feet);
            // The non-saving guide checks the loaded shelter every five server ticks.
            // Validate the player on every tick. Do not proceed to the third exchange without the guide.
            if(entity==null){
                var post=net.minecraft.core.BlockPos.containing(70.5,101,-568.5);
                boolean active=l.isPositionEntityTicking(post);
                if(++awaitGuide==1||now%5==0){
                    var body=new net.minecraft.world.phys.AABB(70.2,101,-568.8,70.8,102.83,-568.2);
                    int blockers=active?l.getEntities((net.minecraft.world.entity.Entity)null,body,
                            e->e.isAlive()&&!e.isSpectator()).size():-1;
                    log("TRACKS_WAIT_GUIDE t="+now+" ticks="+awaitGuide+" player="+p.tickCount+
                            " at="+feet+" active="+active+" shelter="+WoodlandWatch.shelter(l)+
                            " single="+RoadCamp.single(l)+" loaded="+l.getChunkSource().hasChunk(4,-36)+
                            " due="+(now%5==0)+" blockers="+blockers);
                }
                check(awaitGuide<60,"missing hunter after login "+feet);
                return;
            }
        }
        check(entity instanceof Wayfarer,"unexpected or missing hunter "+s+" "+entity+" "+feet);
        var w=(Wayfarer)entity;
        check(GreyHunter.ID.equals(w.identity())&&w.isAlive()&&p.distanceToSqr(w)<=25&&
                p.hasLineOfSight(w)&&w.hasLineOfSight(p),"left hunter "+s+" "+feet+" hunter="+w.position()+
                " forward="+p.hasLineOfSight(w)+" reverse="+w.hasLineOfSight(p));
        if(s==Step.STILL&&!w.speakingTo(p)&&p.onGround()){
            if(start==null)start=feet;
            check(feet.distanceToSqr(start)<.0001&&!has,"learned or moved by conversation");
            if(p.isShiftKeyDown()&&p.getLookAngle().y<-.5&&++still==10)
                log("TRACKS_STILL learned=false shift=true tick="+now+" feet="+start+" guide="+hunter);
        }
        if(s==Step.WALK&&print==null&&p.onGround()&&feet.subtract(start).horizontalDistance()>=.55){
            check(feet.z-start.z>=.55&&Math.abs(feet.x-start.x)<.2,"wrong shelter step "+feet);
            print=feet;
            log("TRACKS_PRINT learned=false tick="+now+" feet="+feet+" moved="+feet.distanceTo(start));
        }
        if(s==Step.LOOK&&print!=null&&p.onGround()&&!p.isShiftKeyDown()&&looking(p,print)){
            if(++looked==12){
                rest=feet;
                check(rest.distanceToSqr(print)>.5,"not looking back at an earlier step");
                log("TRACKS_LOOK learned=false shift=false tick="+now+" feet="+rest+" print="+print);
            }
        }
        if(rest!=null)check(rest.distanceToSqr(feet)<.0001,"moved after stopping "+s+" "+feet);
        if(has&&!learned){
            check(looked>=12&&now%4==0&&p.isShiftKeyDown()&&p.onGround()&&looking(p,print),
                    "wrong learning gesture tick="+now+" feet="+feet+" print="+print);
            log("TRACKS_READ learned=true shift=true tick="+now+" feet="+feet+" print="+print+
                    " owner="+owner+" guideGap="+p.distanceTo(w));
            awarded=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).get(KEY);
            learned=true;
        }
        if(learned&&l.getServer().getRunningThread()==original)
            check(awarded==p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).get(KEY),
                    "lesson rewritten on repeat");
        if(s==Step.AGAIN&&p.isShiftKeyDown()&&looking(p,print)&&++repeated==12){
            log("TRACKS_REPEAT same=true arrows=0 tick="+now+" feet="+feet);
            again=true;
        }
        if(s==Step.LOGIN&&!back){
            check(l.getServer().getRunningThread()!=original&&has&&again,"not reloaded");
            var nearby=l.getEntitiesOfClass(Wayfarer.class,p.getBoundingBox().inflate(5),
                    a->a.isAlive()&&GreyHunter.ID.equals(a.identity()));
            check(nearby.size()==1&&nearby.get(0)==w,"not exactly one returning hunter");
            log("TRACKS_GUIDE t="+now+" waited="+awaitGuide+" actor="+w.getId()+" gap="+p.distanceTo(w)+
                    " sight=true reverse=true count=1 feet="+w.position());
            log("TRACKS_REJOIN same=true owner="+owner+" feet="+feet+" guide="+w.getUUID());
            back=true;
        }
    }

    private void next(Step s){age=0;step=s;}
    private void talk(Minecraft mc,Step after){
        var p=mc.player;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&hunter.equals(w.getUUID())&&
                walk.face(mc,w.getX(),w.getY()+1.21,w.getZ())&&mc.hitResult instanceof EntityHitResult hit&&
                hit.getEntity()==w&&p.hasLineOfSight(w)){
            check(mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"hunter refused");
            next(after);return;
        }
    }
    private boolean reply(Minecraft mc,BiPredicate<Minecraft,String> photo,int frame){
        if(age<16||!(mc.screen instanceof TravellerClient.Conversation ui))return false;
        var key="journey.crownatlas.hunt.scout";
        check(!mc.level.getEntitiesOfClass(Wayfarer.class,mc.player.getBoundingBox().inflate(5),
                w->hunter.equals(w.getUUID())&&ui.talkingTo(w)).isEmpty(),"wrong hunter");
        check(ui.spoken().getContents() instanceof TranslatableContents t&&key.equals(t.getKey())&&
                I18n.exists(key)&&mc.player.getInventory().isEmpty(),"unexpected hunter reply "+ui.spoken());
        if(frame>=0&&!photo.test(mc,SHOTS.get(frame)))return false;
        log("TRACKS_SCOUT number="+(++replies)+" learned="+learned+" arrows=0 guide="+hunter);
        ui.onClose();return true;
    }
    private boolean face(Minecraft mc){
        return print!=null&&walk.face(mc,print.x,print.y,print.z)&&mc.hitResult instanceof BlockHitResult h&&
                h.getType()==HitResult.Type.BLOCK&&h.getLocation().distanceToSqr(print)<.16;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.LOGIN);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(step==Step.FOREST){
            if(forest.drive(mc,(game,key)->photo.test(game,key.replace("regional_wild_","regional_tracks_"))))
                next(Step.ENTRY);
            return false;
        }
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(step==Step.STILL||step==Step.READ||step==Step.AGAIN);
        if(++age>480)throw new IllegalStateException("tracks "+step+" feet="+p.position()+" hit="+mc.hitResult+
                " print="+print+" still="+still+" looked="+looked+" learned="+learned+" menu="+mc.screen);
        switch(step){
            case ENTRY->{
                if(entered&&age>10){
                    for(var key:List.of("exercise","learned","dir.s"))
                        check(I18n.exists("journey.crownatlas.tracks."+key),"missing lesson text "+key);
                    next(Step.ASK);
                }
            }
            case ASK->talk(mc,Step.SCOUT);
            case SCOUT->{if(reply(mc,photo,5))next(Step.STILL);}
            case STILL->{if(walk.face(mc,71.5,101,-569.5)&&still>=10)next(Step.WALK);}
            case WALK->{
                if(age>5&&walk.go(mc,71.5,-568.6,.23)&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.006)
                    next(Step.LOOK);
            }
            case LOOK->{if(face(mc)&&looked>=12&&photo.test(mc,SHOTS.get(6)))next(Step.READ);}
            case READ->{if(face(mc)&&learned&&age>=8&&photo.test(mc,SHOTS.get(7)))next(Step.RISE);}
            case RISE->{if(face(mc)&&age>=24&&!p.isShiftKeyDown())next(Step.AGAIN);}
            case AGAIN->{if(face(mc)&&again)next(Step.REPEAT);}
            case REPEAT->{if(age>10)talk(mc,Step.CONFIRM);}
            case CONFIRM->{
                if(reply(mc,photo,-1)){
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.TRACKS);
                    next(Step.SAVE);
                }
            }
            case LOGIN->{if(back&&age>24)talk(mc,Step.BACK);}
            case BACK->{if(reply(mc,photo,8))next(Step.END);}
            case END->{return age>=24&&mc.screen==null;}
            default->throw new IllegalStateException("unexpected tracks step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(entered&&step==Step.END&&learned&&again&&back&&replies==3&&reload.done()&&
                receipt(p.getPersistentData(),owner)&&p.position().distanceToSqr(rest)<.0001,
                "incomplete tracking lesson");
        log("REGIONAL_TRACKS_OK scout=3 marks=8 kills=0 silver=6 inventory=0 arrows=0 repeat=true rejoin=true feet="+p.position());
    }
}
