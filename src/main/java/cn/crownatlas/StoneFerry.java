package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import static cn.crownatlas.FerryTrail.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The copper fittings belong to the landing. There is no ticket, stock
 * or boat item. Boarding and returning are both local interactions. */
final class StoneFerry {
    private StoneFerry(){}
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<BridgeSkiff>> TYPE=TYPES.register("bridge_skiff",()->
            EntityType.Builder.<BridgeSkiff>of(BridgeSkiff::new,MobCategory.MISC)
                    .sized(1.375f,.5625f).clientTrackingRange(10).noSave().noSummon().build("crownatlas:bridge_skiff"));

    static void register(IEventBus bus){
        TYPES.register(bus);
        MinecraftForge.EVENT_BUS.addListener(StoneFerry::borrow);
        MinecraftForge.EVENT_BUS.addListener(StoneFerry::leaving);
    }

    private static void leaving(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer player&&player.getVehicle() instanceof BridgeSkiff skiff){
            player.stopRiding();
            skiff.discard();
        }
    }

    private static void tell(ServerPlayer player,String key){
        player.displayClientMessage(Component.translatable("journey.crownatlas.skiff."+key),false);
    }

    private static boolean target(Dock d,BlockPos pos){
        var pole=d.post();
        return pos.getZ()==pole.getZ()&&(
                pos.getX()==d.lip()&&pos.getY()>=64&&pos.getY()<=67||
                pos.getX()==d.lip()-d.side()&&pos.getY()==65);
    }

    private static boolean reachable(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        var shape=level.getBlockState(pos).getShape(level,pos);
        if(shape.isEmpty())return false;
        var hit=level.clip(new ClipContext(player.getEyePosition(),Vec3.atLowerCornerOf(pos).add(shape.bounds().getCenter()),
                ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.BLOCK&&pos.equals(hit.getBlockPos());
    }

    private static void borrow(PlayerInteractEvent.RightClickBlock event){
        var pos=event.getPos();
        var d=pos.getZ()<0?WEST:EAST;
        if(!target(d,pos)||!(event.getEntity() instanceof ServerPlayer player))return;
        var level=player.serverLevel();
        if(event.getLevel()!=level||level.dimension()!=Level.OVERWORLD||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))>25||
                !level.isPositionEntityTicking(pos)||!level.isPositionEntityTicking(d.berth()))return;
        // Never query an unloaded neighbour through the ray or a collision probe.
        var pole=d.post();
        for(int x=(pole.getX()-6)>>4;x<=((pole.getX()+6)>>4);x++)
            for(int z=(pole.getZ()-6)>>4;z<=((pole.getZ()+6)>>4);z++)
                if(!level.getChunkSource().hasChunk(x,z))return;
        if(!level.getBlockState(pole).is(WAXED_WEATHERED_CUT_COPPER)||
                !level.getBlockState(pole.above()).is(STRIPPED_DARK_OAK_LOG)||
                !level.getBlockState(pole.above(2)).is(LANTERN)||
                pos.getX()!=d.lip()&&!level.getBlockState(pos).is(SPRUCE_WALL_SIGN))return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if(event.getHand()!=InteractionHand.MAIN_HAND||!player.isAlive()||player.isSpectator()||
                player.isPassenger()||player.isVehicle()||player.isSleeping()||player.isShiftKeyDown()||
                !reachable(player,pos))return;
        if(!player.getMainHandItem().isEmpty()||!player.onGround()||Math.abs(player.getY()-64.5)>.05||
                !d.board(player.getBlockX(),player.getBlockZ())||
                player.position().distanceToSqr(Vec3.atBottomCenterOf(d.berth()))>10){
            tell(player,"empty");return;
        }
        if(!launch(player,level,d)){tell(player,"occupied");return;}
        tell(player,d==WEST?"west":"east");
    }

    private static boolean launch(ServerPlayer player,ServerLevel level,Dock d){
        var berth=d.berth();
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            var at=berth.offset(x,0,z);
            if(!level.getBlockState(at.below()).is(WATER)||!level.getBlockState(at.below(2)).is(WATER)
                    ||!level.getBlockState(at).isAir()||!level.getBlockState(at.above()).isAir()
                    ||!level.getBlockState(at.above(2)).isAir())return false;
        }
        var boat=TYPE.get().create(level);
        if(boat==null)return false;
        return boat.embark(player,d);
    }
}
