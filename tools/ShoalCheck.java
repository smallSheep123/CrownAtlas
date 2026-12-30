package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.StormWake.*;
import static cn.crownatlas.Sounding.*;

/** Production relief, real rudder and recovery loop. No client, forced
 * chunks, synthetic course positions, changed speed or temporary save. */
public final class ShoalCheck {
    private static final int[] LEGS={45,54,67,76,78,87};
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static int depth(int x,int z,int cap){return min(cap,max(0,Relief.SEA-Atlas.at(x,z).bed()));}
    private static ShipFrame frame(VesselCourse c){return ShipFrame.of(c.x(),c.z(),c.yaw());}
    private static double offset(VesselCourse c){
        var p=SailingLane.between(c.from(),c.to()).at(c.progress());
        return hypot(c.x()-p.x(),c.z()-p.z());
    }
    private static VesselCourse advance(VesselCourse c){
        var n=c.tick();check(!n.anchor()||n.arrived()||c.anchor(),"unintended chart stop");return n;
    }
    private static VesselCourse depart(int leg){
        return VesselCourse.start(leg/10,leg%10).order(false,2,0,false);
    }
    // Every chart position is farther than a full bow + corner from the
    // complete support of the bottom function, even between adjacent ticks.
    private static void lanes(){
        int ticks=0;
        double gap=Double.POSITIVE_INFINITY;
        for(int leg:LEGS){
            var c=depart(leg);
            for(int n=0;!c.arrived();n++){
                check(n<60000,"autopilot stranded");
                c=advance(c);ticks++;
                var site=Shoal.near((int)floor(c.x()),(int)floor(c.z()),70);
                if(site==null)continue;
                for(int x=site.x-30;x<=site.x+30;x++)for(int z=site.z-30;z<=site.z+30;z++){
                    double r=hypot(c.x()-x-.5,c.z()-z-.5);
                    if(r<gap&&Shoal.bed(x,z,-64)>-64)gap=r;
                }
            }
        }
        check(gap>15,"a ridge enters an automatic service");
        System.out.printf("SHOAL_LANES services=%d ticks=%d gap=%.2f%n",LEGS.length,ticks,gap);
    }
    private static VesselCourse anchor(int leg,int start,int first,int second,int mid,int sign){
        var c=depart(leg);
        while(c.progress()<start)c=advance(c);
        if(leg==67){c=c.order(true,2,0,false);for(int i=0;i<7;i++)c=advance(c);}
        for(int t=0;t<first+second+mid;t++){
            if(t==0)c=c.order(true,2,sign,false);
            if(t==first)c=c.order(true,2,-sign,false);
            if(t==first+second)c=c.order(true,2,0,false);
            c=advance(c);check(!c.atRisk(),"turn exceeded safe return");
        }
        c=c.order(true,0,0,true);
        for(int t=0;t<34;t++)c=advance(c);
        c=c.handover(false);
        check(waters(c)&&c.speed()==0&&c.anchor()&&advance(c).equals(c),"unstable anchor");
        return c;
    }
    private static int resume(VesselCourse c){
        c=c.order(false,2,0,false);
        for(int t=1;t<=1000;t++){
            c=advance(c);
            if(offset(c)<.05&&c.speed()>.25)return t;
        }
        throw new AssertionError("cannot return to course");
    }
    private static Reading castAt(VesselCourse c,int side){
        var cast=cast(frame(c),side,ShoalCheck::depth);
        check(cast!=null&&cast.ready(cast.fall()),"no lead");
        var reading=reel(cast,c,ShoalCheck::depth);
        check(reading!=null&&reading.depth()==cast.depth(),"bad direct depth");
        return reading;
    }
    private static int steer(VesselCourse c,int key){
        // B resumes on automatic pilot. Retake after twelve ticks.
        c=c.order(false,2,0,false);
        double distance=0;int min=100;
        for(int t=0;t<300&&distance<69;t++){
            if(t==12)c=c.order(true,2,0,false);
            if(t==78)c=c.order(true,2,key,false);
            var next=advance(c);
            distance+=hypot(next.x()-c.x(),next.z()-c.z());c=next;
            var f=frame(c);
            for(int u=-4;u<=4;u+=2)min=min(min,depth((int)floor(f.wx(u,0)),(int)floor(f.wz(u,0)),100));
        }
        check(distance>=69&&resume(c)>0,"unsafe manual recovery");
        return min;
    }
    private static void pilot(){
        var inlet=anchor(45,370,101,0,0,-1);
        var inner=castAt(inlet,1);
        check(near(inner.depth(),inner.advice())&&inner.ahead()==0,"blind shoal must report the actual lead only");
        check(!near(0,Advice.DEEP)&&!near(-1,Advice.DEEP)&&!near(6,Advice.DEEP),"phantom shallows");
        var salt=anchor(67,315,64,21,7,-1);
        var reading=castAt(salt,1);
        check(reading.depth()>=3&&reading.depth()<=5&&reading.advice()==Advice.SHOAL,"short trial failed");
        System.out.println("SHOAL_INLET natural="+inner+" recovery="+resume(inlet)+" short="+reading+" recovery="+resume(salt));
        for(int leg:new int[]{45,87}){
            int duration=leg==45?76:70;
            var c=anchor(leg,leg==45?3065:3230,duration,duration,25,1);
            var bar=castAt(c,-1);
            int port=steer(c,-1),starboard=steer(c,1);
            check(bar.advice()==Advice.PORT&&bar.depth()>12&&bar.ahead()<=5&&bar.ahead()>=3&&
                    port>=12&&starboard>=3&&starboard<=5,"unreachable advice "+bar+" actual "+port+"/"+starboard);
            System.out.println("SHOAL_TURN leg="+leg+" "+bar+" left="+port+" right="+starboard+" auto="+resume(c));
        }
    }
    private static final class Water implements HarbourWash.Sounding,Ink {
        boolean ready=true;
        int vertices,queries;
        int missingX=Integer.MAX_VALUE,missingZ;
        public boolean ready(int x,int z){queries++;return ready&&((x>>4)!=missingX||(z>>4)!=missingZ);}
        public int sample(int x,int z){throw new AssertionError();}
        public boolean light(int x,int y,int z){throw new AssertionError();}
        public void point(double x,double y,double z,int tone,double alpha){
            check(((int)floor(x)>>4)!=missingX||((int)floor(z)>>4)!=missingZ,"crossed chunk seam");
            int d=depth((int)floor(x),(int)floor(z),6);
            check(d>=1&&d<=5&&y>SURFACE&&y<64.4&&alpha>0&&alpha<=1,"foam on deep or unloaded water");
            vertices++;
        }
    }
    private static void breakers(){
        for(var b:Shoal.values()){
            int cells=0;
            for(int x=b.x-30;x<=b.x+30;x++)for(int z=b.z-30;z<=b.z+30;z++){
                if(Shoal.bed(x,z,-64)==-64)continue;
                var a=Atlas.at(x,z);
                check(!a.reserved()&&!a.road()&&!a.span()&&!a.quay()&&!a.spur()&&a.grade()>=0&&a.grade()<1,"land use");
                check(HarbourWash.near(x,68,z)==null&&SeaOutlook.nearest(x,z,106)==null,"shore overlap");
                if(a.bed()>=Relief.SEA-5&&b.crest(x,z))cells++;
            }
            check(cells>240,"missing crest");
            for(int mode:new int[]{FULL,LOW}){
                var sea=new Water();var comb=new ShoalBreak(b);int peak=0;
                for(int t=0;t<96;t++){
                    if(t==81)sea.ready=false;
                    Sounding.Columns cols=t<57?ShoalCheck::depth:(x,z,k)->k;
                    comb.tick(cols,mode,t,.5,0);
                    sea.vertices=sea.queries=0;
                    if(t>=28&&t<55){
                        sea.missingX=(b.x+t%16-8)>>4;sea.missingZ=(b.z+t%22-11)>>4;
                    }else sea.missingX=Integer.MAX_VALUE;
                    comb.emit(sea,sea,mode,.4,b.x,69,b.z-45,0,-.12,.99);
                    check(sea.queries<=6&&sea.vertices==comb.foam*4&&comb.probes<=(mode==FULL?8:4)&&
                            comb.foam<=(mode==FULL?96:24),"foam budget");
                    if(t>69)check(comb.foam==0,"stale old-save foam");
                    peak=max(peak,comb.foam);
                }
                check(peak>9,"indistinct marker");
                for(int i=0;i<16;i++)comb.tick(ShoalCheck::depth,mode,130+i,1,1);
                comb.emit(sea,sea,mode,.3,b.x,69,b.z-45,0,-.12,.99);
                check(comb.foam==0,"unloaded reef");
                System.out.println("SHOAL_FOAM site="+b+" mode="+mode+" columns="+cells+" peak="+peak);
            }
        }
    }
    public static void main(String[] args){
        pilot();breakers();lanes();
        System.out.println("SHOAL_OK");
    }
}
