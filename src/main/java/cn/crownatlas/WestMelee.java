package cn.crownatlas;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Officers' orders in the grass south of the coach road. All decisions
 * are derived from elapsed combat ticks and this column's real positions.
 * No world search, random draws, equipment changes or synthetic damage. */
final class WestMelee {
    private WestMelee(){}
    static final int PLAYER=24,NONE=-1;
    private static final Vec3 FIELD=WestRoute.CENTER;
    private static final Vec3[] LINE=new Vec3[PLAYER],PRESS=new Vec3[PLAYER],
            CONTACT=new Vec3[PLAYER],LOOSE=new Vec3[PLAYER],CLOSE=new Vec3[PLAYER];
    private static final Vec3[] WAKE=new Vec3[PLAYER];
    private static final double CHASE=RoadMelee.PURSUIT*RoadMelee.PURSUIT;
    private static final double SELF=3.5*3.5;
    static {
        var plan=WestRoute.Plan.BATTLE;
        int end=WestRoute.duration(plan);
        for(int i=0;i<PLAYER;i++){
            var start=LINE[i]=WestRoute.at(i,plan,end);
            int row=i/6,bank=SandFront.side(i)==1?-1:1;
            // The western road curves north. Stay in the surveyed meadow:
            // rows from south to north, each four metres from its neighbour.
            double ground=row<2?79:78;
            // The old road files put the bow exactly behind two friends.
            // Use the gap between files before taking the first shot.
            LOOSE[i]=new Vec3(FIELD.x+bank*8,ground,start.z+2);
            CLOSE[i]=new Vec3(FIELD.x+bank*4,ground,start.z+2);
            if(SandFront.bow(i)){
                // The opposing shield stops four metres beyond centre.
                // Set up in the gap at ~14.6 m from him, within bow range.
                WAKE[i]=new Vec3(FIELD.x+bank*10.5,ground,start.z+2);
                // A spent bow joins on his own lane, never sharing a goal
                // with the swordsman already occupying the second rank.
                PRESS[i]=LOOSE[i];CONTACT[i]=CLOSE[i];
                continue;
            }
            boolean shield=i%3==0;
            PRESS[i]=new Vec3(FIELD.x+bank*(shield?4:6.5),ground,start.z);
            // Keep the rear man's approach off the first man's heels.
            double flank=shield?0:row<2?1.2:-1.2;
            CONTACT[i]=new Vec3(FIELD.x+bank*(shield?1:2.3),ground,start.z+flank);
        }
    }

    interface View {
        /** Live feet in this very encounter, or null. A neutral traveller
         * can obstruct a shot even though hostile() always excludes them. */
        Vec3 feet(int index);
        boolean hostile(int self,int other);
        boolean visible(int self,int other);
    }
    static boolean inside(Vec3 p){
        return p!=null&&abs(p.x-FIELD.x)<=26&&abs(p.z-FIELD.z)<=12&&abs(p.y-FIELD.y)<=8;
    }
    private static boolean interior(Vec3 p){
        return abs(p.x-FIELD.x)<=24&&abs(p.z-FIELD.z)<=10;
    }
    private static boolean soldier(int i){return i>=0&&i<PLAYER;}
    static Vec3 post(int i){
        if(!soldier(i))throw new IllegalArgumentException("not a column post");
        return LINE[i];
    }
    private static boolean advance(int i,long elapsed){
        return elapsed>=(i%3==0?146:166)+(i/6)*2;
    }
    /** Issued only when no visible enemy is steering the actual fighter.
     * A spent bow or a drawn sidearm never gets a fresh archer's order. */
    static Vec3 goal(int i,long elapsed,boolean bow){
        if(elapsed<0||!soldier(i))return post(i);
        if(bow&&SandFront.bow(i))return elapsed<260?LOOSE[i]:CLOSE[i];
        return advance(i,elapsed)?CONTACT[i]:PRESS[i];
    }

    // Swing out into the firing lane first, never through friendly files.
    static Vec3 goal(int i,long elapsed,boolean bow,boolean prepared){
        return prepared&&bow&&SandFront.bow(i)&&elapsed>=0&&elapsed<76?WAKE[i]:goal(i,elapsed,bow);
    }
    private static double distance(int i,int j,Vec3 from,View view){
        if(j<0||j>PLAYER||j!=PLAYER&&SandFront.side(j)==SandFront.side(i))return Double.POSITIVE_INFINITY;
        var at=view.feet(j);
        if(!inside(at))return Double.POSITIVE_INFINITY;
        double d=from.distanceToSqr(at);
        return d<=CHASE&&view.hostile(i,j)?d:Double.POSITIVE_INFINITY;
    }

    // Cheap tie-breaker, never clearance to fire. RoadArcher checks the
    // actual curved flight against moving bystanders, terrain and allies.
    private static boolean screened(int i,int j,Vec3 from,View view){
        var to=view.feet(j);
        double x=to.x-from.x,z=to.z-from.z,length=x*x+z*z;
        if(length<1)return false;
        for(int k=0;k<=PLAYER;k++){
            if(k==i||k==j)continue;
            var other=view.feet(k);
            if(other==null)continue;
            double dx=other.x-from.x,dz=other.z-from.z;
            double t=(dx*x+dz*z)/length;
            if(t<=0||t>=1||abs(other.y-(from.y+t*(to.y-from.y)))>1.8)continue;
            double cross=dx*z-dz*x;
            if(cross*cross<.8*.8*length)return true;
        }
        return false;
    }

    /** Prior and recent striker are slot indices, not durable target IDs.
     * The caller verifies the batch, enrolment and the physical attack on
     * every impact. Six files can reconsider distant opponents per tick. */
    static int target(int i,long elapsed,boolean bow,int prior,boolean locked,int striker,View view){
        return target(i,elapsed,bow,prior,locked,striker,view,false);
    }
    static int target(int i,long elapsed,boolean bow,int prior,boolean locked,int striker,View view,boolean prepared){
        if(!soldier(i)||elapsed<0||view==null)return NONE;
        Vec3 from=view.feet(i);
        if(!inside(from)||!interior(from))return NONE;
        boolean ranged=bow&&SandFront.bow(i);
        // Don't let an archer abandon the side-step to approach a body
        // through his own file. Anyone who rushes him still gets a response.
        // Permission to look for the first shot, not permission to shoot.
        // RoadArcher still checks draw time, reach, stamina and every leg.
        boolean lane=prepared&&ranged&&elapsed>=36&&abs(from.z-LOOSE[i].z)<1;
        boolean ready=ranged?(lane||elapsed>=100||elapsed>=60&&from.distanceToSqr(LOOSE[i])<2.25):advance(i,elapsed);
        // The 19 m pursuit radius is NOT bow range. Acquiring a distant
        // foe here used to stop the approach for the reaction time, then
        // steer back across the file until within 14 m. Walk the surveyed
        // lane until normal aim can start; keep a draw already in progress.
        double reach=ready?CHASE:ranged?6.25*6.25:4*4;
        if(lane&&!locked&&elapsed<76)reach=15.5*15.5;
        if(distance(i,prior,from,view)>reach)prior=NONE;
        int blind=NONE,cover=NONE,probes=3;
        if(locked&&prior!=NONE){
            if(view.visible(i,prior))return prior;
            blind=prior;prior=NONE;probes--;
        }
        if(striker!=blind&&distance(i,striker,from,view)<=SELF){
            if(view.visible(i,striker))return striker;
            cover=striker;probes--;
            if(prior==striker)prior=NONE;
        }
        if(((elapsed+i)&3)!=0)return prior!=NONE&&view.visible(i,prior)?prior:NONE;

        // Keep a stable shortlist. A target hidden by a rise must not keep
        // an entire file from meeting the visible man next to him.
        int first=NONE,second=NONE,third=NONE;
        double a=Double.POSITIVE_INFINITY,b=a,c=a;
        for(int j=0;j<=PLAYER;j++){
            if(j==blind||j==cover)continue;
            double d=distance(i,j,from,view);
            if(d>reach)continue;
            if(d>SELF&&j!=PLAYER&&j/6!=i/6)d+=min(9,d*.18);
            if(j==prior)d*=.8;
            if(d<a){third=second;c=b;second=first;b=a;first=j;a=d;}
            else if(d<b){third=second;c=b;second=j;b=d;}
            else if(d<c){third=j;c=d;}
        }
        int fallback=NONE;
        for(int k=0;k<probes;k++){
            int j=k==0?first:k==1?second:third;
            if(j==NONE)break;
            if(!view.visible(i,j))continue;
            if(!ranged||from.distanceToSqr(view.feet(j))<=6.25*6.25||!screened(i,j,from,view))return j;
            // If all lanes are blocked, RoadArcher still needs a real foe
            // to lower the bow, take a sidearm and join the infantry.
            if(fallback==NONE)fallback=j;
        }
        return fallback;
    }
}
