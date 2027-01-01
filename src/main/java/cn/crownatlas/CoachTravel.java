package cn.crownatlas;

import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Only the station transaction starts a journey. The vehicle never writes
 * to the wallet, creates another ticket or restores a player at a station. */
final class CoachTravel {
    private CoachTravel(){}
    enum End { ARRIVED,BLOCKED,LEFT,INTERRUPTED }
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<CoachEntity>> TYPE=TYPES.register("coach",()->
            EntityType.Builder.<CoachEntity>of(CoachEntity::new,MobCategory.MISC)
                    .sized(1.44f,2.9f).clientTrackingRange(8).updateInterval(1)
                    .noSave().noSummon().fireImmune().build("crownatlas:coach"));
    static void register(IEventBus bus){
        TYPES.register(bus);
        MinecraftForge.EVENT_BUS.addListener(CoachTravel::leaving);
        MinecraftForge.EVENT_BUS.addListener(CoachTravel::passing);
    }
    // Scope the courtesy to ordinary wild monsters. Forge saves the spawn
    // reason, but a legacy chunk can lack it. Preserve named or persistent
    // actors and explicit patrol, spawner, structure and scripted encounters.
    static boolean wild(Mob m){
        if(!(m instanceof Enemy)||m.getType().getCategory()!=MobCategory.MONSTER||
                m.hasCustomName()||m.isPersistenceRequired())return false;
        var key=ForgeRegistries.ENTITY_TYPES.getKey(m.getType());
        if(key==null||!key.getNamespace().equals("minecraft"))return false;
        var cause=m.getSpawnType();
        return cause==MobSpawnType.NATURAL||cause==null;
    }
    private static void passing(LivingChangeTargetEvent event){
        if(event.getNewTarget() instanceof ServerPlayer p&&p.getVehicle() instanceof CoachEntity coach&&
                coach.getFirstPassenger()==p&&coach.isAlive()&&p.isAlive()&&
                p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator&&
                event.getEntity() instanceof Mob mob&&mob.level()==p.level()&&wild(mob))
            event.setCanceled(true);
    }
    // Forge posts this before the player and RootVehicle are saved. The
    // traveller dismounts at the road they reached. There is no ghost mount.
    private static void leaving(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p&&p.getVehicle() instanceof CoachEntity coach)
            coach.end(End.INTERRUPTED);
    }
    /** Null means no seat was taken and no charge or callback is due. */
    static CoachEntity board(ServerPlayer p,int from,int to,BiConsumer<ServerPlayer,End> listener){
        if(p==null||!p.isAlive()||p.isRemoved()||p.isSpectator()||p.isPassenger()||p.isVehicle()||
                !p.onGround()||p.isSleeping()||p.hasDisconnected()||p.isShiftKeyDown())return null;
        var level=p.serverLevel();
        if(!level.getServer().isSameThread()||!(level.getChunkSource().getGenerator() instanceof MapGenerator))return null;
        var start=CoachMotion.station(from,to);
        if(start==null||!(p.distanceToSqr(start.x(),start.y(),start.z())<36))return null;
        var coach=TYPE.get().create(level);
        if(coach==null||!coach.prepare(p,from,to,start)||!level.addFreshEntity(coach))return null;
        // Vanilla's mount acknowledgement supplies the initial view. After
        // this one turn the passenger can look around independently.
        float yaw=p.getYRot(),pitch=p.getXRot();
        p.setYRot(start.yaw());
        p.setXRot(0);
        if(!p.startRiding(coach)||p.getVehicle()!=coach||coach.getFirstPassenger()!=p||coach.isRemoved()){
            p.setYRot(yaw);
            p.setXRot(pitch);
            coach.discard();
            return null;
        }
        coach.booked(listener);
        // A target acquired before boarding receives no new change event.
        // Check loaded neighbours once. Do not remove mobs, intercept damage
        // or recall projectiles already in flight.
        for(var mob:level.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(64),
                m->m.getTarget()==p&&wild(m)))mob.setTarget(null);
        return coach;
    }
    static boolean cancel(ServerPlayer p){
        return p!=null&&p.getVehicle() instanceof CoachEntity coach&&coach.end(End.LEFT);
    }
}
