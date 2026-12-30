package cn.crownatlas;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;

/** Look from street level when a resident passes on a normal errand.
 * Only camera rotation is adjusted. The person keeps their own route. */
final class AtlasSmokeStreetViews {
    private static final String PREFIX="sky_streetface_";
    private static String current="";
    private static int age;
    private static boolean entered;

    static boolean ready(Minecraft mc,String label){
        if(!label.startsWith(PREFIX))return true;
        if(!current.equals(label)){current=label;age=0;entered=false;}
        var job=FootTraffic.Purpose.valueOf(label.substring(PREFIX.length()).toUpperCase(Locale.ROOT));
        check(++age<2100,"waiting for "+job+" outside "+mc.player.position());
        Wayfarer target=null;
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer w)||!job.id.equals(w.identity()))continue;
            check(target==null,"duplicate visitor "+job);
            target=w;
        }
        if(target==null)return false;
        var d=target.position().add(0,1.04,0).subtract(mc.player.getEyePosition());
        double metres=d.horizontalDistance();
        if(age%200==0)log("STREET_WAIT "+job+" "+target.activity()+" "+target.position()+" d="+metres);
        if(!entered){
            if(target.activity()!=Wayfarer.Activity.WALK&&target.activity()!=Wayfarer.Activity.WORK)return false;
            if(job==FootTraffic.Purpose.WATER&&!target.hauling())return false;
            if(metres>5.45||metres<2.8||!mc.player.hasLineOfSight(target))return false;
            var image=mc.getEntityRenderDispatcher().getRenderer(target).getTextureLocation(target);
            check(image.getPath().equals("textures/entity/wayfarer/southwalk"+job.ordinal()+".png"),"wrong outfit "+image);
            entered=true;
            log("STREET_FACE job="+job+" actor="+target.getUUID()+" outfit="+image+" at="+target.position()+" d="+metres);
        }
        if(metres>8||metres<1.4||!mc.player.hasLineOfSight(target)){entered=false;return false;}
        mc.player.setYRot((float)toDegrees(atan2(-d.x,d.z)));
        mc.player.setYHeadRot(mc.player.getYRot());
        mc.player.setXRot((float)-toDegrees(atan2(d.y,metres)));
        return true;
    }
}
