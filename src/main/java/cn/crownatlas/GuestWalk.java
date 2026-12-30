package cn.crownatlas;

import static java.lang.Math.*;

/** One through passenger on a working berth. Only metres in the ship or
 * gangway frame. A booked destination never grants any player privileges. */
final class GuestWalk {
    enum Phase { BOARD, DECK, LEAVE, MISSED, LANDED, END }
    static final double STEP=.09375;
    private static final double PIER=12.75;
    private final WatchDeck.Feet feet=new WatchDeck.Feet(-PIER,1);
    private final WatchDeck lane=new WatchDeck(feet);
    private Phase phase=Phase.BOARD;
    private int linger,age;
    private int exitLane=-1;
    void berth(int arrival){exitLane=(arrival&1)==0?1:-1;}
    private boolean turningBack;
    void withdraw(){
        if(phase==Phase.BOARD)phase=Phase.MISSED;
        if(phase==Phase.DECK)turningBack=true;
    }
    boolean walking;
    double yaw= -90,pitch;
    double u(){return feet.u;}
    double v(){return feet.v;}
    double y(){
        return height(u());
    }
    static double height(double u){
        // The front edge of the 0.60 m footprint reaches each half step first.
        double toe=abs(u)-.30;
        return toe>=11.5?66:toe>=11?66.5:67;
    }
    int searches(){return lane.searches;}
    Phase phase(){return phase;}
    static GuestWalk embark(double u,double v){
        return onRamp(Phase.BOARD,u,v);
    }
    static GuestWalk onRamp(Phase stage,double u,double v){
        var path=new GuestWalk();
        path.phase=stage;path.feet.u=u;path.feet.v=v;
        path.yaw=stage==Phase.MISSED?90:-90;
        return path;
    }
    boolean aboard(){return phase==Phase.DECK||phase==Phase.BOARD&&u()>=-4.0||
            phase==Phase.LEAVE&&u()<=4;}
    boolean outbound(){return phase==Phase.LEAVE||phase==Phase.LANDED;}
    boolean ended(){return phase==Phase.END;}
    // The open gate is centred five metres from the hull centre.
    // Transfer only when the entire body is clear on the dock side.
    boolean beyondGate(int origin){
        return (origin==6||origin==4)&&(phase==Phase.LEAVE||phase==Phase.LANDED)&&u()>=5.5||
                (origin==7||origin==5)&&phase==Phase.MISSED&&u()<=-5.5;
    }
    void clear(){lane.clear();}
    void avoid(double u,double v){lane.avoid(u,v);}
    private ShipWatch.Alarm alarm;
    private int mirror;
    void lookOut(ShipWatch.Alarm alarm,int mirror){
        this.alarm=alarm;this.mirror=mirror;
        if(alarm.aboard)avoid(mirror*alarm.u,alarm.v);
    }
    boolean sheltered(){return phase==Phase.DECK&&alarm!=null&&alarm.side!=0;}
    boolean room(){return lane.free(feet,u(),v());}
    /** Only an actual berth crossing, never merely the intended route, can
     * produce a seat. A reload restores a safe spot within the two aisles. */
    int seat(){
        if(!aboard())return 0;
        int col=(int)round(max(-3,min(3,u()))*16)+64;
        int row=(int)round(max(-.5,v())*16)+32;
        return col|(row<<8);
    }
    static GuestWalk fromSeat(int code){
        int col=(code&255)-64,row=(code>>>8)-32;
        if(abs(col)>48||row< -8||row>136||abs(col)<19&&abs(row-80)<19||
                row>125&&abs(col)>32)return null;
        var g=new GuestWalk();
        g.feet.u=col/16.;g.feet.v=row/16.;g.phase=Phase.DECK;
        return g;
    }
    private void approach(double target){
        double x=target-u(),z=phase==Phase.LEAVE?exitLane-v():phase==Phase.BOARD?1-v():0;
        double stride=min(1,STEP/hypot(x,z));
        double next=u()+x*stride,b=v()+z*stride;
        if(lane.free(feet,next,b)){feet.u=next;feet.v=b;}
    }
    /** here/there mean physically secured at origin/destination. A closed
     * gate is never treated as a walking surface. */
    void tick(boolean here,boolean there,boolean departing,boolean gate,
              boolean reserve,boolean busy,boolean wet,boolean nearLand,int flank){
        age++;
        walking=false;
        double x=u(),z=v();
        if(phase==Phase.BOARD&&!here&&!aboard()){
            // A cast while the plank is blocked is not a reason to follow
            // a departing ship. Stay in the departure harbour frame.
            phase=u()<=-5.5?Phase.MISSED:Phase.END;
        }
        if(departing&&phase!=Phase.MISSED&&phase!=Phase.LANDED&&!(phase==Phase.LEAVE&&u()>=5.5))
            phase=Phase.END;
        if(busy||ended())return;
        switch(phase){
            case BOARD -> {
                // Wait on the pier if a player can already cast off. Commit
                // to the crossing only with a clear door and room to walk.
                if(!gate&&!aboard()||reserve&&u()>=-6.18&&u()<=-6)return;
                approach(-3);
                if(u()==-3)phase=Phase.DECK;
            }
            case DECK -> {
                if(turningBack){
                    if(!here)phase=Phase.END;
                    else if(gate&&feet.close(-3,1))phase=Phase.MISSED;
                    else lane.move(0,-3,1);
                }else if(there||nearLand){
                    // Stand to one side of the passenger lane for docking.
                    if(there&&gate&&feet.close(3,.5*exitLane))phase=Phase.LEAVE;
                    else lane.move(0,there?3:1.75,.5*exitLane);
                }else if(sheltered()){
                    lane.move(0,-mirror*alarm.side*2.75,6.5);
                    yaw=mirror*alarm.bearing(mirror*u(),v());
                    pitch=10;
                }else{
                    int watch=age%1170;
                    double rail=flank>0?1.75:3;
                    double spot=flank>0?3.5:wet?4:watch<370?4.5:watch<830?5.25:3.75;
                    lane.move(0,rail,spot);
                    yaw=-78+sin(age*.023)*16+sin(age*.007)*21;
                    pitch=wet?7:1+sin(age*.017)*5;
                }
            }
            case LEAVE -> {
                if(!gate&&u()<=5.5)return;
                approach(u()<4.15?4.15:PIER);
                if(u()==PIER)phase=Phase.LANDED;
            }
            case MISSED -> {
                approach(-PIER);
                if(u()==-PIER&&++linger>=340)phase=Phase.END;
            }
            case LANDED -> {
                yaw=130+sin(age*.011)*21;
                if(++linger>=500)phase=Phase.END;
            }
            case END -> {}
        }
        walking=abs(u()-x)+abs(v()-z)>.0001;
        if(walking){
            yaw=toDegrees(atan2(x-u(),v()-z));pitch=4;
        }else if(phase==Phase.DECK&&(nearLand||there)){yaw=-91;pitch=5;}
    }
}
