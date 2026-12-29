package cn.crownatlas;

import static java.lang.Math.*;

/** One voluntary deck bout. Local metres only. Never owns health, score,
 * inventory, the clock, the ship's motion or the player's position. */
final class DeckSpar {
    enum Action { GUARD, STEP, RAISE, WINDUP, HIT, EVADE, PARRY, OPENING }
    final SparFloor floor=new SparFloor();
    final long start;
    int windup,counter;
    float yaw;
    private double prevX,prevZ,lockX,lockZ;
    private int rest=18,stable,sidestep,side=1,lastScore,lastBlock,reply;
    DeckSpar(long start){this.start=start;}
    boolean place(double px,double pz){
        if(!floor.place())return false;
        prevX=px;prevZ=pz;
        yaw=bearing(px-floor.x,pz-floor.z);
        return true;
    }
    private static float bearing(double x,double z){return (float)toDegrees(atan2(-x,z));}
    private boolean turn(double x,double z){
        float angle=bearing(x-floor.x,z-floor.z);
        float diff=(angle-yaw+540)%360-180;
        yaw=(yaw+max(-17,min(17,diff))+540)%360-180;
        return abs(diff)<22;
    }
    private void resetStep(int ticks,int arc){
        stable=reply=0;
        rest=ticks;
        sidestep=arc;
        side=-side;
    }
    private boolean circle(double distance){
        double radius=max(-1,min(1,(distance-1.9)*2));
        if(floor.shift(side,radius))return true;
        if(floor.shift(-side,radius)){side=-side;return true;}
        return false;
    }
    Action play(double x,double z,boolean visible,boolean parry,int score,int blocked,int raised,int opening){
        double dx=x-floor.x,dz=z-floor.z,d=hypot(dx,dz);
        double pressure=((prevX-x)*dx+(prevZ-z)*dz)/max(.01,d);
        prevX=x;prevZ=z;
        boolean clear=visible&&floor.open(x,z);
        windup=raised;counter=opening;
        if(score>lastScore)resetStep(19,10);
        if(blocked>lastBlock&&windup==0&&counter==0){
            // A reckless early attack offers a quick answer, but cannot
            // shorten the visible warning or cancel recovery by spamming.
            if(reply==0&&rest>=8)sidestep=5;
            reply=22;
        }
        lastScore=score;lastBlock=blocked;
        if(counter>0){
            --counter;
            return counter==0?Action.GUARD:Action.OPENING;
        }
        if(windup>0){
            // Both feet and the direction of the weapon are committed.
            if(--windup>0)return Action.WINDUP;
            if(!clear||d>=2.7||hypot(x-lockX,z-lockZ)>=1.08){
                counter=16;
                resetStep(17,6);
                return Action.EVADE;
            }
            if(parry){
                counter=22;
                resetStep(22,9);
                return Action.PARRY;
            }
            resetStep(15,8);
            return Action.HIT;
        }
        boolean aligned=turn(x,z);
        if(rest>0)rest--;
        if(reply>0)reply--;
        if(!visible||d>7.2){
            stable=0;
            return Action.GUARD;
        }
        if(d<1.28){
            stable=0;
            if(floor.shift(0,-1)||circle(d))return Action.STEP;
            return Action.GUARD;
        }
        if(d>2.43||!clear){
            stable=0;
            return floor.approach()?Action.STEP:Action.GUARD;
        }
        if(rest>0&&sidestep>0){
            sidestep--;
            stable=0;
            if(circle(d))return Action.STEP;
            sidestep=0;
        }
        if(!aligned||rest>0){
            stable=0;
            return Action.GUARD;
        }
        // Plant both feet before raising the sword. Close a rush sooner;
        // do not attack air while the other person is leaving reach.
        if(pressure<-.075&&d>2.0){stable=0;return Action.GUARD;}
        int watch=reply>0||pressure>.065?4:pressure<-.04?12:8;
        if(++stable<watch)return Action.GUARD;
        windup=20-min(score*2,4);
        lockX=x;lockZ=z;
        stable=reply=0;
        return Action.RAISE;
    }
}
