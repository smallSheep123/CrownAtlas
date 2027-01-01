package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

import static cn.crownatlas.WestCampaign.msg;

/** Two sites of a single mobilization. The colour constrains loyalties;
 * it never grants a second command, wage or right to serve. */
final class WestTransfer {
    private Offer pending;

    static boolean paired(SandFront f,WestCampaign c){
        var w=c.fight();
        return !f.locked()&&!c.locked()&&w!=null&&f.batch()!=null&&c.sameFord(f)&&
                w.opened()==f.opened()+SandFront.MUSTER;
    }
    static int pledge(SandFront f,WestCampaign c,UUID who){
        return paired(f,c)?c.fight().pledgedSide(who):0;
    }
    static boolean blocked(ServerPlayer p,SandFront f,int side){
        int served=pledge(f,WestCampaign.get(p.serverLevel()),p.getUUID());
        if(served==0||served==side)return false;
        p.sendSystemMessage(msg("transfer.other",SandColors.name(served)));
        return true;
    }
    static void hint(ServerPlayer p,SandFront f,WestCampaign c){
        if(f.sideOf(p.getUUID())!=0&&paired(f,c)&&c.fight().canPledge(p.level().getGameTime()))
            p.sendSystemMessage(msg("transfer.hint"));
    }

    // The second click must be on the very same live body. A recreated
    // soldier has a new entity id even when his roster id is unchanged.
    record Offer(UUID who,UUID ford,UUID west,int slot,int entity,long at){}
    static Offer request(SandFront f,WestCampaign c,UUID who,int slot,int entity,long now){
        if(!paired(f,c)||!f.transferable(who)||slot<0||slot>=WestCampaign.COUNT||
                SandFront.bow(slot)||SandFront.side(slot)!=f.sideOf(who)||
                c.fight().hp(slot)<=0||!c.fight().canPledge(now)||f.remaining(now)==0||
                !(f.phase()==Phase.STANDOFF&&now>=f.opened()||f.signalWindow(now)))return null;
        return new Offer(who,f.batch(),c.batch(),slot,entity,now);
    }
    static boolean confirm(Offer offer,SandFront f,WestCampaign c,UUID who,int slot,int entity,long now){
        if(offer==null||now<offer.at||now-offer.at<8||now-offer.at>200||
                !offer.equals(new Offer(who,f.batch(),c.batch(),slot,entity,offer.at))||
                request(f,c,who,slot,entity,now)==null||!c.fight().join(who,SandFront.side(slot),now))return false;
        f.transfer(who);
        c.setDirty();
        return true;
    }

    void reset(){pending=null;}
    // WestColumn has already verified the owner, line of sight, distance,
    // empty hand, life and membership of this soldier in the active scene.
    boolean inspect(WestCampaign c,ServerPlayer p,RoadFighter body,long now){
        var old=pending;pending=null;
        var w=c.fight();
        if(w.ended()!=0)return false; // post-war conversations and trade
        var f=SandFront.get(p.serverLevel());
        var who=p.getUUID();
        if(!paired(f,c)||w.pledgedSide(who)!=0)return false;
        int i=body.sandIndex(),served=f.pledgedSide(who);
        if(served==0)return false;
        if(served!=SandFront.side(i)){
            p.sendSystemMessage(msg("transfer.other",SandColors.name(served)));
            return true;
        }
        if(f.sideOf(who)==0||SandFront.bow(i)){
            if(old==null||!p.isShiftKeyDown())return false;
            p.sendSystemMessage(msg("transfer.stale"));
            return true;
        }
        if(p.distanceToSqr(WestRoute.CENTER)>70*70||p.containerMenu!=p.inventoryMenu||p.isSleeping()||
                p.serverLevel().getEntity(body.getUUID())!=body||ReedGateDesk.occupied(p,VoyageBook.get(p.serverLevel()))){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return true;
        }
        if(!p.isShiftKeyDown()){
            pending=request(f,c,who,i,body.getId(),now);
            if(pending!=null){
                p.sendSystemMessage(msg("transfer.offer",SandColors.name(served)));return true;
            }
        }else if(confirm(old,f,c,who,i,body.getId(),now)){
            p.sendSystemMessage(msg("transfer.joined",SandColors.name(served)));
            if(w.canSplit(who,now))p.sendSystemMessage(msg("wing.hint"));
            return true;
        }
        p.sendSystemMessage(msg("transfer.stale"));
        return true;
    }
}
