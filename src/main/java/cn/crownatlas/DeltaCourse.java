package cn.crownatlas;

import cn.crownatlas.LakeCourse.Path;
import cn.crownatlas.LakeCourse.Pose;
import cn.crownatlas.LakeCourse.Run;
import java.util.ArrayList;
import java.util.List;
import static java.lang.Math.*;

/** Two independent reaches with a single shared berth on the east bank.
 * All three landings face south. Travel upstream turns the packet in open
 * water instead of replaying a downstream clock with the rail reversed. */
final class DeltaCourse {
    private DeltaCourse(){}
    static final int VERSION=1;
    private static final double SX=SpindleLanding.X+5.875,SZ=SpindleLanding.Z+.5;
    private static final double FX=DeltaLanding.FERRY_X-4.875,FZ=DeltaLanding.FERRY_Z+.5;
    private static final double CX=DeltaLanding.CAPE_X+5.875,CZ=DeltaLanding.CAPE_Z+.5;
    private static final Pose SPINDLE=new Pose(SX,SZ,0,0,-1);
    private static final Pose FERRY=new Pose(FX,FZ,0,0,1);
    private static final Pose CAPE=new Pose(CX,CZ,0,0,-1);
    private static final Run BACK=new Run(27.,42,.20);

    static boolean district(double x,double z){
        return x>4550&&x<6160&&z>8270&&z<16140;
    }
    static boolean nearFerry(double x,double z,double radius){
        double u=x-DeltaLanding.FERRY_X-.5,v=z-FZ;
        return radius>=0&&u*u+v*v<=radius*radius;
    }
    static boolean nearCape(double x,double z,double radius){
        double u=x-DeltaLanding.CAPE_X-.5,v=z-CZ;
        return radius>=0&&u*u+v*v<=radius*radius;
    }
    static boolean nearBank(double x,double z,double radius){
        return nearFerry(x,z,radius)||nearCape(x,z,radius);
    }
    private record Trip(Pose[] track,int mark){}
    private static final class ToFerry { static final Trip TABLE=lay(false,false); }
    private static final class ToSpindle { static final Trip TABLE=lay(false,true); }
    private static final class ToCape { static final Trip TABLE=lay(true,false); }
    private static final class FromCape { static final Trip TABLE=lay(true,true); }
    private static Trip trip(boolean cape,boolean upstream){
        if(cape)return upstream?FromCape.TABLE:ToCape.TABLE;
        return upstream?ToSpindle.TABLE:ToFerry.TABLE;
    }
    static Pose at(boolean cape,boolean upstream,int tick){
        var track=trip(cape,upstream).track;
        if(tick<0||tick>=track.length)throw new IllegalArgumentException("outside estuary timetable");
        return track[tick];
    }
    static int last(boolean cape,boolean upstream){return trip(cape,upstream).track.length-1;}
    static int bridge(boolean upstream){return trip(false,upstream).mark;}
    static int sea(boolean upstream){return trip(true,upstream).mark;}

    private record Knot(double x,double z){
        double heading(Knot b){return atan2(b.z-z,b.x-x);}
        double distance(Knot b){return hypot(b.x-x,b.z-z);}
    }
    // Retain the same survey stations on both runs. Cut by the smoothed,
    // rather than raw, southing where the approach joins the fairway.
    private static void river(List<Knot> nodes,boolean upstream,int lo,int hi){
        var r=Outflow.channels[1];
        int length=r.end-r.head,n=(int)round(length/24.);
        for(int j=1;j<n;j++){
            int i=upstream?n-j:j;
            int a=r.head+(int)round(length*(i-1.)/n);
            int b=r.head+(int)round(length*(double)i/n);
            int c=r.head+(int)round(length*(i+1.)/n);
            double z=(r.z(a)+2*r.z(b)+r.z(c))*.25+.5;
            if(z>=lo&&z<=hi)nodes.add(new Knot((r.x(a)+2*r.x(b)+r.x(c))*.25+.5,z));
        }
    }
    private static void roundBends(Path path,List<Knot> nodes){
        double last=0;
        for(int i=1;i<nodes.size()-1;i++){
            var a=nodes.get(i-1);var b=nodes.get(i);var c=nodes.get(i+1);
            double change=IEEEremainder(b.heading(c)-a.heading(b),2*PI);
            double half=tan(abs(change)*.5);
            double cut=min(.47*min(a.distance(b),b.distance(c)),72*half);
            path.run(a.distance(b)-last-cut,0);
            if(cut>0){
                double radius=cut/half;
                path.run(radius*abs(change),copySign(1/radius,change));
            }
            last=cut;
        }
        path.run(nodes.get(nodes.size()-2).distance(nodes.get(nodes.size()-1))-last,0);
    }
    private static Path crossing(boolean upstream){
        var p=new ArrayList<Knot>();
        if(!upstream){
            // Back clear of the steps at Spindle before swinging round
            // the green light and the shoal just south of the quay.
            var path=new Path(SX,SZ-27,PI*.5);
            path.shift(56,-56);
            p.add(new Knot(SX+56,SZ+29));p.add(new Knot(SX+56,SZ+59));
            river(p,false,8640,10400);
            p.add(new Knot(FX-70,FZ-141));p.add(new Knot(FX-70,FZ-97));
            roundBends(path,p);
            path.shift(70,-70);
            path.run(27,0);
            return path;
        }
        var path=new Path(FX,FZ,PI*.5);
        path.run(26,0);path.run(31*PI,1./31);
        p.add(new Knot(FX-62,FZ+26));p.add(new Knot(FX-62,FZ-36));
        river(p,true,8650,DeltaLanding.FERRY_Z-100);
        p.add(new Knot(SX+50,SZ+44));p.add(new Knot(SX+50,SZ-27));
        roundBends(path,p);
        path.run(25*PI,-1./25);path.run(27,0);
        return path;
    }
    private static Path outlet(boolean upstream){
        var p=new ArrayList<Knot>();
        if(!upstream){
            var path=new Path(FX,FZ,PI*.5);
            p.add(new Knot(FX,FZ));p.add(new Knot(FX,FZ+48));
            river(p,false,DeltaLanding.FERRY_Z+132,15789);
            p.add(new Knot(5666.5,15815.5));p.add(new Knot(5666.5,15843.5));
            roundBends(path,p);
            // Clear the twin lights and pass the window rock at sea.
            // Approach the cape outside the western light.
            path.run(44*PI,1./44);
            p.clear();
            p.add(new Knot(5578.5,15843.5));p.add(new Knot(5578.5,15788.5));
            p.add(new Knot(5610.5,15710.5));p.add(new Knot(CX+44,15624.5));p.add(new Knot(CX+44,CZ-27));
            roundBends(path,p);
            path.run(22*PI,-1./22);path.run(27,0);
            return path;
        }
        var path=new Path(CX,CZ,PI*.5);
        path.run(28,0);path.run(22*PI,-1./22);
        p.add(new Knot(CX+44,CZ+28));p.add(new Knot(CX+44,CZ-15));
        river(p,true,DeltaLanding.FERRY_Z+104,15403);
        p.add(new Knot(FX-60,FZ+61));p.add(new Knot(FX-60,FZ-27));
        roundBends(path,p);
        path.run(30*PI,1./30);path.run(27,0);
        return path;
    }
    private static Trip lay(boolean cape,boolean upstream){
        var path=cape?outlet(upstream):crossing(upstream);
        var run=new Run(path.length(),96,LakeCourse.CRUISE_SPEED);
        int first=!cape&&!upstream?BACK.ticks():0,n=first+run.ticks();
        var track=new Pose[n+1];
        for(int i=0;i<first;i++)track[i]=new Pose(SX,SZ-BACK.distance(i),0,-BACK.speed(i),0);
        int mark=0;
        double nearest=Double.POSITIVE_INFINITY;
        for(int i=0;i<=run.ticks();i++){
            var p=path.at(run.distance(i),run.speed(i));
            track[first+i]=p;
            double d=!cape?abs(p.z()-10366.5):upstream?
                    hypot(p.x()-5652.5,p.z()-15540.5):hypot(p.x()-5756.5,p.z()-15633.5);
            if(d<nearest){nearest=d;mark=first+i;}
        }
        var start=cape?(upstream?CAPE:FERRY):(upstream?FERRY:SPINDLE);
        var end=cape?(upstream?FERRY:CAPE):(upstream?SPINDLE:FERRY);
        if(hypot(track[n].x()-end.x(),track[n].z()-end.z())>1e-6||
                abs(IEEEremainder(track[n].yaw(),360))>1e-4)
            throw new IllegalStateException("packet misses estuary landing");
        track[0]=start;
        track[n]=end;
        return new Trip(track,mark);
    }
}
