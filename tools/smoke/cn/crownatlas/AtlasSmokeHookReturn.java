package cn.crownatlas;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Two ordinary reloads of the marked scratch save. First: no fixture,
 * leave with the practice skiff present. Second: advance only the voyage
 * kinematics, then return to live steering for the last 44 m. */
final class AtlasSmokeHookReturn {
    private final AtlasSmokeEscort escort=new AtlasSmokeEscort("voyage_hooks");
    private final Set<String> captures=new HashSet<>();
    private static final Field STATE=field();
    private static Field field(){
        try{
            var f=SailClient.class.getDeclaredField("state");f.setAccessible(true);return f;
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private static SailState state(){
        try{return (SailState)STATE.get(null);}
        catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }

    private static final int TO=7;
    private volatile boolean assigned,live,earned,landed,paid,fixture;
    private volatile VesselCourse course;
    private volatile UUID boat,rider;
    private volatile long opening=-1,run=-1;
    private long beforePay;
    private int cleared,moved,approaching;
    private boolean closed,open,crossed;
    private int signing,retreat,landing,stuck,panelAge,pressAt=-40,tick,settled,used;
    private boolean credit,restored;
    private int still;
    private float lockYaw,lockPitch;
    private volatile double serverU,serverV;
    private int receipts;
    boolean endpoint(){return fixture;}
    boolean paid(){return paid;}
    void stage(){check(restored&&!fixture,"skipped untouched reload");fixture=true;}
    void use(){if(!fixture){escort.used();used++;}}

    private void clearActors(ServerPlayer p,Windship ship,ShipRecord v,boolean stable){
        var level=p.serverLevel();
        check(boat!=null&&rider!=null&&!v.escort.active()&&v.escort.boat()==null&&v.escort.rival()==null&&
                ship.hook()==0&&!v.guard.cast.hanging()&&v.guard.cast.zone()==-1&&
                level.getEntity(boat)==null&&level.getEntity(rider)==null,"stale drill after reload");
        var area=ship.getBoundingBox().inflate(60);
        check(level.getEntitiesOfClass(EscortBoat.class,area).isEmpty()&&
                level.getEntitiesOfClass(Wayfarer.class,area,w->w.identity().startsWith("deck/escort/")).isEmpty(),
                "orphan training actor");
        if(stable){
            var group=level.getEntitiesOfClass(Wayfarer.class,area,w->!GuestProbe.guest(w)&&ship.aboard(w));
            check(group.size()==4&&group.stream().map(Wayfarer::identity).distinct().count()==4&&
                    level.getEntitiesOfClass(Windship.class,area).size()==1,"missing or repeated ship crew");
        }
    }
    private static void unpaid(ShipRecord v){
        check(v.job==ShipRecord.Job.WATCH&&v.load==0&&v.delivered==0&&v.work==0&&v.assist.pay()==0&&
                !v.drillPassed&&!v.training()&&v.guard.cast.paid()==1&&v.guard.wage()==1,
                "unexpected work, training or hook credit");
    }
    void sample(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,boolean reload,int samples){
        if(opening<0)opening=book.coins(p.getUUID());
        if(!reload){
            check(book.coins(p.getUUID())==opening,"cash changed before docking");
            if(!v.owns(p))return;
            check(v.job==ShipRecord.Job.WATCH&&v.load==0&&v.course.from()==6&&v.course.to()==TO,
                    "expected Salt Cliff watch contract");
            assigned=true;
            if(!v.onDuty())return;
            if(run<0)run=v.run;
            var deck=p.serverLevel().getEntitiesOfClass(Wayfarer.class,ship.getBoundingBox().inflate(18),
                    w->!GuestProbe.guest(w)&&ship.aboard(w));
            escort.sample(p,ship,v,opening,deck.size());
            if(v.escort.active()){
                if(boat==null){boat=v.escort.boat().getUUID();rider=v.escort.rival().getUUID();}
                check(v.escort.boat().getUUID().equals(boat)&&v.escort.rival().getUUID().equals(rider),"changed skiff");
                live=true;
            }else check(!live,"practice skiff gone before disconnect");
            if(v.guard.cast.paid()!=0){
                unpaid(v);
                check(live&&v.escort.phase()==EscortCourse.Phase.BEAM&&v.guard.cast.zone()==0&&
                        !v.guard.cast.hanging()&&ship.hook()==0,"lost first beam");
                earned=true;
            }
            course=v.course;
            return;
        }
        clearActors(p,ship,v,samples>36&&samples%8==0);
        if(v.free()){
            check(fixture&&landed&&v.port()==TO&&v.guard.cast.paid()==0&&v.guard.wage()==0&&
                    book.coins(p.getUUID())==opening+6&&v.revision==beforePay+1,"wrong or repeated settlement");
            if(!paid)log("HOOK_RETURN_PAID base=5 rail=1 before="+opening+" after="+book.coins(p.getUUID()));
            paid=true;
            var gate=SeaBerth.gate(TO);
            if(p.blockPosition().getX()==gate.getX()&&p.onGround()){
                AtlasSmokeArrival.gates(p.serverLevel(),TO,true);crossed=true;
            }
            return;
        }
        check(!paid&&v.owns(p)&&v.run==run&&book.coins(p.getUUID())==opening&&
                v.course.from()==6&&v.course.to()==TO,"wrong restored ledger");
        unpaid(v);
        if(!fixture){
            check(v.onDuty()&&v.wage()==0,"paid before arrival");
            var f=ship.frame();
            serverU=f.u(p.getX(),p.getZ());serverV=f.v(p.getX(),p.getZ());
            if(samples>36)cleared++;
        }else if(v.onDuty()){
            if(v.remaining()<36&&v.course.speed()<0)moved++;
            if(v.remaining()>3&&v.remaining()<12){
                AtlasSmokeArrival.gates(p.serverLevel(),TO,false);closed=true;
            }
            approaching++;
        }else{
            check(v.stage==ShipRecord.Stage.ARRIVAL&&v.course.arrived()&&v.wage()==6&&
                    ship.aboard(p)&&moved>0&&closed,"incomplete live arrival");
            AtlasSmokeArrival.gates(p.serverLevel(),TO,true);
            beforePay=v.revision;open=true;landed=true;
        }
    }

    void disk(CompoundTag ledger,CompoundTag entry,CompoundTag player){
        var loaded=VoyageBook.read(ledger);
        var v=loaded.find(entry.getUUID("ship"));
        check(v!=null&&v.onDuty()&&v.run==run&&v.customer.equals(player.getUUID("UUID"))&&
                loaded.coins(v.customer)==opening&&v.course.from()==6&&v.course.to()==TO&&
                !v.escort.active()&&v.guard.cast.zone()==-1&&v.course.progress()>325&&
                entry.getInt("railDrill")==1,"invalid saved drill");
        unpaid(v);
        log("HOOK_RETURN_DISK untouched="+!fixture+" run="+run+" m="+v.course.progress()+
                " due="+v.guard.wage()+" silver="+opening+" oldBoat="+boat+" oldRider="+rider);
        if(!fixture)return;
        check(restored&&cleared>=30&&v.remaining()>100,"endpoint needs a verified natural reload");
        var feet=player.getList("Pos",Tag.TAG_DOUBLE);
        var f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        double u=f.u(feet.getDouble(0),feet.getDouble(2)),z=f.v(feet.getDouble(0),feet.getDouble(2));
        check(abs(u-1.6)<.85&&abs(z)<.85&&abs(feet.getDouble(1)-67)<.02,"not standing on the exit lane "+u+","+z);
        int simulated=0;
        v.course=v.course.order(false,2,0,false);
        while(v.remaining()>44){
            v.course=v.course.tick();v.sailingTicks++;
            check(++simulated<120000&&!v.course.anchor(),"stalled endpoint");
        }
        check(v.remaining()>43&&v.course.speed()<0&&v.course.pilotage(),"not approaching berth");
        var to=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        feet.set(0,DoubleTag.valueOf(to.wx(u,z)));feet.set(2,DoubleTag.valueOf(to.wz(u,z)));
        // No role, results, money, order revision or paid bit is copied in.
        var projected=v.write();
        for(String key:new String[]{"along","x","z","yaw","speed","rudder","manual","sail","anchor","helm","time"})
            entry.put(key,projected.get(key).copy());
        var checkBook=VoyageBook.read(ledger);
        var staged=checkBook.find(v.id);
        check(staged!=null&&checkBook.coins(v.customer)==opening&&staged.run==run&&
                staged.revision==v.revision&&staged.guard.wage()==1,"changed pay staging endpoint");
        unpaid(staged);
        log("HOOK_RETURN_ENDPOINT endpointOnly=true simulated="+simulated+" remaining="+v.remaining()+
                " retainedRail="+entry.getInt("railDrill")+" revision="+v.revision+" u="+u+" v="+z);
    }

    private static void face(Minecraft mc,float yaw,float pitch){
        mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);mc.player.setXRot(pitch);
    }
    private boolean walk(Minecraft mc,Windship ship,double u,double v){
        var f=ship.frame();
        double dx=f.wx(u,v)-mc.player.getX(),dz=f.wz(u,v)-mc.player.getZ();
        if(hypot(dx,dz)<.34){stuck=0;return true;}
        face(mc,(float)toDegrees(atan2(-dx,dz)),11);
        mc.options.keyUp.setDown(true);
        stuck=mc.player.horizontalCollision?stuck+1:0;
        check(stuck<35,"blocked walking to "+u+","+v+" feet="+mc.player.position());
        return false;
    }
    private boolean board(Minecraft mc){
        if(mc.screen==null){
            panelAge=0;
            if(tick-pressAt>=23){pressAt=tick;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        check(mc.screen instanceof SailClientPanel&&!mc.isPaused(),"unexpected sailing board");
        return ++panelAge>=5;
    }
    private boolean snap(Minecraft mc,String label,BiPredicate<Minecraft,String> photo){
        if(captures.contains(label))return true;
        if(!photo.test(mc,"rail_"+label))return false;
        captures.add(label);return true;
    }
    private boolean click(Minecraft mc,SailOrder action,String capture,BiPredicate<Minecraft,String> photo){
        if(!board(mc))return false;
        var ui=mc.screen;
        for(var child:ui.children())if(child instanceof AbstractWidget b&&b.active&&b.visible&&
                b.getMessage().getString().equals(SailText.action(action).getString())){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            if(capture!=null&&!snap(mc,capture,photo))return false;
            check(b.isMouseOver(x,y)&&ui.mouseClicked(x,y,0),"real button not clicked "+action);
            ui.mouseReleased(x,y,0);
            if(mc.screen==ui)ui.keyPressed(GLFW_KEY_ESCAPE,0,0);
            log("HOOK_RETURN_CLICK "+action+" xy="+x+","+y+" t="+tick);
            return true;
        }
        check(panelAge<75,"no "+action+" on board "+state());return false;
    }
    boolean first(Minecraft mc,Windship ship,BiPredicate<Minecraft,String> photo){
        tick++;
        if(signing==0){
            if(tick>10&&click(mc,WATCH,"sign",photo))signing++;
        }else if(signing==1){
            if(assigned&&click(mc,CAST,null,photo))signing++;
        }else if(signing==2){
            if(course!=null&&walk(mc,ship,-1.7,7.8))signing++;
        }else{
            if(!credit)escort.drive(mc,ship,course,false,(u,v)->walk(mc,ship,u,v),(game,name)->{
                boolean done=snap(game,name,photo);
                if(done&&name.equals("credit")){
                    credit=true;
                    lockYaw=game.player.getYRot();lockPitch=game.player.getXRot();
                }
                return done;
            });
            if(credit){
                // Stop tracking the moving skiff. Leave ordinary position/look
                // packets ten ticks to reach the integrated server before quitting.
                face(mc,lockYaw,lockPitch);
                if(++still<=10)return false;
                var s=state();
                check(used==2&&earned&&live&&s!=null&&s.escortPay()==1&&s.balance()==opening&&
                        ship.hook()==0&&!s.has(UNHOOK)&&mc.screen==null,"missing acknowledged rail credit");
                int boats=0,riders=0;
                for(var e:mc.level.entitiesForRendering()){
                    if(e instanceof EscortBoat&&e.getUUID().equals(boat))boats++;
                    if(e instanceof Wayfarer&&e.getUUID().equals(rider)&&e.isPassenger())riders++;
                }
                check(boats==1&&riders==1,"practice boat must still be visible at disconnect");
                log("HOOK_RETURN_LEAVE activeBoat="+boat+" rider="+rider+" paidMask=1 uses="+used+
                        " m="+course.progress()+" wallet="+opening);
                return true;
            }
        }
        return false;
    }

    private Windship restoredShip(Minecraft mc,UUID id){
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering()){
            check(!(e instanceof EscortBoat)&&!(e instanceof Wayfarer w&&w.identity().startsWith("deck/escort/"))
                    &&!e.getUUID().equals(boat)&&!e.getUUID().equals(rider),"old client drill visible after reload");
            if(e instanceof Windship s&&s.getUUID().equals(id)){
                check(ship==null&&s.hook()==0,"repeated client hull or hook");ship=s;
            }
        }
        check(ship!=null,"lost client hull");
        var crew=new HashSet<String>();
        int count=0;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&ship.aboard(w)&&!GuestProbe.guest(w)){
            count++;crew.add(w.identity());
        }
        check(count==4&&crew.size()==4,"duplicate or missing client crew "+count+" "+crew);
        return ship;
    }
    boolean after(Minecraft mc,UUID id,BiPredicate<Minecraft,String> photo){
        tick++;
        var ship=restoredShip(mc,id);
        if(retreat==0){
            if(!board(mc))return false;
            var s=state();
            check(s!=null&&s.ship().equals(id)&&s.owner()&&s.job()==ShipRecord.Job.WATCH&&
                    s.escortPay()==1&&!s.has(UNHOOK)&&!s.has(RECALL)&&s.balance()==opening&&s.wage()==0,
                    "stale manifest at sea "+s);
            if(snap(mc,"restored",photo)){
                mc.screen.keyPressed(GLFW_KEY_ESCAPE,0,0);retreat++;
                log("HOOK_RETURN_RESTORED due="+s.escortPay()+" balance="+s.balance()+" crew=4 escorts=0");
            }
        }else if(retreat==1){
            if(walk(mc,ship,1.65,6.15))retreat++;
        }else if(retreat==2){
            // The authoritative frame is ahead of a moving client by
            // about three packets. Walk to the aisle and let the feet settle.
            if(walk(mc,ship,1.6,2.0))retreat++;
        }else{
            double u=serverU,v=serverV;
            // The hull advances another tick while the final packet is
            // saved, so finish half a metre ahead of the server's aisle.
            if(settled>=8&&(abs(u-1.6)>.44||abs(v-.50)>.29)){
                // Nudge with normal W input only. Do not relocate the saved
                // player or weaken the exact deck checks in the fixture.
                double dx=ship.frame().wx(1.6-u,.50-v)-ship.getX();
                double dz=ship.frame().wz(1.6-u,.50-v)-ship.getZ();
                face(mc,(float)toDegrees(atan2(-dx,dz)),9);
                mc.options.keyUp.setDown(true);settled=0;
                log("HOOK_RETURN_ALIGN serverU="+u+" serverV="+v);return false;
            }
            face(mc,0,4);
            if(++settled>10&&mc.player.onGround()&&cleared>=30){restored=true;return true;}
        }
        return false;
    }

    boolean landing(Minecraft mc,UUID id,BiPredicate<Minecraft,String> photo){
        tick++;
        var p=mc.player;
        var ship=restoredShip(mc,id);
        if(!landed||!ship.mooring())return false;
        face(mc,-90,6);
        var gate=SeaBerth.gate(TO);
        if(landing==0){
            var s=state();
            if(s==null||s.stage()!=ShipRecord.Stage.ARRIVAL)return false;
            check(s.escortPay()==1&&s.wage()==6&&s.balance()==opening,"bad live settlement "+s);
            if(click(mc,SETTLE,"settle",photo))landing++;
        }else if(landing==1){
            var s=state();
            if(!paid||s==null||s.balance()!=opening+6)return false;
            var receipt=SailClient.receipt();
            check(receipt!=null&&receipt.key().equals("balanceAdded")&&receipt.before()==opening&&
                    receipt.after()==opening+6&&!s.has(SETTLE)&&s.escortPay()==0,"missing or repeatable receipt "+s);
            if(++receipts>=5&&snap(mc,"receipt",photo))landing++;
        }else if(landing==2){
            check(!p.isInWaterOrBubble()&&!p.getAbilities().flying&&!p.isPassenger()&&p.getY()>65.94,"walk-off failed");
            double along=p.getX()-gate.getX()-.5;
            double dz=gate.getZ()+.5+.65-p.getZ();
            if(along<8){
                face(mc,(float)toDegrees(atan2(-max(.85,min(2,8-along)),dz)),9);
                mc.options.keyUp.setDown(true);
            }else {landing++;settled=0;}
        }else{
            face(mc,90,-7);
            if(++settled>=26&&p.onGround()&&!ship.aboard(p))return snap(mc,"ashore",photo);
        }
        return false;
    }
    void verify(ServerPlayer p,UUID id,int photos){
        var level=p.serverLevel();
        check(earned&&credit&&restored&&cleared>=30&&open&&closed&&crossed&&paid&&landing==3&&
                p.onGround()&&abs(p.getY()-66)<.05&&!p.isInWaterOrBubble()&&
                level.getEntity(id) instanceof Windship ship&&ship.mooring()&&!ship.aboard(p)&&
                VoyageBook.get(level).coins(p.getUUID())==opening+6&&
                photos==captures.size()&&captures.containsAll(Set.of("sign","offer","beam","credit","restored","settle","receipt","ashore")),
                "partial hook return "+captures);
        log("HOOK_RETURN_END pass=true reloads=2 untouchedTicks="+cleared+" lastApproachTicks="+approaching+
                " starting="+opening+" ending="+(opening+6)+" shots="+photos+" feet="+p.position());
    }
}
