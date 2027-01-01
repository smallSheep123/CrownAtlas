package cn.crownatlas;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.DeltaLanding.*;
import static cn.crownatlas.EscortLedger.Act;
import static net.minecraft.world.level.block.Blocks.*;

/** The two bundles beneath the headland's existing striped canopy.
 * Only the short-lived offer is local. The ordinary purse, inventory
 * and equipment weight are shared with the other provisioners. */
final class CapeKit {
    private CapeKit(){}
    static final BlockPos BOW=new BlockPos(CAPE_X-4,Y,CAPE_Z-5),ARROWS=BOW.north(2),SIGN=BOW.north().above();
    private static final Map<ServerPlayer,Visit> visits=new WeakHashMap<>();
    static Component msg(String name,Object...args){
        return Component.translatable("journey.crownatlas.cape_kit."+name,args);
    }
    static void register(){
        MinecraftForge.EVENT_BUS.addListener(CapeKit::near);
        MinecraftForge.EVENT_BUS.addListener(CapeKit::touch);
    }
    static void paint(Painter p){
        int x=BOW.getX();
        if(!p.intersects(x,BOW.getZ(),x,BOW.getZ()))return;
        p.set(x,Y,BOW.getZ(),FLETCHING_TABLE);
        p.set(x,Y,ARROWS.getZ(),TARGET);
        p.roadSign(x,Y+1,SIGN.getZ(),SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION,12),
                RoadBoard.panel(msg("sign"),msg("set"),msg("bundle")));
    }
    static boolean part(BlockPos at,BlockState state){
        return BOW.equals(at)&&state.is(FLETCHING_TABLE)||ARROWS.equals(at)&&state.is(TARGET)||
                SIGN.equals(at)&&state.is(SPRUCE_SIGN);
    }
    static Act item(BlockPos at){return BOW.equals(at)?Act.BOW:ARROWS.equals(at)?Act.ARROWS:null;}

    static boolean intact(ServerLevel l){
        // All stall blocks are in the same chunk. No remote chunk requests,
        // repairs or replacement of a player's blocks in existing saves.
        var c=l.getChunkSource().getChunkNow(BOW.getX()>>4,BOW.getZ()>>4);
        if(c==null||!c.getBlockState(SIGN.below()).is(WHITE_WOOL)||
                !c.getBlockState(BOW.above(3)).is(LIME_WOOL)||!c.getBlockState(ARROWS.above(3)).is(LIME_WOOL)||
                !c.getBlockState(SIGN.above(2)).is(WHITE_WOOL)||
                !c.getBlockState(BOW.south()).is(STRIPPED_SPRUCE_LOG)||
                !c.getBlockState(ARROWS.north()).is(STRIPPED_SPRUCE_LOG))return false;
        var left=c.getBlockState(BOW);var right=c.getBlockState(ARROWS);
        boolean current=part(BOW,left)&&part(ARROWS,right)&&part(SIGN,c.getBlockState(SIGN));
        boolean original=left.is(STRIPPED_OAK_LOG)&&right.is(STRIPPED_OAK_LOG)&&c.getBlockState(SIGN).isAir();
        return (current||original)&&DeltaLanding.ready(l,true);
    }

    enum Answer { HELD, PRICE, FIRST, LOW, BUY }
    static final class Visit {
        private Act last,quoted;
        private boolean low,noticed;
        private long press,opened,cash;
        Answer ask(Act current,boolean shift,long balance,long now){
            if(current!=Act.BOW&&current!=Act.ARROWS)throw new IllegalArgumentException("not a cape bundle");
            boolean held=last==current&&low==shift&&now>=press&&now-press<8;
            last=current;low=shift;press=now;
            if(held)return Answer.HELD;
            var prior=quoted;quoted=null;
            if(!shift){
                if(balance<current.price)return Answer.LOW;
                quoted=current;cash=balance;opened=now;
                return Answer.PRICE;
            }
            return prior==current&&now>=opened&&now-opened<=360&&balance==cash?Answer.BUY:Answer.FIRST;
        }
    }
    static boolean local(ServerPlayer p){
        var l=p.serverLevel();
        return l.dimension()==Level.OVERWORLD&&l.getChunkSource().getGenerator() instanceof MapGenerator&&
                p.isAlive()&&!p.isPassenger()&&!p.isSleeping()&&!p.isSpectator()&&!p.isCreative()&&!p.hasDisconnected();
    }
    private static void near(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p)||p.tickCount%20!=12)return;
        if(p.getX()<CAPE_ROOT||p.getX()>=CAPE_X+1||Math.abs(p.getZ()-(CAPE_Z+.5))>9.5||
                p.getY()<Y-.1||p.getY()>Y+.9||!local(p)){visits.remove(p);return;}
        var visit=visits.computeIfAbsent(p,k->new Visit());
        if(!visit.noticed&&p.onGround()&&intact(p.serverLevel())){
            visit.noticed=true;
            p.sendSystemMessage(msg("hint"));
        }
    }
    private static void touch(PlayerInteractEvent.RightClickBlock e){
        var at=e.getPos();var act=item(at);
        if(act==null||!(e.getEntity() instanceof ServerPlayer p)||!local(p)||e.getLevel()!=p.serverLevel()||
                !p.onGround()||!p.serverLevel().isPositionEntityTicking(at)||!intact(p.serverLevel())||
                !ReedGateDesk.clear(p,p.getEyePosition(),at))return;
        counter(e,p,act,visits);
    }
    // Each landing keeps separate, short-lived quotes. A receipt issued at
    // the Cape must never confirm a South Bay purchase, or vice versa.
    static void counter(PlayerInteractEvent.RightClickBlock e,ServerPlayer p,Act act,Map<ServerPlayer,Visit> orders){
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        if(e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        var visit=orders.computeIfAbsent(p,k->new Visit());
        if(ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu){
            visit.quoted=null;p.sendSystemMessage(Waystation.msg("coach.busy"));return;
        }
        var who=p.getUUID();long silver=b.coins(who);
        switch(visit.ask(act,p.isShiftKeyDown(),silver,l.getGameTime())){
            case HELD->{}
            case LOW,PRICE->{
                p.sendSystemMessage(msg(act==Act.BOW?"bow":"arrows",act.price,silver));
                if(silver<act.price)p.sendSystemMessage(SandColors.msg("low"));
            }
            case FIRST->p.sendSystemMessage(SandColors.msg("plain"));
            case BUY->{
                var plan=RoadKit.assemble(p,act);
                if(plan==null){p.sendSystemMessage(SandColors.msg("full"));return;}
                b.credit(who,-act.price);
                plan.handOver(p);
                p.sendSystemMessage(SandColors.msg("bought",act.price,b.coins(who)));
            }
        }
    }
}
