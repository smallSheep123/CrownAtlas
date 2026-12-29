package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

public final class EscortCourseCheck {
    private static void require(boolean test,String message){if(!test)throw new AssertionError(message);}
    private static long ticks;
    private static double tight=100,maxStep,maxTurn;
    static VesselCourse slot(SailingLane l,double m){
        var p=l.at(m);
        return new VesselCourse(l.from(),l.to(),m,p.x(),p.z(),p.yaw(),.5,0,false,2,false,0);
    }
    private static void voyage(int from,int to){
        var l=SailingLane.between(from,to);
        int left=0,right=0,full=0,possible=0,early=0;
        double first=-1;
        for(double m:new double[]{0,150,311,l.length()-130,l.length()-309})
            require(EscortCourse.plan(slot(l,m),1)==null,"port exercise");
        for(double m=325.305943901035;m<l.length()-576;m+=137){
            possible++;
            int side=possible%2==0?-1:1;
            var c=slot(l,m);
            var run=EscortCourse.plan(c,side);
            if(run==null)continue;
            if(run.side<0)left++;else right++;
            if(first<0)first=m;
            int phase=0;
            double slant=0;
            for(int i=0;i<=run.duration();i++){
                var p=run.pose();
                require(EscortHull.of(p).charted(),"chart exclusion");
                var f=l.at(c.progress());
                double gap=EscortCourse.separation(f,p);
                tight=min(gap,tight);
                require(gap>=EscortCourse.GAP,"collision");
                if(p.phase().ordinal()!=phase)require(p.phase().ordinal()==++phase,"phase order");
                if(phase==2)slant=max(slant,abs(IEEEremainder(p.yaw()-f.yaw(),360)));
                if(phase==3)require(abs(gap-2)<.002,"flank station");
                if(i==run.duration())break;
                c=c.tick();
                require(run.advance(c),"failed advance at "+c);
                maxStep=max(maxStep,p.distance(run.pose()));maxTurn=max(maxTurn,p.turn(run.pose()));
                ticks++;
            }
            require(phase==5&&slant>1.2&&!run.advance(c.tick()),"incomplete");
            if(run.duration()<760)early++;
            if(full++==0){
                for(int at:new int[]{1,200,270}){
                    var t=slot(l,m);
                    var r=EscortCourse.plan(t,side);
                    for(int i=0;i<at;i++){t=t.tick();require(r.advance(t),"withdrawal prep");}
                    r.withdraw();
                    int tail=0;
                    while(r.advance(t=t.tick())){require(++tail<121,"endless withdrawal");}
                    require(tail>30,"early withdrawal failed");
                }
                var q=slot(l,m);
                require(!EscortCourse.plan(q,side).advance(q.halt()),"ignored anchor");
                require(EscortCourse.plan(q.order(true,2,0,false),side)==null,"manual");
            }
        }
        require(left>0&&right>0,"one-sided route "+from+"->"+to);
        System.out.printf(Locale.ROOT,"%d->%d starts=%d/%d left=%d right=%d first=%.1f short=%d%n",
                from,to,full,possible,left,right,first,early);
    }
    public static void main(String[] args){
        for(int[] pair:new int[][]{{4,5},{5,4},{6,7},{7,6},{7,8},{8,7}})voyage(pair[0],pair[1]);
        System.out.printf(Locale.ROOT,"EscortCourseCheck ticks=%d gap=%.4f step=%.4f turn=%.4f%n",
                ticks,tight,maxStep,maxTurn);
    }
}
