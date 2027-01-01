package cn.crownatlas;

import cn.crownatlas.combat.Duelist.*;
import java.util.Set;
import java.util.UUID;

/** Only reading the approach is new. A counter stays subject to the same lock, stamina and recovery. */
public final class RoadShieldCheck {
    private static final UUID PLAYER=new UUID(5,1), OTHER=new UUID(5,2);
    private static int checks;
    private static void test(boolean condition){checks++;if(!condition)throw new AssertionError("shield "+checks);}
    private static RoadMelee melee(){return new RoadMelee(0,new RoadReserve(OTHER,0));}
    private static Sight view(UUID who,Pose pose,double dist,boolean front,boolean clear){
        return new Sight(new Cue(who,pose,3),dist,front,clear?Set.of(Way.FORWARD):Set.of());
    }
    private static Sight near(){return view(PLAYER,Pose.RECOVERY,1.92,true,true);}
    private static RoadMelee covered(){
        RoadMelee f=melee();
        for(int t=0;t<=8;t++){
            var act=f.tick(t,view(PLAYER,Pose.WINDUP,5.6-.3*t,true,true),true,false,false,true);
            test(!act.swing()&&!act.locked());
            test(t<3?act.pose()==Pose.OPEN:act.pose()==Pose.GUARD&&act.intent()==Intent.CLOSE);
            test(f.effort.points()==100);
        }
        return f;
    }
    private static void decline(int reason){
        RoadMelee f=covered();
        f.caught(8,reason==0?OTHER:PLAYER);
        for(int t=9;t<=18;t++){
            var foe=switch(reason){
                case 1->view(PLAYER,Pose.GUARD,1.7,true,true);
                case 2->view(PLAYER,Pose.RECOVERY,2.4,true,true);
                case 3->view(PLAYER,Pose.RECOVERY,1.8,false,true);
                case 4->null;
                case 5->view(OTHER,Pose.RECOVERY,1.8,true,true);
                default->near();
            };
            var a=f.tick(t,foe,true,false,false,reason!=6);
            test(!a.swing()&&a.intent()!=Intent.COUNTER||reason==5&&t>=12);
            if(reason!=5)test(a.pose()!=Pose.WINDUP);
            test(f.effort.points()==100);
        }
    }
    public static void main(String[] args){
        for(int i=0;i<8;i++){
            var f=melee();
            for(int t=0;t<17;t++){
                var challenge=view(PLAYER,i==0?Pose.OPEN:i==1?Pose.RECOVERY:i==2?Pose.GUARD:Pose.WINDUP,
                        i==3?5.61:4.8,i!=4,i!=5);
                var act=f.tick(t,challenge,i!=6,false,false,i!=7);
                test(act.pose()==Pose.OPEN&&!act.swing()&&act.intent()!=Intent.GUARD);
            }
        }
        for(int i=0;i<7;i++)decline(i);
        var f=covered();
        test(f.effort.shield(8,PLAYER,6f)==6f);
        f.caught(8,PLAYER);
        f.caught(9,PLAYER);
        for(int t=9;t<31;t++){
            var act=f.tick(t,near(),true,false,false,true);
            if(t==9)test(act.pose()==Pose.GUARD);
            if(t==10)test(act.intent()==Intent.CLOSE&&act.pose()==Pose.WINDUP&&f.pressing()&&f.windupTicks()==10);
            if(t>=10&&t<20)test(act.pose()==Pose.WINDUP&&act.locked()==(t>=15));
            test(act.swing()==(t==20));
            test(f.effort.points()==(t<20?92:72));
            test(!f.tick(t,near(),true,false,false,true).swing());
        }
        test(f.effort.save()[2]==2);
        var missed=covered();
        missed.caught(8,PLAYER);
        missed.tick(9,near(),true,false,false,true);
        test(missed.tick(10,near(),true,false,false,true).pose()==Pose.WINDUP&&missed.pressing());
        // A lost target during preparation cancels the cut, even if it reappears at the lock.
        missed.tick(11,null,false,false,false,false);
        for(int t=15;t<=20;t++)test(!missed.tick(t,near(),true,false,false,true).swing());
        var chase=melee();
        var enemy=view(PLAYER,Pose.RECOVERY,2.83,true,true);
        for(int t=0;t<=16;t++){
            var act=chase.tick(t,enemy,true,false,t<6,t<6);
            if(t>=3&&t<11)test(act.intent()==Intent.CLOSE&&chase.pressing()&&chase.windupTicks()==13);
            if(t>=11&&t<16)test(act.locked()&&act.intent()==Intent.WAIT);
            test(act.swing()==(t==16));
        }
        test(chase.effort.points()==80);
        System.out.println("ROAD_SHIELD_OK checks="+checks);
    }
}
