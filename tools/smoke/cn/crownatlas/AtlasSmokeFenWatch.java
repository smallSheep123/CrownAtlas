package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.HarbourSlip.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** No boat, position, time or inventory writes. Ordinary post use, paddle
 * keys, container clicks, a real save and the native spyglass action. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFenWatch implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_watch_loan","regional_watch_fork","regional_watch_west",
            "regional_watch_steps","regional_watch_cask","regional_watch_scope","regional_watch_empty",
            "regional_watch_post","regional_watch_east","regional_watch_hut","regional_watch_dry");
    private static final double[][] ROAD={{746.5,38.5},{726.5,38.5},{628.5,38.5},{607.5,40.5},
            {589.5,43.5},{570.5,48.5},{556.5,52.5},{547.5,54.5},{547.5,72.5}};
    // Aim just inside each turn to shed lateral drift before the stone piers.
    private static final double[][] IN={{558.5,72.5},{561.5,85.5},{561.5,175.5},{562.5,211.5},{554.5,235.5},
            {534.5,267.5},{522.5,292.5},{520.5,318.5},{514.5,342.5},{513.5,360.5}};
    private static final double[][] OUT={{513.5,360.5},{515.5,338.5},{528.5,316.5},{531.5,294.5},
            {544.5,278.5},{566.5,272.5},{586.5,270.5},{610.5,282.5}};
    private static final double[][] TOWER={{513.5,360.5},{514.54,360.5}},HUT_LIP={{610.5,282.5},{610.5,283.54}};
    private static final BlockPos TOP=new BlockPos(526,74,305);
    private enum Step { ROAD,LIP,USE,BOARD,ROW,DOCK,LEAVE,CLIMB,CASK,OPEN,TAKE,SAVE,MASK,LOOK,SCOPE,PIN,CHECK,EMPTY,END }
    private static volatile AtlasSmokeFenWatch active;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeHarbourSkiff.Rudder rudder=new AtlasSmokeHarbourSkiff.Rudder();
    private final UUID[] loans=new UUID[2];
    private volatile Step step=Step.ROAD;
    private volatile int boarded,landed,arches,hints,directions;
    private volatile boolean taken,scoped;
    private int age,point,shot,strokes;
    private double walked,metres;
    private Vec3 previous,hull;
    private boolean writing,back;
    private AtlasSmokeFreeMarchSave reload;
    private final AtlasSmokeFenSignal signal;

    AtlasSmokeFenWatch(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeFenWatch(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeFenSignal signal){
        this.signal=signal;
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();
        check(p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==6,"wrong watch start");
        active=this;
    }
    @SubscribeEvent public static void onChat(ClientChatReceivedEvent.System e){
        var t=active;
        if(t==null||!(e.getMessage().getContents() instanceof TranslatableContents text))return;
        if(text.getKey().equals("journey.crownatlas.skiff.fen_fork"))t.hints++;
        if(text.getKey().equals("journey.crownatlas.skiff.fen_watch"))t.directions++;
        if(t.signal!=null)t.signal.message(text);
    }
    @Override public List<String> frames(){return signal==null?SHOTS:signal.frames(SHOTS);}
    private static boolean one(ItemStack s){return s.is(Items.SPYGLASS)&&s.getCount()==1;}
    private static boolean held(ServerPlayer p){
        var bag=p.getInventory();
        if(!one(bag.getItem(0)))return false;
        for(int i=1;i<bag.getContainerSize();i++)if(!bag.getItem(i).isEmpty())return false;
        return true;
    }
    static void supplies(ServerPlayer p){
        var l=p.serverLevel();
        check(held(p)&&p.position().distanceToSqr(524.5,68,360.5)<.6&&
                l.getBlockEntity(FenWatch.CASK) instanceof BarrelBlockEntity cask&&cask.isEmpty()&&
                CreekLanding.protects(l,FenWatch.CASK,List.of())&&WATCH.intact(l),"missing scope or refilled tower");
    }
    static void disk(CompoundTag p){
        var items=p.getList("Inventory",Tag.TAG_COMPOUND);
        var first=items.getCompound(0);
        check(items.size()==1&&first.getByte("Slot")==0&&one(ItemStack.of(first)),"wrong saved scope");
    }
    private void row(ServerPlayer p,BridgeSkiff boat){
        var l=p.serverLevel();var at=boat.position();
        check(boat.getFirstPassenger()==p&&boat.getPassengers().size()==1&&!boat.shouldBeSaved()&&
                boat.getPickResult().isEmpty()&&abs(at.y-64)<1.1,"invalid loan "+at);
        if(boarded==landed){
            var d=boarded==0?FEN:WATCH;
            check(boarded<2&&previous.distanceToSqr(d.x()+.5,64.5,d.z()+.5)<.5&&p.getMainHandItem().isEmpty()&&
                    at.distanceToSqr(Vec3.atBottomCenterOf(d.berth()))<.8&&d.intact(l)&&
                    CreekLanding.protects(l,d.post(),List.of())&&CreekLanding.protects(l,d.berth().below(),List.of()),
                    "wrong loan "+at);
            check(boarded==0?walked>205:scoped&&held(p)&&!boat.getUUID().equals(loans[0])&&
                    l.getEntity(loans[0])==null,"lost scope or ghost boat");
            loans[boarded++]=boat.getUUID();
            log("WATCH_BOARD leg="+boarded+" dry=true silver=6 feet="+at);
        }else{
            double d=at.subtract(hull).horizontalDistance();
            check(d<1.65&&boat.getUUID().equals(loans[boarded-1]),"jump or loan replacement "+at);
            metres+=d;
            if(boarded==1?hull.z<305.5&&at.z>=305.5:hull.z>305.5&&at.z<=305.5){
                int x=boarded==1?520:531;
                var here=new BlockPos(boat.getBlockX(),63,305);
                check(++arches==boarded&&abs(at.x-x-.5)<3.3&&l.getFluidState(here).isSource()&&
                        l.getFluidState(here.below()).isEmpty()&&l.getBlockState(TOP).is(YELLOW_WOOL)&&
                        l.getBlockState(new BlockPos(x,67,305)).is(LANTERN)&&!boat.horizontalCollision,
                        "missed shallow arch "+at);
                log("WATCH_ARCH opening="+(boarded==1?"west":"east")+" depth=1 feet="+at);
            }
        }
        if(boat.getPaddleState(0)&&boat.getPaddleState(1))strokes++;
        hull=at;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var at=p.position();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.isAlive()&&!p.isUnderWater()&&!p.isInWall()&&l.getGameTime()==l.getDayTime()&&
                VoyageBook.get(l).coins(owner)==6,"unsafe watch trip "+at);
        if(p.getVehicle() instanceof BridgeSkiff boat)row(p,boat);
        else if(boarded>landed){
            var d=boarded==1?WATCH:HUT;
            check(arches==boarded&&!p.isPassenger()&&!p.isInWater()&&abs(at.y-64.5)<.1&&
                    d.board(l,p.getBlockX(),p.getBlockZ())&&hull.distanceToSqr(at)<3.1,"missed landing "+at);
            log("WATCH_LAND leg="+(++landed)+" dry=true feet="+at);
        }else{
            double d=at.subtract(previous).horizontalDistance();
            check(d<1.5&&!p.isPassenger(),"unexpected displacement "+at);
            walked+=d;
            if(!taken&&step==Step.TAKE&&held(p)){
                supplies(p);taken=true;
                log("WATCH_TAKE spyglass=1 empty=true protected=true feet="+at);
            }
            if(!scoped&&step==Step.SCOPE&&p.isScoping()&&p.getLookAngle().dot(
                    Vec3.atCenterOf(TOP).subtract(p.getEyePosition()).normalize())>.999&&
                    l.getBlockState(TOP).is(YELLOW_WOOL)&&StoneFerry.reachable(p,TOP)){
                supplies(p);scoped=true;
                log("WATCH_SCOPE item=spyglass visible=true tower=true feet="+at);
            }
        }
        if(signal!=null)signal.sample(p);
        previous=at;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        if(signal!=null)signal.verify(p);
        check(boarded==2&&landed==2&&arches==2&&hints==1&&directions==1&&scoped&&taken&&
                p.onGround()&&!p.isInWater()&&!p.isPassenger()&&held(p)&&strokes>760&&
                metres>446&&metres<500&&walked>219&&HUT.intact(p.serverLevel())&&
                p.serverLevel().getEntity(loans[1])==null&&VoyageBook.get(p.serverLevel()).coins(owner)==6,
                "incomplete watch crossing "+walked+" "+metres+" "+strokes+" hints="+hints+" directions="+directions);
        log("REGIONAL_WATCH_OK west=1 east=1 hints=1 reload=true spyglass=1 empty=true use=true dry=2"+
                " silver=6 ghost=false fixture=false walked="+walked+" metres="+metres+" strokes="+strokes);
    }
    private void set(Step s){step=s;age=point=0;}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.265);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean ready){
        if(!writing&&!ready)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean aim(Minecraft mc,BlockPos pos){
        return walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&age>12&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos);
    }
    private void use(Minecraft mc){
        check(mc.player.getMainHandItem().isEmpty()&&mc.player.onGround(),"occupied hand");
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    private void sail(Minecraft mc,BiPredicate<Minecraft,String> write){
        check(mc.player.getVehicle() instanceof BridgeSkiff,"lost skiff");
        var b=(BridgeSkiff)mc.player.getVehicle();
        if(shot==1)photo(mc,write,hints==1&&b.getZ()>199);
        else if(shot==2)photo(mc,write,b.getZ()>282);
        else if(shot==3)photo(mc,write,b.getZ()>330);
        else if(shot==8)photo(mc,write,b.getZ()<329&&directions==1);
        else if(shot==9)photo(mc,write,b.getX()>584);
        boolean dock=step==Step.DOCK;
        var route=dock?(back?HUT_LIP:TOWER):(back?OUT:IN);
        if(!rudder.row(mc,b,route,!dock&&age==2,dock))return;
        check(shot==(back?10:4),"missing branch view "+shot+" hints="+hints+" directions="+directions);
        if(!dock){rudder.start(b);set(Step.DOCK);return;}
        var d=back?HUT:WATCH;
        int u=(b.getBlockX()-d.x())*d.ux()+(b.getBlockZ()-d.z())*d.uz();
        check(abs(u)<=1&&b.position().distanceToSqr(d.x()+.5+u*d.ux(),64.5,d.z()+.5+u*d.uz())<2.9,"too far "+b.position());
        set(Step.LEAVE);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))set(signal==null?Step.LOOK:Step.MASK);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);
        if(++age%240==0)log("WATCH_WAIT step="+step+" point="+point+" feet="+p.position()+" shot="+shot+" hit="+mc.hitResult);
        check(age<(step==Step.ROAD||step==Step.ROW?1850:440),"watch timeout "+step+" feet="+p.position()+" shot="+shot);
        switch(step){
            case ROAD->{if(go(mc,ROAD[point][0],ROAD[point][1])&&++point==ROAD.length)set(Step.LIP);}
            case LIP->{
                var d=back?WATCH:FEN;
                if(go(mc,d.x()+.5,d.z()+.5))set(Step.USE);
            }
            case USE->{
                var post=(back?WATCH:FEN).post().above();
                if(photo(mc,write,aim(mc,post)&&age>=18)){
                    check(aim(mc,post),"lost post");use(mc);set(Step.BOARD);
                }
            }
            case BOARD->{
                if(p.getVehicle() instanceof BridgeSkiff b&&boarded==(back?2:1)&&age>9){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    rudder.start(b);set(Step.ROW);
                }
            }
            case ROW,DOCK->sail(mc,write);
            case LEAVE->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&landed==(back?2:1)){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    set(back?Step.END:Step.CLIMB);
                }
            }
            case CLIMB->{if(go(mc,524.5,360.5))set(Step.CASK);}
            case CASK,CHECK->{
                if(aim(mc,FenWatch.CASK)){use(mc);set(step==Step.CASK?Step.OPEN:Step.EMPTY);}
            }
            case OPEN,EMPTY->{
                if(!(mc.screen instanceof ContainerScreen screen)||age<9)break;
                var menu=screen.getMenu();
                check(menu.getRowCount()==3&&menu.getCarried().isEmpty(),"wrong container");
                for(int i=step==Step.OPEN?1:0;i<27;i++)check(!menu.getSlot(i).hasItem(),"extra stock");
                if(!photo(mc,write,true))break;
                if(step==Step.EMPTY){
                    screen.onClose();back=true;
                    log("WATCH_EMPTY verified=true spyglass=1");
                    set(Step.LIP);
                }else{
                    check(one(menu.getSlot(0).getItem()),"no spyglass");
                    set(Step.TAKE);
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.SWAP,p);
                }
            }
            case TAKE->{
                if(taken&&mc.screen instanceof ContainerScreen screen&&age>7){
                    check(one(p.getInventory().getItem(0)),"client lost spyglass");
                    screen.onClose();reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.FEN_WATCH);
                    set(Step.SAVE);
                }
            }
            case MASK->{if(signal.mask(mc,write))set(Step.LOOK);}
            case LOOK->{
                p.getInventory().selected=0;
                if(walk.face(mc,526.5,74.5,305.5)&&age>24){
                    check(one(p.getMainHandItem()),"not holding scope after login");
                    mc.options.keyUse.setDown(true);mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);set(Step.SCOPE);
                }
            }
            case SCOPE->{
                mc.options.keyUse.setDown(true);
                if(photo(mc,write,scoped&&p.isScoping()&&age>16&&(signal==null||signal.reading(mc)))){
                    mc.options.keyUse.setDown(false);mc.gameMode.releaseUsingItem(p);
                    if(signal==null){p.getInventory().selected=1;set(Step.CHECK);}
                    else set(Step.PIN);
                }
            }
            case PIN->{if(signal.pin(mc,write)){p.getInventory().selected=1;set(Step.CHECK);}}
            case END->{
                if(photo(mc,write,walk.face(mc,611.5,70,292.5)&&age>24))return true;
            }
        }
        return false;
    }
}
