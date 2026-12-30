package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.CounterHands.*;
import static cn.crownatlas.CounterFolk.Craft.*;

/** Exercise the same pose curves without a game, player, level or GL context. */
public final class CounterHandsCheck {
    private static int frames;
    private static double closest=99,peak,minFace=99;
    private static CounterFolk.Craft craft;
    private static int id;
    private static float age;

    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why+" "+craft+" #"+id+" at "+age);
    }
    // Vanilla item anchor after ItemInHandLayer's X(-90), Y(180)
    // and its translation, in model pixels relative to each shoulder.
    private static final class Grip {
        double x,y,z;
        void from(int side,double pitch,double yaw,double roll){
            double a=10*sin(pitch)-2*cos(pitch);
            double b=10*cos(pitch)+2*sin(pitch);
            double c=side*cos(yaw)+a*sin(yaw);
            x=5*side+c*cos(roll)-b*sin(roll);
            y=2+c*sin(roll)+b*cos(roll);
            z=a*cos(yaw)-side*sin(yaw);
        }
        // Undo the head rotation before measuring against the bare cube.
        double face(CounterHands p){
            double a=cos(p.tilt)*x+sin(p.tilt)*y;
            double b=cos(p.tilt)*y-sin(p.tilt)*x;
            double q=sin(p.yaw)*a+cos(p.yaw)*z;
            double dx=max(0,abs(cos(p.yaw)*a-sin(p.yaw)*z)-4);
            double dy=max(0,abs(cos(p.pitch)*b+sin(p.pitch)*q+4)-4);
            double dz=max(0,abs(cos(p.pitch)*q-sin(p.pitch)*b)-4);
            return sqrt(dx*dx+dy*dy+dz*dz);
        }
    }
    private static final Grip right=new Grip(),left=new Grip();
    private static void sample(CounterHands p,boolean work){
        p.sample(craft,id,age,work);
        right.from(-1,p.rx,p.ry,p.rz);
        left.from(1,p.lx,p.ly,p.lz);
        closest=min(closest,left.x-right.x);
        check(closest>4.4&&right.x< -1.6&&left.x>1.6,"crossed cuffs");
        minFace=min(minFace,min(right.face(p),left.face(p)));
        check(minFace>2.3,"grip near face");
        check(abs(p.yaw)<.51&&abs(p.tilt)<.16&&abs(p.shift)<.05&&abs(p.turn)<.14&&
                abs(p.lean)<.11&&p.pitch>.03&&p.pitch<.45,"head or chest");
        check(p.rx<0&&p.rx> -2.1&&p.lx<0&&p.lx> -1.56,"arm bounds");
        check(work||p.rx>-.78&&p.lx>-.78,"tool raised at rest");
        frames++;
    }
    private static void sweep(boolean work){
        var p=new CounterHands();
        int length=period(id),blinks=0,rests=0;
        float first=0,last=0;
        for(int k=0;k<=length*4;k++){
            age=k*.25f;
            sample(p,work);
            if(k==0)first=p.rx;
            else peak=max(peak,abs(last-p.rx)*4);
            last=p.rx;
            if(p.blink)blinks++;
            if(abs(p.yaw)>.32&&p.rx>-.79)rests++;
        }
        check(length>=120&&length<=240&&abs(first-last)<.001,"loop");
        check(blinks>=6&&blinks<=14&&rests>=40,"lost blink or glance");
        check(peak<.47,"single-frame snap");
    }

    private static void phrase(){
        var p=new CounterHands();
        int raised=0,strokes=0;
        float minYaw=1,maxYaw=-1,maxRoll=0;
        boolean up=false,writing=false;
        for(int i=0;i<248;i++){
            age=period(id)-offset(id)+period(id)*(i/672f);
            sample(p,true);
            boolean lift=p.rx<(craft==FORGE?-1.15f:craft==GARDEN?-1.36f:-1.43f);
            if(lift&&!up)raised++;
            up=lift;
            boolean pen=p.ry>-.18f;
            if(pen&&!writing)strokes++;
            writing=pen;
            minYaw=min(minYaw,p.ry);maxYaw=max(maxYaw,p.ry);maxRoll=max(maxRoll,p.rz);
            if(craft==SCALE&&i>108&&i<174)check(abs(p.lx+1.308)<.002&&p.yaw<-.155,"pan moving");
        }
        switch(craft){
            case SCALE -> check(raised==1,"pinch");
            case FORGE -> {
                check(raised==2,"hammer");
                for(double top:new double[]{.75,1,1.25}){
                    float angle=CounterTools.stopAngle(id,top);
                    check(angle>0&&angle<1.2,"invalid smith stance");
                    check(abs(CounterTools.faceHeight(id,angle,0)-top)<.00001,"strike height");
                    for(int frame=0;frame<=150;frame++){
                        float lift=(1.245f-angle)*frame/150;
                        check(CounterTools.faceHeight(id,angle,lift)>=top-.00001,"poll clips bench");
                    }
                    for(int hit:new int[]{18,35}){
                        p.sample(FORGE,id,period(id)-offset(id)+period(id)*(hit/168f),true,angle);
                        check(abs(p.rx+angle)<.0001&&abs(p.rz)<.0001,"missed strike");
                    }
                }
            }
            case FINE -> check(raised==1&&maxRoll>.30,"lost rotation");
            case CLERK -> check(strokes==3,"pen");
            case CLOTH -> check(maxYaw-minYaw>.45,"narrow sweep");
            case COLD -> check(raised==1&&maxYaw>.13,"missed flick");
            case GARDEN -> check(raised==2,"weigh");
        }
    }
    public static void main(String[] args){
        for(float skip:new float[]{.09f,.34f,1,1.7f,3.49f}){
            int taps=0;
            for(float time=0;time<1680;time+=skip){
                if(CounterTools.strikes(time,time+skip)!=0)taps++;
            }
            check(taps==40,"lost tap");
        }
        check(CounterTools.strikes(17,22)==0&&CounterTools.strikes(18,18)==0&&
                CounterTools.strikes(Float.NaN,18)==0&&CounterTools.strikes(35,18)==0,"replayed tap");
        for(var action:Wayfarer.Activity.values())check(handled(action)==
                (action==Wayfarer.Activity.WORK||action==Wayfarer.Activity.IDLE),"overridden "+action);
        check(weight(100,0,1)==0&&weight(100,9,1)==1&&weight(100,20,.08f)==0,"walk blend");
        float previous=1;
        for(int d=0;d<=420;d++){
            float radius=d*.1f;
            float w=weight(radius*radius,20,1);
            check(w<=previous&&w>=0&&(radius<24||w==0)&&(radius>19||w==1),"distance fade");
            previous=w;
        }
        for(var job:CounterFolk.Craft.values()){
            craft=job;
            for(id=1;id<=50;id++){
                for(int other=1;other<id;other++)check(period(id)!=period(other),"shared clock");
                sweep(false);sweep(true);phrase();
            }
        }
        System.out.printf(java.util.Locale.ROOT,
                "COUNTER_HANDS_OK kinds=7 people=50 frames=%d handGap=%.2fpx face=%.2fpx maxArm=%.3f rad/tick%n",
                frames,closest,minFace,peak);
    }
}
