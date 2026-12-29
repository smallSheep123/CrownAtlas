package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.WaysidePlan.Kind;

/**
 * The outdoor part of a roadside plot in its entrance frame. Negative Z is
 * the back wall. The public spur is not generally perpendicular to the door.
 * Keep this class usable by a headless route survey.
 */
final class VergePlan {
    enum Yard { INN, WORK, SHRINE, RUIN, GRAVE, GUARD, CAMP }
    final Place site;
    final int a,b,gate,half;
    final Kind kind;
    final Yard yard;
    final double slope;
    final boolean old;
    VergePlan(Place v){
        site=v;kind=WaysidePlan.kind(v);
        gate=WaysidePlan.entrance(v);
        a=DX[v.turn()];b=DZ[v.turn()];
        int dx=v.footX()-v.x(),dz=v.footZ()-v.z();
        int forward=dz*a-dx*b;
        slope=forward<=0?0:(dx*a+dz*b)/(double)forward;
        half=switch(kind){
            case ARCADE,ABBEY,FORT->1;
            case ORIGINAL->switch(v.kind()){
                case 2,5,6->1;case 10,11,12,13->3;default->2;
            };
            default->2;
        };
        yard=switch(kind){
            case POST->Yard.INN;
            case CHAPEL->Yard.SHRINE;
            case SAWMILL->Yard.WORK;
            case FORT,ABBEY,RUINS,ARCADE->Yard.RUIN;
            case CAIRN,WELL,FLOOD,CRYPT->Yard.GRAVE;
            case TOLL->Yard.GUARD;
            case CAMP->Yard.CAMP;
            case ORIGINAL->switch(v.kind()){
                case 1,2,7,8->Yard.RUIN;
                case 3,4,11->Yard.INN;
                case 6,9,10->Yard.WORK;
                case 5->Yard.CAMP;
                default->Yard.GUARD;
            };
        };
        old=yard==Yard.RUIN||yard==Yard.GRAVE;
    }
    int worldX(int x,int z){return site.x()+a*x-b*z;}
    int worldZ(int x,int z){return site.z()+a*z+b*x;}
    // The outside curve of the turn sweeps across the end of the original
    // driveway. Its inside cuts the corner before joining the surveyed spur.
    double lane(int x,int z){
        if(z<11)return 100;
        int turn=switch(kind){
            case CAIRN,FLOOD,WELL -> 20;
            case ORIGINAL -> site.kind()==7||site.kind()==8?20:18;
            default -> 18;
        };
        double end=turn*slope,run=end-gate;
        double dx=abs(x-gate),along=abs(run)<.25?0:max(0,min(1,(x-gate)/run));
        double arc=turn-(turn==20?1:2)*(1-along)*(1-.75*along);
        double across=abs(x-gate-run*along);
        double bend=hypot(across,z-arc);
        double atGate=hypot(dx,max(0,z-turn));
        double nearSpur=hypot(x-z*slope,max(0,15-z));
        return min(min(atGate,bend),nearSpur);
    }
    // A half level is one slab above the top face of the base block.
    // Approach the natural crossfall early enough to turn at the junction.
    static int grade(int start,int finish,int from,int to,int z){
        int run=max(1,to-from),delta=finish-start;
        int steps=max(abs(delta),run-min(3,run/3));
        return start+(int)round(delta*min(z-from,steps)/(double)steps);
    }
    /** Reserve all footprints including roof projections, windows, ways into
     * a cellar, secondary drives and the turning area in front of each gate. */
    boolean open(int x,int z){
        int u=abs(x),edge=max(u,abs(z));
        if(edge>23||abs(x-gate)<=half&&z>=5&&z<=18)return false;
        return switch(kind){
            case POST -> (u>=10||z>=5||z< -13)
                    &&!(x>=-14&&x<=-4&&z>=5&&z<=13)
                    &&!(x>=4&&x<=13&&z>=6&&z<=10);
            case CHAPEL -> (z>=5||x< -11||x>6||z< -10&&u>4||z< -14)
                    &&!(x>=8&&x<=14&&z>=-8&&z<=9);
            case SAWMILL -> (x< -7||x>15||z>=6||z< -12)
                    &&!(x>=-14&&x<=-4&&z>=2&&z<=11);
            case ABBEY -> (edge>=15||x< -6&&z> -6&&z<4||x>=12&&z>=0||z>=10&&x<0&&x> -10)
                    &&abs(x-1)+abs(z+14)>3;
            case ARCADE -> edge>=18||z>=14||z<=-14;
            case FORT -> edge>=18||z>=15;
            case RUINS -> edge>=15;
            case TOLL -> edge>=16;
            case CAMP -> edge>=15;
            case CRYPT -> edge>=16;
            case WELL,FLOOD,CAIRN -> edge>=19;
            case ORIGINAL -> switch(site.kind()){
                case 0 -> edge>=16||z>=13;
                case 1 -> edge>=17||z>=14;
                case 2 -> edge>=16;
                case 3 -> edge>=17;
                case 4 -> edge>=18||z>=15||z<=-14;
                case 5 -> edge>=16||z>=12;
                case 6 -> edge>=15||z>=14;
                case 7 -> z>=19||(z<=-7||z>=13)&&abs(x-9)>2&&abs(x+16)>2;
                case 8 -> z>=19||(edge>=17||z>=11||x>=15)&&!(z>=7&&abs(x+11)<=2);
                case 9 -> edge>=17||z<=-12||z>=12;
                case 13 -> edge>=18||z>=14&&u>6&&abs(x+12)>3;
                default -> edge>=18||z>=14&&u>6;
            };
        };
    }
    /** Secondary foot wear. A guest must cross the grass between the
     * trough and shelter, a visiting herbalist reaches the drying table. */
    boolean service(int x,int z){
        return switch(kind){
            case POST -> x>2&&x<12&&z>=11&&z<=12||x<=-3&&x>=-5&&z>=7&&z<=10;
            case CHAPEL -> z>=9&&z<=10&&x>2&&x<=11||x==11&&z==9;
            case SAWMILL -> abs(x)>=3&&abs(x)<=9&&z>=6&&z<=7;
            case ABBEY -> z==-5&&x<=-6&&x>=-10||x==-10&&z<=-5&&z>=-6;
            default -> false;
        };
    }
}
