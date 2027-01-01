package cn.crownatlas;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import static cn.crownatlas.SandColors.msg;

/** Physical delivery after Sandford. The normal Waystation conversation
 * owns the quote. Only delivery to a rear post equips the next file. */
final class SandWagon {
    private SandWagon(){}
    record Pick(FleeceOrder.Bid bid,int slot,int count){
        int price(){return bid.offer().price();}
    }

    /** Fare is for departing Sandford, so only advertise it there. */
    static void notice(ServerPlayer p,SandFront front,long now){
        var l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD||!RoadCamp.single(l)||l.players().get(0)!=p)return;
        var b=VoyageBook.get(l);
        var who=p.getUUID();
        var west=b.fleece.station(b,front,who,now,123,134);
        var south=b.fleece.station(b,front,who,now,135,134);
        if(west==null&&south==null)return;
        if(west!=null&&south!=null)p.sendSystemMessage(msg("wagon.draw",west.offer().price(),south.offer().price()));
        else if(west!=null)p.sendSystemMessage(msg("wagon.wheat",west.offer().price(),Waystation.sandQuote(134,123,front,now)));
        else p.sendSystemMessage(msg("wagon.copper",south.offer().price(),Waystation.sandQuote(134,135,front,now)));
        p.sendSystemMessage(msg("wagon.tip",(front.remaining(now)+19)/20));
        p.sendSystemMessage(msg("supply.tip"));
    }

    private static String points(float damage){
        return String.format(java.util.Locale.ROOT,"%.2f",damage);
    }
    static void brief(ServerPlayer p,SandFront front){
        var shipment=front.supply.current();
        if(shipment!=null){
            var hit=front.supply.use();
            var side=SandColors.name(shipment.side());
            if(hit!=null)p.sendSystemMessage(msg("supply.used",side,points(hit.before()-hit.raw()),points(hit.before()-hit.after())));
            else if(front.phase()!=cn.crownatlas.conflict.Conflict.Phase.TRUCE)p.sendSystemMessage(msg("supply.waiting",side));
        }
        var next=front.supply.queued();
        if(next!=null)p.sendSystemMessage(msg("supply.ready",SandColors.name(next.side())));
    }
    private static boolean ready(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();
        return l.dimension()==Level.OVERWORLD&&RoadCamp.single(l)&&l.players().get(0)==p&&
                p.containerMenu==p.inventoryMenu&&!p.isSleeping()&&!ReedGateDesk.occupied(p,b);
    }
    static Pick pick(ServerPlayer p,VoyageBook b,int from,int to){
        if(!Waystation.sandLine(to,from)||!ready(p,b))return null;
        var l=p.serverLevel();
        var bid=b.fleece.station(b,SandFront.get(l),p.getUUID(),l.getGameTime(),from,to);
        if(bid==null)return null;
        var items=p.getInventory().items;
        for(int i=0;i<items.size();i++){
            var item=items.get(i);
            if(SandArms.plain(item))return new Pick(bid,i,item.getCount());
        }
        return null;
    }
    /** The driver's UUID, position, desk token, session, time and balance
     * have already been checked. Revalidate the order and the physical item. */
    static boolean deliver(ServerPlayer p,VoyageBook b,int from,int to,Pick seen){
        if(seen==null||!ready(p,b))return false;
        var pack=p.getInventory();
        var item=pack.items.get(seen.slot);
        var l=p.serverLevel();
        if(!SandArms.plain(item)||item.getCount()!=seen.count||
                !b.fleece.deliver(b,SandFront.get(l),p.getUUID(),l.getGameTime(),from,to,seen.bid))return false;
        item.shrink(1);
        pack.setChanged();
        p.inventoryMenu.broadcastChanges();
        FreightWire.sync(p);
        p.sendSystemMessage(msg("wagon.paid",seen.price()));
        p.sendSystemMessage(msg("supply.ready",SandColors.name(from==123?1:2)));
        return true;
    }
}
