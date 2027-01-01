package cn.crownatlas;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Four files each way, with four more on the east in a larger engagement.
 * The files bypass the stone outcrops before wheeling into the ranks.
 * Only a late observer needs a clock estimate. Live bodies always walk. */
final class SandMarch {
    private SandMarch(){}
    static final int OUT=32, HALT=15, TURN=5, STEP=500, RESUME=805;
    private static final int TICKS=7;
    // The outcrop at (11777,8161) protrudes into the space behind the
    // first eastern bow. March three metres apart and fan out at TURN.
    private static final double[] FILE={11759.5,11763.5,11771.5,11774.5,
                                       11780.5,11783.5,11786.5,11789.5};
    // Surveyed soles on the open sandstone. A signed distance from the
    // centre marks each rise (+) or drop (-) of a half course. This is a
    // hint for late deployment only: the loaded collision shapes decide.
    private record Grade(double base,int... steps){
        double at(int depth){
            double y=base;
            for(int step:steps)if(depth>=abs(step))y+=signum(step)*.5;
            return y;
        }
    }
    private static final Grade[] GROUND={
            // North, main body then wing.
            new Grade(71,28,29,33,34,-44,-45,47,48),
            new Grade(71,27,28,33,34,-44,-45,46,47),
            new Grade(71,31,32,41,43),
            new Grade(71,32,34,45,47),
            new Grade(70.5,18,-24,-26,28,31,41,43),
            new Grade(70,32,34,42,43),
            new Grade(70,31,32,37,40),
            new Grade(69,18,26,31,32,36,37),
            // South, in the same file order.
            new Grade(69,-31,-32,-34,-36,52),
            new Grade(69,-29,-31,-32,-34,-37,-40,46,49),
            new Grade(68,-28,-30,-33,-34,52),
            new Grade(68,-27,-28,-32,-34,52),
            new Grade(67,-30,-32),
            new Grade(67,-29,-31),
            new Grade(67,-27,-29),
            new Grade(68,-19,-20,-24,-26,41,42,-47,-48)
    };
    private static final Vec3[][] ROUTE=new Vec3[SandFront.MAX][OUT+1];
    static {
        for(int i=0;i<ROUTE.length;i++){
            var p=SandField.post(i);
            int dir=sign(i),file=i/6;
            var grade=GROUND[file+(dir<0?0:FILE.length)];
            int depth=(int)abs(p.z-SandField.center().z);
            for(int d=TURN;d<=OUT;d++)
                ROUTE[i][d]=new Vec3(FILE[file],grade.at(depth+d),p.z+dir*d);
            for(int d=0;d<TURN;d++)ROUTE[i][d]=p.lerp(ROUTE[i][TURN],d/(double)TURN);
        }
    }
    private static int sign(int i){return SandFront.side(i%6)==1?-1:1;}
    private static double left(int i,Vec3 p){return sign(i)*(p.z-SandField.post(i).z);}
    static Vec3 point(int i,int left){return ROUTE[i][left];}

    // A saved march can extend the deployment envelope of its particular
    // file, never the fighting, volunteering or retreat boundaries.
    static boolean lane(int i,Vec3 p){
        double d=left(i,p);
        return d>=TURN&&d<=OUT+2&&abs(p.x-FILE[i/6])<=2&&
                abs(p.y-point(i,min(OUT,(int)round(d))).y)<=2;
    }
    static int remaining(long age){
        if(age<STEP)return OUT;
        if(age<RESUME)return max(HALT,OUT-(int)(age-STEP)/TICKS);
        return age>=RESUME+HALT*TICKS?0:HALT-(int)(age-RESUME)/TICKS;
    }
    static Vec3 arrive(int i,long age,Vec3 saved){
        int d=remaining(age);
        // Preserve actual feet through a save, including a man already
        // posted under the old five-metre muster. A column left unattended
        // for a longer interval may only make progress, never step back.
        return saved!=null&&left(i,saved)<=d+3?saved:point(i,d);
    }
    static Vec3 order(int i,long age,Vec3 actual){
        double d=left(i,actual);
        if(age<STEP&&d>OUT-.7)return point(i,OUT);
        if(age<RESUME&&d>HALT-.7)return point(i,HALT);
        if(d>TURN+.4)return point(i,TURN);
        return SandField.post(i);
    }
}
