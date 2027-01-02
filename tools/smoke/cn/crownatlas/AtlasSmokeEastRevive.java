package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.AtlasSmoke.*;

/** Walk back to the same post on a new body without saving or accepting a
 * contract. Empty hands on both walks. Never alter the army, drops or clock. */
final class AtlasSmokeEastRevive implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_east_revive_post","regional_east_revive_death",
            "regional_east_revive_home","regional_east_revive_return","regional_east_revive_punch",
            "regional_east_revive_rest");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Consumer<PlayerRespawnEvent> respawn=this::respawn;
    private final Consumer<LivingDamageEvent> damage=this::damage;
    private final ServerPlayer first;
    private final RoadCamp camp;
    private final UUID owner;
    private final String save;
    private Vec3 feet;
    private double walked;
    private CompoundTag frozen;
    private ServerPlayer second;
    private RoadFighter punched;
    private float before;
    private long down=-1,born=-1,paid=-1;
    private int waiting,observed,contacts;
    private String fault;
    private volatile boolean dead,ready,full,sealed,recovered;
    private volatile boolean clicked;
    private int age,step,nextHit,frames,nextUp;
    private boolean sent,walking;

    AtlasSmokeEastRevive(ServerPlayer p,String save){
        this.save=save;first=p;owner=p.getUUID();feet=p.position();
        camp=RoadCamp.get(p.serverLevel());
        check(feet.distanceToSqr(.5,84,64.5)<.01&&p.getHealth()==20&&RoadCamp.state(p.serverLevel())==3&&
                RoadEffort.profile(p.getPersistentData(),owner,false)==null,"not a fresh east walk");
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,respawn);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,damage);
        log("EAST_REVIVE_BEGIN world="+save+" owner="+owner+" natural=true gear=0 silver=6");
    }
    @Override public List<String> frames(){return SHOTS;}
    private CompoundTag field(ServerPlayer p){
        var tag=RoadEffort.profile(p.getPersistentData(),owner,false);
        return tag==null?new CompoundTag():tag.getCompound("field");
    }
    private boolean match(RoadFighter f){
        return owner.equals(f.owner())&&f.raider()&&f.onWatch()&&f.level()==first.level();
    }
    private void damage(LivingDamageEvent e){
        if(e.isCanceled()||!(e.getAmount()>0)||!(e.getEntity() instanceof RoadFighter f)||!match(f)||
                !(e.getSource().getDirectEntity() instanceof ServerPlayer p)||!owner.equals(p.getUUID()))return;
        if(p==first){contacts++;return;}
        if(p!=second||!full||paid>=0||p.distanceTo(f)>3.65f||!p.hasLineOfSight(f)){
            fault="unexpected return hit";return;
        }
        paid=p.level().getGameTime();punched=f;before=f.getHealth();
    }
    void fallen(ServerPlayer p,RoadFighter f){
        if(p!=first||dead||!match(f)){fault="unexpected death";return;}
        frozen=field(p).copy();down=p.level().getGameTime();
        log("EAST_REVIVE_DOWN at="+down+" slot="+f.slot()+" contacts="+contacts+
                " points="+frozen.getInt("points")+" delay="+frozen.getInt("delay")+" seq="+frozen.getLong("seq"));
        dead=true;
    }
    private void respawn(PlayerRespawnEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!owner.equals(p.getUUID()))return;
        if(!ready||!clicked||e.isEndConquered()||second!=null||first==p||!first.isDeadOrDying()||
                first.level()!=p.level()||!frozen.equals(field(p))||p.getHealth()!=20||p.getRespawnPosition()!=null){
            fault="uncopied reserve or wrong replacement";return;
        }
        born=p.level().getGameTime();second=p;feet=p.position();walked=0;
        log("EAST_REVIVE_BODY at="+born+" waited="+waiting+" points="+frozen.getInt("points")+
                " delay="+frozen.getInt("delay")+" seq="+frozen.getLong("seq")+" sameOwner=true hp=20");
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();long now=l.getGameTime();
        var book=VoyageBook.get(l);
        check(fault==null&&owner.equals(p.getUUID())&&l==first.serverLevel()&&now==l.getDayTime()&&
                l.getDifficulty()==Difficulty.NORMAL&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                !book.locked()&&book.coins(owner)==6&&book.escorts.live(owner)==null&&
                RoadCamp.get(l)==camp&&camp.count()>0,"changed east walk "+fault+" at="+now);
        var data=field(p);
        if(dead&&p==first){
            check(second==null&&p.isDeadOrDying()&&contacts>0&&walked>140&&data.equals(frozen)&&
                    data.getInt("points")<100&&data.getLong("seq")>0,"rested in death screen or no fight "+data);
            if(++waiting>=31&&now-down>=30)ready=true;
            return;
        }
        double leg=p.position().subtract(feet).horizontalDistance();
        check(p.isAlive()&&!p.isRemoved()&&leg<2.5,"walk interrupted "+feet+" -> "+p.position());
        feet=p.position();walked+=leg;
        if(p==first)return;
        check(second==p&&p.connection.player==p&&data.hasUUID("run")&&owner.equals(data.getUUID("run"))&&
                RoadVigor.rank(p)==0,"wrong personal reserve");
        int points=data.getInt("points");long seq=data.getLong("seq"),start=frozen.getLong("seq");
        if(!full){
            long dt=now-born,delay=frozen.getInt("delay");
            long expected=Math.min(100,frozen.getInt("points")+2*Math.max(0,dt-delay));
            check(FirstStop.MAIN.feet().equals(p.blockPosition())&&dt>=0&&dt<=55&&
                    points==expected&&data.getInt("delay")==Math.max(0,delay-dt)&&seq==start&&
                    data.getInt("steps")==frozen.getInt("steps")&&data.getBoolean("hit")==frozen.getBoolean("hit"),
                    "wrong passive refill at +"+dt+" expected="+expected+" got="+data);
            observed++;
            if(points==100){
                check(observed>=dt,"missed live ticks");
                log("EAST_REVIVE_FULL at="+now+" elapsed="+dt+" samples="+observed+" points=100 seq="+seq);
                full=true;
            }
            return;
        }
        if(paid<0){
            check(points==100&&seq==start,"charged before the first return strike");return;
        }
        check(seq==start+1&&points>=80&&points<=100,"double debit "+data);
        if(!sealed){
            check(points==80&&walked>140&&punched.getHealth()<before,"no paid field hit "+data);
            log("EAST_REVIVE_HIT at="+paid+" hand=empty slot="+punched.slot()+" walked="+walked+
                    " damage="+(before-punched.getHealth())+" points=80 seq="+seq);
            sealed=true;
        }else if(points==100&&!recovered){
            check(now-paid>=10&&now-paid<=40,"late return refill");
            log("EAST_REVIVE_REST at="+now+" elapsed="+(now-paid)+" points=100 seq="+seq);
            recovered=true;
        }
    }
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.24);
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return there&&mc.player.onGround();
    }
    private boolean shot(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!photo.test(mc,SHOTS.get(frames)))return false;
        frames++;return true;
    }
    private void press(Minecraft mc){
        var p=mc.player;
        RoadFighter near=null;
        for(var actor:mc.level.entitiesForRendering())if(actor instanceof RoadFighter f&&f.isAlive()&&
                f.raider()&&f.gateSide()==0&&p.hasLineOfSight(f)&&(near==null||p.distanceTo(f)<p.distanceTo(near)))near=f;
        if(near==null)return;
        boolean aim=walk.face(mc,near.getX(),near.getEyeY()-.34,near.getZ());
        double range=p.distanceTo(near);
        // Letting W up then tapping again in the first seven ticks
        // would start a vanilla sprint and bill movement, too.
        boolean forward=aim&&range>1.7;
        if(walking&&!forward)nextUp=age+9;
        walking=forward&&age>=nextUp;
        mc.options.keyUp.setDown(walking);
        if(!aim||range>2.75||age<nextHit||p.isSprinting()||!(mc.hitResult instanceof EntityHitResult h)||
                h.getEntity()!=near||p.getAttackStrengthScale(.5f)<.75f)return;
        mc.gameMode.attack(p,near);p.swing(InteractionHand.MAIN_HAND);
        nextHit=age+4;
        if(clicked)sent=true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        check(++age<3400,"revive stalled step="+step+" feet="+p.position()+" hp="+p.getHealth());
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyDown.setDown(false);
        if(dead&&!clicked){
            if(mc.screen instanceof DeathScreen menu){
                if(frames==1)shot(mc,photo);
                if(frames==2&&ready)for(var child:menu.children())if(child instanceof Button b&&b.active&&b.visible&&
                        b.getMessage().equals(Component.translatable("deathScreen.respawn"))){
                    clicked=true;b.onPress();break;
                }
            }
            return false;
        }
        if(mc.screen!=null||!p.isAlive())return false;
        if(clicked&&frames==2){
            if(full&&p.onGround()&&shot(mc,photo))step=0;
            return false;
        }
        switch(step){
            case 0->{if(age>=12&&go(mc,.5,.5))step++;}
            case 1->{if(go(mc,69,2.1))step++;}
            case 2->{if(walk.face(mc,89.5,86,5.5)&&shot(mc,photo))step++;}
            case 3->{
                if(go(mc,84.55,2.6)||p.getX()>84.2){
                    walk.stop(mc);walking=false;nextUp=age+9;step++;
                }
            }
            case 4->{
                if(!sent)press(mc);
                else{
                    mc.options.keyDown.setDown(!recovered);
                    if(frames==4&&sealed)shot(mc,photo);
                    if(frames==5&&recovered&&shot(mc,photo))return true;
                }
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        MinecraftForge.EVENT_BUS.unregister(respawn);MinecraftForge.EVENT_BUS.unregister(damage);
        check(p==second&&p.isAlive()&&p.getInventory().isEmpty()&&clicked&&sent&&frames==SHOTS.size()&&
                fault==null&&sealed&&recovered&&field(p).getInt("points")==100&&RoadVigor.rank(p)==0&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"incomplete respawn journey");
        log("REGIONAL_EAST_REVIVE_OK world="+save+" owner="+owner+" hp="+p.getHealth()+
                " life=2 gear=0 rank=0 silver=6 points=100 charged=20");
    }
}
