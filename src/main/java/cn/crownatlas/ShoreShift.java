package cn.crownatlas;

import java.util.UUID;

/** A foreman's unfinished gestures. The only quantities here are what
 * the worker has seen and how many bundles have been acted out. */
final class ShoreShift {
    enum Step { IDLE, YARD, PICK, OUT, AT_RAIL, BACK, PUT }
    private UUID ship;
    private long run;
    private int seen,done,pause;
    private boolean unloading,waiting;
    Step step=Step.IDLE;
    boolean carrying;
    boolean active(){return step!=Step.IDLE;}
    boolean rail(){return step==Step.OUT||step==Step.AT_RAIL;}
    // Only a newly accepted handover can enqueue a parcel while off shift.
    // Restoring an already-delivered manifest through see() never replays it.
    void received(UUID id,long trip,int delivered){
        if(!unloading||!id.equals(ship)||trip!=run){
            ship=id;run=trip;unloading=true;
            carrying=waiting=false;
            done=seen=delivered-1;
            step=Step.IDLE;
        }
        if(delivered<=seen)return;
        seen=delivered;
        if(!active())step=Step.YARD;
    }
    void see(UUID id,long trip,boolean arrival,int cargo,int delivered){
        if(!id.equals(ship)||trip!=run||arrival!=unloading){
            if(active()){gone();return;}
            ship=id;run=trip;unloading=arrival;
            done=arrival?delivered:0;
        }
        seen=arrival?delivered:cargo;
        waiting=arrival&&cargo>0;
        if(!active()&&(seen>done||waiting))step=Step.YARD;
    }
    void gone(){
        waiting=false;
        // A box already unloaded can be put away after settlement. Do
        // not walk to a departed vessel with an unaccepted outbound load.
        if(unloading&&seen>done)return;
        seen=done;
        if(active()&&step!=Step.PUT&&step!=Step.BACK)step=carrying||rail()?Step.BACK:Step.IDLE;
    }
    private void pause(Step next){
        step=next;pause=16;
    }
    void stood(){
        switch(step){
            case YARD -> {if(unloading)step=Step.OUT;else pause(Step.PICK);}
            case PICK -> {if(--pause==0){carrying=true;step=Step.OUT;}}
            case OUT -> pause(Step.AT_RAIL);
            case AT_RAIL -> {
                if(unloading&&seen<=done)return;
                if(--pause==0){carrying=unloading;done++;step=Step.BACK;}
            }
            case BACK -> pause(Step.PUT);
            case PUT -> {
                if(--pause==8)carrying=false;
                if(pause==0)step=seen>done||waiting?Step.YARD:Step.IDLE;
            }
            default -> {}
        }
    }
}
