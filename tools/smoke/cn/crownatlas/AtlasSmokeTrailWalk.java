package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import static java.lang.Math.*;

/** QA only. Call from the client tick, not a render callback. This helper
 * turns a real observer and holds/releases W. It cannot move the convoy,
 * edit the player's motion, jump, sprint, set a clock or set a waypoint. */
final class AtlasSmokeTrailWalk {
    private final EscortTrail.Path path;
    private double progress=Double.NaN;
    private boolean chasing;

    AtlasSmokeTrailWalk(boolean woods){path=EscortTrail.route(woods);}

    void stop(Minecraft mc){
        chasing=false;
        mc.options.keyUp.setDown(false);
    }

    // All three coordinates are absolute, including the height looked at.
    boolean face(Minecraft mc,double x,double eyeY,double z){
        stop(mc);
        if(!ready(mc))return false;
        var p=mc.player;
        return turn(mc,x-p.getX(),eyeY-p.getEyeY(),z-p.getZ(),.45f);
    }

    /** Stand within a horizontal radius. Interactions and line-of-sight
     * checks remain with the test that requested the walk. */
    boolean go(Minecraft mc,double x,double z,double within){
        stop(mc);
        if(!Double.isFinite(within)||within<0)throw new IllegalArgumentException("arrival radius");
        if(!ready(mc))return false;
        var p=mc.player;
        double dx=x-p.getX(),dz=z-p.getZ();
        double remaining=hypot(dx,dz);
        if(remaining<=within)return true;
        if(turn(mc,dx,-.09*remaining,dz,7))mc.options.keyUp.setDown(true);
        return false;
    }

    /** Positive lag trails the convoy. Return the observer's projected
     * position, never the desired position, even when stopped in a menu.
     * The first sample may be mid-route after a test-world reload. */
    double follow(Minecraft mc,double convoyMetres,double lag,double lateral){
        if(!Double.isFinite(convoyMetres)||!Double.isFinite(lag)||!Double.isFinite(lateral))
            throw new IllegalArgumentException("trail target");
        mc.options.keyUp.setDown(false);
        if(!ready(mc)){chasing=false;return Double.isNaN(progress)?0:progress;}
        var p=mc.player;
        double x=p.getX(),z=p.getZ();
        double reference=Double.isNaN(progress)?convoyMetres-lag:progress;
        progress=path.project(x,z,reference);
        double goal=min(path.length(),max(0,convoyMetres-lag));
        double behind=goal-progress;
        // At walking speed a released W still coasts for a fraction of a
        // block. Do not reverse onto the rearguard or tap W every tick.
        if(behind<=.30)chasing=false;
        else if(behind>1.18)chasing=true;
        var aim=path.at(progress+min(2.25,max(1.25,behind+.3)),lateral);
        double dx=aim.x()-x,dz=aim.z()-z;
        double dy=aim.y()-p.getY()-.14*hypot(dx,dz);
        if(turn(mc,dx,dy,dz,10)&&chasing)mc.options.keyUp.setDown(true);
        return progress;
    }

    private static boolean ready(Minecraft mc){
        return mc.player!=null&&mc.level!=null&&mc.screen==null&&mc.getOverlay()==null&&!mc.isPaused();
    }
    private static boolean turn(Minecraft mc,double dx,double dy,double dz,float tolerance){
        var p=mc.player;
        double d=hypot(dx,dz);
        if(!Double.isFinite(d)||!Double.isFinite(dy))throw new IllegalArgumentException("camera target");
        float yaw=d<.0001?p.getYRot():(float)toDegrees(atan2(-dx,dz));
        float pitch=(float)toDegrees(atan2(-dy,d));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,15));
        p.setYHeadRot(p.getYRot());
        p.setXRot(Mth.approachDegrees(p.getXRot(),pitch,10));
        return abs(Mth.wrapDegrees(p.getYRot()-yaw))<=tolerance&&abs(p.getXRot()-pitch)<=tolerance;
    }
}