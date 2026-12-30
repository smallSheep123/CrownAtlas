package cn.crownatlas;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;

/** Sample actual actors, not their scheduler's desired angles. The crew
 * plans before the rope advances, so release can follow settlement by a tick. */
final class AtlasSmokeBearing {
    volatile UUID eye,mate;
    private static final class Arc {
        int frames,aligned;
        double yaw,pitch,worst;
        void aim(Wayfarer w,double x,double y,double z){
            double dx=x-w.getX(),dz=z-w.getZ();
            double wanted=toDegrees(atan2(-dx,dz));
            double vertical=toDegrees(atan2(68.5-y,hypot(dx,dz)));
            double a=abs(IEEEremainder(w.getYRot()-wanted,360));
            double b=abs(w.getXRot()-vertical);
            frames++;
            worst=max(worst,a);
            if(a<=2&&b<=2)aligned++;
            if(frames>10){yaw=max(yaw,a);pitch=max(pitch,b);}
        }
        void verify(String label,int minimum){
            log(String.format(Locale.ROOT,"MOOR_BEARING %s ticks=%d accurate=%d maxYawAfterTurn=%.2f maxPitchAfterTurn=%.2f peakYaw=%.2f",
                    label,frames,aligned,yaw,pitch,worst));
            check(aligned>=minimum&&yaw<=2&&pitch<=2,"bad "+label+" bearing");
        }
    }
    private final Arc coast=new Arc(),sea=new Arc(),tow=new Arc();
    private int released;
    void sample(ServerLevel level,Windship hull,MooringTarget t,boolean skiff,double gap){
        if(eye==null){
            String stem="deck/"+hull.getUUID()+"/";
            eye=Wayfarer.stableId(level,stem+3);
            mate=Wayfarer.stableId(level,stem+0);
        }
        if(level.getEntity(eye) instanceof Wayfarer w&&w.activity()==Wayfarer.Activity.WORK&&
                w.getMainHandItem().is(Items.SPYGLASS)){
            check(w.onWindship()&&!w.busy(),"lookout not on deck");
            if(skiff&&gap>310){
                var site=SeaOutlook.byId(17);
                var top=new net.minecraft.core.BlockPos(site.x(),Relief.SEA+10,site.z());
                var chunk=level.getChunkSource().getChunkNow(site.x()>>4,site.z()>>4);
                check(chunk!=null&&chunk.getBlockState(top).is(net.minecraft.world.level.block.Blocks.DARK_OAK_WOOD),
                        "lookout pointed at absent mast");
                coast.aim(w,site.x()+.5,top.getY()+.5,site.z()+.5);
            }else if(t!=null&&!t.safe())sea.aim(w,t.getX(),skiff?66.35:65.04,t.getZ());
        }
        if(level.getEntity(mate) instanceof Wayfarer m&&m.onWindship()){
            boolean pulling=m.activity()==Wayfarer.Activity.WORK&&m.getMainHandItem().is(Items.LEAD);
            if(t!=null&&!t.safe()){
                if(t.step()<0)check(!pulling,"mate threw without an accepted order");
                if(pulling){
                    var f=hull.frame();
                    check(f.u(m.getX(),m.getZ())*t.side()>.6&&!m.busy(),"wrong gunwale");
                    tow.aim(m,t.getX(),skiff?66.35:65.04,t.getZ());
                }
            }else if(tow.frames>0&&++released>2)check(!pulling,"line retained");
        }
    }
    void verify(boolean skiff){
        if(skiff)coast.verify("wreck",22);
        sea.verify("signal",12);
        tow.verify("line",6);
        check(released>=12,"no return to ordinary duty");
    }
}
