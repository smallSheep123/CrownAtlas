package cn.crownatlas;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.ReedGateDesk.msg;
import static java.lang.Math.*;

/** An optional area of manoeuvre for the two posted regulars. Nothing here
 * owns soldiers or decides whether a captain may leave with them. */
final class ReedScout {
    enum Course {
        ROAD, FIELD, EDGE, RUNNER, WAIT;
        boolean stopped(){return this!=ROAD&&this!=FIELD;}
    }

    static boolean hillside(Vec3 at){
        if(!RoadFooting.finite(at)||at.x<978||at.x>1103||at.z<48||at.z>102)return false;
        double ground=Atlas.at((int)floor(at.x),(int)floor(at.z)).y()+1;
        return at.y>=ground-2&&at.y<=ground+8;
    }

    static Course course(Vec3 at,boolean foot,boolean holding,boolean lag,boolean helping){
        if(!foot)return Course.WAIT;
        if(ReedPatrolMarch.path(at))return !holding&&lag?Course.WAIT:Course.ROAD;
        if(holding)return Course.WAIT; // Keep the road watch and its existing fields of fire.
        if(!hillside(at))return Course.EDGE;
        if(helping)return Course.RUNNER;
        return lag?Course.WAIT:Course.FIELD;
    }

    // Cue only on a state change, never from the generation path. After
    // loading, the same saved positions and current player decide again.
    private Course last;
    private boolean hinted,viewed,out,exit;
    void signal(ServerPlayer p){
        if(exit)return;
        exit=true;p.displayClientMessage(msg("patrol.exit.hint"),false);
    }
    void clear(){
        last=null;
        hinted=viewed=out=exit=false;
    }

    void advise(ServerPlayer p,Course now,boolean holding,ReedPatrol roster){
        var at=p.position();
        Course before=last;
        last=now;
        if(holding)return;
        String note=null;
        if(now!=before){
            note=switch(now){
                case EDGE -> "patrol.scout.edge";
                case RUNNER -> "patrol.scout.runner";
                case WAIT -> before==null||!before.stopped()?"patrol.wait":null;
                case FIELD -> "patrol.scout.out";
                case ROAD -> out?"patrol.scout.back":before!=null&&before.stopped()?"patrol.back":null;
            };
            if(now==Course.FIELD)out=true;
            if(now==Course.ROAD)out=false;
        }
        if(note==null&&roster.hp(ReedPatrol.BANDIT)>0&&p.tickCount%5==0){
            if(!hinted&&now==Course.ROAD&&at.x>1081&&at.x<1115&&at.z>=35&&at.z<=46&&ReedBeacon.present(p.serverLevel())){
                note="patrol.scout.hint";hinted=true;
            }else if(!viewed&&now==Course.FIELD&&abs(at.x-1061.5)<5&&abs(at.z-84.5)<4&&at.y>=96&&ReedBeacon.present(p.serverLevel())){
                note="patrol.scout.view";viewed=true;
                if(ReedExit.available(roster))signal(p);
            }
        }
        if(note!=null)p.displayClientMessage(msg(note),true);
    }
}
