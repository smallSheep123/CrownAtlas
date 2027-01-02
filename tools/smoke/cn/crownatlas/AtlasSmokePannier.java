package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BendJourney.*;

/** Optional stages of the ordinary bend walk. Buying arrows in Sandford
 * misses the initial departure, so wait for the second real caravan.
 * No inventory fixtures, clock changes, entity placement or damage edits. */
final class AtlasSmokePannier {
    static final List<String> SHOTS=List.of("price","arrows","look","offer","warn","train","terrace","result",
            "ask","bread","back","repeat","meal");
    private static final String COUNTER="journey.crownatlas.sand.",PACKET="journey.crownatlas.bend.pack.";
    private enum Phase { SOUTH,TABLE,PRICE,BUY,OUT,WAIT,HIGHWAY,ASK,TRADE,CHECK,EAT,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Phase phase=Phase.SOUTH;
    private volatile boolean shift,bought,paid,ate;
    private volatile String fault,reply;
    private volatile int tables,clicks;
    private int age,notices,asks,receipts,repeats,hunger=-1,after=-1,body=-1;
    private long sent=-1,offered=-1;
    private UUID mule;

    void message(TranslatableContents m){
        var key=m.getKey();
        if(key.equals(COUNTER+"cloth.arrows")||key.equals(COUNTER+"bought"))reply=key.substring(COUNTER.length());
        if(!key.startsWith(PACKET))return;
        String action=key.substring(PACKET.length());
        if(action.equals("notice")){notices++;return;}
        if(action.equals("ask")||action.equals("paid")){
            var args=m.getArgs();
            if(args.length!=2||!"4".equals(String.valueOf(args[0]))||!"2".equals(String.valueOf(args[1])))
                fault="wrong exchange rate";
        }
        switch(action){
            case "ask" -> asks++;
            case "paid" -> receipts++;
            case "done" -> repeats++;
            default -> fault="unexpected reply "+action;
        }
        reply=action;
    }
    void table(PlayerInteractEvent.RightClickBlock e,ServerPlayer p){
        if(!e.getPos().equals(SandArms.ARROWS)||e.getHand()!=InteractionHand.MAIN_HAND)return;
        int n=++tables;
        if(n>2||phase!=(n==1?Phase.PRICE:Phase.BUY)||p.isShiftKeyDown()!=(n==2)||!p.getInventory().isEmpty()||
                !p.onGround()||p.distanceToSqr(11740.5,70,8209.5)>1||!SandArms.supplied(p.serverLevel())||
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())!=6)fault="not buying from the fletcher";
    }
    void inspect(PlayerInteractEvent.EntityInteract e,ServerPlayer p,RoadMule target,BendJourney run){
        long t=p.level().getGameTime();
        int n=++clicks;
        if(n==1){mule=target.getUUID();body=target.getId();offered=t;}
        if(n>3||phase!=(n==1?Phase.ASK:n==2?Phase.TRADE:Phase.CHECK)||
                e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty()||!p.onGround()||
                p.isShiftKeyDown()!=(n==2)||p.distanceToSqr(target)>3.5*3.5||!p.hasLineOfSight(target)||
                !target.getUUID().equals(mule)||(body!=target.getId())!=(n==3)||run.scene.body(PACK)!=target||
                run.result()!=Result.SAFE||!run.warned()||run.start()!=PERIOD||run.alive(false)!=2||
                !BendPannier.arrived(run,t,target.position())||n==2&&(t-offered<8||t-offered>200))
            fault="invalid mule interaction "+n;
        log("PANNIER_HAND batch="+run.batch()+" at="+t+" mule="+target.getUUID()+" index="+n+" low="+p.isShiftKeyDown());
    }
    private static boolean contains(ServerPlayer p,int arrows,int bread){
        var pack=p.getInventory();
        if(pack.countItem(Items.ARROW)!=arrows||pack.countItem(Items.BREAD)!=bread||
                p.containerMenu!=p.inventoryMenu||!p.inventoryMenu.getCarried().isEmpty())return false;
        for(int i=0;i<pack.getContainerSize();i++){
            var s=pack.getItem(i);
            if(!s.isEmpty()&&(s.hasTag()||!s.is(Items.BREAD)&&!s.is(Items.ARROW)))return false;
        }
        return true;
    }
    void sample(ServerPlayer p,VoyageBook b,BendJourney r){
        var who=p.getUUID();long cash=b.coins(who);
        shift=p.isShiftKeyDown();
        if(!bought&&cash!=6){
            check(phase==Phase.BUY&&tables==2&&cash==5&&contains(p,12,0)&&RoadLoad.read(p,b).grams()==600,
                    "invalid purchase");
            bought=true;
            log("PANNIER_SHOP silver=5 arrows=12 grams=600 at="+p.level().getGameTime());
        }
        if(!paid&&BendPannier.sold(p.getPersistentData(),who,r)){
            check(phase==Phase.TRADE&&clicks==2&&bought&&cash==5&&contains(p,8,2)&&RoadLoad.read(p,b).grams()==1200,
                    "barter without exchange");
            paid=true;
            log("PANNIER_TRADE batch="+r.batch()+" silver=5 arrows=8 bread=2 grams=1200");
        }
        if(paid&&!ate&&p.getInventory().countItem(Items.BREAD)<2){
            after=p.getFoodData().getFoodLevel();
            check(phase==Phase.EAT&&clicks==3&&after>hunger&&hunger>0&&
                    p.getStats().getValue(Stats.ITEM_USED.get(Items.BREAD))==1,"food not eaten naturally");
            ate=true;
        }
        check(fault==null&&cash==(bought?5:6)&&contains(p,paid?8:bought?12:0,paid?ate?1:2:0)&&
                (!paid||BendPannier.sold(p.getPersistentData(),who,r)),"changed delivery "+phase+" "+fault);
    }
    boolean saved(ServerPlayer p,VoyageBook b){
        return paid&&!ate&&contains(p,8,2)&&b.coins(p.getUUID())==5&&
                BendPannier.sold(p.getPersistentData(),p.getUUID(),BendJourney.get(p.serverLevel()));
    }
    boolean disk(CompoundTag player,BendJourney r,UUID who,VoyageBook b){
        var slots=player.getList("Inventory",Tag.TAG_COMPOUND);
        int arrows=0,bread=0;
        for(int i=0;i<slots.size();i++){
            var s=ItemStack.of(slots.getCompound(i));
            if(s.hasTag())return false;
            if(s.is(Items.ARROW))arrows+=s.getCount();
            if(s.is(Items.BREAD))bread+=s.getCount();
        }
        if(slots.size()!=2||arrows!=8||bread!=2||b.locked()||b.coins(who)!=5||
                !BendPannier.sold(player.getCompound("ForgeData"),who,r))return false;
        log("PANNIER_DISK batch="+r.batch()+" silver=5 arrows=8 bread=2 paid=true");
        return true;
    }
    private void next(){
        phase=Phase.values()[phase.ordinal()+1];age=0;sent=-1;reply=null;
    }
    private boolean go(Minecraft mc,double x,double z){
        var p=mc.player;
        boolean at=walk.go(mc,x,z,.27);
        if(mc.options.keyUp.isDown())mc.options.keyJump.setDown(p.onGround()&&p.horizontalCollision);
        return at&&p.onGround();
    }
    boolean shop(Minecraft mc,long t,BooleanSupplier photo){
        var p=mc.player;
        age++;
        switch(phase){
            case SOUTH->{
                if(p.getInventory().selected!=8&&age%12==1)KeyMapping.click(mc.options.keyHotbarSlots[8].getKey());
                if(go(mc,11721.5,8209.5))next();
            }
            case TABLE->{if(go(mc,11740.5,8209.5))next();}
            case PRICE,BUY->{
                boolean low=phase==Phase.BUY;
                mc.options.keyShift.setDown(low);
                boolean aim=walk.face(mc,11740.5,70.5,8206.5);
                if(sent<0){
                    if(age<10||!p.onGround()||!aim||shift!=low||p.isShiftKeyDown()!=low||p.getInventory().selected!=8||
                            !p.getMainHandItem().isEmpty()||!(mc.hitResult instanceof BlockHitResult hit)||
                            !hit.getBlockPos().equals(SandArms.ARROWS))return false;
                    sent=t;mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
                }else if(t-sent>=10&&bought==low&&p.getInventory().countItem(Items.ARROW)==(low?12:0)&&
                        (low?"bought":"cloth.arrows").equals(reply)&&photo.getAsBoolean())next();
            }
            case OUT->{if(go(mc,11721.5,8209.5))next();}
            case WAIT->{
                walk.face(mc,11765.5,70.5,8209.5);
                if(t>=4750&&bought&&p.onGround()){next();return true;}
            }
            default->throw new IllegalStateException("not shopping "+phase);
        }
        return false;
    }
    private boolean touch(Minecraft mc,Mob pack,long now,BooleanSupplier photo){
        var p=mc.player;boolean low=phase==Phase.TRADE;
        mc.options.keyShift.setDown(low);
        if(pack==null)return false;
        boolean aim=walk.face(mc,pack.getX(),pack.getEyeY()-.35,pack.getZ());
        if(sent<0){
            if(age<12||!aim||!p.onGround()||shift!=low||p.isShiftKeyDown()!=low||!p.getMainHandItem().isEmpty()||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=pack)return false;
            check(p.distanceTo(pack)<3.45&&p.hasLineOfSight(pack)&&
                    mc.gameMode.interact(p,pack,InteractionHand.MAIN_HAND).consumesAction(),"inaccessible pannier");
            sent=now;
        }else if(now-sent>=12&&(phase==Phase.ASK?"ask":low?"paid":"done").equals(reply)&&
                p.getInventory().countItem(Items.BREAD)==(phase==Phase.ASK?0:2)&&photo.getAsBoolean()){
            next();return true;
        }
        return false;
    }
    boolean negotiate(Minecraft mc,Mob pack,long now,BooleanSupplier photo){
        age++;
        if(phase==Phase.HIGHWAY){
            var at=BendRoad.point(1853,3.08);
            if(go(mc,at.x,at.z)&&notices==1&&pack!=null&&pack.distanceTo(mc.player)<3.3)next();
            return false;
        }
        return touch(mc,pack,now,photo)&&phase==Phase.CHECK;
    }
    boolean retry(Minecraft mc,Mob pack,long now,BooleanSupplier photo){
        var p=mc.player;age++;
        if(phase==Phase.CHECK){
            if(touch(mc,pack,now,photo))hunger=p.getFoodData().getFoodLevel();
            return false;
        }
        mc.options.keyUse.setDown(false);
        if(!p.getMainHandItem().is(Items.BREAD)){
            for(int slot=0;slot<9;slot++)if(p.getInventory().getItem(slot).is(Items.BREAD)&&age%10==1)
                KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
            return false;
        }
        if(!walk.face(mc,11175,114,8050))return false;
        if(!ate&&p.getMainHandItem().getCount()==2){
            mc.options.keyUse.setDown(true);
            if(!p.isUsingItem())mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
        }else if(ate&&p.getMainHandItem().getCount()==1&&p.getFoodData().getFoodLevel()>hunger&&photo.getAsBoolean()){
            next();return true;
        }
        return false;
    }
    void verify(ServerPlayer p,BendJourney r,UUID expected){
        check(phase==Phase.DONE&&fault==null&&bought&&paid&&ate&&mule.equals(expected)&&tables==2&&clicks==3&&
                notices==1&&asks==1&&receipts==1&&repeats==1&&contains(p,8,1)&&r.start()==PERIOD&&
                RoadLoad.read(p,VoyageBook.get(p.serverLevel())).grams()==800&&
                BendPannier.sold(p.getPersistentData(),p.getUUID(),r),"incomplete pannier proof "+fault);
        log("PANNIER_OK batch="+r.batch()+" mule="+mule+" orders=1 bread=1 arrows=8 grams=800 "+
                "hunger="+hunger+"->"+after+" soldOut=true silver=5 fixture=false");
    }
}
