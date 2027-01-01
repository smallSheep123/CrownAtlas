package cn.crownatlas;

import cn.crownatlas.LakeCourse.Path;
import cn.crownatlas.LakeCourse.Pose;
import cn.crownatlas.LakeCourse.Run;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static java.lang.Math.*;

/** The packet's second reach. Keep the first reach and both of its clocks
 * untouched. Only the two quays share positions with a neighbouring trip. */
final class SpindleCourse {
    private SpindleCourse(){}
    static final int VERSION=1;
    private static final double X=SpindleLanding.X+5.875,Z=SpindleLanding.Z+.5;
    private static final double VX=SouthLanding.X+5.875,VZ=SouthLanding.Z+.5;
    private static final Pose VINE=new Pose(VX,VZ,0,0,-1);
    private static final Pose SPINDLE=new Pose(X,Z,0,0,-1);
    private static final Run BACK=new Run(27.,42,.20);

    // Overlap the old reach at Vineyard. The saved trip, not the overlap,
    // decides which bank the visitor is sailing to.
    static boolean district(double x,double z){
        return x>4900&&x<6120&&z>2470&&z<8790;
    }
    static boolean nearSpindle(double x,double z,double radius){
        double u=x-SpindleLanding.X-.5,v=z-SpindleLanding.Z-.5;
        return radius>=0&&u*u+v*v<=radius*radius;
    }
    static boolean nearBank(double x,double z,double radius){
        double u=x-SouthLanding.X-.5,v=z-SouthLanding.Z-.5;
        return nearSpindle(x,z,radius)||radius>=0&&u*u+v*v<=radius*radius;
    }
    private record Trip(Pose[] track,int first,int second){}
    private static final class Out { static final Trip TABLE=lay(false); }
    private static final class In { static final Trip TABLE=lay(true); }
    private static Trip trip(boolean upstream){return upstream?In.TABLE:Out.TABLE;}
    static Pose at(boolean upstream,int tick){
        var a=trip(upstream).track;
        if(tick<0||tick>=a.length)throw new IllegalArgumentException("outside spindle timetable");
        return a[tick];
    }
    static int last(boolean upstream){return trip(upstream).track.length-1;}
    static int bridge(boolean upstream,int index){
        return switch(index){
            case 0->trip(upstream).first;
            case 1->trip(upstream).second;
            default->throw new IllegalArgumentException("unknown spindle crossing");
        };
    }

    private record Knot(double x,double z){
        double heading(Knot b){return atan2(b.z-z,b.x-x);}
        double distance(Knot b){return hypot(b.x-x,b.z-z);}
    }
    // Use the same rounded stations as the four-abreast river survey.
    // Adjacent weights suppress single-block steering corrections.
    private static List<Knot> knots(boolean upstream){
        var river=Outflow.channels[1];
        int steps=(int)round((river.end-river.head)/24.);
        var nodes=new ArrayList<Knot>();
        nodes.add(new Knot(VX+(upstream?60:0),VZ-(upstream?27:0)));
        nodes.add(new Knot(VX+(upstream?60:0),VZ+(upstream?31:42)));
        for(int i=1;i<steps;i++){
            double step=(river.end-river.head)/(double)steps;
            int z=river.head+(int)round(i*step);
            if(z<(upstream?2860:2870)||z>(upstream?8410:8420))continue;
            int a=river.head+(int)round((i-1)*step),b=river.head+(int)round((i+1)*step);
            nodes.add(new Knot((river.x(a)+2*river.x(z)+river.x(b))*.25+.5,(a+2*z+b)*.25+.5));
        }
        nodes.add(new Knot(X+(upstream?50:0),Z-(upstream?58:47)));
        nodes.add(new Knot(X+(upstream?50:0),Z-(upstream?27:0)));
        if(upstream)Collections.reverse(nodes);
        return nodes;
    }
    private static Path path(boolean upstream){
        var p=new Path(upstream?X:VX,upstream?Z-27:VZ,PI*.5);
        // Back out beyond the ladders before bringing the bow round.
        if(upstream)p.run(25*PI,-1./25);
        var nodes=knots(upstream);
        double last=0;
        for(int i=1;i<nodes.size()-1;i++){
            var a=nodes.get(i-1);var b=nodes.get(i);var c=nodes.get(i+1);
            double change=IEEEremainder(b.heading(c)-a.heading(b),2*PI);
            double tanHalf=tan(abs(change)*.5);
            // Consecutive fillets leave at least six percent of the
            // intervening chord straight, even on the sharpest bends.
            double cut=min(.47*min(a.distance(b),b.distance(c)),72*tanHalf);
            p.run(a.distance(b)-last-cut,0);
            if(cut>0){
                double radius=cut/tanHalf;
                p.run(radius*abs(change),copySign(1/radius,change));
            }
            last=cut;
        }
        p.run(nodes.get(nodes.size()-2).distance(nodes.get(nodes.size()-1))-last,0);
        if(upstream){
            // End in the very same slip, facing the same way, as the
            // original packet's return to South Bay.
            p.run(30*PI,-1./30);
            p.run(27,0);
        }
        return p;
    }
    private static Trip lay(boolean upstream){
        var path=path(upstream);
        var run=new Run(path.length(),96,LakeCourse.CRUISE_SPEED);
        int first=upstream?BACK.ticks():0,n=first+run.ticks();
        var track=new Pose[n+1];
        int needle=0,brace=0;
        for(int i=0;i<first;i++)track[i]=new Pose(X,Z-BACK.distance(i),0,-BACK.speed(i),0);
        for(int i=0;i<=run.ticks();i++){
            int j=first+i;
            var p=path.at(run.distance(i),run.speed(i));
            track[j]=p;
            if(abs(p.z()-5815.5)<abs(track[needle].z()-5815.5))needle=j;
            if(abs(p.z()-8311.5)<abs(track[brace].z()-8311.5))brace=j;
        }
        Pose end=upstream?VINE:SPINDLE;
        if(hypot(track[n].x()-end.x(),track[n].z()-end.z())>1e-6||
                abs(IEEEremainder(track[n].yaw()-end.yaw(),360))>1e-4)
            throw new IllegalStateException("packet misses spindle landing");
        track[0]=upstream?SPINDLE:VINE;
        track[n]=end;
        return new Trip(track,min(needle,brace),max(needle,brace));
    }
}
