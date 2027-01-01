package cn.crownatlas;

import java.util.HashSet;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** A solo adventurer spends the original purse and stands between the mule and
 * slot four. Observe both ends of the same arrow. No replacement hits or gear. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadGuard {
    private static volatile AtlasSmokeRoadGuard active;
    private final UUID player;
    private final AtlasSmokeRearm rearm;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final HashSet<UUID> shots=new HashSet<>();
    private final java.util.Set<UUID> visible=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile UUID run,stopped;
    private volatile String error;
    private volatile Stage stage=Stage.HOME;
    private volatile double metres,animalX;
    private volatile int merchant=-1,enemy=-1,fork,coins=6;
    private volatile boolean armed,swapped,returned;
    private volatile ServerPlayer dead;
    private Vec3 last;
    private double walked,peak;
    private long drawn=-1;
    private int shortest=999,ticks,paid,wear,airborne,blocks;
    private volatile int step;
    private int age,clicks,slot,high=-1,low=101;
    private boolean use,respawn,deathFrame;

    AtlasSmokeRoadGuard(ServerPlayer p,AtlasSmokeRearm rearm){
        this.rearm=rearm;
        player=p.getUUID();last=p.position();
        var b=VoyageBook.get(p.serverLevel());
        check(p.serverLevel().getDifficulty()==Difficulty.NORMAL&&!b.locked()&&b.coins(player)==6&&
                b.escorts.live(player)==null&&p.getOffhandItem().isEmpty()&&
                p.getInventory().countItem(Items.IRON_SWORD)==0&&p.getInventory().countItem(Items.SHIELD)==0,
                "expected fresh unarmed guard");
        active=this;
    }
    private boolean ours(RoadFighter f){
        return run!=null&&run.equals(f.run())&&player.equals(f.owner())&&f.slot()==4;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launched(EntityJoinLevelEvent e){
        var g=active;
        if(g==null||g.run==null||e.isCanceled()||!(e.getEntity() instanceof Arrow a)||
                a.getType()!=EntityType.ARROW||!(a.getOwner() instanceof RoadFighter f))return;
        if(e.getLevel().isClientSide()){
            // Contract fields are not sent to the client. Match the tracked actor and the projectile UUID.
            if(f.getId()==g.enemy&&f.slot()==4)g.visible.add(a.getUUID());
            return;
        }
        if(!g.ours(f))return;
        int held=(int)(e.getLevel().getGameTime()-g.drawn);
        if(g.drawn<0||held<20||e.loadedFromDisk()||a.shouldBeSaved()||a.pickup!=Arrow.Pickup.DISALLOWED||
                a.getDeltaMovement().length()<1||!g.shots.add(a.getUUID()))g.error="invalid arrow release";
        if(g.rearm!=null)g.rearm.released(f,a,g.shots.size(),held);
        g.shortest=min(g.shortest,held);
        g.drawn=-1;
        log("GUARD_RELEASE run="+g.run+" arrow="+a.getUUID()+" ticks="+held+" at="+a.position());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(ShieldBlockEvent e){
        var g=active;
        var s=e.getDamageSource();
        if(g==null||e.isCanceled()||!(e.getEntity() instanceof ServerPlayer p)||!g.player.equals(p.getUUID())||
                !(s.getDirectEntity() instanceof Arrow a)||!(s.getEntity() instanceof RoadFighter f)||!g.ours(f))return;
        double facing=p.getLookAngle().dot(f.getEyePosition().subtract(p.getEyePosition()).normalize());
        if(!p.isBlocking()||!p.getUseItem().is(Items.SHIELD)||p.getUsedItemHand()!=InteractionHand.OFF_HAND||
                facing<.85||a.getOwner()!=f||!g.shots.contains(a.getUUID())||
                !(e.getBlockedDamage()>0&&e.getBlockedDamage()>=e.getOriginalBlockedDamage()))g.error="invalid front block";
        if(g.stopped==null)g.stopped=a.getUUID();
        g.blocks++;
        log("GUARD_BLOCK run="+g.run+" arrow="+a.getUUID()+" facing="+facing+" amount="+e.getBlockedDamage());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var g=active;
        if(g==null||e.isCanceled()||e.getEntity().level().isClientSide||!(e.getAmount()>0)||
                !(e.getSource().getDirectEntity() instanceof Arrow a)||!g.shots.contains(a.getUUID()))return;
        if(a.getUUID().equals(g.stopped)||!(e.getSource().getEntity() instanceof RoadFighter f)||
                !g.ours(f)||!RoadCompany.hostile(f,e.getEntity()))g.error="blocked or unrelated actor damaged";
    }
    void fallen(ServerPlayer p,RoadFighter f){
        if(player.equals(p.getUUID())&&f.raider()&&player.equals(f.owner())&&run!=null&&run.equals(f.run()))
            dead=p;
    }

    void sample(ServerPlayer p){
        if(p.isRemoved()||!player.equals(p.getUUID()))return;
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        var c=b.escorts.live(player);
        check(error==null&&!b.locked(),"guard event "+error);
        if(dead!=null&&!returned){
            if(dead==p)return;
            check(p.isAlive()&&FirstStop.MAIN.feet().equals(p.blockPosition())&&p.getRespawnPosition()==null,
                    "unrecognized guard respawn");
            last=p.position();returned=true;
        }
        var pos=p.position();
        double leg=pos.subtract(last).horizontalDistance();
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&leg<1.15&&abs(pos.y-last.y)<1.25,
                "broken guard walk "+last+" -> "+pos);
        walked+=leg;peak=max(peak,leg);last=pos;
        if(merchant<0&&l.getEntity(Wayfarer.stableId(l,EscortMarch.FARM)) instanceof Wayfarer w)merchant=w.getId();
        coins=(int)b.coins(player);
        if(paid<2&&coins!=(paid==0?6:2)){
            boolean blade=paid==0;
            check(coins==(blade?2:0)&&p.getInventory().countItem(Items.IRON_SWORD)==1&&
                    (blade?p.getOffhandItem().isEmpty():p.getOffhandItem().is(Items.SHIELD)&&
                    p.getInventory().countItem(Items.SHIELD)==1),"unverified receipt "+coins);
            paid++;
            log("GUARD_BUY silver="+coins+" item="+(blade?"blade":"shield"));
        }
        if(paid==2)check(coins==0,"unexpected pay");
        if(c==null)return;
        check(c.count()==0&&c.food==0&&c.dead==0&&c.delivered==0,"non-solo party");
        if(c.active()){
            if(run==null)run=c.run;
            check(paid==2&&run.equals(c.run)&&!c.woods,"contract changed");
            if(c.feet[MULE]!=null)animalX=c.feet[MULE].x();
            if(c.stage==Stage.FORK&&l.getEntity(RoadMule.id(l,run)) instanceof RoadMule)fork++;
            if(c.stage==Stage.FIGHT){
                check(p.getMainHandItem().is(Items.IRON_SWORD)&&p.getOffhandItem().is(Items.SHIELD),"guard kit lost");
                wear=max(wear,p.getOffhandItem().getDamageValue());
                if(l.getEntity(RoadFighter.id(l,run,4)) instanceof RoadFighter f&&ours(f)){
                    enemy=f.getId();
                    boolean bow=f.getMainHandItem().is(Items.BOW);
                    if(bow&&f.isUsingItem()){
                        if(drawn<0)drawn=l.getGameTime();
                        armed=true;
                    }else drawn=-1;
                    if(stopped!=null&&f.getMainHandItem().is(Items.STONE_SWORD)&&p.distanceTo(f)<4.8)swapped=true;
                }
                int n=0;
                for(var id:shots)if(l.getEntity(id) instanceof Arrow)n++;
                airborne=max(airborne,n);
                check(n<=1,"duplicate flights");
                if(rearm!=null)rearm.continued(c,shots.size());
            }
        }
        stage=c.stage;metres=c.metres;
        if(++ticks%80==0)log("GUARD_STEP t="+ticks+" step="+step+" stage="+stage+" pos="+pos+
                " mule="+animalX+" enemy="+enemy+" shots="+shots.size()+" blocks="+blocks+" sword="+swapped+" hp="+p.getHealth());
    }
    private void next(){step++;age=0;}
    // Dedicated QA hand-off before the route menu opens. The original
    // guard/rearm drivers still choose DIRECT and keep their own listeners.
    UUID takeUnchosenFork(){
        if(step!=11)return null;
        check(active==this&&run!=null&&stage==Stage.FORK&&fork>=18&&paid==2&&coins==0&&clicks==5&&
                walked>119&&shots.isEmpty()&&rearm==null&&dead==null&&error==null,"invalid fork walk");
        active=null;
        return run;
    }
    private static EscortClient.Panel menu(Minecraft mc){
        return mc.screen instanceof EscortClient.Panel ui?ui:null;
    }
    private boolean click(Minecraft mc,Button b,String act){
        var screen=mc.screen;
        if(screen==null||b==null||!b.active||!b.visible||age<6)return false;
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.getChildAt(x,y).orElse(null)==b&&
                screen.mouseClicked(x,y,0),"covered "+act);
        screen.mouseReleased(x,y,0);
        log("ESCORT_CLICK act="+act+" i=0 at="+x+","+y+" size="+screen.width+"x"+screen.height);
        clicks++;
        return true;
    }
    private Button kit(Minecraft mc,String key,Object... args){
        var title=Component.translatable("journey.crownatlas.kit."+key,args);
        if(mc.screen!=null)for(var item:mc.screen.children())if(item instanceof Button b&&b.active&&b.visible&&
                b.getMessage().getString().equals(title.getString()))return b;
        return null;
    }
    private void use(Minecraft mc,boolean down){
        if(down&&!use)KeyMapping.click(mc.options.keyUse.getKey());
        mc.options.keyUse.setDown(down);use=down;
    }
    private void party(Minecraft mc){
        if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
    }
    private void block(Minecraft mc){
        var f=mc.level.getEntity(enemy);
        if(f!=null)for(var a:mc.level.getEntitiesOfClass(Arrow.class,mc.player.getBoundingBox().inflate(20)))
            if(a.getOwner()==f)visible.add(a.getUUID());
        boolean ready=f==null?walk.face(mc,97.5,86.2,4.5):walk.face(mc,f.getX(),f.getEyeY()-.25,f.getZ());
        if(ready||use)use(mc,true);
    }

    private boolean withdraw(Minecraft mc,EscortClient.Panel ui,BiPredicate<Minecraft,String> photo){
        switch(step){
            case 16->{
                block(mc);
                if(rearm.ready()&&photo.test(mc,"rye_rearmed")){use(mc,false);next();}
            }
            case 17,18->{
                party(mc);
                if(ui!=null&&ui.offer.team().stage==Stage.FIGHT&&click(mc,ui.button(Act.ABORT,0),"ABORT"))next();
            }
            case 19->{if(stage==Stage.HOME&&mc.screen==null)next();}
            case 20->{
                party(mc);
                if(ui==null||age<9)return false;
                var c=ui.offer.team();
                check(!c.active()&&c.last==Result.FLED&&c.failed==1&&c.delivered==0&&
                        ui.offer.cash()==0&&ui.offer.tomorrow()==3&&ui.button(Act.GIVE,0)==null,"wrong withdrawal result");
                if(photo.test(mc,"rye_result")){ui.onClose();next();}
            }
            case 21->{return age>8&&mc.screen==null;}
        }
        return false;
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(rearm!=null&&step==16&&!rearm.resume(mc))return false;
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        var ui=menu(mc);
        walk.stop(mc);
        mc.options.keySprint.setDown(false);
        mc.options.keyJump.setDown(false);
        check(++age<(step==9?2600:step==16?1200:540),"guard timeout step="+step+" pos="+p.position()+
                " stage="+stage+" menu="+mc.screen+" shot="+stopped+" visible="+visible+" meter="+high+"/"+low);
        int bar=RoadPulse.meter();
        if(bar>=0&&stage==Stage.FIGHT){high=max(high,bar);low=min(low,bar);}
        if(rearm!=null&&step>=16)return withdraw(mc,ui,photo);
        switch(step){
            case 0->{if(age>18&&merchant>=0&&photo.test(mc,"rye_entry"))next();}
            case 1->{if(walk.go(mc,2.34,47.35,.35))next();}
            case 2->{
                if(mc.level.getEntity(merchant) instanceof Wayfarer w&&walk.face(mc,w.getX(),w.getY()+1.17,w.getZ())&&
                        mc.hitResult instanceof EntityHitResult h&&h.getEntity()==w){
                    check(mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"farmer refused");
                    next();
                }
            }
            case 3,5->{
                int cost=step==3?6:2;
                if(ui!=null&&ui.offer.place()==Place.FARM&&ui.offer.cash()==cost&&coins==cost&&
                        click(mc,kit(mc,"open"),"KIT_OPEN"))next();
            }
            case 4->{
                var b=kit(mc,"blade",4);
                if(age>=8&&b!=null&&photo.test(mc,"rye_armoury")&&click(mc,b,"KIT_BLADE"))next();
            }
            case 6->{if(click(mc,kit(mc,"shield",2),"KIT_SHIELD"))next();}
            case 7->{
                if(ui==null||ui.offer.cash()!=0||coins!=0||!p.getOffhandItem().is(Items.SHIELD)||age<9)return false;
                slot=0;
                while(slot<9&&!p.getInventory().getItem(slot).is(Items.IRON_SWORD))slot++;
                check(slot<9&&ui.offer.team().count()==0,"missing hotbar blade");
                if(photo.test(mc,"rye_hired"))next();
            }
            case 8->{if(ui!=null&&click(mc,ui.button(Act.START,0),"START"))next();}
            case 9->{
                if(!p.getMainHandItem().is(Items.IRON_SWORD)&&mc.screen==null&&age%15==1)
                    KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                walk.follow(mc,metres,5.65,.48);
                if(stage==Stage.FORK&&fork>=18){walk.stop(mc);next();}
            }
            case 10->{
                // Walk past the stationary mule on the south shoulder, inside the order radius.
                if(p.getX()<69.5)walk.go(mc,70.5,2.30,.43);
                else if(walk.go(mc,83,2.30,.43))next();
            }
            case 11->{
                party(mc);
                if(ui!=null&&ui.offer.team().stage==Stage.FORK&&age>9&&photo.test(mc,"rye_fork"))next();
            }
            case 12->{if(ui!=null&&click(mc,ui.button(Act.DIRECT,0),"DIRECT"))next();}
            case 13->{
                // For a second shot keep a clear diagonal to the archer.
                // The original right shoulder now intersects both swordsmen
                // and correctly leads him to put the bow away.
                if(stage==Stage.DIRECT&&rearm!=null){
                    if(walk.go(mc,min(92.6,animalX+8.75),-7.2,.42)&&p.getX()>92)next();
                }else if(stage==Stage.DIRECT&&walk.go(mc,min(88.7,animalX+11.6),2.30,.42)&&p.getX()>88)next();
                else if(stage==Stage.FIGHT)next();
            }
            case 14->{
                block(mc);
                if(armed&&p.isBlocking()&&high>=0&&photo.test(mc,"rye_action"))next();
            }
            case 15->{
                block(mc);
                if(stopped!=null&&low<high&&photo.test(mc,"rye_shield")){
                    use(mc,false);next();
                }
            }
            case 16->{
                if(!(mc.level.getEntity(enemy) instanceof RoadFighter f))return false;
                if(!swapped){
                    walk.go(mc,f.getX(),f.getZ(),1.25);
                    mc.options.keySprint.setDown(true);
                    mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
                }else if(walk.face(mc,f.getX(),f.getEyeY()-.24,f.getZ())&&
                        f.getMainHandItem().is(Items.STONE_SWORD)&&photo.test(mc,"rye_blade"))next();
            }
            case 17->{
                if(mc.screen instanceof DeathScreen d){
                    if(!deathFrame)deathFrame=photo.test(mc,"rye_death");
                    if(deathFrame&&!respawn)for(var child:d.children())if(child instanceof Button b&&b.active&&b.visible&&
                            b.getMessage().equals(Component.translatable("deathScreen.respawn"))){
                        respawn=true;b.onPress();break;
                    }
                }else if(stage==Stage.HOME&&(dead==null||returned)&&p.isAlive()&&p.onGround())next();
                else if(mc.level.getEntity(enemy) instanceof RoadFighter f)walk.face(mc,f.getX(),f.getEyeY(),f.getZ());
            }
            case 18->{
                party(mc);
                if(ui==null||age<9)return false;
                var c=ui.offer.team();
                check(ui.offer.cash()==0&&ui.offer.tomorrow()==3&&c.last==(returned?Result.SLAIN:Result.MULE)&&
                        !c.active()&&c.failed==1&&c.delivered==0&&ui.button(Act.GIVE,0)==null,"false guard result");
                if(photo.test(mc,"rye_result")){ui.onClose();next();}
            }
            case 19->{return mc.screen==null&&age>10;}
        }
        return false;
    }
    void verify(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);
        var read=VoyageBook.read(b.save(new net.minecraft.nbt.CompoundTag()));
        var c=read.escorts.live(player);
        check(!read.locked()&&read.coins(player)==0&&c!=null&&c.run==null&&!c.active()&&c.delivered==0&&
                c.failed==1&&c.count()==0&&c.last==(rearm!=null?Result.FLED:returned?Result.SLAIN:Result.MULE)&&
                l.getEntity(RoadMule.id(l,run))==null&&p.isAlive(),"unsettled guard contract");
        check(AtlasSmokeCamp.released(l,player,run),"stale fighter");
        for(var id:shots)check(l.getEntity(id)==null,"surviving stray arrow");
        check(dead==null?!returned:returned&&respawn&&deathFrame,"partial respawn");
        check(clicks==(rearm==null?6:8)&&paid==2&&walked>119&&armed&&(rearm!=null||swapped)&&high<=100&&low>=0&&low<high&&
                stopped!=null&&visible.contains(stopped)&&blocks>0&&shortest>=20&&airborne==1&&error==null,
                "guard proof missing "+stopped+" "+visible+" "+airborne+" "+error);
        active=null;
        if(rearm!=null){
            check(shots.size()==2&&dead==null&&!returned,"missed second live arrow");
            rearm.finish(c);
            log("ESCORT_RESULT route=rye_rearm metres="+walked+" peak="+peak+" signed="+run+
                    " silver=0 survivors=0 dead=0 injured=false hits=0 kit=0 sword=true combat=true nextDay=false rejoin=true inputs="+clicks);
            return;
        }
        log("GUARD_OK run="+run+" arrow="+stopped+" shots="+shots.size()+" draw="+shortest+" blocked="+blocks+
                " high="+high+" low="+low+" wear="+wear+" outcome="+c.last);
        log("ESCORT_RESULT route=rye_guard metres="+walked+" peak="+peak+" signed="+run+
                " silver=0 survivors=0 dead=0 injured=false hits=0 kit=0 sword=true combat=true nextDay=false rejoin=false inputs="+clicks);
    }
}
