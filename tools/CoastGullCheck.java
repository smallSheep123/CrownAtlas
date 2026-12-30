package cn.crownatlas;

import static cn.crownatlas.CoastGulls.*;
import static java.lang.Math.*;
import cn.crownatlas.PortGulls.Pose;

/** Dry survey, no Minecraft bootstrap. Includes both directions of each passage. */
public final class CoastGullCheck {
    private CoastGullCheck(){}
    private static long samples,skim,dip,perch,soar,flap;
    private static double speed,turn,gap=100,spread,nearLane=1000;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static void trace(Bank site,int mode){
        var birds=new CoastGulls(site);
        var p=new Pose();var q=new Pose();var a=new Pose();var b=new Pose();
        int wet=0;
        for(int t=0;t<3200;t++){
            int k=t%940;
            float rain=mode==1?(float)max(0,min(1,min((k-110)*.01,(750-k)*.01))):0;
            float thunder=mode==1?(float)max(0,min(1,min((k-180)*.01,(682-k)*.01))):0;
            long clock=17381L*mode+t;
            birds.step(clock,rain,thunder,mode==2&&t%109<17);
            birds.sample(p,false,clock);birds.sample(q,true,clock);
            if(t>0){move(p,a);move(q,b);}
            a.between(p,p,0);b.between(q,q,0);
            gap=min(gap,hypot(p.y-q.y,hypot(p.u-q.u,p.v-q.v)));
            if(p.y>64.28&&p.y<64.55&&p.spread>.95)skim++;
            if(p.floatOnWater>.99&&p.peck>.85&&p.y<63.82)dip++;
            if(birds.perched()){
                check(p.y==site.y()&&p.u==0&&p.v==0&&p.spread==0,"bad landing");
                perch++;
            }
            if(q.row<.03)soar++;
            if(q.row>.94)flap++;
            wet=roost(rain,thunder)?wet+1:0;
            if(wet>320)check(birds.perched(),"storm flight");
            if(thunder>=.33f||rain>=.67f)check(pair(rain,thunder)==0,"storm company");
        }
    }
    private static void move(Pose p,Pose a){
        samples++;
        speed=max(speed,hypot(hypot(a.u-p.u,a.v-p.v),a.y-p.y));
        turn=max(turn,abs(IEEEremainder(p.yaw-a.yaw,2*PI)));
        spread=max(spread,abs(p.spread-a.spread));
        check(p.y>63.74&&p.y<=79&&abs(p.roll)<=.54&&p.spread>=0&&p.spread<=1,"pose");
        check(Double.isFinite(p.pitch)&&Double.isFinite(p.head)&&Double.isFinite(p.wing),"animation");
    }
    private static void navigation(){
        int count=0;
        for(int x=4;x<=8;x++)for(int y=4;y<=8;y++){
            var lane=SailingLane.between(x,y);
            if(lane==null)continue;
            count++;
            int visited=0;
            for(var site:BANKS){
                double mid=lane.project(site.x()+.5,site.z()+.5,lane.length()*.5);
                var at=lane.at(mid);
                if(hypot(at.x()-site.x(),at.z()-site.z())>90)continue;
                visited++;
                for(int offset=0;offset<650;offset+=43){
                    var birds=new CoastGulls(site);
                    var p=new Pose();
                    for(int t=-offset;t<445;t++){
                        birds.step(t+offset,0,0,false);
                        if(t<0)continue;
                        at=lane.at(mid+(t-222)*.5);
                        var deck=ShipFrame.of(at.x(),at.z(),at.yaw());
                        for(int i=0;i<2;i++){
                            birds.sample(p,i!=0,t+offset);
                            double u=deck.u(site.x(p),site.z(p)),v=deck.v(site.x(p),site.z(p));
                            nearLane=min(nearLane,hypot(u,v));
                            check(!PortGulls.inSails(u,v,p.y),"sail collision at "+site.id());
                        }
                    }
                }
            }
            check(visited>=4,"missing coastal birds on a passage");
        }
        check(count==6,"passage directions");
    }
    private static long bench(){
        var birds=new CoastGulls(BANKS[0]);
        var a=new Pose();var b=new Pose();
        double sum=0;
        long start=System.nanoTime();
        for(int t=0;t<100000;t++){
            birds.step(t,0,0,false);
            birds.sample(a,false,t);birds.sample(b,true,t);
            sum+=a.u+b.v+a.pitch+b.row+a.roll+b.yaw;
        }
        check(sum>0,"empty sample");
        return (System.nanoTime()-start)/100000;
    }
    public static void main(String[] args){
        int ports=0;
        for(var s:BANKS){
            if(s.id()<0)ports++;
            else{
                var island=SeaOutlook.byId(s.id());
                var plan=SeaOutlookPlan.of(island);
                int col=SeaOutlookPlan.column(island.u(s.x(),s.z()),island.v(s.x(),s.z()));
                int y=SeaOutlookPlan.TOP;
                while(y>SeaOutlookPlan.BOTTOM&&plan.get(col,y)==SeaOutlookPlan.Tile.SKIP)y--;
                check(y+64==s.y(),"perch height at "+s.id());
                check(plan.get(col,y)==(island.form()==SeaOutlook.Form.ROOST?
                        SeaOutlookPlan.Tile.CHALK:SeaOutlookPlan.Tile.CLOTH),"perch block");
            }
            check(near(s.x(),s.z())==s&&abs(s.hand())==1,"anchor");
            for(int mode=0;mode<3;mode++)trace(s,mode);
        }
        check(ports==5&&BANKS.length==12&&near(0,0)==null,"grounds");
        check(fade(1)==0&&fade(88)==1&&fade(92)==.5&&fade(96)==0,"range");
        check(guard(55,55)==0&&guard(55,35)==1,"crosshair");
        check(skim>0&&dip>0&&perch>0&&soar>0&&flap>0,"missing gesture");
        System.out.printf(java.util.Locale.ROOT,
            "COAST_MOTION n=%d skim=%d dip=%d perch=%d glide=%d beat=%d max=%.3fm/s turn=%.2fdeg spread=%.3f gap=%.2f%n",
            samples,skim,dip,perch,soar,flap,speed*20,toDegrees(turn),spread,gap);
        check(speed<.5&&turn<toRadians(16)&&spread<.16&&gap>2,"discontinuity");
        navigation();
        bench();
        System.out.printf(java.util.Locale.ROOT,"COAST_GULL_OK banks=%d minLane=%.2f cpuNsPerPair=%d%n",
                BANKS.length,nearLane,bench());
    }
}
