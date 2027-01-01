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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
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
    private static final java.util.Map<ServerPlayer,HarbourSlip> notices=new java.util.WeakHashMap<>();
    private static final java.util.Set<ServerPlayer> towerNotices=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final java.util.Set<BridgeSkiff> forkNotices=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final BlockPos LOOK=new BlockPos(IsleWatch.LOOK_X,IsleWatch.LOOK_Y,IsleWatch.LOOK_Z);
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"crownatlas");
    static final RegistryObject<EntityType<BridgeSkiff>> TYPE=TYPES.register("bridge_skiff",()->
            EntityType.Builder.<BridgeSkiff>of(BridgeSkiff::new,MobCategory.MISC)
                    .sized(1.375f,.5625f).clientTrackingRange(10).noSave().noSummon().build("crownatlas:bridge_skiff"));

    static void register(IEventBus bus){
        TYPES.register(bus);
        MinecraftForge.EVENT_BUS.addListener(StoneFerry::borrow);
        MinecraftForge.EVENT_BUS.addListener(StoneFerry::leaving);
        MinecraftForge.EVENT_BUS.addListener(StoneFerry::approaching);
    }

    private static void approaching(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p)||p.tickCount%12!=0)return;
        var level=p.serverLevel();
        if(level.dimension()!=Level.OVERWORLD||!(level.getChunkSource().getGenerator() instanceof MapGenerator)){
            notices.remove(p);towerNotices.remove(p);return;
        }
        if(p.blockPosition().distSqr(LOOK)>49)towerNotices.remove(p);
        else if(!towerNotices.contains(p)&&p.getY()>=LOOK.getY()&&p.onGround()&&p.isAlive()&&!p.isSpectator()&&
                !p.isPassenger()&&marker(level)){
            if(needsCharts(p))tell(p,"overlook");
            towerNotices.add(p);
        }
        if(p.getVehicle() instanceof BridgeSkiff skiff){
            skiff.bearing(p);
            // A visible fork on this loan, never a waypoint into an unseen or legacy chunk.
            notices.remove(p);
            if(!forkNotices.contains(skiff)&&FenWatch.southbound(level,p,skiff)){
                forkNotices.add(skiff);
                tell(p,"fen_fork");
            }
            return;
        }
        var slip=HarbourSlip.approach(p.getBlockX(),p.getBlockZ());
        if(slip==null){notices.remove(p);return;}
        if(notices.get(p)==slip||p.isPassenger()||!p.isAlive()||p.isSpectator()||!p.onGround()||
                p.getY()<64.4||p.getY()>67||!level.isPositionEntityTicking(slip.post())||!slip.intact(level))return;
        if(slip==HarbourSlip.ISLAND&&needsCharts(p))tell(p,"shore");
        if(slip==HarbourSlip.EAST)tell(p,"east_look");
        p.displayClientMessage(Component.translatable("journey.crownatlas.skiff.harbour_empty"),true);
        notices.put(p,slip);
    }

    private static void leaving(PlayerEvent.PlayerLoggedOutEvent event){
        notices.remove(event.getEntity());towerNotices.remove(event.getEntity());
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

    static boolean reachable(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        var shape=level.getBlockState(pos).getShape(level,pos);
        if(shape.isEmpty())return false;
        var hit=level.clip(new ClipContext(player.getEyePosition(),Vec3.atLowerCornerOf(pos).add(shape.bounds().getCenter()),
                ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.BLOCK&&pos.equals(hit.getBlockPos());
    }

    private static boolean needsCharts(ServerPlayer p){
        var owned=VoyageBook.get(p.serverLevel()).charts(p.getUUID());
        var west=Inland.ports[0];var south=Inland.ports[3];
        return !owned.bought(RoadCharts.centre(west.x(),west.z()))||!owned.bought(RoadCharts.centre(south.x(),south.z()));
    }

    private static boolean marker(ServerLevel level){
        return level.isPositionEntityTicking(LOOK)&&level.getBlockState(LOOK).is(WAXED_CUT_COPPER)&&
                level.getBlockState(LOOK.below()).is(CHISELED_STONE_BRICKS)&&
                level.getBlockState(LOOK.below(2)).is(STRIPPED_DARK_OAK_LOG);
    }

    private static void copy(PlayerInteractEvent.RightClickBlock event,ServerPlayer p){
        var level=p.serverLevel();
        if(event.getLevel()!=level||level.dimension()!=Level.OVERWORLD||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                p.getEyePosition().distanceToSqr(Vec3.atCenterOf(LOOK))>25||!marker(level))return;
        event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
        if(event.getHand()!=InteractionHand.MAIN_HAND||!p.isAlive()||p.isSpectator()||
                p.isPassenger()||p.isVehicle()||p.isSleeping()||p.isShiftKeyDown()||
                !p.onGround()||!p.getMainHandItem().isEmpty()||!reachable(p,LOOK))return;
        int n=VoyageBook.get(level).copyIsleCharts(p.getUUID());
        if(n<0)return;
        towerNotices.add(p);
        if(n==0){tell(p,"already");return;}
        SurveyWalk.updateSheets(p);
        p.displayClientMessage(Component.translatable("journey.crownatlas.skiff."+(n==1?"one":"copied"),
                Component.keybind("chart.crownatlas.key")),false);
    }

    private static void borrow(PlayerInteractEvent.RightClickBlock event){
        var pos=event.getPos();
        var d=pos.getZ()<0?WEST:EAST;
        if(!(event.getEntity() instanceof ServerPlayer player))return;
        if(CapeBeacon.target(pos)){CapeBeacon.copy(event,player);return;}
        if(EastQuay.TABLE.equals(pos)){EastQuay.copy(event,player);return;}
        if(ShoalTrail.SIGNAL.equals(pos)){ShoalSignal.signal(event,player);return;}
        if(pos.equals(LOOK)){copy(event,player);return;}
        var lake=HarbourSlip.target(pos);
        if(lake==null&&!target(d,pos))return;
        var berth=lake==null?d.berth():lake.berth();
        var level=player.serverLevel();
        if(event.getLevel()!=level||level.dimension()!=Level.OVERWORLD||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))>25||
                !level.isPositionEntityTicking(pos)||!level.isPositionEntityTicking(berth))return;
        // Never query an unloaded neighbour through the ray or a collision probe.
        var pole=lake==null?d.post():lake.post();
        for(int x=(pole.getX()-6)>>4;x<=((pole.getX()+6)>>4);x++)
            for(int z=(pole.getZ()-6)>>4;z<=((pole.getZ()+6)>>4);z++)
                if(!level.getChunkSource().hasChunk(x,z))return;
        if(lake!=null){
            if(!lake.intact(level))return;
        }else if(!level.getBlockState(pole).is(WAXED_WEATHERED_CUT_COPPER)||
                !level.getBlockState(pole.above()).is(STRIPPED_DARK_OAK_LOG)||
                !level.getBlockState(pole.above(2)).is(LANTERN)||
                pos.getX()!=d.lip()&&!level.getBlockState(pos).is(SPRUCE_WALL_SIGN))return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if(event.getHand()!=InteractionHand.MAIN_HAND||!player.isAlive()||player.isSpectator()||
                player.isPassenger()||player.isVehicle()||player.isSleeping()||player.isShiftKeyDown()||
                !reachable(player,pos))return;
        int x=player.getBlockX(),z=player.getBlockZ();
        if(!player.getMainHandItem().isEmpty()||!player.onGround()||Math.abs(player.getY()-64.5)>.05||
                !(lake==null?d.board(x,z):lake.board(level,x,z))||
                player.position().distanceToSqr(Vec3.atBottomCenterOf(berth))>10){
            tell(player,lake==null?"empty":"harbour_empty");return;
        }
        float heading=lake==null?(d==WEST?-63f:114f):lake.heading();
        if(!launch(player,level,berth,heading,lake!=null)){tell(player,"occupied");return;}
        tell(player,lake==null?(d==WEST?"west":"east"):lake.hint());
    }

    static boolean openWater(ServerLevel level,BlockPos berth){
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            var at=berth.offset(x,0,z);
            if(!level.getBlockState(at.below()).is(WATER)||!level.getBlockState(at.below(2)).is(WATER)
                    ||!level.getBlockState(at).isAir()||!level.getBlockState(at.above()).isAir()
                    ||!level.getBlockState(at.above(2)).isAir())return false;
        }
        return true;
    }

    private static boolean launch(ServerPlayer player,ServerLevel level,BlockPos berth,float heading,boolean harbour){
        if(!openWater(level,berth))return false;
        if(harbour&&!level.getEntities(player,new AABB(berth).inflate(1,0,1).expandTowards(0,2,0),
                entity->!entity.isSpectator()).isEmpty())return false;
        var boat=TYPE.get().create(level);
        if(boat==null)return false;
        if(harbour)boat.setCustomName(Component.translatable("entity.crownatlas.harbour_skiff"));
        return boat.embark(player,berth,heading);
    }
}
