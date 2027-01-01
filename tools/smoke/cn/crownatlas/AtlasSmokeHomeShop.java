package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.HouseSite.*;

/** The rug comes from starting silver. Only after inspecting the unaffordable
 * deed in this disposable world do we supply its missing 26 silver. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeHomeShop implements AtlasSmokeRegional {
    private static final BlockPos RED=new BlockPos(-16,83,45),BROWN=RED.south(),AISLE=new BlockPos(-17,83,47);
    private static final List<String> SHOTS=List.of("regional_rug_stall","regional_rug_price","regional_rug_paid",
            "regional_rug_empty","regional_rug_deed","regional_rug_aisle","regional_rug_placed",
            "regional_rug_return","regional_rug_hand");
    private static final double[][] TO_COUNTER={{.5,33.5},{-9.5,33.5}};
    private static final double[][] TO_HOME={{.5,33.5},{.5,47.5},{-10.15,47.5}};
    private enum Step { ROAD,STALL,ASK,HOLD,PAY,EMPTY,HOME,POOR,CREDIT,DEED,DOOR,CROSS,SELECT,AISLE,PLACE,
        SAVE,RETURN,LIFT,PICK,END }
    private static volatile AtlasSmokeHomeShop active;
    private final Path save,marker;
    private final String scratch,token;
    private final UUID owner;
    private final long seed;
    private final Thread server;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.ROAD;
    private volatile boolean crouching,purchased,credited,owned,placed,checked,returned;
    private volatile int offers,paid,empty,denied,hints;
    private Vec3 prev;
    private double distance;
    private boolean used,writing;
    private int point,age,shot,finish,heldRepeats,payPress;
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void pressed(InputEvent.InteractionKeyMappingTriggered event){
        var a=active;
        var game=Minecraft.getInstance();
        if(a==null||!event.isUseItem()||event.getHand()!=InteractionHand.MAIN_HAND||
                !game.options.keyUse.isDown()||game.player==null||!game.player.isShiftKeyDown()||
                !(game.hitResult instanceof BlockHitResult hit)||!RugStall.SAMPLE.equals(hit.getBlockPos()))return;
        if(a.step==Step.HOLD&&event.isCanceled())a.heldRepeats++;
        if(a.step==Step.PAY&&!event.isCanceled())a.payPress++;
    }
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeHomeShop(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        owner=p.getUUID();prev=p.position();server=l.getServer().getRunningThread();
        marker=save.resolve(".atlas-rug-credit");token=scratch+" "+owner+" "+UUID.randomUUID();
        check(p.blockPosition().equals(FirstStop.MAIN.feet())&&p.getInventory().isEmpty()&&b.coins(owner)==6&&
                !b.locked()&&!b.house.sold()&&HousePurchase.PRICE==30&&!RugStall.sold(p.getPersistentData(),l.getDayTime()),
                "not a virgin home visit");
        active=this;
        log("RUG_START world="+scratch+" owner="+owner+" cash=6 inventory=0");
    }
    @Override public List<String> frames(){return SHOTS;}
    @SubscribeEvent public static void receive(ClientChatReceivedEvent.System event){
        var a=active;
        if(a==null||!(event.getMessage().getContents() instanceof TranslatableContents t))return;
        switch(t.getKey()){
            case "journey.crownatlas.rug.hint" -> a.hints++;
            case "journey.crownatlas.rug.offer" -> a.offers++;
            case "journey.crownatlas.rug.paid" -> a.paid++;
            case "journey.crownatlas.rug.sold" -> a.empty++;
            case "journey.crownatlas.house.protected" -> a.denied++;
        }
    }
    private static int rugs(Player p){return p.getInventory().countItem(Items.RED_CARPET);}
    private static boolean weaver(ServerPlayer p){
        var l=p.serverLevel();var w=RugStall.keeper(l);
        return RugStall.present(l)&&w!=null&&w.isAlive()&&w.distanceToSqr(-9.5,83,37.5)<2&&
                l.getEntitiesOfClass(Wayfarer.class,new AABB(RugStall.SAMPLE).inflate(6),
                        e->RugStall.ID.equals(e.identity())).size()==1;
    }
    static void restore(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(p.getInventory().isEmpty()&&b.ownsHouse(p.getUUID())&&!b.locked()&&b.coins(p.getUUID())==0&&
                l.getBlockState(RED).is(Blocks.RED_CARPET)&&l.getBlockState(BROWN).is(Blocks.BROWN_CARPET)&&
                l.getBlockState(AISLE.above()).isAir()&&RugStall.sold(p.getPersistentData(),l.getDayTime()),
                "changed furnished room or purse after reload");
    }
    static void disk(Path save,UUID owner,CompoundTag world,CompoundTag p)throws IOException{
        var file=save.resolve("data/crownatlas_voyages_v1.dat");
        var b=VoyageBook.read(NbtIo.readCompressed(file.toFile()).getCompound("data"));
        check(!b.locked()&&b.ownsHouse(owner)&&b.coins(owner)==0&&p.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()
                &&RugStall.sold(p.getCompound("ForgeData"),world.getLong("DayTime")),"lost stock, money or deed");
    }
    private void identify(boolean create){
        try{
            var home=save.getParent().getParent();
            check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                    home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                    home.resolve("saves").resolve(scratch).equals(save)&&save.equals(save.toRealPath()),"unsafe rug save");
            if(create)Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
            check(marker.equals(marker.toRealPath())&&Files.size(marker)==token.length()&&Files.readString(marker).equals(token),
                    "invalid credit marker");
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private void fixture(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();var s=l.getServer();
        identify(false);
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&s.getRunningThread()==server&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&l==s.overworld()&&l.getSeed()==seed&&
                s.getWorldData().getLevelName().equals(scratch)&&s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN&&
                step==Step.CREDIT&&!credited&&purchased&&paid==1&&empty==1&&p.onGround()&&HouseOffer.local(p)&&
                !b.house.sold()&&b.coins(owner)==4&&rugs(p)==1&&RugStall.sold(p.getPersistentData(),l.getDayTime()),
                "unsafe deed fixture");
        b.credit(owner,HousePurchase.PRICE-4L);
        check(b.coins(owner)==30,"wrong fixture");
        log("RUG_CREDIT world="+scratch+" fixture=house_only before=4 delta=26 after=30");
        credited=true;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var at=p.position();
        double d=at.subtract(prev).horizontalDistance();
        check(owner.equals(p.getUUID())&&RoadCamp.single(l)&&p.isAlive()&&!p.isPassenger()&&!p.isSleeping()&&
                !p.isInWall()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                d<1.4&&!b.locked()&&b.elapsed==0&&l.getDayTime()==l.getGameTime(),"illegal shop motion or clock "+at);
        prev=at;distance+=d;crouching=p.isShiftKeyDown();
        if(!purchased){
            if(b.coins(owner)==6){
                check(p.getInventory().isEmpty()&&!RugStall.sold(p.getPersistentData(),l.getDayTime()),"premature rug");
                return;
            }
            check(step==Step.PAY&&offers==1&&b.coins(owner)==4&&rugs(p)==1&&weaver(p)&&crouching&&
                    RugStall.sold(p.getPersistentData(),l.getDayTime()),"wrong rug payment");
            log("RUG_PAID ask=1 crouch=true weaver=1 cash=4 red=1");
            purchased=true;
        }
        check(RugStall.sold(p.getPersistentData(),l.getDayTime())&&rugs(p)<=1,"lost sale or cloned carpet");
        if(!credited){
            check(!b.house.sold()&&b.coins(owner)==4&&rugs(p)==1,"charged twice");
            if(step==Step.CREDIT)fixture(p,b);
            return;
        }
        if(!owned){
            if(!b.house.sold()){check(b.coins(owner)==30&&rugs(p)==1,"wrong top up");return;}
            check(step==Step.DEED&&b.coins(owner)==0&&b.ownsHouse(owner)&&rugs(p)==1,"wrong resident");
            log("RUG_DEED price=30 cash=0 red=1");
            owned=true;
        }
        check(b.coins(owner)==0&&b.ownsHouse(owner)&&l.getBlockState(BROWN).is(Blocks.BROWN_CARPET)&&
                l.getBlockState(AISLE).is(Blocks.BROWN_CARPET)&&l.getBlockState(AISLE.above()).isAir(),"aisle, purse or original changed");
        if(step==Step.AISLE&&denied==1&&rugs(p)==1)checked=true;
        if(!placed&&l.getBlockState(RED).is(Blocks.RED_CARPET)){
            check(checked&&step==Step.PLACE&&p.getInventory().isEmpty(),"illegal placement");
            log("RUG_PLACED x=-16 y=83 z=45 red=1 hand=0");
            placed=true;
        }
        if(step==Step.RETURN&&weaver(p)){restore(p);returned=true;}
    }

    private void next(){step=Step.values()[step.ordinal()+1];age=point=0;used=false;}
    private boolean go(Minecraft mc,double x,double z){
        boolean ok=walk.go(mc,x,z,.26);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return ok&&mc.player.onGround();
    }
    private void follow(Minecraft mc,double[][] path){
        if(go(mc,path[point][0],path[point][1])&&++point==path.length)next();
    }
    private boolean look(Minecraft mc,BlockPos pos){
        var shape=mc.level.getBlockState(pos).getShape(mc.level,pos);
        if(shape.isEmpty())return false;
        var c=shape.bounds().getCenter();
        return walk.face(mc,pos.getX()+c.x,pos.getY()+c.y,pos.getZ()+c.z)&&mc.player.onGround()&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean ready){
        if(!writing&&!ready)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private void tap(Minecraft mc,BlockPos target,boolean shift){
        if(used||age<10||shift!=crouching||shift!=mc.player.isShiftKeyDown()||!look(mc,target))return;
        check(mc.player.getMainHandItem().isEmpty(),"not empty handed at "+target);
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
        used=true;
    }
    private void deed(Minecraft mc,BiPredicate<Minecraft,String> write,boolean poor){
        if(owned&&mc.screen==null){next();return;}
        if(mc.screen==null){tap(mc,sign(),false);return;}
        if(!(mc.screen instanceof HouseOfferClient ui)||age<15)return;
        var b=ui.buy();
        check(b!=null&&b.visible&&b.active!=poor&&b.getMessage().getString().equals(
                HouseOffer.msg(poor?"poor":"buy").getString()),"incorrect deed offer");
        if(poor){
            check(mc.getCurrentServer()==null&&mc.isLocalServer()&&mc.getSingleplayerServer()!=null&&
                    mc.getSingleplayerServer().getRunningThread()==server&&
                    mc.gameDirectory.toPath().toAbsolutePath().normalize().resolve("saves").resolve(scratch).equals(save),
                    "unexpected local client");
            identify(true);
            log("RUG_SHORT cash=4 price=30 canBuy=false");
            ui.onClose();next();return;
        }
        if(!photo(mc,write,true))return;
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(ui.getChildAt(x,y).orElse(null)==b&&ui.mouseClicked(x,y,0),"buy deed action");
        ui.mouseReleased(x,y,0);
    }
    private void lift(Minecraft mc){
        var state=mc.level.getBlockState(RED);
        if(state.isAir()){check(finish<0,"missing carpet before actual break");next();return;}
        check(state.is(Blocks.RED_CARPET)&&mc.player.getMainHandItem().isEmpty(),"wrong recovery");
        if(!look(mc,RED)){check(!used,"lost carpet");return;}
        var face=((BlockHitResult)mc.hitResult).getDirection();
        if(!used){
            float speed=state.getDestroyProgress(mc.player,mc.level,RED);
            check(speed>0&&speed<1,"wrong survival break speed");
            finish=age+(int)Math.ceil(1.0/speed)+2;
            mc.player.connection.send(new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK,RED,face));
            used=true;
        }else if(finish>0&&age>=finish){
            mc.player.connection.send(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK,RED,face));
            finish=-1;
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(step==Step.HOLD||step==Step.PAY);
        if(++age%170==0)log("RUG_WAIT step="+step+" point="+point+" feet="+p.position()+" hit="+mc.hitResult+
                " held="+p.getMainHandItem()+" messages="+hints+"/"+offers+"/"+paid+"/"+empty+"/"+denied+
                " weaver="+mc.level.getEntitiesOfClass(Wayfarer.class,new AABB(RugStall.SAMPLE).inflate(6),
                        e->RugStall.ID.equals(e.identity())).size()+" sample="+mc.level.getBlockState(RugStall.SAMPLE));
        check(age<800,"home shop timeout "+step);
        switch(step){
            case ROAD -> {if(age>14)follow(mc,TO_COUNTER);}
            case STALL -> {
                if(photo(mc,write,walk.face(mc,-9.5,84.55,37.5)&&hints>=1&&age>20))next();
            }
            case ASK -> {
                if(!used&&age>=10&&!crouching&&look(mc,RugStall.SAMPLE)){
                    mc.options.keyUse.setDown(true);
                    used=true;
                }
                if(photo(mc,write,used&&offers==1&&rugs(p)==0&&age>22)){
                    log("RUG_ASK hint=true price=2 cash=6 red=0");next();
                }
            }
            case HOLD -> {
                check(mc.options.keyUse.isDown()&&rugs(p)==0&&!purchased&&paid==0&&offers==1,"purchase during hold");
                if(look(mc,RugStall.SAMPLE)&&crouching&&age>=20&&heldRepeats>=3){
                    mc.options.keyUse.setDown(false);
                    log("RUG_HELD repeats="+heldRepeats+" cash=6 red=0 lifted=true");next();
                }
            }
            case PAY -> {
                if(!used&&age>=10&&crouching&&look(mc,RugStall.SAMPLE)){
                    mc.options.keyUse.setDown(true);
                    used=true;
                }
                if(payPress>0)mc.options.keyUse.setDown(false);
                if(photo(mc,write,purchased&&paid==1&&rugs(p)==1&&age>22)){
                    check(payPress==1,"lost fresh press");
                    log("RUG_PRESS fresh=1 paid=1");next();
                }
            }
            case EMPTY -> {
                tap(mc,RugStall.SAMPLE,false);
                if(photo(mc,write,empty==1&&rugs(p)==1&&age>22)){
                    log("RUG_SOLD sameDay=true cash=4 red=1");next();
                }
            }
            case HOME -> follow(mc,TO_HOME);
            case POOR -> deed(mc,write,true);
            case CREDIT -> {if(credited&&age>9&&mc.screen==null)next();}
            case DEED -> deed(mc,write,false);
            case DOOR -> {
                if(mc.level.getBlockState(door()).getValue(DoorBlock.OPEN))next();
                else tap(mc,door(),false);
            }
            case CROSS -> {
                var shape=mc.level.getBlockState(door()).getShape(mc.level,door()).bounds();
                if(point==0){if(go(mc,-13.6,shape.getCenter().z<.5?47.6:47.4))point++;}
                else if(go(mc,-15.5,47.5))next();
            }
            case SELECT -> {
                if(p.getMainHandItem().is(Items.RED_CARPET))next();
                else for(int i=0;i<9;i++)if(p.getInventory().getItem(i).is(Items.RED_CARPET))
                    KeyMapping.click(mc.options.keyHotbarSlots[i].getKey());
            }
            case AISLE -> {
                if(!used&&age>10&&look(mc,AISLE)&&((BlockHitResult)mc.hitResult).getDirection()==Direction.UP){
                    mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
                    used=true;
                }
                if(photo(mc,write,checked&&denied==1&&rugs(p)==1&&mc.level.getBlockState(AISLE.above()).isAir())){
                    log("RUG_AISLE rejected=true red=1");next();
                }
            }
            case PLACE -> {
                if(!used&&walk.face(mc,-15.5,83,45.5)&&mc.hitResult instanceof BlockHitResult hit&&
                        hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(RED.below())&&hit.getDirection()==Direction.UP){
                    check(p.getMainHandItem().is(Items.RED_CARPET),"lost rug after aisle denial");
                    mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);used=true;
                }
                if(photo(mc,write,placed&&rugs(p)==0&&mc.level.getBlockState(RED).is(Blocks.RED_CARPET)&&look(mc,RED))){
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.RUG);
                    next();
                }
            }
            case RETURN -> {
                if(photo(mc,write,returned&&age>15&&look(mc,RED))){
                    log("RUG_REOPEN stock=sold red=1 hand=0 brown=1 weaver=1");next();
                }
            }
            case LIFT -> lift(mc);
            case PICK -> {if(go(mc,-15.5,45.5)&&rugs(p)==1)next();}
            case END -> {
                if(!p.getMainHandItem().is(Items.RED_CARPET)){
                    for(int i=0;i<9;i++)if(p.getInventory().getItem(i).is(Items.RED_CARPET))
                        KeyMapping.click(mc.options.keyHotbarSlots[i].getKey());
                }else if(photo(mc,write,age>15&&walk.face(mc,-13.5,84.2,47.5)))return true;
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(shot==SHOTS.size()&&purchased&&credited&&owned&&placed&&checked&&returned&&offers==1&&paid==1&&
                empty==1&&denied==1&&finish<0&&p.onGround()&&p.getMainHandItem().is(Items.RED_CARPET)&&rugs(p)==1&&
                l.getBlockState(RED).isAir()&&l.getBlockState(BROWN).is(Blocks.BROWN_CARPET)&&weaver(p)&&
                b.coins(owner)==0&&b.ownsHouse(owner)&&distance>77&&distance<104,"bad recovery "+distance);
        log("REGIONAL_RUG_OK purchased=1 recovered=1 owner=true silver=0 stock=sold original=1 walked="+distance);
    }
}
