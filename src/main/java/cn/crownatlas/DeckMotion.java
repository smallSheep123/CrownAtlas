package cn.crownatlas;

import static java.lang.Math.*;

/** Interpolation for the walkable deck. The network may deliver many ordinary
 * half-metre packets in one client tick. Bound the movement per player tick,
 * checking continuity against the previous packet, not the rendered position. */
final class DeckMotion {
    static final double STRIDE=.82;
    private static final double TURN=2.0;
    private double x,z,goalX,goalZ;
    private float yaw;
    private boolean connected;
    private int packets,peak;
    void reset(double x,double z,float yaw){
        this.x=goalX=x;this.z=goalZ=z;this.yaw=yaw;
        packets=0;connected=true;
    }
    void accept(double x,double z){
        if(!Double.isFinite(x)||!Double.isFinite(z))return;
        double dx=x-goalX,dz=z-goalZ;
        if(dx*dx+dz*dz>2.56)connected=false;
        goalX=x;goalZ=z;
        peak=max(peak,++packets);
    }
    double x(){return x;}
    double z(){return z;}
    float yaw(){return yaw;}
    int peak(){return peak;}
    boolean advance(float targetYaw){
        double dx=goalX-x,dz=goalZ-z;
        double distance=hypot(dx,dz);
        double angle=IEEEremainder((double)targetYaw-yaw,360);
        // An actual discontinuity or a changed entity starts a new frame.
        // It is not a warrant to relocate a person on the previous deck.
        if(!connected||distance>16||abs(angle)>80){
            reset(goalX,goalZ,targetYaw);
            return false;
        }
        packets=0;
        double step=distance<=STRIDE?1:STRIDE/distance;
        if(abs(angle)>TURN)step=min(step,TURN/abs(angle));
        if(step==1){x=goalX;z=goalZ;yaw=targetYaw;}
        else{
            x+=dx*step;z+=dz*step;yaw+=(float)(angle*step);
        }
        return true;
    }
}
