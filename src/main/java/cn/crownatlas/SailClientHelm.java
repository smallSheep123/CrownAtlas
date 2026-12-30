package cn.crownatlas;

import static cn.crownatlas.SailOrder.*;

/** Poll once per tick, independent of OS keyboard repeat or render FPS. */
final class SailClientHelm {
    private int turn,trim,after;
    private long sent=-1;
    private SailOrder queued;
    static boolean enabled(SailState s){
        return s!=null&&s.owner()&&s.job()==ShipRecord.Job.CAPTAIN&&s.manual()&&!s.anchor()&&!s.pilotage()
                &&!s.drill()&&s.stage()==ShipRecord.Stage.SAILING;
    }
    String direction(){return turn<0?"turnL":turn>0?"turnR":"straight";}
    void clear(){turn=trim=after=0;sent=-1;queued=null;}
    SailOrder stop(SailState s){
        boolean release=turn!=0&&s!=null&&s.owner()&&s.manual()&&s.has(STRAIGHT);
        clear();
        return release?STRAIGHT:null;
    }
    SailOrder update(SailState s,int rudder,int lift,int tick){
        if(!enabled(s)){clear();return null;}
        if(lift!=trim){
            trim=lift;
            if(lift!=0){
                int next=s.sail()+lift;
                queued=next==0?REEF:next==1?HALF:next==2?FULL:null;
            }
        }
        if(rudder!=0&&!s.has(rudder<0?LEFT:RIGHT))rudder=0;
        if(turn!=0&&rudder==0){
            turn=0;
            // Release also wins if a menu, pause or focus change ate key-up.
            return s.has(STRAIGHT)?STRAIGHT:null;
        }
        if(tick<after||s.revision()==sent&&tick<after+5)return null;
        if(turn!=rudder){
            turn=rudder;
            after=tick+3;
            sent=s.revision();
            return turn<0?LEFT:RIGHT;
        }
        if(queued!=null){
            var order=queued;
            queued=null;
            if(s.has(order)){after=tick+3;sent=s.revision();return order;}
        }
        return null;
    }
}
