package cn.crownatlas;

import java.util.Random;
import static cn.crownatlas.DeckSpar.Action.*;
import static java.lang.Math.*;

/** Offline local-space regression. Compile alongside DeckSpar, SparFloor,
 * ShipFrame and HelmShape with a Java 17 JDK. No Minecraft dependencies. */
public final class DeckSparCheck {
    private static int tests,rounds,approaches,steps,bounds,plots;
    private static double stride;
    private static void require(boolean value,String detail){
        tests++;
        if(!value)throw new AssertionError(detail);
    }
    private static boolean overlap(double c,double s,double x,double z,double w,double h){
        return abs(c*x-s*z)<abs(c)*w+abs(s)*h+.3&&abs(s*x+c*z)<abs(c)*h+abs(s)*w+.3;
    }
    private static void fit(double x,double z,int cargo,int yaw){
        double c=cos(toRadians(yaw)),s=sin(toRadians(yaw));
        boolean ok=!overlap(c,s,x,z-5,.34,.34)&&!overlap(c,s,x,z+5,.34,.34);
        for(var part:new HelmShape[]{HelmShape.WHEEL,HelmShape.POST})
            ok&=!overlap(c,s,x,z-part.v(),part.halfWidth(),part.halfDepth());
        for(int i=0;i<cargo;i++)ok&=!overlap(c,s,x-ShipFrame.crateX(i),z-ShipFrame.crateZ(i),.49,.49);
        for(int side=-1;side<=1;side+=2){
            for(int j=-8;j<=8;j++)ok&=!overlap(c,s,x-side*4.38,z-j,.12,.505);
            for(int end=-1;end<=1;end+=2)for(int j=9;j<=12;j++)
                ok&=!overlap(c,s,x-side*(12.38-j),z-j*end,.18,.51);
            ok&=!overlap(c,s,x,z-side*12.39,.5,.11);
        }
        if(!ok)throw new AssertionError("part contact at "+x+","+z+" load="+cargo+" yaw="+yaw);
        bounds++;
    }
    private static void parts(){
        for(int cargo=0;cargo<=6;cargo++)for(int x=-12;x<=12;x++)for(int z=-42;z<=42;z++){
            if(SparFloor.walkable(.25*x,.25*z,cargo))
                for(int a=0;a<90;a+=3)fit(.25*x,.25*z,cargo,a);
        }
    }
    private static final double[][] PEOPLE={{2.75,-6.5},{0,-9.25},{-2.75,2.75},{2.75,6.5}};
    private static void scene(DeckSpar d,int load,double x,double z,boolean crew){
        d.floor.scene(load,x,z);
        if(crew)for(var p:PEOPLE)d.floor.avoid(p[0],p[1]);
    }
    private static void safe(DeckSpar d,int cargo,double oldX,double oldZ,double x,double z,boolean crew){
        var f=d.floor;
        double step=hypot(f.x-oldX,f.z-oldZ);
        require(step<=.11000001,"teleport");
        require(hypot(f.x-x,f.z-z)>=min(.91,hypot(oldX-x,oldZ-z))-1e-7,"walked through player");
        if(crew)for(var p:PEOPLE)require(hypot(f.x-p[0],f.z-p[1])>=.91,"walked through crew");
        require(SparFloor.walkable(f.x,f.z,cargo),"unsafe feet");
        if(step>0){
            steps++;
            stride=max(step,stride);
            fit(f.x,f.z,cargo,steps%90);
        }
    }
    // The same state transitions and 450 tick deadline as voyage_watch.
    private static void bout(int cargo,double x,double z,boolean defend){
        var d=new DeckSpar(0);
        scene(d,cargo,x,z,true);
        require(d.place(x,z),"place");
        int score=0,wounds=0,parries=0,block=0,raises=0,since=99;
        float heading=d.yaw;
        double lockU=0,lockV=0;
        int moved=0;
        for(int t=0;t<450;t++){
            var f=d.floor;
            if(defend&&block==0&&d.windup==0&&d.counter==0&&hypot(f.x-x,f.z-z)<2.95&&f.open(x,z))block++;
            if(defend&&d.counter>0&&since==3){
                require(hypot(f.x-x,f.z-z)<2.95&&f.open(x,z),"unreachable counter");
                score++;d.counter=0;
                if(score==3)break;
            }
            double a=f.x,b=f.z;
            scene(d,cargo,x,z,true);
            var act=d.play(x,z,true,defend,score,block,d.windup,d.counter);
            safe(d,cargo,a,b,x,z,true);
            since++;
            if(act==STEP)moved++;
            if(act==RAISE){
                require(raises==0||since>=19,"no recovery");
                require(d.windup==20-2*score&&f.open(x,z)&&hypot(x-f.x,z-f.z)<2.45,"tell");
                heading=d.yaw;lockU=f.x;lockV=f.z;raises++;
            }
            if(act==WINDUP)require(f.x==lockU&&f.z==lockV&&heading==d.yaw,"tracked after commitment");
            if(act==PARRY){parries++;since=0;require(d.counter==22,"parry opening");}
            if(act==HIT){wounds++;since=0;if(wounds==3)break;}
        }
        require(raises==3&&moved>0&&(defend?score==3&&wounds==0&&parries==3&&block==1:
                score==0&&wounds==3&&parries==0),"failed bout "+x+","+z+" defend="+defend+" score="+score+
                " wounds="+wounds+" at="+d.floor.x+","+d.floor.z);
        plots+=d.floor.plots;
        rounds++;
    }
    private static void route(double a,double b,double x,double z,int cargo,boolean crew){
        var d=new DeckSpar(0);
        scene(d,cargo,x,z,crew);
        var f=d.floor;
        f.x=a;f.z=b;
        for(int t=0;t<300;t++){
            double u=f.x,v=f.z;
            var act=d.play(x,z,true,false,0,0,d.windup,d.counter);
            safe(d,cargo,u,v,x,z,crew);
            if(act==RAISE){
                require(f.open(x,z)&&hypot(x-f.x,z-f.z)<2.44,"struck behind obstacle");
                approaches++;plots+=f.plots;return;
            }
        }
        throw new AssertionError("no route "+a+","+b+" -> "+x+","+z+" now "+f.x+","+f.z+" plots="+f.plots);
    }
    private static void cover(){
        var d=new DeckSpar(1);
        var f=d.floor;
        f.scene(6,1.5,5);
        f.x=-1.5;f.z=5;
        require(!f.open(1.5,5),"mast");
        f.x=1.5;f.z=-4;
        require(!f.open(3.95,-4),"crate");
        f.x=-1.25;f.z=-8;
        require(!f.open(1.25,-8),"helm");
        f.x=-1;f.z=1;
        f.avoid(0,1);
        require(!f.open(1,1),"spectator");
        for(int i=0;i<120;i++){
            f.scene(6,-1,-8);
            require(d.play(-1,-8,true,false,0,0,0,0)==GUARD,"pursued across deck");
            f.scene(6,1,1);
            require(d.play(1,1,false,false,0,0,0,0)==GUARD,"blind swing");
        }
        for(int i=0;i<50&&d.windup==0;i++)d.play(1,1,true,false,0,0,0,0);
        require(d.windup==20,"no challenge");
        int n=0;
        while(d.windup>0){
            double z=1+min(1.10,++n*.11);
            f.scene(6,1,z);
            var act=d.play(1,z,true,false,0,0,d.windup,0);
            if(d.windup==0)require(act==EVADE&&d.counter==16,"missed sidestep");
        }
    }
    private static int read(double approach,boolean block){
        var d=new DeckSpar(0);
        var f=d.floor;
        f.x=-1;f.z=1;
        for(int t=1;t<=70;t++){
            double x=1.05-approach*min(5,max(0,t-17));
            f.scene(0,x,1);
            var act=d.play(x,1,true,false,0,block?1:0,0,0);
            if(act==RAISE)return t;
        }
        throw new AssertionError("no response");
    }
    private static void visitor(){
        var d=new DeckSpar(0);
        var f=d.floor;
        f.x=-1;f.z=1;
        f.scene(6,1,1);
        for(int t=0;t<60&&d.windup==0;t++)d.play(1,1,true,false,0,0,0,0);
        require(d.windup==20,"no initial tell");
        f.avoid(0,1);
        while(d.windup>0){
            var act=d.play(1,1,true,true,0,0,d.windup,0);
            if(d.windup==0)require(act==EVADE&&d.counter==16,"hit through visitor");
        }
        for(int t=15;t>=0;t--){
            d.play(1,1,true,false,0,0,0,d.counter);
            require(f.x==-1&&f.z==1&&d.counter==t,"recovered before opening expired");
        }
        int hit=0;
        // A second player repeatedly crosses the aisle. Even if they walk
        // into the opponent, the next footstep must increase separation.
        for(int t=0;t<4000;t++){
            double x=2.5*cos(t*.023),z=1.35+1.3*sin(t*.041),ax=2.8*cos(t*.037),az=1+.9*sin(t*.023);
            f.scene(6,x,z);
            f.avoid(ax,az);
            double a=f.x,b=f.z;
            var act=d.play(x,z,true,false,0,0,d.windup,d.counter);
            require(hypot(f.x-ax,f.z-az)>=min(.91,hypot(a-ax,b-az))-1e-7,"crossed visitor");
            if(act==HIT){require(f.open(x,z),"tag behind a visitor");hit++;}
            safe(d,6,a,b,x,z,false);
        }
        require(hit>0,"never engaged moving partner");
        require(f.plots<500,"excessive replanning "+f.plots);
        plots+=f.plots;
    }
    public static void main(String[] args){
        parts();cover();visitor();
        int rush=read(.085,false),wait=read(0,false),retreat=read(-.075,false),reply=read(0,true);
        require(rush<wait&&reply<wait&&wait<retreat,"uniform timers");
        System.out.println("First raise: rush="+rush+" earlyBlock="+reply+" stationary="+wait+" retreat="+retreat);
        for(int cargo=0;cargo<=6;cargo++){
            for(double z=3.65;z<=6;z+=.25)for(double x=-3.05;x<=-2.45;x+=.15){
                if(hypot(x+2.75,z-2.75)<.94)continue;
                bout(cargo,x,z,false);
                bout(cargo,x,z,true);
            }
            route(-1.5,5,1.5,5,cargo,true);
            route(-1.5,-5,1.5,-5,cargo,true);
            route(-1.5,-8,1.5,-8,cargo,true);
            route(-2.75,7.75,2.75,7.75,cargo,true);
            route(2.75,-6,2.75,0,cargo,false);
        }
        var r=new Random(413);
        for(int k=0;k<800;k++){
            int load=r.nextInt(7);
            double a=r.nextInt(-12,13)*.25,b=r.nextInt(-42,43)*.25;
            double x=r.nextInt(-12,13)*.25,z=r.nextInt(-42,43)*.25;
            if(!SparFloor.walkable(a,b,load)||!SparFloor.walkable(x,z,load)||
                    hypot(a-x,b-z)>6.8||hypot(a-x,b-z)<1.8){k--;continue;}
            route(a,b,x,z,load,false);
        }
        System.out.printf("DeckSparCheck tests=%d rounds=%d routed=%d plots=%d checks=%d steps=%d stride=%.3f%n",
                tests,rounds,approaches,plots,bounds,steps,stride);
    }
}
