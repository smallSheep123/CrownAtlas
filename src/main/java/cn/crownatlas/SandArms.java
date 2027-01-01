package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LanternBlock;
import static cn.crownatlas.EscortLedger.Act;
import static cn.crownatlas.SandColors.msg;
import static net.minecraft.world.level.block.Blocks.*;

/** Sandford's roadside smith. No inventory in the props. Everything goes
 * into the same pack, account and weight system as the Greenfields counter. */
final class SandArms {
    private SandArms(){}
    static final BlockPos FORGE=new BlockPos(11738,70,8206);
    static final BlockPos SHIELD=FORGE.east();
    static final BlockPos WOOL=FORGE.west(),ARROWS=SHIELD.east();
    // The original iron grille behind the fletcher. Old chunks need no
    // block replacements, and there is no new container to loot or refill.
    static final BlockPos RACK=ARROWS.north(2).above();
    enum Product {
        BLADE(Act.WEAPON,"forge"),SHIELD(Act.SHIELD,"shield"),
        ARROWS(Act.ARROWS,"cloth.arrows"),GLASS(null,"glass.offer");
        final Act kit;
        final String label;
        final int price;
        Product(Act kit,String label){
            this.kit=kit;this.label=label;price=kit==null?2:kit.price;
        }
    }
    private static final Map<ServerPlayer,Sale> stock=new WeakHashMap<>();
    private static final Map<ServerPlayer,Receipt> pay=new WeakHashMap<>();
    private static final Map<ServerPlayer,Ask> fleece=new WeakHashMap<>();
    private record Ask(FleeceOrder.Offer offer,int slot,int count,long at){}
    private record Sale(Product item,long purse,long until){}
    private record Receipt(SandWages.Offer offer,long until){}
    static boolean shelter(BlockPos pos){
        int x=pos.getX(),y=pos.getY(),z=pos.getZ();
        return x>=11736&&x<=11741&&y>=69&&y<=74&&z>=8204&&z<=8206;
    }
    static void paint(Painter p){
        if(!p.intersects(11736,8204,11741,8206))return;
        p.box(11736,69,8204,11741,69,8206,SMOOTH_SANDSTONE);
        p.box(11736,70,8204,11741,73,8206,AIR);
        for(int x:new int[]{11736,11741})for(int z:new int[]{8204,8206})
            p.box(x,70,z,x,73,z,STRIPPED_SPRUCE_LOG);
        p.box(11736,74,8204,11741,74,8206,BROWN_TERRACOTTA);
        p.box(11737,74,8206,11740,74,8206,WHITE_TERRACOTTA);
        p.box(11737,70,8204,11740,70,8204,SPRUCE_PLANKS);
        p.set(11737,71,8204,RAW_IRON_BLOCK);
        p.set(11740,71,8204,IRON_BARS);
        p.set(11737,73,8205,LANTERN.defaultBlockState().setValue(LanternBlock.HANGING,true));
        p.set(11738,70,8206,SMITHING_TABLE);
        p.set(11739,70,8206,ANVIL);
        p.set(11737,70,8206,BROWN_WOOL);
        p.set(11740,70,8206,FLETCHING_TABLE);
    }
    static Product product(BlockPos pos){
        return FORGE.equals(pos)?Product.BLADE:SHIELD.equals(pos)?Product.SHIELD:
                ARROWS.equals(pos)?Product.ARROWS:RACK.equals(pos)?Product.GLASS:null;
    }
    static boolean open(ServerLevel l){
        return l.isPositionEntityTicking(FORGE)&&l.getBlockState(FORGE).is(SMITHING_TABLE)&&
                l.getBlockState(SHIELD).is(ANVIL)&&l.getBlockState(FORGE.above(4)).is(WHITE_TERRACOTTA);
    }
    static void cancelSale(ServerPlayer p){stock.remove(p);}
    static void cancelPay(ServerPlayer p){pay.remove(p);}
    static void cancelAsk(ServerPlayer p){fleece.remove(p);}
    static boolean supplied(ServerLevel l){
        return open(l)&&l.getBlockState(WOOL).is(BROWN_WOOL)&&l.getBlockState(ARROWS).is(FLETCHING_TABLE);
    }
    static boolean counter(ServerLevel l,BlockPos pos){
        if(RACK.equals(pos))return supplied(l)&&l.getBlockState(pos).is(IRON_BARS);
        return WOOL.equals(pos)||ARROWS.equals(pos)?supplied(l):open(l);
    }
    static boolean plain(ItemStack item){
        return item.is(Items.BROWN_WOOL)&&!item.hasTag()&&item.getCount()>0&&item.getCount()<=item.getMaxStackSize();
    }
    static void sell(ServerPlayer p,SandFront f,long now){
        cancelSale(p);cancelPay(p);
        var old=fleece.remove(p);
        var b=VoyageBook.get(p.serverLevel());
        if(ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu||f.locked()){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return;
        }
        var who=p.getUUID();
        var quote=b.fleece.quote(b,f,who,now);
        if(quote==null){
            p.sendSystemMessage(msg(f.batch()!=null&&b.fleece.filled(f)?"cloth.done":"cloth.peace"));return;
        }
        var pack=p.getInventory();
        if(!p.isShiftKeyDown()){
            SandWagon.notice(p,f,now);
            for(int i=0;i<pack.items.size();i++){
                var item=pack.items.get(i);
                if(!plain(item))continue;
                fleece.put(p,new Ask(quote,i,item.getCount(),now));
                p.sendSystemMessage(msg("cloth.offer",quote.price()));return;
            }
            p.sendSystemMessage(msg("cloth.missing"));return;
        }
        if(old!=null&&now>=old.at&&now-old.at<=360){
            var item=pack.items.get(old.slot);
            if(plain(item)&&item.getCount()==old.count&&b.fleece.pay(b,f,who,now,old.offer)){
                item.shrink(1);
                pack.setChanged();
                p.inventoryMenu.broadcastChanges();
                p.sendSystemMessage(msg("cloth.sold",quote.price(),b.coins(who)));return;
            }
        }
        p.sendSystemMessage(msg("cloth.again"));
    }
    static void browse(ServerPlayer p,Product item,long now){
        var b=VoyageBook.get(p.serverLevel());
        var old=stock.remove(p);cancelPay(p);
        if(item==null||ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return;
        }
        UUID who=p.getUUID();
        long cash=b.coins(who);
        if(!p.isShiftKeyDown()){
            p.sendSystemMessage(msg(item.label,item.price,cash));
            if(cash<item.price)p.sendSystemMessage(msg("low"));
            else stock.put(p,new Sale(item,cash,now+360));
            return;
        }
        if(old==null||old.item!=item||now>old.until||cash!=old.purse||cash<item.price){
            p.sendSystemMessage(msg("plain"));return;
        }
        var plan=item==Product.GLASS?RoadKit.spyglass(p):RoadKit.assemble(p,item.kit);
        if(plan==null){p.sendSystemMessage(msg("full"));return;}
        b.credit(who,-item.price);
        plan.handOver(p);
        p.sendSystemMessage(msg("bought",item.price,b.coins(who)));
        if(item==Product.GLASS)p.sendSystemMessage(msg("glass.use"));
    }
    static void notice(ServerPlayer p,SandFront f,long now){
        var b=VoyageBook.get(p.serverLevel());
        for(int side=1;side<=2;side++)if(b.wages.quote(b,f,p.getUUID(),side,now)!=null){
            p.sendSystemMessage(msg("owed"));return;
        }
    }
    /** Confirm the exact quote at the same surviving standard, in the same truce. */
    static boolean claim(ServerPlayer p,SandFront f,int side,long now){
        var old=pay.remove(p);
        var b=VoyageBook.get(p.serverLevel());
        var who=p.getUUID();
        if(b.locked()||!b.wages.earned(who,f.batch(),side))return false;
        if(b.wages.paid(who,f.batch())){p.sendSystemMessage(msg("repeat"));return true;}
        if(ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return true;
        }
        var quote=b.wages.quote(b,f,who,side,now);
        if(quote==null)return false;
        if(!quote.fits()){p.sendSystemMessage(msg("packed"));return true;}
        if(!p.isShiftKeyDown()){
            pay.put(p,new Receipt(quote,now+360));
            p.sendSystemMessage(msg("wage",quote.amount()));
        }else if(old!=null&&now<=old.until&&b.wages.collect(b,f,who,side,now,old.offer)){
            p.sendSystemMessage(msg("paid",quote.amount(),b.coins(who)));
            if(quote.winner()==side)p.sendSystemMessage(msg("reserve.earned"));
        }else p.sendSystemMessage(msg("invalid"));
        return true;
    }
}
