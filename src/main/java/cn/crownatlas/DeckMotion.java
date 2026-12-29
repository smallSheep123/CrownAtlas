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
    private float heading;
    private double bowLead;
    private double ux,uz,leadX,leadZ;
    private boolean connected;
    private int packets,peak;
    void reset(double x,double z,float yaw){
        this.x=goalX=x;this.z=goalZ=z;this.yaw=yaw;
        packets=0;connected=true;
        ux=uz=leadX=leadZ=bowLead=0;heading=yaw;
    }
    void accept(double x,double z){
        if(!Double.isFinite(x)||!Double.isFinite(z))return;
        double dx=x-goalX,dz=z-goalZ;
        if(dx*dx+dz*dz>2.56)connected=false;
        double run=hypot(dx,dz);
        if(run>1e-4){ux=dx/run;uz=dz/run;}
        goalX=x;goalZ=z;
        peak=max(peak,++packets);
    }
    double x(){return x;}
    double z(){return z;}
    float yaw(){return yaw;}
    int peak(){return peak;}
    boolean advance(float targetYaw){return advance(targetYaw,0);}
    boolean advance(float targetYaw,double speed){
        // Give the physical deck a bounded lead during continuous cruising. A
        // stationary, docked or newly attached vessel has no forecast.
        if(packets>0||speed==0){
            double cruise=max(0,min(1,(abs(speed)-.17)/.13));
            double run=min(1,abs(speed)*2.0)*cruise;
            double turn=IEEEremainder((double)targetYaw-heading,360)/max(1,packets);
            heading=targetYaw;
            bowLead=cruise*max(-1.7,min(1.7,turn*2));
            double a=toRadians(bowLead*.75),c=cos(a),s=sin(a);
            double ax=(ux*c-uz*s)*run-leadX,az=(ux*s+uz*c)*run-leadZ;
            double blend=min(1,.12/max(.001,hypot(ax,az)));
            leadX+=ax*blend;
            leadZ+=az*blend;
        }
        double dx=goalX+leadX-x,dz=goalZ+leadZ-z;
        double distance=hypot(dx,dz);
        float aim=(float)(targetYaw+bowLead);
        double angle=IEEEremainder((double)aim-yaw,360);
        // An actual discontinuity or a changed entity starts a new frame.
        // It is not a warrant to relocate a person on the previous deck.
        if(!connected||distance>16||abs(angle)>80){
            reset(goalX,goalZ,targetYaw);
            return false;
        }
        packets=0;
        double step=distance<=STRIDE?1:STRIDE/distance;
        if(abs(angle)>TURN)step=min(step,TURN/abs(angle));
        if(step==1){x=goalX+leadX;z=goalZ+leadZ;yaw=aim;}
        else{
            x+=dx*step;z+=dz*step;yaw+=(float)(angle*step);
        }
        return true;
    }
}
