package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;

/** Observe the lookout from the weather rail. All helm controls stay
 * with the automatic pilot; no time, save, position or cost changes. */
final class AtlasSmokeShoalSignal {
    private int leg,frames,hits,episodes,foam;
    private boolean pointing,pending,shot;
    private double peak,first,last;
    boolean tick(Minecraft mc,Windship ship,VesselCourse c,AtlasSmokeHelm helm){
        check(!c.manual()&&!c.anchor()&&c.speed()>.38,"signal altered course");
        var p=mc.player;
        var lane=SailingLane.between(c.from(),c.to()).at(c.progress());
        check(hypot(lane.x()-c.x(),lane.z()-c.z())<.01,"automatic line drift");
        if(leg==0){if(helm.walk(mc,ship,-2.8,-7.40))leg++;return false;}
        if(leg==1){if(helm.walk(mc,ship,-2.8,6.88))leg++;return false;}
        check(c.progress()<432,"missed gesture");
        Wayfarer sailor=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&w.role()==Wayfarer.Role.WATCH&&
                w.identity().equals("deck/"+ship.getUUID()+"/3")&&w.onWindship()){
            check(sailor==null,"duplicated lookout");sailor=w;
        }
        if(sailor==null)return false;
        var bar=Shoal.SALT;
        double ax=bar.x+.5,az=bar.z+.5;
        double yaw=toDegrees(atan2(p.getX()-sailor.getX(),sailor.getZ()-p.getZ()));
        double toBank=toDegrees(atan2(p.getX()-ax,az-p.getZ()));
        double turn=IEEEremainder(toBank-yaw,360);
        p.setYRot((float)(yaw+turn*(shot?.90:.40)));p.setYHeadRot(p.getYRot());
        p.setXRot(6);
        var wave=StormSail.TIDE.shoal();
        if(wave!=null&&wave.site==bar)foam=max(foam,wave.foam);
        boolean now=sailor.activity()==Wayfarer.Activity.WORK&&sailor.getMainHandItem().is(Items.SPYGLASS);
        if(now){
            if(!pointing){episodes++;first=c.progress();}
            last=c.progress();
            frames++;
            double target=toDegrees(atan2(sailor.getX()-ax,az-sailor.getZ()));
            double error=abs(IEEEremainder(sailor.getYRot()-target,360));
            if(error<=7)hits++;
            peak=max(error,peak);
            if(frames>=10&&!shot)pending=true;
        }
        pointing=now;
        if(pending&&helm.photo(mc,"shoal_point")){pending=false;shot=true;}
        return c.progress()>411&&shot&&!pointing;
    }
    void verify(ShipRecord v){
        log("SHOAL_SIGNAL frames="+frames+" accurate="+hits+" episodes="+episodes+" peak="+peak+
                " first="+first+" last="+last+" foam="+foam+" seen="+v.shoalsSeen);
        check(episodes==1&&frames>=20&&frames<58&&hits>=frames*.88&&foam>0&&shot,"lost or repeated bearing");
        check(v.shoalsSeen==Shoal.SALT.bit&&new ShipRecord(v.write()).shoalsSeen==v.shoalsSeen,
                "mark lost on reload");
        log("SHOAL_SIGNAL_OK automatic=true salary=0 at="+v.course.progress());
    }
}
