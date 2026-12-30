package cn.crownatlas;

import cn.crownatlas.combat.Duelist.*;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/** Pure JDK17. Verify decisions separately from damage and vanilla armour.
 * A swing is a delivery opportunity; physical contact is checked in the world. */
public final class RoadMeleeCheck {
    private static final UUID ONE=new UUID(1,1),TWO=new UUID(1,2);
    private static int rounds,guards,blocked,missed,delivery,swings,maxWait,checked;
    private static void check(boolean ok,String reason){checked++;if(!ok)throw new AssertionError(reason);}
    private static Sight sight(UUID who,Pose pose,long motion){
        return new Sight(new Cue(who,pose,motion),1.86,true,EnumSet.allOf(Way.class));
    }
    private static RoadMelee actor(int slot){return new RoadMelee(slot,new RoadReserve(ONE,slot));}
    private static void duel(int first,int second,boolean shieldA,boolean shieldB){
        var a=actor(first);var b=actor(second);
        int hits=0,ga=-1,gb=-1,wa=-1,wb=-1,ta=0,tb=0;
        for(int tick=0;tick<680;tick++){
            var left=sight(TWO,b.pose(),b.motion());
            var right=sight(ONE,a.pose(),a.motion());
            var act=a.tick(tick,left,shieldA);
            var reply=b.tick(tick,right,shieldB);
            if(act.pose()==Pose.GUARD){
                check(shieldA,"bare guard");if(ga<0){ga=tick;guards++;}
            }else ga=-1;
            if(reply.pose()==Pose.GUARD){
                check(shieldB,"bare reply");if(gb<0){gb=tick;guards++;}
            }else gb=-1;
            if(act.pose()==Pose.WINDUP&&wa<0)wa=tick;
            if(reply.pose()==Pose.WINDUP&&wb<0)wb=tick;
            if(act.swing()){
                check(wa>=0&&tick-wa>=10&&tick-wa<=16&&act.locked(),"telegraph");
                wa=-1;swings++;ta++;
                if(gb>=0&&tick-gb>=5)blocked++;
                else {hits++;delivery++;if(hits==1)maxWait=Math.max(maxWait,tick);}
            }
            if(reply.swing()){
                check(wb>=0&&tick-wb>=10&&tick-wb<=16&&reply.locked(),"reply timing");
                wb=-1;swings++;tb++;
                if(ga>=0&&tick-ga>=5)blocked++;
                else {hits++;delivery++;if(hits==1)maxWait=Math.max(maxWait,tick);}
            }
            check(!a.tick(tick,left,shieldA).swing(),"double swing");
            check(!b.tick(tick,right,shieldB).swing(),"double reply");
        }
        check(ta>2&&tb>2&&hits>3,"deadlock "+first+"/"+second+" "+ta+","+tb+" hits="+hits);
        rounds++;
    }
    private static void interrupt(int slot,int kind){
        var m=actor(slot);
        int start=0;
        Sight target=sight(TWO,Pose.OPEN,0);
        while(start<50){
            m.tick(start,target,true);
            if(m.untilHit(start)==1)break;
            start++;
        }
        check(start<50,"no windup");
        if(kind==0)target=null;
        if(kind==1)target=sight(ONE,Pose.OPEN,0);
        if(kind==2)start+=200;
        if(kind==3)target=new Sight(target.cue(),23,true,Set.of());
        for(int t=start+1;t<=start+6;t++)check(!m.tick(t,target,true).swing(),"stale cut");
        check(m.effort.points()==100,"aborted cut debited");
        missed++;
    }
    private static void pressure(){
        for(int slot=0;slot<6;slot++){
            var fighter=actor(slot);
            int cuts=0,retreats=0;
            for(int t=0;t<400;t++){
                var aim=sight(TWO,Pose.OPEN,0);
                var step=fighter.tick(t,aim,false);
                int left=fighter.effort.points();
                if(step.swing()){
                    cuts++;
                    if(cuts==1)check(left==80,"first cut");
                    check(!fighter.effort.commit(false)&&left==fighter.effort.points(),"second debit");
                }else if(step.intent()==Intent.RETREAT){
                    retreats++;
                    check(left<20,"unnecessary retreat");
                }else if(cuts==0)check(left==100,"windup charged");
            }
            check(cuts>6&&retreats>0,"did not tire and return");
            if(slot==3)System.out.printf("PRESSURE ticks=400 cuts=%d retreatTicks=%d remaining=%d%n",
                    cuts,retreats,fighter.effort.points());
        }
        var guard=actor(2);
        for(int t=0;t<=12;t++)guard.tick(t,sight(TWO,Pose.WINDUP,0),true);
        check(guard.pose()==Pose.GUARD&&guard.effort.points()==100,"empty defence charged");
        check(guard.effort.shield(12,TWO,10)==10&&guard.effort.points()==92,"actual shield hit");
    }
    private static void direction(){
        var m=actor(1);
        var p=new Sight(new Cue(TWO,Pose.GUARD,0),2,true,Set.of(Way.RIGHT));
        for(int t=0;t<=12;t++)m.tick(t,p,true);
        check(m.tick(13,p,true).intent()==Intent.RIGHT,"blocked left");
        var wall=new Sight(p.cue(),2,true,Set.of());
        check(m.tick(14,wall,true).intent()==Intent.WAIT,"blocked street");
        check(m.tick(15,new Sight(p.cue(),9,true,Set.of(Way.FORWARD)),true).intent()==Intent.CLOSE,"approach");
        check(m.tick(16,new Sight(p.cue(),1,false,Set.of()),true).intent()==Intent.FACE,"behind");
        for(int y=-360;y<360;y++){
            double a=Math.toRadians(y),x=-Math.sin(a),z=Math.cos(a);
            check(RoadMelee.inArc(x,z,y,.64),"front");
            check(!RoadMelee.inArc(-x,-z,y,.64),"behind");
            check(!RoadMelee.inArc(z,-x,y,.64),"side");
        }
    }
    private static Sight at(double d,Pose pose,boolean forward){
        return new Sight(new Cue(TWO,pose,0),d,true,forward?Set.of(Way.FORWARD):Set.of());
    }
    private static void approach(){
        int starts=0;
        for(int slot:new int[]{3,5}){
            for(Pose cue:new Pose[]{Pose.OPEN,Pose.RECOVERY}){
                var man=actor(slot);
                int began=-1,end=-1,steps=0;
                for(int t=0;t<40;t++){
                    var act=man.tick(t,at(3.1,cue,true),false,true);
                    if(act.pose()==Pose.WINDUP&&began<0){
                        began=t;
                        check(t>=3&&t<=7,"reaction bypassed");
                        check(man.untilHit(t)>=10,"hidden step");
                        starts++;
                    }
                    if(act.swing()){
                        check(act.locked()&&man.effort.points()==80,"unpaid step");
                        end=t;break;
                    }
                    if(began<0)continue;
                    check(man.effort.points()==100,"premature bill");
                    check(!man.needsForward(t,1.25)&&man.needsForward(t,1.88)==(man.untilHit(t)>RoadMelee.LOCK),
                            "footing must stop at contact or lock");
                    if(man.untilHit(t)>RoadMelee.LOCK){
                        check(!act.locked()&&act.intent()==Intent.CLOSE,"standing outside reach");
                        steps++;
                    }else check(act.locked()&&act.intent()==Intent.WAIT,"tracking through lock");
                }
                check(began>=0&&end-began>=10&&end-began<=16&&steps==end-began-RoadMelee.LOCK,
                        "missing opening step");
            }
            for(int kind=0;kind<6;kind++){
                var man=actor(slot);
                for(int t=0;t<40;t++){
                    var target=at(kind==0?3.9:3.1,kind==1?Pose.GUARD:Pose.OPEN,kind!=2);
                    if(kind==3)target=new Sight(target.cue(),3.1,false,target.ways());
                    var action=man.tick(t,target,kind==4,kind!=5);
                    check(action.pose()==Pose.OPEN&&!action.swing(),"illegal start "+kind);
                }
            }
            for(int kind=0;kind<7;kind++){
                var man=actor(slot);
                int t=0;
                while(t<20&&man.tick(t++,at(3.1,Pose.OPEN,true),false,true).pose()!=Pose.WINDUP){}
                check(t<20,"no preparation");
                int until=man.untilHit(t);
                for(int n=t;n<=t+until;n++){
                    Sight seen=switch(kind){
                        case 0 -> null;
                        case 1 -> sight(ONE,Pose.OPEN,0);
                        case 2 -> at(3.1,Pose.OPEN,true);
                        case 3 -> at(3.1,Pose.OPEN,false);
                        case 4 -> at(4.9,Pose.OPEN,true);
                        case 5 -> at(1.1,Pose.OPEN,true);
                        default -> at(3.1,Pose.OPEN,true);
                    };
                    var action=man.tick(n+(kind==6?100:0),seen,false,kind!=2);
                    if(kind<3||kind==6)check(!action.swing()&&man.effort.points()==100,"stale lunge "+kind);
                    else check(action.intent()!=Intent.CLOSE,"unsafe advance "+kind);
                    if(kind==2)check(!man.needsForward(n,1.88),"companion inherited the solo step");
                }
            }
        }
        check(RoadMelee.REACH==2.12&&RoadMelee.LOCK==5,"changed hit distance or lock");
        System.out.println("ROAD_APPROACH_OK openings="+starts+" blockedStarts=12 interruptions=14");
    }
    public static void main(String... args){
        for(int a=0;a<3;a++)for(int b=3;b<6;b++)for(int mask=0;mask<4;mask++)
            duel(a,b,(mask&1)!=0,(mask&2)!=0);
        for(int slot=0;slot<6;slot++)for(int kind=0;kind<4;kind++)interrupt(slot,kind);
        direction();
        pressure();
        approach();
        check(swings==delivery+blocked&&blocked>0&&guards>=blocked&&maxWait<150,"guard did not resolve");
        System.out.println("ROAD_MELEE_OK duels="+rounds+" swings="+swings+" primedBlocks="+blocked+
                " clear="+delivery+" cancelled="+missed+" longestOpening="+maxWait+" checks="+checked);
    }
}
