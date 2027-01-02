package cn.crownatlas;

import cn.crownatlas.combat.Duelist.*;
import cn.crownatlas.combat.LastSight;
import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static java.lang.Math.*;

/** A roster slot, not a hostile world spawn. No target goals, tickets or
 * persistent body. Only the server-side escort controller supplies orders. */
@Mod.EventBusSubscriber(modid="crownatlas")
public final class RoadFighter extends PathfinderMob {
    static final float HEALTH=20;
    private static final EntityDataAccessor<Integer> SLOT=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STANCE=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FREELANCE=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> PATROL=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.BOOLEAN);
    // One change at wind-up, signed for a stepping cut. No per-tick packets.
    private static final EntityDataAccessor<Byte> PREP=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> BANNER=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DETAIL=SynchedEntityData.defineId(RoadFighter.class,EntityDataSerializers.BYTE);
    private static final Pose[] POSES=Pose.values();
    private static final int WITHDRAW=4;
    private static final UUID SERVICE_ID=UUID.fromString("12cdcb2e-4180-4b89-aa9a-bafe236e665a");
    private static final String SERVICE_NAME="crownatlas.guard_service";
    private UUID run,owner;
    private ReedGate gate;
    private LineCommand field;
    private int sandIndex=-1;
    int sandIndex(){return sandIndex;}
    private boolean formed(){return gate!=null||field!=null;}
    private final RoadFooting feet;
    private final GuardLane lane=new GuardLane();
    private final RoadRiposte riposte=new RoadRiposte();
    private RoadMelee.Plant plant;
    private long directAt=-1;
    private UUID directBy;
    private double leverage=1;
    private RoadMelee melee;
    private RoadArcher archer;
    private RoadWatch post;
    private WoodlandWatch woodland;
    private ReedWatch reed;
    private FreeMarch party;
    private BridgePatrol watchmen;
    private ReedPatrolMarch patrol;
    // Uniform only. A marching soldier has no slot in the gate battle.
    int detailSide(){return entityData.get(DETAIL);}
    void onReedPatrol(ReedPatrolMarch detail,int banner){
        patrol=detail;
        if(!raider())entityData.set(DETAIL,(byte)banner);
    }
    boolean courier(){return detailSide()!=0&&slot()==ReedPatrol.RUNNER;}
    @Override protected InteractionResult mobInteract(Player player,InteractionHand hand){
        if(detailSide()!=0&&slot()==ReedPatrol.REAR&&isAlive()&&hand==InteractionHand.MAIN_HAND&&
                player.getMainHandItem().getItem() instanceof net.minecraft.world.item.ArrowItem){
            if(patrol!=null&&archer!=null&&player instanceof ServerPlayer p)patrol.resupply(p,this,archer);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if(gateSide()>=3&&hand==InteractionHand.MAIN_HAND&&isAlive()&&
                (player.getMainHandItem().isEmpty()||SandArms.plain(player.getMainHandItem()))){
            if(field!=null&&player instanceof ServerPlayer p)field.inspect(p,this);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if(detailSide()==0||hand!=InteractionHand.MAIN_HAND||!isAlive()||!player.getMainHandItem().isEmpty())
            return super.mobInteract(player,hand);
        if(patrol!=null&&player instanceof ServerPlayer p){
            if(courier())patrol.rescue(p,this);
            else patrol.direct(p,this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    boolean patrolling(){return entityData.get(PATROL);}
    void commission(BridgePatrol force){
        if(raider()||party!=null||watchmen!=null)throw new IllegalStateException("invalid bridge guard");
        watchmen=force;
        entityData.set(PATROL,true);
    }
    void enlist(FreeMarch group){
        party=group;
        entityData.set(FREELANCE,group!=null);
    }
    boolean freelance(){return entityData.get(FREELANCE);}
    boolean protectsAgainst(RoadFighter other){
        return party!=null?party.opponents(this,other):watchmen!=null&&watchmen.opponents(this,other);
    }
    void atPost(RoadWatch watch){post=watch;}
    void atWoodland(WoodlandWatch watch){woodland=watch;}
    void atReed(ReedWatch watch){reed=watch;}
    boolean sentry(){
        return !formed()&&slot()==ReedPatrol.BANDIT&&raider()&&(woodland!=null||reed!=null||patrol!=null);
    }
    boolean onWatch(){return woodland!=null||post!=null&&post.posted(this);}
    void reportPost(){
        if(post!=null)post.report(this);
        if(woodland!=null)woodland.report(this);
        if(reed!=null)reed.report(this);
        if(gate!=null)gate.report(this);
        if(field!=null)field.report(this);
        if(patrol!=null)patrol.report(this);
    }
    private LastSight sight;
    RoadReserve effort(){return melee.effort;}
    int arrowsSpent(){return archer==null?0:archer.spent();}
    int arrowLimit(){return archer==null?0:archer.limit();}
    void resumeQuiver(int count){archer.resume(count);}
    void catchUpWest(WestColumn line,float health,int shots){
        if(field!=line||line==null||!isAlive())return;
        // Never heal or repay a swing, move the actor, or synthesize a
        // second damage event for a casualty already in the roster.
        if(health>0&&health<getHealth())setHealth(health);
        if(archer!=null)archer.accountRemote(shots);
    }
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
        entityData.define(FREELANCE,false);
        entityData.define(PATROL,false);
        entityData.define(PREP,(byte)13);
        entityData.define(BANNER,(byte)0);
        entityData.define(DETAIL,(byte)0);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> field){
        super.onSyncedDataUpdated(field);
        if(field.equals(STANCE))started=tickCount;
    }
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean removeWhenFarAway(double d){return false;}
    @Override public boolean canBeLeashed(Player p){return false;}
    private boolean posted(){return freelance()||courier()&&isShiftKeyDown()||field!=null&&field.marching();}
    @Override public boolean isPushable(){return !posted()&&super.isPushable();}
    @Override public void push(Entity other){if(!posted())super.push(other);}
    @Override public boolean shouldDropExperience(){return false;}
    @Override protected boolean shouldDropLoot(){return false;}
    @Override protected void dropEquipment(){}
    @Override public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect){return false;}

    static UUID id(ServerLevel level,UUID run,int slot){
        if(slot<0||slot>=ReedField.LIMIT)throw new IllegalArgumentException("road slot");
        return RoadCompany.id(level,run,slot);
    }
    static RoadFighter spawn(ServerLevel level,UUID run,UUID owner,int slot,boolean raider,Vec3 feet,float yaw,float hp){
        return spawn(level,run,owner,slot,raider,feet,yaw,hp,null);
    }
    static RoadFighter spawn(ServerLevel level,UUID run,UUID owner,int slot,boolean raider,Vec3 feet,float yaw,float hp,RoadReserve last){
        return spawn(level,run,owner,slot,raider,feet,yaw,hp,last,null,0);
    }
    static RoadFighter spawnGate(ServerLevel level,UUID run,UUID owner,int slot,Vec3 feet,float yaw,float hp,
                                 RoadReserve last,ReedGate scene,int spent){
        if(scene==null||ReedFront.formationSide(slot)==0)return null;
        return spawn(level,run,owner,slot,ReedFront.formationSide(slot)==2,feet,yaw,hp,last,scene,spent);
    }
    private static RoadFighter spawn(ServerLevel level,UUID run,UUID owner,int slot,boolean raider,Vec3 feet,float yaw,
                                     float hp,RoadReserve last,ReedGate scene,int spent){
        if(run==null||slot<0||slot>=(scene==null?EscortLedger.MULE:ReedField.LIMIT)||
                raider!=(scene==null?slot>=3:ReedFront.formationSide(slot)==2))return null;
        return stage(level,run,owner,slot,feet,yaw,hp,last,scene,null,-1,spent,-1);
    }
    static RoadFighter spawnPatrolBow(ServerLevel level,UUID run,UUID owner,Vec3 feet,float yaw,float hp,
                                      RoadReserve last,int spent){
        return spawnPatrolBow(level,run,owner,feet,yaw,hp,last,spent,0);
    }
    static RoadFighter spawnPatrolBow(ServerLevel level,UUID run,UUID owner,Vec3 feet,float yaw,float hp,
                                      RoadReserve last,int spent,int supplied){
        if(run==null||!ReedPatrol.validQuiver(spent,supplied))return null;
        return stage(level,run,owner,ReedPatrol.REAR,feet,yaw,hp,last,null,null,-1,spent,supplied);
    }
    static RoadFighter spawnSand(ServerLevel level,UUID batch,UUID owner,int index,Vec3 feet,float yaw,float hp,
                                 RoadReserve last,LineCommand scene,int spent){
        if(scene==null||batch==null||index<0||!scene.inCompany(index))return null;
        return stage(level,SandFront.group(batch,index),owner,index%6,feet,yaw,hp,last,null,scene,index,spent,-1);
    }
    static RoadFighter spawnBypass(ServerLevel level,UUID run,UUID owner,int i,Vec3 feet,WestBypass escort){
        if(escort==null||run==null||!escort.inCompany(i))return null;
        return stage(level,run,owner,i,feet,-90,20,null,null,escort,i,0,-1);
    }
    static RoadFighter spawnBend(ServerLevel level,BendJourney run,UUID witness,int i,Vec3 feet){
        if(!run.scene.inCompany(i))return null;
        return stage(level,run.batch(),witness,i,feet,i<BendJourney.PACK?-142:44,
                run.hp(i),run.energy(i),null,run.scene,i,0,-1);
    }
    private static RoadFighter stage(ServerLevel level,UUID run,UUID owner,int slot,Vec3 feet,float yaw,
                                     float hp,RoadReserve last,ReedGate scene,LineCommand field,int index,int spent,int patrolSupply){
        boolean patrolBow=patrolSupply>=0;
        var body=new RoadFighter(RoadCompany.FIGHTER.get(),level);
        body.run=run;body.owner=owner;
        body.entityData.set(SLOT,slot);
        if(scene!=null){
            body.gate=scene;
            body.entityData.set(BANNER,(byte)ReedFront.formationSide(slot));
        }else if(field!=null){
            body.field=field;body.sandIndex=index;
            body.entityData.set(BANNER,(byte)(field instanceof BendScene?BendScene.banner(index):
                    field instanceof WestBypass?WestBypass.BANNER:2+SandFront.side(index)));
        }
        var effort=patrolBow&&last!=null?RoadReserve.restorePatrolBow(run,last.save()):
                !body.formed()?(last==null?new RoadReserve(run,slot):RoadReserve.restore(run,slot,last.save())):
                (last==null?RoadReserve.gate(run,slot):RoadReserve.restoreGate(run,slot,last.save()));
        body.melee=new RoadMelee(slot,effort);
        body.gear(0);
        if(patrolBow){
            body.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));
            body.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.CHAINMAIL_CHESTPLATE));
            body.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Items.LEATHER_LEGGINGS));
            body.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.LEATHER_BOOTS));
        }
        if(patrolBow||(field!=null?!(field instanceof WestBypass||field instanceof BendScene)&&SandFront.bow(index):
                scene==null?slot==RoadArcher.SLOT:ReedFront.bowSlot(slot))){
            body.archer=new RoadArcher(body);
            if(patrolBow)body.archer.resume(spent,patrolSupply);
            else if(field instanceof WestColumn column&&column.quiver(index)>EscortLedger.QUIVER)
                body.archer.west(spent,column.quiver(index));
            else if(body.formed())body.resumeQuiver(spent);
        }
        return RoadCompany.add(level,body,id(level,run,slot),owner,feet,yaw,hp);
    }
    UUID run(){return run;}
    UUID owner(){return owner;}
    int slot(){return entityData.get(SLOT);}
    boolean raider(){return gateSide()!=0?gateSide()==2||gateSide()==BendScene.RAID:slot()>=3;}
    // Only private sessions stage this fight. A signed banner lets the
    // witness's existing map show foes without revealing unobserved units.
    int gateSide(){return abs(entityData.get(BANNER));}
    boolean visibleEnemy(){int side=entityData.get(BANNER);return side==0?raider():side<0;}
    void gateEnemy(boolean enemy){
        int side=gateSide();
        if(side!=0)entityData.set(BANNER,(byte)(enemy?-side:side));
    }
    void standDownBow(){if(formed()&&archer!=null)archer.detach();}
    // A retired file keeps the very same body but cannot answer,
    // report damage to or fight on behalf of the incoming command.
    void restAtCamp(WestColumn previous,WestCamp camp){
        if(field!=previous||camp==null||!previous.belongs(this))throw new IllegalStateException("wrong column");
        field=camp;
    }
    // A formed file waiting for the signal has no duel or arrow to update.
    void holdSand(float yaw){
        if(field==null)return;
        last=level().getGameTime();
        feet.halt();
        setYRot(Mth.approachDegrees(getYRot(),yaw,24));
        setYHeadRot(getYRot());
    }
    boolean gateHostile(Entity other){
        return field!=null?field.hostile(this,other):gate!=null&&gate.hostile(this,other);
    }
    boolean retreating(){return entityData.get(STANCE)==WITHDRAW;}
    Pose pose(){return retreating()?Pose.OPEN:POSES[entityData.get(STANCE)];}
    int gear(){return getMainHandItem().is(Items.IRON_SWORD)?1:0;}
    float ageInPose(float age){return Math.max(0,age-started);}
    int windupTicks(){return abs(entityData.get(PREP));}
    boolean pressing(){return pose()==Pose.WINDUP&&entityData.get(PREP)<0;}
    // Trips belong to the individual on the roster. This temporary body only
    // mirrors the additive attack modifier, separate from all equipment UUIDs.
    void equip(EscortLedger.Company company){
        if(level().isClientSide||formed()||raider()||!isAlive()||!company.owner.equals(owner))return;
        int i=slot();
        gear(company.kit(i)?1:0);
        applyService(company.serviceBonus(i));
    }
    private static boolean service(AttributeModifier m){
        return m!=null&&m.getOperation()==AttributeModifier.Operation.ADDITION&&SERVICE_NAME.equals(m.getName());
    }
    int serviceBonus(){
        var attack=getAttribute(Attributes.ATTACK_DAMAGE);
        var m=attack==null?null:attack.getModifier(SERVICE_ID);
        return service(m)?(int)m.getAmount():0;
    }
    private void applyService(int bonus){
        if(bonus<0||bonus>2)throw new IllegalArgumentException("guard service bonus");
        var attack=getAttribute(Attributes.ATTACK_DAMAGE);
        if(attack==null)return;
        var current=attack.getModifier(SERVICE_ID);
        if(current!=null){
            // Never remove another mod's modifier or dirty an unchanged tier.
            if(!service(current)||current.getAmount()==bonus)return;
            attack.removeModifier(current);
        }
        if(bonus>0)attack.addTransientModifier(new AttributeModifier(SERVICE_ID,SERVICE_NAME,
                bonus,AttributeModifier.Operation.ADDITION));
    }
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
    // Vanilla has already checked facing, warm-up and piercing. The defender
    // owns the cost. RoadVigor handles only shields held by players.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(ShieldBlockEvent event){
        if(event.isCanceled()||!(event.getEntity() instanceof RoadFighter f)||f.melee==null||
                !(event.getBlockedDamage()>0))return;
        var damage=event.getDamageSource();
        var source=damage.getDirectEntity();
        if(source==null)return;
        if(damage.getEntity() instanceof RoadFighter other){
            if(!RoadCompany.hostile(other,f))return;
        }else if(damage.getEntity() instanceof ServerPlayer p){
            boolean strike=source==p&&damage.is(DamageTypes.PLAYER_ATTACK);
            boolean shot=source instanceof AbstractArrow a&&a.getOwner()==p&&damage.is(DamageTypes.ARROW);
            if(!(strike||shot)||!RoadCompany.hostile(f,p))return;
        }else return;
        // Repeated callbacks share a contact, distinct arrows do not.
        long now=f.level().getGameTime();
        float incoming=event.getBlockedDamage();
        float paid=f.effort().shield(now,source.getUUID(),incoming);
        event.setBlockedDamage(paid);
        if(paid==incoming&&source instanceof ServerPlayer p&&p.getMainHandItem().getItem() instanceof SwordItem)
            f.melee.caught(now,p.getUUID());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sandShot(EntityJoinLevelEvent event){
        if(event.getEntity() instanceof AbstractArrow arrow&&!event.loadedFromDisk()&&
                !arrow.level().isClientSide&&arrow.getOwner() instanceof ServerPlayer p){
            if(SandField.inside(arrow.position()))SandWages.launch(p,arrow);
            else if(WestMelee.inside(arrow.position()))WestOnsite.launch(p,arrow);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void eastShot(EntityJoinLevelEvent event){
        if(event.getEntity() instanceof AbstractArrow arrow&&!event.loadedFromDisk()&&
                !arrow.level().isClientSide&&arrow.getOwner() instanceof ServerPlayer p)GreenBounty.launch(p,arrow);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void mainTarget(AttackEntityEvent event){
        if(event.getTarget() instanceof RoadFighter f&&event.getEntity() instanceof ServerPlayer p&&
                (f.raider()||f.formed())&&(f.field instanceof BendScene||RoadCompany.hostile(f,p))){
            f.directBy=p.getUUID();
            f.directAt=f.level().getGameTime();
        }
    }
    // This factor exists only inside the direct, accepted vanilla hurt call.
    // Enchantments, sprint follow-through and all unrelated pushes stay intact.
    @Override public void knockback(double power,double x,double z){
        super.knockback(power*leverage,x,z);
    }
    @Override public boolean hurt(DamageSource source,float amount){
        Entity attacker=source.getEntity();
        if(level().isClientSide||!(attacker instanceof RoadFighter||attacker instanceof ServerPlayer))return false;
        var bend=field instanceof BendScene b&&attacker instanceof ServerPlayer?b:null;
        if(bend==null&&!RoadCompany.hostile(this,attacker))return false;
        long now=level().getGameTime();
        var who=attacker.getUUID();
        boolean primary=melee!=null&&(raider()||formed())&&!retreating()&&attacker instanceof ServerPlayer&&
                directAt==now&&who.equals(directBy)&&source.getDirectEntity()==attacker&&
                source.is(DamageTypes.PLAYER_ATTACK);
        // Only an actual main target can be the first blow at the bend.
        // No sweeping from a neutral, arrow, pet, reflection or allied hit.
        if(bend!=null&&!primary)return false;
        boolean volley=field!=null&&attacker instanceof ServerPlayer&&source.is(DamageTypes.ARROW);
        if(volley&&field instanceof SandBattle&&!SandWages.inFlight((ServerPlayer)attacker,this,source))return false;
        if(volley&&field instanceof WestColumn west&&!west.battle.released((ServerPlayer)attacker,source))return false;
        boolean direct=primary&&distanceToSqr(attacker)<=3.65*3.65&&
                facing((LivingEntity)attacker,.64)&&hasLineOfSight(attacker);
        boolean balanced=direct&&!getMainHandItem().is(Items.BOW)&&onGround()&&!isInWaterOrBubble()&&!melee.tired();
        double factor=direct?riposte.leverage(now,who,pose(),melee.pressing(),balanced):1;
        boolean held=factor<1&&riposte.pressured(now,who);
        if(primary)directAt=-1;
        double previous=leverage;
        float before=getHealth();
        boolean hurt=false;
        if(bend!=null&&!bend.begin((ServerPlayer)attacker,this))return false;
        try{
            leverage=factor;
            hurt=super.hurt(source,gate==null?amount:gate.incoming(this,amount));
        }finally{
            leverage=previous;
            if(bend!=null)bend.finish((ServerPlayer)attacker,this,hurt,before);
        }
        boolean pressed=direct&&hurt&&isAlive()&&getHealth()<before;
        if(pressed)riposte.hit(now,who,held);
        if(hurt&&archer!=null)archer.struck(pressed||(formed()||patrol!=null)&&attacker instanceof RoadFighter&&
                source.getDirectEntity()==attacker&&isAlive()&&getHealth()<before);
        if(hurt||isDeadOrDying()){
            if(!raider()&&isDeadOrDying())applyService(0);
            if(watchmen!=null)watchmen.report(this);
            if(gate!=null&&hurt&&attacker instanceof ServerPlayer player)gate.hit(this,player,before);
            if(post!=null&&attacker instanceof RoadFighter guard&&(guard.patrolling()||guard.freelance()))
                post.reportBlow(this,guard.patrolling(),null,hurt?before:0);
            else if(post!=null&&hurt&&attacker instanceof ServerPlayer p&&getHealth()<before&&
                    (source.is(DamageTypes.PLAYER_ATTACK)&&source.getDirectEntity()==p||
                     source.is(DamageTypes.ARROW)&&source.getDirectEntity() instanceof AbstractArrow a&&GreenBounty.inFlight(p,a)))
                post.reportBlow(this,false,p,before);
            else reportPost();
            if(field instanceof SandBattle&&hurt&&(primary||volley)&&attacker instanceof ServerPlayer p&&getHealth()<before)
                SandWages.hit(p,this,before);
            if(field instanceof WestColumn&&hurt&&(primary||volley)&&attacker instanceof ServerPlayer p&&getHealth()<before)
                WestRelic.hit(p,this,before);
            if(party!=null)party.hurt(this);
        }
        return hurt;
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
        Pose p=enemy instanceof Player player&&toward?RoadTell.read(player,gear()!=0):Pose.OPEN;
        return new Cue(enemy.getUUID(),p,0);
    }
    @Override public boolean doHurtTarget(Entity target){
        return !retreating()&&RoadCompany.hostile(this,target)&&super.doHurtTarget(target);
    }
    private void stance(Pose pose,boolean retreat){
        if(pose==Pose.WINDUP&&!retreat&&melee!=null)
            entityData.set(PREP,(byte)(melee.pressing()?-melee.windupTicks():melee.windupTicks()));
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
                canAttack(target)&&hasLineOfSight(target)&&clear(target)&&unobstructed(target)){
            if(doHurtTarget(target))playSound(SoundEvents.PLAYER_ATTACK_STRONG,.65f,.96f);
        }else playSound(SoundEvents.PLAYER_ATTACK_WEAK,.53f,1.08f);
    }
    private boolean unobstructed(LivingEntity target){
        var origin=getEyePosition();
        var centre=target.position().add(0,target.getBbHeight()*.63,0);
        var ray=new net.minecraft.world.level.ClipContext(origin,centre,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,this);
        return level().clip(ray).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }
    private static LastSight.Life life(LivingEntity e){
        return new LastSight.Life(e.getUUID(),1+Integer.toUnsignedLong(e.getId()));
    }
    // Try a short, grounded shoulder step only after a normal combat order
    // against a mutually visible opponent. Never redirect an attack, cancel
    // a shield response, or clear a lane by walking through another body.
    private void makeRoom(ServerLevel level,ServerPlayer player,LivingEntity enemy,
                          long now,float yaw,RoadMelee.Act act){
        if(formed()||raider()||patrolling()||act.locked()||act.swing()||!onGround()||isInWaterOrBubble()||
                player.isBlocking()||!GuardLane.available(slot(),act.pose(),act.intent(),
                        melee.tired(),effort().recovering()))return;
        Vec3 look=player.getLookAngle();
        double offset=GuardLane.offset(look.x,look.y,look.z,getX()-player.getX(),getY()-player.getY(),
                getZ()-player.getZ(),enemy.getX()-player.getX(),enemy.getY()-player.getY(),
                enemy.getZ()-player.getZ());
        if(!lane.needed(now,offset)||!RoadFooting.loaded(level,player.position(),enemy.position(),1)||
                !RoadFooting.loaded(level,position(),position(),2)||!player.hasLineOfSight(enemy))return;
        // The original order has already been installed in MoveControl.
        // ways() only probes, so a narrow bridge keeps the original step.
        var safe=feet.ways(position().add(look.x,0,look.z),false,true,false);
        var move=lane.choose(now,slot(),offset,safe);
        if(move!=Intent.WAIT)feet.act(move,yaw);
    }
    // One local memory per ambusher. An old observation permits a walk to
    // that point only. Never sample the target's new feet through cover.
    private Vec3 lost(ServerLevel l,long now,Vec3 station){
        if(sight==null||sight.mark().isEmpty())return station;
        var seen=sight.mark().get().sighting();
        var at=seen.feet();
        var point=new Vec3(at.x(),at.y(),at.z());
        var past=l.getEntity(seen.target().id());
        LastSight.Input cue;
        if(!(past instanceof LivingEntity live)||!life(live).equals(seen.target())||!canAttack(live))
            cue=LastSight.Stop.INELIGIBLE;
        else if(position().distanceToSqr(point)<1.44)cue=LastSight.Stop.ARRIVED;
        else if(!RoadFooting.loaded(l,position(),point,1))cue=LastSight.Stop.NO_ROUTE;
        else cue=new LastSight.Obscured(seen.target());
        var choice=sight.sample(life(this),sight.sequence()+1,now,cue);
        sight=choice.after();
        return choice.intent()==LastSight.Intent.CHECK_POINT?point:station;
    }
    void order(ServerPlayer player,Vec3 waypoint,LivingEntity enemy,boolean retreat){
        if(!(level() instanceof ServerLevel level)||melee==null)return;
        long now=level.getGameTime();
        if(now<=last)return;
        var carried=last==now-1?plant:null;
        plant=null;
        if(last!=now-1||retreat||enemy==null||enemy!=player)riposte.clear();
        last=now;
        if(!RoadCompany.present(this,owner,player)){
            if(archer!=null)archer.detach();
            riposte.clear();sight=null;melee.disengage();stance(Pose.OPEN,false);feet.halt();return;
        }
        if(sentry())RoadSentry.order(player,this,now,enemy==player);
        melee.advance(now,isUsingItem()||swinging);
        if(retreat||enemy==null||!canAttack(enemy)||distanceToSqr(enemy)>RoadMelee.PURSUIT*RoadMelee.PURSUIT||
                !RoadFooting.loaded(level,position(),enemy.position(),1)||!hasLineOfSight(enemy)){
            if(archer!=null)archer.interrupt();
            riposte.clear();melee.tick(now,null,false);
            stance(Pose.OPEN,retreat);
            if(retreat)sight=null;
            double pace=retreat?1.19:party!=null&&enemy==null?party.stride(this):
                    detailSide()!=0&&enemy==null?FreeMarch.stride(slot(),distanceTo(player),false):1;
            // Field ranks regroup in their file when contact is lost. Do
            // not give each man an ambusher's private chase through cover.
            feet.walk((raider()||gate!=null)&&!retreat?lost(level,now,waypoint):waypoint,pace,Float.NaN);
            return;
        }
        if(raider()||gate!=null){
            if(sight==null)sight=LastSight.idle(life(this));
            var point=new LastSight.Feet(enemy.getX(),enemy.getY(),enemy.getZ());
            sight=sight.sample(life(this),sight.sequence()+1,now,new LastSight.Visible(life(enemy),point,60)).after();
        }
        double dx=enemy.getX()-getX(),dz=enemy.getZ()-getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        if(archer!=null&&archer.order(level,feet,enemy,now,yaw)){
            riposte.clear();melee.disengage();face(enemy,yaw);return;
        }
        var signal=cue(enemy);
        double distance=distanceTo(enemy);
        boolean solo=false;
        if(enemy==player&&raider()&&archer==null&&onWatch()){
            var book=VoyageBook.get(level);
            // An order to assemble cannot protect someone still travelling
            // alone. A live companion actually close enough to help can.
            solo=!book.escorts.active(owner)&&!book.march.free.accompanied(player);
        }
        var ways=feet.ways(enemy.position(),melee.needsForward(now,distance),signal.pose()==Pose.GUARD,melee.tired());
        boolean contact=enemy==player&&riposte.pressured(now,player.getUUID());
        boolean duel=enemy==player&&gear()==1&&getOffhandItem().is(Items.SHIELD)&&!isPassenger()&&
                RoadTell.melee(player.getMainHandItem());
        var act=melee.tick(now,new Sight(signal,distance,facing(enemy,.63),ways),gear()==1,solo,contact,duel);
        stance(act.pose(),false);
        if(enemy==player&&onWatch()&&CompanionWatch.starting(melee,now))
            CompanionWatch.warn(level,player,this);
        if(!act.locked())face(enemy,yaw);
        if(act.swing())cut(enemy);
        feet.act(act.intent(),yaw);
        if(act.locked()&&melee.pressing()){
            int left=melee.untilHit(now);
            if(left==RoadMelee.LOCK)carried=RoadMelee.Plant.plant(getX(),getZ(),getYRot(),dx,dz);
            if(feet.plant(level,carried,left))plant=carried;
        }
        makeRoom(level,player,enemy,now,yaw,act);
    }
    @Override public void onRemovedFromWorld(){
        if(archer!=null)archer.untrack();
        super.onRemovedFromWorld();
    }
    @Override public void aiStep(){
        // PathfinderMob leaves this to subclasses. If the first swing never
        // finishes, RoadReserve counts every later tick as busy, even at rest.
        updateSwingTime();
        if(!level().isClientSide&&melee!=null&&level().getGameTime()>last+1){
            if(archer!=null)archer.detach();
            melee.disengage();stance(Pose.OPEN,false);feet.halt();
        }
        super.aiStep();
    }
}
