package cn.crownatlas;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Variant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.SaddleWire.msg;

/** One real, unsaddled horse on the verge opposite the local coachman.
 * Sale never moves a body. The same animal, once paid for, saves as a vanilla
 * horse; only an unsold display leaves when the private customer walks away. */
final class SaddleYard {
    private SaddleYard(){}
    private static final String OWNER="crownatlas:saddleOwner",HINT="crownatlas:saddleNotice";
    private static final Vec3 POST=new Vec3(3.5,79,-115.5);
    static final List<Vec3> PITCHES=List.of(POST,POST.add(0,0,-2),POST.add(0,0,2));
    // Goldvale's eastbound carriage runs along z=8926.5. Keep the stock on
    // the dry south verge, clear of both the wheels and the north coachman.
    private static final Vec3 GOLD=new Vec3(9540.5,83,8931);
    static final List<Vec3> GOLD_PITCHES=List.of(GOLD,GOLD.add(-2,0,0),GOLD.add(2,0,0));
    private record Market(Vec3 post,List<Vec3> pitches,String notice,String hint){}
    private static final Market GREENFIELD=new Market(POST,PITCHES,HINT,"hint");
    private static final Market GOLDVALE=new Market(GOLD,GOLD_PITCHES,"crownatlas:goldSaddleNotice","gold.hint");
    private static Market nearby(Vec3 feet){
        if(feet.distanceToSqr(POST)<=56*56)return GREENFIELD;
        if(feet.distanceToSqr(GOLD)<=56*56)return GOLDVALE;
        return null;
    }
    static boolean gold(Vec3 feet){return nearby(feet)==GOLDVALE;}
    static boolean atPitch(Vec3 customer,Vec3 horse){
        var market=nearby(customer);
        return market!=null&&horse.distanceToSqr(market.post)<=25&&customer.distanceToSqr(horse)<=20.25;
    }
    private static final Map<ServerLevel,UUID> stable=new WeakHashMap<>();
    private static final Map<ServerLevel,Sightings> seen=new WeakHashMap<>();

    // A sighting can suspend a sale but never grants rights, writes a
    // duplicate receipt or spawns a replacement. Keep it across unloads.
    static final class Sightings {
        private final Map<UUID,UUID> riders=new HashMap<>();
        private boolean warned;
        void saw(UUID horse,UUID rider){riders.put(horse,rider);}
        void killed(UUID horse,UUID rider){riders.remove(horse,rider);}
        boolean canSell(SaddleBook book,UUID rider){
            return book.owned(rider)==null&&!riders.containsValue(rider);
        }
    }
    private static Sightings seen(ServerLevel level){
        return seen.computeIfAbsent(level,k->new Sightings());
    }

    static void register(){
        SaddleWire.register();
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(SaddleYard::tick);
        bus.addListener(SaddleYard::interact);
        bus.addListener(SaddleYard::mount);
        bus.addListener(SaddleYard::arrive);
        bus.addListener(SaddleYard::leave);
        bus.addListener(SaddleYard::protect);
        bus.addListener(SaddleYard::inventory);
        bus.addListener(SaddleYard::checkRider);
    }

    /** No inventory, breeding, independent saving or passenger saving until
     * this particular horse has been bought. No second entity on handover. */
    private static final class Stock extends Horse {
        private boolean sold;
        Stock(ServerLevel level,Vec3 feet){
            super(EntityType.HORSE,level);
            setVariant(Variant.CHESTNUT);
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(24);
            getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.225);
            getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(.58);
            setHealth(getMaxHealth());
            moveTo(feet.x,feet.y,feet.z,110,0);
            setYBodyRot(110);setYHeadRot(110);
            setNoAi(true);setInvulnerable(true);
            setCustomName(msg("sale",SaddleBook.PRICE));setCustomNameVisible(true);
        }
        @Override public boolean shouldBeSaved(){return sold&&super.shouldBeSaved();}
        @Override public boolean saveAsPassenger(CompoundTag tag){return sold&&super.saveAsPassenger(tag);}
        @Override public boolean canBeLeashed(Player p){return sold&&super.canBeLeashed(p);}
        @Override public boolean isPushable(){return sold&&super.isPushable();}
        @Override public boolean hurt(DamageSource source,float amount){return sold&&super.hurt(source,amount);}
        @Override public void openCustomInventoryScreen(Player p){if(sold)super.openCustomInventoryScreen(p);}
        void deliver(UUID owner){
            setOwnerUUID(owner);setTamed(true);
            getPersistentData().putUUID(OWNER,owner);
            setPersistenceRequired();
            setCustomNameVisible(false);setCustomName(null);
            waitByRoad(this);
            setInvulnerable(false);setNoAi(false);
            sold=true;
        }
    }

    private static boolean displayed(Horse horse){return horse instanceof Stock animal&&!animal.sold;}
    static Horse stock(ServerLevel level){
        var id=stable.get(level);
        if(id!=null&&level.getEntity(id) instanceof Horse h&&displayed(h)&&h.isAlive()&&!h.isRemoved())return h;
        return null;
    }
    private static void close(ServerLevel level){
        var sale=stock(level);
        stable.remove(level);
        if(sale!=null)sale.discard();
    }

    private static boolean supported(ServerLevel level){
        return level!=null&&level.dimension()==Level.OVERWORLD&&level.getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private static boolean customer(ServerPlayer p){
        return p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.isCreative()&&!p.hasDisconnected();
    }

    private static boolean clear(ServerLevel level,Vec3 feet,Horse except){
        if(!level.isPositionEntityTicking(BlockPos.containing(feet)))return false;
        var ground=StreetLifeGround.laden(level,feet.x,feet.y,feet.z);
        if(ground==null||Math.abs(ground.y-feet.y)>.01)return false;
        // Include a seated rider. No sales through a low beam or into a crowd.
        var room=new AABB(feet.x-.72,feet.y+.001,feet.z-.72,feet.x+.72,feet.y+3.2,feet.z+.72);
        return level.getWorldBorder().isWithinBounds(room)&&level.noCollision(except,room)&&
                !level.containsAnyLiquid(room)&&level.getEntities(except,room,
                        e->e instanceof LivingEntity&&e.isAlive()&&!e.isSpectator()).isEmpty();
    }
    private static Vec3 spot(ServerLevel level,Market market){
        for(var site:market.pitches){
            if(!level.isPositionEntityTicking(BlockPos.containing(site)))continue;
            var foot=StreetLifeGround.laden(level,site.x,site.y,site.z);
            if(foot!=null&&Math.abs(foot.y-site.y)<=.65&&clear(level,foot,null))return foot;
        }
        return null;
    }
    private static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel level)||
                level.getGameTime()%10!=0||!supported(level))return;
        if(!RoadCamp.single(level)){close(level);return;}
        var p=level.players().get(0);
        var market=nearby(p.position());
        if(!customer(p)||market==null){close(level);return;}
        var book=VoyageBook.get(level);
        if(book.locked()||book.mounts.owned(p.getUUID())!=null){close(level);return;}
        var records=seen(level);
        if(!records.canSell(book.mounts,p.getUUID())){
            close(level);
            if(!records.warned){records.warned=true;p.displayClientMessage(msg("unverified"),false);}
            return;
        }
        records.warned=false;
        var sale=stock(level);
        if(sale!=null){
            if(sale.distanceToSqr(market.post)>25||sale.isInWall()||sale.isInWaterOrBubble())close(level);
            return;
        }
        var feet=spot(level,market);
        if(feet==null)return;
        var animal=new Stock(level,feet);
        if(!level.addFreshEntity(animal))return;
        stable.put(level,animal.getUUID());
        if(!p.getPersistentData().getBoolean(market.notice)){
            p.getPersistentData().putBoolean(market.notice,true);
            p.displayClientMessage(msg(market.hint,SaddleBook.PRICE),false);
        }
    }

    static boolean local(ServerPlayer p,Horse h){
        var level=p.serverLevel();
        return supported(level)&&RoadCamp.single(level)&&customer(p)&&h==stock(level)&&h!=null&&
                level.isPositionEntityTicking(h.blockPosition())&&atPitch(p.position(),h.position())&&
                !h.isPassenger()&&!h.isVehicle()&&!h.isLeashed()&&!h.isTamed()&&
                p.hasLineOfSight(h)&&h.hasLineOfSight(p);
    }
    static boolean canSuggest(ServerPlayer p,VoyageBook book){
        return !book.locked()&&seen(p.serverLevel()).canSell(book.mounts,p.getUUID());
    }
    static boolean available(ServerPlayer p,VoyageBook book){
        UUID who=p.getUUID();
        return canSuggest(p,book)&&!p.isPassenger()&&!p.isVehicle()&&
                p.onGround()&&!p.isSleeping()&&!book.escorts.active(who)&&!book.assigned(p)&&
                !book.march.free.fighting(p)&&!who.equals(book.packWork.helper());
    }
    static boolean buy(ServerPlayer p,SaddleWire.Offer offer){
        var level=p.serverLevel();
        if(!level.getServer().isSameThread()||offer.price()!=SaddleBook.PRICE||
                !(stock(level) instanceof Stock h)||h.getId()!=offer.actor()||!h.getUUID().equals(offer.horse())||
                !local(p,h)||!clear(level,h.position(),h))return false;
        var book=VoyageBook.get(level);
        if(!available(p,book)||offer.cash()<SaddleBook.PRICE||book.coins(p.getUUID())!=offer.cash())return false;
        // Equip the unsaveable stock before charging. A failed handover
        // destroys the display, never the customer's silver.
        h.equipSaddle(null);
        if(!h.isSaddled()||!book.mounts.buy(book,p.getUUID(),h.getUUID(),offer.cash())){
            close(level);return false;
        }
        h.deliver(p.getUUID());
        seen(level).saw(h.getUUID(),p.getUUID());
        stable.remove(level);
        return true;
    }
    private static boolean marked(Horse h){
        return h.level() instanceof ServerLevel level&&supported(level.getServer().overworld())&&
                h.getPersistentData().hasUUID(OWNER);
    }
    private static boolean verified(UUID rider,Horse h){
        var home=((ServerLevel)h.level()).getServer().overworld();
        return h.isTamed()&&VoyageBook.get(home).mounts.matches(
                rider,h.getPersistentData().getUUID(OWNER),h.getOwnerUUID(),h.getUUID());
    }
    static boolean owned(UUID rider,Horse h){return marked(h)&&verified(rider,h);}
    private static void interact(PlayerInteractEvent.EntityInteract event){
        if(!(event.getTarget() instanceof Horse h))return;
        if(h.level().isClientSide){
            // The preview is sent as a vanilla horse. Stop the client from
            // predicting feeding or mounting while the server quotes a price.
            if(!(h.getCustomName()!=null&&h.getCustomName().getContents() instanceof TranslatableContents name&&
                    name.getKey().equals(SaddleWire.PREFIX+"sale")))return;
        }else if(displayed(h)){
            if(event.getHand()==InteractionHand.MAIN_HAND&&event.getEntity() instanceof ServerPlayer player)
                SaddleWire.show(player,h);
        }else if(!marked(h)||verified(event.getEntity().getUUID(),h))return;
        else if(event.getEntity() instanceof ServerPlayer p)p.displayClientMessage(msg("unverified"),false);
        event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
    }
    private static void mount(EntityMountEvent event){
        if(!event.isMounting())return;
        var passenger=event.getEntityMounting();
        if(passenger instanceof Horse horse&&displayed(horse)){event.setCanceled(true);return;}
        if(!(event.getEntityBeingMounted() instanceof Horse h)||h.level().isClientSide)return;
        if(displayed(h)){event.setCanceled(true);return;}
        if(!marked(h))return;
        // Don't interfere with vanilla restoring a mounted player from
        // RootVehicle. Only a new attempt can suspend a live foot party.
        if(passenger instanceof ServerPlayer joining&&joining.tickCount==0)return;
        if(!(passenger instanceof ServerPlayer p)||!verified(p.getUUID(),h)){event.setCanceled(true);return;}
        if(!supported(p.serverLevel()))return;
        var book=VoyageBook.get(p.serverLevel());
        String reason=book.escorts.active(p.getUUID())?"foot":book.march.free.fighting(p)?"underAttack":null;
        if(reason!=null){
            p.displayClientMessage(msg(reason),true);
            event.setCanceled(true);
        }else if(!book.march.free.canRide(p)){
            p.displayClientMessage(Waystation.msg("party.meet"),true);
            event.setCanceled(true);
        }
    }
    private static void waitByRoad(Horse h){
        // Remove wandering only. Keep gravity, grazing, damage and flight
        // from attackers, as well as vanilla movement speed and riding.
        h.goalSelector.removeAllGoals(goal->goal instanceof RandomStrollGoal||goal instanceof TemptGoal);
    }
    private static void arrive(EntityJoinLevelEvent event){
        if(event.getEntity() instanceof Horse h&&event.getLevel() instanceof ServerLevel level&&marked(h)){
            // Do not load the journal or query any chunk from a join event.
            if(level.dimension()==Level.OVERWORLD)seen(level).saw(h.getUUID(),h.getPersistentData().getUUID(OWNER));
            waitByRoad(h);
        }
    }
    private static void leave(EntityLeaveLevelEvent event){
        if(!(event.getEntity() instanceof Horse h)||!(event.getLevel() instanceof ServerLevel level)||
                h.getRemovalReason()!=Entity.RemovalReason.KILLED||!marked(h))return;
        var home=level.getServer().overworld();
        if(!supported(home))return;
        var rider=h.getPersistentData().getUUID(OWNER);
        seen(home).killed(h.getUUID(),rider);
        var book=VoyageBook.get(home);
        if(book.mounts.matches(rider,rider,h.getOwnerUUID(),h.getUUID()))
            book.mounts.lost(book,rider,h.getUUID());
    }
    private static void protect(LivingAttackEvent event){
        if(event.getEntity() instanceof Horse h&&h.level() instanceof ServerLevel&&marked(h)&&
                !verified(h.getOwnerUUID(),h))event.setCanceled(true);
    }
    private static boolean unverifiedPassenger(ServerPlayer p){
        return p.getVehicle() instanceof Horse h&&marked(h)&&!verified(p.getUUID(),h);
    }
    private static void inventory(PlayerContainerEvent.Open event){
        if(event.getContainer() instanceof HorseInventoryMenu&&event.getEntity() instanceof ServerPlayer p&&
                unverifiedPassenger(p))p.closeContainer();
    }
    private static void checkRider(TickEvent.PlayerTickEvent event){
        // Vanilla discards a RootVehicle if login reattachment is cancelled.
        // Once it has completed we can dismount safely, leaving the body.
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p)||
                !(p.getVehicle() instanceof Horse h)||!h.onGround()||!unverifiedPassenger(p))return;
        p.stopRiding();
        p.displayClientMessage(msg("unverified"),false);
    }
}
