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
import static cn.crownatlas.CapeKit.*;
import static cn.crownatlas.DeltaLanding.*;
import static java.lang.Math.*;

/** Walk the original Cape preset. Compare the two counters before a single
 * purchase. Stop on the actual deck, without using a sailing command. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCapeBow implements AtlasSmokeRegional {
    private enum Step { EAST,NORTH,STALL,ARROW,MISMATCH,PRICE,BUY,SOUTH,LIP,PIER,BOARD,DECK,READY }
    private static final List<String> FRAMES=List.of("stall","arrows","offer","paid","pier","deck")
            .stream().map(s->"regional_cape_bow_"+s).toList();
    private static volatile WeakReference<AtlasSmokeCapeBow> active=new WeakReference<>(null);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private volatile Step step=Step.EAST;
    private volatile UUID ship;
    private volatile String reply;
    private volatile long now,clicked=-1;
    private volatile boolean shift,bought,aboard;
    private int clicks,age,shot,stable;
    private double walked;
    private Vec3 prior;
    private boolean writing;

    AtlasSmokeCapeBow(ServerPlayer p){
        owner=p.getUUID();prior=p.position();
        check(p.blockPosition().equals(FirstStop.CAPE.feet())&&p.getPersistentData().getBoolean(FirstStop.CAPE.seen())&&
                p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==6,"wrong cape start");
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
    static boolean equipped(Player p){
        var bag=p.getInventory();var bow=bag.getItem(0);var arrows=bag.getItem(1);
        return bag.selected==0&&bow.is(Items.BOW)&&bow.getCount()==1&&!bow.isDamaged()&&
                !bow.hasCustomHoverName()&&!bow.isEnchanted()&&arrows.is(Items.ARROW)&&arrows.getCount()==12&&
                bag.countItem(Items.BOW)==1&&bag.countItem(Items.ARROW)==12&&p.getOffhandItem().isEmpty();
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);long tick=l.getGameTime();
        check(owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==p.getMaxHealth()&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&b.onFoot(owner)==0&&!b.locked()&&b.contract(owner)==null&&
                b.elapsed==0&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==tick&&tick>=now,
                "invalid cape walk, assistance or time");
        var pos=p.position();
        double d=pos.subtract(prior).horizontalDistance();
        check(d<1.6&&abs(pos.y-prior.y)<1.55,"travel interrupted "+prior+" -> "+pos);
        walked+=d;prior=pos;shift=p.isShiftKeyDown();now=tick;
        if(!bought&&b.coins(owner)!=6){
            check(step==Step.BUY&&clicked>=0&&shift&&p.onGround()&&pos.distanceToSqr(5586.5,66,15508.5)<.7&&
                    intact(l)&&ReedGateDesk.clear(p,p.getEyePosition(),BOW)&&b.coins(owner)==2&&equipped(p)&&
                    RoadLoad.read(p,b).grams()==1800,"unconfirmed kit or incorrect weight");
            bought=true;
        }
        check(bought?b.coins(owner)==2&&equipped(p):p.getInventory().isEmpty(),"duplicate or changed bow bundle");
        var t=LakeLaunch.savedSouth(l);
        if(ship==null&&(t==null||l.getEntity(t.ship())==null)&&step==Step.EAST)return;
        check(t!=null&&!t.locked()&&t.atCape()&&t.docked()&&t.tick()==0&&!t.convoy()&&t.visitor()==null&&
                (ship==null||ship.equals(t.ship())),"different packet or sailing");
        if(ship==null){
            check(intact(l)&&l.getBlockEntity(SIGN) instanceof SignBlockEntity sign&&sign.isWaxed()&&
                    DeltaLanding.protects(l,SIGN,List.of())&&DeltaLanding.protects(l,BOW,List.of())&&
                    DeltaLanding.protects(l,ARROWS,List.of()),"missing or unprotected bow stall");
            ship=t.ship();
            log("CAPE_KIT_STALL ship="+ship+" silver=6 protected=true");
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
        log("CAPE_KIT_TOUCH n="+clicks+" shift="+low+" reply="+reply+" silver="+(bought?2:6)+
                " bows="+p.getInventory().countItem(Items.BOW)+" arrows="+p.getInventory().countItem(Items.ARROW));
        mc.options.keyShift.setDown(false);
        next(switch(step){case ARROW->Step.MISMATCH;case MISMATCH->Step.PRICE;case PRICE->Step.BUY;default->Step.SOUTH;});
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
        if(++age%110==0)log("CAPE_KIT_WAIT step="+step+" at="+p.position()+" reply="+reply+" hit="+mc.hitResult);
        check(age<380,"cape kit timeout "+step+" at "+p.position()+" reply="+reply);
        switch(step){
            case EAST->{if(move(mc,5586.5,CAPE_Z+.5)&&ship!=null)next(Step.NORTH);}
            case NORTH->{if(move(mc,5586.5,15508.5))next(Step.STALL);}
            case STALL->{
                boolean face=walk.face(mc,5584.5,67.5,15508.5);
                if(photo(mc,capture,age>16&&face&&part(BOW,mc.level.getBlockState(BOW))&&part(ARROWS,mc.level.getBlockState(ARROWS))&&
                        part(SIGN,mc.level.getBlockState(SIGN))))next(Step.ARROW);
            }
            case ARROW,MISMATCH,PRICE,BUY->click(mc,capture);
            case SOUTH->{if(move(mc,5586.5,CAPE_Z+.5))next(Step.LIP);}
            case LIP->{if(move(mc,CAPE_X+.5,CAPE_Z+.5))next(Step.PIER);}
            case PIER,BOARD,DECK->{
                Windship boat=null;
                for(var found:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(19)))
                    if(ship.equals(found.getUUID()))boat=found;
                if(boat==null)break;
                if(step==Step.PIER){
                    boolean look=walk.face(mc,CAPE_X+8.5,70,CAPE_Z+.5);
                    if(photo(mc,capture,age>14&&look&&boat.mooring()&&!boat.aboard(p)&&equipped(p)))next(Step.BOARD);
                }else if(step==Step.BOARD){
                    if(move(mc,CAPE_X+3.8,CAPE_Z+.5))next(Step.DECK);
                }else{
                    var f=boat.frame();
                    if(!writing&&(!move(mc,f.wx(-2.1,0),f.wz(-2.1,0))||!aboard)){stable=0;break;}
                    boolean face=walk.face(mc,f.wx(-1.9,8),68.5,f.wz(-1.9,8));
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
        check(step==Step.READY&&clicks==4&&shot==FRAMES.size()&&bought&&aboard&&walked>31&&walked<42&&
                t!=null&&t.ship().equals(ship)&&t.atCape()&&t.tick()==0&&t.docked()&&t.visitor()==null&&
                l.getEntity(ship) instanceof Windship s&&s.aboard(p)&&s.mooring()&&p.onGround()&&!p.isShiftKeyDown()&&
                hypot(s.frame().u(p.getX(),p.getZ())+2.1,s.frame().v(p.getX(),p.getZ()))<.43&&
                equipped(p)&&b.coins(owner)==2&&RoadLoad.read(p,b).grams()==1800&&intact(l),"invalid handoff "+p.position());
        active.clear();
        log("REGIONAL_CAPE_BOW_OK ship="+ship+" silver=2 bow=1 arrows=12 grams=1800 aboard=true tick=0 fixture=false walked="+walked);
    }
}
