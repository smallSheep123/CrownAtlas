package cn.crownatlas;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestRoute.*;
import static java.lang.Math.*;

/** Pass a completed QA region directory to check the real collision mesh, too. */
final class WestWingRouteCheck {
    private static final int[] RIVER={0,1,2,6,7};
    private final MethodHandle foot;
    private double gap=100,near=100,foreign=100,step,probe,error,watch;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static double d(Vec3 a,Vec3 b){return hypot(a.x-b.x,a.z-b.z);}

    // Reuse the original test's private save reader only for an explicit
    // survey. No production or pure-logic path requires an installed world.
    private WestWingRouteCheck(String[] args)throws Throwable{
        if(args.length==0){foot=null;return;}
        if(args.length!=1)throw new IllegalArgumentException("expected one region folder");
        var type=Class.forName("cn.crownatlas.WestRouteCheck$Saved");
        var lookup=MethodHandles.privateLookupIn(type,MethodHandles.lookup());
        var reader=lookup.findConstructor(type,MethodType.methodType(void.class,Path.class)).invoke(Path.of(args[0]));
        foot=lookup.findVirtual(type,"foot",MethodType.methodType(double.class,double.class,double.class,double.class))
                .bindTo(reader);
    }
    private double sole(Vec3 p)throws Throwable{return (double)foot.invokeExact(p.x,p.z,.31);}

    private void measured(int i)throws Throwable{
        var previous=wingAt(i,0);
        var last=at(i,Plan.BATTLE,822);
        int stops=0,cross=0,entered=0;
        check(previous.equals(at(i,Plan.PASS,0))&&previous.equals(wingAt(i,-1)),"changed muster");
        check(wingAt(i,Integer.MAX_VALUE).equals(last),"wrong final rank");
        for(int t=1;t<=1250;t++){
            var p=wingAt(i,t);
            check(p.equals(wingGoal(i,t,null)),"unloaded mismatch");
            double stride=d(previous,p);
            check(stride<=.16001,"teleport");
            if(t<=640)check(p.equals(at(i,Plan.DETOUR,t)),"new shortcut to shelf");
            if(t>=688&&t<=908)check(abs(p.z-7992.5)<.01&&abs(p.x-(11440.5-(i-18)*2.6))<.05,"lookout");
            if(stride<1e-6&&!p.equals(last)){
                check(t>688&&t<=908,"unexpected halt");
                stops++;
            }
            if(t>=559)watch=max(watch,p.distanceTo(WATCH));
            if(t>908&&cross==0&&p.z>=7999.85)cross=t;
            if(entered==0&&p.z>=8014)entered=t;
            if(t>=780)for(int index:RIVER)
                foreign=min(foreign,d(p,at(index,Plan.DETOUR,t-780)));
            for(int j=0;j<24;j++)if(i!=j){
                if(wing(j))gap=min(gap,d(p,wingAt(j,t)));
                else if(t<=1000)near=min(near,d(p,at(j,Plan.BATTLE,t)));
            }
            if(foot!=null){
                double y=sole(p);
                step=max(step,abs(y-sole(previous)));
                error=max(error,abs(p.y-y));
            }
            previous=p;
        }
        check(stops==220&&previous.equals(last),"halt or formation missing");
        check(cross>=950&&cross<1000&&wingAt(i,1000).z<8014,"missed return crossing");
        check(entered==wingEntry(i)&&entered>1000&&entered<=1100,"first field step");
        if(i>18)check(entered>wingEntry(i-1),"overtook predecessor");
        System.out.printf("WEST_WING_FILE i=%d crossing=%d entry=%d%n",i,cross,entered);
    }

    // A delayed soldier who receives an order for the final position must
    // still reach the shelf and approach via the same gap, one step at a time.
    private void follow(int i,boolean delayed)throws Throwable{
        var p=wingAt(i,0);
        boolean north=false,south=false;
        int arrived=0;
        for(int t=1;t<=1250;t++){
            var aim=wingGoal(i,delayed?Integer.MAX_VALUE:t,p);
            double span=d(aim,p);
            check(span<=1.31,"crossed a turn");
            if(span<.32)continue;
            if(foot!=null){
                var ahead=p.lerp(aim,min(1,.83/span));
                probe=max(probe,abs(sole(ahead)-sole(p)));
            }
            p=p.lerp(aim,.16/span);
            north|=p.z<7993&&p.x>11439;
            south|=north&&p.z>8004&&abs(p.x-11440.5)<.5;
            if(!delayed&&p.z>=8014&&arrived==0)arrived=t;
        }
        check(north&&south&&d(p,at(i,Plan.BATTLE,822))<.32,"missed turn or formation");
        if(!delayed)check(arrived>1000&&arrived<=1100,"missed reinforcement window");
    }

    private void run()throws Throwable{
        check(duration(Plan.BATTLE)==822&&duration(Plan.PASS)==1533&&duration(Plan.DETOUR)==1582,"base clocks");
        for(int i=-1;i<=24;i++)check(wing(i)==(i>=18&&i<=20),"wrong squad");
        for(int i=18;i<=20;i++){
            measured(i);
            follow(i,false);
            follow(i,true);
        }
        check(gap>1.7&&near>2.5&&foreign>23&&watch<42,"traffic or witness envelope");
        check(step<=.60&&probe<=1.01&&error<.60,"ground or sole height");
        String survey=foot==null?"line":String.format(Locale.ROOT,"region step=%.3f probe=%.3f error=%.3f",step,probe,error);
        System.out.printf(Locale.ROOT,"WEST_WING_OK source=%s gap=%.3f others=%.3f river=%.3f watch=%.3f%n",
                survey,gap,near,foreign,watch);
    }
    public static void main(String[] args)throws Throwable{new WestWingRouteCheck(args).run();}
}
