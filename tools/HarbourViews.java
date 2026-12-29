package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** The first three views per port stay fixed between the two versions.
 * The last set is for the new pier signs and gangways only. */
final class HarbourViews {
    private static final int[][] FOCAL={
        {-7,216,-53,235,-16}, {-12,199,-49,230,-14}, {19,154,43,137,-9},
        {17,159,70,181,-12}, {29,149,60,118,-16}, {-20,211,-56,231,-23},
        {-14,150,-50,118,-10}, {2,146,0,126,-10}, {18,155,38,118,-15}
    };
    // Common quays and the former western pier, aligned on the feature
    // that differentiates this port. A mast no longer fills every shot.
    private static final int[][] SHORE={
        {-27,212,-53,235,-16}, {-27,208,-49,230,-18}, {0,153,43,139,-9},
        {53,148,69,183,-9}, {52,148,60,118,-21}, {-27,206,-56,231,-23},
        {-23,148,-51,118,-14}, {0,169,3,224,-14}, {6,148,38,121,-16}
    };
    // Observers directly off the worked side and on the way in from the
    // quay, outside the guide's fixed before/after poses.
    private static final int[][] CAPES={
        {-83,179,65, -66,206,-9}, {-84,212,68, -49,230,-11},
        {72,226,67, 53,208,6}, {87,216,65, 68,187,-12},
        {-78,211,66, -62,185,-6}, {-83,201,66, -59,229,-21},
        {-88,206,75, -67,179,9}, {-88,205,69, -64,169,-7},
        {74,261,72, 43,238,-5}
    };
    private static final int[][] YARDS={
        {7,131, 17,124,-2}, {49,133, 60,126,8}, {-46,129, -58,118,5},
        {-47,133, -58,125,2}, {-55,131, -56,117,7}, {-46,130, -54,120,6},
        {-42,133, -53,122,-10}, {-43,127, -55,117,3}, {-55,131, -58,119,7}
    };
    private static String view(HarbourPlan h,String key,int u,int v,String feet,
                               int x,int z,double pitch,int sun,int ticks,int wait){
        int dx=h.x(x,z)-h.x(u,v),dz=h.z(x,z)-h.z(u,v);
        double yaw=toDegrees(atan2(-dx,dz));
        return String.format(Locale.ROOT,"%s_%d %.1f %s %.1f %.2f %.2f %d F1 %d %d",key,h.id,
            h.x(u,v)+.5,feet,h.z(u,v)+.5,yaw,pitch,sun,ticks,wait);
    }
    public static void main(String[] args)throws Exception{
        var comparison=new ArrayList<String>();
        var routes=new ArrayList<String>();
        var launch=new ArrayList<String>();
        var capes=new ArrayList<String>();
        comparison.add("# Same pose in the lake ports and the five ocean terminals.");
        routes.add("# Landing from a boat and the unbroken deck to the town road.");
        for(var h:HarbourPlan.ALL){
            int sun=h.vx<0?8520:2020;
            int side=switch(h.id){case 0,3,4,8 -> -1;default -> 1;};
            comparison.add(view(h,"harbour",side*73,273,"139.375",0,174,29,sun,0,90));
            var yard=YARDS[h.id];
            capes.add(view(h,"yard",yard[0],yard[1],"ground",yard[2],yard[3],yard[4],sun,0,72));
            var cape=CAPES[h.id];
            capes.add(view(h,"cape",cape[0],cape[1],Integer.toString(cape[2]),cape[3],cape[4],cape[5],sun,0,72));
            var s=SHORE[h.id];
            comparison.add(view(h,"berth",0,289,"64",s[2]/3,149,-7,sun,0,80));
            comparison.add(view(h,"mole",s[0],s[1],"ground",s[2],s[3],s[4],sun,0,68));
            var f=FOCAL[h.id];
            // The quay observer is a few metres above the water, outside
            // the mast and crane envelopes. The other two are on foot.
            routes.add(view(h,"craft",f[0],f[1],"76.625",f[2],f[3],f[4]+9,sun,0,64));
            // From the mouth of the fairway to a single block off the lower
            // landing. 174 forward ticks cover 69.6 m including coasting.
            int sideRun=HarbourPlan.SLIP,shoreRun=68;
            double yaw=toDegrees(atan2(-h.ux*sideRun+h.vx*shoreRun,h.uz*sideRun-h.vz*shoreRun));
            routes.add(String.format(Locale.ROOT,"boat_home_%d %.2f 64 %.2f %.2f -6 %d F1 174 65",h.id,
                    h.x(0,248)+.5+h.vx*.40,h.z(0,248)+.5+h.vz*.40,yaw,sun));
            routes.add(view(h,"slip",HarbourPlan.SLIP,169,"ground",HarbourPlan.SLIP,205,19,2780,42,56));
            routes.add(view(h,"pier",0,104,"ground",0,198,-6,sun,275,62));
            launch.add(view(h,"fork",0,158,"ground",-4,164,0,sun,0,57));
            launch.add(view(h,"boarding_post",-12,168,"ground",-12,172,3,sun,0,57));
            launch.add(view(h,"gangway",-27,186,"ground",-36,186,16,sun,0,66));
        }
        Files.write(Path.of(args[0]),comparison,StandardCharsets.UTF_8);
        Files.write(Path.of(args[1]),routes,StandardCharsets.UTF_8);
        if(args.length>2)Files.write(Path.of(args[2]),launch,StandardCharsets.UTF_8);
        if(args.length>3)Files.write(Path.of(args[3]),capes,StandardCharsets.UTF_8);
    }
}
