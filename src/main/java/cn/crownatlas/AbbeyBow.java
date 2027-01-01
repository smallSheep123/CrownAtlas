package cn.crownatlas;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.AbbeyTrail.*;
import static cn.crownatlas.EscortLedger.Act;

/** No quest acceptance, quest item or map pin. The player can find the
 * rack from either direction. Its offer dies with the current login. */
final class AbbeyBow {
    private AbbeyBow(){}
    private static final String TEXT="journey.crownatlas.abbey.";
    private static final Map<ServerPlayer,Long> offers=new WeakHashMap<>();
    private static final Map<ServerPlayer,Boolean> seen=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> taps=new WeakHashMap<>();

    static void register(){
        MinecraftForge.EVENT_BUS.addListener(AbbeyBow::use);
        MinecraftForge.EVENT_BUS.addListener(AbbeyBow::pass);
        AbbeyRange.register();
        SandStalk.register();
    }
    private static Component msg(String key,Object...args){return Component.translatable(TEXT+key,args);}
    private static boolean clear(ServerPlayer p,BlockPos pos){
        var hit=p.serverLevel().clip(new ClipContext(p.getEyePosition(),Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK&&pos.equals(hit.getBlockPos());
    }
    private static void pass(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p)||(p.tickCount%10)!=0||
                !WINDOW.closerToCenterThan(p.position(),13)||seen.containsKey(p)||!p.isAlive()||p.isSpectator()||
                !generated(p.serverLevel(),WINDOW)||!clear(p,WINDOW.above(3)))return;
        seen.put(p,true);
        p.sendSystemMessage(msg("sighting"));
    }
    private static void use(PlayerInteractEvent.RightClickBlock event){
        var hit=event.getPos();
        var anchor=part(hit);
        if(anchor==null||anchor==RACK&&!hit.equals(RACK)||!(event.getEntity() instanceof ServerPlayer p))return;
        var l=p.serverLevel();
        if(l!=event.getLevel()||!generated(l,anchor))return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if(event.getHand()!=InteractionHand.MAIN_HAND||!p.isAlive()||p.isPassenger()||!p.onGround()||
                p.isRemoved()||p.hasDisconnected()||p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL||
                !p.getMainHandItem().isEmpty()||!l.isPositionEntityTicking(hit)||
                !hit.closerToCenterThan(p.getEyePosition(),4.5)||!clear(p,hit))return;
        if(anchor!=RACK){
            p.displayClientMessage(msg("sighting"),true);
            return;
        }
        if(!l.getBlockState(RACK).is(Blocks.FLETCHING_TABLE))return;
        long now=l.getGameTime();
        Long prior=taps.put(p,now);
        if(prior!=null&&now>=prior&&now-prior<5)return;
        if(VoyageBook.get(l).locked()){p.sendSystemMessage(msg("locked"));return;}
        var result=AbbeyClaim.get(l).use(p.getUUID(),p.getPersistentData(),p.isShiftKeyDown(),
                now,offers.remove(p),()->give(p));
        if(result==AbbeyClaim.Result.INSPECT)offers.put(p,now);
        if(result==AbbeyClaim.Result.FOUND){
            p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
            p.sendSystemMessage(msg("found",msg("bow"),12));
        }else p.sendSystemMessage(msg(result.name().toLowerCase(java.util.Locale.ROOT)));
        if(result==AbbeyClaim.Result.FOUND||result==AbbeyClaim.Result.CLAIMED&&!p.isShiftKeyDown()&&
                p.getUUID().equals(AbbeyClaim.get(l).owner()))AbbeyRange.explain(p);
    }
    private static boolean give(ServerPlayer p){
        // The kit lays out every stack, including merges, before the first
        // slot changes. Do not stamp an escort resale receipt for this find.
        var plan=RoadKit.assemble(p,Act.BOW);
        if(plan==null)return false;
        var bow=plan.pieces().get(0).stack();
        if(!bow.is(Items.BOW))return false;
        bow.setDamageValue(bow.getMaxDamage()-RoadSpoils.remaining(Act.TAKE_BOW));
        bow.setHoverName(msg("bow"));
        plan.handOver(p);
        return true;
    }
}
