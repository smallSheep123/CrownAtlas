package cn.crownatlas;

import java.util.UUID;
import static cn.crownatlas.GroundTrail.*;

/** Stand-alone JDK 17. Expected compass points come from the coordinate axes. */
public final class GroundTrailCheck {
    private static final UUID A = new UUID(12,34), B = new UUID(56,78);
    private static int checks;
    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("ground trail check "+(checks+1));
        checks++;
    }
    private static Foot at(double x,double z) { return new Foot(x,84,z); }

    public static void main(String[] args) {
        var t = new GroundTrail();
        expect(t.size()==0 && t.latest()==null);
        for (int i=0;i<50;i++) expect(t.sample(A,i,at(1,-7))==null);
        expect(t.size()==0);
        Foot[] ends = {at(1,0),at(1,1),at(0,1),at(-1,1),at(-1,0),at(-1,-1),at(0,-1),at(1,-1)};
        String[] compass = {"E","SE","S","SW","W","NW","N","NE"};
        for (int j=0;j<ends.length;j++) {
            t.clear();
            expect(t.sample(A,150,at(0,0))==null);
            var sign=t.sample(A,151,ends[j]);
            expect(sign.body().equals(A) && sign.heading().name().equals(compass[j]));
            expect(sign.foot().equals(ends[j]) && sign.age(151)==0 && sign.age(150)<0 && sign.age(212)==61);
            expect(t.sample(A,151,at(-7,5))==null && t.latest()==sign && t.size()==1);
        }
        t.clear();
        t.sample(A,0,at(0,0));
        expect(t.sample(A,1,at(Math.nextDown(.55),0))==null);
        expect(t.sample(A,2,at(.55,0))!=null);
        expect(t.sample(A,3,null)==null && t.sample(A,4,at(1.35,0))==null);
        expect(t.sample(A,6,at(2.25,0))==null);
        expect(t.sample(A,7,at(3.75,0))!=null);
        expect(t.sample(A,8,at(Math.nextUp(5.25),0))==null);
        expect(t.sample(A,9,new Foot(6.25,85.02,0))==null);
        expect(t.sample(A,10,new Foot(7.25,86.02,0))!=null);
        expect(t.sample(A,11,at(Double.NaN,0))==null);
        expect(t.sample(A,12,at(Double.POSITIVE_INFINITY,0))==null);
        expect(t.sample(A,13,new Foot(0,Double.NEGATIVE_INFINITY,0))==null);
        expect(t.sample(A,14,at(-10,-2))==null && t.sample(A,15,at(-11,-2))!=null);
        expect(t.sample(B,16,at(-12,-2))==null && t.size()==0);
        expect(t.sample(B,17,at(-13,-2))!=null);
        expect(t.sample(B,8,at(-14,-2))==null && t.size()==0);
        expect(t.sample(B,9,at(-15,-2))!=null);
        expect(t.sample(null,10,at(-16,-2))==null && t.size()==0);
        expect(t.sample(new UUID(0,0),10,at(-16,-2))==null && t.size()==0);
        expect(t.sample(A,-1,at(-16,-2))==null && t.size()==0);
        t.sample(A,0,at(0,0));
        for (int i=1;i<=80;i++) expect(t.sample(A,i,at(0,-i))!=null);
        expect(t.size()==16);
        int index=80;
        for (var mark:t.prints()) expect(mark.made()==index-- && mark.heading()==Heading.N);
        expect(index==64);
        var it=t.prints().iterator();
        it.next();
        try { it.remove(); throw new AssertionError("history exposed"); }
        catch (UnsupportedOperationException expected) { expect(t.size()==16); }
        t.clear();
        // .44 BRegShieldStep44, same raider at server ticks 1061-1071.
        // Actual displacement is south-east while the fighter faces back toward the player.
        double[][] path={
            {89.5,5.5},{89.5762555110912,5.540716116393094},{89.69414574456285,5.603664739590114},
            {89.83476958615975,5.678750341454769},{89.98780454452302,5.7604654122843195},
            {90.14761431431187,5.845803282198289},{90.31112430071643,5.933117031338933},
            {90.4766533186817,6.021512006088398},{90.64328581356006,6.110495299176967},
            {90.81052164179563,6.199798249500216},{90.97808678542722,6.289275940438089}};
        // Distances from the previous print are 0.553, 0.554 and 0.568 blocks.
        // The preceding samples are only 0.380, 0.367 and 0.378 blocks away.
        for (int j=0;j<path.length;j++) {
            var mark=t.sample(A,1061+j,at(path[j][0],path[j][1]));
            expect((mark!=null)==(j==4 || j==7 || j==10));
            if (mark!=null) expect(mark.heading()==Heading.SE);
        }
        expect(t.sample(A,1075,at(91.64949590050013,6.64780012824886))==null && t.size()==3);
        System.out.println("GroundTrailCheck "+checks+" checks");
    }
}
