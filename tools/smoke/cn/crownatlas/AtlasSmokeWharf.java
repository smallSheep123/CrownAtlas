package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * One leg on foot. Call open each client tick before AtlasSmoke's live()
 * guard. The owner may now use the real conversation, then call close,
 * then board to leave the real ship panel open. Each returns true at its
 * hand-off, and none supplies inventory, time, orders or positioning.
 * Optional observe runs only on the server thread during the shore leg.
 */
final class AtlasSmokeWharf {
    static AtlasSmokeWharf salt(boolean factor){return new AtlasSmokeWharf(6,factor);}
    static AtlasSmokeWharf twin(){return new AtlasSmokeWharf(7,false);}
    private enum Phase { SEEK, REQUEST, TALK, EXIT, SHORE, BOARD, PANEL, DONE }
    private final HarbourPlan h;
    private final boolean factor;
    private final String target;
    private final double[][] path;
    private Phase phase=Phase.SEEK;
    private int ticks,index,previous=-1,step=1,still,ready,wait,aim,turn;
    private boolean deckStart,ashore;
    private Wayfarer interlocutor;
    private CompletableFuture<Void> reply;
    private Vec3 client,server;
    private volatile boolean started;
    private double metres;
    private int samples;

    // Local U is mirrored in Twinmast. Pass behind the crane instead of
    // clipping the counterweight. Walk into the booths via their open ends.
    private AtlasSmokeWharf(int port,boolean factor){
        h=HarbourPlan.ALL[port];
        this.factor=factor;
        target=factor?SaltStreet.FACTOR:"harbour/"+port;
        int crane=factor?175:179,entry=factor?16:port==6?17:-30;
        path=new double[][]{
            {-25.5,199.5},{-25.5,183.4},{-28,183.4},{-28,crane},
            {factor?-25:-25.1,crane},{-28,crane},{-28,170},{-1.6,170},
            {-1.6,147},{entry,147},{entry,factor?139:139.3},
            {factor?17.7:port==6?20.9:-26.1,factor?139:139.3}};
    }
    private double u(Entity e){return (e.getX()-h.x-.5)*h.ux+(e.getZ()-h.z-.5)*h.uz;}
    private double v(Entity e){return (e.getX()-h.x-.5)*h.vx+(e.getZ()-h.z-.5)*h.vz;}
    private static boolean face(Minecraft mc,double dx,double dy,double dz){
        var p=mc.player;
        float dir=(float)toDegrees(atan2(-dx,dz));
        float yaw=Mth.approachDegrees(p.getYRot(),dir,24);
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot((float)toDegrees(atan2(-dy,hypot(dx,dz))));
        return abs(Mth.wrapDegrees(dir-yaw))<3;
    }
    private boolean walk(Minecraft mc,double x,double z){
        double a=x-u(mc.player),b=z-v(mc.player),d=hypot(a,b);
        if(d<.35)return ++still>=4;
        still=0;
        if(face(mc,h.ux*a+h.vx*b,-.08*d,h.uz*a+h.vz*b))mc.options.keyUp.setDown(true);
        return false;
    }
    private boolean at(Minecraft mc,int i){return walk(mc,path[i][0],path[i][1]);}
    private boolean gate(Minecraft mc){
        var state=mc.level.getBlockState(SeaBerth.gate(h.id));
        return state.is(Blocks.SPRUCE_FENCE_GATE)&&state.getValue(BlockStateProperties.OPEN);
    }
    private Windship vessel(Minecraft mc){
        var spot=SailingLane.berth(h.id);
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.mooring()&&
                w.distanceToSqr(spot.x(),SailingLane.DECK_Y,spot.z())<.1)return w;
        return null;
    }
    private Wayfarer actor(Minecraft mc){
        Wayfarer found=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&w.isAlive()&&target.equals(w.identity())){
            check(found==null,"duplicate "+target);
            found=w;
        }
        return found;
    }
    private int walked;
    private static void safe(Entity p,Vec3 prior,double limit){
        var now=p.position();
        check(p.isAlive()&&!p.isPassenger()&&!p.isInWaterOrBubble()&&now.y>=65.94&&now.y<=67.10&&
                (prior==null||now.subtract(prior).horizontalDistance()<limit&&abs(now.y-prior.y)<=.61),
                "broken wharf walk "+prior+" -> "+now);
    }
    void observe(ServerPlayer p){
        if(!started)return;
        int distance=p.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.WALK_ONE_CM));
        double limit=.91;
        if(server!=null&&p.position().subtract(server).horizontalDistance()>=limit){
            // Several client movement packets can be consumed in one server tick
            // while new chunks are still being compiled. Require vanilla footstep
            // credit for that same interval; keep a separate per-client limit.
            limit=Math.min(2.19,(distance-walked)*.01+.06);
            log("WHARF_BATCH cm="+(distance-walked)+" delta="+p.position().subtract(server).horizontalDistance());
        }
        walked=distance;
        safe(p,server,limit);
        check(!p.getAbilities().flying&&!p.isSpectator(),"flying wharf observer");
        if(server!=null)metres+=p.position().subtract(server).horizontalDistance();
        server=p.position();
        if(++samples%200==0)log("WHARF_WALK target="+target+" ticks="+samples+" metres="+metres+" feet="+server);
    }
    private boolean drive(Minecraft mc){
        mc.options.keyUp.setDown(false);
        mc.options.keyUse.setDown(false);
        if(mc.player==null||mc.level==null||mc.gameMode==null||mc.getOverlay()!=null||mc.isPaused())return false;
        check(++ticks<2400,"wharf timed out "+target+" "+phase+" next="+index+" feet="+mc.player.position());
        safe(mc.player,client,.91);client=mc.player.position();
        check(!mc.player.getAbilities().flying&&!mc.player.isSpectator(),"wharf camera flying");
        return true;
    }
    private void enter(Phase next){phase=next;ticks=ready=still=0;}
    private void begin(Minecraft mc){
        var p=mc.player;
        if(h.id==6){
            check(p.blockPosition().equals(SeaBerth.start())&&p.position().distanceToSqr(-16394.5,66,11973.5)<.01,
                    "expected native Salt Cliff pier "+p.position());
        }else if(u(p)>-17){
            var ship=vessel(mc);
            if(ship==null||!ship.aboard(p)||!gate(mc))return;
            deckStart=true;
        }else check(abs(u(p)+25.5)<1.7&&abs(v(p)-200)<1.25,"start Twinmast on the deck or after Arrival.client");
        started=true;
        log("WHARF_START target="+target+" feet="+p.position()+" deck="+deckStart+" time="+mc.level.getDayTime());
    }
    // Leave the main aisle and pass through the real gate. Starting at
    // the helm is also possible: stay on the same side of the aft mast.
    private boolean land(Minecraft mc){
        if(ashore)return true;
        var p=mc.player;
        if(deckStart){
            if(!gate(mc)||vessel(mc)==null)return false;
            if(abs(v(p)-199.5)>1.0&&turn==0){
                if(abs(u(p)+12)>2.1){
                    if(!walk(mc,u(p)<-12?-13.45:-10.55,v(p)))return false;
                }
                turn=1;
            }
            if(turn==1){
                if(!walk(mc,u(p)<-12?-13.45:-10.55,199.5))return false;
                turn=2;
            }
            if(!walk(mc,-25.5,199.5)||!p.onGround())return false;
            still=0;
        }
        ashore=true;
        check(abs(p.getY()-66)<.03,"not on the low pier "+p.position());
        return true;
    }
    private CompletableFuture<Void> confirm(Minecraft mc,boolean talking){
        var host=mc.getSingleplayerServer();
        UUID player=mc.player.getUUID(),uuid=interlocutor.getUUID();
        int id=interlocutor.getId();
        return CompletableFuture.runAsync(()->{
            var p=host.getPlayerList().getPlayer(player);
            var e=p.serverLevel().getEntity(uuid);
            check(e instanceof Wayfarer w&&w.isAlive()&&w.getId()==id&&target.equals(w.identity())&&
                    uuid.equals(Wayfarer.stableId(p.serverLevel(),target))&&w.speakingTo(p)==talking&&
                    (!talking||w.activity()==Wayfarer.Activity.TALK&&p.hasLineOfSight(w)&&p.distanceToSqr(w)<9),
                    "server conversation mismatch "+target+" speaking="+talking);
            log("WHARF_"+(talking?"TALK":"CLOSED")+" id="+target+" body="+id+" feet="+p.position()+
                    " npc="+e.position()+" range="+p.distanceTo(e));
        },host);
    }
    boolean open(Minecraft mc){
        if(phase==Phase.TALK)return true;
        if(!drive(mc))return false;
        if(phase==Phase.REQUEST){
            check(ticks<100,"use did not open "+target);
            if(!(mc.screen instanceof TravellerClient.Conversation ui)||ticks<10||
                    interlocutor.activity()!=Wayfarer.Activity.TALK)return false;
            check(!ui.isPauseScreen()&&ui.getTitle().getString().equals(interlocutor.line("name").getString()),
                    "wrong wharf conversation");
            if(reply==null)reply=confirm(mc,true);
            if(!reply.isDone())return false;
            reply.join();reply=null;
            enter(Phase.TALK);
            return true;
        }
        check(mc.screen==null&&phase==Phase.SEEK,"unexpected screen before wharf talk");
        if(!started){
            if(!mc.player.onGround())return false;
            begin(mc);
            if(!started)return false;
        }
        if(!land(mc))return false;
        var p=mc.player;
        // Look out to sea while the port wakes up. StreetLife does not
        // restore a resident in a player's direct line of sight.
        if(wait++<28){face(mc,0,-.08,1);return false;}
        Wayfarer w=actor(mc);
        if(ticks%160==0)log("WHARF_SEEK "+target+" next="+index+" player="+p.position()+
                " actor="+(w==null?"absent":w.position()));
        if(w!=null&&p.distanceToSqr(w)<2.72*2.72&&p.hasLineOfSight(w)){
            var d=w.position().add(0,1.24,0).subtract(p.getEyePosition());
            if(face(mc,d.x,d.y,d.z)&&p.onGround()&&++aim>=3&&
                    mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==w){
                interlocutor=w;
                mc.options.keyUse.setDown(true);
                KeyMapping.click(mc.options.keyUse.getKey());
                log("WHARF_USE id="+target+" feet="+p.position()+" npc="+w.position()+" range="+p.distanceTo(w));
                enter(Phase.REQUEST);
            }
            return false;
        }
        aim=0;
        if(at(mc,index)){
            previous=index;
            long clock=Math.floorMod(mc.level.getDayTime(),24000L);
            boolean inland=factor||clock>=12500&&clock<23000||w!=null&&v(w)<178;
            if(index==path.length-1||index==4&&!inland)step=-1;
            if(index==0)step=1;
            still=0;index+=step;
        }
        return false;
    }
    boolean close(Minecraft mc){
        if(phase==Phase.SHORE)return true;
        if(!drive(mc))return false;
        if(phase==Phase.TALK){
            if(mc.screen instanceof TravellerClient.Conversation ui)AtlasSmokeTalk.click(ui,"stop");
            else check(mc.screen==null,"return from trade panel before closing conversation");
            enter(Phase.EXIT);
            return false;
        }
        check(phase==Phase.EXIT&&ticks<100,"conversation failed to close");
        if(mc.screen!=null||ticks<6||interlocutor.activity()==Wayfarer.Activity.TALK)return false;
        if(reply==null)reply=confirm(mc,false);
        if(!reply.isDone())return false;
        reply.join();reply=null;
        index=max(0,previous);
        enter(Phase.SHORE);
        return true;
    }
    boolean board(Minecraft mc){
        if(phase==Phase.DONE)return true;
        if(!drive(mc))return false;
        if(phase==Phase.SHORE)enter(Phase.BOARD);
        if(phase==Phase.BOARD){
            check(mc.screen==null,"ship panel opened before B");
            if(index>=0){
                if(at(mc,index)){index--;still=0;}
                return false;
            }
            var ship=vessel(mc);
            if(ship==null||!gate(mc)||!walk(mc,-14,199.5)||!ship.aboard(mc.player)||!mc.player.onGround()||
                    !SailClient.onDeck()||!SailClient.toggleReady()||++ready<8)return false;
            var binding=SailClient.Keys.BOARD;
            var key=binding.getKey();
            check(!binding.isUnbound(),"ship key unbound");
            if(key.getType()==InputConstants.Type.KEYSYM){
                int code=key.getValue();
                int mods=switch(binding.getKeyModifier()){
                    case NONE -> 0;
                    case ALT -> GLFW_MOD_ALT;
                    case SHIFT -> GLFW_MOD_SHIFT;
                    case CONTROL -> Minecraft.ON_OSX?GLFW_MOD_SUPER:GLFW_MOD_CONTROL;
                };
                long window=mc.getWindow().getWindow();
                mc.keyboardHandler.keyPress(window,code,glfwGetKeyScancode(code),GLFW_PRESS,mods);
                mc.keyboardHandler.keyPress(window,code,glfwGetKeyScancode(code),GLFW_RELEASE,mods);
            }else KeyMapping.click(key);
            log("WHARF_BOARD id="+ship.getUUID()+" key="+key.getName()+" feet="+mc.player.position());
            enter(Phase.PANEL);
            return false;
        }
        check(phase==Phase.PANEL&&ticks<120,"no ship panel after B");
        if(!(mc.screen instanceof SailClientPanel ui)||ticks<7)return false;
        check(!ui.isPauseScreen()&&SailClient.onDeck(),"ship panel left the deck");
        started=false;
        enter(Phase.DONE);
        return true;
    }
}
