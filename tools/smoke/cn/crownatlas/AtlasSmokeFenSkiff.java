package cn.crownatlas;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CreekLanding.BARREL_AT;
import static cn.crownatlas.HarbourSlip.*;
import static java.lang.Math.*;

/** Fresh Reed Bay survival start. Walk, paddle, take the two ordinary
 * barrel slots, save, cast a real hook, find the old walk and paddle home.
 * No player/boat writes, forced catch, paid fare, clock or waypoint. */
final class AtlasSmokeFenSkiff implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_fen_flag","regional_fen_out","regional_fen_straight",
            "regional_fen_hut","regional_fen_barrel","regional_fen_cast","regional_fen_path","regional_fen_road",
            "regional_fen_empty","regional_fen_return","regional_fen_west","regional_fen_dry");
    private static final double[][] ROAD={{746.5,38.5},{726.5,38.5},{628.5,38.5},{607.5,40.5},
            {589.5,43.5},{570.5,48.5},{556.5,52.5},{547.5,54.5}};
    private static final double[][] LINK={{610.5,297.5},{618.5,307.5},{635.5,331.5},
            {648.5,338.5},{665.5,340.5},{687.5,350.5},{705.5,350.5}};
    private static final double[][] OUT={{558.5,72.5},{561.5,85.5},{561.5,175.5},
            {564.5,235.5},{586.5,270.5},{610.5,282.5}};
    private static final double[][] BACK={{610.5,282.5},{586.5,270.5},{564.5,235.5},
            {561.5,175.5},{561.5,85.5},{558.5,72.5}};
    private static final double[][] SOUTH={{610.5,282.5},{610.5,283.54}},WEST={{558.5,72.5},{557.46,72.5}};

    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final BridgeSkiff[] boats=new BridgeSkiff[2];
    private Vec3 previous,hull;
    private int strokes;
    private double walked,metres;
    private volatile int mounted,landed,crossed;
    private volatile boolean wet,road,taken;

    AtlasSmokeFenSkiff(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();
        check(p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==6,"wrong fen start");
    }
    @Override public List<String> frames(){return SHOTS;}

    private static boolean pair(ItemStack rod,ItemStack cod){
        return rod.is(Items.FISHING_ROD)&&rod.getCount()==1&&cod.is(Items.COOKED_COD)&&cod.getCount()==1;
    }
    private static boolean held(ServerPlayer p){
        var bag=p.getInventory();
        if(!pair(bag.getItem(0),bag.getItem(1)))return false;
        for(int i=2;i<bag.getContainerSize();i++)if(!bag.getItem(i).isEmpty())return false;
        return true;
    }
    static void supplies(ServerPlayer p){
        var l=p.serverLevel();
        check(held(p)&&p.fishing==null&&l.getBlockEntity(BARREL_AT) instanceof BarrelBlockEntity barrel&&
                barrel.isEmpty()&&CreekLanding.protects(l,BARREL_AT,List.of()),"hut barrel refilled, unprotected or missing gear");
    }
    static void disk(CompoundTag player){
        var list=player.getList("Inventory",Tag.TAG_COMPOUND);
        var rod=list.getCompound(0);var fish=list.getCompound(1);
        check(list.size()==2&&rod.getByte("Slot")==0&&fish.getByte("Slot")==1&&pair(ItemStack.of(rod),ItemStack.of(fish)),
                "wrong fen inventory on disk");
    }
    private void afloat(ServerPlayer p,BridgeSkiff boat){
        var l=p.serverLevel();var at=boat.position();
        check(boat.getFirstPassenger()==p&&boat.getPassengers().size()==1&&!boat.shouldBeSaved()&&
                boat.getPickResult().isEmpty()&&abs(at.y-64)<1.1,"wrong fen boat "+at);
        if(mounted==landed){
            var d=mounted==0?FEN:HUT;
            check(mounted<2&&previous.distanceToSqr(d.x()+.5,64.5,d.z()+.5)<.5&&
                    at.distanceToSqr(Vec3.atBottomCenterOf(d.berth()))<.8&&p.getMainHandItem().isEmpty()&&
                    d.intact(l)&&CreekLanding.protects(l,d.post(),List.of())&&
                    CreekLanding.protects(l,d.berth().below(),List.of()),"bad signed landing "+d+" at "+at);
            check(mounted==0?walked>205:road&&wet&&held(p),"missing foot approach");
            if(d==FEN)check(CreekLanding.protects(l,new BlockPos(551,70,58),List.of())&&
                    CreekLanding.protects(l,new BlockPos(553,64,73),List.of()),"unsigned fen entrance");
            boats[mounted++]=boat;
            log("FEN_BOARD leg="+mounted+" charter=true silver=6 walked="+walked+" feet="+at);
        }else{
            double advance=at.subtract(hull).horizontalDistance();
            check(boat==boats[mounted-1]&&advance<1.65,"jump or loan replaced "+hull+" -> "+at);
            metres+=advance;
            if(crossed<mounted&&(mounted==1?hull.z<152.5&&at.z>=152.5:hull.z>152.5&&at.z<=152.5)){
                check(abs(at.x-561.5)<4&&l.getBlockState(new BlockPos(556,66,152)).is(net.minecraft.world.level.block.Blocks.LANTERN),
                        "missed narrow reach "+at);
                log("FEN_CHANNEL leg="+(++crossed)+" feet="+at+" metres="+metres);
            }
        }
        if(boat.getPaddleState(0)&&boat.getPaddleState(1))strokes++;
        hull=at;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var at=p.position();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.isAlive()&&!p.isInWall()&&!p.isUnderWater()&&l.getGameTime()==l.getDayTime()&&
                VoyageBook.get(l).coins(owner)==6,"unsafe fen trip "+at);
        if(p.getVehicle() instanceof BridgeSkiff boat)afloat(p,boat);
        else if(mounted>landed){
            var d=mounted==1?HUT:FEN;
            check(crossed==mounted&&!p.isPassenger()&&d.board(l,p.getBlockX(),p.getBlockZ())&&
                    hull.distanceToSqr(at)<3.1&&abs(at.y-64.5)<.1&&!p.isInWater(),"missed raft at "+at);
            log("FEN_LAND leg="+(++landed)+" dry=true feet="+at);
        }else{
            double moved=at.subtract(previous).horizontalDistance();
            check(moved<1.5&&!p.isPassenger(),"unexpected travel "+at);
            walked+=moved;
            if(!taken&&step==Step.TAKE&&held(p)){supplies(p);taken=true;}
            if(!wet&&p.fishing!=null&&p.fishing.getOwner()==p&&p.fishing.getX()>621&&p.fishing.getY()<64.65&&
                    p.fishing.isInWater()&&l.getFluidState(new BlockPos(p.fishing.getBlockX(),63,p.fishing.getBlockZ())).isSource()){
                wet=true;
                log("FEN_CAST live=true source=true at="+p.fishing.position());
            }
            if(!road&&p.getBlockX()==705&&p.getBlockZ()==350&&p.onGround()){
                var c=Atlas.at(705,350);
                check(CreekLanding.protects(l,new BlockPos(701,70,352),List.of())&&
                        CreekLanding.protects(l,new BlockPos(700,70,352),List.of())&&
                        CreekLanding.protects(l,new BlockPos(699,68,350),List.of()),"unprotected fen junction");
                check(c.road()&&c.span()&&c.route()==Routes.BOARD&&abs(at.y-69)<.1&&!p.isInWater()&&held(p)&&wet,
                        "not on the existing boardwalk "+at);
                road=true;
                log("FEN_LINK old=true held=true feet="+at);
            }
        }
        previous=at;
    }
    @Override public void verify(ServerPlayer p){
        check(mounted==2&&crossed==2&&landed==2&&strokes>750&&metres>445&&metres<500&&walked>441&&
                wet&&road&&taken&&held(p)&&p.fishing==null&&p.onGround()&&!p.isInWater()&&!p.isPassenger()&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"incomplete fen crossing");
        for(var b:boats){
            check(b.isRemoved()&&p.serverLevel().getEntity(b.getUUID())==null,"loan not returned");
            check(p.serverLevel().getEntitiesOfClass(ItemEntity.class,b.getBoundingBox().inflate(2)).isEmpty(),"drop at fen");
        }
        log("REGIONAL_FEN_OK board=2 narrow=2 dry=2 silver=6 rods=1 cod=1 empty=true reload=true cast=true road=true"+
                " ghost=false fixture=false walked="+walked+" metres="+metres+" strokes="+strokes);
    }

    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeHarbourSkiff.Rudder rudder=new AtlasSmokeHarbourSkiff.Rudder();
    private enum Step { ROAD,FLAG,STAIRS,LIP,USE,BOARD,ROW,DOCK,LEAVE,BARREL,OPEN,TAKE,SAVE,
        TURN,EDGE,CAST,BITE,REEL,INSIDE,PATH,LOOK,WALK_BACK,CHECK,EMPTY,HOME }
    private volatile Step step=Step.ROAD;
    private int age,point,shot;
    private boolean writing,back;
    private AtlasSmokeFreeMarchSave reload;
    private void set(Step s){step=s;age=point=0;}
    private boolean go(Minecraft mc,double x,double z){
        boolean arrived=walk.go(mc,x,z,.265);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return arrived&&mc.player.onGround();
    }
    private boolean way(Minecraft mc,double[][] path,boolean reverse){
        var v=path[reverse?path.length-point-1:point];
        return go(mc,v[0],v[1])&&++point==path.length;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean ready){
        if(!writing&&!ready)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean aim(Minecraft mc,BlockPos pos){
        return walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&age>=12&&
                mc.hitResult instanceof BlockHitResult hit&&pos.equals(hit.getBlockPos());
    }
    private void use(Minecraft mc){
        check(mc.player.getMainHandItem().isEmpty()&&mc.player.onGround(),"fen requires empty hand");
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    private void labels(Minecraft mc){
        for(String lang:List.of("zh_cn","en_us")){
            int longest=0;
            try(var input=mc.getResourceManager().openAsReader(ResourceLocation.fromNamespaceAndPath("crownatlas","lang/"+lang+".json"))){
                var json=JsonParser.parseReader(input).getAsJsonObject();
                for(String key:List.of("out","home","loan","steps","road","cache","fork","return")){
                    var line=json.get("journey.crownatlas.creek."+key).getAsString();
                    int pixels=mc.font.width(line);
                    check(!line.isBlank()&&pixels<=90&&(!lang.equals("en_us")||line.length()<=13),"fen sign overflow "+line+" "+pixels);
                    longest=max(longest,pixels);
                }
            }catch(IOException e){throw new UncheckedIOException(e);}
            log("FEN_SIGNS lang="+lang+" rows=8 maxPx="+longest);
        }
    }
    private void barrel(Minecraft mc,BiPredicate<Minecraft,String> write,boolean empty){
        if(!(mc.screen instanceof ContainerScreen screen)||age<9)return;
        var menu=screen.getMenu();
        check(menu.getRowCount()==3&&menu.getCarried().isEmpty(),"wrong fen container");
        for(int i=empty?0:2;i<27;i++)check(!menu.getSlot(i).hasItem(),"unexpected fen slot "+i);
        if(!empty)check(pair(menu.getSlot(0).getItem(),menu.getSlot(1).getItem()),"wrong fen cargo");
        if(!photo(mc,write,true))return;
        if(empty){
            screen.onClose();
            back=true;set(Step.LIP);
        }else{
            set(Step.TAKE);
            for(int i=0;i<2;i++)mc.gameMode.handleInventoryMouseClick(menu.containerId,i,i,ClickType.SWAP,mc.player);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))set(Step.TURN);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);
        if(++age%240==0)log("FEN_WAIT step="+step+" point="+point+" feet="+p.position()+" shot="+shot+" hit="+mc.hitResult);
        check(age<switch(step){case ROAD,ROW->1800;case PATH,WALK_BACK->1100;default->440;},
                "fen timeout "+step+" point="+point+" feet="+p.position()+" hit="+mc.hitResult);
        switch(step){
            case ROAD->{if(way(mc,ROAD,false)){labels(mc);set(Step.FLAG);}}
            case FLAG->{
                boolean face=walk.face(mc,549.5,72,59.5);
                if(photo(mc,write,face&&age>20))set(Step.STAIRS);
            }
            case STAIRS->{if(go(mc,547.5,72.5))set(Step.LIP);}
            case LIP->{
                var d=back?HUT:FEN;
                if(go(mc,d.x()+.5,d.z()+.5))set(Step.USE);
            }
            case USE->{
                var d=back?HUT:FEN;
                if(photo(mc,write,aim(mc,d.post().above())&&age>18)){
                    check(aim(mc,d.post().above()),"lost the mooring");
                    use(mc);set(Step.BOARD);
                }
            }
            case BOARD->{
                if(p.getVehicle() instanceof BridgeSkiff boat&&mounted==(back?2:1)&&age>9){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    rudder.start(boat);set(Step.ROW);
                }
            }
            case ROW,DOCK->{
                check(p.getVehicle() instanceof BridgeSkiff,"lost fen skiff");
                var boat=(BridgeSkiff)p.getVehicle();
                if(!back&&shot==2)photo(mc,write,boat.getZ()>116);
                else if(!back&&shot==3)photo(mc,write,boat.getX()>588);
                else if(back&&shot==10)photo(mc,write,boat.getZ()<185);
                boolean dock=step==Step.DOCK;
                var route=dock?(back?WEST:SOUTH):(back?BACK:OUT);
                if(rudder.row(mc,boat,route,!dock&&age==2,dock)){
                    check(shot==(back?11:4),"missed fen landmarks");
                    if(!dock){
                        rudder.start(boat);set(Step.DOCK);
                    }else{
                        var d=back?FEN:HUT;
                        int u=(boat.getBlockX()-d.x())*d.ux()+(boat.getBlockZ()-d.z())*d.uz();
                        check(abs(u)<=1&&boat.position().distanceToSqr(d.x()+.5+u*d.ux(),64.5,d.z()+.5+u*d.uz())<2.9,
                                "missed raft "+boat.position());
                        set(Step.LEAVE);
                    }
                }
            }
            case LEAVE->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&landed==(back?2:1)){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    set(back?Step.HOME:Step.BARREL);
                }
            }
            case BARREL,CHECK->{
                if(point==0&&go(mc,610.5,292.5))point=1;
                if(point==1&&aim(mc,BARREL_AT)){
                    use(mc);set(step==Step.BARREL?Step.OPEN:Step.EMPTY);
                }
            }
            case OPEN,EMPTY->barrel(mc,write,step==Step.EMPTY);
            case TAKE->{
                if(taken&&mc.screen instanceof ContainerScreen screen&&age>=6){
                    check(pair(p.getInventory().getItem(0),p.getInventory().getItem(1)),"did not take gear");
                    screen.onClose();reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.FEN);
                    set(Step.SAVE);
                }
            }
            case TURN->{if(go(mc,610.5,290.5))set(Step.EDGE);}
            case EDGE->{if(go(mc,619.35,290.5))set(Step.CAST);}
            case CAST->{
                p.getInventory().selected=0;
                if(walk.face(mc,628.5,63.8,290.5)&&age>16){
                    check(p.getMainHandItem().is(Items.FISHING_ROD),"missing real rod");
                    mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);set(Step.BITE);
                }
            }
            case BITE->{
                if(photo(mc,write,wet&&p.fishing!=null)){
                    mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);set(Step.REEL);
                }
            }
            case REEL->{
                if(p.fishing==null&&age>7){
                    p.getInventory().selected=2;set(Step.INSIDE);
                }
            }
            case INSIDE->{if(go(mc,610.5,290.5))set(Step.PATH);}
            case PATH->{
                if(shot==6)photo(mc,write,p.getX()>640&&p.getX()<675);
                if(way(mc,LINK,false)){check(shot==7,"missed walk");set(Step.LOOK);}
            }
            case LOOK->{
                boolean face=walk.face(mc,701.5,70.5,352.5);
                if(photo(mc,write,road&&face&&age>24))set(Step.WALK_BACK);
            }
            case WALK_BACK->{if(way(mc,LINK,true))set(Step.CHECK);}
            case HOME->{
                boolean face=walk.face(mc,547.5,70.5,61.5);
                if(photo(mc,write,age>24&&face))return true;
            }
        }
        return false;
    }
}
