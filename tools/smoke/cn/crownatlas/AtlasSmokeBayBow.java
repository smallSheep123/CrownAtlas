package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BayKit.*;
import static cn.crownatlas.SouthCourse.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Walk the original South Bay preset. Compare the two counters before a single
 * purchase. Stop on the actual deck, without using a sailing command. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBayBow implements AtlasSmokeRegional {
    private enum Step { NORTH,STALL,ARROW,MISMATCH,PRICE,BUY,LIP,PIER,BOARD,DECK,READY }
    private static final List<String> FRAMES=List.of("stall","arrows","offer","paid","pier","deck")
            .stream().map(s->"regional_bay_bow_"+s).toList();
    private static volatile WeakReference<AtlasSmokeBayBow> active=new WeakReference<>(null);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private volatile Step step=Step.NORTH;
    private volatile UUID ship;
    private volatile String reply;
    private volatile long now,clicked=-1;
    private volatile boolean shift,bought,aboard;
    private int clicks,age,shot,stable;
    private double walked;
    private Vec3 prior;
    private boolean writing;

    AtlasSmokeBayBow(ServerPlayer p){
        owner=p.getUUID();prior=p.position();
        check(p.blockPosition().equals(FirstStop.SOUTHBAY.feet())&&p.getPersistentData().getBoolean(FirstStop.SOUTHBAY.seen())&&
                p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==6,"wrong bay start");
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return FRAMES;}
    UUID hull(){return ship;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||a.clicked<0||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        switch(t.getKey()){
            case "journey.crownatlas.cape_kit.arrows"->a.reply="arrows";
            case "journey.crownatlas.cape_kit.bow"->a.reply="bow";
            case "journey.crownatlas.sand.plain"->a.reply="first";
            case "journey.crownatlas.sand.bought"->a.reply="paid";
        }
    }
    static boolean equipped(Player p){return AtlasSmokeCapeBow.equipped(p);}
    private static boolean atBay(LakeLaunch t){return t.river()&&t.reach()==RiverReach.BAY&&!t.upstream()&&t.docked()&&t.tick()==0&&!t.convoy()&&t.visitor()==null;}
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);long tick=l.getGameTime();
        check(owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==p.getMaxHealth()&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&b.onFoot(owner)==0&&!b.locked()&&b.contract(owner)==null&&
                b.elapsed==0&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==tick&&tick>=now,
                "invalid bay walk, assistance or time");
        var pos=p.position();
        double d=pos.subtract(prior).horizontalDistance();
        check(d<1.6&&abs(pos.y-prior.y)<1.55,"travel interrupted "+prior+" -> "+pos);
        walked+=d;prior=pos;shift=p.isShiftKeyDown();now=tick;
        if(!bought&&b.coins(owner)!=6){
            check(step==Step.BUY&&clicked>=0&&shift&&p.onGround()&&pos.distanceToSqr(BAY_X-2.5,66,BAY_Z+.5)<.7&&
                    stock(l)==Stock.TABLE&&ReedGateDesk.clear(p,p.getEyePosition(),BOW)&&b.coins(owner)==2&&equipped(p)&&
                    RoadLoad.read(p,b).grams()==1800,"unconfirmed kit or incorrect weight");
            bought=true;
        }
        check(bought?b.coins(owner)==2&&equipped(p):p.getInventory().isEmpty(),"duplicate or changed bow bundle");
        var t=LakeLaunch.savedSouth(l);
        if(ship==null&&(t==null||l.getEntity(t.ship())==null)&&step==Step.NORTH)return;
        check(t!=null&&!t.locked()&&atBay(t)&&
                (ship==null||ship.equals(t.ship())),"different packet or sailing");
        if(ship==null){
            check(stock(l)==Stock.TABLE&&l.getBlockEntity(SIGN) instanceof SignBlockEntity sign&&sign.isWaxed()&&
                    BayKit.protects(l,SIGN,List.of())&&BayKit.protects(l,BOW,List.of())&&
                    BayKit.protects(l,ARROWS,List.of()),"missing or unprotected bow stall");
            ship=t.ship();
            log("BAY_KIT_STALL ship="+ship+" silver=6 protected=true");
        }
        check(l.getEntity(ship) instanceof Windship s&&s.river()&&!s.wing()&&s.mooring()&&!s.lakeUnderWay()&&
                !s.shouldBeSaved()&&s.position().distanceToSqr(t.pose().x(),LakeCourse.DECK_Y,t.pose().z())<1e-6,
                "packet disappeared or moved");
        var boat=(Windship)l.getEntity(ship);
        if(boat.aboard(p)){
            check(bought&&(step==Step.BOARD||step==Step.DECK||step==Step.READY),"boarded without paying");
            if(p.onGround())aboard=true;
        }else check(!aboard,"left the packet");
    }
    private void next(Step s){age=0;clicked=-1;reply=null;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean ready){
        if(!writing&&!ready)return false;
        writing=!capture.test(mc,FRAMES.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private void click(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        boolean low=step==Step.MISMATCH||step==Step.BUY;
        var at=step==Step.ARROW?ARROWS:BOW;
        mc.options.keyShift.setDown(low);
        boolean aimed=walk.face(mc,at.getX()+.5,at.getY()+.5,at.getZ()+.5);
        if(clicked<0){
            if(age<10||!aimed||shift!=low||p.isShiftKeyDown()!=low||!p.getMainHandItem().isEmpty()||
                    !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(at))return;
            clicked=now;clicks++;
            mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
            return;
        }
        if(reply==null||now-clicked<9)return;
        String expected=switch(step){case ARROW->"arrows";case MISMATCH->"first";case PRICE->"bow";default->"paid";};
        check(expected.equals(reply)&&bought==(clicks==4),"unexpected kit response "+reply);
        if(step!=Step.MISMATCH&&!photo(mc,capture,aimed&&(bought?equipped(p):p.getInventory().isEmpty())))return;
        log("BAY_KIT_TOUCH n="+clicks+" shift="+low+" reply="+reply+" silver="+(bought?2:6)+
                " bows="+p.getInventory().countItem(Items.BOW)+" arrows="+p.getInventory().countItem(Items.ARROW));
        mc.options.keyShift.setDown(false);
        next(switch(step){case ARROW->Step.MISMATCH;case MISMATCH->Step.PRICE;case PRICE->Step.BUY;default->Step.LIP;});
    }
    private boolean move(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.28);
        if(step==Step.BOARD&&mc.options.keyUp.isDown()&&mc.player.onGround()&&
                (mc.player.horizontalCollision||mc.player.getY()<66.5))mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        if(++age%110==0)log("BAY_KIT_WAIT step="+step+" at="+p.position()+" reply="+reply+" hit="+mc.hitResult);
        check(age<380,"bay kit timeout "+step+" at "+p.position()+" reply="+reply);
        switch(step){
            case NORTH->{if(move(mc,BAY_X-2.5,BAY_Z+.5)&&ship!=null)next(Step.STALL);}
            case STALL->{
                boolean face=walk.face(mc,BOW.getX()+.5,67.8,BAY_Z);
                if(photo(mc,capture,age>16&&face&&mc.level.getBlockState(BOW).is(FLETCHING_TABLE)&&
                        mc.level.getBlockState(ARROWS).is(TARGET)&&mc.level.getBlockState(SIGN).is(SPRUCE_SIGN)))next(Step.ARROW);
            }
            case ARROW,MISMATCH,PRICE,BUY->click(mc,capture);
            case LIP->{if(move(mc,BAY_X+.5,BAY_Z+.5))next(Step.PIER);}
            case PIER,BOARD,DECK->{
                Windship boat=null;
                for(var found:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(19)))
                    if(ship.equals(found.getUUID()))boat=found;
                if(boat==null)break;
                if(step==Step.PIER){
                    boolean look=walk.face(mc,BAY_X+7.5,69,BAY_Z+.5);
                    if(photo(mc,capture,age>14&&look&&boat.mooring()&&!boat.aboard(p)&&equipped(p)))next(Step.BOARD);
                }else if(step==Step.BOARD){
                    if(move(mc,BAY_X+3.875,BAY_Z+.5))next(Step.DECK);
                }else{
                    var f=boat.frame();
                    if(!writing&&(!move(mc,f.wx(2,4.5),f.wz(2,4.5))||!aboard)){stable=0;break;}
                    boolean face=walk.face(mc,f.wx(2,10),68.1,f.wz(2,10));
                    if(photo(mc,capture,face&&++stable>=12&&boat.aboard(p)&&p.onGround()&&equipped(p))){
                        next(Step.READY);return true;
                    }
                }
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);var b=VoyageBook.get(l);
        check(step==Step.READY&&clicks==4&&shot==FRAMES.size()&&bought&&aboard&&walked>21&&walked<30&&
                t!=null&&t.ship().equals(ship)&&atBay(t)&&
                l.getEntity(ship) instanceof Windship s&&s.aboard(p)&&s.mooring()&&p.onGround()&&!p.isShiftKeyDown()&&
                hypot(s.frame().u(p.getX(),p.getZ())-2,s.frame().v(p.getX(),p.getZ())-4.5)<.43&&
                equipped(p)&&b.coins(owner)==2&&RoadLoad.read(p,b).grams()==1800&&stock(l)==Stock.TABLE,"invalid handoff "+p.position());
        active.clear();
        log("REGIONAL_BAY_BOW_OK ship="+ship+" silver=2 bow=1 arrows=12 grams=1800 aboard=true fore=true tick=0 fixture=false walked="+walked);
    }
}
