package cn.crownatlas;

import cn.crownatlas.combat.Duelist.*;
import java.util.Set;
import java.util.UUID;

/** Exercise only the decision and reserve. The native warm-up, hit direction
 * and actual block event are checked separately in regional_duel_again. */
public final class RoadReguardCheck {
    private static final UUID MAN=new UUID(1,3), PLAYER=new UUID(2,4), OTHER=new UUID(2,5);
    private static int checks;
    private static void expect(boolean yes,String message){
        checks++;
        if(!yes)throw new AssertionError(message);
    }
    private static Sight look(UUID who,Pose pose,double distance,boolean front){
        return new Sight(new Cue(who,pose,0),distance,front,Set.of(Way.FORWARD,Way.BACK));
    }
    private static Sight near(){return look(PLAYER,Pose.RECOVERY,1.9,true);}
    private static void pay(RoadMelee man,int tick){
        var bar=man.effort;
        int hp=bar.points();long seq=bar.save()[2];
        expect(man.pose()==Pose.GUARD&&bar.shield(tick,PLAYER,6)==6,"shield not ready");
        man.caught(tick,PLAYER);
        expect(bar.shield(tick,PLAYER,6)==6&&bar.points()==hp-8&&bar.save()[2]==seq+1,"wrong shield debit");
    }
    private static void exchange(boolean pause){
        var man=new RoadMelee(3,new RoadReserve(MAN,3));
        var hits=new RoadRiposte();
        for(int t=0;t<=90;t++){
            // The same four unblocked hits precede both choices. A block
            // does not count as a hit on the body.
            if(t==26||t==39||t==52||t==65||pause&&t==86)hits.hit(t,PLAYER,false);
            var sight=t<13?look(PLAYER,Pose.WINDUP,4.8,true):near();
            var act=man.tick(t,sight,true,true,hits.pressured(t,PLAYER),true);
            expect(act.swing()==(t==25||t==55||!pause&&t==90),"wrong strike tick "+t);
            expect(!man.tick(t,sight,true,true,true,true).swing(),"duplicate order");
            if(t==7||t==69)expect(act.pose()==Pose.GUARD&&man.effort.save()[3]==RoadReserve.BRACE,"raise "+t);
            if(t==13||!pause&&t==78)pay(man,t);
            if(t>=42&&t<55)expect(act.pose()==Pose.WINDUP&&act.locked()==(t>=50),"cancelled committed swing");
            if(t>=55&&t<68)expect(act.pose()==Pose.RECOVERY,"cancelled recovery");
            if(t>=69&&t<(pause?85:80))expect(act.pose()==Pose.GUARD,"guard duration "+t);
            if(!pause&&t>=80&&t<90)expect(act.pose()==Pose.WINDUP&&act.locked()==(t>=85)&&
                    man.windupTicks()==10,"paid counter without normal tell");
            if(pause&&t>=85)expect(act.pose()==Pose.WINDUP&&man.windupTicks()==13,"no opening after missed catch");
        }
        expect(man.effort.save()[2]==(pause?3:5),"wrong number of impacts and swings");
    }

    private enum Case { TWO, ONE, COOLING, TIRED, FLANK, OTHER_MAN, GAP, UNARMED, NO_SHIELD, BLOCKING, FAR, LOST }
    private static void decision(Case which){
        var bar=which==Case.TIRED?RoadReserve.restore(MAN,3,new long[]{20,4,1,0,0,0,0}):new RoadReserve(MAN,3);
        var man=new RoadMelee(3,bar);
        var hits=new RoadRiposte();
        if(which==Case.COOLING)bar.raise();
        // The shielded duel telegraph is 13 ticks. Other counters retain 10.
        int strike=which==Case.UNARMED||which==Case.NO_SHIELD?17:20;
        // At 34 the fighter can decide again. The two cases differ by one
        // tick of observation beyond the lifetime of a single accepted hit.
        for(int t=0;t<=34;t++){
            if(which==Case.ONE?t==10:t==9||t==22)hits.hit(t,PLAYER,false);
            if(t==24&&which==Case.GAP)continue;
            Sight see=near();
            if(t==24){
                if(which==Case.FLANK)see=look(PLAYER,Pose.RECOVERY,1.9,false);
                if(which==Case.OTHER_MAN)see=look(OTHER,Pose.RECOVERY,1.9,true);
                if(which==Case.LOST)see=null;
            }
            if(t==34&&which==Case.BLOCKING)see=look(PLAYER,Pose.GUARD,1.9,true);
            if(t==34&&which==Case.FAR)see=look(PLAYER,Pose.RECOVERY,4.5,true);
            var act=man.tick(t,see,which!=Case.NO_SHIELD,false,
                    see!=null&&hits.pressured(t,see.cue().opponent()),which!=Case.UNARMED&&which!=Case.NO_SHIELD);
            expect((act.pose()==Pose.GUARD)==(which==Case.TWO&&t==34),"unexpected guard "+which+" "+t);
            if(t<=20)expect(act.swing()==(t==strike),"first attack altered "+which+" "+t);
            if(t==34&&which==Case.ONE)expect(act.pose()==Pose.WINDUP,"one hit alone cannot change the counter");
            if(t==34&&which==Case.TIRED)expect(bar.tired()&&act.intent()==Intent.RETREAT,"no free exhausted guard");
        }
    }
    public static void main(String[] args){
        exchange(false);exchange(true);
        for(var which:Case.values())decision(which);
        System.out.println("ROAD_REGUARD_OK checks="+checks+" cases="+Case.values().length+
                " first=7 second=69 catch=78 reply=90 drop=85");
    }
}
