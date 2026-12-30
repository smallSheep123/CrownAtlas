package cn.crownatlas;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The QA swimmer approaches from an unmodified moving deck. Observe
 * actual hull displacement, not its script clock or animation flags. */
final class AtlasSmokeSwimmer {
    static final int START=abs(Fairway.station(6,7));
    private UUID id,pilot,hand;
    private double x,z,closest=1000;
    private int moving,continued,clear;
    volatile int held;

    void sample(ServerPlayer p,Windship ship,ShipRecord v){
        var level=p.serverLevel();
        if(!v.fairway.active()){
            if(id==null){check(v.course.progress()<START+1,"passed the unobserved lighter");return;}
            check(level.getEntity(id)==null&&level.getEntity(pilot)==null&&level.getEntity(hand)==null,"stale lighter");
            clear++;return;
        }
        var near=level.getEntitiesOfClass(EscortBoat.class,ship.getBoundingBox().inflate(100),EscortBoat::lighter);
        check(clear==0&&near.size()==1,"duplicate lighter");
        var boat=near.get(0);
        check(boat.getPassengers().size()==2,"lost lighter crew");
        for(var part:boat.getParts())check(!part.canBeCollidedWith()||
                !part.getBoundingBox().intersects(p.getBoundingBox()),"swimmer in hull");
        if(id==null){
            id=boat.getUUID();pilot=boat.getPassengers().get(0).getUUID();hand=boat.getPassengers().get(1).getUUID();
        }else{
            check(id.equals(boat.getUUID())&&pilot.equals(boat.getPassengers().get(0).getUUID())&&
                    hand.equals(boat.getPassengers().get(1).getUUID()),"replaced crew");
            double d=hypot(x-boat.getX(),z-boat.getZ());
            if(d<1e-6){
                check(p.isInWater()&&!ship.aboard(p)&&v.course.anchor()&&v.course.speed()==0,"unsolicited stop");
                if(held++==0)log("SWIMMER_BRAKE moving="+moving+" feet="+p.position()+" boat="+boat.position());
            }else{
                check(d>=.47&&d<=.56,"jumping boat");
                if(held==0)moving++;
                else if(++continued==1)log("SWIMMER_FREE held="+held+" p="+p.position()+" boat="+boat.position());
            }
        }
        x=boat.getX();z=boat.getZ();
        closest=min(closest,hypot(p.getX()-x,p.getZ()-z));
    }
    void watch(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof EscortBoat boat&&boat.lighter()){
            var p=mc.player;
            float yaw=(float)toDegrees(atan2(p.getX()-boat.getX(),boat.getZ()-p.getZ()));
            p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(-12);
            return;
        }
        throw new IllegalStateException("held lighter not tracked");
    }
    void verify(){
        log("SWIMMER_COMPLETE moving="+moving+" held="+held+" continued="+continued+" clear="+clear+" closest="+closest);
        check(moving>55&&held>=40&&continued>45&&clear>10&&closest<20&&closest>4.5,"incomplete swimmer crossing");
    }
}
