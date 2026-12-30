package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Intent;
import cn.crownatlas.combat.Duelist.Pose;
import cn.crownatlas.combat.Duelist.Way;
import java.util.Set;
import static java.lang.Math.*;

/** One short lateral move by a friendly swordsman. No targeting, damage,
 * collision exemptions or persistent orders. All vectors are relative to
 * the leader's feet. Positive offsets point to RoadFooting's LEFT. */
final class GuardLane {
    private long first=-1,last=-1;
    private int hand;

    static boolean available(int slot,Pose stance,Intent order,boolean tired,boolean recovering){
        return slot>=0&&slot<3&&stance==Pose.OPEN&&!tired&&!recovering&&
                (order==Intent.CLOSE||order==Intent.WAIT);
    }

    // Project onto the player's actual aim, not the line from the guard
    // to his opponent. Looking away or aiming at a different floor cancels
    // the manoeuvre. A man just behind the player can pass on a shoulder.
    static double offset(double lx,double ly,double lz,double gx,double gy,double gz,
                         double ex,double ey,double ez){
        double n=hypot(lx,lz);
        if(!(n>.60&&Double.isFinite(n)&&abs(gy)<=1.25&&abs(ey)<=1.8))return Double.NaN;
        double u=lx/n,v=lz/n;
        double target=u*ex+v*ez,along=u*gx+v*gz;
        if(!(target>=1.65&&target<=11&&along>=-1.35&&along<=min(5.5,target-.45)&&
                abs(ex*v-ez*u)<=.42+.055*target&&abs(ly*target/n-ey+.48)<=1.45&&
                hypot(ex-gx,ez-gz)>1.55))return Double.NaN;
        return gx*v-gz*u;
    }

    // Keep a small margin around a .6-wide body. Once clear, moving the
    // crosshair back onto the guard cannot force him to strafe indefinitely.
    boolean needed(long now,double offset){
        if(now<0||now<=last)return false;
        if(last>=0&&now==last+1)
            return now-first<10&&abs(offset)<.90&&hand*offset>=-.12;
        return (last<0||now-last>8)&&abs(offset)<.65;
    }

    // WAIT here leaves the original footwork untouched. A blocked shoulder
    // is not permission to turn back across the player's blade.
    Intent choose(long now,int slot,double offset,Set<Way> safe){
        if(slot<0||slot>=3||!needed(now,offset))return Intent.WAIT;
        boolean continuing=last>=0&&now==last+1;
        boolean centre=abs(offset)<.12;
        int side=continuing?hand:centre?(slot==1?-1:1):(offset>0?1:-1);
        if(!safe.contains(side>0?Way.LEFT:Way.RIGHT)){
            if(continuing||!centre||!safe.contains(side>0?Way.RIGHT:Way.LEFT))return Intent.WAIT;
            side=-side;
        }
        if(!continuing)first=now;
        last=now;
        hand=side;
        return side>0?Intent.LEFT:Intent.RIGHT;
    }
}
