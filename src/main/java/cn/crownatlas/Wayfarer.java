package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Short-lived body for a named resident or crew member. Street and voyage
 * records, rather than individual chunks, own people's durable identities. */
public final class Wayfarer extends PathfinderMob {
    public enum Role { NETTER, PORTER, TRAVELLER, PILOT, HAND, WATCH, RAIDER, MATE }
    public enum Activity { IDLE, WALK, WORK, SHELTER, TALK, GUARD, FIGHT, REST, HELM }
    private static final EntityDataAccessor<Integer> ROLE=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACT=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> ID=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.STRING);
    private static final Role[] ROLES=Role.values();
    private static final Activity[] ACTS=Activity.values();
    private UUID speaker;
    private int talkUntil,session;
    int conversation(){return session;}
    private Activity before=Activity.IDLE;

    Wayfarer(EntityType<? extends Wayfarer> type,Level level){
        super(type,level);
        setPersistenceRequired();
        if(getNavigation() instanceof GroundPathNavigation nav)nav.setCanOpenDoors(false);
        setCanPickUpLoot(false);
        setDropChance(EquipmentSlot.MAINHAND,0);
        setDropChance(EquipmentSlot.OFFHAND,0);
        xpReward=0;
    }
    static AttributeSupplier stats(){
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,22)
                .add(Attributes.MOVEMENT_SPEED,.26).add(Attributes.FOLLOW_RANGE,24)
                .add(Attributes.ATTACK_DAMAGE,3).build();
    }
    static UUID stableId(ServerLevel level,String id){
        return UUID.nameUUIDFromBytes(("crownatlas/resident/"+level.dimension().location()+"/"+id)
                .getBytes(StandardCharsets.UTF_8));
    }
    static Wayfarer create(ServerLevel level,Role role,String id){
        if(id.isBlank()||id.length()>96)throw new IllegalArgumentException("resident identity");
        var actor=new Wayfarer(Travellers.ACTOR.get(),level);
        if(role==Role.NETTER||role==Role.PORTER||role==Role.TRAVELLER)
            actor.moveControl=StreetLifeGround.control(actor);
        actor.setUUID(stableId(level,id));
        actor.entityData.set(ROLE,role.ordinal());
        actor.entityData.set(ID,id);
        actor.setCustomName(actor.line("name"));
        actor.setCustomNameVisible(false);
        return actor;
    }
    @Override protected void defineSynchedData(){
        super.defineSynchedData();
        entityData.define(ROLE,0);
        entityData.define(ACT,0);
        entityData.define(ID,"");
    }
    @Override protected void registerGoals(){goalSelector.addGoal(0,new FloatGoal(this));}
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean canBeLeashed(Player player){return false;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override protected boolean shouldDropLoot(){return false;}
    @Override public boolean shouldDropExperience(){return false;}
    public Role role(){return ROLES[entityData.get(ROLE)];}
    public String identity(){return entityData.get(ID);}
    public Activity activity(){return ACTS[entityData.get(ACT)];}
    public void setActivity(Activity value){
        if(value==activity()||speaker!=null&&value!=Activity.TALK)return;
        entityData.set(ACT,value.ordinal());
        if(level().isClientSide)return;
        var item=switch(role()){
            case NETTER -> value==Activity.WORK?Items.SHEARS:value==Activity.WALK?Items.STRING:Items.AIR;
            case PORTER -> value==Activity.WORK||value==Activity.WALK?Items.CHEST:Items.AIR;
            case TRAVELLER -> value==Activity.WALK?Items.STICK:Items.AIR;
            case HAND -> value==Activity.WORK?Items.LEAD:Items.AIR;
            case WATCH,RAIDER -> value==Activity.GUARD||value==Activity.FIGHT?Items.WOODEN_SWORD:Items.AIR;
            case PILOT,MATE -> value==Activity.WORK?Items.COMPASS:Items.AIR;
        };
        if(!getMainHandItem().is(item))setItemSlot(EquipmentSlot.MAINHAND,item==Items.AIR?ItemStack.EMPTY:new ItemStack(item));
    }
    Component line(String field){
        return Component.translatable("journey.crownatlas."+role().name().toLowerCase(Locale.ROOT)+"."+field);
    }
    boolean busy(){return speaker!=null;}
    boolean speakingTo(Player player){return player.getUUID().equals(speaker);}
    void endConversation(){
        if(speaker==null)return;
        speaker=null;
        setActivity(before);
    }
    @Override public boolean hurt(DamageSource damage,float amount){
        boolean hurt=super.hurt(damage,amount);
        if(hurt&&!level().isClientSide)endConversation();
        return hurt;
    }
    @Override public void tick(){
        super.tick();
        if(level().isClientSide||speaker==null)return;
        var other=level().getPlayerByUUID(speaker);
        if(other==null||!other.isAlive()||other.isSpectator()||!isAlive()||tickCount>=talkUntil||
                distanceToSqr(other)>36||!hasLineOfSight(other)){
            endConversation();
            return;
        }
        getNavigation().stop();
        lookAt(other,25,18);
        getLookControl().setLookAt(other,28,25);
    }
    @Override protected InteractionResult mobInteract(Player player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||player.isSpectator()||!isAlive())return InteractionResult.PASS;
        if(player instanceof ServerPlayer visitor){
            if(visitor.distanceToSqr(this)>25||!hasLineOfSight(visitor)||activity()==Activity.FIGHT)
                return InteractionResult.PASS;
            if(busy()&&!speakingTo(visitor)){
                visitor.displayClientMessage(Component.translatable("journey.crownatlas.inUse"),true);
                return InteractionResult.FAIL;
            }
            if(busy())return InteractionResult.CONSUME;
            before=activity();session++;
            speaker=visitor.getUUID();
            talkUntil=tickCount+20*45;
            getNavigation().stop();
            setActivity(Activity.TALK);
            Travellers.open(visitor,this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
}
