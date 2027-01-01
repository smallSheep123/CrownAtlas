package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import static cn.crownatlas.SailOrder.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Server-authoritative passage, controls and on-deck work. Client requests
 * name the exact body and current revision. Never trust a screen position. */
final class Voyages {
    private Voyages(){}
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<Windship>> SHIP=TYPES.register("windship",()->
            EntityType.Builder.<Windship>of(Windship::new,MobCategory.MISC)
                    .sized(1,1).clientTrackingRange(12).updateInterval(1).noSave().noSummon().fireImmune()
                    .build("crownatlas:windship"));
    static final RegistryObject<EntityType<MooringTarget>> MARK=TYPES.register("mooring_target",()->
            EntityType.Builder.<MooringTarget>of(MooringTarget::new,MobCategory.MISC)
                    .sized(1.5f,2).clientTrackingRange(8).updateInterval(2).noSave().noSummon().fireImmune()
                    .build("crownatlas:mooring_target"));
    private static final String VERSION="13";
    private static final SimpleChannel SAIL=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("crownatlas:sailing"),()->VERSION,VERSION::equals,VERSION::equals);
    private record Request(int id,UUID uuid,SailOrder action,long revision){}
    static final int DECK_WAIT=140;
    record Boarding(UUID owner,UUID ship,double x,double y,double z){}
    static void register(IEventBus bus){
        TYPES.register(bus);
        EscortBoat.register(bus);
        CrewPacket.register(SAIL);
        MooringRun.register(SAIL);
        RaidFight.register(SAIL);
        QuayRelease.register(SAIL);
        SoundingWire.register(SAIL);
        BerthWire.register(SAIL);
        MinecraftForge.EVENT_BUS.addListener(Voyages::strike);
        MinecraftForge.EVENT_BUS.addListener(Voyages::returning);
        MinecraftForge.EVENT_BUS.addListener(Voyages::leaving);
        MinecraftForge.EVENT_BUS.addListener(Voyages::respawned);
        MinecraftForge.EVENT_BUS.addListener(Voyages::firstLanding);
        MinecraftForge.EVENT_BUS.addListener(Voyages::gate);
        SAIL.registerMessage(0,Request.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.uuid).writeEnum(m.action).writeVarLong(m.revision),
                b->new Request(b.readVarInt(),b.readUUID(),b.readEnum(SailOrder.class),b.readVarLong()),(m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->{
                        if(p.level().getEntity(m.id) instanceof Windship ship&&m.uuid.equals(ship.getUUID()))
                            order(p,ship,m.action,m.revision,m.action==OPEN);
                    });
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        SAIL.registerMessage(2,Boarding.class,(m,b)->b.writeUUID(m.owner).writeUUID(m.ship)
                .writeDouble(m.x).writeDouble(m.y).writeDouble(m.z),
                b->new Boarding(b.readUUID(),b.readUUID(),b.readDouble(),b.readDouble(),b.readDouble()),(m,s)->{
            var ctx=s.get();
            ctx.enqueueWork(()->DeckReturn.begin(m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        SAIL.registerMessage(1,SailState.class,SailState::encode,SailState::decode,(m,s)->{
            var ctx=s.get();
            ctx.enqueueWork(()->SailClient.accept(m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    // The preset supplies an ordinary world spawn. Only a first visit gets
    // a direction, using the player's current binding, without a new screen.
    private static void firstLanding(net.minecraftforge.event.TickEvent.PlayerTickEvent event){
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END||event.player.tickCount!=65||
                !(event.player instanceof ServerPlayer player)||
                !(player.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator gen)||
                !gen.start.quay()||!player.blockPosition().closerThan(gen.start.feet(),15)||
                player.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAY_TIME))>100)return;
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("journey.crownatlas.welcome",
                net.minecraft.network.chat.Component.keybind("journey.crownatlas.openChart")),true);
    }
    private static void leaving(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p)QuayRelease.forget(p);
        if(event.getEntity() instanceof ServerPlayer p&&
                p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator){
            LakeFerry.leaving(p);
            VoyageBook.get(p.serverLevel()).leaving(p);
        }
    }
    private static void respawned(PlayerEvent.PlayerRespawnEvent event){
        if(event.isEndConquered()||!(event.getEntity() instanceof ServerPlayer p))return;
        // A cancelled death, a totem, portal travel or a disconnect must
        // never void a manifest. Let vanilla choose the actual spawn point.
        for(var level:p.serverLevel().getServer().getAllLevels()){
            if(!(level.getChunkSource().getGenerator() instanceof MapGenerator))continue;
            var book=VoyageBook.get(level);
            var v=book.contract(p.getUUID());
            if(v==null)continue;
            if(v.stage==SIGNED){
                if(book.cancel(v,p.getUUID()))v.revision++;
            }else if(book.endLostTrip(level,p.getUUID()))
                p.displayClientMessage(SailText.get("lostContract"),false);
        }
    }
    // Forge fires this after login but before the vanilla saved-position
    // packet. PlayerLoggedInEvent is too late on a slow world load.
    private static void returning(OnDatapackSyncEvent event){
        var p=event.getPlayer();
        if(p==null||!(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))return;
        var v=VoyageBook.get(p.serverLevel()).returning(p);
        if(v!=null){
            SAIL.send(PacketDistributor.PLAYER.with(()->p),
                    new Boarding(p.getUUID(),v.id,p.getX(),p.getY(),p.getZ()));
        }else{
            var lake=LakeFerry.returning(p);
            if(lake!=null)SAIL.send(PacketDistributor.PLAYER.with(()->p),
                    new Boarding(p.getUUID(),lake,p.getX(),p.getY(),p.getZ()));
        }
    }
    static void request(Windship ship,SailOrder action,long revision){
        SAIL.sendToServer(new Request(ship.getId(),ship.getUUID(),action,revision));
    }
    private static void gate(PlayerInteractEvent.RightClickBlock event){
        if(PacketCall.touch(event))return;
        for(int i=4;i<=8;i++)if(SeaBerth.isGate(i,event.getPos())&&event.getLevel() instanceof ServerLevel l&&
                l.getChunkSource().getGenerator() instanceof MapGenerator&&l.getBlockState(event.getPos()).is(net.minecraft.world.level.block.Blocks.SPRUCE_FENCE_GATE)){
            event.setCanceled(true);
            l.sendBlockUpdated(event.getPos(),l.getBlockState(event.getPos()),l.getBlockState(event.getPos()),3);
            return;
        }
    }
    private static void strike(AttackEntityEvent event){
        if(!(event.getTarget() instanceof Wayfarer foe)||!foe.identity().startsWith("deck/"))return;
        event.setCanceled(true);
        if(foe.identity().startsWith("deck/raid/")){
            if(event.getEntity() instanceof ServerPlayer visitor&&visitor.isAlive()&&!visitor.isSpectator()){
                var book=VoyageBook.get(visitor.serverLevel());
                var trip=book.contract(visitor.getUUID());
                if(trip!=null&&trip.raid.raider()==foe)trip.raid.strike(visitor,foe,trip,book);
            }
            return;
        }
        if(!(event.getEntity() instanceof ServerPlayer p)||p.isSpectator()||!p.isAlive()||
                p.distanceToSqr(foe)>3.2*3.2||!p.hasLineOfSight(foe)||!p.getMainHandItem().isEmpty())return;
        var l=p.serverLevel();
        var book=VoyageBook.get(l);
        for(var ship:l.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(16))){
            var v=book.find(ship.getUUID());
            if(v==null||!v.owns(p)||!v.training()||!v.crew.opponent(foe)||!ship.aboard(p))continue;
            if(!v.crew.clearStrike(ship,p)||v.lastStrike>=0&&v.sailingTicks-v.lastStrike<12)return;
            v.lastStrike=v.sailingTicks;
            if(!DeckHands.facing(p,foe))return;
            if(v.counter<=0){
                v.blockedStrikes++;
                p.serverLevel().playSound(null,foe.blockPosition(),net.minecraft.sounds.SoundEvents.SHIELD_BLOCK,
                        net.minecraft.sounds.SoundSource.PLAYERS,.37f,1.18f);
                p.displayClientMessage(SailText.get("guardUp"),true);
                return;
            }
            v.counter=0;
            v.guardHits++;v.revision++;
            foe.hurtTime=5;
            if(v.guardHits>=3){v.drillPassed=true;v.drillStart=-1;}
            book.setDirty();
            notify(p,ship,v,book,v.drillPassed?"trainingWon":"raider.hit",false);
            return;
        }
    }
    static void presence(VoyageBook book,Windship ship,ShipRecord v){
        if(!(ship.level() instanceof ServerLevel level)||level.getGameTime()%10!=0)return;
        for(var p:NearbyPlayers.around(level,ship.getX(),ship.getZ()))if(ship.aboard(p)||rescueRange(p,ship))
            notify(p,ship,v,book,v.clearance==PassageClearance.Status.UNLOADED?"wait":
                    v.clearance!=PassageClearance.Status.CLEAR||v.course.atRisk()?"risk":"",false);
    }
    private static boolean rescueRange(ServerPlayer p,Windship ship){
        return p.isInWater()&&ship.frame().covers(p.getX(),p.getZ(),2.6)&&p.getY()>61;
    }
    private static long choices(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book){
        if(!ship.aboard(p))return !v.line.occupied()&&rescueRange(p,ship)&&v.course.speed()==0?RESCUE.bit():0;
        if(v.free()){
            if(book.assigned(p))return book.canForfeit(p)?ABANDON.bit():0;
            long menu=PASSAGE.bit()|HAND.bit()|WATCH.bit()|CAPTAIN.bit();
            for(int port=4;port<=8;port++)if(port!=v.course.to()&&SailingLane.between(v.port(),port)!=null)
                menu|=SailOrder.values()[TO4.ordinal()+port-4].bit();
            return menu;
        }
        if(!v.owns(p))return 0;
        boolean freight=v.job==ShipRecord.Job.HAND||v.job==ShipRecord.Job.CAPTAIN;
        if(v.stage==SIGNED)return CANCEL.bit()|CAST.bit()|(freight&&v.load<6?LOAD.bit():0)|
                (v.eligibleProtection()?(v.protection?PLAIN:PROTECT).bit():0);
        if(v.guardingCoast())return v.course.anchor()?RESUME.bit():0;
        if(v.stage==ARRIVAL)return v.load>0?UNLOAD.bit():SETTLE.bit();
        long menu=0;
        if(v.course.anchor())menu|=RESUME.bit();
        if(v.job==ShipRecord.Job.CAPTAIN){
            menu|=v.course.anchor()?RESUME.bit():HOLD.bit();
            if(v.course.manual())
                menu|=RELEASE.bit()|FULL.bit()|HALF.bit()|REEF.bit()|LEFT.bit()|RIGHT.bit()|STRAIGHT.bit();
            else if(!v.course.pilotage())menu|=HELM.bit();
        }
        if(v.raidState==1){
            if(!v.raid.underway()||v.raid.waiting())return 0;
            long defence=CEDE.bit()|(v.raid.cuttable()?UNHOOK.bit():0);
            if(v.raid.boarding()||!v.raid.atHelm())return defence|(menu&(RELEASE.bit()|STRAIGHT.bit()));
            return defence|(menu&~(HOLD.bit()|HALF.bit()|REEF.bit()));
        }
        if(v.escort.active())return RECALL.bit()|(v.guard.cast.hanging()?UNHOOK.bit():0);
        if(v.raid.underway())return v.raid.boarding()?0:menu;
        if(v.job==ShipRecord.Job.PASSAGE)return menu|book.rest.choices(p,ship,v,book);
        if(v.job==ShipRecord.Job.WATCH&&!v.training()&&!v.mooring.visible()&&EscortCourse.cruising(v.course))menu|=ESCORT.bit();
        if(v.job!=ShipRecord.Job.PASSAGE){
            if((v.stations&1)==0)menu|=LOOKOUT.bit();
            if((v.stations&2)==0&&freight)menu|=REPAIR.bit();
            if(v.training())menu|=RETIRE.bit();
            else if(!v.drillPassed)menu|=DRILL.bit();
        }
        return menu;
    }
    static void workerUpdate(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book){
        notify(p,ship,v,book,"",false);
    }
    static void exercise(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,String key){
        notify(p,ship,v,book,key,false);
    }
    private static void notify(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,String message,boolean open){
        var c=v.course;
        SAIL.send(PacketDistributor.PLAYER.with(()->p),new SailState(ship.getId(),ship.getUUID(),v.revision,v.stage,v.job,
                c.from(),c.to(),v.load,v.delivered,book.coins(p.getUUID()),v.wage(),(int)Math.ceil(v.remaining()),
                (float)c.speed()*20,c.yaw(),c.manual(),c.pilotage(),c.anchor(),c.sail(),v.owns(p),v.training(),
                v.guardHits,v.hostileHits,choices(p,ship,v,book),message,open,v.assist.view(v,ship,p),v.owns(p)?v.guard.wage():0,
                v.owns(p)&&v.protection,v.owns(p)&&v.guardingCoast(),v.owns(p)?v.protectionPay():0,
                v.owns(p)&&BerthPassage.alert(v,book)));
    }
    static void order(ServerPlayer p,Windship ship,SailOrder op,long revision,boolean show){
        if(!p.isAlive()||p.isSpectator()||p.level()!=ship.level()||ship.isRemoved()||
                p.distanceToSqr(ship)>17*17||!(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))return;
        if(ship.lake()){
            LakeFerry.request(p,ship,op,revision);
            return;
        }
        var book=VoyageBook.get(p.serverLevel());
        var v=book.find(ship.getUUID());
        if(v==null)return;
        if(op==OPEN){notify(p,ship,v,book,ship.aboard(p)?"":"boardFirst",show);return;}
        if((v.revision!=revision&&op!=STRAIGHT)||(choices(p,ship,v,book)&op.bit())==0){
            notify(p,ship,v,book,ship.aboard(p)?"inUse":"boardFirst",false);
            return;
        }
        if(v.raidState==1&&(op==CEDE||op==UNHOOK)){
            if(op==CEDE)v.raid.yieldLoad(p,ship,v,book);
            else v.raid.cut(p,ship,v,book);
            return;
        }
        if(op==UNHOOK){
            String message=v.guard.unhook(p,ship,v);
            if(!v.guard.cast.hanging()){
                v.revision++;
                book.setDirty();
            }
            notify(p,ship,v,book,message,false);
            return;
        }
        String fail=perform(p,ship,v,book,op);
        if(fail==null){
            v.revision++;
            book.setDirty();
            ship.present(v.course,v.load,v.docked(),v.training(),book.hold(v));
            FreightWire.sync(p);
            if(v.raid.course()!=null&&(op==HELM||op==RELEASE||op==LEFT||op==RIGHT||op==STRAIGHT||
                    op==HOLD||op==RESUME||op==FULL||op==HALF||op==REEF))v.raid.course().ordered();
            if(op==UNLOAD)StreetLife.unloaded(p.serverLevel(),v.port(),v.id,v.run,v.delivered);
            if(op==CAST)VoyageBook.gate(p.serverLevel(),v.course.from(),false);
        }
        String message=fail!=null?fail:switch(op){
            case ABANDON -> "lostContract";
            case RESCUE -> "rescueProgress";
            case DRILL -> "hitHint";
            case ESCORT -> v.escort.side()>0?"escort.left":"escort.right";
            case RECALL -> "escort.retiring";
            case SETTLE -> "claim";
            case LOAD,UNLOAD,LOOKOUT,REPAIR -> "done";
            case HELM -> "atWheel";
            case HOLD -> "hold";
            case CAST -> "underway";
            case REST_EVENT,REST_PORT -> "berth.wait";
            case WAKE -> "berth.stop";
            case PROTECT -> "watchCoast.accept";
            case PLAIN -> "watchCoast.canceled";
            default -> "";
        };
        notify(p,ship,v,book,message,false);
    }
    private static String perform(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,SailOrder op){
        var l=p.serverLevel();
        var f=ship.frame();
        double u=f.u(p.getX(),p.getZ()),z=f.v(p.getX(),p.getZ());
        var c=v.course;
        switch(op){
            case TO4,TO5,TO6,TO7,TO8 -> v.course=VesselCourse.start(v.port(),op.destination());
            case PASSAGE,HAND,WATCH,CAPTAIN -> {
                if(book.occupied(c.to()))return "reserve";
                var role=ShipRecord.Job.valueOf(op.name());
                int parcels=book.market().pack(p.getUUID()).size();
                if(parcels>VoyageBook.allowance(role))return "freight.capacity";
                for(int i=0;i<parcels;i++)if(!DeckParts.parcelFree(l,ship,i))return "freight.busy";
                if(!book.bookPassage(v,p.getUUID(),role,c.to()))
                    return op==PASSAGE?"noMoney":"inUse";
            }
            case ABANDON -> {
                if(!book.canForfeit(p)||!book.endLostTrip(l,p.getUUID()))return "inUse";
            }
            case CANCEL -> {
                if(!book.cancel(v,p.getUUID()))return "inUse";
            }
            case REST_EVENT,REST_PORT,WAKE -> {return book.rest.request(p,ship,v,book,op);}
            case PROTECT,PLAIN -> {if(!book.protect(v,p.getUUID(),op==PROTECT))return "inUse";}
            case CAST -> {
                if(v.line.occupied())return "blocker";
                if(book.occupied(c.to(),v))return "reserve";
                if(v.job==ShipRecord.Job.HAND&&v.load==0)return "needCargo";
                for(var other:l.players())if(!other.isSpectator()){
                    double x=f.u(other.getX(),other.getZ());
                    double y=f.v(other.getX(),other.getZ());
                    if(Math.abs(Math.abs(x)-4.5)<1.18&&Math.abs(y)<2.1&&Math.abs(other.getY()-67)<2)return "blockedPlank";
                }
                if(!VoyageBook.gate(l,c.from(),false))return "blocker";
                v.stage=SAILING;
                v.course=c.order(false,2,0,false);
            }
            case LOAD -> {
                if(Math.abs(z)>5||p.getY()>67.4)return "helpLoad";
                double x=ShipFrame.crateX(v.load),k=ShipFrame.crateZ(v.load);
                for(var other:l.players())if(Math.abs(other.getY()-67)<1.1&&
                        Math.abs(f.u(other.getX(),other.getZ())-x)<.84&&
                        Math.abs(f.v(other.getX(),other.getZ())-k)<.84)return "blocker";
                v.load++;
            }
            case UNLOAD -> {
                if(Math.abs(z)>5||p.getY()>67.4)return "helpLoad";
                v.load--;v.delivered++;
            }
            case SETTLE -> {if(!book.settle(v,p.getUUID()))return "inUse";}
            case HELM -> {
                if(Math.hypot(u,z+8)>3.6)return "helpHelm";
                v.course=c.order(true,c.sail(),0,c.anchor());
            }
            case RELEASE -> v.course=c.handover(true);
            case FULL,HALF,REEF -> v.course=c.order(true,op==FULL?2:op==HALF?1:0,c.rudder(),c.anchor());
            case LEFT,RIGHT,STRAIGHT -> v.course=c.order(true,c.sail(),op==LEFT?-1:op==RIGHT?1:0,c.anchor());
            case HOLD -> v.course=c.order(c.manual(),0,0,true);
            case RESUME -> v.course=c.order(false,2,0,false);
            case LOOKOUT -> {
                if(Math.hypot(u,z-8)>2.7)return "helpLook";
                v.work+=4;v.stations|=1;
            }
            case REPAIR -> {
                if(Math.hypot(u,z-5)>2.6)return "helpSail";
                v.work+=5;v.stations|=2;
            }
            case ESCORT -> {
                if(Math.hypot(u,z-8)>2.7)return "escort.station";
                if(!v.escort.start(p,ship,v))return "escort.wait";
                v.assist.clear(v.crew);
            }
            case RECALL -> {v.escort.withdraw();v.guard.stop(ship);}
            case DRILL -> {v.stopDrill();v.drillStart=v.sailingTicks;}
            case RETIRE -> v.stopDrill();
            case RESCUE -> {
                if(!v.line.cast(p,ship))return "noPlace";
            }
            default -> {return "inUse";}
        }
        return null;
    }
}
