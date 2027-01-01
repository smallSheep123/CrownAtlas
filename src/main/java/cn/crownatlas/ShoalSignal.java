package cn.crownatlas;

import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.ShoalRun.*;
import static cn.crownatlas.ShoalTrail.*;
import static java.lang.Math.*;

/** The post opens one real passage. Idle freight is local to a bridge
 * observer. No ship is acquired by paddling under the arch and no actor
 * or chunk reference is retained in a save. */
final class ShoalSignal {
    static final String KEY="crownatlas_amber_bridge";
    private static final WeakHashMap<ServerLevel,ShoalSignal> visits=new WeakHashMap<>();
    private final ShoalRun run;
    private boolean blocked,announced,present;
    private ShoalSignal(ShoalRun run){this.run=run;}
    static ShoalRun saved(ServerLevel l){return l.getDataStorage().get(ShoalRun::read,KEY);}
    private static ShoalSignal visit(ServerLevel l){
        return visits.computeIfAbsent(l,level->new ShoalSignal(level.getDataStorage()
                .computeIfAbsent(ShoalRun::read,ShoalRun::new,KEY)));
    }
    private static void tell(ServerPlayer p,String text){
        p.sendSystemMessage(Component.translatable(TEXT+text));
    }
    static void signal(PlayerInteractEvent.RightClickBlock e,ServerPlayer p){
        var l=p.serverLevel();
        if(e.getLevel()!=l||l.dimension()!=Level.OVERWORLD||!SIGNAL.equals(e.getPos())||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator)||!ready(l))return;
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        if(!RoadCamp.single(l)||l.players().get(0)!=p||p.isSpectator()||!p.isAlive()||p.isPassenger()||
                p.isVehicle()||p.isSleeping()||p.isShiftKeyDown()||p.getAbilities().flying||
                e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty()||!p.onGround()||
                abs(p.getY()-DECK)>.1||p.getEyePosition().distanceToSqr(SIGNAL.getCenter())>25||
                !StoneFerry.reachable(p,SIGNAL))return;
        var s=visit(l);
        if(s.run.locked()||s.run.moving()||s.run.step()!=0){tell(p,s.blocked?"wait":"later");return;}
        if(!clear(l,0)||!s.draw(l,0,false)){tell(p,"wait");return;}
        if(s.run.release()){s.blocked=false;tell(p,"sent");}
    }
    private static Windship ship(ServerLevel level,int lane){
        var e=level.getEntity(identity(lane));
        return e instanceof Windship h&&h.shoalLane()==lane&&!h.isRemoved()?h:null;
    }
    private static void clearActors(ServerLevel l){
        for(int i=0;i<COUNT;i++){
            var body=ship(l,i);
            if(body!=null)body.discard();
        }
    }
    // Do not use the river escort's nearby-ship radius here. The parallel
    // decks intentionally fit inside it on a diagonal. Only these four
    // proven lanes may pass close; other ships, paddlers and swimmers stop us.
    private static boolean clear(ServerLevel l,int step){
        for(int lane=0;lane<COUNT;lane++){
            var pose=at(step,lane);
            if(!LakeFerry.open(l,pose))return false;
            var f=pose.frame();
            var area=new AABB(f.x()-16,61,f.z()-16,f.x()+16,87,f.z()+16);
            var mask=new PassageClearance.Footprint(f);
            for(var e:l.getEntities((net.minecraft.world.entity.Entity)null,area,e->e.isAlive()&&
                    (e instanceof Boat||e instanceof BridgeSkiff||e instanceof Windship||e instanceof ServerPlayer))){
                if(e instanceof Windship h){
                    int slot=h.shoalLane();
                    if(slot>=0&&slot<COUNT&&identity(slot).equals(h.getUUID()))continue;
                    return false;
                }
                var box=e.getBoundingBox();
                if(mask.overlaps(box.getCenter().x,box.getCenter().z,box.getXsize()*.5+.5,
                        box.getZsize()*.5+.5,box.minY>=71))return false;
            }
        }
        return true;
    }
    private boolean draw(ServerLevel l,int step,boolean move){
        for(int i=0;i<COUNT;i++){
            var h=ship(l,i);
            if(h==null){
                if(l.getEntity(identity(i))!=null)return false;
                h=new Windship(Voyages.SHIP.get(),l);
                h.setUUID(identity(i));
                h.presentShoal(i,at(step,i),move);
                if(!l.addFreshEntity(h))return false;
            }else h.presentShoal(i,at(step,i),move);
        }
        present=true;
        return true;
    }
    private boolean intact(ServerLevel l){
        if(!present)return false;
        for(int i=0;i<COUNT;i++)if(ship(l,i)==null)return false;
        return true;
    }
    private void pass(ServerLevel l,ServerPlayer p){
        if(run.locked())return;
        long now=l.getGameTime();
        run.renew(now,!present);
        int step=run.step();
        if(step==0&&!announced&&p.distanceToSqr(SIGNAL.getCenter())<=9*9){
            tell(p,"open");announced=true;
        }
        if(!run.moving()&&intact(l))return;
        if((blocked||!run.moving())&&now%5!=0)return;
        boolean here=intact(l)||clear(l,step)&&draw(l,step,false);
        if(!run.moving())return;
        if(!here||!clear(l,step+1)){
            if(!blocked){
                if(here)draw(l,step,false);
                tell(p,"wait");
            }
            blocked=true;return;
        }
        blocked=false;
        if(run.advance(true,now)){
            draw(l,run.step(),run.moving());
            if(run.step()==LAST)tell(p,"cleared");
        }
    }
    static void tick(ServerLevel l){
        if(l.dimension()!=Level.OVERWORLD)return;
        var seen=visits.get(l);
        var p=l.players().size()==1?l.players().get(0):null;
        double d=p==null?Double.POSITIVE_INFINITY:p.distanceToSqr(SIGNAL.getCenter());
        if(seen==null){
            if(d>32*32||p.getY()<88||!p.isAlive()||p.isSpectator()||!RoadCamp.single(l)||!ready(l))return;
            seen=visit(l);
        }else if(d>178*178||!RoadCamp.single(l)){
            clearActors(l);visits.remove(l);return;
        }
        if(p!=null&&p.isAlive()&&!p.isSpectator())seen.pass(l,p);
    }
}
