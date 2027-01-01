package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Temporary bodies. The route owner keeps a single durable roster outside chunks. */
final class RoadCompany {
    private RoadCompany(){}
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<RoadFighter>> FIGHTER=TYPES.register("road_fighter",()->
            EntityType.Builder.<RoadFighter>of(RoadFighter::new,MobCategory.MISC)
                    .sized(.6f,1.83f).clientTrackingRange(6).updateInterval(2).noSave().noSummon()
                    .build("crownatlas:road_fighter"));
    static final RegistryObject<EntityType<RoadMule>> MULE=TYPES.register("road_mule",()->
            EntityType.Builder.<RoadMule>of(RoadMule::new,MobCategory.MISC)
                    .sized(1.3964844f,1.6f).clientTrackingRange(6).updateInterval(2).noSave().noSummon()
                    .build("crownatlas:road_mule"));
    static void register(IEventBus bus){
        TYPES.register(bus);
        bus.addListener(RoadCompany::attributes);
    }
    private static void attributes(EntityAttributeCreationEvent e){
        e.put(FIGHTER.get(),RoadFighter.stats());
        e.put(MULE.get(),RoadMule.stats());
    }
    static UUID id(ServerLevel level,UUID run,int slot){
        return UUID.nameUUIDFromBytes(("crownatlas/company/"+level.dimension().location()+"/"+run+"/"+slot)
                .getBytes(StandardCharsets.UTF_8));
    }
    static boolean present(Mob self,UUID owner,ServerPlayer p){
        return p!=null&&p.level()==self.level()&&p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&
                !p.hasDisconnected()&&p.getUUID().equals(owner)&&self.isAlive()&&!self.isRemoved();
    }
    static <M extends Mob> M add(ServerLevel level,M mob,UUID id,UUID owner,Vec3 at,float yaw,float hp){
        if(!Float.isFinite(hp)||hp<=0||hp>mob.getMaxHealth()||!Float.isFinite(yaw)||!RoadFooting.finite(at)||
                owner==null||level.getEntity(id)!=null||!(level.getEntity(owner) instanceof ServerPlayer p)||
                !present(mob,owner,p)||!level.isPositionEntityTicking(BlockPos.containing(at)))return null;
        Vec3 feet=mob instanceof RoadMule?StreetLifeGround.laden(level,at.x,at.y,at.z):
                StreetLifeGround.footing(level,at.x,at.y,at.z);
        if(feet==null||Math.abs(feet.y-at.y)>.601)return null;
        mob.setUUID(id);
        mob.moveTo(feet.x,feet.y,feet.z,yaw,0);
        mob.setYHeadRot(yaw);mob.setYBodyRot(yaw);
        mob.setHealth(hp);
        var box=mob.getBoundingBox();
        if(!level.noCollision(mob,box))return null;
        UUID run=mob instanceof RoadFighter f?f.run():((RoadMule)mob).run();
        for(var other:level.getEntitiesOfClass(LivingEntity.class,box,a->a.isAlive()&&!a.isSpectator())){
            // At a save boundary natural body separation can be a few cm
            // short. Keep those exact feet only within this same roster.
            boolean member=other instanceof RoadFighter f&&run.equals(f.run())&&owner.equals(f.owner())||
                    other instanceof RoadMule m&&run.equals(m.run())&&owner.equals(m.owner());
            if(!member||box.deflate(.095,0,.095).intersects(other.getBoundingBox()))return null;
        }
        return level.addFreshEntity(mob)?mob:null;
    }

    /** Re-check current participants on impact, not just at target selection. */
    static boolean hostile(RoadFighter self,Entity target){
        if(!(self.level() instanceof ServerLevel level)||!(target instanceof LivingEntity victim)||
                !victim.isAlive()||victim.isRemoved()||victim.level()!=level||self.owner()==null||
                !(level.getEntity(self.owner()) instanceof ServerPlayer p)||!present(self,self.owner(),p))return false;
        // A toll-gate uniform is not a bandit designation. Isolate both
        // regiments before the usual slot-based escort hostility test.
        if(self.gateSide()!=0)return self.gateHostile(target);
        if(target instanceof RoadFighter soldier&&soldier.gateSide()!=0)return false;
        if(target==p)return self.raider()&&!p.isCreative();
        if(target instanceof RoadFighter other){
            if(self.raider()==other.raider()||!self.owner().equals(other.owner()))return false;
            // A patrol admits only this owner's current body and only after
            // the same watch has made real contact with that player.
            if(self.onWatch()||other.onWatch())return self.raider()?
                    other.protectsAgainst(self):self.protectsAgainst(other);
            return self.run().equals(other.run());
        }
        if(self.onWatch())return false;
        return target instanceof RoadMule mule&&self.raider()&&self.run().equals(mule.run())&&
                self.owner().equals(mule.owner());
    }
}
