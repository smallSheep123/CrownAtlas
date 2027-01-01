package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.WestRoute.*;

/** Walk from Sandford's fletcher to the winner's actual encampment. Only
 * the opening game clock is advanced. Entering the town starts a natural
 * muster earlier than the autonomous one seen walking straight west. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestTrade implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestTrade> active=new WeakReference<>(null);
    private static final int SKIP=12000;
    private static final String STOCK="journey.crownatlas.sand.",DEAL="journey.crownatlas.west.arrows.";
    private static final List<String> FRAMES=List.of("table","price","arrows","driver","news","camp","offer",
            "paid","closed","return").stream().map(s->"regional_west_trade_"+s).toList();
    private enum Step { SOUTH,TABLE,LOOK,PRICE,BUY,OUT,NORTH,WEST,LISTEN,DESK,NEWS,BEND,HILL,ROAD,PERCH,
        CAMP,APPROACH,ASK,SELL,REPEAT,SAVE,SEEK,AGAIN,DONE }

    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private AtlasSmokeFreeMarchSave reload;
    private Vec3 feet;
    private double metres;
    private boolean north,station;
    private volatile boolean fixture,shift,empty,bought,sold;
    private volatile int customer=-1,entity=-1,merchant=-1;
    private volatile UUID batch,recipient,coach;
    private volatile int deskClicks;
    private int winner,stockClicks,fieldClicks;
    private long muster,offered,paid;
    private volatile long tick,ended;
    private volatile String reply,fault;
    private String announcement;
    private int driver=-1,hints;
    private volatile Step step=Step.SOUTH;
    private boolean writing;
    private int age;
    private long clicked=-1;

    AtlasSmokeWestTrade(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();feet=p.position();
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    @Override public List<String> frames(){return FRAMES;}

    private void prepare(ServerPlayer p,WestCampaign c){
        var level=p.serverLevel();var server=level.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();long first=level.getGameTime();
        var f=SandFront.get(level);
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(level)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                level.getSeed()==seed&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                root.equals(save)&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&p.onGround()&&first==level.getDayTime()&&first<400&&
                c.started()<0&&!c.locked()&&c.batch()==null&&f.batch()==null&&!f.locked()&&f.musterAt()==16000,
                "not an isolated new Sandford world");
        server.getWorldData().overworldData().setGameTime(first+SKIP);
        tick=level.getGameTime();
        check(tick==first+SKIP&&level.getDayTime()==first,"fixture changed the sun");
        log("WEST_TRADE_FIXTURE world="+scratch+" before="+first+" skip=12000 sun="+first+" arrows=0 silver=6");
        active=new WeakReference<>(this);fixture=true;
    }

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        String k=msg.getKey();
        if(k.equals(STOCK+"cloth.arrows")||k.equals(STOCK+"bought"))a.reply=k.substring(STOCK.length());
        if(a.step==Step.NEWS&&k.equals(DEAL+"hint")){
            a.hints++;a.amounts(msg,"12","4");
        }
        if(a.step==Step.NEWS&&k.equals("journey.crownatlas.west.win"))a.announcement=e.getMessage().getString();
        if(k.startsWith(DEAL)&&!k.endsWith(".hint")){
            if(k.equals(DEAL+"offer"))a.amounts(msg,"12","4");
            if(k.equals(DEAL+"paid"))a.amounts(msg,"12","4","9");
            a.reply=k.substring(DEAL.length());
        }
    }
    private void amounts(TranslatableContents msg,String... amounts){
        var args=msg.getArgs();
        if(args.length!=amounts.length){fault="wrong argument count "+msg.getKey();return;}
        for(int i=0;i<args.length;i++)if(!amounts[i].equals(String.valueOf(args[i])))fault="wrong quote "+msg.getKey();
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void table(PlayerInteractEvent.RightClickBlock e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID())||
                !e.getPos().equals(SandArms.ARROWS)||e.getHand()!=InteractionHand.MAIN_HAND)return;
        int n=++a.stockClicks;
        if(n>2||a.step!=(n==1?Step.PRICE:Step.BUY)||p.isShiftKeyDown()!=(n==2)||
                !p.getInventory().isEmpty()||!p.onGround()||p.distanceToSqr(11740.5,70,8209.5)>1||
                !SandArms.supplied(p.serverLevel())||VoyageBook.get(p.serverLevel()).coins(a.owner)!=6)
            a.fault="not two empty-hand fletching table clicks";
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void interaction(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID()))return;
        var l=p.serverLevel();var c=WestCampaign.get(l);var b=VoyageBook.get(l);
        long now=l.getGameTime();
        // The client sends the coach interaction in LISTEN, then waits in DESK.
        // Only this particular driver can account for the one non-sale click.
        if(e.getTarget() instanceof Wayfarer w){
            String id=Waystation.id(134,123);
            if(++a.deskClicks!=1||a.step!=Step.LISTEN&&a.step!=Step.DESK||!a.station||
                    !id.equals(w.identity())||!w.getUUID().equals(Wayfarer.stableId(l,id))||
                    l.getEntity(w.getUUID())!=w||!w.isAlive()||p.distanceToSqr(w)>25||!p.hasLineOfSight(w)||
                    e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty()||p.isShiftKeyDown()||
                    a.ended==0||c.phase()!=Phase.REST||!a.batch.equals(c.batch())||!a.bought||a.sold||
                    a.fieldClicks!=0||a.customer!=-1||b.coins(a.owner)!=5||
                    p.getInventory().countItem(Items.ARROW)!=12||WestArrows.sold(b,c))
                a.fault="invalid coach interaction "+w.identity()+" step="+a.step;
            else a.coach=w.getUUID();
            return;
        }
        if(!(e.getTarget() instanceof RoadFighter u)){
            a.fault="unexpected merchant interaction "+e.getTarget().getType();return;
        }
        int n=++a.fieldClicks;
        if(a.deskClicks!=1||a.coach==null||!u.isAlive()||u!=c.scene.fighter(a.customer)||
                !u.getUUID().equals(a.recipient)||u.getId()!=a.entity||u.gateSide()!=a.winner+2||
                !c.batch().equals(a.batch)||c.phase()!=Phase.REST||c.fight().winner()!=a.winner||
                p.distanceToSqr(u)>3.35*3.35||!p.hasLineOfSight(u)||!p.getMainHandItem().isEmpty()||
                e.getHand()!=InteractionHand.MAIN_HAND||p.isShiftKeyDown()!=(n==2||n==3)||
                a.step!=switch(n){case 1->Step.ASK;case 2->Step.SELL;case 3->Step.REPEAT;default->Step.AGAIN;}||
                n>4||b.coins(a.owner)!=(n<=2?5:9)||p.getInventory().countItem(Items.ARROW)!=(n<=2?12:0)||
                WestArrows.sold(b,c)!=(n>2))a.fault="invalid live delivery click "+n;
        if(n==1){a.offered=now;a.merchant=a.customer;}
        if(n==2){
            if(a.customer!=a.merchant||now<a.offered+8||now>a.offered+200)a.fault="different unit or expired offer";
            a.paid=now;
        }
        if(n>2&&now<a.paid+8)a.fault="retry did not reach an open conversation";
    }

    private void route(ServerPlayer p,WestCampaign c,SandFront f,long now){
        if(muster==0&&f.batch()!=null){
            muster=f.opened();
            check(muster>=SKIP&&muster<16000&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.STANDOFF&&
                    p.position().subtract(SandField.center()).horizontalDistance()<=89,"expected local muster");
            log("WEST_TRADE_MUSTER at="+muster+" near=true");
        }
        if(muster==0||now<muster+400)return;
        var w=c.fight();
        check(c.plan()==Plan.BATTLE&&w!=null&&c.started()==muster+400&&w.opened()==muster+1400&&
                !w.pact()&&w.ally(owner)==0&&!w.withdrawn(owner),"missing independent west call at "+now);
        if(batch==null){
            batch=c.batch();
            log("WEST_TRADE_CALL batch="+batch+" at="+c.started()+" open="+w.opened());
        }
        check(batch.equals(c.batch()),"different west battle");
        if(w.ended()==0)return;
        if(ended==0){
            winner=w.winner();
            check(winner>0&&w.alive(winner)>0&&w.alive(1)+w.alive(2)<24,"no surviving winning army");
            ended=w.ended();
            log("WEST_TRADE_END batch="+batch+" at="+ended+" side="+winner+" survivors="+w.alive(winner));
        }
        check(ended==w.ended()&&c.phase()==Phase.REST&&w.winner()==winner&&now<ended+WestCampaign.CAMP,
                "expired or changed result");
        if(customer<0&&(step==Step.CAMP||step==Step.SEEK)){
            if(step==Step.CAMP&&p.distanceToSqr(WATCH)>=1)return;
            boolean again=step==Step.SEEK;
            int selected=-1;
            double best=Double.POSITIVE_INFINITY;
            for(int i=0;i<24;i++){
                if(SandFront.side(i)!=winner||w.hp(i)<=0)continue;
                var u=c.scene.fighter(i);
                if(u==null)return;
                if(again&&i==merchant&&w.alive(winner)>1)continue;
                if(p.distanceToSqr(u)<best){selected=i;best=p.distanceToSqr(u);}
            }
            check(selected>=0&&station&&metres>600,"skipped western road or empty camp "+metres);
            var u=c.scene.fighter(selected);var id=SandFront.group(batch,selected);
            check(u.run().equals(id)&&u.owner().equals(owner)&&u.getUUID().equals(RoadFighter.id(p.serverLevel(),id,selected%6)),
                    "not the original company's survivor");
            recipient=u.getUUID();entity=u.getId();customer=selected;
            log("WEST_TRADE_UNIT batch="+batch+" index="+customer+" uuid="+recipient+" rejoined="+again+" walked="+metres);
        }
        if(customer>=0){
            var u=c.scene.fighter(customer);
            check(u!=null&&u.getUUID().equals(recipient)&&entity==u.getId()&&u.gateSide()==winner+2&&
                    u.getHealth()==w.hp(customer)&&!u.visibleEnemy()&&!u.gateHostile(p),"lost or hostile recipient");
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var c=WestCampaign.get(l);var f=SandFront.get(l);var b=VoyageBook.get(l);
        check(fault==null&&owner.equals(p.getUUID())&&p.getHealth()==20&&p.isAlive()&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!c.locked()&&!f.locked()&&!b.locked()&&
                f.allegiance(owner)==0&&b.escorts.live(owner)==null&&b.contract(owner)==null,
                "not a neutral merchant at "+p.position()+" cause="+fault);
        var bag=p.getInventory();
        if(!fixture){
            check(bag.isEmpty()&&b.coins(owner)==6,"wrong starting means");
            prepare(p,c);return;
        }
        long now=l.getGameTime(),cash=b.coins(owner);
        double d=p.position().subtract(feet).horizontalDistance();
        check(now-l.getDayTime()==SKIP&&(now==tick+1||step==Step.SEEK&&now>tick&&now-tick<300)&&
                d<1.3&&Math.abs(p.getY()-feet.y)<2,"clock or movement gap "+tick+" -> "+now+" "+feet+" -> "+p.position());
        metres+=d;feet=p.position();shift=p.isShiftKeyDown();empty=p.getMainHandItem().isEmpty();
        if(!bought&&cash!=6){
            check(step==Step.BUY&&stockClicks==2&&cash==5&&shift&&empty&&p.onGround()&&
                    p.distanceToSqr(11740.5,70,8209.5)<1,"arrows not purchased at the fletcher");
            bought=true;
        }
        if(bought&&!sold&&cash!=5){
            check(step==Step.SELL&&fieldClicks==2&&cash==9&&shift&&empty&&paid>0,"unauthorized payment");
            sold=true;
        }
        if(bought&&!sold){
            var stack=bag.getItem(0);
            check(bag.selected==8&&stack.is(Items.ARROW)&&stack.getCount()==12&&!stack.hasTag(),"different arrow lot");
            for(int i=1;i<bag.getContainerSize();i++)check(bag.getItem(i).isEmpty(),"unexpected cargo "+i);
        }else check(bag.isEmpty(),"residual goods");
        check(cash==(sold?9:bought?5:6)&&(c.fight()!=null&&WestArrows.sold(b,c))==sold,"lost or repeated settlement");
        if(bought&&p.distanceToSqr(11721.5,p.getY(),7996.5)<1)north=true;
        if(north&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        route(p,c,f,now);tick=now;
    }

    // Called before leaving, against the actual .dat files on the title
    // screen, and again on the new server before approaching another soldier.
    CompoundTag snapshot(VoyageBook b,WestCampaign c,long time,long day){
        check(!b.locked()&&!c.locked()&&time-day==SKIP&&time>=paid&&time<ended+WestCampaign.CAMP&&
                c.phase()==Phase.REST&&batch.equals(c.batch())&&c.fight()!=null&&c.fight().ended()==ended&&
                c.fight().winner()==winner&&c.fight().ally(owner)==0&&b.coins(owner)==9&&WestArrows.sold(b,c),
                "lost sale or army across save");
        var tag=c.save(new CompoundTag());
        var receipt=b.save(new CompoundTag()).getCompound("westArrows");
        check(receipt.hasUUID("owner")&&receipt.getUUID("owner").equals(owner)&&receipt.hasUUID("batch")&&
                receipt.getUUID("batch").equals(batch)&&receipt.getInt("index")==merchant&&receipt.getInt("side")==winner&&
                receipt.getLong("start")==c.started()&&receipt.getLong("end")==ended&&receipt.getLong("paid")==paid,
                "incorrect soldier on preserved receipt");
        tag.put("receipt",receipt);
        return tag;
    }

    private void next(Step value){age=0;clicked=-1;reply=null;step=value;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,int n,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,FRAMES.get(n));
        return !writing;
    }
    private boolean go(Minecraft mc,double x,double z,double r){
        if(walk.go(mc,x,z,r)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private boolean go(Minecraft mc,double x,double z){return go(mc,x,z,.26);}
    private RoadFighter unit(Minecraft mc){
        return customer>=0&&mc.level.getEntity(entity) instanceof RoadFighter u&&u.isAlive()&&u.getUUID().equals(recipient)?u:null;
    }
    private void purchase(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        boolean low=step==Step.BUY;
        mc.options.keyShift.setDown(low);
        boolean aim=walk.face(mc,11740.5,70.5,8206.5);
        if(clicked<0){
            if(age<10||!p.onGround()||!aim||!empty||shift!=low||p.isShiftKeyDown()!=low||
                    !p.getMainHandItem().isEmpty()||!(mc.hitResult instanceof BlockHitResult hit)||
                    !hit.getBlockPos().equals(SandArms.ARROWS))return;
            clicked=tick;
            mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
            return;
        }
        if(tick-clicked<9||reply==null)return;
        check(reply.equals(low?"bought":"cloth.arrows")&&bought==low,"wrong fletcher reply "+reply);
        int arrows=p.getInventory().countItem(Items.ARROW);
        if(photo(mc,shot,low?2:1,arrows==(low?12:0))){
            log("WEST_TRADE_SHOP step="+step+" at="+tick+" silver="+(low?5:6)+" arrows="+arrows);
            next(low?Step.OUT:Step.BUY);
        }
    }
    private void sale(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        boolean low=step==Step.SELL||step==Step.REPEAT;
        mc.options.keyShift.setDown(low);
        var u=unit(mc);
        if(u==null)return;
        boolean aim=walk.face(mc,u.getX(),u.getY()+1.1,u.getZ());
        if(clicked<0){
            if(age<11||!aim||!p.onGround()||!empty||shift!=low||p.isShiftKeyDown()!=low||
                    !p.getMainHandItem().isEmpty()||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=u)return;
            clicked=tick;
            check(!u.visibleEnemy()&&p.distanceTo(u)<3.3&&p.hasLineOfSight(u)&&
                    mc.gameMode.interact(p,u,InteractionHand.MAIN_HAND).consumesAction(),"winner refused interaction");
            return;
        }
        if(tick-clicked<10||reply==null)return;
        boolean quote=step==Step.ASK;
        String key=quote?"offer":step==Step.SELL?"paid":"done";
        check(reply.equals(key)&&sold!=quote,"wrong camp reply "+reply+" at "+step);
        int arrows=p.getInventory().countItem(Items.ARROW);
        int image=switch(step){case ASK->6;case SELL->7;case REPEAT->8;default->9;};
        if(photo(mc,shot,image,aim&&arrows==(quote?12:0))){
            log("WEST_TRADE_TOUCH batch="+batch+" step="+step+" index="+customer+" at="+tick+
                    " answer="+reply+" silver="+(sold?9:5)+" arrows="+arrows);
            next(switch(step){case ASK->Step.SELL;case SELL->Step.REPEAT;case REPEAT->Step.SAVE;default->Step.DONE;});
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE&&reload!=null){
            if(reload.rejoin(mc)){
                customer=entity=-1;recipient=null;next(Step.SEEK);
            }
            return false;
        }
        var p=mc.player;
        if(!fixture||p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(fault==null&&mc.options.renderDistance().get()>=8,"wrong view or interaction "+fault);
        if(++age%320==0)log("WEST_TRADE_WALK step="+step+" at="+tick+" feet="+p.position()+
                " batch="+batch+" ended="+ended+" index="+customer+" reply="+reply);
        check(age<1700&&tick<20000,"stalled "+step+" at="+tick+" feet="+p.position()+" reply="+reply);
        boolean aim;
        switch(step){
            case SOUTH->{
                if(p.getInventory().selected!=8&&age%12==1)KeyMapping.click(mc.options.keyHotbarSlots[8].getKey());
                if(go(mc,11721.5,8209.5))next(Step.TABLE);
            }
            case TABLE->{if(go(mc,11740.5,8209.5))next(Step.LOOK);}
            case LOOK->{
                aim=walk.face(mc,11739.2,71.5,8206.5);
                if(photo(mc,shot,0,aim&&age>=12&&p.getInventory().selected==8))next(Step.PRICE);
            }
            case PRICE,BUY->purchase(mc,shot);
            case OUT->{if(go(mc,11721.5,8209.5))next(Step.NORTH);}
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.LISTEN);}
            case LISTEN->{
                if(ended==0){walk.face(mc,11562.5,72.3,7996.5);break;}
                var w=AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(134,123));
                if(w!=null){driver=w.getId();next(Step.DESK);}
            }
            case DESK->{
                if(!(mc.screen instanceof WaystationClient.Desk ui)||age<8)break;
                var o=ui.offer;var news=ui.newsButton();
                check(deskClicks==1&&fieldClicks==0&&o.actor()==driver&&o.npc().equals(coach)&&
                        ui.actor.getUUID().equals(coach)&&Waystation.id(134,123).equals(ui.actor.identity())&&
                        o.from()==134&&o.to()==123&&o.cash()==5&&!o.busy()&&
                        news!=null&&news.active&&news.visible&&
                        ui.getChildAt(news.getX()+news.getWidth()/2,news.getY()+news.getHeight()/2).orElse(null)==news,
                        "hidden news or wrong coach");
                if(photo(mc,shot,3,true)){next(Step.NEWS);AtlasSmokeHunt.press(ui,news);}
            }
            case NEWS->{
                if(photo(mc,shot,4,mc.screen==null&&hints==1&&announcement!=null&&age>=10)){
                    log("WEST_TRADE_NEWS batch="+batch+" coach=134-123 at="+tick+" arrows=12 price=4 silver=5 desk="+deskClicks+" camp="+fieldClicks);
                    next(Step.BEND);
                }
            }
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(go(mc,WATCH.x,7998.78))next(Step.PERCH);}
            case PERCH->{if(go(mc,WATCH.x,WATCH.z))next(Step.CAMP);}
            case CAMP->{
                var u=unit(mc);
                aim=u!=null&&walk.face(mc,u.getX(),u.getEyeY(),u.getZ());
                if(photo(mc,shot,5,aim&&p.hasLineOfSight(u)&&age>=15))next(Step.APPROACH);
            }
            case APPROACH,SEEK->{
                var u=unit(mc);
                if(u!=null&&go(mc,u.getX(),u.getZ(),2.24))next(step==Step.APPROACH?Step.ASK:Step.AGAIN);
            }
            case ASK,SELL,REPEAT,AGAIN->sale(mc,shot);
            case SAVE->{
                if(age>8&&!p.isShiftKeyDown()&&p.onGround())
                    reload=AtlasSmokeFreeMarchSave.westTrade(mc,save,scratch,seed,this);
            }
            case DONE->{return age>6;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var l=p.serverLevel();var c=WestCampaign.get(l);
        snapshot(VoyageBook.get(l),c,l.getGameTime(),l.getDayTime());
        check(fault==null&&step==Step.DONE&&reload.done()&&stockClicks==2&&deskClicks==1&&fieldClicks==4&&bought&&sold&&
                hints==1&&c.result().getString().equals(announcement)&&p.getInventory().isEmpty()&&p.getHealth()==20&&
                (customer!=merchant||c.fight().alive(winner)==1),"incomplete merchant trip "+fault);
        log("REGIONAL_WEST_TRADE_OK batch="+batch+" side="+winner+" first="+merchant+" second="+customer+
                " shop=2 camp=4 arrows=0 profit=3 silver=9 hp=20 neutral=true rejoined=true walked="+metres);
    }
}
