package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.QuarryPit.*;

/** New Copper save. Walk the entire trip. Two independent native saves cover
 * an incomplete slide, then the empty cask and a worn vanilla iron helmet. */
final class AtlasSmokeQuarry implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_quarry_road","regional_quarry_gate","regional_quarry_cart",
            "regional_quarry_return","regional_quarry_open","regional_quarry_helm","regional_quarry_empty","regional_quarry_north");
    private static final double[][] ROAD={{12047.5,11054.5},{12055.5,11087.5},{12061.5,11104.5},
            {12069.5,11128.5},{12074.5,11144.5}};
    private static final BlockPos DOOR=new BlockPos(X+3,Y+1,Z+6);
    private enum Step { ROAD,LOOK,DESCEND,GATE,DENIED,AISLE,PUSH,WAIT,SAVE,STOCK,OPEN,TAKE,WEAR,
        RECHECK,EMPTY,EXIT,NORTH }
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.ROAD;
    private volatile boolean ready,closed,taken,worn,north;
    private volatile int pushes;
    private int point,age,shot,joins,pending;
    private boolean writing;
    private double metres;
    private Vec3 previous;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeQuarry(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();
        check(p.getPersistentData().getBoolean(FirstStop.COPPER.seen())&&p.blockPosition().equals(FirstStop.COPPER.feet())&&
                p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==6,"not a clean Copper start");
    }
    @Override public List<String> frames(){return SHOTS;}
    private static boolean helm(ItemStack item){
        return item.is(Items.IRON_HELMET)&&item.getCount()==1&&!item.isDamaged()&&RoadLoadItems.stack(item)==2500;
    }
    private static boolean only(ServerPlayer p,int slot){
        var bag=p.getInventory();
        for(int i=0;i<bag.getContainerSize();i++)if(i==slot?!helm(bag.getItem(i)):!bag.getItem(i).isEmpty())return false;
        return true;
    }
    private static boolean stock(ServerPlayer p,boolean empty){
        if(!(p.serverLevel().getBlockEntity(CASK) instanceof BarrelBlockEntity barrel))return false;
        if(empty)return barrel.isEmpty();
        for(int i=1;i<barrel.getContainerSize();i++)if(!barrel.getItem(i).isEmpty())return false;
        return helm(barrel.getItem(0));
    }
    static void restore(ServerPlayer p,int stage){
        var l=p.serverLevel();
        check(Quarry.generated(l)&&Quarry.stage(l)==stage&&stock(p,stage==LAST)&&
                (stage==1?p.getInventory().isEmpty():only(p,39)&&p.getArmorValue()==2),"changed slide, stock or gear");
    }
    static void disk(CompoundTag p,int stage){
        var items=p.getList("Inventory",Tag.TAG_COMPOUND);
        check(stage==1?items.isEmpty():items.size()==1&&items.getCompound(0).getByte("Slot")==103&&
                helm(ItemStack.of(items.getCompound(0))),"wrong helmet equipment on disk");
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var at=p.position();
        double d=at.subtract(previous).horizontalDistance();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getDayTime()==l.getGameTime()&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWall()&&!p.isUnderWater()&&d<1.5&&VoyageBook.get(l).coins(owner)==6,"unsafe mine walk "+at);
        previous=at;metres+=d;
        if(!ready&&step==Step.LOOK&&p.onGround()){
            check(metres>181&&p.getInventory().isEmpty()&&Quarry.generated(l)&&Quarry.stage(l)==0&&stock(p,false)&&
                    !StoneFerry.reachable(p,CASK),"wrong or exposed quarry");
            ready=true;
            log("QUARRY_FOUND south=true locked=true stock=1 feet="+at);
        }
        if(ready&&!closed&&step==Step.DENIED){
            check(Quarry.stage(l)==0&&StoneFerry.reachable(p,DOOR)&&!StoneFerry.reachable(p,CASK)&&
                    p.containerMenu==p.inventoryMenu&&stock(p,false),"gate bypass");
            closed=true;
            log("QUARRY_GATE blocked=true through=false stock=1");
        }
        if(step==Step.WAIT){
            int actual=Quarry.stage(l);
            if(actual!=pushes){
                check(actual==pushes+1&&behind(pushes,at.x,at.y,at.z)&&p.getInventory().isEmpty()&&stock(p,false),
                        "wrong shove "+actual+" at "+at);
                log("QUARRY_PUSH stage="+actual+" x="+cart(actual).getX()+" open="+(actual==LAST)+" stock=1");
                pushes=actual;
            }
        }
        if(!taken&&step==Step.TAKE&&only(p,0)){
            check(pushes==LAST&&Quarry.stage(l)==LAST&&StoneFerry.reachable(p,CASK)&&stock(p,true),"missing cask");
            taken=true;
            log("QUARRY_TAKE helmet=1 empty=true");
        }
        if(!worn&&step==Step.WEAR&&only(p,39)&&p.getArmorValue()==2){
            worn=true;
            log("QUARRY_WEAR head=true armor=2 grams=2500");
        }
        if(worn&&!north&&(step==Step.EXIT||step==Step.NORTH)&&at.z<Z+.83&&at.y>=82.96&&at.x>X+3&&at.x<X+5){
            north=true;
            log("QUARRY_EXIT north=true feet="+at);
        }
    }
    @Override public void verify(ServerPlayer p){
        restore(p,LAST);
        check(ready&&closed&&taken&&worn&&north&&pushes==LAST&&joins==2&&shot==SHOTS.size()&&p.onGround()&&
                !p.isPassenger()&&p.getZ()<Z+1&&metres>209&&metres<270&&VoyageBook.get(p.serverLevel()).coins(owner)==6,
                "incomplete quarry "+metres+" "+p.position());
        log("REGIONAL_QUARRY_OK reloads=2 pushes=3 helmet=1 empty=true north=true silver=6 fixture=false walked="+metres);
    }
    private void set(Step s){step=s;age=point=0;}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.263);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean can){
        if(!writing&&!can)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean aim(Minecraft mc,BlockPos at){
        return walk.face(mc,at.getX()+.5,at.getY()+.5,at.getZ()+.5)&&age>10&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(at);
    }
    private void use(Minecraft mc,BlockPos at){
        check(aim(mc,at)&&mc.player.getMainHandItem().isEmpty()&&mc.player.onGround(),"bad hand or target "+at);
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    private void pause(Minecraft mc){
        reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,joins==0
                ?AtlasSmokeFreeMarchSave.Stop.QUARRY:AtlasSmokeFreeMarchSave.Stop.QUARRY_HELM);
        set(Step.SAVE);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))set(++joins==1?Step.AISLE:Step.RECHECK);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%240==0)log("QUARRY_WAIT step="+step+" point="+point+" feet="+p.position()+" hit="+mc.hitResult);
        check(age<(step==Step.ROAD?1650:395),"mine timeout "+step+" feet="+p.position()+" shot="+shot+" stage="+pushes);
        switch(step){
            case ROAD->{if(go(mc,ROAD[point][0],ROAD[point][1])&&++point==ROAD.length)set(Step.LOOK);}
            case LOOK->{if(photo(mc,write,walk.face(mc,X+14.5,84.5,Z+8.5)&&ready&&age>20))set(Step.DESCEND);}
            case DESCEND->{if(go(mc,X+3.5,Z+8.5))set(Step.GATE);}
            case GATE->{
                if(photo(mc,write,aim(mc,DOOR)&&age>=16)){
                    use(mc,DOOR);set(Step.DENIED);
                }
            }
            case DENIED->{if(closed&&age>10)set(Step.AISLE);}
            case AISLE->{
                if(pushes==0&&point==0){
                    if(go(mc,X+8.5,Z+8.5))point++;
                }else if(go(mc,cart(pushes).getX()+(pushes==0?1.65:2.5),TRACK+.5))set(Step.PUSH);
            }
            case PUSH->{
                var target=cart(pushes).above();
                boolean at=aim(mc,target)&&age>16;
                if(pushes<2?!photo(mc,write,at):!at)break;
                pending=pushes+1;
                use(mc,target);set(Step.WAIT);
            }
            case WAIT->{
                if(age<11||pushes!=pending||!mc.level.getBlockState(cart(pushes).above()).is(net.minecraft.world.level.block.Blocks.RAW_COPPER_BLOCK))break;
                if(pushes==1&&joins==0)pause(mc);
                else if(pushes==LAST)set(Step.STOCK);
                else set(Step.AISLE);
            }
            case STOCK->{
                if(point==0){if(go(mc,X+3.5,Z+8.5))point++;}
                else if(photo(mc,write,aim(mc,CASK)&&age>25)){
                    use(mc,CASK);set(Step.OPEN);
                }
            }
            case RECHECK->{if(aim(mc,CASK)){use(mc,CASK);set(Step.EMPTY);}}
            case OPEN,EMPTY->{
                if(!(mc.screen instanceof ContainerScreen screen)||age<10)break;
                var menu=screen.getMenu();
                check(menu.getRowCount()==3&&menu.getCarried().isEmpty(),"wrong cask");
                for(int i=step==Step.OPEN?1:0;i<27;i++)check(!menu.getSlot(i).hasItem(),"extra stock");
                if(!photo(mc,write,true))break;
                if(step==Step.EMPTY){
                    check(helm(p.getItemBySlot(EquipmentSlot.HEAD)),"lost headgear");
                    screen.onClose();
                    log("QUARRY_EMPTY second=true helmet=1");
                    set(Step.EXIT);
                }else{
                    check(helm(menu.getSlot(0).getItem()),"no helmet");
                    set(Step.TAKE);
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.SWAP,p);
                }
            }
            case TAKE->{
                if(taken&&mc.screen instanceof ContainerScreen screen&&age>8){
                    check(helm(p.getMainHandItem()),"helmet not held");
                    screen.onClose();set(Step.WEAR);
                }
            }
            case WEAR->{
                if(age==6)mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
                if(worn&&age>15&&helm(p.getItemBySlot(EquipmentSlot.HEAD)))pause(mc);
            }
            case EXIT->{if(go(mc,X+3.5,Z+.5))set(Step.NORTH);}
            case NORTH->{if(photo(mc,write,walk.face(mc,X+8.5,83.5,Z-5.5)&&age>18&&north))return true;}
        }
        return false;
    }
}
