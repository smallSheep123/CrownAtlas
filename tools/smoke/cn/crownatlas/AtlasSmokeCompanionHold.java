package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CompanionPact.Choice.*;

/** A paying passenger comes to Birchpost without a kit, a hire or a hunt.
 * Exercise the two orders through ordinary entity use, never a packet or
 * a setter. Count server conversations as well as client inputs. */
final class AtlasSmokeCompanionHold implements AtlasSmokeRegional {
    private enum Step { COACH,GATE,LOOK,INN,GREET,INVITE,HOLD,AWAY,BEARING,SAVE,RETURN,
        APPROACH,FOLLOW,WALK,TOGETHER,FAREWELL,PART,UNTRACKED,REVISIT,AGAIN,END }
    private static final String PREFIX="regional_companion_hold_";
    private static final Vec3 ANCHOR=Companion.meeting();
    private final UUID owner,guest;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeCoach coach;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.COACH;
    private volatile int revision,talks;
    private volatile boolean held,resumed,crouch,returned,stable;
    private volatile long clock;
    private volatile double together;
    private Wayfarer body;
    private Vec3 previous;
    private int waiting,after,walking;
    private int age,uses,base;
    private long shiftAt;
    private boolean inside;

    AtlasSmokeCompanionHold(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();guest=Wayfarer.stableId(p.serverLevel(),Companion.ID);
        check(Companion.get(p.serverLevel()).pact().equals(CompanionPact.FREE)&&p.getInventory().isEmpty(),
                "not a fresh visit to Birchpost");
        coach=new AtlasSmokeCoach(p);
    }
    @Override public List<String> frames(){
        return List.of("desk","road","birch","invite","hold","bearing","return","follow","walk","part","again","joined")
                .stream().map(s->PREFIX+s).toList();
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE)return;
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        var c=Companion.get(level);
        check(owner.equals(p.getUUID())&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&p.getInventory().isEmpty()&&!b.locked()&&b.escorts.live(owner)==null&&
                !c.locked()&&level.getGameTime()==level.getDayTime(),"unplanned fixture or changed traveller");
        if(reload==null)coach.sample(p);
        clock=level.getGameTime();
        if(step==Step.COACH)return;
        check(!p.isPassenger()&&b.coins(owner)==4&&!p.isInWall()&&!p.isInWaterOrBubble(),"bad coach exit or balance");
        var pact=c.pact();
        long n=pact.revision();
        check(n>=revision&&n<=revision+1&&n<=3&&pact.equals(new CompanionPact(n%2==0?null:owner,n)),
                "agreement changed without a visit");
        if(n!=revision){
            check(n==1&&step==Step.HOLD||n==2&&step==Step.UNTRACKED||n==3&&step==Step.END,
                    "wrong visit for agreement "+n);
            log("HOLD_PACT actor="+guest+" revision="+n+" together="+(n!=2)+" silver=4");
            revision=(int)n;
        }
        if(!(level.getEntity(guest) instanceof Wayfarer w)){
            check(body==null||step==Step.RETURN&&!returned,"traveller disappeared");return;
        }
        check(w.isAlive()&&!w.isInWall()&&w.identity().equals(Companion.ID)&&c.present(w)&&
                level.getEntitiesOfClass(Wayfarer.class,w.getBoundingBox().inflate(20),
                        other->Companion.ID.equals(other.identity())).size()==1,"missing or duplicated traveller");
        if(step==Step.RETURN&&!returned){
            check(body!=null&&body!=w&&reload.done()&&held&&n==1&&p.distanceToSqr(w)>100&&
                    guest.equals(Wayfarer.stableId(level,Companion.ID)),"changed identity on login");
            body=w;
            returned=true;
            log("HOLD_REJOIN actor="+guest+" revision=1 waiting=true");
        }
        check(body==null||body==w,"new body without a reload");
        body=w;
        talks=w.conversation();
        crouch=p.isShiftKeyDown();
        stable=w.onGround()&&!w.busy()&&p.onGround();
        if(n==0)return;
        var raw=c.save(new CompoundTag());
        boolean wait=raw.getBoolean("holding");
        check(raw.getInt("version")== (wait?2:1)&&raw.contains("holding")==wait&&
                (n==2)==(c.lastFootprint(owner)==null),"order stored in wrong format");
        if(wait){
            check(n==1&&!resumed&&(held||step==Step.HOLD)&&ANCHOR.equals(c.lastFootprint(owner))&&
                    w.position().distanceToSqr(ANCHOR)<.0001,"moved while waiting");
            if(!held)check(crouch&&stable,"unrequested hold");
            held=true;waiting++;
            if(returned)after++;
        }else if(held&&!resumed){
            check(returned&&step==Step.FOLLOW&&stable&&crouch,"released early or on reload");
            resumed=true;
        }
        if(previous!=null){
            var delta=w.position().subtract(previous);
            check(delta.horizontalDistance()<.7&&Math.abs(delta.y)<=1.15,"traveller jumped "+delta);
            if(resumed&&n==1){
                together+=delta.horizontalDistance();
                if(delta.horizontalDistance()>.01)walking++;
            }
        }
        previous=w.position();
    }
    private void next(Step to){age=uses=0;step=to;}
    private boolean move(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.32);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private Wayfarer find(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&guest.equals(w.getUUID()))return w;
        return null;
    }
    private boolean aim(Minecraft mc,Wayfarer w){
        return w!=null&&walk.face(mc,w.getX(),w.getY()+1.21,w.getZ());
    }
    private boolean use(Minecraft mc,Wayfarer w,boolean sneak){
        var p=mc.player;
        if(w==null||mc.screen!=null||p.isShiftKeyDown()!=sneak||crouch!=sneak||!p.onGround())return false;
        if(p.distanceToSqr(w)>2.95*2.95){walk.go(mc,w.getX(),w.getZ(),2.5);return false;}
        if(!stable||p.getDeltaMovement().horizontalDistance()>.008||!aim(mc,w)||!p.hasLineOfSight(w)||
                !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
        check(p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty()&&
                mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"traveller refused use");
        return true;
    }
    private void order(Minecraft mc,Wayfarer w,BiPredicate<Minecraft,String> shot){
        if(age<14||revision!=1||mc.screen!=null)return;
        mc.options.keyShift.setDown(true);
        if(uses<6){
            if(uses>0&&clock-shiftAt<4)return;
            if(uses==0)base=talks;
            if(use(mc,w,true)){uses++;shiftAt=clock;}
            return;
        }
        boolean stay=step==Step.HOLD;
        if(clock-shiftAt<6||talks<base+6||!aim(mc,w))return;
        check(talks==base+6&&stable&&crouch&&held&&resumed!=stay,"held use toggled repeatedly");
        if(shot.test(mc,PREFIX+(stay?"hold":"follow"))){
            log("HOLD_SIGNAL actor="+guest+" order="+(stay?"HOLD":"FOLLOW")+" uses=6 changes=1 revision=1");
            next(stay?Step.AWAY:Step.WALK);
        }
    }
    private void bearing(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean before=step==Step.BEARING;
        if(age<18||revision!=(before?1:2))return;
        if(mc.screen==null&&age%16==1)KeyMapping.click(EscortClient.PARTY.getKey());
        if(!(mc.screen instanceof EscortClient.Panel panel)||age<40)return;
        var offer=panel.offer;
        check(offer.place()==EscortLedger.Place.FIELD&&!offer.following()&&offer.team().count()==0&&offer.cash()==4,
                "unexpected party or charge");
        var note=offer.message();
        String key=note!=null&&note.getContents() instanceof TranslatableContents t?t.getKey():"";
        if(before){
            var pos=mc.player.position();
            double gap=pos.distanceTo(ANCHOR);
            var expected=CompanionBearing.note(pos,ANCHOR,false);
            check(gap>10&&gap<12&&key.equals("journey.crownatlas.companion.far")&&I18n.exists(key)&&
                    expected.getString().equals(note.getString())&&
                    CompanionBearing.octant(ANCHOR.x-pos.x,ANCHOR.z-pos.z).equals("n"),"wrong waiting bearing");
            if(!shot.test(mc,PREFIX+"bearing"))return;
            log("HOLD_BEARING actor="+guest+" direction=n metres="+Math.round(gap)+" party=0 silver=4");
            panel.onClose();
            reload=AtlasSmokeFreeMarchSave.waiting(mc,save,scratch,seed);
            next(Step.SAVE);
        }else{
            check(!key.startsWith("journey.crownatlas.companion."),"kept location after farewell");
            panel.onClose();log("HOLD_UNTRACKED actor="+guest+" revision=2");next(Step.REVISIT);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.RETURN);return false;}
        if(step==Step.COACH){
            // Stop immediately after the original 0 -> 1 ticket and alighting. No transfer.
            coach.drive(mc,(client,label)->{
                boolean written=shot.test(client,label.replace("regional_coach_",PREFIX));
                if(written&&label.equals("regional_coach_birch"))next(Step.GATE);
                return written;
            });
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        var p=mc.player;
        var w=find(mc);
        if(++age%150==0)log("HOLD_WAIT step="+step+" revision="+revision+" actor="+w+" talks="+talks+
                " uses="+uses+" at="+p.position()+" screen="+mc.screen+" aim="+mc.hitResult);
        check(age<850,"stalled companion route "+step);
        switch(step){
            case GATE->{if(move(mc,-87.5,-752.5))next(Step.LOOK);}
            case LOOK->{if(walk.face(mc,-87.5,p.getEyeY(),-735)&&w!=null&&age>28)next(Step.INN);}
            case INN->{
                if(!inside){if(move(mc,-87.5,-784.5))inside=true;}
                else if(move(mc,-83.5,-786.3))next(Step.GREET);
            }
            case GREET,FAREWELL,REVISIT->{
                if(age>12&&use(mc,w,false))next(step==Step.GREET?Step.INVITE:step==Step.FAREWELL?Step.PART:Step.AGAIN);
            }
            case INVITE,PART,AGAIN->{
                if(!(mc.screen instanceof CompanionClient ui)||age<16)break;
                check(guest.equals(ui.offer.npc())&&ui.offer.choice()==(step==Step.PART?PART:INVITE),
                        "wrong visit "+step+" "+ui.offer.choice());
                if(!shot.test(mc,PREFIX+(step==Step.INVITE?"invite":step==Step.PART?"part":"again")))break;
                next(step==Step.INVITE?Step.HOLD:step==Step.PART?Step.UNTRACKED:Step.END);
                AtlasSmokeHunt.press(ui,ui.confirm);
            }
            case HOLD,FOLLOW->order(mc,w,shot);
            case AWAY->{if(!crouch&&move(mc,-83.5,-777.5))next(Step.BEARING);}
            case BEARING,UNTRACKED->bearing(mc,shot);
            case RETURN->{if(returned&&age>24&&aim(mc,w)&&shot.test(mc,PREFIX+"return"))next(Step.APPROACH);}
            case APPROACH->{if(move(mc,-83.5,-786.3))next(Step.FOLLOW);}
            case WALK->{if(!crouch&&move(mc,-83.5,-777.5))next(Step.TOGETHER);}
            case TOGETHER->{
                if(age>=36&&together>=5&&aim(mc,w)&&p.distanceToSqr(w)<16&&shot.test(mc,PREFIX+"walk"))
                    next(Step.FAREWELL);
            }
            case END->{return age>=28&&revision==3&&stable&&aim(mc,w)&&shot.test(mc,PREFIX+"joined");}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var c=Companion.get(l);
        check(step==Step.END&&revision==3&&owner.equals(c.pact().owner())&&c.lastFootprint(owner)!=null&&
                held&&resumed&&returned&&reload.done()&&waiting>=100&&after>=40&&walking>=15&&together>=5&&
                body==l.getEntity(guest)&&body.isAlive()&&!body.busy()&&p.distanceToSqr(body)<=25&&
                VoyageBook.get(l).coins(owner)==4,"missing volunteer evidence");
        log("REGIONAL_COMPANION_HOLD_OK actor="+guest+" owner="+owner+" revision=3 waitTicks="+waiting+
                " afterLogin="+after+" walked="+together+" steps="+walking+" party=0 silver=4 natural=true");
    }
}
