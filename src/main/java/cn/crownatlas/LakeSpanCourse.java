package cn.crownatlas;

import cn.crownatlas.LakeCourse.Path;
import cn.crownatlas.LakeCourse.Pose;
import cn.crownatlas.LakeCourse.Run;
import java.util.ArrayList;
import java.util.Collections;
import static cn.crownatlas.LakeSpanLanding.*;
import static java.lang.Math.*;

/** White Sail to South Bay. The new ship uses the opposite arms from the
 * local launch and river packet. In either direction it sails bow first,
 * turns beyond the landing and comes alongside under stern power. */
final class LakeSpanCourse {
    private LakeSpanCourse(){}
    static final int VERSION=1,MARKS=3;
    private static final Pose WHITE=new Pose(WHITE_X+.5,WHITE_Z+5.875,-90,0,1);
    private static final Pose BAY=new Pose(BAY_X+5.875,BAY_Z+.5,-180,0,1);

    private record Point(double x,double z){
        double distance(Point b){return hypot(b.x-x,b.z-z);}
        double bearing(Point b){return atan2(b.z-z,b.x-x);}
        double squared(Pose p){double dx=p.x()-x,dz=p.z()-z;return dx*dx+dz*dz;}
    }
    // Both directions see the ring fort from the south, the mountain
    // islands to the north, then the little willow and reed shoals.
    private static final Point[] SIGHTS={
        new Point(2654,-176),new Point(4836,899),new Point(5500,1027)
    };
    private static final Point[] TURNS={
        new Point(2525.5,38.5),new Point(2650,-96),new Point(2750,-72),
        new Point(3300,247),new Point(3570,437),new Point(3860,500),
        new Point(4310,795),new Point(4836,964),new Point(5500,1105),
        new Point(BAY.x(),1975)
    };

    // Recovery can start mid-lake, including on a wide turn at either
    // entrance. The saved ship ID disambiguates overlapping port districts.
    static boolean district(double x,double z){
        if(x<2200||x>6810||z< -270||z>2450)return false;
        double ax=WHITE.x(),az=WHITE.z();
        for(int i=0;i<=TURNS.length;i++){
            double bx=i<TURNS.length?TURNS[i].x:BAY.x();
            double bz=i<TURNS.length?TURNS[i].z:BAY.z();
            double dx=bx-ax,dz=bz-az;
            double t=max(0,min(1,((x-ax)*dx+(z-az)*dz)/(dx*dx+dz*dz)));
            double u=x-ax-t*dx,v=z-az-t*dz;
            if(u*u+v*v<=180*180)return true;
            ax=bx;az=bz;
        }
        return false;
    }
    static boolean nearWhite(double x,double z,double radius){
        double u=x-WHITE_X-.5,v=z-WHITE_Z-.5;
        return radius>=0&&u*u+v*v<=radius*radius;
    }
    static boolean nearBay(double x,double z,double radius){
        double u=x-BAY_X-.5,v=z-BAY_Z-.5;
        return radius>=0&&u*u+v*v<=radius*radius;
    }
    static boolean nearBank(double x,double z,double radius){
        return nearWhite(x,z,radius)||nearBay(x,z,radius);
    }

    // Keep a few arcs per direction rather than an entry for every tick.
    private record Trip(Path path,Run ahead,Run stern,boolean back,int[] marks){
        int last(){return ahead.ticks()+stern.ticks();}
        Pose pose(int tick){
            if(tick<0||tick>last())throw new IllegalArgumentException("lake crossing tick");
            if(tick==0)return back?BAY:WHITE;
            if(tick==last())return back?WHITE:BAY;
            int t=tick-ahead.ticks();
            if(t<=0)return path.at(ahead.distance(tick),ahead.speed(tick));
            double remaining=stern.distance(stern.ticks()-t);
            return back?new Pose(WHITE.x()+remaining,WHITE.z(),WHITE.yaw(),-stern.speed(t),0):
                    new Pose(BAY.x(),BAY.z()-remaining,BAY.yaw(),-stern.speed(t),0);
        }
    }
    private static final class Out {static final Trip TABLE=lay(false);}
    private static final class In {static final Trip TABLE=lay(true);}
    private static Trip trip(boolean back){return back?In.TABLE:Out.TABLE;}
    static Pose at(boolean back,int tick){return trip(back).pose(tick);}
    static int last(boolean back){return trip(back).last();}
    static int sight(boolean back,int i){
        if(i<0||i>=MARKS)throw new IllegalArgumentException("lake landmark");
        return back?MARKS-1-i:i;
    }
    static int mark(boolean back,int i){
        return trip(back).marks[sight(back,i)];
    }

    private static Path course(boolean back){
        var nodes=new ArrayList<Point>();
        nodes.add(new Point(back?2465.5:2455.5,38.5));
        Collections.addAll(nodes,TURNS);
        nodes.add(new Point(BAY.x(),back?BAY.z():2116.5));
        if(back)Collections.reverse(nodes);
        var p=back?new Path(BAY.x(),BAY.z(),-PI/2):new Path(WHITE.x(),WHITE.z(),0);
        if(!back){
            // Leave the water ladders astern before moving to mid-channel.
            p.run(25,0);p.shift(46,20.625);
        }
        double trim=0;
        for(int i=1;i<nodes.size();i++){
            var a=nodes.get(i-1);var b=nodes.get(i);
            double theta=i+1<nodes.size()?IEEEremainder(b.bearing(nodes.get(i+1))-a.bearing(b),2*PI):0;
            double r=b.x<2800?72:155,cut=r*tan(abs(theta)/2);
            double run=a.distance(b)-trim-cut;
            if(run<=0)throw new IllegalStateException("crossing bends overlap");
            p.run(run,0);
            if(theta!=0)p.run(r*abs(theta),copySign(1/r,theta));
            trim=cut;
        }
        if(back){
            // Enter between the White Sail lights. This turning circle
            // leaves the old launch clear even when it is in port.
            p.shift(32,-20.625);p.run(20.625*PI,1/20.625);
        }else{
            // The outer Bay landing is east of the red light. Stay outside
            // the packet's 180-degree turn throughout the stern approach.
            p.shift(92,52);p.run(26*PI,-1./26);
        }
        return p;
    }
    private static Trip lay(boolean back){
        var path=course(back);
        var ahead=new Run(path.length(),96,LakeCourse.CRUISE_SPEED);
        double tail=back?49:54;
        var stern=new Run(tail,52,.20);
        var t=new Trip(path,ahead,stern,back,new int[MARKS]);
        var end=t.pose(ahead.ticks());
        if(hypot(end.x()-(back?WHITE.x()+tail:BAY.x()),end.z()-(back?WHITE.z():BAY.z()-tail))>1e-6||
                abs(end.yaw()-(back?WHITE:BAY).yaw())>.0001)
            throw new IllegalStateException("misaligned lake arrival");
        // A coarse pass followed by the precise closest tick. Do not
        // assign a second marker when travelling the same line in reverse.
        for(int i=0;i<MARKS;i++){
            var landmark=SIGHTS[i];
            double best=Double.POSITIVE_INFINITY;
            for(int k=0;k<=ahead.ticks();k+=48){
                double d=landmark.squared(t.pose(k));
                if(d<best){best=d;t.marks[i]=k;}
            }
            int near=t.marks[i];
            for(int k=max(0,near-48);k<=min(ahead.ticks(),near+48);k++){
                double d=landmark.squared(t.pose(k));
                if(d<best){best=d;t.marks[i]=k;}
            }
        }
        return t;
    }
}
