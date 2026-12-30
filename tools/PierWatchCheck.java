package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.PierWatch.*;

/** Verify the address book and complete rounds without loading game classes.
 * AtlasSmokePierWatch additionally checks the generated lights and footing. */
public final class PierWatchCheck {
    private PierWatchCheck(){}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static boolean lampAt(int u,int v){
        if(abs(u)==4)return v==158;
        if(abs(u)==18)return v==166||v==172;
        if(u==0)return v==172;
        if(u==-30||u==-24)return v==216||u==-30&&PierLights.add(u,v);
        if(u==32||u==26)return PierLights.add(u,v);
        return false;
    }
    private static void verify(Round job){
        var h=HarbourPlan.ALL[job.port()];
        var r=job.route();var path=job.path();
        check(round(r.id())==job&&r.night()==0&&r.role()==Wayfarer.Role.TRAVELLER,"resident");
        int at=0,goals=0,steps=0;
        double distance=0;
        do{
            int goal=job.next(at);
            if(goal!=0)goals++;
            while(at!=goal){
                int i=r.next(at,goal);
                check(i!=at&&++steps<=path.length*2,"cycle");
                var a=path[at];var b=path[i];var s=r.stops()[i];
                check(s.y()==66&&s.x()==h.x(b.u(),b.v())&&s.z()==h.z(b.u(),b.v()),"rotation");
                double length=hypot(a.u()-b.u(),a.v()-b.v());
                check(length>=1&&length<=12,"leg length");
                distance+=length;
                for(int k=0;k<=48;k++){
                    double u=a.u()+(b.u()-a.u())*k/48.,v=a.v()+(b.v()-a.v())*k/48.;
                    check(!(u>=-25&&u<=-16&&abs(v-200)<4),"live gangway");
                    check(!(u<=-30&&abs(v-186)<2||u>=32&&abs(v-179)<2),"moored ship access");
                }
                at=i;
            }
            if(goal!=0){
                var p=path[goal];var s=r.stops()[goal];
                check(abs(p.du())+abs(p.dv())==1&&lampAt(p.u()+p.du(),p.v()+p.dv()),"not a lamp");
                double yaw=toRadians(s.facing());
                check(abs(-sin(yaw)-h.ux*p.du())<.01&&abs(cos(yaw)-h.vz*p.dv())<.01,"facing");
            }
        }while(at!=0);
        check(goals>=2&&goals<=3&&distance>=41&&distance<=154,"round extent");
        System.out.printf(java.util.Locale.ROOT,"PIER_ROUND port=%d lamps=%d metres=%.2f legs=%d%n",job.port(),goals,distance,steps);
    }
    public static void main(String[] args){
        check(port("pierlamp/0")==0&&port("pierlamp/60")==0&&port("harbour/6")==0,"address overlap");
        check(ROUNDS.length==5,"coastal ports");
        for(int i=4;i<=8;i++)verify(round("pierlamp/"+i));
        check(!duty(3100,true)&&!duty(10900,false)&&duty(11400,true)&&!duty(11400,false)&&
                duty(13000,false)&&duty(20500,true)&&!duty(23000,true),"hours");
        check(pace(true)>pace(false)&&pause(0,true)>pause(0,false),"weather");
        check(lift(24)==1&&bend(66)==1&&pause(2,true)>=84&&lift(0)==0&&bend(86)==0,"gesture");
        for(int t=0;t<=108;t++)check(lift(t)+bend(t)<=1&&abs(lift(t)-lift(t-1))<.105&&
                abs(bend(t)-bend(t-1))<.12,"jerk");
        System.out.println("PIER_WATCH_OK");
    }
}
