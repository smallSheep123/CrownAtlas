package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.Items;
import static cn.crownatlas.WestCampaign.msg;

/** One bundle for the surviving western detachment, never for a passing
 * column. The offer dies with the scene; only the receipt joins the purse. */
final class WestArrows {
    static final int COUNT=12,PRICE=4,EXTRA=COUNT/(WestCampaign.COUNT/6);
    private static final int VERSION=24;
    private static final String KEY="westArrows",BEFORE="beforeWestArrows";
    private Receipt last;

    // A receipt without a matching in-transit entry in the campaign
    // (including a legacy receipt) cannot generate a replacement bundle.
    private long issued;
    long issued(){return issued;}
    record Receipt(UUID owner,UUID field,UUID batch,long start,long end,long paid,int side,int index,
                           WestCampaign.Early early){
        Receipt {
            if(!Freight.carrier(owner)||!Freight.carrier(field)||!Freight.carrier(batch)||
                    !WestCampaign.Early.validFor(early,start)||start>Long.MAX_VALUE-WestCampaign.PERIOD||
                    !WestCampaign.battleId(field,start).equals(batch)||end<start+WestClash.MUSTER||
                    end>start+WestClash.MUSTER+WestClash.LIMIT||paid<end||paid>=end+WestCampaign.CAMP||
                    index<0||index>=WestCampaign.COUNT||SandFront.side(index)!=side)throw invalid();
        }
        CompoundTag write(){
            var t=new CompoundTag();
            t.putUUID("owner",owner);t.putUUID("field",field);t.putUUID("batch",batch);
            t.putLong("start",start);t.putLong("end",end);t.putLong("paid",paid);
            t.putInt("side",side);t.putInt("index",index);
            if(early!=null)early.write(t);
            return t;
        }
        static Receipt read(CompoundTag t){
            var r=new Receipt(t.getUUID("owner"),t.getUUID("field"),t.getUUID("batch"),
                    t.getLong("start"),t.getLong("end"),t.getLong("paid"),t.getInt("side"),t.getInt("index"),
                    WestCampaign.Early.read(t,t.getLong("start")));
            if(!r.write().equals(t))throw invalid();
            return r;
        }
    }
    static boolean eligible(Receipt r,long target){
        return r!=null&&target>r.paid()&&target>=r.end()+WestCampaign.CAMP&&
                target<=Long.MAX_VALUE-WestCampaign.PERIOD;
    }
    // Called only at creation of a new battle, never on a live tick,
    // a nearby body load, a return from remote combat or a plain crossing.
    static void issue(VoyageBook b,WestCampaign c,Receipt cargo){
        if(cargo==null||b==null||b.locked()||!cargo.field().equals(c.world())||
                !cargo.equals(b.westArrows.last)||b.westArrows.issued!=0||
                !eligible(cargo,c.started())||!c.fight().accept(cargo))return;
        b.westArrows.issued=c.started();
        b.setDirty();
    }
    static boolean supplied(VoyageBook b,WestCampaign c){
        return !b.locked()&&!c.locked()&&c.fight()!=null&&b.westArrows.issued==c.started()&&
                b.westArrows.last!=null&&b.westArrows.last.equals(c.fight().supply());
    }
    static boolean quiver(ServerPlayer p,WestCampaign c,RoadFighter f){
        var w=c.fight();
        if(w==null||c.phase()!=WestCampaign.Phase.MARCH||!w.prepared(f.sandIndex())||
                !w.arrived(f.sandIndex())||!f.getMainHandItem().is(Items.BOW)||
                !supplied(VoyageBook.get(p.serverLevel()),c)||f.arrowLimit()!=w.limit(f.sandIndex()))return false;
        p.sendSystemMessage(msg("arrows.quiver",SandColors.name(w.supply().side()),f.arrowLimit()-f.arrowsSpent(),f.arrowLimit()));
        return true;
    }
    static boolean sold(VoyageBook b,WestCampaign c){
        var r=b.westArrows.last;
        return r!=null&&r.field.equals(c.world())&&r.batch.equals(c.batch());
    }
    private static boolean camp(WestCampaign c,long now){
        if(c.locked()||c.plan()!=WestRoute.Plan.BATTLE||c.phase()!=WestCampaign.Phase.REST)return false;
        var w=c.fight();
        return w!=null&&!w.pact()&&w.winner()!=0&&w.ended()>0&&
                now>=w.ended()&&now<w.ended()+WestCampaign.CAMP;
    }
    private static boolean buyer(WestCampaign c,int i,long now){
        return camp(c,now)&&c.fight().hp(i)>0&&SandFront.side(i)==c.fight().winner();
    }

    // Only the 36 normal inventory slots. Retain the original stack counts
    // as well as the amounts to take; no changes until the entire lot fits.
    interface Stock {
        int arrows(int slot);
        void remove(int slot,int amount);
    }
    record Take(int slot,int before,int amount){}
    record Offer(UUID owner,UUID batch,int index,int entity,long at,long cash,List<Take> lots){}
    static Offer quote(VoyageBook b,WestCampaign c,UUID owner,int i,int entity,long now,Stock stock){
        if(!buyer(c,i,now)||c.pending()!=null||b.locked()||!Freight.carrier(owner)||b.mounts.issued(owner)||
                b.coins(owner)>Long.MAX_VALUE-PRICE)return null;
        var prior=b.westArrows.last;
        // A stale field snapshot cannot rotate the last receipt backwards.
        if(prior!=null&&(!prior.field.equals(c.world())||prior.start>=c.started()))return null;
        int missing=COUNT;
        var lots=new ArrayList<Take>();
        for(int j=0;j<36&&missing>0;j++){
            int n=stock.arrows(j);
            if(n<=0||n>64)continue;
            int take=Math.min(n,missing);
            lots.add(new Take(j,n,take));missing-=take;
        }
        return new Offer(owner,c.batch(),i,entity,now,b.coins(owner),missing==0?List.copyOf(lots):List.of());
    }
    static boolean sell(VoyageBook b,WestCampaign c,UUID owner,int i,int entity,long now,Stock stock,Offer offer){
        if(offer==null||offer.lots.isEmpty()||offer.at>now||now-offer.at<8||now-offer.at>200||
                !buyer(c,i,now)||!offer.equals(quote(b,c,owner,i,entity,offer.at,stock)))return false;
        var receipt=new Receipt(owner,c.world(),c.batch(),c.started(),c.fight().ended(),now,c.fight().winner(),i,c.early());
        // Server thread only. No drop, pickup or menu callback between the
        // inventory read above and shrinking exactly those ordinary stacks.
        for(var lot:offer.lots)stock.remove(lot.slot,lot.amount);
        b.credit(owner,PRICE);
        b.westArrows.last=receipt;
        b.westArrows.issued=0;
        c.ship(receipt);
        return true;
    }

    private static boolean available(ServerPlayer p,WestCampaign c,long now){
        var ford=SandFront.get(p.serverLevel());
        return !ford.locked()&&c.fight()!=null&&
                !(ford.agreed()&&ford.opened()+SandFront.MUSTER==c.fight().opened())&&
                (c.phase()==WestCampaign.Phase.MARCH||c.phase()==WestCampaign.Phase.WAR||camp(c,now));
    }
    static void hint(ServerPlayer p,WestCampaign c,long now){
        var b=VoyageBook.get(p.serverLevel());
        if(!b.locked()&&!sold(b,c)&&available(p,c,now))p.sendSystemMessage(msg("arrows.hint",COUNT,PRICE));
    }
    // WestColumn already checks the main hand, sight, distance and that this
    // exact body belongs to the witness. Recheck on both sides of the quote.
    static Offer inspect(ServerPlayer p,WestCampaign c,int i,long now,Offer old){
        var l=p.serverLevel();var f=c.scene.fighter(i);
        var b=VoyageBook.get(l);
        if(!buyer(c,i,now)||!available(p,c,now)||f==null||l.getEntity(f.getUUID())!=f||
                c!=WestCampaign.get(l)||!c.scene.belongs(f)||!WestMelee.inside(f.position())||
                !RoadCamp.single(l)||!RoadCompany.present(f,f.owner(),p)||p.distanceToSqr(f)>4.5*4.5||
                !p.hasLineOfSight(f)||!p.getMainHandItem().isEmpty()||
                p.isSleeping()||p.containerMenu!=p.inventoryMenu||b.locked()||p.isCreative()){
            p.sendSystemMessage(c.result());return null;
        }
        // A mounted traveller may ask a real survivor what the army needs.
        // It is never a firm offer. Even an earlier quote expires on asking.
        if(p.getVehicle() instanceof Horse h&&h.getControllingPassenger()==p&&
                h.getUUID().equals(b.mounts.owned(p.getUUID()))&&SaddleYard.owned(p.getUUID(),h)){
            p.sendSystemMessage(sold(b,c)?msg("arrows.done"):
                    msg("arrows.rider",SandColors.name(SandFront.side(i)),COUNT,PRICE));
            return null;
        }
        if(!p.onGround()||ReedGateDesk.occupied(p,b)){
            p.sendSystemMessage(c.result());return null;
        }
        if(sold(b,c)){p.sendSystemMessage(msg("arrows.done"));return null;}
        var pack=p.getInventory();
        Stock stock=new Stock(){
            public int arrows(int slot){
                var item=pack.items.get(slot);
                return item.is(Items.ARROW)&&!item.hasTag()?item.getCount():0;
            }
            public void remove(int slot,int amount){pack.items.get(slot).shrink(amount);}
        };
        var who=p.getUUID();
        if(!p.isShiftKeyDown()){
            var offer=quote(b,c,who,i,f.getId(),now,stock);
            if(offer==null)p.sendSystemMessage(msg("arrows.again"));
            else if(offer.lots.isEmpty())p.sendSystemMessage(msg("arrows.short",COUNT));
            else{
                p.sendSystemMessage(msg("arrows.offer",COUNT,PRICE));
                return offer;
            }
        }else if(sell(b,c,who,i,f.getId(),now,stock,old)){
            pack.setChanged();p.inventoryMenu.broadcastChanges();
            FreightWire.sync(p);
            p.sendSystemMessage(msg("arrows.paid",COUNT,PRICE,b.coins(who)).copy().append(" ")
                    .append(msg("arrows.bound",SandColors.name(c.fight().winner()),EXTRA)));
        }else p.sendSystemMessage(msg("arrows.again"));
        return null;
    }

    void wrap(CompoundTag t){
        if(last==null){t.remove(KEY);t.remove(BEFORE);return;}
        var receipt=last.write();
        if(issued!=0){
            receipt.putLong("issued",issued);
            receipt.putUUID("recipient",WestCampaign.battleId(last.field(),issued));
        }
        t.putInt(BEFORE,t.getInt("version"));t.putInt("version",VERSION);t.put(KEY,receipt);
    }
    int unwrap(CompoundTag t,int version){
        if(version!=VERSION){
            if(t.contains(KEY)||t.contains(BEFORE))throw invalid();
            return version;
        }
        int old=t.getInt(BEFORE);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(BEFORE,Tag.TAG_INT)||old<1||old>=VERSION||
                !t.contains(KEY,Tag.TAG_COMPOUND))throw invalid();
        var raw=t.getCompound(KEY).copy();
        issued=0;
        if(raw.contains("issued")){
            issued=raw.getLong("issued");
            if(!raw.contains("issued",Tag.TAG_LONG)||!raw.hasUUID("recipient")||
                    !raw.getUUID("recipient").equals(WestCampaign.battleId(raw.getUUID("field"),issued)))throw invalid();
            raw.remove("issued");raw.remove("recipient");
            last=Receipt.read(raw);
            if(!eligible(last,issued))throw invalid();
        }else last=Receipt.read(raw);
        return old;
    }
    void verify(VoyageBook b){
        if(last!=null&&(!b.account(last.owner)||b.mounts.issued(last.owner)))throw invalid();
    }
    void clear(){last=null;issued=0;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid west column receipt");}
}
