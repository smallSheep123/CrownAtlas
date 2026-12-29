package cn.crownatlas;

import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ShipWatch.Task.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_V;

/** QA-only. Walk using ordinary forward input and send V through KeyboardHandler.
 * Observe the server's real accepted work. No assignment, cash or position writes. */
final class AtlasSmokeCrew {
    static final int SHOTS=4;
    private enum Step { CLEAR, FAR, INVITE, START, AWAY, INTERRUPTED, RETRY, WORK, CREDIT, REPEAT, DONE }
    private Step step=Step.CLEAR;
    private int ticks,changed,keys,photos,stuck;
    private long window;
    private boolean rejectedDistance,rejectedRepeat;
    private volatile boolean disk;
    private int tries,completed,cancelled,last;
    private long started,revision,coins,credited,aborted;
    private boolean restored;
    private record State(long time,CrewWork.View view,long revision,int pay,int cancellations,int wins){}
    private volatile State state;

    void sample(ServerPlayer p,Windship ship,ShipRecord trip,VoyageBook book,boolean reloaded){
        if(!trip.onDuty())return;
        long money=book.coins(p.getUUID());
        if(state==null)coins=money;
        check(money==coins&&ship.aboard(p)&&trip.job==ShipRecord.Job.HAND&&trip.owns(p),
                "V modified purse, moved passenger or lost contract");
        var view=trip.assist.view(trip,ship,p);
        int count=view.ticks(),pay=trip.assist.pay();
        long clock=trip.sailingTicks;
        check(count<=60&&pay==view.pennies()&&pay<=1,"V extra wages or impossible progress");
        if(reloaded){
            check(disk&&pay==1&&count==0,"partial work restored or wages missing");
            restored=true;
        }
        if(count>0){
            check(pay==0&&view.leg()==0&&view.task()==LINES&&trip.crew.helping(LINES),"unexpected job");
            if(last==0){
                started=clock-count+1;revision=trip.revision;tries++;
                log("CREW_START attempt="+tries+" tick="+started+" window="+view.since()+" revision="+revision);
            }
            check(count==clock-started+1&&trip.revision==revision,"progress jumped or early revision");
        }else if(last!=0){
            if(pay==0){
                check(last<60&&trip.revision==revision&&!view.near(),"partial work counted");
                aborted=clock;cancelled++;
                log("CREW_CANCEL tick="+clock+" elapsed="+(clock-started)+" pennies="+pay);
            }else{
                check(last==60&&clock-started==60&&trip.revision==revision+1,"expected one credit after 60 ticks");
                credited=clock;completed++;
                log("CREW_CREDIT elapsed="+(clock-started)+" pennies="+pay+" purse="+money+" revision="+trip.revision);
            }
        }
        if(completed!=0){
            check(pay==1,"credit lost before settlement");
            if(ShipWatch.segment(trip.course.progress(),trip.course.progress()+trip.remaining())==0)
                check(view.task()==NONE&&count==0,"repeatable in same segment");
        }
        last=count;
        state=new State(clock,view,trip.revision,pay,cancelled,completed);
    }
    private void next(Step value){step=value;changed=ticks;}
    private void press(Minecraft mc){
        check(mc.screen==null&&CrewClient.ASSIST.matches(GLFW_KEY_V,0),"V is not bound to assist");
        AtlasSmokeMap.key(mc,GLFW_KEY_V);
        keys++;
        log("CREW_INPUT V="+keys+" step="+step+" tick="+state.time+" uNear="+state.view.near());
    }
    private boolean walk(Minecraft mc,Windship ship,double x,double z){
        var f=ship.frame();var p=mc.player;
        double dx=f.wx(x,z)-p.getX(),dz=f.wz(x,z)-p.getZ();
        if(hypot(dx,dz)<.31){stuck=0;return true;}
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(11);
        mc.options.keyUp.setDown(true);
        stuck=p.horizontalCollision?stuck+1:0;
        check(stuck<28,"blocked en route to work at "+p.position());
        return false;
    }
    private static void face(Minecraft mc,Windship ship,int side){
        float yaw=ship.getYRot()-side*44;
        mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);mc.player.setXRot(4);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String name){
        if(!shot.test(mc,"crew_"+name))return false;
        photos++;return true;
    }
    boolean drive(Minecraft mc,Windship ship,int from,BiPredicate<Minecraft,String> shot){
        if(step==Step.DONE)return true;
        mc.options.hideGui=false;
        var r=state;
        int age=++ticks-changed;
        if(age>=350)throw new IllegalStateException("crew timeout "+step+" status="+r+" notice="+SailClient.notice());
        if(r==null||mc.screen!=null||mc.getOverlay()!=null||!ship.aboard(mc.player))return false;
        var h=r.view;
        int side=SeaBerth.side(from);
        double lane=side*1.55;
        face(mc,ship,side);
        switch(step){
            case CLEAR -> {
                if(walk(mc,ship,lane,-2.35)&&h.task()==LINES&&!h.near()&&r.time>45)next(Step.FAR);
            }
            case FAR -> {
                check(!h.near()&&h.ticks()==0&&r.pay==0,"far V accepted");
                if(age==15)press(mc);
                if(age>=32){rejectedDistance=true;next(Step.INVITE);}
            }
            case INVITE -> {
                if(!walk(mc,ship,lane,1.22)||h.task()!=LINES||!h.near()||age<38||!SailClient.notice().isEmpty())break;
                if(photo(mc,shot,"invite")){window=h.since();press(mc);next(Step.START);}
            }
            case START -> {
                if(h.ticks()>=18){check(h.ticks()<40,"missed interruption window");next(Step.AWAY);}
            }
            case AWAY -> {
                if(walk(mc,ship,lane,-2.35)&&r.cancellations==1&&!h.near())next(Step.INTERRUPTED);
            }
            case INTERRUPTED -> {
                check(r.pay==0&&h.ticks()==0,"partial wages persisted");
                if(age>=4&&SailClient.notice().equals("crew.ended")&&photo(mc,shot,"interrupted"))next(Step.RETRY);
            }
            case RETRY -> {
                if(!walk(mc,ship,lane,1.22)||h.task()!=LINES||!h.near()||r.time<aborted+8)break;
                check(h.since()>window&&r.pay==0,"retry reused stale window");
                press(mc);next(Step.WORK);
            }
            case WORK -> {
                check(r.pay==0,"missed work capture");
                if(h.ticks()>=21&&photo(mc,shot,"working")){
                    check(SailClient.notice().isEmpty(),"retry hidden by previous message");
                    press(mc);next(Step.CREDIT);
                }
            }
            case CREDIT -> {
                if(r.wins==1&&SailClient.notice().equals("crew.earned")&&r.time>=credited+13&&
                        photo(mc,shot,"earned"))next(Step.REPEAT);
            }
            case REPEAT -> {
                if(age==1||age==16)press(mc);
                if(age>=35){
                    check(r.wins==1&&r.pay==1&&h.ticks()==0&&h.task()==NONE,"repeat V paid twice");
                    rejectedRepeat=true;
                    next(Step.DONE);
                }
            }
            default -> {}
        }
        return step==Step.DONE;
    }
    void disk(CompoundTag ship){
        check(ship.contains("extraHands",Tag.TAG_INT)&&ship.getInt("extraHands")==1&&
                new ShipRecord(ship).assist.pay()==1,"missing section 0 credit on disk");
        disk=true;
        log("CREW_DISK earned=1 leg=0");
    }
    void verify(boolean reload){
        check(step==Step.DONE&&tries==2&&completed==1&&cancelled==1&&last==0&&keys==6&&photos==SHOTS
                        &&rejectedDistance&&rejectedRepeat&&(!reload||disk&&restored),
                "partial V test "+step+" tries="+tries+" earned="+completed+" keys="+keys+" shots="+photos);
        log("CREW_END pass=true keys="+keys+" attempts="+tries+" interrupted="+cancelled+
                " duration=60 earned="+completed+" reload="+restored+" disk="+disk+" repeatRejected=true");
    }
}
