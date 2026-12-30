package cn.crownatlas;

import cn.crownatlas.combat.Duelist.*;
import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** A roster slot, not a hostile world spawn. No target goals, tickets or
 * persistent body. Only the server-side escort controller supplies orders. */
public final class RoadFighter extends PathfinderMob {
    static final float HEALTH=20;
    private static final EntityDataAccessor<Integer> SLOT=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STANCE=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.INT);
    private static final Pose[] POSES=Pose.values();
    private static final int WITHDRAW=4;
    private UUID run,owner;
    private final RoadFooting feet;
    private RoadMelee melee;
    private int started;
    private long last=-1;

    RoadFighter(EntityType<? extends RoadFighter> type,Level level){
        super(type,level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        for(var slot:EquipmentSlot.values())setDropChance(slot,0);
        xpReward=0;
        moveControl=feet=new RoadFooting(this,false);
    }
    static AttributeSupplier stats(){
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,HEALTH).add(Attributes.ATTACK_DAMAGE,1)
                .add(Attributes.FOLLOW_RANGE,11).add(Attributes.MOVEMENT_SPEED,.275).build();
    }
    @Override protected void registerGoals(){goalSelector.addGoal(0,new FloatGoal(this));}
    @Override protected void defineSynchedData(){
        super.defineSynchedData();
        entityData.define(SLOT,0);
        entityData.define(STANCE,0);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> field){
        super.onSyncedDataUpdated(field);
        if(field.equals(STANCE))started=tickCount;
    }
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean removeWhenFarAway(double d){return false;}
    @Override public boolean canBeLeashed(Player p){return false;}
    @Override public boolean shouldDropExperience(){return false;}
    @Override protected boolean shouldDropLoot(){return false;}
    @Override protected void dropEquipment(){}
    @Override public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect){return false;}

    static UUID id(ServerLevel level,UUID run,int slot){
        if(slot<0||slot>=6)throw new IllegalArgumentException("road slot");
        return RoadCompany.id(level,run,slot);
    }
    static RoadFighter spawn(ServerLevel level,UUID run,UUID owner,int slot,boolean raider,Vec3 feet,float yaw,float hp){
        if(run==null||slot<0||slot>=6||raider!=(slot>=3))return null;
        var body=new RoadFighter(RoadCompany.FIGHTER.get(),level);
        body.run=run;body.owner=owner;
        body.entityData.set(SLOT,slot);
        body.melee=new RoadMelee(slot);
        body.gear(0);
        return RoadCompany.add(level,body,id(level,run,slot),owner,feet,yaw,hp);
    }
    UUID run(){return run;}
    UUID owner(){return owner;}
    int slot(){return entityData.get(SLOT);}
    boolean raider(){return slot()>=3;}
    boolean retreating(){return entityData.get(STANCE)==WITHDRAW;}
    Pose pose(){return retreating()?Pose.OPEN:POSES[entityData.get(STANCE)];}
    int gear(){return getMainHandItem().is(Items.IRON_SWORD)?1:0;}
    float ageInPose(float age){return Math.max(0,age-started);}
    void gear(int grade){
        if(grade<0||grade>1)throw new IllegalArgumentException("road equipment");
        if(level().isClientSide||!isAlive()||!getMainHandItem().isEmpty()&&gear()==grade)return;
        if(isUsingItem())stopUsingItem();
        boolean mail=grade==1;
        setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(mail?Items.IRON_SWORD:Items.STONE_SWORD));
        setItemSlot(EquipmentSlot.OFFHAND,mail?new ItemStack(Items.SHIELD):ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.HEAD,mail?new ItemStack(Items.IRON_HELMET):ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.CHEST,mail?new ItemStack(Items.IRON_CHESTPLATE):ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.LEGS,mail?new ItemStack(Items.IRON_LEGGINGS):ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.FEET,mail?new ItemStack(Items.IRON_BOOTS):ItemStack.EMPTY);
    }
    @Override public boolean hurt(DamageSource source,float amount){
        Entity attacker=source.getEntity();
        if(level().isClientSide||!(attacker instanceof RoadFighter||attacker instanceof ServerPlayer)||
                !RoadCompany.hostile(this,attacker))return false;
        return super.hurt(source,amount);
    }
    @Override public boolean canAttack(LivingEntity enemy){
        return RoadCompany.hostile(this,enemy)&&super.canAttack(enemy);
    }
    private boolean facing(LivingEntity target,double cosine){
        return RoadMelee.inArc(target.getX()-getX(),target.getZ()-getZ(),getYRot(),cosine);
    }
    private Cue cue(LivingEntity enemy){
        boolean toward=RoadMelee.inArc(getX()-enemy.getX(),getZ()-enemy.getZ(),enemy.getYHeadRot(),.4);
        if(enemy instanceof RoadFighter other){
            Pose p=toward?other.pose():Pose.OPEN;
            return new Cue(other.getUUID(),p,other.melee.motion());
        }
        Pose p=Pose.OPEN;
        if(enemy instanceof Player player&&toward){
            // Players hit immediately. A raised weapon is a reason to cover
            // briefly, not a way to anticipate an input or parry retroactively.
            if(player.isBlocking())p=Pose.GUARD;
            else if(player.swinging||player.getAttackStrengthScale(0)<.65)p=Pose.RECOVERY;
            else if(gear()!=0&&!player.getMainHandItem().isEmpty()&&player.getAttackStrengthScale(0)>.94)p=Pose.WINDUP;
        }
        return new Cue(enemy.getUUID(),p,0);
    }
    @Override public boolean doHurtTarget(Entity target){
        return !retreating()&&RoadCompany.hostile(this,target)&&super.doHurtTarget(target);
    }
    private void stance(Pose pose,boolean retreat){
        entityData.set(STANCE,retreat?WITHDRAW:pose.ordinal());
        if(!retreat&&pose==Pose.GUARD&&gear()==1){
            if(!isUsingItem())startUsingItem(InteractionHand.OFF_HAND);
        }else if(isUsingItem())stopUsingItem();
    }
    private void face(LivingEntity target,float yaw){
        setYRot(Mth.approachDegrees(getYRot(),yaw,32));
        getLookControl().setLookAt(target,32,22);
    }
    private boolean clear(LivingEntity enemy){
        var a=getEyePosition();
        var b=enemy.position().add(0,enemy.getBbHeight()*.63,0);
        var area=new net.minecraft.world.phys.AABB(a,b).inflate(.05);
        for(var actor:level().getEntitiesOfClass(LivingEntity.class,area,
                e->e!=this&&e!=enemy&&e.isAlive()&&!e.isSpectator()))
            if(actor.getBoundingBox().clip(a,b).isPresent())return false;
        return true;
    }
    private void cut(LivingEntity target){
        swing(InteractionHand.MAIN_HAND,true);
        double reach=RoadMelee.REACH+.22;
        if(distanceToSqr(target)<=reach*reach&&facing(target,.64)&&abs(target.getY()-getY())<=1.25&&
                canAttack(target)&&hasLineOfSight(target)&&clear(target)){
            if(doHurtTarget(target))playSound(SoundEvents.PLAYER_ATTACK_STRONG,.65f,.96f);
        }else playSound(SoundEvents.PLAYER_ATTACK_WEAK,.53f,1.08f);
    }
    void order(ServerPlayer player,Vec3 waypoint,LivingEntity enemy,boolean retreat){
        if(!(level() instanceof ServerLevel level)||melee==null)return;
        long now=level.getGameTime();
        if(now<=last)return;
        last=now;
        if(!RoadCompany.present(this,owner,player)){
            melee.disengage();stance(Pose.OPEN,false);feet.halt();return;
        }
        if(retreat||enemy==null||!canAttack(enemy)||distanceToSqr(enemy)>RoadMelee.PURSUIT*RoadMelee.PURSUIT||
                !RoadFooting.loaded(level,position(),enemy.position(),1)||!hasLineOfSight(enemy)){
            melee.tick(now,null,false);
            stance(Pose.OPEN,retreat);
            feet.walk(waypoint,retreat?1.19:1,Float.NaN);
            return;
        }
        double dx=enemy.getX()-getX(),dz=enemy.getZ()-getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        var signal=cue(enemy);
        double distance=distanceTo(enemy);
        var ways=feet.ways(enemy.position(),distance>RoadMelee.REACH,signal.pose()==Pose.GUARD,melee.tired());
        var act=melee.tick(now,new Sight(signal,distance,facing(enemy,.63),ways),gear()==1);
        stance(act.pose(),false);
        if(!act.locked())face(enemy,yaw);
        if(act.swing())cut(enemy);
        feet.act(act.intent(),yaw);
    }
    @Override public void aiStep(){
        if(!level().isClientSide&&melee!=null&&level().getGameTime()>last+1){
            melee.disengage();stance(Pose.OPEN,false);feet.halt();
        }
        super.aiStep();
    }
}
