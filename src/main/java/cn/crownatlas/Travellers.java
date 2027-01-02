package cn.crownatlas;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** The authoritative server initiates conversations; the client may only
 * release its own speaker, in this dimension, with the same entity UUID. */
final class Travellers {
    // Only the level's server thread calls this. Retire the last nearby
    // actors once, even in spawn chunks that remain entity-ticking.
    // Empty worlds with no previous observers must never load a roster.
    private static final Set<ServerLevel> attended=Collections.newSetFromMap(new WeakHashMap<>());
    static void population(ServerLevel level){
        if(level.players().isEmpty()){
            if(!attended.remove(level))return;
        }else attended.add(level);
        StreetLife.tick(level);
        GreenReeve.tick(level);
        RugStall.tick(level);
        RoadFolk.tick(level);
        PackTrain.tick(level);
        Waystation.tick(level);
        Companion.tick(level);
    }
    private Travellers(){}
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<Wayfarer>> ACTOR=TYPES.register("wayfarer",()->
            EntityType.Builder.<Wayfarer>of(Wayfarer::new,MobCategory.MISC)
                    .sized(.6f,1.83f).clientTrackingRange(6).updateInterval(2).noSave().noSummon()
                    .build("crownatlas:wayfarer"));
    static final RegistryObject<EntityType<PackMule>> PACK=TYPES.register("pack_mule",()->
            EntityType.Builder.<PackMule>of(PackMule::new,MobCategory.MISC)
                    .sized(1.3964844f,1.6f).clientTrackingRange(6).updateInterval(2).noSave().noSummon()
                    .build("crownatlas:pack_mule"));
    private record AtForge(int id,UUID uuid,int session){}
    private static final String VERSION="32";
    private static final SimpleChannel WIRE=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("crownatlas:journey"),()->VERSION,VERSION::equals,VERSION::equals);
    record Hello(int id,UUID uuid,int session,WhiteSailRelay.Offer offer,PackWork.Offer pack,Rations.Offer ration,
                 ReeveReport news,MarchWire.Offer parcel){}
    private record Bye(int id,UUID uuid,int session){}

    static void register(IEventBus bus){
        TYPES.register(bus);
        CapeRange.register();
        bus.addListener(Travellers::attributes);
        MinecraftForge.EVENT_BUS.addListener(Travellers::endTick);
        WIRE.registerMessage(0,Hello.class,(msg,buf)->{
                    buf.writeVarInt(msg.id).writeUUID(msg.uuid).writeVarInt(msg.session);
                    buf.writeNullable(msg.offer,WhiteSailWire::writeOffer);
                    buf.writeNullable(msg.pack,PackWorkWire::write);
                    buf.writeNullable(msg.ration,RationWire::write);
                    buf.writeNullable(msg.news,ReeveReport::write);
                    buf.writeNullable(msg.parcel,MarchWire.Offer::write);
                },buf->new Hello(buf.readVarInt(),buf.readUUID(),buf.readVarInt(),
                        buf.readNullable(WhiteSailWire::readOffer),buf.readNullable(PackWorkWire::read),buf.readNullable(RationWire::read),
                        buf.readNullable(ReeveReport::read),buf.readNullable(MarchWire.Offer::read)),(msg,source)->{
                    var ctx=source.get();
                    ctx.enqueueWork(()->TravellerClient.open(msg));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(1,Bye.class,(msg,buf)->buf.writeVarInt(msg.id).writeUUID(msg.uuid).writeVarInt(msg.session),
                buf->new Bye(buf.readVarInt(),buf.readUUID(),buf.readVarInt()),(msg,source)->{
                    var ctx=source.get();
                    var player=ctx.getSender();
                    if(player!=null)ctx.enqueueWork(()->{
                        if(player.level().getEntity(msg.id) instanceof Wayfarer w&&
                                w.getUUID().equals(msg.uuid)&&w.conversation()==msg.session&&w.speakingTo(player)){
                            FreightWire.release(player);Waystation.release(player);CompanionWire.release(player);BridgeWire.release(player);
                            BirchWorksWire.release(player);
                            w.endConversation();
                        }
                    });
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        WhiteSailWire.register(WIRE);
        FreightWire.register(WIRE);
        PackWorkWire.register(WIRE);
        RationWire.register(WIRE);
        EscortWire.register(WIRE);
        RoadPulse.register(WIRE);
        Waystation.register(WIRE);
        GreyHunter.register(WIRE);
        CompanionWire.register(WIRE);
        BridgeWire.register(WIRE);
        BirchWorksWire.register(WIRE);
        WIRE.registerMessage(28,AtForge.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.uuid).writeVarInt(m.session),
                b->new AtForge(b.readVarInt(),b.readUUID(),b.readVarInt()),(m,source)->{
                    var ctx=source.get();
                    var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->{
                        if(p.level().getEntity(m.id) instanceof Wayfarer w&&HouseholdPlan.SMITH.equals(w.identity())&&
                                w.getUUID().equals(m.uuid)&&w.conversation()==m.session&&w.speakingTo(p))
                            BirchWorksWire.show(p,w);
                    });
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        InnWire.register(WIRE);
        GrainDesk.register(WIRE);
        MarchWire.register(WIRE);
        RoadVigor.register();
    }
    static void open(ServerPlayer player,Wayfarer actor){
        if(actor.isSleeping())return;
        FreightWire.release(player);
        Waystation.release(player);
        CompanionWire.release(player);
        BridgeWire.release(player);
        BirchWorksWire.release(player);
        if(Companion.ID.equals(actor.identity())){CompanionWire.show(player,actor);return;}
        if(GreyHunter.ID.equals(actor.identity())){GreyHunter.show(WIRE,player,actor);return;}
        if(Waystation.is(actor.identity())){Waystation.show(player,actor);return;}
        if(EscortMarch.named(actor.identity())){EscortWire.show(player,actor,null);return;}
        if(BridgeParty.is(actor.identity())){BridgeWire.show(player,actor);return;}
        WIRE.send(PacketDistributor.PLAYER.with(()->player),new Hello(actor.getId(),actor.getUUID(),actor.conversation(),
                WhiteSailRelay.view(player,actor),PackWorkWire.view(player,actor),RationWire.view(player,actor),
                GreenReeve.ID.equals(actor.identity())?ReeveReport.at(player):null,MarchWire.view(player,actor)));
    }
    static void close(Wayfarer actor,int session){WIRE.sendToServer(new Bye(actor.getId(),actor.getUUID(),session));}
    static void works(Wayfarer actor,int session){WIRE.sendToServer(new AtForge(actor.getId(),actor.getUUID(),session));}
    private static void attributes(EntityAttributeCreationEvent event){
        event.put(ACTOR.get(),Wayfarer.stats());
        event.put(PACK.get(),PackMule.createBaseChestedHorseAttributes().build());
    }
    private static void endTick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel level)||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator))return;
        try(var observers=NearbyPlayers.open(level)){
            population(level);
            var book=VoyageBook.get(level);
            PackWorkWire.sample(level,book);
            book.tick(level);
            book.march.tick(level,book);
            book.bridge.tick(level,book);
            ReedGate.tick(level);
            SandBattle.tick(level);
            SandColors.notice(level);
            WestCampaign.tick(level);
            BendJourney.tick(level,book);
            LakeFerry.tick(level);
            ShoalSignal.tick(level);
            CapeRange.tick(level);
        }
    }
}
