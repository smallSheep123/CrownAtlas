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
import net.minecraft.util.Mth;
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
    public enum Role { NETTER, PORTER, TRAVELLER, PILOT, HAND, WATCH, RAIDER, MATE, FOREMAN, COURIER, HERB }
    public enum Activity { IDLE, WALK, WORK, SHELTER, TALK, GUARD, FIGHT, REST, HELM, WINDUP, OPENING }
    private static final EntityDataAccessor<Integer> ROLE=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HAULING=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> ACT=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> ID=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Long> FOOT=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Byte> BUNDLE=SynchedEntityData.defineId(Wayfarer.class,EntityDataSerializers.BYTE);
    private DeckFoot foot;
    private static final Role[] ROLES=Role.values();
    private static final Activity[] ACTS=Activity.values();
    private UUID speaker;
    private UUID customer;
    private VillageGlance glance;
    private int ledMule=-1;
    private int talkUntil,session;
    InnWire.View innOffer;
    GrainDesk.Pending grainOffer;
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
        if(!id.startsWith("deck/"))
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
        entityData.define(HAULING,false);
        entityData.define(ID,"");
        entityData.define(FOOT,0L);
        entityData.define(BUNDLE,(byte)0);
    }
    // Opt in only actors controlled entirely in one ship frame. Walking
    // passengers and street identities continue using their world position.
    void deckFoot(Windship ship,double u,double v){
        entityData.set(FOOT,ship==null?0L:DeckFoot.pack(ship.getId(),u,v));
    }
    // The signed signal is already tracked with the ladder. Raising an
    // arm never selects a target or changes the crew's interaction state.
    static boolean underHook(int alert){
        int phase=Math.abs(alert);
        return phase==RaidRun.CAST||phase==RaidRun.CLIMB||phase==RaidRun.FIGHT;
    }
    float brace(float age){
        return foot==null?0:foot.brace(age-tickCount);
    }
    void arrival(Windship ship){
        long sample=entityData.get(FOOT);
        if(level().isClientSide()&&sample!=0&&DeckFoot.vessel(sample)==ship.getId()&&
                identity().startsWith("deck/")&&!isRemoved()){
            foot=null;
            followDeck();
            setOldPosAndRot();
        }
    }
    private void followDeck(){
        long sample=entityData.get(FOOT);
        if(sample==0||!(level().getEntity(DeckFoot.vessel(sample)) instanceof Windship ship)||ship.isRemoved()){
            foot=null;
            return;
        }
        var f=ship.frame();
        if(foot==null){
            foot=new DeckFoot();
            // Blend a live ramp crossing from the last world-space step.
            // A new body or a mid-sea reload starts on the recorded mark.
            if(tickCount>1&&ShipGuest.is(identity())&&ship.mooring()&&f.covers(getX(),getZ(),0))
                foot.follow(DeckFoot.pack(ship.getId(),f.u(getX(),getZ()),f.v(getX(),getZ())));
        }
        foot.follow(sample);
        foot.guard(underHook(ship.alert()));
        if(WingBowman.is(identity())&&!ship.lakeUnderWay()&&activityStart<tickCount)activityStart++;
        setPos(f.wx(foot.u(),foot.v()),ship.getY(),f.wz(foot.u(),foot.v()));
    }
    @Override protected void registerGoals(){
        goalSelector.addGoal(0,new FloatGoal(this));
        goalSelector.addGoal(5,glance=new VillageGlance(this));
    }
    // Deck crew are controlled in hull space. A client-side push from an
    // interpolated crewmember would otherwise slide a stationary passenger.
    void chandler(String key){
        if(!ShipGuest.is(identity())||!GuestRoute.forActor(identity()).knows(key))throw new IllegalStateException("unknown chandler");
        deckFoot(null,0,0);
        boolean ashore=ShipGuest.street(key);
        if(ashore&&!ShipGuest.street(identity()))moveControl=StreetLifeGround.control(this);
        entityData.set(ID,key);
        setNoAi(!ashore);setNoGravity(!ashore);noPhysics=!ashore;setInvulnerable(true);
        setDeltaMovement(0,ashore?getDeltaMovement().y:0,0);
        setZza(0);setXxa(0);
    }
    private boolean keepsFooting(){
        String id=identity();
        return GreyHunter.ID.equals(id)||Waystation.is(id)||EscortMarch.named(id)||PackRoad.GUIDE.equals(id)||
                GreenReeve.ID.equals(id)||RugStall.ID.equals(id)||BridgeParty.is(id)||id.startsWith("deck/")||ShipGuest.street(id);
    }
    @Override public boolean isPushable(){return !keepsFooting()&&super.isPushable();}
    // Vanilla canBeHitByProjectile also consults isPickable. The training
    // flags must remain targetable even when a deck extra crosses the ray.
    @Override public boolean isPickable(){return (!WingBowman.is(identity())||RiverDuel.foe(identity()))&&super.isPickable();}
    @Override public void push(net.minecraft.world.entity.Entity other){
        if(!keepsFooting())super.push(other);
    }
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean canBeLeashed(Player player){return false;}
    @Override public boolean removeWhenFarAway(double distance){return false;}
    @Override protected boolean shouldDropLoot(){return false;}
    @Override public boolean shouldDropExperience(){return false;}
    public Role role(){return ROLES[entityData.get(ROLE)];}
    boolean onWindship(){return entityData.get(FOOT)!=0;}
    public String identity(){return entityData.get(ID);}
    public Activity activity(){return ACTS[entityData.get(ACT)];}
    private int activityStart;
    private int greetingStart;
    private byte greeting;
    byte greeting(){return greeting;}
    float greetedFor(float age){return age-greetingStart;}
    @Override public void handleEntityEvent(byte event){
        if(!RoadSalute.event(event)){super.handleEntityEvent(event);return;}
        if(level().isClientSide&&greeting==0){
            greeting=event;
            greetingStart=tickCount;
        }
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> data){
        super.onSyncedDataUpdated(data);
        if(ACT.equals(data)){activityStart=tickCount;greeting=0;}
    }
    float actingFor(float age){return Math.max(0,age-activityStart);}
    public boolean hauling(){return entityData.get(HAULING);}
    int shoreBundle(){return entityData.get(BUNDLE)&255;}
    void shoreBundle(int code){
        if(level().isClientSide||role()!=Role.FOREMAN||shoreBundle()==code)return;
        entityData.set(BUNDLE,(byte)code);
        setHauling(code!=0);
    }
    void setHauling(boolean loaded){
        if(level().isClientSide||loaded==hauling())return;
        entityData.set(HAULING,loaded);
        if(role()==Role.FOREMAN&&(activity()==Activity.WORK||activity()==Activity.WALK))
            setItemSlot(EquipmentSlot.MAINHAND,loaded?ItemStack.EMPTY:new ItemStack(Items.WRITABLE_BOOK));
    }
    public void setActivity(Activity value){
        if(value==activity()||speaker!=null&&value!=Activity.TALK)return;
        entityData.set(ACT,value.ordinal());
        if(level().isClientSide||WingBowman.is(identity()))return;
        var city=MarketLife.job(identity());
        var errand=FootTraffic.job(identity());
        var coast=SaltStreet.job(identity());
        var keeper=CounterFolk.member(identity());
        var item=GreyHunter.ID.equals(identity())?(value==Activity.WORK?Items.BOW:Items.AIR):
                EscortMarch.named(identity())?(value==Activity.WORK?
                (EscortMarch.FARM.equals(identity())?Items.WHEAT:Items.WRITABLE_BOOK):Items.AIR):keeper!=null?keeper.hand(value):coast!=null?(coast==SaltStreet.CRANE&&(value==Activity.WALK||value==Activity.WORK)?Items.PAPER:Items.AIR):
                ShipGuest.is(identity())?Items.AIR:errand!=null?errand.prop(value):city!=null?city.prop(value):switch(role()){
            case NETTER -> value==Activity.WORK?Items.SHEARS:value==Activity.WALK?Items.STRING:Items.AIR;
            case PORTER -> harbour()==0&&!identity().equals(GreenWay.GREEN)&&!identity().equals(PackRoad.GUIDE)
                    &&(value==Activity.WORK||value==Activity.WALK)?Items.CHEST:Items.AIR;
            case TRAVELLER -> value==Activity.WALK&&PierWatch.port(identity())==0?Items.STICK:Items.AIR;
            case FOREMAN -> !hauling()&&(value==Activity.WORK||value==Activity.WALK)?Items.WRITABLE_BOOK:Items.AIR;
            case COURIER -> value==Activity.WORK?(identity().startsWith("coach/")?Items.LEAD:
                    identity().startsWith("roads/")?Items.MAP:Items.PAPER):value==Activity.WALK?Items.LEATHER:Items.AIR;
            case HERB -> value==Activity.WORK?Items.CORNFLOWER:value==Activity.WALK?Items.STICK:Items.AIR;
            case HAND -> value==Activity.WORK&&(!BridgeParty.is(identity())||hauling())?Items.LEAD:Items.AIR;
            case WATCH,RAIDER -> {
                if(role()==Role.RAIDER&&identity().startsWith("deck/raid/"))
                    yield onWindship()&&value!=Activity.REST&&value!=Activity.IDLE?Items.IRON_SWORD:Items.AIR;
                if(role()==Role.RAIDER&&identity().startsWith("deck/escort/"))
                    yield value==Activity.WINDUP||value==Activity.FIGHT?Items.LEAD:Items.AIR;
                yield value==Activity.GUARD||value==Activity.FIGHT||
                        value==Activity.WINDUP||value==Activity.OPENING?Items.WOODEN_SWORD:Items.AIR;
            }
            case PILOT,MATE -> value==Activity.WORK?Items.COMPASS:Items.AIR;
        };
        if(!getMainHandItem().is(item))setItemSlot(EquipmentSlot.MAINHAND,item==Items.AIR?ItemStack.EMPTY:new ItemStack(item));
    }
    int harbour(){
        String id=identity();
        if(role()!=Role.NETTER&&role()!=Role.PORTER)return 0;
        String prefix=role()==Role.NETTER?"netshop/":"quayload/";
        if(id.length()!=prefix.length()+1||!id.startsWith(prefix))return 0;
        int port=id.charAt(id.length()-1)-'0';
        return port<4||port>8?0:port;
    }
    String portJob(){return role()==Role.NETTER?"netshop":"quayload";}
    static String resident(String id){
        return switch(id){
            case InnLocker.ACTOR->"household.green";
            case InnLocker.REED_ACTOR->"household.reed";
            case GreenReeve.ID->"reeve";
            case "household/birch/3"->"household.birch";
            case "household/green/bake"->"household.baker";
            case "household/birch/forge"->"household.smith";
            default->null;
        };
    }
    Component line(String field){
        String local=identity();
        if(CapeRaid.foe(local))return CapeRaid.msg("foe");
        if(RiverDuel.foe(local))return RiverDuel.msg("foe");
        if(WingBowman.is(local))return Component.translatable("journey.crownatlas.cape_guard.archer");
        if(RugStall.ID.equals(local))return RugStall.text("weaver");
        if(BridgeParty.is(local))return Waystation.msg("bridge.trader."+field);
        if(GreyHunter.ID.equals(local))return Waystation.msg("hunt."+(switch(field){
            case "title"->"job";case "greet"->"scout";default->field;
        }));
        if(Waystation.is(local))return Waystation.label(local);
        String resident=resident(local);
        if(resident!=null){
            if(field.equals("title")&&role()==Role.COURIER&&!InnLocker.REED_ACTOR.equals(local))
                return Component.translatable("journey.crownatlas.household.messenger.title");
            return Component.translatable("journey.crownatlas."+resident+"."+field);
        }
        if(EscortMarch.named(local)){
            String person=EscortMarch.FARM.equals(local)?"hirer":"receiver";
            return EscortWire.msg(field.equals("name")?person:person+"Role");
        }
        var keeper=CounterFolk.member(local);
        if(keeper!=null)return Component.translatable("journey.crownatlas."+keeper.stem()+"."+field);
        int lamp=PierWatch.port(local);
        if(lamp!=0)return Component.translatable("journey.crownatlas.pierlamp."+lamp+"."+field);
        if(local.startsWith("deck/raid/"))return Component.translatable("journey.crownatlas.pursuit.pirate");
        if(local.startsWith("deck/adrift/"))return Component.translatable("journey.crownatlas.rope.sailor");
        var coast=SaltStreet.job(local);
        if(coast!=null)return Component.translatable("journey.crownatlas."+coast.stem()+"."+field);
        if(ShipGuest.is(local)){
            String variant=field.equals("name")||field.equals("title")?"":ShipGuest.voice(local);
            return Component.translatable("journey.crownatlas."+GuestRoute.forActor(local).stem+"."+variant+field);
        }
        if(local.startsWith("deck/escort/")&&(field.equals("name")||field.equals("title")))
            return Component.translatable("journey.crownatlas.escort."+(field.equals("name")?"relief":"rank"));
        var errand=FootTraffic.job(local);
        if(errand!=null)return Component.translatable("journey.crownatlas."+errand.stem+"."+field);
        var city=MarketLife.job(local);
        if(city!=null)return Component.translatable("journey.crownatlas."+city.stem+"."+field);
        if(GreenWay.ask(local)!=null&&(!field.equals("title")||!local.startsWith("greenroad/")))
            return Component.translatable("journey.crownatlas."+local.replace('/','.')+"."+field);
        int port=harbour();
        if(port!=0&&!field.equals("title"))
            return Component.translatable("journey.crownatlas."+portJob()+"."+port+"."+field);
        if(field.equals("greet")&&role()==Role.FOREMAN)field+=variant();
        if(field.equals("name")&&(role()==Role.COURIER||role()==Role.HERB||role()==Role.FOREMAN)){
            int variant=variant();
            if(variant!=0)field+=variant;
        }
        return Component.translatable("journey.crownatlas."+role().name().toLowerCase(Locale.ROOT)+"."+field);
    }
    int variant(){
        String id=identity();
        if(id.startsWith("coach/"))return (id.hashCode()&1)==0?0:2;
        if(id.startsWith("roads/"))return 4;
        switch(id){
            case PackRoad.GUIDE -> {return 6;}
            case "greenroad/0","greenroad/2" -> {return 4;}
            case "greenroad/1" -> {return 2;}
            case GreenWay.GREEN -> {return 7;}
            case GreenWay.REED -> {return 5;}
        }
        // The old two traveller skins were selected directly by hash parity.
        if(role()==Role.TRAVELLER)return id.hashCode()&1;
        if(role()==Role.NETTER||role()==Role.PORTER){
            int port=harbour();
            return port==0?id.hashCode()&1:port-2;
        }
        int end=id.length()-1;
        if(role()==Role.FOREMAN&&end>=1&&id.charAt(end)>='4'&&id.charAt(end)<='8')return id.charAt(end)-'4';
        if(end>=1&&id.charAt(end-1)=='/'&&id.charAt(end)>='0'&&id.charAt(end)<='9')return (id.charAt(end)-'0')&3;
        return Math.floorMod(id.hashCode(),4);
    }
    boolean busy(){return speaker!=null;}
    boolean speakingTo(Player player){return player.getUUID().equals(speaker);}
    boolean isNoticing(Player p){return !busy()&&!isSleeping()&&glance!=null&&glance.watching(p);}
    boolean watchingStreet(){return glance!=null&&glance.active();}
    // One short-lived pair. The mule already sends its handler id and the
    // trader's ordinary hauling flag describes whether his hand holds a line.
    void bridgeLead(PackMule mule){
        if(!BridgeParty.is(identity())||mule.handler()!=getId()||level()!=mule.level())return;
        ledMule=mule.getId();
        setHauling(true);
    }
    private void tendMule(){
        if(ledMule!=-1&&(!(level().getEntity(ledMule) instanceof PackMule mule)||
                !mule.isAlive()||mule.handler()!=getId())){
            ledMule=-1;
            setHauling(false);
            if(getMainHandItem().is(Items.LEAD))setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        }
        // This walk is driven by BridgeParty. Vanilla NoAI skips both the
        // sensing cache reset and LOOK goals. Never run MOVE or navigation.
        if(!isNoAi()||glance==null)return;
        getSensing().tick();
        if(glance.active()&&!glance.canContinueToUse())glance.stop();
        if(busy())return;
        if(!glance.active()&&glance.canUse())glance.start();
        if(glance.active()){
            glance.tick();
            getLookControl().tick();
            return;
        }
        boolean checking=hauling()&&activity()==Activity.WORK;
        setYHeadRot(Mth.approachDegrees(getYHeadRot(),getYRot()+(checking?19:0),12));
        setXRot(Mth.approachDegrees(getXRot(),checking?26:0,6));
    }
    void releaseCustomer(){customer=null;}
    private ServerPlayer nearbyCustomer(){
        if(customer!=null&&level() instanceof ServerLevel world&&world.getEntity(customer) instanceof ServerPlayer p
                &&p.isAlive()&&!p.isSpectator()&&distanceToSqr(p)<=7*7)return p;
        return null;
    }
    // The grain and travel counters keep one visitor while nearby.
    // This ensures two passers-by cannot trade
    // the clerk's attention with every small change in distance.
    void noticeCustomer(ServerPlayer nearest){
        var current=nearbyCustomer();
        if(current==null||!getSensing().hasLineOfSight(current))
            customer=distanceToSqr(nearest)<5.5*5.5&&getSensing().hasLineOfSight(nearest)?nearest.getUUID():null;
        if(EscortMarch.named(identity())||Waystation.is(identity()))return;
        // A customer has the clerk's attention, not the workbench.
        setActivity(customer!=null||(level().getGameTime()/55)%4==0?Activity.IDLE:Activity.WORK);
    }
    @Override protected void customServerAiStep(){
        super.customServerAiStep();
        if(isSleeping()||speaker!=null)return;
        if(EscortMarch.named(identity())||Waystation.is(identity()))CounterShift.step(this);
        if(customer!=null&&nearbyCustomer()==null)releaseCustomer();
    }
    void endConversation(){
        innOffer=null;
        grainOffer=null;
        if(speaker==null)return;
        speaker=null;
        setActivity(before);
    }
    @Override public boolean hurt(DamageSource damage,float amount){
        if(CapeRaid.foe(identity()))return CapeRaid.hit(this,damage,amount);
        if(RiverDuel.foe(identity()))return RiverDuel.hit(this,damage,amount);
        if(WingBowman.is(identity()))return false;
        boolean hurt=super.hurt(damage,amount);
        if(hurt&&!level().isClientSide)endConversation();
        return hurt;
    }
    @Override public void tick(){
        if(level().isClientSide){
            if(identity().startsWith("deck/"))noPhysics=true;
            else if(ShipGuest.street(identity())){noPhysics=false;foot=null;}
        }
        super.tick();
        if(level().isClientSide){
            if(identity().startsWith("deck/"))followDeck();
            if(greeting!=0&&(tickCount-greetingStart>=RoadSalute.duration(greeting)||
                    LanternRoad.dark(level().getDayTime())||!PassingThanks.eligible(this,RoadSalute.nod(greeting))))
                greeting=0;
            // Interpolate the server's facing. Vanilla infers travel direction
            // from world motion, even for people standing still on a turning ship.
            if(foot!=null&&role()!=Role.RAIDER||activity()==Activity.TALK&&identity().startsWith("deck/")||
                    PackRoad.GUIDE.equals(identity())){
                yBodyRot=getYRot();
                setYHeadRot(getYRot());
            }
            // The server sends independent head turns while the pair walks.
            if(BridgeParty.is(identity()))yBodyRot=getYRot();
            return;
        }
        // An unload can remove the wing before the controller's clear().
        // Never strand the extra at the last coordinates of a moving hull.
        if(WingBowman.is(identity())){
            if(!(level().getEntity(DeckFoot.vessel(entityData.get(FOOT))) instanceof Windship hull)||
                    hull.isRemoved()||!hull.wing())discard();
            return;
        }
        if(BridgeParty.is(identity()))tendMule();
        if(speaker==null)return;
        var other=level().getPlayerByUUID(speaker);
        if(other==null||!other.isAlive()||other.isSpectator()||!isAlive()||tickCount>=talkUntil||
                distanceToSqr(other)>36||!hasLineOfSight(other)){
            endConversation();
            return;
        }
        getNavigation().stop();
        // Scripted walkers use NoAI. The vanilla look controller will not
        // turn the torso while their next scheduled heading is suspended.
        boolean trader=BridgeParty.is(identity());
        boolean leading=PackRoad.GUIDE.equals(identity())||trader;
        if(leading||identity().startsWith("deck/")){
            float target=(float)Math.toDegrees(Math.atan2(getX()-other.getX(),other.getZ()-getZ()));
            float turn=Mth.approachDegrees(getYRot(),target,15);
            setYRot(turn);
            setYBodyRot(turn);
            setYHeadRot(trader?Mth.approachDegrees(getYHeadRot(),target,18):turn);
        }
        lookAt(other,leading?0:25,18);
        getLookControl().setLookAt(other,28,25);
    }
    @Override protected InteractionResult mobInteract(Player player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||player.isSpectator()||!isAlive()||isSleeping()||
                identity().startsWith("deck/adrift/")||identity().startsWith("deck/raid/")||
                identity().startsWith("deck/lighter/")||WingBowman.is(identity()))return InteractionResult.PASS;
        if(player instanceof ServerPlayer visitor){
            if(visitor.distanceToSqr(this)>25||!hasLineOfSight(visitor)||role()==Role.RAIDER||activity()==Activity.FIGHT)
                return InteractionResult.PASS;
            if(RugStall.ID.equals(identity())){
                visitor.displayClientMessage(RugStall.text(HouseholdPlan.daytime(level().getDayTime())?"hint":"closed"),true);
                return InteractionResult.CONSUME;
            }
            if(busy()&&!speakingTo(visitor)){
                visitor.displayClientMessage(Component.translatable("journey.crownatlas.inUse"),true);
                return InteractionResult.FAIL;
            }
            if(busy())return InteractionResult.CONSUME;
            int limit=20*45;
            if(PackRoad.GUIDE.equals(identity())){
                var work=VoyageBook.get(visitor.serverLevel()).packWork;
                if(!work.brief(visitor.getUUID(),level().getGameTime())){
                    visitor.displayClientMessage(Component.translatable("journey.crownatlas.inUse"),true);
                    return InteractionResult.FAIL;
                }
                if(work.busyFor(visitor.getUUID()))limit=20*12;
            }
            if(EscortMarch.named(identity())||Waystation.is(identity()))CounterShift.pause(this);
            before=activity();session++;
            speaker=visitor.getUUID();
            talkUntil=tickCount+limit;
            getNavigation().stop();
            setActivity(Activity.TALK);
            Travellers.open(visitor,this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
}
