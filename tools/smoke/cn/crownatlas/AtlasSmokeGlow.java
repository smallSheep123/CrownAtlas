package cn.crownatlas;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import cn.crownatlas.AtlasSmokeNorthGate.Step;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Lamplight.*;
import static java.lang.Math.*;

/** Read back the production render pass, including frames with no visible source.
 * Ground samples use loaded chunks only. No new light, poses or client inputs. */
final class AtlasSmokeGlow {
    private final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
    private int frames,off,far,walk,pass,follow,grades,peakLamps,peakFaces,peakScans,peakReads;
    final AtlasSmokeLampPixels pixels=new AtlasSmokeLampPixels();
    private double low=10,high,reach;

    static void quiet(String view){
        check(LanternGlow.sources()==0&&LanternGlow.faces()==0&&LanternGlow.scans()==0&&LanternGlow.reads()==0,
                "unexpected ground light "+view);
        log("LAMP_QUIET view="+view+" lamps=0 faces=0 scans=0 reads=0");
    }
    void observe(RenderLevelStageEvent e,Step step,int body,UUID uuid){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.isPaused()||mc.getOverlay()!=null)return;
        var eye=e.getCamera().getPosition();
        int n=LanternGlow.sources(),faces=LanternGlow.faces(),scans=LanternGlow.scans(),reads=LanternGlow.reads();
        check(n>=0&&n<=LIMIT&&faces>=0&&faces<=n*CELLS&&scans>=0&&scans<=n*CELLS&&
                reads>=scans&&reads<=5*scans&&faces<=LanternGlow.peak()&&LanternGlow.peak()<=LIMIT*CELLS,
                "ground light budget");
        peakLamps=max(peakLamps,n);peakFaces=max(peakFaces,faces);
        peakScans=max(peakScans,scans);peakReads=max(peakReads,reads);
        frames++;
        if(n==0)off++;
        check(n==0||e.getCamera().getFluidInCamera()==FogType.NONE,"submerged lantern pass");
        for(int i=0;i<n;i++){
            Lamplight l=LanternGlow.source(i);
            // Allow the small translation from first-person view bobbing.
            check(eye.distanceToSqr(l.x,l.y,l.z)<(RANGE+.25)*(RANGE+.25),"lamp outside draw range");
        }
        if(!(mc.level.getEntity(body) instanceof Wayfarer a)||!a.getUUID().equals(uuid)||mc.screen!=null)return;
        var feet=a.getPosition(e.getPartialTick());
        if(feet.distanceToSqr(eye)>23*23&&n==0)far++;
        if((step!=Step.WAIT&&step!=Step.WATCH&&step!=Step.FOLLOW)||a.activity()!=Wayfarer.Activity.WALK||
                !RoadLanternLayer.carried(a))return;
        var to=feet.add(0,.85,0).subtract(eye);
        var look=e.getCamera().getLookVector();
        if(to.lengthSqr()>15*15||to.lengthSqr()<2*2||
                to.x*look.x+to.y*look.y+to.z*look.z<.88*to.length())return;

        Lamplight best=null;
        double nearest=1.30;
        for(int i=0;i<n;i++){
            var field=LanternGlow.source(i);
            double d=hypot(feet.x-field.x,feet.z-field.z);
            if(d<nearest){nearest=d;best=field;}
        }
        if(best==null||faces<3)return;
        double height=best.y-feet.y;
        check(height>.05&&height<1.5,"lamp height above walking feet "+height);
        if(!ground(mc,e,best,feet))return;
        pixels.after(e,step,best,feet);
        low=min(low,height);high=max(high,height);reach=max(reach,nearest);
        if(step==Step.WAIT)walk++;
        if(step==Step.WATCH)pass++;
        if(step==Step.FOLLOW)follow++;
    }

    private boolean ground(Minecraft mc,RenderLevelStageEvent e,Lamplight lamp,Vec3 feet){
        float gain=74*Mth.clamp(1.13f-mc.level.getSkyDarken(e.getPartialTick()),.13f,1);
        int bright=0,slopes=0;
        boolean under=false;
        for(int i=0;i<CELLS;i++){
            var t=lamp.top[i];
            if(t==null)continue;
            int x=lamp.x0+i%N,z=lamp.z0+i/N,y=lamp.base[i];
            double cx=x+.5,cz=z+.5,h=y+t.y(4);
            if(lamp.strength(cx,h,cz)*gain<2||!lamp.visible(cx,h,cz))continue;
            var chunk=WetRoadClient.loaded(mc.level,x,z);
            if(chunk==null)continue;
            var b=chunk.getBlockState(cursor.set(x,y,z));
            check(b.getFluidState().isEmpty()&&!b.isAir()&&h<lamp.y,"light on empty or wet surface");
            if(!t.flat()){
                check(b.getBlock() instanceof SlopingStreet,"unknown sloped surface");
                for(int k=0;k<4;k++)check(abs(t.y(k)-SlopingStreet.corner(SlopingStreet.code(b),k))<.0001,
                        "lamp floating above street model");
                slopes++;
            }
            bright++;
            if(hypot(cx-lamp.x,cz-lamp.z)<1.2&&abs(feet.y-h)<.65)under=true;
        }
        if(bright<3||!under)return false;
        if(slopes>0)grades++;
        return true;
    }

    void verify(String id){
        log("GATE_LIGHT "+id+" frames="+frames+" off="+off+" farOff="+far+" approach="+walk+
                " passing="+pass+" following="+follow+" graded="+grades+" height="+low+".."+high+
                " offsetMax="+reach+" lampsMax="+peakLamps+" facesMax="+peakFaces+
                " scansMax="+peakScans+" readsMax="+peakReads+" peak="+LanternGlow.peak());
        pixels.verify(id);
        check(walk>=3&&pass>=3&&follow>=3&&grades>=3&&peakReads>0&&peakFaces>=3,"no moving street light "+id);
    }
}
