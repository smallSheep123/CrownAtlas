package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import static java.lang.Math.*;

/** Model-space checks only. The in-game pass also checks item textures,
 * the shield's baked transforms, armour, bow swaps and camera silhouettes. */
public final class RoadBladePoseCheck {
    private record Point(double x,double y,double z){
        Point add(Point p){return new Point(x+p.x,y+p.y,z+p.z);}
        Point turn(double pitch,double yaw,double roll){
            double a=y*cos(pitch)-z*sin(pitch),b=y*sin(pitch)+z*cos(pitch);
            double c=x*cos(yaw)+b*sin(yaw);
            return new Point(c*cos(roll)-a*sin(roll),c*sin(roll)+a*cos(roll),b*cos(yaw)-x*sin(yaw));
        }
    }
    private static int checks,frames;
    private static void check(boolean ok,String why){
        checks++;
        if(!ok)throw new AssertionError(why);
    }
    private static float[] sample(RoadBladePose p){
        return new float[]{p.turn,p.lean,p.roll,p.nod,p.rx,p.ry,p.rz,p.wrist,p.edge,p.lx,p.ly,p.lz,p.cover,
                p.right,p.left,p.spread,p.plant,p.hipX,p.hipY,p.hipZ,p.neckX,p.neckY,p.neckZ,
                p.shoulderX,p.shoulderY,p.shoulderZ,p.outX,p.outY,p.outZ};
    }
    private static void same(float[] before,RoadBladePose p){
        float[] after=sample(p);
        for(int i=0;i<after.length;i++)check(abs(before[i]-after[i])<1e-5,"frame discontinuity or stale bone");
    }
    private static void skeleton(RoadBladePose p){
        double dx=p.hipX-p.neckX,dy=p.hipY-p.neckY,dz=p.hipZ-p.neckZ;
        check(abs(dx*dx+dy*dy+dz*dz-144)<.0001,"warped breastplate");
        check(abs(p.outX*p.outX+p.outY*p.outY+p.outZ*p.outZ-25)<.0001,"shoulder width");
        check(abs(dx*p.outX+dy*p.outY+dz*p.outZ)<.0001,"socket detached from torso");
        check(p.hipY>=12&&p.hipY<12.7&&abs(p.hipZ)<=1,"visual step moved the body too far");
        frames++;
    }
    private static Point fist(RoadBladePose p,boolean left){
        int side=left?1:-1;
        var socket=new Point(p.shoulderX+side*p.outX-p.neckX,p.shoulderY+side*p.outY-p.neckY,
                p.shoulderZ+side*p.outZ-p.neckZ);
        return socket.add(left?new Point(1.38,9.05,-.66).turn(p.lx,p.ly,p.lz):
                new Point(-1,8.6,-.65).turn(p.rx,p.ry,p.rz));
    }
    // 12-pixel sight line along the standard third-person sword axis.
    private static Point tip(RoadBladePose p){
        return fist(p,false).add(new Point(0,0,-12).turn(PI/18+p.wrist,p.edge,0).turn(p.rx,p.ry,p.rz));
    }
    private static void frame(RoadBladePose p,int windup,boolean press,boolean shield,float t){
        p.sample(t<0?Pose.WINDUP:Pose.RECOVERY,t<0?t+windup:t,windup,press&&t<0,
                t>=0&&t<6?t/6:0,shield,-1,.7f,-.22f,-1);
    }
    private static void cut(int duration,boolean press,boolean shield){
        var p=new RoadBladePose();
        p.sample(Pose.OPEN,0,0,false,0,shield,-1,.7f,-.22f,-1);
        var open=sample(p);
        check(fist(p,false).x< -5&&tip(p).y>15,"sword not lowered beside hip");
        frame(p,duration,press,shield,-duration);
        same(open,p);
        float arm=p.rx;
        for(int i=-duration*16;i<=13*16;i++){
            float t=i/16f;
            frame(p,duration,press,shield,t);
            skeleton(p);
            check(abs(p.rx-arm)<.061,"arm snapped");
            if(t>4-duration)check(p.rx>=arm-1e-5,"second swing");
            arm=p.rx;
            if(t>=4-duration&&t<=-5){
                check(fist(p,false).x< -6&&tip(p).x< -6&&tip(p).y< -12,"crown obscures windup");
                check(p.right>0&&p.left<0,"stepped before lock");
            }
            if(t==0)check(tip(p).z< -19&&abs(tip(p).y-fist(p,false).y)<1&&p.right<0,
                    "edge not extended at contact");
            if(t>=4&&t<=8)check(p.lean>.26&&tip(p).y>16,"recovery too close to ready stance");
        }
        same(open,p);
        frame(p,duration,press,shield,-.001f);
        float before=p.rx;
        p.sample(Pose.WINDUP,duration,duration,press,0,shield,-1,.7f,-.22f,-1);
        var impact=sample(p);
        frame(p,duration,press,shield,0);
        same(impact,p);
        float contact=p.rx;
        frame(p,duration,press,shield,.001f);
        check(contact-before>.0002&&abs((contact-before)-(p.rx-contact))<.000003,"stopped on contact");
    }
    private static void guard(){
        var p=new RoadBladePose();
        for(boolean shield:new boolean[]{false,true}){
            p.sample(Pose.OPEN,0,0,false,0,shield,-1,0,0,-1);
            var rest=sample(p);
            p.sample(Pose.GUARD,8,0,false,0,shield,shield?-1:8,0,0,-1);
            same(rest,p);
            float cover=p.cover;
            for(int i=0;i<=80;i++){
                p.sample(Pose.GUARD,8,0,false,0,true,i/16f,0,0,-1);
                skeleton(p);
                check(p.cover>=cover&&p.cover<=1,"shield flickered");
                cover=p.cover;
            }
            var boss=fist(p,true);
            check(cover==1&&abs(boss.x)<4&&boss.y>8&&boss.y<10,"shield boss out of chest band");
            check(boss.z<fist(p,false).z-2,"sword hand not behind shield");
            p.sample(Pose.OPEN,0,0,false,0,shield,-1,0,0,1.35f);
            check(p.lean<0&&p.nod<0,"missing recoil");
            p.sample(Pose.OPEN,0,0,false,0,shield,-1,0,0,-1);
            same(rest,p);
        }
    }
    public static void main(String[] args){
        for(int n=10;n<=16;n++)for(boolean press:new boolean[]{false,true})
            for(boolean shield:new boolean[]{false,true})cut(n,press,shield);
        guard();
        System.out.println("ROAD_BLADE_POSE_OK checks="+checks+" frames="+frames+" windup=10..16 lock=5 recovery=13");
    }
}
