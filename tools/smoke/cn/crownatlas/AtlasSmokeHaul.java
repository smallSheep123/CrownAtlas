package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Observe the real salt-pier worker after one normal LOAD. No clock,
 * ledger, cargo, player or worker relocation here. */
final class AtlasSmokeHaul {
    private static final String ID="harbour/6";
    private static final HarbourPlan PIER=HarbourPlan.ALL[6];
    private UUID who;
    private int laden,empty;
    private long revision=-1;
    private double prior=Double.NaN,peak;
    private volatile boolean dropped,returned;
    private boolean boxShot,backShot;
    private static double u(Wayfarer w){return (w.getX()-PIER.x-.5)*PIER.ux;}
    private static double v(Wayfarer w){return (w.getZ()-PIER.z-.5)*PIER.vz;}
    void sample(ServerPlayer player,Windship ship,ShipRecord record){
        var level=player.serverLevel();
        if(who==null)who=Wayfarer.stableId(level,ID);
        if(!(level.getEntity(who) instanceof Wayfarer worker)){
            check(laden==0,"quay worker vanished");
            return;
        }
        check(worker.role()==Wayfarer.Role.FOREMAN&&!ship.aboard(worker)&&worker.isAlive(),"wrong tally worker");
        boolean carrying=worker.hauling();
        if(record.load==0){check(!carrying,"parcel before real cargo");return;}
        if(revision<0)revision=record.revision;
        check(record.stage==ShipRecord.Stage.SIGNED&&record.job==ShipRecord.Job.CAPTAIN&&
                record.load==1&&record.delivered==0&&ship.cargo()==1&&record.revision==revision,"manifest changed");
        if(!carrying&&laden==0)return;
        double u=u(worker),z=v(worker);
        if(!returned){
            check(u>=-28.55&&u<-23.45&&abs(z-202)<.65&&abs(worker.getY()-66)<.05&&
                    worker.onGround()&&!worker.isInWaterOrBubble(),"off pier u="+u+" v="+z+" y="+worker.getY());
            if(Double.isFinite(prior))peak=max(peak,abs(prior-u));
            prior=u;
        }
        if(carrying){
            check(!dropped&&worker.getMainHandItem().isEmpty(),"duplicate load or book in hand");
            if(laden++==0){
                check(abs(u+28)<.5,"lifted away from yard "+u);
                log("HAUL_PICK id="+who+" u="+u+" v="+z+" qty="+record.load);
            }
        }else{
            if(!dropped){
                check(abs(u+24)<.55,"delivered away from handover "+u);
                dropped=true;
                log("HAUL_DROP u="+u+" v="+z+" ladenTicks="+laden);
            }
            empty++;
            if(!returned&&abs(u+28)<.4){
                returned=true;
                log("HAUL_RETURN u="+u+" v="+z+" emptyTicks="+empty);
            }
        }
    }
    boolean observe(Minecraft mc,int age,BiPredicate<Minecraft,String> photo){
        check(age<1000,"no visible shore transfer");
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&ID.equals(w.identity())){
            var p=mc.player;
            double dx=w.getX()-p.getX(),dz=w.getZ()-p.getZ();
            float yaw=(float)toDegrees(atan2(-dx,dz));
            p.setYRot(yaw);p.setYHeadRot(yaw);
            p.setXRot((float)toDegrees(atan2(p.getEyeY()-w.getY()-1,hypot(dx,dz))));
            if(!boxShot&&w.hauling()&&u(w)>-27.2)boxShot=photo.test(mc,"bundle");
            if(boxShot&&dropped&&!w.hauling()&&!backShot)backShot=photo.test(mc,"empty");
            break;
        }
        return returned&&boxShot&&backShot&&empty>40;
    }
    boolean verify(ShipRecord v){
        boolean pass=returned&&boxShot&&backShot&&peak>.02&&peak<.5&&laden>14&&empty>40&&
                revision==v.revision&&v.wage()==0&&v.load==1&&v.delivered==0;
        log("HAUL_END pass="+pass+" id="+who+" laden="+laden+" empty="+empty+" peak="+peak+
                " cargo="+v.load+" revision="+v.revision+" returned="+returned);
        return pass;
    }
}
