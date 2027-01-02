package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Spare arrows at Goldvale's eastbound coach. A desk quote exists only
 * inside the live conversation. No cargo receipt or special arrow tags. */
final class GoldArrows {
    private GoldArrows(){}
    static final int COUNT=RoadKit.BUNDLE,PRICE=SandArms.Product.ARROWS.price;

    static boolean serves(Waystation.Offer desk){
        return desk.from()==123&&desk.to()==134&&desk.parcel()==null;
    }
    static boolean onFoot(Player p){
        return p.onGround()&&!p.isPassenger()&&!p.isSleeping()&&!p.isCreative()&&!p.isSpectator()&&
                p.getMainHandItem().isEmpty()&&p.containerMenu==p.inventoryMenu&&p.inventoryMenu.getCarried().isEmpty();
    }
    private static boolean ready(ServerPlayer p,VoyageBook b){
        return onFoot(p)&&RoadCamp.single(p.serverLevel())&&!ReedGateDesk.occupied(p,b);
    }
    // Reference identity is intentional: only this exact server-side Offer,
    // never a reconstructed packet or a second visit with the same balance.
    static final class Quote {
        private final UUID owner;
        private final Waystation.Offer desk;
        private final long at;
        private final WeakReference<VoyageBook> purse;
        Quote(VoyageBook book,UUID owner,Waystation.Offer desk,long at){
            this.owner=owner;this.desk=desk;this.at=at;
            purse=new WeakReference<>(book);
        }
        boolean debit(VoyageBook b,UUID who,Waystation.Offer current,long now,boolean packed){
            boolean same=purse.refersTo(b);
            purse.clear();
            if(!same||!packed||b.locked()||!owner.equals(who)||desk!=current||now<at||now-at>880||
                    !serves(desk)||desk.busy()||desk.cash()<PRICE||b.coins(who)!=desk.cash())return false;
            b.credit(who,-PRICE);
            return true;
        }
    }
    static Quote offer(ServerPlayer p,VoyageBook b,Waystation.Offer desk){
        if(!serves(desk)||desk.busy()||desk.cash()<PRICE||!ready(p,b))return null;
        return new Quote(b,p.getUUID(),desk,p.serverLevel().getGameTime());
    }
    static void sell(ServerPlayer p,VoyageBook b,Waystation.Offer desk,Quote quote){
        // Waystation consumed this session and rechecked the actual driver,
        // line of sight, range, world, time and purse before calling us.
        if(quote==null||!ready(p,b)){
            p.sendSystemMessage(Waystation.msg("coach.invalid"));return;
        }
        var plan=RoadKit.assemble(p,SandArms.Product.ARROWS.kit);
        if(!quote.debit(b,p.getUUID(),desk,p.serverLevel().getGameTime(),plan!=null)){
            p.sendSystemMessage(Waystation.msg(plan==null?"sand.full":"coach.invalid"));return;
        }
        plan.handOver(p);
        FreightWire.sync(p);
        p.sendSystemMessage(Waystation.msg("goldArrows.paid",COUNT,PRICE,b.coins(p.getUUID())));
    }
}
