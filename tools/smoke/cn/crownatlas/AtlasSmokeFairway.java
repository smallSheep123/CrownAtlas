package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.event.ViewportEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/** Unskipped Salt Cliff approach, actual captain's orders, no extra chunk
 * tickets. Only the middle photo uses a closer lens from the same eye. */
final class AtlasSmokeFairway {
    static boolean matches(String s){return s.equals("fairway_helm")||s.equals("rain_fairway_hold")||s.equals("fairway_pass");}
    final String name;
    private final boolean turn,hold;
    private final int start=abs(Fairway.station(6,7));
    private final ShipFrame origin;
    private UUID hull,pilot,hand;
    private double lastX,lastZ,peak,gap=999,near=999,far,wide;
    private int count,signal,worked,returned,stationary;
    private volatile int seen,retired;
    private int steps,pictures,client,gesture;
    private boolean pending,fired;
    private double lens;

    AtlasSmokeFairway(String name){
        this.name=name;turn=name.equals("fairway_helm");hold=name.equals("rain_fairway_hold");
        var p=SailingLane.between(6,7).at(start);
        origin=ShipFrame.of(p.x(),p.z(),p.yaw());
    }
    void sample(ServerPlayer p,Windship ship,ShipRecord v){
        var level=p.serverLevel();
        if(v.course.progress()<start&&hull==null)return;
        check(!v.raid.underway()&&v.raidState==0&&!v.escort.active()&&!v.mooring.visible()&&
                !v.training()&&v.salvaged==0&&v.wage()==0&&v.load==1,"fairway disturbed jobs");
        if(!v.fairway.active()){
            if(hull==null){check(v.course.progress()<start+1,"no fairway");return;}
            check(level.getEntity(hull)==null&&level.getEntity(pilot)==null&&level.getEntity(hand)==null,"stray lighter or crew");
            if(++retired==1)log("FAIRWAY_RETIRED along="+v.course.progress()+" distance="+far+" frames="+count);
            return;
        }
        var boats=level.getEntitiesOfClass(EscortBoat.class,ship.getBoundingBox().inflate(100),EscortBoat::lighter);
        check(v.fairway.passed&&boats.size()==1&&retired==0,"missing or duplicated lighter");
        var b=boats.get(0);var f=b.frame();
        check(b.getPassengers().size()==2&&b.company()==0&&b.side()==-1,"wrong company");
        if(hull==null){
            hull=b.getUUID();
            log("FAIRWAY_ENTER along="+v.course.progress()+" bearing="+origin.u(b.getX(),b.getZ())+" hull="+hull);
        }else{
            double step=hypot(lastX-b.getX(),lastZ-b.getZ());
            peak=max(peak,step);
            check(hull.equals(b.getUUID())&&step>.46&&step<.56,"stalled or jumping lighter");
        }
        lastX=b.getX();lastZ=b.getZ();
        var c=v.course;
        var pose=new EscortCourse.Pose(lastX,lastZ,b.getYRot(),EscortCourse.Phase.OVERTAKE);
        gap=min(gap,EscortCourse.separation(new SailingLane.Pose(c.x(),c.z(),c.yaw(),false),pose));
        wide=max(wide,-origin.u(lastX,lastZ));
        far=hypot(lastX-ship.getX(),lastZ-ship.getZ());near=min(near,far);
        check(gap>2.5,"fouled merchantman");
        if(c.anchor()&&c.speed()==0)stationary++;
        for(var actor:b.getPassengers()){
            check(actor instanceof Wayfarer,"not a crew member");
            var w=(Wayfarer)actor;
            boolean aft=w.role()==Wayfarer.Role.PILOT;
            check(w.isAlive()&&w.isInvulnerable()&&!ship.aboard(w)&&w.identity().startsWith("deck/lighter/")&&
                    abs(w.getY()-EscortCourse.DECK)<.01&&abs(f.u(w.getX(),w.getZ())-Fairway.seatU(aft))<.02&&
                    abs(f.v(w.getX(),w.getZ())-Fairway.seatV(aft))<.02,"unseated lighter crew");
            if(aft){
                check((pilot==null||pilot.equals(w.getUUID()))&&w.activity()==Wayfarer.Activity.HELM,"wrong pilot");
                pilot=w.getUUID();
            }else{
                check(w.role()==Wayfarer.Role.HAND&&(hand==null||hand.equals(w.getUUID())),"wrong hand");
                hand=w.getUUID();
                if(w.activity()==Wayfarer.Activity.GUARD){
                    check(hold?w.getMainHandItem().is(Items.LANTERN):w.getMainHandItem().isEmpty(),"wrong salute");
                    signal++;
                }
                if(w.activity()==Wayfarer.Activity.WORK&&w.getMainHandItem().is(Items.LEAD)){
                    if(signal==0)worked++;else returned++;
                }
            }
        }
        check(pilot!=null&&hand!=null,"duplicate post");
        seen=++count;
    }
    void zoom(ViewportEvent.ComputeFov event){
        if(lens>0&&event.usedConfiguredFov())event.setFOV(lens);
    }
    boolean drive(Minecraft mc,Windship ship,VesselCourse c,Consumer<SailOrder> order,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(seen==0){
            p.setYRot(ship.getYRot()+17);p.setXRot(2);
            check(c.progress()<start+5,"passed unseen");return false;
        }
        if(steps==0&&turn){order.accept(HELM);steps++;return false;}
        if(steps==1&&turn){order.accept(RIGHT);steps++;return false;}
        if(steps==2&&turn&&seen>44){order.accept(RELEASE);steps++;return false;}
        if(steps==0&&hold){order.accept(HOLD);steps++;return false;}
        if(steps==1&&hold&&retired>=6){order.accept(RESUME);steps++;return false;}
        EscortBoat boat=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof EscortBoat b&&b.lighter()){
            check(boat==null,"double lighter on client");boat=b;
        }
        if(boat!=null){
            client++;
            double dx=boat.getX()-p.getX(),dz=boat.getZ()-p.getZ(),range=hypot(dx,dz);
            boolean saluting=false,working=false;
            for(var actor:boat.getPassengers())if(actor instanceof Wayfarer w&&w.role()==Wayfarer.Role.HAND){
                saluting=w.activity()==Wayfarer.Activity.GUARD;
                working=w.activity()==Wayfarer.Activity.WORK;
            }
            if(saluting)gesture++;
            boolean close=pictures==1;
            lens=close?max(14,min(34,toDegrees(2*atan(4.2/range)))):0;
            float yaw=(float)toDegrees(atan2(-dx,dz));
            p.setYRot(yaw);p.setYHeadRot(yaw);
            p.setXRot((float)toDegrees(atan2(p.getEyeY()-(close?67.1:66.6),range)));
            if(pictures==0&&client>=16||pictures==1&&saluting&&gesture>=15||
                    pictures==2&&gesture>0&&working&&range>=46)pending=true;
        }else lens=0;
        if(pending&&photo.test(mc,pictures==0?"oncoming":pictures==1?"abeam":"outgoing")){
            pending=false;pictures++;
        }
        if(retired<24)return false;
        check(boat==null&&pictures==3&&client>105&&gesture>16,"incomplete client crossing "+pictures+" "+client+" "+gesture);
        if(c.speed()<.47||c.manual()||c.anchor()||c.progress()<start+85)return false;
        return true;
    }
    boolean verify(ShipRecord v,int orders,int captures){
        log("FAIRWAY_END "+name+" frames="+count+" client="+client+" gesture="+gesture+" signal="+signal+
                " lash="+worked+"/"+returned+" gap="+gap+" closest="+near+" exit="+far+" outer="+wide+
                " peak="+peak+" still="+stationary+" clear="+retired+" shots="+pictures);
        return v.onDuty()&&v.fairway.passed&&!v.fairway.active()&&retired>=24&&count>=130&&far>65&&near<40&&
                worked>=12&&returned>=12&&signal>=20&&pictures==3&&captures==5&&orders==(turn?6:hold?5:3)&&
                (turn?wide>33:wide<=24.01)&&(!hold||stationary>75);
    }
}
