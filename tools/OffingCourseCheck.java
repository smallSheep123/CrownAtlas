package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.OffingCourse.Result.*;
import java.util.function.Predicate;

/** The ship travels from the real berth to each trigger. Tick inputs
 * and RELEASE use VesselCourse; no artificial positions or speed-up. */
public final class OffingCourseCheck {
    static final int[] LEGS={45,54,67,76,78,87};
    static final Predicate<EscortCourse.Pose> OPEN=p->true;
    static final Predicate<EscortCourse.Pose> NEVER=p->{throw new AssertionError("unexpected probe");};
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    static VesselCourse start(int leg){
        var c=VesselCourse.start(leg/10,leg%10).order(false,2,0,false);
        check(OffingCourse.begin(c,2,true,0,0,NEVER)==null,"at berth");
        int mark=OffingCourse.station(c.from(),c.to());
        check(mark>900&&SailingLane.between(c.from(),c.to()).length()-mark>1500,"port distance");
        for(int t=0;c.progress()<mark;t++){
            check(t<50000&&OffingCourse.begin(c,2,true,0,0,NEVER)==null,"premature");
            c=c.tick();
        }
        check(OffingCourse.begin(c,1,true,0,0,NEVER)==null,"first passage");
        check(OffingCourse.begin(c,2,false,0,0,NEVER)==null,"no participant");
        check(OffingCourse.begin(c,2,true,0,0,p->false)==null,"unloaded spawn");
        check(OffingCourse.begin(c.tick(),2,true,0,0,NEVER)==null,"repeat");
        check(OffingCourse.begin(c.order(true,2,0,false),2,true,0,0,NEVER)==null,"already steering");
        check(OffingCourse.begin(c.order(false,1,0,false),2,true,0,0,NEVER)==null,"reefed");
        var gone=OffingCourse.begin(c,2,true,0,0,OPEN);
        check(!gone.advance(c.tick(),false,0,NEVER)&&gone.result()==ABORTED,"disconnected");
        gone=OffingCourse.begin(c,2,true,0,0,OPEN);
        var before=gone.pose();
        check(!gone.advance(c.tick(),true,0,p->false)&&gone.pose()==before&&!gone.handoff(),"dry water");
        var idle=OffingCourse.begin(c,2,true,0,0,OPEN);
        check(!idle.advance(c.tick().halt(),true,0,NEVER)&&!idle.returnDue(c),"halted");
        return c;
    }
    static OffingCourse pursuit(VesselCourse c,int side,int wind){
        double a=asin(wind/(62*.33));
        var o=OffingCourse.begin(c,2,true,toRadians(c.yaw())+(side==1?PI-a:a),1,OPEN);
        check(o!=null&&o.side==side&&o.beamTick()==396-wind,"wind");
        return o;
    }
    private static double room=99,step,turn,warning=99,nearest=99,farthest;
    private static int legs,hooks,poses;
    static void face(VesselCourse c,int side,int wind,int repel){
        var o=pursuit(c,side,wind);
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        var p=o.pose();
        double astern=-f.v(p.x(),p.z()),u=side*f.u(p.x(),p.z());
        check(astern>60&&u>2,"not aft");
        warning=min(warning,hypot(astern-12.5,max(0,u-4.5)));
        int zones=0,opportunities=0,frames=0;
        check(!o.turnAside(),"premature");
        // Choose the first station from the participant's actual v.
        double v=repel<0?0:HookCast.v(repel);
        int cutAt=repel==0?1:repel==1?30:60;
        for(int tick=1;tick<1100;tick++){
            c=c.tick();var last=o.pose();
            if(!o.advance(c,true,v,OPEN))break;
            poses++;
            var next=o.pose();
            step=max(step,last.distance(next));turn=max(turn,last.turn(next));
            var host=new SailingLane.Pose(c.x(),c.z(),c.yaw(),false);
            double gap=EscortCourse.separation(host,next);
            room=min(room,gap);
            check(gap>=EscortCourse.GAP&&step<=.92&&turn<=1,"sweep");
            if(o.hanging()){
                check(Integer.signum(o.hook())==side&&HookCast.target(o.hook())==o.zone(),"hook image");
                opportunities++;zones|=1<<o.zone();
                check(o.lineTime()==(OffingCourse.CUT-opportunities+3)/3,"rail time drift");
                if(repel>=0&&opportunities==cutAt){
                    double d=side*(HookCast.U-3.12),h=HookCast.Y-1.62,len=hypot(d,h);
                    check(o.zone()==repel&&HookCast.reachable(d,h,0,d/len,h/len,0),"rail aim");
                    check(o.turnAside()&&!o.turnAside()&&o.hook()==0,"duplicate or stale catch");
                    hooks++;
                }
            }
            if(o.handoff()){
                frames++;
                check(abs(gap-2)<1e-4&&abs(c.speed()-.5)<1e-7&&o.hook()==0,"beam");
                check(abs(IEEEremainder(c.yaw()-next.yaw(),360))<.001,"heading");
            }
        }
        check(!o.handoff()&&o.elapsed()<1080&&o.elapsed()>=o.beamTick(),"exit");
        if(repel>=0)check(o.result()==REPELLED&&frames==0,"repel");
        else check(o.result()==ALONGSIDE&&frames==100&&Integer.bitCount(zones)==1&&
                opportunities==60&&!o.turnAside(),"uncontested");
        double distance=hypot(c.x()-o.pose().x(),c.z()-o.pose().z());
        nearest=min(nearest,distance);farthest=max(farthest,distance);
        check(distance>=60&&distance<=88,"retirement distance");
        legs++;
    }
    public static void main(String[] args){
        for(int leg:LEGS){
            var c=start(leg);
            for(int side:new int[]{1,-1}){
                for(int w=-20;w<=20;w++)face(c,side,w,-1);
                for(int station=0;station<3;station++)face(c,side,0,station);
            }
        }
        check(warning>=60,"stern reaction");
        System.out.printf("OffingCourseCheck legs=%d catches=%d poses=%d closestWarning=%.2f "+
                "gap=%.3f maxStep=%.4f maxTurn=%.4f exit=%.2f..%.2f%n",
                legs,hooks,poses,warning,room,step,turn,nearest,farthest);
    }
}
