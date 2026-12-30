package cn.crownatlas;

import static java.lang.Math.*;

/** Short-lived formation for one visible, unescorted opponent. Coordinates
 * are horizontal running goals only. Null always leaves the duelist in
 * charge. No terrain, reach, damage or ammunition is decided here. */
final class RoadFlank {
    record Point(double x,double z){
        Point offset(double dx,double dz){return new Point(x+dx,z+dz);}
        double distance(Point b){return hypot(x-b.x,z-b.z);}
    }
    record Orders(Point first,Point bow,Point second){}
    private record Axis(double x,double z){
        static Axis from(Point a,Point b){
            double d=a.distance(b);
            return d<.1?null:new Axis((b.x-a.x)/d,(b.z-a.z)/d);
        }
        Point at(Point o,double forward,double side){
            return o.offset(x*forward-z*side,z*forward+x*side);
        }
        double side(Point o,Point p){return x*(p.z-o.z)-z*(p.x-o.x);}
        double forward(Point o,Point p){return x*(p.x-o.x)+z*(p.z-o.z);}
    }
    private static final Orders NONE=new Orders(null,null,null);
    private long last=-1,formed=-1;
    private boolean firstLeads,screening;
    private long braced;
    private int side;
    private Axis line;
    private Point screen;

    void reset(){
        formed=last=-1;
        line=null;screen=null;
    }

    private void pair(long now,Point player,Point first,Point second){
        firstLeads=first.distance(player)<=second.distance(player);
        var lead=firstLeads?first:second;
        var rear=firstLeads?second:first;
        // Pick shoulders once. Turning the camera or crossing a distance
        // tie must not make the two men run through one another.
        line=Axis.from(player,new Point((first.x+second.x)/2,(first.z+second.z)/2));
        if(line==null)return;
        side=line.side(player,lead)>=line.side(player,rear)?1:-1;
        // Give ground towards the second swordsman rather than offering
        // two successive duels. Never retreat behind the other man's post.
        double depth=min(10.5,min(rear.distance(player)-2,lead.distance(player)+4.35));
        screen=line.at(player,depth,3.8*side);
        screening=depth>lead.distance(player)&&lead.distance(player)>2.5;
        braced=-1;
        formed=now;
    }

    /** Only pass men who independently see this player. No ally can confer
     * sight on a man behind a wall. A brief screen buys the other blade time
     * to take the opposite shoulder. It is fixed in the world, not tethered
     * to a retreating player. */
    Orders plan(long now,Point player,Point first,Point bow,Point second,boolean blocking){
        if(now<0||player==null||first==null&&second==null){reset();return NONE;}
        if(now<=last)return NONE;
        if(now!=last+1||first==null||second==null)formed=-1;
        last=now;
        Point aim=bow==null?null:reposition(player,bow,first,second);
        if(first==null||second==null)return aim==null?NONE:new Orders(null,aim,null);
        if(formed<0)pair(now,player,first,second);
        long age=now-formed;
        if(formed<0||age<4||age>=64)return aim==null?NONE:new Orders(null,aim,null);
        var lead=firstLeads?first:second;
        var rear=firstLeads?second:first;
        double near=lead.distance(player),far=rear.distance(player);
        // Meet a rush normally. Do not wait for a distant comrade forever
        // and do not let a retreat drag the screen down the road.
        if(age>=44||near<=2.5||near>10||far<=5.5||player.distance(screen)>12)screening=false;
        Point hold=screening?screen:null;
        if(blocking)braced=now;
        Point wide=null;
        if(far>2.5&&far<19&&near<11){
            // If the player braces, aim farther around the shield. A
            // duelist still chooses his own approach once within reach.
            // Briefly commit to the chosen side even when the shield drops.
            boolean around=braced>=0&&now-braced<10;
            double across=around?2.35:1.8;
            wide=line.at(player,around?-1.5:-.45,-side*across);
        }
        return firstLeads?new Orders(hold,aim,wide):new Orders(wide,aim,hold);
    }

    /** Project a comrade into the shooting lane. This is a reason to move,
     * never permission to shoot. The actual bow checks the entire arc and
     * all bystanders again, even when this estimate is clear. */
    private static double clearance(Point player,Point bow,Point man){
        if(man==null)return 100;
        Axis lane=Axis.from(player,bow);
        if(lane==null)return 100;
        double f=lane.forward(player,man);
        return f>.12&&f<player.distance(bow)+.2?abs(lane.side(player,man)):100;
    }
    private static double space(Point player,Point bow,Point first,Point second){
        return min(clearance(player,bow,first),clearance(player,bow,second));
    }
    static Point reposition(Point player,Point bow,Point first,Point second){
        double range=player.distance(bow);
        if(range<5||range>15.9)return null;
        double current=space(player,bow,first,second);
        if(current>=1.16)return null;
        var lane=Axis.from(player,bow);
        var a=lane.at(bow,0,2.35);
        var b=lane.at(bow,0,-2.35);
        double left=space(player,a,first,second),right=space(player,b,first,second);
        if(max(left,right)<current+.12)return null;
        return left>=right?a:b;
    }

    // An attacking step may start with the wind-up, never during the
    // committed final five ticks, even for a ten-tick counter.
    static boolean stepIn(int age,double distance){
        return age>=0&&age<4&&distance>1.34&&distance<=2.75;
    }
    static boolean press(double distance,boolean facingShield){
        return !facingShield&&distance>1.32&&distance<=2.5;
    }
}
