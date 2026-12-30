package cn.crownatlas;

import static java.lang.Math.*;

/** The lighter has its own world-space course. Pausing or changing the
 * merchantman's heading never tows it sideways or makes it travel astern. */
final class Fairway {
    // Signed distances from departure. +u is port in the outbound frame.
    static int station(int from,int to){
        return switch(from){
            case 4 -> to==5?1096:0;
            case 5 -> to==4?1240:0;
            case 6 -> to==7?-1496:0;
            case 7 -> to==6?-1576:to==8?1620:0;
            case 8 -> to==7?1442:0;
            default -> 0;
        };
    }
    static final int LIMIT=305;
    private static final double START=68,PACE=.48;
    private final ShipFrame origin;
    private final float heading;
    final int side;
    private int time;
    private int giveWay=-1;
    private int waiting;

    Fairway(VesselCourse c){
        int start=station(c.from(),c.to());
        if(start==0)throw new IllegalArgumentException("no meeting");
        var p=SailingLane.between(c.from(),c.to()).at(abs(start));
        heading=p.yaw();
        origin=ShipFrame.of(p.x(),p.z(),heading);
        side=Integer.signum(start);
    }
    static boolean ready(VesselCourse c){
        int start=abs(station(c.from(),c.to()));
        return start!=0&&c.progress()>=start&&c.progress()<start+.5&&
                c.speed()>.16&&!c.anchor()&&!c.pilotage()&&aligned(c);
    }
    private static boolean aligned(VesselCourse c){
        var p=SailingLane.between(c.from(),c.to()).at(c.progress());
        return hypot(c.x()-p.x(),c.z()-p.z())<.01&&abs(IEEEremainder(c.yaw()-p.yaw(),360))<.04;
    }
    boolean yielding(){return giveWay>=0;}
    boolean hoveTo(){return waiting>0;}
    // A loading window is not permission to spawn in front of a swimmer,
    // even when that swimmer is nowhere near the merchantman's own deck.
    boolean crossing(double x,double y,double z){
        if(y<58||y>74)return false;
        double u=side*origin.u(x,z),v=origin.v(x,z);
        return u>10&&u<47&&v> -91&&v<84;
    }
    static boolean atHull(ShipFrame lighter,double x,double y,double z){
        if(y<58||y>74)return false;
        double v=lighter.v(x,z);
        return v>=-8&&v<=16&&abs(lighter.u(x,z))<=9;
    }
    // Keep the *same* frame through a stop, including the normal last
    // retirement frame. Only the small boat waits. A momentary bob at
    // the edge of the exclusion zone must not cause repeated starts.
    boolean hold(boolean blocked){
        if(blocked)waiting=12;
        else if(waiting>0)waiting--;
        return hoveTo();
    }
    int age(){return time;}
    static double seatU(boolean aft){return aft?.60:0;}
    static double seatV(boolean aft){return aft?-2.80:1.45;}
    private static double ease(double n){
        double t=max(0,min(1,n));
        return t*t*(3-2*t);
    }
    private double across(double step){
        return side*(21+3*ease(step/94)+(giveWay<0?0:11*ease((step-giveWay)/80)));
    }
    EscortCourse.Pose pose(){
        double u=across(time),v=START-PACE*time;
        // Tangent to the independent track, including a gentler second sheer
        // when the helm of the larger ship turns toward our water.
        float yaw=(float)(heading+180+toDegrees(atan2(across(time+.5)-across(time-.5),PACE)));
        return new EscortCourse.Pose(origin.wx(u,v),origin.wz(u,v),yaw,EscortCourse.Phase.OVERTAKE);
    }
    boolean advance(VesselCourse c){
        if(++time>LIMIT)return false;
        if(giveWay<0&&time<135&&c.manual()&&
                (side*c.rudder()<0||side*IEEEremainder(c.yaw()-heading,360)<-.2||
                        side*origin.u(c.x(),c.z())>.2))giveWay=time;
        // The customer may anchor, walk away or fall overboard. Continue
        // past the nearest point before retiring beyond the tracking reach.
        return START-PACE*time-origin.v(c.x(),c.z())>-73;
    }
}
