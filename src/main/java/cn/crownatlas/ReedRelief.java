package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** The existing inspector's table on the north road. An offer lives only on
 * this player entity. All consequences stay in the original gate record. */
final class ReedRelief {
    static final BlockPos DESK=new BlockPos(1104,88,46);
    private static final BlockPos STRIPE=new BlockPos(1105,97,42);
    private static final int VALID=200;
    private ReedRelief(){}
    enum Kind {
        RELEASE("release","left"), EXCUSE("excuse","closed"), REVIEW("review","restored");
        final String ask,result;
        Kind(String ask,String result){this.ask=ask;this.result=result;}
    }
    record Offer(UUID who,UUID batch,Phase phase,int side,Kind kind,ReedMuster.View duty,boolean pending){}
    record Visit(Offer offer,long issued){
        boolean fresh(long now){return now>=issued&&now-issued<=VALID;}
    }
    private static final Map<ServerPlayer,Visit> visits=new WeakHashMap<>();
    private static final Map<ServerPlayer,Offer> hints=new WeakHashMap<>();

    static Offer offer(ReedFront f,UUID who,long now,boolean hurt){
        if(f.locked()||f.batch()==null||f.remaining(now)==0)return null;
        var duty=f.muster(who);
        if(duty.stage()==ReedMuster.Stage.NONE)return null;
        int at=f.sideOf(who);
        Kind kind;
        if(at!=0&&hurt&&(f.phase()==Phase.WAR||f.phase()==Phase.STANDOFF))kind=Kind.RELEASE;
        else if(at==0&&f.phase()==Phase.STANDOFF&&duty.stage()==ReedMuster.Stage.VOLUNTARY)kind=Kind.EXCUSE;
        else if(duty.held())kind=Kind.REVIEW;
        else return null;
        var service=f.service(who,1);
        int side=service.banner();
        if(!f.mayBack(who,side)||at!=0&&at!=side)return null;
        return new Offer(who,f.batch(),f.phase(),side,kind,duty,service.pending());
    }
    static boolean accept(ReedFront f,UUID who,long now,boolean hurt,Visit visit){
        if(visit==null||now<=visit.issued||!visit.fresh(now))return false;
        var seen=visit.offer;
        if(seen==null||!seen.equals(offer(f,who,now,hurt)))return false;
        return switch(seen.kind){
            case RELEASE -> f.withdraw(who);
            case EXCUSE -> f.closeExcused(who,seen.batch,seen.side,now);
            case REVIEW -> f.reply(who,seen.batch,seen.side,now,ReedGateDesk.Action.REVIEW);
        };
    }
    static boolean intact(ServerLevel l){
        return l.isPositionEntityTicking(DESK)&&l.getBlockState(DESK).is(Blocks.CARTOGRAPHY_TABLE)&&
                l.getBlockState(STRIPE).is(Blocks.YELLOW_WOOL)&&l.getBlockState(STRIPE.below()).is(Blocks.BLACK_WOOL);
    }
    private static boolean free(ServerPlayer p){
        return p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&
                !p.isSleeping()&&!ReedGateDesk.occupied(p,VoyageBook.get(p.serverLevel()));
    }
    private static void tell(ServerPlayer p,String key){
        p.displayClientMessage(ReedGateDesk.msg("relief."+key),false);
    }
    // Called only for the nearby witness, once per ten ticks.
    static void watch(ServerPlayer p,ReedFront f,boolean relevant){
        long now=p.serverLevel().getGameTime();
        var v=visits.get(p);
        if(v!=null&&(!v.fresh(now)||!DESK.closerToCenterThan(p.position(),6)||!p.getMainHandItem().isEmpty()))
            visits.remove(p);
        if(!relevant)return;
        var next=offer(f,p.getUUID(),now,p.getHealth()<p.getMaxHealth());
        if(next==null)return;
        var old=hints.get(p);
        if(old!=null&&old.kind==next.kind&&old.batch.equals(next.batch))return;
        if(!free(p)||!intact(p.serverLevel()))return;
        hints.put(p,next);
        tell(p,"hint");
    }
    static void touch(PlayerInteractEvent.RightClickBlock e){
        if(!e.getPos().equals(DESK)||e.getHand()!=InteractionHand.MAIN_HAND||
                !(e.getEntity() instanceof ServerPlayer p)||!p.getMainHandItem().isEmpty())return;
        var l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !RoadCamp.single(l)||!intact(l)||!free(p)||!p.onGround()||p.containerMenu!=p.inventoryMenu||
                !ReedGateDesk.clear(p,p.getEyePosition(),DESK))return;
        var f=ReedFront.get(l);
        long now=l.getGameTime();
        boolean hurt=p.getHealth()<p.getMaxHealth();
        var next=offer(f,p.getUUID(),now,hurt);
        var visit=visits.get(p);
        if(next==null&&visit==null)return; // ordinary cartography table
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
        if(p.isShiftKeyDown()){
            visits.remove(p);
            tell(p,accept(f,p.getUUID(),now,hurt,visit)?visit.offer.kind.result:"stale");
        }else if(next!=null){
            if(visit!=null&&visit.offer.equals(next)&&visit.fresh(now)&&now-visit.issued<8)return;
            visits.put(p,new Visit(next,now));
            hints.put(p,next);
            tell(p,next.kind.ask);
        }else{
            visits.remove(p);
            tell(p,"stale");
        }
    }
}
