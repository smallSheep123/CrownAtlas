package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** A second, isolated lane exercise after the crossing actors have retired.
 * The sword, shield and target are a fixture. Inputs go through vanilla.
 * Never write stamina, cooldown, health, progress, position or the clock. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWinded {
    private static volatile AtlasSmokeWinded active;
    private final ItemStack sword=new ItemStack(Items.IRON_SWORD),shield=new ItemStack(Items.SHIELD);
    private ServerPlayer player;
    private Company fixture;
    private RoadFighter target;
    private volatile boolean start,finish,cleared;
    private volatile int body=-1,energy=-1,blocked,hits;
    private int age,step,taps,ticks,lastTap=-10,held=-1,firstHeal,healing,low=101;
    private long beforeSeq,misses;
    private String fault;
    private float raw,before,cooldown,weak,strong;
    private int pointsBefore=-1;
    private boolean armed;
    private void place(ServerPlayer p){
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        var id=p.getUUID();
        check(Boolean.getBoolean("atlas.smoke")&&active==null&&l.getServer().getPlayerCount()==1&&
                l.getServer().isSingleplayerOwner(p.getGameProfile())&&l.getServer().overworld()==l&&
                p.isAlive()&&p.onGround()&&!p.isCreative()&&!p.isSpectator()&&p.getInventory().isEmpty()&&
                b.escorts.live(id)==null&&!b.locked()&&b.coins(id)==6&&RoadVigor.rank(p)==0,"not a fresh solo lane");
        // A non-paying fixture in the already authenticated lane. Company
        // identity is required by RoadVigor. The column itself stays at the
        // normal ambush point, outside its 42 m materialisation radius. Never
        // renew the absence timer or keep this fixture for a real journey.
        var at=EscortTrail.route(false);
        var anchor=at.at(at.fork()+12);
        check(p.distanceToSqr(anchor.x(),anchor.y(),anchor.z())>45*45,"live column too close");
        var station=StreetLifeGround.footing(l,p.getX()+1.9,p.getY(),p.getZ());
        check(station!=null&&abs(station.y-p.getY())<.55,"bad sparring spot");
        player=p;
        fixture=new Company(id);fixture.start();
        fixture.metres=at.fork()+12;
        fixture.feet[MULE]=new Spot(anchor.x(),anchor.y(),anchor.z(),anchor.yaw());
        fixture.hp[3]=FULL;
        fixture.feet[3]=new Spot(station.x,station.y,station.z,90);
        fixture.advance(Stage.FIGHT);
        active=this;
        target=RoadFighter.spawn(l,fixture.run,id,3,true,station,90,FULL);
        check(target!=null&&p.hasLineOfSight(target)&&target.getArmorValue()==0,"no unarmoured training target");
        check(b.escorts.people.putIfAbsent(id,fixture)==null,"unexpected active contract");
        p.setItemSlot(EquipmentSlot.MAINHAND,sword);p.setItemSlot(EquipmentSlot.OFFHAND,shield);
        p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        body=target.getId();
        log("WIND_FIXTURE run="+fixture.run+" actor="+target.getUUID()+" range="+p.distanceTo(target));
    }
    private CompoundTag bar(){
        var profile=RoadEffort.profile(player.getPersistentData(),player.getUUID(),false);
        if(profile==null)return null;
        var tag=profile.getCompound("fight");
        check(tag.hasUUID("run")&&fixture.run.equals(tag.getUUID("run"))&&tag.contains("points",Tag.TAG_INT),
                "wrong stamina owner/run");
        return tag;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent e){
        var a=active;
        if(a==null||e.getEntity()!=a.player||e.getTarget()!=a.target)return;
        var p=a.player;
        var tag=a.bar();
        if(a.armed||a.hits>=2||tag==null||!p.onGround()||p.isSprinting()||p.isUsingItem()||
                !p.getMainHandItem().is(Items.IRON_SWORD)||!p.hasLineOfSight(a.target)){
            a.fault="unexpected attack";return;
        }
        a.armed=true;
        a.before=a.target.getHealth();a.raw=0;a.cooldown=p.getAttackStrengthScale(.5f);
        a.pointsBefore=tag.getInt("points");a.beforeSeq=tag.getLong("seq");
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(LivingHurtEvent e){
        var a=active;
        if(a==null||e.getEntity()!=a.target)return;
        if(!a.armed||a.raw!=0||e.isCanceled()||e.getSource().getDirectEntity()!=a.player||
                !e.getSource().is(DamageTypes.PLAYER_ATTACK)){a.fault="foreign impact";return;}
        a.raw=e.getAmount();
    }
    private void observe(CompoundTag tag){
        float dealt=before-target.getHealth();
        boolean tired=hits==0;
        float expected=raw*(tired?.45f:1);
        log("WIND_HIT test="+(tired?"TIRED":"FRESH")+" actor="+target.getUUID()+" points="+pointsBefore+
                " charge="+cooldown+" raw="+raw+" loss="+dealt+" hp="+target.getHealth());
        check(cooldown>=.999f&&abs(raw-6)<.01&&abs(dealt-expected)<.01&&
                (tired?pointsBefore<20&&blocked>=20:pointsBefore==100)&&tag.getLong("seq")==beforeSeq+1,
                "mismatched cooldown, stamina or actual health loss");
        if(tired)weak=dealt;else strong=dealt;
        armed=false;hits++;
    }
    void sample(ServerPlayer p){
        if(!start||cleared)return;
        if(player==null){place(p);return;}
        var b=VoyageBook.get(p.serverLevel());
        check(++ticks<220&&fault==null&&p==player&&p.isAlive()&&target.isAlive()&&
                b.escorts.live(p.getUUID())==fixture&&fixture.stage==Stage.FIGHT&&
                fixture.delivered==0&&fixture.failed==0&&b.coins(p.getUUID())==6,"wind fixture interrupted "+fault);
        var tag=bar();
        if(tag==null){check(ticks<8,"no road stamina");return;}
        int now=tag.getInt("points");
        if(armed&&raw>0)observe(tag);
        if(hits==0&&!armed)misses=tag.getLong("seq");
        if(p.isBlocking()){
            if(held<0)held=now;
            check(p.getUseItem().is(Items.SHIELD)&&held==now&&now<20,"regenerated while guarding");
            blocked++;
        }
        low=min(low,now);
        if(hits==1&&now>energy){
            if(firstHeal==0)firstHeal=ticks;
            check(now==min(100,energy+2),"wrong recovery rate "+energy+" -> "+now);
            healing++;
        }
        energy=now;
        if(finish){
            check(misses>=5&&hits==2&&blocked>=20&&firstHeal>0&&healing>=40&&weak<strong&&
                    target.getHealth()>0&&sword.getDamageValue()==2&&shield.getDamageValue()==0,"wind trial incomplete");
            dispose();cleared=true;
        }
    }
    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e){
        var a=active;
        if(a!=null&&a.player.serverLevel().getServer()==e.getServer())a.dispose();
    }
    void dispose(){
        if(active!=this)return;
        if(target!=null&&!target.isRemoved())target.discard();
        var b=VoyageBook.get(player.serverLevel());
        if(b.escorts.people.remove(player.getUUID(),fixture))b.march.retire(player.getUUID());
        if(player.getMainHandItem()==sword)player.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        if(player.getOffhandItem()==shield)player.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
        player.getInventory().setChanged();player.inventoryMenu.broadcastChanges();
        active=null;
    }
    private void next(){step++;age=0;}
    private boolean aim(Minecraft mc,AtlasSmokeTrailWalk walk){
        var f=mc.level.getEntity(body);
        if(f==null)return false;
        if(mc.player.distanceToSqr(f)>2.55*2.55){walk.go(mc,f.getX(),f.getZ(),1.8);return false;}
        return walk.face(mc,f.getX(),f.getEyeY()-.33,f.getZ())&&mc.hitResult instanceof EntityHitResult hit&&
                hit.getEntity()==f&&mc.player.getAttackStrengthScale(.5f)>=.999f;
    }
    boolean drive(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        check(++age<145,"wind timeout step="+step+" points="+energy+" shield="+blocked+" hits="+hits+" taps="+taps);
        switch(step){
            case 0->{if(walk.go(mc,23.5,.5,.25))next();}
            case 1->{
                if(age>12&&walk.face(mc,p.getX()+4,p.getEyeY()+3,p.getZ())&&mc.hitResult.getType()==HitResult.Type.MISS){
                    start=true;next();
                }
            }
            case 2->{
                if(energy==100&&RoadPulse.meter()==100&&p.getMainHandItem().is(Items.IRON_SWORD)&&
                        p.getOffhandItem().is(Items.SHIELD)&&mc.level.getEntity(body)!=null)next();
            }
            case 3->{
                if(energy<20){mc.options.keyUse.setDown(true);next();break;}
                if(age-lastTap>=7){
                    check(mc.hitResult.getType()==HitResult.Type.MISS&&++taps<=8,"not a real sword miss");
                    KeyMapping.click(mc.options.keyAttack.getKey());lastTap=age;
                }
            }
            case 4->{
                mc.options.keyUse.setDown(true);
                if(aim(mc,walk)&&blocked>=7&&p.isBlocking()&&RoadPulse.meter()<20&&RoadPulse.meter()>=0&&
                        photo.test(mc,"rye_wind_guard"))next();
            }
            case 5->{
                if(blocked>=22&&aim(mc,walk)){mc.options.keyUse.setDown(false);next();}
            }
            case 6->{
                if(!p.isUsingItem()&&aim(mc,walk)){
                    KeyMapping.click(mc.options.keyAttack.getKey());next();
                }
            }
            case 7->{
                if(hits==1&&photo.test(mc,"rye_wind_weak"))next();
            }
            case 8->{
                if(aim(mc,walk)&&energy==100&&RoadPulse.meter()==100&&photo.test(mc,"rye_wind_full"))next();
            }
            case 9->{if(aim(mc,walk)){KeyMapping.click(mc.options.keyAttack.getKey());next();}}
            case 10->{if(hits==2&&age>5){finish=true;next();}}
            case 11->{return cleared&&age>=8&&mc.level.getEntity(body)==null&&p.getInventory().isEmpty()&&RoadPulse.meter()<0;}
        }
        return false;
    }
    void verify(ServerPlayer p){
        check(cleared&&player==p&&target.isRemoved()&&p.getInventory().isEmpty()&&RoadVigor.rank(p)==0&&
                hits==2&&taps>=5&&low<20&&blocked>=20,"uncleared exhaustion trial");
        log("WIND_OK misses="+misses+" taps="+taps+" low="+low+" shield="+blocked+
                " recovery="+healing+" damage="+weak+"/"+strong+" restored=true rank=0 silver=6");
    }
}
