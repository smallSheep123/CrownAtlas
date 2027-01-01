package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** The white sample on Greenfields' existing striped stall. Only a private
 * game runs the shop, so the date of a sale can travel with the inventory. */
final class RugStall {
    private RugStall(){}
    static final String ID="green/weaver",STAMP="crownatlas:rug_day";
    static final int PRICE=2;
    static final BlockPos SAMPLE=new BlockPos(-10,84,36);
    private static final BlockPos STAND=SAMPLE.south().below();
    private static final Map<ServerPlayer,Visit> visits=new WeakHashMap<>();
    private static final class Visit {
        boolean shown;
        long last=-10;
        Quote quote;
    }
    record Quote(UUID customer,long day,long time,long cash){}
    enum Result { OFFER,PAID,SOLD,POOR,FULL,CLOSED,CHANGED }

    static void register(){MinecraftForge.EVENT_BUS.addListener(RugStall::click);}
    static Component text(String key,Object... args){
        return Component.translatable("journey.crownatlas.rug."+key,args);
    }
    static long day(long clock){
        // The village opens at tick 23000. Midnight or tick zero cannot
        // restock the same morning's counter a second time.
        return clock/24000+(clock%24000>=23000?1:0);
    }
    static boolean sold(CompoundTag root,long clock){
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        return data.contains(STAMP,Tag.TAG_LONG)&&data.getLong(STAMP)>=day(clock);
    }
    static Result trade(VoyageBook book,UUID who,CompoundTag root,long clock,long now,
                        boolean confirm,Quote seen,BooleanSupplier give){
        if(book.locked()||clock<0||now<0||!HouseholdPlan.daytime(clock))return Result.CLOSED;
        var key=Player.PERSISTED_NBT_TAG;
        if(root.contains(key)&&!root.contains(key,Tag.TAG_COMPOUND))return Result.CLOSED;
        var data=root.getCompound(key);
        if(data.contains(STAMP)&&(!data.contains(STAMP,Tag.TAG_LONG)||data.getLong(STAMP)<0))return Result.CLOSED;
        if(sold(root,clock))return Result.SOLD;
        long cash=book.coins(who);
        if(!confirm)return Result.OFFER;
        if(seen==null||!seen.customer().equals(who)||seen.day()!=day(clock)||seen.cash()!=cash||
                seen.time()<0||now<=seen.time()||now-seen.time()>200)return Result.CHANGED;
        if(cash<PRICE)return Result.POOR;
        if(!give.getAsBoolean())return Result.FULL;
        book.credit(who,-PRICE);
        data.putLong(STAMP,day(clock));
        root.put(key,data);
        return Result.PAID;
    }

    static boolean present(ServerLevel l){
        return l.isPositionEntityTicking(SAMPLE)&&l.getBlockState(SAMPLE).is(Blocks.WHITE_CARPET)&&
                l.getBlockState(SAMPLE.below()).is(Blocks.STRIPPED_OAK_LOG)&&
                l.getBlockState(STAND.above(4)).is(Blocks.RED_WOOL)&&
                l.getBlockState(STAND.above(4).east()).is(Blocks.WHITE_WOOL);
    }
    static Wayfarer keeper(ServerLevel l){
        return l.getEntity(Wayfarer.stableId(l,ID)) instanceof Wayfarer w&&ID.equals(w.identity())?w:null;
    }
    private static boolean customer(ServerPlayer p){
        return p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&!p.isPassenger()&&!p.isSleeping()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL;
    }
    // Called by Travellers.population, including its last empty-world pass.
    static void tick(ServerLevel l){
        if(!l.players().isEmpty()&&l.getGameTime()%10!=0)return;
        var p=RoadCamp.single(l)?l.players().get(0):null;
        var w=keeper(l);
        if(p==null||!STAND.closerToCenterThan(p.position(),64)||!present(l)){
            if(w!=null)w.discard();
            return;
        }
        if(!HouseholdPlan.daytime(l.getDayTime())){
            if(w!=null){
                if(!StreetLifeGround.visible(l,w.position()))w.discard();
                else {w.releaseCustomer();w.setActivity(Wayfarer.Activity.REST);}
            }
            return;
        }
        if(w==null){
            var foot=Vec3.atBottomCenterOf(STAND);
            w=Wayfarer.create(l,Wayfarer.Role.NETTER,ID);
            w.moveTo(foot.x,foot.y,foot.z,180,0);
            w.setYHeadRot(180);w.setYBodyRot(180);w.setInvulnerable(true);
            if(!l.getBlockState(STAND.below()).is(Blocks.COARSE_DIRT)||!l.noCollision(w)||
                    !l.getEntities(w,w.getBoundingBox(),e->e instanceof LivingEntity&&e.isAlive()&&!e.isSpectator()).isEmpty()||
                    !l.addFreshEntity(w))return;
        }
        if(!w.isAlive())return;
        w.noticeCustomer(p);
        if(customer(p)&&SAMPLE.closerToCenterThan(p.getEyePosition(),12)&&p.getZ()<37){
            var v=visits.computeIfAbsent(p,k->new Visit());
            if(!v.shown&&StoneFerry.reachable(p,SAMPLE)){
                p.displayClientMessage(text("hint"),true);
                v.shown=true;
            }
        }
    }
    private static boolean give(ServerPlayer p){
        var inv=p.getInventory();
        var rug=new ItemStack(Items.RED_CARPET);
        int slot=-1;
        for(int i=0;i<inv.items.size();i++){
            if(i==inv.selected)continue; // leave the paying hand empty
            var stack=inv.items.get(i);
            if(stack.isEmpty()){if(slot<0)slot=i;}
            else if(ItemStack.isSameItemSameTags(stack,rug)&&stack.getCount()<stack.getMaxStackSize()){
                stack.grow(1);return true;
            }
        }
        if(slot<0)return false;
        inv.setItem(slot,rug);
        return true;
    }
    private static void click(PlayerInteractEvent.RightClickBlock e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!SAMPLE.equals(e.getPos())||
                !p.getMainHandItem().isEmpty())return;
        var l=p.serverLevel();
        if(!HouseSite.active(l)||!RoadCamp.single(l)||!present(l))return;
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        if(e.getHand()!=InteractionHand.MAIN_HAND||!customer(p)||p.isUsingItem()||
                p.containerMenu!=p.inventoryMenu||!SAMPLE.closerToCenterThan(p.getEyePosition(),5)||
                !StoneFerry.reachable(p,SAMPLE))return;
        long now=l.getGameTime(),clock=l.getDayTime();
        var v=visits.computeIfAbsent(p,k->new Visit());
        if(now-v.last<5)return;
        var seen=v.quote;
        v.shown=true;v.last=now;v.quote=null;
        var w=keeper(l);
        if(w==null||!w.isAlive()||w.isSleeping()||!STAND.closerToCenterThan(w.position(),1.5)||
                w.distanceToSqr(p)>36||!w.hasLineOfSight(p)){
            p.displayClientMessage(text("closed"),true);return;
        }
        var book=VoyageBook.get(l);
        var who=p.getUUID();
        var result=trade(book,who,p.getPersistentData(),clock,now,p.isShiftKeyDown(),seen,()->give(p));
        if(result==Result.OFFER){
            v.quote=new Quote(who,day(clock),now,book.coins(who));
            p.displayClientMessage(text("offer",PRICE,v.quote.cash()),true);
        }else if(result==Result.PAID){
            p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();FreightWire.sync(p);
            p.displayClientMessage(text("paid",book.coins(who)),true);
        }else p.displayClientMessage(text(result.name().toLowerCase(java.util.Locale.ROOT)),true);
    }
}
