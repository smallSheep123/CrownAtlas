package cn.crownatlas;

import java.util.ArrayList;
import java.util.Arrays;
import static java.lang.Math.*;

/** Greenfields to the birch feed shelter. Metres and actual foot coordinates,
 * not block corners. Geometry only: no world, ticket, entity or client access.
 * A live convoy still checks the next loaded collision shape before moving. */
final class EscortTrail {
    private EscortTrail(){}
    record Point(double x,double y,double z,float yaw){
        Point {
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw))
                throw new IllegalArgumentException("non-finite trail point");
        }
        // Positive to the right when facing along the trail.
        Point aside(double lateral){
            if(lateral==0)return this;
            double a=toRadians(yaw);
            return new Point(x-cos(a)*lateral,y,z-sin(a)*lateral,yaw);
        }
    }
    static final Point HIRER=new Point(4.5,83,45.5,70);
    static final Point START=new Point(.5,83.5,45.5,-180);
    static final Point CONTACT=new Point(96.5,84.5,.5,-90);
    static final Point END=new Point(136.5,84,-2.5,-180);
    static final Point RECEIVER=new Point(133.5,84,-2.5,-67);
    private static final Point[] STATIONS={
        new Point(-.5,83.25,43.5,180),new Point(1.5,83.25,43.5,180),new Point(.5,83.5,48.5,180),
        new Point(95.5,84,-3.5,60),new Point(97.5,85,4.5,126),new Point(103.5,85,3.5,106)
    };
    static Point slot(int n){return STATIONS[n];}

    private record Knot(double x,double z,double dx,double dz){}
    private static final class Line {
        final ArrayList<Knot> points=new ArrayList<>();
        void add(double x,double z,double dx,double dz){
            double d=hypot(dx,dz);
            points.add(new Knot(x,z,dx/d,dz/d));
        }
        void east(double x){add(x,.5,1,0);}
        // Chord samples retain the analytic tangent at either end. Side
        // guards thus round a turn rather than snapping across the mule.
        void bend(double x,double z,double a,double b,double endX,double endZ){
            int n=20;
            for(int i=0;i<=n;i++){
                double t=i/(double)n,u=1-t;
                add(u*u*x+2*u*t*a+t*t*endX,u*u*z+2*u*t*b+t*t*endZ,
                        u*(a-x)+t*(endX-a),u*(b-z)+t*(endZ-b));
            }
        }
    }
    private static final Path DIRECT=new Path(false),WOODS=new Path(true);
    static Path route(boolean woods){return woods?WOODS:DIRECT;}

    static final class Path {
        private final Knot[] path;
        private final double[] s;
        private final double fork,merge;
        private Path(boolean woods){
            var line=new Line();
            line.add(START.x,START.z,0,-1);
            line.bend(.5,5.5,.5,.5,5.5,.5);
            line.east(73.5);
            int first=line.points.size()-1;
            if(woods){
                line.bend(76.5,.5,80,.5,84,-5);
                line.bend(86,-7.75,88,-10.5,89.5,-13.5);
                line.bend(90,-14.5,91.75,-18,95.5,-18);
                line.bend(98.5,-18,103,-18,103,-13.5);
                line.bend(103,-5.5,103,.5,109,.5);
            }
            line.east(112.5);
            int last=line.points.size()-1;
            line.bend(133.5,.5,136.5,.5,END.x,END.z);
            path=line.points.toArray(Knot[]::new);
            s=new double[path.length];
            for(int i=1;i<s.length;i++){
                Knot a=path[i-1],b=path[i];
                s[i]=s[i-1]+hypot(b.x-a.x,b.z-a.z);
            }
            fork=s[first];merge=s[last];
        }
        double length(){return s[s.length-1];}
        double fork(){return fork;}
        double merge(){return merge;}
        private int segment(double d){
            int k=Arrays.binarySearch(s,d);
            return k>=0?min(k,s.length-2):max(0,-2-k);
        }
        Point at(double metres){
            if(!Double.isFinite(metres))throw new IllegalArgumentException("non-finite progress");
            if(metres<=0)return START;
            if(metres>=length())return END;
            int i=segment(metres);
            Knot a=path[i],b=path[i+1];
            double v=(metres-s[i])/(s[i+1]-s[i]),u=1-v;
            float yaw=(float)toDegrees(atan2(-(u*a.dx+v*b.dx),u*a.dz+v*b.dz));
            double x=a.x*u+b.x*v,z=a.z*u+b.z*v;
            boolean detour=this==WOODS&&metres>=fork&&metres<merge;
            double mark=metres>=merge?metres-merge+DIRECT.merge:metres;
            return new Point(x,floorHeight(detour?GROVE:ROAD,mark),z,yaw);
        }
        // Offset in the horizontal plane. Y remains the centreline estimate;
        // resolve actual support at the offset with StreetLifeGround.footing.
        Point at(double metres,double lateral){return at(metres).aside(lateral);}
        // Follow only the traveller's own leg. The player cannot cut back
        // across a bend by aiming at a later part of the trail.
        double project(double x,double z,double previous){
            if(!Double.isFinite(x)||!Double.isFinite(z)||!Double.isFinite(previous))
                throw new IllegalArgumentException("non-finite projection");
            double d=max(0,min(length(),previous)),low=max(0,d-16),high=min(length(),d+16);
            double best=d,distance=Double.POSITIVE_INFINITY;
            for(int i=segment(low);i<s.length-1&&s[i]<=high;i++){
                var a=path[i];var b=path[i+1];
                double dx=b.x-a.x,dz=b.z-a.z,step=s[i+1]-s[i];
                double local=((x-a.x)*dx+(z-a.z)*dz)/step;
                double t=max(max(0,low-s[i]),min(min(step,high-s[i]),local))/step;
                double u=x-a.x-t*dx,v=z-a.z-t*dz;
                if(u*u+v*v<distance){distance=u*u+v*v;best=s[i]+step*t;}
            }
            return best;
        }
    }
    // Pairs of arc length and laden foot height, from the actual 1.44 m
    // collision sweep. Both paths share the same profile after the merge.
    // No client or distant block access. These are hints, not collision authority.
    private static double floorHeight(double[] levels,double mark){
        int lo=0,hi=levels.length/2;
        while(hi-lo>1){
            int i=(lo+hi)>>>1;
            if(levels[i*2]<=mark)lo=i;
            else hi=i;
        }
        return levels[lo*2+1];
    }
    private static final double[] ROAD={
        0,83.5, 0.47,83.46875, 0.72,83.40625, 0.97,83.34375, 1.22,83.3125,
        1.47,83.28125, 2.22,83.25, 6.47,83.21875, 6.72,83.15625, 6.97,83.09375,
        7.22,83.0625, 7.47,83.03125, 8.22,83, 13.47,82.96875, 13.72,82.90625,
        13.97,82.84375, 14.22,82.8125, 14.47,82.78125, 15.22,82.75, 19.47,82.71875,
        19.72,82.65625, 19.97,82.59375, 20.22,82.5625, 20.47,82.53125, 21.22,82.5,
        26.47,82.46875, 26.72,82.40625, 26.97,82.34375, 27.22,82.3125, 27.47,82.28125,
        28.22,82.25, 32.47,82.1875, 32.72,82.125, 32.97,82.0625, 33.22,82,
        39.47,81.96875, 39.72,81.90625, 39.97,81.84375, 40.22007,81.8125, 40.47015,81.78125,
        40.7042,81.84375, 40.72092,81.8125, 40.97188,81.78125, 41.22442,81.75, 47.89397,81.78125,
        48.64404,81.8125, 49.89404,81.84375, 50.14404,81.90625, 50.39404,81.96875, 50.64404,82,
        57.89404,82.03125, 58.64404,82.0625, 58.89404,82.09375, 59.14404,82.15625, 59.39404,82.21875,
        59.64404,82.25, 64.89404,82.28125, 65.64404,82.3125, 66.89404,82.34375, 67.14404,82.40625,
        67.39404,82.46875, 67.64404,82.5, 74.89404,82.53125, 75.64404,82.5625, 75.89404,82.59375,
        76.14404,82.65625, 76.39404,82.71875, 76.64404,82.75, 81.89404,82.78125, 82.64404,82.8125,
        83.89404,82.84375, 84.14404,82.90625, 84.39404,82.96875, 84.64404,83, 91.89404,83.03125,
        92.64404,83.0625, 92.89404,83.09375, 93.14404,83.15625, 93.39404,83.21875, 93.64404,83.25,
        98.89404,83.28125, 99.64404,83.3125, 99.89404,83.34375, 100.14404,83.40625, 100.39404,83.46875,
        100.64404,83.5, 108.89404,83.53125, 109.64404,83.5625, 109.89404,83.59375, 110.14404,83.65625,
        110.39404,83.71875, 110.64404,83.75, 115.89404,83.78125, 116.64404,83.8125, 116.89404,83.84375,
        117.14404,83.90625, 117.39404,83.96875, 117.64404,84, 125.89404,84.03125, 126.64404,84.0625,
        126.89404,84.09375, 127.14404,84.15625, 127.39404,84.21875, 127.64404,84.25, 132.89404,84.28125,
        133.64404,84.3125, 133.89404,84.34375, 134.14404,84.40625, 134.39404,84.46875, 134.64404,84.5,
        141.89404,84.53125, 142.64404,84.5625, 143.89404,84.59375, 144.14404,84.65625, 144.39404,84.71875,
        144.64404,84.75, 160.58404,84.6875, 160.83404,84.625, 161.08404,84.5625, 161.33404,84.5,
        166.58404,84.4375, 166.83404,84.375, 167.08404,84.3125, 167.33404,84.25, 170.58404,84.1875,
        170.83404,84.125, 171.08404,84.0625, 171.33404,84, 177.61377,83.9375, 177.88882,83.875,
        178.18353,83.8125, 178.5078,83.75, 179.74751,84
    };
    private static final double[] GROVE={
        116.11404,83.78125, 116.64404,83.8125, 116.89404,83.84375, 117.14404,83.90625, 117.39404,83.96875,
        117.64404,84, 166.99966,84.125, 167.25523,84.25, 167.51307,84.375, 167.53159,84.4375,
        167.7734,84.5, 168.0381,84.53125, 168.30937,84.5625, 168.58173,84.59375, 168.86286,84.625,
        168.87453,84.6875, 169.15441,84.71875, 169.34215,84.75
    };
}
