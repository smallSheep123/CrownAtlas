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
    private static void reply(){
        int pairs=0;
        for(int dt=1;dt<=38;dt++){
            var response=new RoadRiposte();
            check(response.leverage(1,TWO,Pose.OPEN,false,true)==1,"free idle resistance");
            check(response.leverage(1,TWO,Pose.WINDUP,true,true)==.52,"front foot");
            check(response.leverage(1,TWO,Pose.WINDUP,false,true)==1,"standing cut braced");
            response.hit(10,TWO,false);
            int now=10+dt;
            for(var pose:Pose.values()){
                check(response.leverage(now,TWO,pose,true,false)==1,"flank or unbalanced");
                check(response.leverage(now,ONE,pose,false,true)==1,"wrong rival");
                double push=response.leverage(now,TWO,pose,false,true);
                if(dt<=24&&pose!=Pose.RECOVERY&&pose!=Pose.GUARD){
                    check(push>0&&push<.6,"repeat ignored");pairs++;
                }else check(push==1,"permanent resistance or recovery guard");
            }
            response.hit(now,TWO,true);
            for(int n=1;n<24;n++)check(response.leverage(now+n,TWO,Pose.WINDUP,true,true)==1,
                    "third hit should move the fighter");
            response.clear();
            check(!response.pressured(now,TWO),"lost fight retained");
        }
        for(int slot:new int[]{3,5}){
            var f=actor(slot);
            int first=-1,swings=0;
            for(int t=0;t<25;t++){
                // A guard elsewhere in the party may stop the solo approach,
                // but cannot switch off the bandit's own local exchange.
                var seen=at(first<0?1.97:2.85,Pose.OPEN,true);
                var act=f.tick(t,seen,false,false,first<0||t-first<4);
                if(act.pose()==Pose.WINDUP&&first<0){
                    first=t;
                    check(first>=3&&f.pressing()&&f.windupTicks()==10,"reply not telegraphed");
                }
                if(first>=0&&t-first>0&&t-first<5)check(act.intent()==Intent.CLOSE,"no recovery step");
                if(first>=0&&t-first>=5&&t-first<10)check(act.locked()&&act.intent()==Intent.WAIT,"steering late");
                if(act.swing()){
                    check(t-first==10&&act.locked(),"wrong contact tick");
                    check(f.effort.points()==80,"strike must cost twenty at contact");
                    swings++;
                }
            }
            check(swings==1&&f.effort.recovering(),"duplicate or missing reply");
            for(int stop=0;stop<4;stop++){
                var man=actor(slot);
                int began=-1;
                for(int t=0;t<20;t++){
                    Sight target=at(3.12,Pose.OPEN,true);
                    if(began>=0)target=switch(stop){
                        case 0 -> null;
                        case 1 -> new Sight(new Cue(ONE,Pose.OPEN,0),2.7,true,Set.of(Way.FORWARD));
                        case 2 -> at(3.12,Pose.OPEN,false);
                        default -> at(5,Pose.OPEN,true);
                    };
                    var a=man.tick(t,target,false,false,true);
                    if(began>=0){
                        if(stop<2&&t<=began+10)check(!a.swing(),"redirected reply");
                        if(stop>=2)check(a.intent()!=Intent.CLOSE||a.pose()!=Pose.WINDUP,"bad footing");
                    }else if(a.pose()==Pose.WINDUP)began=t;
                }
                check(began>=0,"no engagement");
            }
        }
        System.out.println("ROAD_RIPOSTE_OK pairs="+pairs+" lateLock=5 cooldown=24");
    }
    private static void flurry(){
        int trials=0;
        for(int slot:new int[]{3,4,5})for(int period=1;period<=8;period++){
            var man=actor(slot);
            int wind=-1,cuts=0;
            for(int tick=0;tick<=29;tick++){
                var signal=switch((tick/period)%3){
                    case 0->Pose.RECOVERY;case 1->Pose.OPEN;default->Pose.WINDUP;
                };
                // First knockback out of reach, then the player pursues.
                // The visible animation changes before the sentry can read
                // it. A fresh hit is still information about this opponent.
                double distance=tick<9?3.85:tick<13?3.32:2.06;
                var enemy=new Sight(new Cue(TWO,signal,tick/period),distance,true,Set.of(Way.FORWARD));
                var act=man.tick(tick,enemy,false,true,true);
                if(act.pose()==Pose.WINDUP&&wind<0)wind=tick;
                if(act.swing()){
                    check(tick==wind+10&&act.locked(),"hasty contact");
                    cuts++;
                }
            }
            check(wind==9&&cuts==1&&man.effort.points()==80,"reread hit "+slot+"/"+period);
            var guard=actor(slot);
            for(int t=0;t<32;t++){
                var a=guard.tick(t,at(2.93,Pose.GUARD,true),false,false,true);
                check(!a.swing()&&a.pose()!=Pose.WINDUP,"ignored guard");
            }
            trials++;
        }
        System.out.println("ROAD_FLURRY_OK exchanges="+trials);
    }
    private static void plant(){
        for(int angle=-180;angle<=180;angle+=5){
            double u=-Math.sin(Math.toRadians(angle)),v=Math.cos(Math.toRadians(angle));
            var leg=RoadMelee.Plant.plant(14,-11,angle,u*2.675,v*2.675);
            check(leg!=null&&Math.abs(leg.u()-u)<.0001&&Math.abs(leg.v()-v)<.0001,"turn");
            check(leg.remaining(14,-11,5)==.78,"initial budget");
            check(Math.abs(leg.remaining(14+u*.4,-11+v*.4,4)-.38)<1e-6,"double stride");
            check(leg.remaining(14+u*.6,-11+v*.6,3)>.17,"unfinished");
            check(leg.remaining(14+u*.8,-11+v*.8,3)==0,"overshoot");
            check(leg.remaining(14,-11,2)==0&&leg.remaining(14,-11,6)==0,"late tracking");
            check(leg.remaining(14-u*.1,-11-v*.1,4)==0,"shoved");
            check(leg.remaining(14+v*.25,-11-u*.25,4)==0,"sidestepping");
            check(RoadMelee.Plant.plant(0,0,angle,u*1.6,v*1.6)==null,"crowding");
            check(RoadMelee.Plant.plant(0,0,angle,u*3.8,v*3.8)==null,"long lunge");
            check(RoadMelee.Plant.plant(0,0,angle,u*2+v*1.1,v*2-u*1.1)==null,"flank");
            check(RoadMelee.Plant.plant(0,0,angle,-u*2,-v*2)==null,"turn around");
            var shortStep=RoadMelee.Plant.plant(0,0,angle,u*1.82,v*1.82);
            check(Math.abs(shortStep.length()-.32)<1e-6,"overshoot a near target");
        }
        for(int t=0;t<=6;t++){
            check(RoadMelee.Plant.waitForGround(t,.134,-.052,8)==(t==4||t==5),"landing window");
            check(!RoadMelee.Plant.waitForGround(t,.4,-.1,9),"high shove");
            check(!RoadMelee.Plant.waitForGround(t,.12,.21,8),"jumping");
            check(!RoadMelee.Plant.waitForGround(t,.12,-.32,7),"falling");
            check(!RoadMelee.Plant.waitForGround(t,.12,-.05,0),"no contact");
        }
        // Reproduce the two remaining grounded inputs in the grey stones
        // duel. This flat dry-surface projection is a regression bound,
        // not a replacement for the in-world cut / clipping test.
        var after=RoadMelee.Plant.plant(0,0,0,0,2.718);
        check(after.pace(.78,0)==1.05&&after.pace(.40,6)==1.05,"boost without a long recovery step");
        for(int away=0;away<=1;away++){
            double velocity=.004,position=0;
            for(int left=4;left>=1;left--){
                double room=after.remaining(0,position,left);
                double pace=room>0?.275*after.pace(room,left+3)*Math.min(1,room*2):0;
                velocity+=.98*pace*pace;
                position+=velocity;
                velocity*=.546;
            }
            double distance=2.68-position+away*.65;
            check((distance<=RoadMelee.REACH+.22)==(away==0),"late plant gap "+distance);
            check(position<after.length(),"overrun");
        }
        System.out.println("ROAD_PLANT_OK headings=73 lateTicks=2 landingWindow=2 latePlant=2");
    }
    public static void main(String... args){
        flurry();
        plant();
        reply();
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
