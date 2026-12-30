package cn.crownatlas;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** Original adventure inventory, shop buttons, normal hotbar and held use key.
 * Events only observe real server entities. The player never receives a kit
 * from the fixture and an NPC's arrow cannot count as a player release. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRyeBow {
    private static volatile AtlasSmokeRyeBow active;
    private final UUID owner;
    private UUID run;
    private final Set<UUID> shots=new HashSet<>(),strikes=new HashSet<>(),enemy=new HashSet<>();
    private float damage;
    private boolean gotBow,sawArcher,sawBlade,friendly,fullDraw;
    private int leastArrows=12,combatShots;
    private int page,timer,slot=-1,cooldown,holding,releases,vigorLow=101,vigorHigh=-1;
    private boolean drawing,capturing,drawn;

    AtlasSmokeRyeBow(ServerPlayer p){
        owner=p.getUUID();
        check(p.serverLevel().getDifficulty()==Difficulty.NORMAL&&p.getInventory().countItem(Items.BOW)==0&&
                p.getInventory().countItem(Items.ARROW)==0&&RoadVigor.rank(p)==0,"not a fresh archer");
        active=this;
    }
    private boolean ours(RoadFighter f){return run!=null&&run.equals(f.run())&&owner.equals(f.owner());}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void spawn(EntityJoinLevelEvent e){
        var a=active;
        if(a==null||a.run==null||e.isCanceled()||e.getLevel().isClientSide()||
                !(e.getEntity() instanceof AbstractArrow shot)||e.loadedFromDisk())return;
        var shooter=shot.getOwner();
        double speed=shot.getDeltaMovement().length();
        if(shooter instanceof ServerPlayer p&&a.owner.equals(p.getUUID())&&p.getMainHandItem().is(Items.BOW)){
            if(!a.shots.add(shot.getUUID()))return;
            // Letting go of the test use key can loose the last arrow after
            // the victory transition. Count that projectile, but not as an attack in combat.
            var c=VoyageBook.get(p.serverLevel()).escorts.live(p.getUUID());
            if(c!=null&&a.run.equals(c.run)&&c.stage==Stage.FIGHT)a.combatShots++;
            a.fullDraw|=speed>2.5;
            log("RYE_ARROW player="+p.getUUID()+" shot="+shot.getUUID()+" speed="+speed+" at="+shot.position());
        }else if(shooter instanceof RoadFighter f&&a.ours(f)&&f.slot()==4&&a.enemy.add(shot.getUUID()))
            log("RYE_RAIDER_ARROW slot=4 shot="+shot.getUUID()+" speed="+speed+" at="+shot.position());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent e){
        var a=active;
        if(a==null||a.run==null||e.isCanceled()||e.getAmount()<=0||e.getEntity().level().isClientSide())return;
        var direct=e.getSource().getDirectEntity();
        if(direct instanceof AbstractArrow shot&&a.shots.contains(shot.getUUID())){
            if(e.getEntity() instanceof RoadFighter f&&a.ours(f)&&f.raider()){
                a.strikes.add(shot.getUUID());
                a.damage+=e.getAmount();
                log("RYE_ARROW_HIT shot="+shot.getUUID()+" target="+f.slot()+" hp="+f.getHealth()+" amount="+e.getAmount());
            }else if(e.getEntity() instanceof RoadFighter||e.getEntity() instanceof RoadMule)a.friendly=true;
        }
        if(a.owner.equals(e.getEntity().getUUID())||e.getEntity() instanceof RoadMule)
            log("RYE_RISK target="+e.getEntity().getType()+" hp="+e.getEntity().getHealth()+" amount="+
                    e.getAmount()+" source="+e.getSource().getMsgId());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void died(LivingDeathEvent e){
        var a=active;
        if(a==null||e.isCanceled()||e.getEntity().level().isClientSide())return;
        var dead=e.getEntity();
        if(dead instanceof RoadFighter f&&a.ours(f)||dead instanceof RoadMule||a.owner.equals(dead.getUUID()))
            log("RYE_FALL target="+dead.getUUID()+" cause="+e.getSource().getMsgId()+" "+a.stats());
    }

    void sample(ServerPlayer p,Company c,long cash){
        var inv=p.getInventory();
        int arrows=inv.countItem(Items.ARROW);
        if(!gotBow&&inv.countItem(Items.BOW)>0){
            check(inv.countItem(Items.BOW)==1&&arrows==12&&cash==2,"wrong counter kit "+arrows+"/"+cash);
            gotBow=true;log("RYE_BOW_BUY silver=2 bows=1 arrows=12");
        }
        if(c==null||!c.active())return;
        if(run==null)run=c.run;
        check(gotBow&&run.equals(c.run)&&cash==0&&inv.countItem(Items.BOW)==1,"new kit or missing money");
        if(c.stage!=Stage.FIGHT)return;
        leastArrows=min(leastArrows,arrows);
        var l=p.serverLevel();
        if(!sawArcher&&l.getEntity(RoadFighter.id(l,run,4)) instanceof RoadFighter f&&ours(f)&&
                f.getMainHandItem().is(Items.BOW)){
            sawArcher=true;log("RYE_ARCHER slot=4 at="+f.position());
        }
        if(!sawBlade&&l.getEntity(RoadFighter.id(l,run,3)) instanceof RoadFighter f&&ours(f)&&
                !f.getMainHandItem().isEmpty()&&!f.getMainHandItem().is(Items.BOW)){
            sawBlade=true;log("RYE_BLADE slot=3 weapon="+f.getMainHandItem());
        }
    }
    private static Button find(Minecraft mc,Component key){
        if(mc.screen!=null)for(var child:mc.screen.children())if(child instanceof Button b&&b.active&&b.visible&&
                b.getMessage().getString().equals(key.getString()))return b;
        return null;
    }
    private static void click(Minecraft mc,Button b){
        var screen=mc.screen;
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.getChildAt(x,y).orElse(null)==b&&
                screen.mouseClicked(x,y,0),"covered weapon button "+b.getMessage());
        screen.mouseReleased(x,y,0);
        log("RYE_BOW_CLICK "+b.getMessage().getString());
    }
    boolean shop(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(++timer<7)return false;
        if(page==0){
            var b=find(mc,Component.translatable("journey.crownatlas.kit.open"));
            if(b!=null){
                check(mc.screen instanceof EscortClient.Panel ui&&ui.offer.place()==Place.FARM&&ui.offer.cash()==6,"wrong grain desk");
                click(mc,b);page++;timer=0;
            }
        }else if(page==1){
            var b=find(mc,Component.translatable("journey.crownatlas.kit.bow",4));
            if(b!=null&&photo.test(mc,"rye_armoury")){click(mc,b);page++;timer=0;}
        }else if(mc.screen instanceof EscortClient.Panel ui&&ui.offer.cash()==2&&ui.offer.place()==Place.FARM&&
                ui.button(Act.HIRE,0)!=null&&mc.player.getInventory().countItem(Items.ARROW)==12){
            for(int i=0;i<9;i++)if(mc.player.getInventory().getItem(i).is(Items.BOW)){slot=i;break;}
            check(slot>=0,"bow was not issued into the empty hotbar");
            return true;
        }
        return false;
    }
    private boolean picked;
    boolean selected(Minecraft mc){
        if(mc.screen!=null)return false;
        if(!picked){
            KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());picked=true;
            log("RYE_BOW_SLOT real="+(slot+1));return false;
        }
        return mc.player.getMainHandItem().is(Items.BOW);
    }
    // Stand to the south of the column, outside the line between mule and guards.
    void approach(Minecraft mc,AtlasSmokeTrailWalk walk,boolean fight){
        if(!selected(mc))return;
        if(fight)walk.face(mc,97.5,86.25,4.5);
        else walk.go(mc,82.75,2.72,.38);
    }

    private static Vec3 aim(RoadFighter f,Vec3 eye){
        double t=min(8,eye.distanceTo(f.getEyePosition())/2.95);
        // Measure the visible step. Lead by the flight time of a drawn bow
        // and compensate for drop between successive vanilla projectile ticks.
        double dx=max(-.17,min(.17,f.getX()-f.xo)),dz=max(-.17,min(.17,f.getZ()-f.zo));
        return f.position().add(t*dx,1.08+.10+.025*t*max(0,t-1),t*dz);
    }
    private static RoadFighter enemy(Minecraft mc){
        var p=mc.player;
        var eye=p.getEyePosition();
        var nearby=mc.level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(26));
        double score=Double.POSITIVE_INFINITY;
        RoadFighter target=null;
        for(var e:nearby){
            if(!(e instanceof RoadFighter f)||!f.raider()||!f.isAlive()||!p.hasLineOfSight(f))continue;
            var at=aim(f,eye);
            boolean covered=false;
            for(var guard:nearby)if((guard instanceof RoadMule||guard instanceof RoadFighter ally&&!ally.raider())&&
                    guard.isAlive()&&guard.getBoundingBox().inflate(.22).clip(eye,at).isPresent()){
                covered=true;break;
            }
            if(covered)continue;
            double d=f.distanceTo(p);
            double priority=d<4?d-40:f.slot()==4?d-24:d;
            if(priority<score){target=f;score=priority;}
        }
        return target;
    }
    private void meter(){
        int value=RoadPulse.meter();
        if(value>=0){
            check(value<=100,"invalid stamina");
            vigorHigh=max(vigorHigh,value);
            vigorLow=min(vigorLow,value);
        }
    }
    void finishDraw(Minecraft mc,BiPredicate<Minecraft,String> photo){
        mc.options.keyUse.setDown(false);
        if(capturing&&!drawn)drawn=photo.test(mc,"rye_draw");
    }
    boolean shoot(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        meter();
        if(!selected(mc))return true;
        if(cooldown>0){cooldown--;return true;}
        if(p.getInventory().countItem(Items.ARROW)==0){finishDraw(mc,photo);return false;}
        var target=enemy(mc);
        if(target==null){
            // Never release a shot through the friendly column. Move to a clear shoulder.
            walk.go(mc,p.getX()<89?90.25:93.25,p.getX()<89?2.75:2.10,.46);
            return true;
        }
        var at=aim(target,p.getEyePosition());
        boolean aimed=walk.face(mc,at.x,at.y,at.z);
        if(!drawing){
            if(!aimed)return true;
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
            holding=0;drawing=true;
            return true;
        }
        int ticks=p.getTicksUsingItem();
        if(!p.isUsingItem()){
            if(++holding>7){drawing=false;mc.options.keyUse.setDown(false);cooldown=3;}
            return true;
        }
        check(p.getUseItem().is(Items.BOW),"wrong active item");
        if(!drawn&&ticks>=15){
            capturing=true;
            drawn=photo.test(mc,"rye_draw");
        }
        if(ticks>=21&&aimed&&drawn){
            mc.options.keyUse.setDown(false);
            drawing=false;cooldown=7;releases++;
            log("RYE_RELEASE n="+releases+" ticks="+ticks+" target="+target.slot()+" distance="+p.distanceTo(target)+
                    " yaw="+p.getYRot()+" pitch="+p.getXRot()+" arrows="+p.getInventory().countItem(Items.ARROW)+" vigor="+RoadPulse.meter());
        }
        return true;
    }
    private String stats(){
        return "shots="+shots.size()+" hits="+strikes.size()+" damage="+damage+" enemyArrows="+enemy.size()+
                " leastArrows="+leastArrows+" meter="+vigorHigh+".."+vigorLow;
    }
    void verify(ServerPlayer p,UUID order){
        check(owner.equals(p.getUUID())&&order.equals(run)&&gotBow&&sawBlade&&sawArcher&&
                picked&&drawn&&releases>0&&fullDraw&&leastArrows<12&&!friendly&&vigorHigh>=0&&
                (damage>0||vigorLow<vigorHigh)&&RoadVigor.rank(p)==1,"archery not demonstrated "+stats()+" rank="+RoadVigor.rank(p));
        var inventory=p.getInventory();
        var bow=inventory.items.stream().filter(i->i.is(Items.BOW)).findFirst().orElseThrow();
        int left=inventory.countItem(Items.ARROW);
        check(inventory.countItem(Items.BOW)==1&&combatShots>0&&shots.size()==bow.getDamageValue()&&
                left>=12-shots.size(),"bow wear or missing arrows");
        log("RYE_BOW_AMMO run="+run+" combat="+combatShots+" other="+(shots.size()-combatShots)+
                " remaining="+left+" wear="+bow.getDamageValue()+" aimReleases="+releases);
        active=null;
        log("RYE_BOW_OK "+stats()+" rank=1 silver=9 friendly=false");
    }
}
