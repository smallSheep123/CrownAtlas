package cn.crownatlas;

import net.minecraft.client.Minecraft;
import static cn.crownatlas.AtlasSmoke.*;

final class AtlasSmokeTide {
    static void inspect(Minecraft mc,String name){
        if(!name.contains("_tideline_"))return;
        var w=StormSail.TIDE.view();
        if(name.endsWith("_inn")){
            check(w==null,"tide stayed inland");return;
        }
        check(w!=null&&StormSail.TIDE.visible(mc.level),"shore not sampled");
        log("TIDELINE view="+name+" port="+w.h.id+" probes="+w.readings+" foam="+w.foam+
                " lights="+w.lampCount+" spray="+w.spray);
        check(w.readings<=48&&w.foam+2*w.lampCount+w.spray<=HarbourWash.FULL_LIMIT,"shore cost");
        if(name.endsWith("_pier"))check(w.lampCount>=2,"pier lights");
        else{
            check(w.foam>=4,"no stones in the wash");
            if(name.contains("_dark"))check(w.lampCount>0,"no beacon");
            if(name.startsWith("sky_"))check(w.lampCount==0,"glow at noon");
        }
    }
}
