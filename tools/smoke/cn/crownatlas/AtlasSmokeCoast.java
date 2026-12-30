package cn.crownatlas;

import java.lang.reflect.Field;
import java.util.Locale;
import static java.lang.Math.max;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokePortGulls.*;
import static cn.crownatlas.CoastGulls.*;

/** Observe the last interpolated poses on an ordinary fixed camera. Do not
 * touch the flock, weather, game clock, or player's orientation. */
final class AtlasSmokeCoast {
    private AtlasSmokeCoast(){}
    private static final Class<?> OWNER=CoastGullClient.class;
    private static final Field BANK=field(OWNER,"bank"),PAIR=field(OWNER,"pair"),
            SKY=field(OWNER,"sight"),ALPHA=field(OWNER,"opacity"),SECOND=field(OWNER,"company");
    private static final Class<?> GULL=PAIR.getType().getComponentType();
    private static final Field FRAME=field(GULL,"frame"),CLEAR=field(GULL,"clear");
    private static String last;
    private static int waited,steady;
    static boolean framed(String name,boolean inside){
        if(!name.equals(last)){last=name;waited=0;steady=0;}
        var mc=Minecraft.getInstance();
        var camera=mc.gameRenderer.getMainCamera();
        var eye=camera.getPosition();var look=camera.getLookVector();
        var bank=(Bank)read(null,BANK);
        var birds=(Object[])read(null,PAIR);
        double alpha=(double)read(null,ALPHA);
        boolean action=false;
        int visible=0,far=0;
        double dot=0,distance=0;
        var p=(PortGulls.Pose)read(birds[0],FRAME);
        if(bank!=null&&alpha>.55&&(boolean)read(null,SKY)){
            check(!inside,"overlapping flocks");
            for(int i=0;i<birds.length;i++){
                if(!(boolean)read(birds[i],CLEAR))continue;
                var f=(PortGulls.Pose)read(birds[i],FRAME);
                var target=new Vec3(bank.x(f),f.y+.22,bank.z(f));
                var delta=target.subtract(eye);
                double d=delta.length();
                double align=(delta.x*look.x()+delta.y*look.y()+delta.z*look.z())/max(.01,d);
                if(i==0){distance=d;dot=align;}
                double opacity=fade(d)*alpha*(i==0?1:(double)read(null,SECOND));
                if(align<.91||opacity<.48)continue;
                if(mc.level.clip(new ClipContext(eye,target,ClipContext.Block.VISUAL,
                        ClipContext.Fluid.NONE,mc.player)).getType()!=HitResult.Type.MISS)continue;
                visible++;if(d>=DETAIL)far++;
                if(i==0)action=switch(name){
                    case "sky_coast_cap" -> bank.id()==-6&&p.spread==0&&p.y==67&&d<5&&dot>.99;
                    case "sky_coast_bank" -> bank.id()==-6&&p.roll>.29&&p.spread>.98&&d<12&&dot>.965;
                    case "sky_coast_skim" -> bank.id()==-6&&p.y<64.57&&p.y>64.28&&
                            p.spread>.97&&d<9&&dot>.955;
                    case "sky_coast_feed" -> bank.id()==-6&&p.floatOnWater>.96&&p.peck>.4&&d<7&&dot>.95;
                    case "storm_coast_post" -> bank.id()==21&&p.spread==0&&p.y==70&&dot>.99&&d<6&&
                            mc.level.getThunderLevel(1)>.98&&(double)read(null,SECOND)==0&&
                            !(boolean)read(birds[1],CLEAR);
                    default -> false;
                };
            }
        }
        if(name.equals("sky_coast_reef"))action=bank!=null&&bank.id()==21&&visible==2&&far>0;
        if(name.equals("sky_coast_night"))action=!inside&&bank==null&&alpha==0;
        if(name.equals("sky_coast_return"))action=inside&&bank==null&&alpha==0;
        steady=action?steady+1:0;
        boolean ok=steady>=2;
        boolean timeout=++waited>=960&&!ok;
        if(waited==1||waited%100==0||ok||timeout)log(String.format(Locale.ROOT,
                "COAST_GULL view=%s waited=%d bank=%d visible=%d far=%d inner=%s alpha=%.2f dot=%.3f d=%.2f y=%.2f roll=%.2f dip=%.2f %s",
                name,waited,bank==null?0:bank.id(),visible,far,inside,alpha,dot,distance,p.y,p.roll,p.peck,
                ok?"pass=true":timeout?"pass=false":"waiting=true"));
        check(!timeout,"no coastal pose "+name);
        return ok;
    }
}
