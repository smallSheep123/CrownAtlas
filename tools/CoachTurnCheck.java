package cn.crownatlas;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CoachTurn.Order.*;

/** The saved western approach to Goldvale. Paver 132 at (9708,70,8920)
 * ends one sixteenth higher than the south neighbour 138 at the wheel. */
public final class CoachTurnCheck {
    private static int checks;
    private static void check(boolean condition){
        if(!condition)throw new AssertionError("turn "+checks);
        checks++;
    }
    public static void main(String[] args){
        var road=CoachMotion.route(134,123);
        var a=road.at(134,2202.93603515625);
        var b=road.at(134,2203.43603515625);
        double r=1.44f/2;
        var box=new AABB(a.x()-r,70.5,a.z()-r,a.x()+r,73.4,a.z()+r);
        double rise=1/16.;
        var d=new Vec3(b.x()-a.x(),rise,b.z()-a.z());
        var high=new AABB(9708.75,70,8920.75,9709,70.625,8921);
        var low=new AABB(9708.75,70,8921,9709,70.5625,8921.25);
        check(!box.intersects(high)&&!box.move(d).intersects(high)&&!box.move(d).intersects(low));
        check(CoachTurn.plan(box,d,s->!high.intersects(s)&&!low.intersects(s))==Z_FIRST);
        check(CoachTurn.plan(box.move(d),d.scale(-1),s->!high.intersects(s)&&!low.intersects(s))==NORMAL);
        for(int mx:new int[]{1,-1})for(int mz:new int[]{1,-1})for(int k=0;k<2;k++){
            for(int i=-8;i<=8;i++){
                var start=new AABB(-.72,0,-.72,.72,2.9,.72);
                var step=new Vec3(mx*(k==0?.48:.04),i/16.,mz*(k==0?.04:.48));
                double x=mx*(k==0?.9:-.7),z=mz*(k==0?-.7:.9);
                var corner=new AABB(x-.01,-1,z-.01,x+.01,1,z+.01);
                var wall=corner.inflate(.1,0,.1);
                check(CoachTurn.plan(start,step,s->!s.intersects(corner))==(k==0?Z_FIRST:X_FIRST));
                check(CoachTurn.plan(start,step,s->!s.intersects(wall))==BLOCKED);
                check(CoachTurn.plan(start,step,s->true)==NORMAL);
                check(CoachTurn.plan(start,step,s->s.minY>=Math.max(0,step.y))==NORMAL);
            }
        }
        System.out.println("COACH_TURN_OK checks="+checks+" road=134/123 metres=2202.936");
    }
}
