package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.crownatlas.AtlasSmoke.*;

/** Optional black-box check. Forge item/block IDs and the native rider save
 * are the contract. No furniture classes on the compilation or base runtime path. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeOakSeat implements AtlasSmokeRegional {
    private static final ResourceLocation CHAIR=ResourceLocation.tryParse("another_furniture:oak_chair");
    private static final ResourceLocation SEAT=ResourceLocation.tryParse("another_furniture:seat");
    private static final BlockPos BAY=new BlockPos(-16,83,45);
    private static final AABB ROOM=new AABB(-27,82,41,-12,88,54);
    private static volatile WeakReference<AtlasSmokeOakSeat> active=new WeakReference<>(null);
    private enum Step { BUY,CHARTER,PLACE,LOOK,SIT,VIEW,SAVE,BACK,RISE,AISLE,BREAK,PICK,
                        RETURN,DOOR,EAST,ROAD,TRY,CLEAR,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeHouse purchase;
    private final UUID owner;
    private final Item item;
    private final Block chair;
    private final BlockPos road;
    private final BlockState base;
    private final List<String> shots;
    private volatile Step step=Step.BUY;
    private volatile boolean supplied,enabled,occupied,back,clear,bag,empty;
    private volatile int placed,broken,denied;
    private volatile UUID seat;
    private volatile String fault;
    private int age,finish,photos=4,original;
    private boolean restored;
    private CameraType previous;

    AtlasSmokeOakSeat(ServerPlayer p,Path save,String scratch,long seed){
        purchase=new AtlasSmokeHouse(p,save,scratch,seed);
        owner=p.getUUID();
        var mod=ModList.get().getModContainerById("another_furniture");
        check(mod.isPresent()&&"1.20.1-3.0.4".equals(mod.get().getModInfo().getVersion().toString())&&
                ForgeRegistries.ITEMS.containsKey(CHAIR)&&ForgeRegistries.BLOCKS.containsKey(CHAIR)&&
                ForgeRegistries.ENTITY_TYPES.containsKey(SEAT),"regional_oak_seat requires optional Another Furniture Forge 3.0.4");
        item=ForgeRegistries.ITEMS.getValue(CHAIR);chair=ForgeRegistries.BLOCKS.getValue(CHAIR);
        check(item instanceof BlockItem b&&b.getBlock()==chair&&!p.hasPermissions(2)&&
                !LandCharter.enabled(p.serverLevel()),"unexpected registry or charter");
        road=AtlasSmokeCharter.pavement(p);base=p.level().getBlockState(road);
        shots=Stream.concat(purchase.frames().stream().limit(4),
                Stream.of("place","sit","rejoin","clear","road").map(s->"regional_oak_"+s)).toList();
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return shots;}
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void place(BlockEvent.EntityPlaceEvent e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!p.getUUID().equals(a.owner))return;
        if(e instanceof BlockEvent.EntityMultiPlaceEvent||!e.getPlacedBlock().is(a.chair)||!LandCharter.enabled(p.serverLevel()))
            a.fault="unexpected furniture writes";
        if(BAY.equals(e.getPos())&&!e.isCanceled()){
            a.placed++;log("OAK_PLACED at="+e.getPos()+" charter=true");
        }else if(a.road.above().equals(e.getPos())&&e.isCanceled()){
            a.denied++;log("OAK_DENIED at="+e.getPos()+" charter=true");
        }
        else a.fault="wrong chair permit "+e.getPos()+" cancelled="+e.isCanceled();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void mine(BlockEvent.BreakEvent e){
        var a=active.get();
        if(a==null||!(e.getPlayer() instanceof ServerPlayer p)||!p.getUUID().equals(a.owner))return;
        if(e.isCanceled()||!BAY.equals(e.getPos())||!e.getState().is(a.chair)||p.isPassenger())
            a.fault="bad chair removal";
        a.broken++;log("OAK_BROKEN at="+e.getPos()+" mounted=false");
    }
    private static boolean nativeSeat(Entity e){
        return e!=null&&SEAT.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
    }
    private static int seats(Player p){
        return p.level().getEntities((Entity)null,ROOM,AtlasSmokeOakSeat::nativeSeat).size();
    }
    boolean riding(Player p){
        if(p==null)return false;
        var v=p.getVehicle();
        return nativeSeat(v)&&BAY.equals(v.blockPosition())&&v.getUUID().equals(seat)&&
                v.getPassengers().size()==1&&v.getFirstPassenger()==p&&seats(p)==1;
    }
    void disk(CompoundTag player){
        var root=player.getCompound("RootVehicle");var e=root.getCompound("Entity");
        var at=e.getList("Pos",Tag.TAG_DOUBLE);
        check(player.getFloat("Health")==20&&SEAT.toString().equals(e.getString("id"))&&
                e.getUUID("UUID").equals(seat)&&root.getUUID("Attach").equals(seat)&&at.size()==3&&
                BAY.equals(BlockPos.containing(at.getDouble(0),at.getDouble(1),at.getDouble(2)))&&
                e.getList("Passengers",Tag.TAG_COMPOUND).isEmpty(),"native chair rider lost "+root);
        log("OAK_DISK seat="+seat+" attach=true chairItems=0 hp=20");
    }
    private void provide(ServerPlayer p){
        purchase.certifyBay(p,false);
        check(!supplied&&p.isAlive()&&p.getHealth()==20&&p.onGround()&&p.getInventory().isEmpty()&&
                p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty()&&
                p.distanceToSqr(-15.5,83,47.5)<.25&&p.level().isEmptyBlock(BAY)&&seats(p)==0,
                "unsafe local chair fixture");
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
        p.inventoryMenu.broadcastChanges();
        log("OAK_FIXTURE localQA=true version=1.20.1-3.0.4 item="+CHAIR+" count=1 owner="+owner);
        supplied=true;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        if(step==Step.BUY){
            purchase.sample(p);
            if(purchase.atBay()&&!supplied)provide(p);
            return;
        }
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(fault==null&&owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==20&&!p.isInWall()&&
                !p.hasPermissions(2)&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.containerMenu==p.inventoryMenu&&
                p.inventoryMenu.getCarried().isEmpty()&&b.ownsHouse(owner)&&!b.locked()&&b.coins(owner)==0&&
                l.getBlockState(road)==base&&l.isEmptyBlock(road.above()),"changed health, title, purse or street "+fault);
        enabled=LandCharter.enabled(l);
        int count=0;
        for(var pos:BlockPos.betweenClosed(-18,83,44,-15,85,50))if(l.getBlockState(pos).is(chair))count++;
        int drops=l.getEntitiesOfClass(ItemEntity.class,ROOM,e->e.isAlive()&&e.getItem().is(item))
                .stream().mapToInt(e->e.getItem().getCount()).sum();
        int held=p.getInventory().countItem(item);
        check(count==placed-broken&&count+held+drops==1&&(count==0||l.getBlockState(BAY).is(chair))&&
                placed<=1&&broken<=1&&denied<=1&&seats(p)<=1,"lost/duplicate chair "+count+"/"+held+"/"+drops);
        bag=held==1;
        if(p.isPassenger()){
            if(seat==null){
                check(step==Step.SIT||step==Step.VIEW,"premature seating");
                seat=p.getVehicle().getUUID();original=p.getVehicle().getId();
                log("OAK_SIT seat="+seat+" entities=1 hp=20 silver=0");
            }
            check(count==1&&riding(p)&&p.getInventory().isEmpty(),"rider or chair changed");
            occupied=true;
            if(step==Step.BACK&&!back&&l.isPositionEntityTicking(HouseSite.sign())){
                purchase.certifyBay(p,true);
                check(enabled&&original!=p.getVehicle().getId(),"stale rider");
                log("OAK_REJOIN seat="+seat+" entities=1 hp=20 silver=0");
                back=true;
            }
        }else if(occupied&&seats(p)==0){
            check(back&&step.ordinal()>=Step.RISE.ordinal(),"unexpected dismount");
            occupied=false;clear=true;
            log("OAK_RISE seat="+seat+" entities=0 hp=20 silver=0");
        }
        empty=clear&&count==0&&bag&&drops==0&&seats(p)==0;
    }

    private void next(){
        step=Step.values()[step.ordinal()+1];age=0;
    }
    private void shot(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!photo.test(mc,shots.get(photos)))return;
        if(previous!=null){mc.options.setCameraType(previous);previous=null;}
        photos++;next();
    }
    private void placeOn(Minecraft mc,BlockPos floor){
        var p=mc.player;
        if(!enabled||!bag||!p.onGround()||p.isShiftKeyDown()||!p.getMainHandItem().is(item))return;
        if(walk.face(mc,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5)&&mc.hitResult instanceof BlockHitResult hit&&
                hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(floor)&&hit.getDirection()==Direction.UP){
            check(mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit).consumesAction(),"cannot try chair placement");
            next();
        }
    }
    private boolean target(Minecraft mc){
        return mc.player.onGround()&&mc.player.getInventory().isEmpty()&&mc.level.getBlockState(BAY).is(chair)&&
                walk.face(mc,-15.5,83.34,45.5)&&mc.hitResult instanceof BlockHitResult hit&&
                hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(BAY);
    }
    private void remove(Minecraft mc){
        if(mc.level.isEmptyBlock(BAY)){
            check(finish<0,"early chair break");next();return;
        }
        if(!target(mc)){check(finish<=0,"lost target while mining");return;}
        var face=((BlockHitResult)mc.hitResult).getDirection();
        if(finish==0){
            float speed=mc.level.getBlockState(BAY).getDestroyProgress(mc.player,mc.level,BAY);
            check(speed>0&&speed<1&&mc.player.distanceToSqr(Vec3.atCenterOf(BAY))<16,"invalid chair or reach");
            finish=age+(int)Math.ceil(1.0/speed)+2;
            mc.player.connection.send(new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK,BAY,face));
        }else if(finish>0&&age>=finish){
            mc.player.connection.send(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK,BAY,face));
            finish=-1;
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.BUY){
            if(!purchase.atBay())purchase.drive(mc,photo);
            else if(supplied)next();
            return false;
        }
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        if(step==Step.SAVE){
            if(purchase.seatedReopen(mc,this)){restored=true;next();}
            return false;
        }
        check(++age<440,"oak timeout "+step+" held="+bag+" counts="+placed+"/"+broken+"/"+denied);
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null||mc.screen!=null)return false;
        if(age%120==0)log("SEAT_WAIT phase="+step+" feet="+p.position()+" hit="+mc.hitResult+" item="+
                p.getMainHandItem()+" vehicle="+p.getVehicle()+" enabled="+enabled+" occupied="+occupied);
        switch(step){
            case CHARTER->{if(bag&&p.getMainHandItem().is(item)){p.connection.sendCommand("landcharter on");next();}}
            case PLACE->placeOn(mc,BAY.below());
            case LOOK->{if(age>=12&&placed==1&&target(mc))shot(mc,photo);}
            case SIT->{
                if(!p.isShiftKeyDown()&&target(mc)){
                    check(mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult)
                            .consumesAction(),"native chair use ignored");
                    next();
                }
            }
            case VIEW,BACK->{
                if(!occupied||!riding(p)||step==Step.BACK&&!back)return false;
                if(previous==null){
                    previous=mc.options.getCameraType();mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    age=0;
                }
                if(walk.face(mc,step==Step.VIEW?-13.8:-17.2,85.8,51.5)&&age>=12)shot(mc,photo);
            }
            case RISE->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(clear&&seats(p)==0&&p.onGround())next();
            }
            case AISLE->{if(walk.go(mc,-15.5,47.5,.25)&&p.onGround())next();}
            case BREAK->remove(mc);
            case PICK->{
                if(walk.go(mc,-15.5,45.5,.26)&&empty&&p.getInventory().countItem(item)==1&&seats(p)==0)next();
            }
            case RETURN->{
                if(walk.go(mc,-15.5,47.5,.25)&&p.onGround()&&mc.level.isEmptyBlock(BAY)&&
                        walk.face(mc,-15.5,83,45.5)&&empty)shot(mc,photo);
            }
            case DOOR->{
                var d=HouseSite.door();var box=mc.level.getBlockState(d).getShape(mc.level,d).bounds();
                double z=box.getCenter().z<.5?47.6:47.4;
                if(walk.go(mc,-10.15,z,.26))next();
            }
            case EAST->{if(walk.go(mc,.5,47.5,.25))next();}
            case ROAD->{if(walk.go(mc,.5,64.5,.25)&&p.onGround())next();}
            case TRY->{if(age>6)placeOn(mc,road);}
            case CLEAR->{
                if(age>=14&&denied==1&&empty&&p.getMainHandItem().is(item)&&p.getInventory().countItem(item)==1&&
                        mc.level.isEmptyBlock(road.above())&&mc.level.getBlockState(road)==base&&seats(p)==0)shot(mc,photo);
            }
            case DONE->{return age>=6;}
            default->throw new IllegalStateException("unexpected furniture phase "+step);
        }
        if(mc.options.keyUp.isDown()&&p.horizontalCollision&&p.onGround())mc.options.keyJump.setDown(true);
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();var l=p.serverLevel();var b=VoyageBook.get(l);
        check(fault==null&&step==Step.DONE&&photos==shots.size()&&supplied&&enabled&&restored&&back&&
                empty&&clear&&!occupied&&placed==1&&broken==1&&denied==1&&seat!=null&&l.getEntity(seat)==null&&
                p.isAlive()&&!p.isPassenger()&&p.getHealth()==20&&seats(p)==0&&p.getInventory().countItem(item)==1&&
                p.getMainHandItem().is(item)&&l.isEmptyBlock(BAY)&&l.getBlockState(road)==base&&l.isEmptyBlock(road.above())&&
                owner.equals(p.getUUID())&&!b.locked()&&b.coins(owner)==0&&b.ownsHouse(owner)&&
                HouseSite.present(l)&&LandCharter.enabled(l),"missing chair evidence "+step+" "+fault);
        log("REGIONAL_OAK_OK owner="+owner+" seat="+seat+" localQA=24 fixture=1 placed=1 broken=1 denied=1 "+
                "chair=1 seats=0 balance=0 hp=20 charter=true seatedSave=true");
    }
}
