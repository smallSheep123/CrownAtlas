package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Field;
import java.util.Locale;
import static cn.crownatlas.AtlasSmoke.*;

/** Optional scratch-client QA. In AtlasSmokeWeather.inspect call
 * AtlasSmokePortGulls.inspect(mc,v.name()); No renderer test hooks. */
final class AtlasSmokePortGulls {
    private AtlasSmokePortGulls(){}
    // Resolve read-only probes once. No game hook, simulated bird pose,
    // camera movement or animation clock change is needed for a shot.
    static Field field(Class<?> type,String name){
        try{
            Field f=type.getDeclaredField(name);
            f.setAccessible(true);return f;
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
    }
    private static final Field PORT=field(PortGullClient.class,"port"),FLOCK=field(PortGullClient.class,"flock"),
            SIGHT=field(PortGullClient.class,"sight"),OPACITY=field(PortGullClient.class,"opacity");
    private static final Class<?> GULL=FLOCK.getType().getComponentType();
    private static final Field BIRD=field(GULL,"bird"),POSE=field(GULL,"frame"),CLEAR=field(GULL,"clear");
    static Object read(Object owner,Field f){
        try{return f.get(owner);}catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
    }
    private static String previous="";
    private static int waiting,steady;
    private static long since;

    /** Call in AtlasSmoke.settle after the ordinary render/idle checks and
     * before AtlasSmokeWeather.inspect. Do not restart the settle counter. */
    static boolean framed(String name){
        if(name.contains("_coast_"))return AtlasSmokeCoast.framed(name,
                read(null,PORT)!=null&&(boolean)read(null,SIGHT)&&(double)read(null,OPACITY)>.6);
        int id=switch(name){
            case "sky_gull_salt","sky_gull_lift" -> PortGulls.WEST;
            case "sky_gull_inner","sky_gull_fish" -> PortGulls.FISHER;
            default -> -1;
        };
        if(id<0)return true;
        if(!previous.equals(name)){previous=name;waiting=0;steady=0;since=System.nanoTime();}
        var mc=Minecraft.getInstance();
        var port=(HarbourPlan)read(null,PORT);
        boolean clear=false,action=false,ray=false;
        double distance=-1,dot=-1;
        if(port!=null&&(boolean)read(null,SIGHT)&&(double)read(null,OPACITY)>.65){
            var gull=((Object[])read(null,FLOCK))[id];
            var bird=(PortGulls.Bird)read(gull,BIRD);
            var p=(PortGulls.Pose)read(gull,POSE);
            var camera=mc.gameRenderer.getMainCamera();
            var eye=camera.getPosition();var look=camera.getLookVector();
            var at=new Vec3(port.x+.5+port.ux*p.u+port.vx*p.v,p.y+.26,port.z+.5+port.uz*p.u+port.vz*p.v);
            var delta=at.subtract(eye);
            distance=delta.length();
            dot=(delta.x*look.x()+delta.y*look.y()+delta.z*look.z())/Math.max(.01,distance);
            clear=(boolean)read(gull,CLEAR);
            action=switch(name){
                case "sky_gull_lift" -> p.spread>.8&&p.y>68&&distance<19&&dot>.935;
                case "sky_gull_fish" -> p.floatOnWater>.8&&distance<10&&dot>.97;
                default -> bird.perched()&&p.spread<.02&&distance<6&&dot>.99;
            };
            if(clear&&action)ray=mc.level.clip(new ClipContext(eye,at,ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE,mc.player)).getType()==HitResult.Type.MISS;
        }
        steady=clear&&action&&ray?steady+1:0;
        boolean pass=steady>=3;
        boolean timeout=++waiting>=840||System.nanoTime()-since>120_000_000_000L;
        if(pass||timeout||waiting==1||waiting%100==0)
            log(String.format(Locale.ROOT,"GULL_FRAME name=%s id=%d waited=%d clear=%s action=%s ray=%s dot=%.3f distance=%.2f steady=%d framed=%s timeout=%s",
                    name,id,waiting,clear,action,ray,dot,distance,steady,pass,timeout));
        check(!timeout||pass,"natural gull never entered frame "+name);
        return pass;
    }
    static void inspect(Minecraft mc,String name){
        if(!name.startsWith("sky_gull_")&&!name.startsWith("rain_gull_"))return;
        boolean off=name.equals("sky_gull_night")||name.equals("sky_gull_inn")||name.startsWith("rain_");
        var port=(HarbourPlan)read(null,PORT);
        double opacity=(double)read(null,OPACITY);
        boolean sight=(boolean)read(null,SIGHT);
        int open=0,rest=0,soar=0,feeding=0;
        var camera=mc.gameRenderer.getMainCamera();
        var eye=camera.getPosition();
        var look=camera.getLookVector();
        var details=new StringBuilder();
        if(port!=null)for(Object gull:(Object[])read(null,FLOCK)){
            var p=(PortGulls.Pose)read(gull,POSE);
            var bird=(PortGulls.Bird)read(gull,BIRD);
            boolean clear=(boolean)read(gull,CLEAR);
            double x=port.x+.5+port.ux*p.u+port.vx*p.v,z=port.z+.5+port.uz*p.u+port.vz*p.v;
            double d=eye.distanceToSqr(x,p.y+.26,z);
            double facing=((x-eye.x)*look.x()+(p.y+.26-eye.y)*look.y()+(z-eye.z)*look.z())/Math.sqrt(d);
            if(clear&&d<PortGulls.RANGE*PortGulls.RANGE)open++;
            if(bird.perched())rest++;
            if(p.spread>.7)soar++;
            if(p.floatOnWater>.6)feeding++;
            details.append(String.format(Locale.ROOT," id%d=(%.2f,%.2f,%.2f; clear=%s; dot=%.3f)",
                    bird.id,x,p.y,z,clear,facing));
        }
        log("PORT_GULL view="+name+" harbour="+(port==null?-1:port.id)+" opacity="+opacity+
                " water="+sight+" clear="+open+" perched="+rest+" flying="+soar+" feeding="+feeding+details);
        if(off)check(opacity<.01,"bird exclusion "+name);
        else check(port!=null&&sight&&opacity>.45&&open>0,"live near-water birds "+name);
    }
}
