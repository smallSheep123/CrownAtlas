package cn.crownatlas;

import static java.lang.Math.*;

/** Flat-road estimate only. Real collision boxes and slopes are checked by
 * the Forge survey. Walkers turn at 32 deg/t and retain ground friction. */
public final class RoadPassingCheck {
    private record Pass(double minGap,double peak,double side,int actions){}
    private static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static Pass travel(boolean old,double npc,double player,double lateral,int phase,int lag){
        double x=0,z=0,vx=npc,vz=0,yaw=0,turn=0,goal=0;
        double gap=100,peak=0,cross=100;
        int action=0,trigger=0;
        double[] xs=new double[150],zs=new double[150];
        for(int t=0;t<110;t++){
            double px=15-player*t;
            if((t+phase)%5==0&&action==0){
                int sign=old?(px-x<2.35?1:0):RoadPassing.choose(px-x,lateral,player);
                if(sign!=0){
                    turn=x;goal=copySign(1.35,sign);
                    action=1;trigger++;
                }
            }
            if(action==1&&hypot(turn-x,goal-z)<sqrt(.18))action=2;
            if(action==2&&hypot(turn+2.9-x,goal-z)<sqrt(.18))action=3;
            double wanted=switch(action){
                case 1->atan2(goal-z,turn-x);
                case 2->atan2(goal-z,turn+2.9-x);
                default->atan2(-z,4);
            };
            yaw+=max(toRadians(-32),min(toRadians(32),wanted-yaw));
            xs[t]=x;zs[t]=z;
            double dx=abs(px-xs[max(0,t-lag)]),dz=abs(lateral-zs[max(0,t-lag)]);
            gap=min(gap,max(dx,dz)-.60);
            if(dx<=.6)cross=min(cross,dz);
            vx=.546*vx+.454*npc*cos(yaw);
            vz=.546*vz+.454*npc*sin(yaw);
            x+=vx;z+=vz;peak=max(peak,abs(z));
        }
        return new Pass(gap,peak,cross,trigger);
    }
    // Match both shoulder occupancy and the ordering used by the ground scan.
    private static int available(int passing,boolean clearPlus,boolean clearMinus){
        int first=passing<0?-1:1;
        for(int n=0;n<RoadPassing.sides(passing);n++){
            int sign=n==0?first:-first;
            if(sign==1?clearPlus:clearMinus)return sign;
        }
        return 0;
    }
    private static void blockedShoulder(){
        int cases=0;
        for(int code=-2;code<=2;code++)for(int mask=0;mask<4;mask++){
            boolean plus=(mask&1)!=0,minus=(mask&2)!=0;
            int expected=switch(code){
                case -2 -> minus?-1:0;
                case -1 -> minus?-1:plus?1:0;
                case 0,1 -> plus?1:minus?-1:0;
                case 2 -> plus?1:0;
                default -> throw new AssertionError();
            };
            require(available(code,plus,minus)==expected,"blocked shoulder "+code+" mask="+mask);
            cases++;
        }
        System.out.println("PASSING shoulders="+cases+" neutral=both near=both offset=farOnly");
    }
    public static void main(String[] args){
        blockedShoulder();
        require(RoadPassing.choose(3,0,0)==0&&RoadPassing.choose(3,0,-.4)==0,"sidestepped bystander");
        require(RoadPassing.choose(3,.91,.2)==0&&RoadPassing.choose(-1,0,.2)==0,"left walking lane");
        require(RoadPassing.choose(4,.32,.2)==-2&&RoadPassing.choose(4,-.32,.2)==2,"wrong shoulder");
        for(double speed:new double[]{.215859,.281}){
            int n=0,was=0;
            double peak=0,gap=100,side=100;
            for(double rate:new double[]{.059,.075,.086})for(int phase=0;phase<5;phase++)
                for(int lag=0;lag<=4;lag++)for(double offset:new double[]{-.8,-.45,-.22,0,.22,.45,.80}){
                    var old=travel(true,rate,speed,offset,phase,lag);
                    var now=travel(false,rate,speed,offset,phase,lag);
                    n++;if(old.minGap<0)was++;
                    require(now.actions==1&&now.peak<1.7,"excess detour "+now);
                    require(now.minGap>=0&&now.side>=.6&&now.side<3,"collision "+now+" "+speed+" "+phase+" "+lag);
                    peak=max(peak,now.peak);gap=min(gap,now.minGap);side=min(side,now.side);
                }
            System.out.println("PASSING estimate speed="+speed+" checks="+n+" oldOverlap="+was+" gap="+gap+" side="+side+" peak="+peak);
        }
    }
}
