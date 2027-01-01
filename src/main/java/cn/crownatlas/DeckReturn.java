package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A narrow bridge between the join packet and normal entity tracking. The
 * server has already checked that the saved feet actually rest on this deck.
 * Do not teleport, set flying, set noGravity or alter any saved attribute. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class DeckReturn {
    private DeckReturn(){}
    private static WeakReference<LocalPlayer> awaiting=new WeakReference<>(null);
    private static UUID vessel;
    private static Vec3 origin;
    private static int until;
    private static boolean atOrigin;
    private static BerthWire.Dawn arriving;

    static void beginTravel(BerthWire.Dawn msg){
        var player=Minecraft.getInstance().player;
        if(player==null||!player.getUUID().equals(msg.owner()))return;
        arriving=msg;
        var level=Minecraft.getInstance().level;
        if(level!=null&&level.getEntity(msg.entity()) instanceof Windship ship&&
                !ship.isRemoved()&&ship.getUUID().equals(msg.ship())&&
                ShipFrame.of(msg.hullX(),msg.hullZ(),msg.yaw()).covers(msg.x(),msg.z(),0)){
            // A transient crew may still belong to a non-ticking section.
            // Only move actors bound to this exact hull in its local frame.
            ship.arrival(msg);
            var crew=new java.util.ArrayList<Wayfarer>();
            for(var e:level.entitiesForRendering())if(e instanceof Wayfarer w&&w.onWindship())crew.add(w);
            for(var w:crew)w.arrival(ship);
        }
        vessel=msg.ship();
        origin=new Vec3(msg.x(),msg.y(),msg.z());
        awaiting=new WeakReference<>(player);
        until=player.tickCount+Voyages.DECK_WAIT;
        atOrigin=false;
    }
    private static void landed(LocalPlayer p){
        var msg=arriving;
        if(msg==null)return;
        arriving=null;
        if(msg.run()==BerthWire.RIVER||msg.run()==BerthWire.SPAN){
            // The only offshore event on the packet route is the river mouth.
            String hint=msg.stop()==PassengerPlan.Stop.PORT?"edge":p.getZ()>15000?"wakeSea":"wake";
            var button=SailClient.Keys.BOARD.getTranslatedKeyMessage();
            p.displayClientMessage(msg.run()==BerthWire.SPAN&&msg.stop()!=PassengerPlan.Stop.PORT
                    ?net.minecraft.network.chat.Component.translatable("journey.crownatlas.span.wake",button)
                    :SpindleRest.msg(hint,button),true);
            p.displayClientMessage(BerthPassage.text("minutes",msg.ticks()/1200,msg.ticks()/20%60),false);
            return;
        }
        BerthWire.seen(msg);
        p.displayClientMessage(BerthPassage.text(switch(msg.stop()){
            case PORT -> "arrival";
            case DANGER -> "warning";
            case SIGHT -> "sight";
        }),true);
        p.displayClientMessage(BerthPassage.text("minutes",msg.ticks()/1200,msg.ticks()/20%60),false);
    }

    static void begin(Voyages.Boarding msg){
        var player=Minecraft.getInstance().player;
        if(player==null||!player.getUUID().equals(msg.owner())||player.tickCount>120)return;
        arriving=null;
        vessel=msg.ship();
        origin=new Vec3(msg.x(),msg.y(),msg.z());
        awaiting=new WeakReference<>(player);
        until=player.tickCount+Voyages.DECK_WAIT;
        atOrigin=false;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeGravity(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.START||e.player!=awaiting.get()||!(e.player instanceof LocalPlayer p))return;
        if(p.tickCount>until||!p.isAlive()||p.isSpectator()||p.isPassenger()||p.getAbilities().flying){
            awaiting.clear();return;
        }
        if(p.position().distanceToSqr(origin)>1.0||Math.abs(origin.y-p.getY())>.09){
            // Vanilla has not necessarily placed the local player yet.
            // Once they have walked away this request cannot be re-used.
            if(atOrigin)awaiting.clear();
            return;
        }
        atOrigin=true;
        // Entity data and its multipart collisions may arrive a tick apart.
        for(var ship:p.level().getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(16))){
            if(ship.getUUID().equals(vessel)&&ship.aboard(p)&&
                    !p.level().getEntityCollisions(p,p.getBoundingBox().move(0,-.035,0)).isEmpty()){
                awaiting.clear();
                landed(p);
                return;
            }
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }
}
