package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static java.lang.Math.*;

/** Headless regression for the very same geometry stream consumed by the renderer. */
public final class StormWakeCheck implements StormWake.Ink {
    private static final double CENTRE=-16394.25;
    private final int[] count=new int[6];
    private int vertices,peak;
    private double x,z,c,s,light,splash,farStern,sternLeft,sternRight;
    private int direction;
    private static void check(boolean pass,String message){if(!pass)throw new AssertionError(message);}
    public void point(double wx,double y,double wz,int tone,double alpha){
        double u=(wx-x)*c+(wz-z)*s,v=direction*((wz-z)*c-(wx-x)*s);
        check(alpha>=0&&alpha<=1,"invalid opacity");
        check(abs(u)<18&&abs(v)<27,"detached wave");
        if(tone>=RAIN){
            check(y>=67&&y<=67.11&&abs(u)>=2&&abs(u)<4.42&&abs(v)<7.5,"deck clearance");
            check(tone!=SHEEN||y==67,"floating wet patch");
        }else{
            check(y>SURFACE&&y<66.05,"height exceeds freeboard");
            if(tone==SPRAY){check(v>2.5&&v<11.6&&abs(u)<6.6,"spray off bow");splash+=alpha;}
            if(v< -19&&tone==FROTH){sternLeft=min(sternLeft,u);sternRight=max(sternRight,u);}
            farStern=min(farStern,v);
            light+=alpha;
        }
        vertices++;count[tone]++;
    }
    private int frame(StormWake wake,int mode,double distance,double x,double z,double yaw,double partial){
        java.util.Arrays.fill(count,0);
        this.x=x;this.z=z;c=cos(toRadians(yaw));s=sin(toRadians(yaw));direction=wake.direction();
        light=splash=farStern=sternLeft=sternRight=0;vertices=0;
        wake.emit(this,mode,partial,distance,x,z,yaw);
        check(vertices%4==0&&vertices<=4*MAX_QUADS,"quad budget");
        peak=max(peak,vertices/4);
        return vertices/4;
    }
    private StormWake run(int seed,double speed,double rain,double angle,int water){
        var wake=new StormWake(seed);
        for(int i=0;i<64;i++)wake.tick(CENTRE,i*speed,0,speed,.9+rain*.8,false,rain,rain,angle,water);
        return wake;
    }
    private void cases(){
        var wake=run(13,.5,1,0,255);
        int full=frame(wake,FULL,3,CENTRE,31.5,0,1);
        double fast=light,storm=splash;
        check(count[SHEEN]==56&&count[SPRAY]==112&&storm>0&&light>0,"wet close detail");
        check(farStern< -24&&farStern> -25.1,"wake length");
        int low=frame(wake,LOW,3,CENTRE,31.5,0,1);
        check(low<full/2&&count[SPRAY]==0&&count[RAIN]==0&&count[CREST]>0,"decreased particles");
        check(frame(wake,NONE,3,CENTRE,31.5,0,1)==0,"minimal particles");
        check(frame(wake,FULL,34,CENTRE,31.5,0,1)==0,"storm range");
        check(frame(wake,FULL,28,CENTRE,31.5,0,1)>0&&count[SHEEN]==0&&count[SPRAY]==0,"distance detail");
        var dry=run(13,.5,0,0,255);
        frame(dry,FULL,1,CENTRE,31.5,0,1);
        check(count[RAIN]+count[SHEEN]==0&&splash<storm,"dry wind");
        check(frame(dry,FULL,48,CENTRE,31.5,0,1)==0,"clear range");
        check(wake.bias()>.9&&run(13,.5,1,PI,255).bias()<-.9,"relative wind");
        frame(run(13,.09,0,0,255),FULL,2,CENTRE,5.67,0,1);
        check(light<fast*.35&&light>0,"speed modulation");
        frame(run(13,.5,0,0,0),FULL,2,CENTRE,31.5,0,1);
        check(vertices==0,"no water");
        var reverse=run(13,-.5,0,0,255);
        frame(reverse,FULL,2,CENTRE,-31.5,0,1);
        check(reverse.direction()==-1&&splash>0&&farStern< -24,"astern");
        reverse.tick(CENTRE,-31.4,0,.03,1,false,0,0,0,255);
        check(frame(reverse,FULL,0,CENTRE,-31.4,0,1)==0,"reversing left a streak");
        dry.tick(CENTRE,200,0,.5,1,false,0,0,0,255);
        check(frame(dry,FULL,0,CENTRE,200,0,1)==0,"camera cut");
        dry=run(13,.5,0,0,255);
        for(int i=0;i<22;i++)dry.tick(CENTRE,31.5,0,.5,1,false,0,0,0,255);
        check(frame(dry,FULL,0,CENTRE,31.5,0,1)==0,"motionless ship");
        var braking=run(31,.5,0,0,255);
        double zBrake=31.5;
        for(int i=1;i<=60;i++){
            double speed=max(.5-i*.009,0);
            double before=braking.power();
            braking.tick(CENTRE,zBrake+=speed,0,speed,.78,speed<.025,0,0,0,255);
            check(braking.power()<=before,"foam grew during braking");
            if(i==20)check(braking.power()>.6,"anchor cut wave while ship was still moving");
        }
        check(frame(braking,FULL,0,CENTRE,zBrake,0,1)==0,"braking wake lingered");
        for(int i=1;i<=241;i++){
            wake.tick(CENTRE,31.5,0,0,1,true,0,0,0,255);
            frame(wake,FULL,2,CENTRE,31.5,0,1);
            if(i==5)check(light>0&&light<fast,"stop ease");
            if(i==19)check(light==0&&count[SHEEN]==56&&count[RAIN]==0,"settle");
        }
        check(wake.wet()==0&&vertices==0,"drying deck");
        wake.clear();check(wake.count()==0,"history release");
        double one=turn(1),other=turn(-1);
        check(one*other<0&&abs(one)>2&&abs(other)>2,"rigid tail");
        long start=System.nanoTime();int frames=0,impacts=0;
        for(int j=0;j<61;j++){
            var test=new StormWake(j);
            double x=CENTRE,z=12000,yaw=179;
            for(int i=0;i<140;i++){
                double before=yaw;
                yaw=IEEEremainder(yaw+1.8*sin(i*.044+j),360);
                double dx=-sin(toRadians(yaw))*.5,dz=cos(toRadians(yaw))*.5;
                test.tick(x+=dx,z+=dz,yaw,.5,1.68,false,1,1,j*.24,255);
                for(double p:new double[]{0,.5,1}){
                    frame(test,FULL,6,x-dx*(1-p),z-dz*(1-p),before+IEEEremainder(yaw-before,360)*p,p);
                    impacts+=count[RAIN];frames++;
                }
            }
        }
        check(impacts>0,"missing raindrop impacts");
        check(2*MAX_QUADS*4*24<=65536,"batch budget");
        checkFoam();
        System.out.printf(java.util.Locale.ROOT,"STORM_WAKE_OK frames=%d full=%d low=%d max=%d/%d dualBuffer=%d/65536 bytes curvedTail=%.2f/%.2f elapsed=%.1f ms%n",
                frames,full,low,peak,MAX_QUADS,2*peak*4*24,one,other,(System.nanoTime()-start)/1e6);
    }
    private static void checkFoam(){
        for(int t=4;t<16;t++){
            int bright=0,gaps=0;
            for(int y=0;y<32;y++)for(int x=0;x<32;x++){
                int a=StormFoam.pixel((t&3)*32+x,(t>>2)*32+y)>>>24;
                if(x==0||y==0||x==31||y==31)check(a<4,"tile edge");
                if(a>=181)bright++;
                if(a<=30)gaps++;
            }
            check(gaps>110&&bright>12&&bright<560,"foam coverage "+t+" "+bright+" "+gaps);
        }
    }
    private double turn(double turn){
        var wake=new StormWake(13);double x=CENTRE,z=0,yaw=0;
        for(int i=0;i<64;i++){
            yaw+=turn;x-=sin(toRadians(yaw))*.5;z+=cos(toRadians(yaw))*.5;
            wake.tick(x,z,yaw,.5,1,false,.2,0,0,255);
        }
        frame(wake,FULL,5,x,z,yaw,1);
        return (sternLeft+sternRight)*.5;
    }
    public static void main(String... args){new StormWakeCheck().cases();}
}
