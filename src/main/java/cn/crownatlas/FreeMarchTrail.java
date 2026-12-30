package cn.crownatlas;

import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;

/** A short, level-local queue of places the player has physically stood.
 * No map-wide coordinate scan, navigation task or chunk ticket. */
final class FreeMarchTrail {
    record Mark(long sequence,Vec3 feet,double metres){}
    private final Mark[] history=new Mark[64];
    private int length;
    private long next;
    private Mark at(long sequence){
        return sequence<next-length||sequence>=next?null:history[(int)(sequence%history.length)];
    }
    void clear(){Arrays.fill(history,null);length=0;}
    int size(){return length;}
    Mark latest(){return at(next-1);}

    // Only append dry, grounded observations. Split on jumps, cliffs and
    // discontinuities instead of connecting the last two points through walls.
    boolean mark(Vec3 feet){
        if(feet==null||!RoadFooting.finite(feet)){clear();return false;}
        var last=latest();
        double metres=0;
        if(last!=null){
            double rise=Math.abs(last.feet.y-feet.y);
            double step=Math.hypot(last.feet.x-feet.x,last.feet.z-feet.z);
            if(step>1.5||rise>1.01)clear();
            else if(step<.55&&rise<.6)return false;
            else metres=last.metres+step;
        }
        history[(int)(next%history.length)]=new Mark(next,feet,metres);
        next++;
        if(length<history.length)length++;
        return true;
    }
    private Mark behind(double gap){
        var last=latest();
        if(last==null)return null;
        for(long i=last.sequence;i>=next-length;i--){
            var m=at(i);
            if(last.metres-m.metres>=gap)return m;
        }
        return null;
    }
    // At a narrow turn use the exact single-file route. The slot only
    // advances when the previous waypoint has actually been reached.
    Mark lead(int rank,long cursor,Vec3 here){
        var goal=behind(2.5+rank*2);
        if(goal==null)return null;
        var current=at(cursor);
        if(current==null||current.sequence>goal.sequence){
            // A returning defender rejoins at a nearby point, never the
            // opposite end of an expired segment.
            current=goal;
            double nearest=here.distanceToSqr(current.feet);
            for(long i=goal.sequence-1;i>=next-length;i--){
                double d=here.distanceToSqr(at(i).feet);
                if(d<nearest){current=at(i);nearest=d;}
            }
        }
        while(current.sequence<goal.sequence&&current.feet.distanceToSqr(here)<.86*.86)
            current=at(current.sequence+1);
        return current;
    }
    Mark join(int rank,Predicate<Vec3> safe){
        double gap=3.75+rank*2;
        var goal=behind(gap);
        if(goal==null)return null;
        double limit=latest().metres-gap-2;
        for(long i=goal.sequence;i>=next-length;i--){
            var m=at(i);
            if(m.metres<limit)break;
            if(safe.test(m.feet))return m;
        }
        return null;
    }
    static boolean rear(Vec3 player,Vec3 look,Vec3 mark){
        double d=player.distanceToSqr(mark);
        return d>=3*3&&d<=12*12&&Math.abs(player.y-mark.y)<=4&&
                (mark.x-player.x)*look.x+(mark.z-player.z)*look.z<0;
    }
    static boolean apart(Vec3 a,Vec3 b){
        return Math.abs(a.y-b.y)>=1.84||Math.hypot(a.x-b.x,a.z-b.z)>.82;
    }
}
