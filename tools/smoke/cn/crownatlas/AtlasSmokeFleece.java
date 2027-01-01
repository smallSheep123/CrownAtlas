package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.conflict.Conflict.Phase.TRUCE;

/** Continue the complete hunt, including its first genuine logout. Return
 * via the same spur on foot. No supplied goods, clock calls or combat aid. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFleece implements AtlasSmokeRegional {
    private enum Step { HUNT, HANDOFF, WALK, SHED, OFFER, SELL, DONE, RETRY, RIGHT, PRICE, BUY, SAVE, PACK, LEFT, CLOSED, FINISH, WAGON }
    private static final String TEXT="journey.crownatlas.sand.";
    private static final BlockPos WOOL=SandArms.FORGE.west(),TABLE=SandArms.FORGE.east(2);
    private static final int[][] ROUTE={
            {11559,8281},{11576,8297},{11585,8299},{11585,8310},{11637,8310},
            {11665,8310},{11665,8280},{11695,8280},{11713,8280},{11713,8288},
            {11728,8292},{11724,8260},{11721,8214},{11721,8209},{11737,8209}};
    private static volatile WeakReference<AtlasSmokeFleece> active=new WeakReference<>(null);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final List<String> frames;
    private final AtlasSmokeSandWagon wagon;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private AtlasSmokeAbbey first;
    private AtlasSmokeStalk hunt;
    private AtlasSmokeStalk.Handoff goods;
    private AtlasSmokeFreeMarchSave reload;
    private Vec3 feet;
    private double walked,planned;
    private volatile UUID batch;
    private volatile boolean ready,shift,empty,sold,bought;
    private volatile int arrows;
    private volatile long now,clicked=-1;
    private volatile String reply;
    private volatile Step step=Step.HUNT;
    private int node,age,clicks;
    private boolean writing;

    AtlasSmokeFleece(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeFleece(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeSandWagon wagon){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        this.wagon=wagon;
        hunt=new AtlasSmokeStalk(p,save,scratch,seed);
        first=new AtlasSmokeAbbey(p,save,scratch,seed,hunt);
        var camp=Stream.of("shed","offer","sold","done","arrows","bought","reload","closed")
                .map(n->"regional_abbey_fleece_"+n);
        frames=Stream.concat(first.frames().stream(),wagon==null?camp:Stream.concat(camp.limit(2),wagon.frames())).toList();
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return frames;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        if(a.wagon!=null&&(a.clicked>=0||a.step==Step.WAGON))a.wagon.message(t);
        if(a.clicked<0)return;
        String key=t.getKey();
        if(key.startsWith(TEXT+"cloth.")||key.equals(TEXT+"bought"))a.reply=key.substring(TEXT.length());
    }

    private boolean bow(ItemStack item){
        return item.is(Items.BOW)&&item.getCount()==1&&item.hasCustomHoverName()&&
                item.getHoverName().getContents() instanceof TranslatableContents n&&
                n.getKey().equals("journey.crownatlas.abbey.bow")&&item.getMaxDamage()-item.getDamageValue()==64-goods.shots();
    }
    private void neutral(VoyageBook b,SandFront f){
        check(!b.locked()&&!f.locked()&&b.escorts.live(owner)==null&&f.allegiance(owner)==0&&
                !b.wages.earned(owner,f.batch(),1)&&!b.wages.earned(owner,f.batch(),2),"unexpected aid or allegiance");
    }
    private boolean at(ServerPlayer p,BlockPos counter){
        return p.onGround()&&p.distanceToSqr(counter.getX()+.5,70,8209.5)<1&&p.getInventory().selected==8&&
                p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty();
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.HUNT){first.sample(p);return;}
        if(p.isRemoved())return;
        if(step==Step.SAVE){shift=p.isShiftKeyDown();return;}
        if(step==Step.HANDOFF){
            first.verify(p);
            goods=hunt.handoff();
            check(goods!=null&&owner.equals(goods.owner()),"wrong hunt");
            first=null;hunt=null;
            feet=p.position();arrows=goods.arrows();
            // The spared animal does not always stand at the spring.
            // Bound the walk from the actual first-login observation point.
            double x=feet.x,z=feet.z;
            for(var point:ROUTE){
                planned+=Math.hypot(point[0]+.5-x,point[1]+.5-z);
                x=point[0]+.5;z=point[1]+.5;
            }
            planned+=6; // over to the fletcher and back to the buyer
            step=Step.WALK;return;
        }
        var l=p.serverLevel();var b=VoyageBook.get(l);var f=SandFront.get(l);var bag=p.getInventory();
        long t=l.getGameTime();
        if(step==Step.WAGON){
            if(wagon.saving())return;
            neutral(b,f);
            check(owner.equals(p.getUUID())&&batch.equals(f.batch())&&t>=now&&
                    bag.countItem(Items.MUTTON)==goods.meat()&&bow(bag.getItem(0))&&bag.countItem(Items.BOW)==1&&
                    bag.countItem(Items.ARROW)==arrows&&owner.equals(AbbeyClaim.get(l).owner())&&
                    BowLesson.progress(p.getPersistentData(),owner)==0,"lost original hunt");
            now=t;
            wagon.sample(p,b,f);
            return;
        }
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&
                !p.getAbilities().mayfly&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.isPassenger()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==t&&t>=now&&
                owner.equals(AbbeyClaim.get(l).owner())&&BowLesson.progress(p.getPersistentData(),owner)==0,"unexpected help");
        neutral(b,f);
        double d=p.position().subtract(feet).horizontalDistance();
        check(d<1.65&&Math.abs(feet.y-p.getY())<1.65,"return interrupted "+feet+" -> "+p.position());
        walked+=d;feet=p.position();
        if(batch==null)batch=f.batch();
        if(batch!=null)check(batch.equals(f.batch()),"changed field during return");
        long cash=b.coins(owner);
        int ammo=bag.countItem(Items.ARROW);
        // Misses may be retrieved naturally leaving the meadow, never the killing arrow.
        if(step==Step.WALK&&ammo>arrows&&ammo<12)arrows=ammo;
        if(!sold&&cash!=6){
            check(step==Step.SELL&&clicked>=0&&p.isShiftKeyDown()&&at(p,WOOL)&&cash==8&&f.phase()==TRUCE,
                    "sale outside the quoted counter");
            sold=true;
        }
        if(sold&&!bought&&cash!=8){
            check(step==Step.BUY&&clicked>=0&&p.isShiftKeyDown()&&at(p,TABLE)&&cash==7&&f.phase()==TRUCE,
                    "purchase outside the quoted counter");
            bought=true;
        }
        check(cash==(bought?7:sold?8:6)&&b.fleece.filled(f)==sold&&bag.countItem(Items.BROWN_WOOL)==(sold?0:1)&&
                bag.countItem(Items.MUTTON)==goods.meat()&&bow(bag.getItem(0))&&bag.countItem(Items.BOW)==1&&
                ammo==arrows+(bought?12:0),"changed wool, funds, bow or ammunition");
        ready=f.phase()==TRUCE&&f.remaining(t)>0;
        if(step!=Step.WALK&&step!=Step.SHED)check(ready,"left natural truce");
        if(ready){
            var ask=b.fleece.quote(b,f,owner,t);
            check(sold?ask==null:ask!=null&&ask.price()==2&&ask.silver()==6,"wrong wool demand");
        }
        shift=p.isShiftKeyDown();empty=bag.selected==8&&p.getMainHandItem().isEmpty();
        now=t;
    }

    private CompoundTag receipt(CompoundTag raw,VoyageBook b,SandFront f,long t){
        neutral(b,f);
        var r=FleeceOrder.Receipt.read(raw.getCompound("sandFleece"));
        check(raw.getInt("version")==22&&r.silver()==(wagon==null?2:wagon.price())&&owner.equals(r.owner())&&batch.equals(r.batch())&&
                f.world().equals(r.field())&&batch.equals(f.batch())&&r.opened()==f.opened()&&r.ceased()==f.tick()&&
                r.paid()<=t&&f.phase()==TRUCE&&f.remaining(t)>0&&b.coins(owner)==(wagon==null?7:wagon.cash())&&
                b.fleece.filled(f)&&b.fleece.quote(b,f,owner,t)==null,"invalid truce receipt");
        return r.write();
    }
    CompoundTag inventory(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var bag=p.getInventory();
        check((wagon==null?sold&&bought&&at(p,TABLE):wagon.delivered(p))&&
                !p.isShiftKeyDown()&&bow(bag.getItem(0))&&bag.countItem(Items.BOW)==1&&
                bag.countItem(Items.MUTTON)==goods.meat()&&bag.countItem(Items.ARROW)==arrows+(wagon==null?12:0)&&
                bag.countItem(Items.BROWN_WOOL)==0&&owner.equals(AbbeyClaim.get(l).owner())&&
                BowLesson.progress(p.getPersistentData(),owner)==0,"wrong fletcher pack");
        return receipt(b.save(new CompoundTag()),b,SandFront.get(l),l.getGameTime());
    }
    void disk(CompoundTag player,CompoundTag coin,SandFront f,long t,CompoundTag expected){
        int ammo=0,meat=0,bows=0;
        for(var tag:player.getList("Inventory",Tag.TAG_COMPOUND)){
            var item=ItemStack.of((CompoundTag)tag);
            if(item.is(Items.ARROW))ammo+=item.getCount();
            else if(item.is(Items.MUTTON))meat+=item.getCount();
            else if(bow(item))bows++;
            else throw new IllegalStateException("foreign item after sale "+item);
        }
        check(player.getInt("SelectedItemSlot")==8&&ammo==arrows+(wagon==null?12:0)&&meat==goods.meat()&&bows==1&&
                BowLesson.progress(player.getCompound("ForgeData"),owner)==0&&
                receipt(coin,VoyageBook.read(coin),f,t).equals(expected),"changed sale, inventory or receipt on disk");
        log((wagon==null?"FLEECE":"WAGON")+"_DISK world="+scratch+" owner="+owner+" batch="+batch+
                " silver="+(wagon==null?7:wagon.cash())+" wool=0 meat="+meat+" arrows="+ammo);
    }

    private void next(Step s){clicked=-1;reply=null;age=0;step=s;}
    private boolean go(Minecraft mc,double x,double z){
        boolean reached=walk.go(mc,x,z,.31);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return reached&&mc.player.onGround();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,String key,boolean visible){
        if(!writing&&!visible)return false;
        writing=!capture.test(mc,"regional_abbey_fleece_"+key);
        return !writing;
    }
    private void click(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        boolean low=step==Step.SELL||step==Step.RETRY||step==Step.BUY;
        var block=step==Step.PRICE||step==Step.BUY?TABLE:WOOL;
        mc.options.keyShift.setDown(low);
        boolean aim=walk.face(mc,block.getX()+.5,70.5,8206.5);
        if(clicked<0){
            if(age<10||!ready||!aim||!empty||shift!=low||p.isShiftKeyDown()!=low||!p.getMainHandItem().isEmpty()||
                    !(mc.hitResult instanceof BlockHitResult hit)||!block.equals(hit.getBlockPos()))return;
            clicked=now;clicks++;
            mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
            return;
        }
        if(reply==null||now-clicked<8)return;
        String want=switch(step){
            case OFFER->"cloth.offer";case SELL->"cloth.sold";case PRICE->"cloth.arrows";
            case BUY->"bought";default->"cloth.done";};
        check(want.equals(reply)&&sold==(clicks>=2)&&bought==(clicks>=6),"unexpected reply "+reply+" at "+step);
        String frame=switch(step){
            case OFFER->"offer";case SELL->"sold";case DONE->"done";case PRICE->"arrows";
            case BUY->"bought";default->"closed";};
        int ammo=arrows+(bought?12:0);
        if(p.getInventory().countItem(Items.ARROW)!=ammo||p.getInventory().countItem(Items.BROWN_WOOL)!=(sold?0:1))return;
        if(step!=Step.RETRY&&!photo(mc,capture,frame,aim))return;
        log("FLEECE_TRADE n="+clicks+" shift="+low+" reply="+reply+" silver="+(bought?7:sold?8:6)+
                " wool="+(sold?0:1)+" arrows="+ammo+" batch="+batch);
        mc.options.keyShift.setDown(false);
        next(switch(step){
            case OFFER->wagon==null?Step.SELL:Step.WAGON;case SELL->Step.DONE;case DONE->Step.RETRY;case RETRY->Step.RIGHT;
            case PRICE->Step.BUY;case BUY->Step.SAVE;case CLOSED->Step.FINISH;
            default->throw new IllegalStateException("not at a counter");});
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.WAGON)return wagon.drive(mc,capture,()->AtlasSmokeFreeMarchSave.trade(mc,save,scratch,seed,this));
        if(step==Step.HUNT){
            if(first.drive(mc,capture))next(Step.HANDOFF);
            return false;
        }
        if(step==Step.HANDOFF)return false;
        if(step==Step.SAVE&&reload!=null){
            if(reload.rejoin(mc))next(Step.PACK);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(++age%200==0)log("FLEECE_WAIT step="+step+" point="+node+" at="+p.position()+" reply="+reply+" truce="+ready);
        check(age<(step==Step.SHED?3250:700),"return stalled at "+step+" "+node+" "+p.position()+" reply="+reply);
        switch(step){
            case WALK->{
                if(p.getInventory().selected!=8&&age%10==1)KeyMapping.click(mc.options.keyHotbarSlots[8].getKey());
                var point=ROUTE[node];
                if(go(mc,point[0]+.5,point[1]+.5)){
                    age=0;
                    if(++node==ROUTE.length)next(Step.SHED);
                }
            }
            case SHED->{
                boolean visible=walk.face(mc,11738.8,71,8206.5)&&mc.level.getBlockState(WOOL).is(Blocks.BROWN_WOOL)&&
                        mc.level.getBlockState(TABLE).is(Blocks.FLETCHING_TABLE);
                if(photo(mc,capture,"shed",visible&&ready&&age>=14&&empty)){
                    log("FLEECE_SHED batch="+batch+" truce=true silver=6 wool=1 arrows="+arrows+" feet="+p.position());
                    next(Step.OFFER);
                }
            }
            case RIGHT->{if(go(mc,11740.5,8209.5))next(Step.PRICE);}
            case LEFT->{if(go(mc,11737.5,8209.5))next(Step.CLOSED);}
            case SAVE->{
                if(age>=10&&!shift&&!p.isShiftKeyDown()&&p.onGround())
                    reload=AtlasSmokeFreeMarchSave.trade(mc,save,scratch,seed,this);
            }
            case PACK->{
                if(age<10||!p.onGround())break;
                if(mc.screen==null){KeyMapping.click(mc.options.keyInventory.getKey());break;}
                if(!photo(mc,capture,"reload",mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen&&
                        p.getInventory().countItem(Items.BROWN_WOOL)==0&&p.getInventory().countItem(Items.ARROW)==arrows+12))break;
                mc.screen.onClose();next(Step.LEFT);
            }
            case OFFER,SELL,DONE,RETRY,PRICE,BUY,CLOSED->{
                click(mc,capture);
                if(step==Step.FINISH)return true;
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        if(wagon!=null){
            check(step==Step.WAGON&&clicks==1&&!sold&&!bought&&node==ROUTE.length&&walked>=planned-18&&
                    walked>304&&walked<504,"incomplete walk to the shed");
            inventory(p);
            wagon.verify(p,batch);
            active.clear();
            return;
        }
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(step==Step.FINISH&&clicks==7&&reload.done()&&sold&&bought&&at(p,WOOL)&&!p.isShiftKeyDown()&&
                node==ROUTE.length&&walked>=planned-12&&walked>310&&walked<510&&p.getInventory().countItem(Items.ARROW)==arrows+12&&
                p.getInventory().countItem(Items.BROWN_WOOL)==0&&p.getInventory().countItem(Items.MUTTON)==goods.meat(),
                "incomplete return "+walked);
        receipt(b.save(new CompoundTag()),b,SandFront.get(l),l.getGameTime());
        active.clear();
        log("REGIONAL_FLEECE_OK batch="+batch+" silver=7 wool=0 arrows="+(arrows+12)+
                " meat="+goods.meat()+" reloads=2 neutral=true fixture=false nodes="+node+" planned="+planned+" walked="+walked);
    }
}
