package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.Boat;

import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;

/**
 * Disposable QA only. Follow the printed White Sail to Bell course using
 * the three ordinary movement keys, including the off-axis approach to
 * the last step. No server movement, steering packets or yaw writes to
 * the hull. The player can look in a different direction from the boat.
 */
final class AtlasSmokeLake {
    private static final double[][] ROUTE={
        {2351.96,52.756}, {2428.5,38.5}, {3200.5,-99.5},
        {4990.5,-3038.5}, {4990.5,-3048.1}, {5005.5,-3116.05}
    };
    private static final int[] PICTURES={50,135,454,900,1540,1970,2180,2420,3250,4210,
            5080,6010,6440,6675,6810,7600,8610,9600,10070,10452,10660,10778,10895};
    private int segment=1,lastTurn,lag,ticks,nextPulse,frame;
    private double yaw,off,travel;
    private CompletableFuture<String> save;
    private Path file;
    private boolean request;
    // Client-side feedback only. Every active rudder tick produces about ten
    // degrees of total turn after water drag; allow for one queued key.
    boolean drive(Minecraft mc){
        var p=mc.player;
        var hull=(Boat)p.getVehicle();
        double x=hull.getX(),z=hull.getZ(),speed=hull.getDeltaMovement().horizontalDistance();
        travel+=speed;
        if(ticks==0)yaw=hull.getYRot();
        double rate=Mth.wrapDegrees(hull.getYRot()-yaw);
        yaw=hull.getYRot();
        if(ticks==1)lag=speed<.001?1:0;
        double[] a=ROUTE[segment-1],b=ROUTE[segment];
        double len=hypot(b[0]-a[0],b[1]-a[1]);
        double tx=(b[0]-a[0])/len,tz=(b[1]-a[1])/len;
        double dx=b[0]-x,dz=b[1]-z,forward=tx*dx+tz*dz,across=tz*dx-tx*dz;
        boolean last=segment==ROUTE.length-1;
        off=max(off,abs(across));
        check(off<11&&ticks<13500,"off course "+segment+" "+hull.position());
        double reach=last?min(11,max(2,forward)):max(8,min(24,forward));
        double aim=-toDegrees(atan2(tx*reach+tz*across,tz*reach-tx*across));
        double error=Mth.wrapDegrees(aim-yaw-9*rate-10*lastTurn*lag);
        int turn=error>5.6?1:error< -5.6?-1:0;
        boolean up=true;
        if(ticks<6||ticks%450==0||forward<3&&!last)
            log("HELM leg="+segment+" tick="+ticks+" x="+x+" z="+z+" offset="+across+" yaw="+yaw+
                    " aim="+aim+" rate="+rate+" speed="+speed+" lag="+lag+" turn="+turn);
        if(!last&&forward<3)segment++;
        if(last&&forward<10){
            // North-facing arrival. Stop just short of the timber, leaving
            // enough room for the hull but not a water block under the rider.
            double remaining=(z-b[1])+9*hull.getDeltaMovement().z;
            if(forward<5)turn=0;
            up=remaining>.185&&nextPulse<=ticks;
            if(up)nextPulse=ticks+3;
            if(!up&&speed<.004&&remaining<.19&&nextPulse<=ticks){
                boolean ok=abs(dx)<.8&&remaining>-.29&&travel>4170&&travel<4550&&frame==PICTURES.length;
                log("LAKE pass="+ok+" ticks="+ticks+" at="+hull.position()+" distance="+travel+
                        " pending="+remaining+" maxOffset="+off+" views="+frame);
                check(ok,"incomplete Bell approach");
                verified();
                return true;
            }
        }
        float look=(float)(last&&forward<10?-180:yaw);
        // Look at the islet off the starboard beam while the helm continues
        // to follow the wayfinder. Vanilla riders can turn +/-105 degrees.
        if(segment==3&&ticks>=6390&&ticks<=6840){
            double glint=-toDegrees(atan2(4201.5-x,-1596.5-z));
            look=(float)(yaw+Mth.clamp(Mth.wrapDegrees(glint-yaw),-98,98));
        }
        p.setYRot(look);p.setYHeadRot(look);p.setXRot(last&&forward<12?9:-2);
        mc.options.keyLeft.setDown(turn<0);
        mc.options.keyRight.setDown(turn>0);
        mc.options.keyUp.setDown(up);
        lastTurn=turn;ticks++;
        if(!request&&frame<PICTURES.length&&ticks>=PICTURES[frame]){
            request=true;
            log("LAKE_VIEW n="+frame+" xyz="+p.position()+" tick="+ticks+" yaw="+look+" heading="+yaw);
        }
        return false;
    }
    private void verified(){
        if(save==null)return;
        check(save.isDone()&&Files.isRegularFile(file),"missing lake photograph "+file);
        save.join();
    }
    void render(Minecraft mc){
        if(!request)return;
        verified();
        var folder=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        check(!Files.isSymbolicLink(folder),"redirected lake photos");
        file=folder.resolve("atlas-lake_passage_"+(frame++)+".png");
        check(Files.notExists(file),"duplicate lake photograph");
        save=new CompletableFuture<>();
        request=false;
        Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                msg->save.complete(msg.getString()));
    }
}
