package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** Waiting is an explicit shore interaction. There is no screen target and
 * never a movement or login ticket for the passenger. Only one unoccupied,
 * out-of-sight packet can answer. */
final class PacketCall {
    private PacketCall(){}
    private record Quote(UUID who,PacketPier pier,Object token,PacketPier.Run run,long since,boolean waiting){}
    private record Tap(long at,boolean shift){}
    private static final Map<ServerLevel,Quote> calls=new WeakHashMap<>();
    private static final Map<ServerPlayer,Tap> hands=new WeakHashMap<>();
    private static final int WAIT=60,EXPIRES=300;

    private static void tell(ServerPlayer p,String key,Object...args){
        p.sendSystemMessage(Component.translatable("journey.crownatlas."+(key.startsWith("span.")?"":"call.")+key,args));
    }
    static void away(ServerPlayer p,LakeLaunch boat){
        var pier=PacketPier.berth(boat);
        if(pier!=null)tell(p,pier.span()?"span.away":"away",SailText.get((pier.span()?"span.":"call.")+pier.key));
    }
    static void leave(ServerPlayer p){
        hands.remove(p);
        var q=calls.get(p.serverLevel());
        if(q!=null&&q.who.equals(p.getUUID()))calls.remove(p.serverLevel());
    }
    private static PacketPier onPier(ServerPlayer p){
        if(!p.isAlive()||p.isRemoved()||p.hasDisconnected()||p.isPassenger()||p.isSpectator()||
                p.isSleeping()||p.getAbilities().flying||!p.onGround()||p.isInWaterOrBubble()||
                Math.abs(p.getY()-LakeCourse.PIER_Y)>.09)return null;
        var pier=PacketPier.near(p.getX(),p.getZ(),4);
        return pier!=null&&pier.planks(p.level(),p.blockPosition().below())?pier:null;
    }
    private static boolean free(ServerPlayer p,LakeLaunch boat){
        if(boat==null||!boat.idlePacket()||p.hurtTime>0||p.isOnFire()||
                p.getLastHurtByMob()!=null&&p.tickCount-p.getLastHurtByMobTimestamp()<100)return false;
        var l=p.serverLevel();
        if(l.getEntity(boat.ship())!=null)return false;
        var book=VoyageBook.get(l);
        var id=p.getUUID();
        return !book.locked()&&book.contract(id)==null&&!book.escorts.active(id)&&!id.equals(book.packWork.helper());
    }
    static boolean touch(PlayerInteractEvent.RightClickBlock event){
        if(event.getHand()!=InteractionHand.MAIN_HAND||!(event.getEntity() instanceof ServerPlayer p)||
                event.getPos().getY()!=LakeCourse.PIER_Y-1||!p.getMainHandItem().isEmpty())return false;
        var l=p.serverLevel();
        var pier=onPier(p);
        if(pier==null||l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !pier.planks(l,event.getPos())||!RoadCamp.single(l)||
                !ReedGateDesk.clear(p,p.getEyePosition(),event.getPos()))return false;
        var boat=pier.saved(l);
        if(boat==null||boat.locked()||PacketPier.berth(boat)==pier)return false;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        boolean shift=p.isShiftKeyDown();
        long now=l.getGameTime();
        var tap=hands.put(p,new Tap(now,shift));
        if(tap!=null&&tap.shift==shift&&now>=tap.at&&now-tap.at<7)return true;
        var q=calls.get(l);
        if(q!=null&&q.waiting)return true;
        calls.remove(l);
        if(!boat.docked()){tell(p,"later");return true;}
        if(!free(p,boat)){tell(p,"busy");return true;}
        var run=pier.from(PacketPier.berth(boat));
        if(run==null)return false;
        if(!shift){
            calls.put(l,new Quote(p.getUUID(),pier,boat.pierToken(),run,now,false));
            tell(p,pier.span()?"span.info":"info",Math.round(run.ticks()/1000.0));
            tell(p,"confirm");
        }else if(q!=null&&matches(p,boat,q,now)&&now-q.since>=4&&run.equals(q.run)){
            calls.put(l,new Quote(q.who,pier,q.token,run,now,true));
            tell(p,"tie");
        }else tell(p,"busy");
        return true;
    }
    private static boolean matches(ServerPlayer p,LakeLaunch boat,Quote q,long now){
        return now>=q.since&&now-q.since<=EXPIRES&&q.who.equals(p.getUUID())&&
                boat!=null&&q.token==boat.pierToken()&&onPier(p)==q.pier;
    }
    static void tick(ServerLevel l){
        if(calls.isEmpty())return;
        var q=calls.get(l);
        if(q==null)return;
        if(!RoadCamp.single(l)){calls.remove(l);return;}
        var p=l.players().get(0);
        var boat=q.pier.saved(l);
        long now=l.getGameTime();
        if(!matches(p,boat,q,now)||!free(p,boat)){
            calls.remove(l);
            if(q.waiting&&q.who.equals(p.getUUID()))tell(p,"stop");
            return;
        }
        if(!q.waiting||now-q.since<WAIT)return;
        calls.remove(l);
        tell(p,answer(p,boat,q)?"here":"clear");
    }
    private static boolean answer(ServerPlayer p,LakeLaunch boat,Quote q){
        var l=p.serverLevel();
        int n=q.run.ticks();
        var b=VoyageBook.get(l);
        var preview=boat.previewEmpty(q.token,q.pier,q.run);
        var pose=q.run.landing();
        if(preview==null||n<=0||n>96000||b.elapsed>Freight.LIMIT-n||
                l.getDayTime()>Long.MAX_VALUE-n||l.getGameTime()>Long.MAX_VALUE-b.elapsed-n||
                !q.pier.ready(l)||!LakeFerry.open(l,pose)||LakeFerry.waterTraffic(l,pose.frame(),null,p))return false;
        // Registration may be refused by Forge. Until it succeeds the old
        // berth owns the ship and neither clock nor saved route has changed.
        var ship=new Windship(Voyages.SHIP.get(),l);
        ship.setUUID(boat.ship());
        ship.setCustomName(SailText.get(boat.span()?"span.name":"lake.packet"));
        ship.presentLake(preview);
        if(!l.addFreshEntity(ship))return false;
        if(ship.isRemoved()||!boat.callEmpty(q.token,q.pier,q.run)){
            ship.discard();
            return false;
        }
        b.advancePassage(l,n);
        return true;
    }
}
