package cn.crownatlas;

import static cn.crownatlas.RoadSalute.*;
import static java.lang.Math.*;

public final class BridgeGreetingCheck {
    private static void require(boolean valid,String reason){
        if(!valid)throw new IllegalStateException(reason);
    }
    private static RoadSalute pair(double side){
        var s=new RoadSalute();
        require(!s.approaching(11,10,431,3.58,side),"too soon");
        require(s.approaching(11,15,431.345,3.235,side)&&s.pending()&&s.partner()==11,"no approach");
        return s;
    }
    private static void interruption(){
        for(int tick=0;tick<=REPLY;tick++){
            var s=pair(1.68);
            for(int i=0;i<tick;i++)require(s.answer(15+i,true)==0,"early");
            require(s.answer(15+tick,false)==0&&!s.pending()&&s.answer(25,true)==0,"resumed a stale reply");
            require(!s.available(176,433)&&!s.available(160,450)&&s.available(176,450),"replayed");
        }
        var s=pair(-1.67);
        s.clear();
        require(!s.available(400,431)&&!s.pending(),"left and re-entered");
        require(pair(-1.67).answer(26,true)==0&&pair(1.8).answer(14,true)==0,"missed window");
        for(int k=0;k<5;k++){
            var t=new RoadSalute();
            require(!t.approaching(41,20,439,3.44,-1.78),"too early");
            if(k==0)t.clear();
            require(!t.approaching(k==1?42:41,k==2?30:25,439.345,k==3?-2.8:3.1,k==4?.82:-1.75),"bogus approach "+k);
        }
        for(double side:new double[]{0,.68,1,3,-3,Double.NaN}){
            var t=new RoadSalute();
            require(!t.approaching(3,0,439,3.52,side)&&!t.approaching(3,5,439.345,3.175,side),"unsafe shoulder");
        }
    }
    // Replay both surveyed timetables with all five possible scan offsets.
    // Coordinates are the two nearest recorded bays in the live F1 test.
    private static void crossing(boolean east,int offset){
        int start=east?6176:16602;
        double x=east?433.9802871693773:425.6149843015531;
        double z=east?33.50224307199426:32.5616319381829;
        var s=new RoadSalute();
        int hands=0,nods=0,raised=-500;
        byte expect=0;
        for(int i=0;i<520;i++){
            var a=PackRoad.at(start+i,0,0).guide();
            byte reply=s.answer(i,true);
            if(reply!=0){
                require(i==raised+REPLY&&reply==expect,"wrong heading or delay");
                nods++;
            }
            if(i%5!=offset||!BridgeLane.inside(a.x(),a.z()))continue;
            double side=BridgeLane.across(a,x,z);
            if(s.approaching(19,i,a.x(),BridgeLane.along(a,x,z),side)){
                hands++;raised=i;expect=side<0?LEFT:RIGHT;
            }
        }
        require(hands==1&&nods==1,"missing or repeated gesture east="+east+" offset="+offset+" hands="+hands);
    }
    // The close camera faces out across the marsh. Before turning to
    // follow the pack, it must leave both approaches outside its view.
    private static void admission(){
        double[] start={448,455,411.7,406.5};
        for(int i=0;i<4;i++){
            var way=i==3?ThroughWay.road():GreenWay.road(i);
            int n=0;
            while(n<way.last()&&way.point(n+1).x()<start[i])n++;
            var a=way.point(n);var b=way.point(n+1);
            double d=way.at(n)+(way.at(n+1)-way.at(n))*(start[i]-a.x())/(b.x()-a.x());
            for(int t=0;t<=40;t++){
                var p=way.locate(way.phase(d,i>=2)+t*(i==3?ThroughWay.RATE:GreenWay.pace(i)));
                double x=p.x()-424.5,z=p.z()-26.5;
                require(hypot(x,z)>3&&x*.5-z*sqrt(.75)<-.75,"visible arrival "+i+" at "+p);
            }
        }
    }
    public static void main(String[] args){
        for(int value=-128;value<128;value++)
            require(event((byte)value)==(value==HOOD||value==WAVE||value==LEFT||value==RIGHT),"event collision");
        for(byte code:new byte[]{WAVE,HOOD,LEFT,RIGHT}){
            float last=0;
            for(int i=-4;i<120;i++){
                float t=i*.25f,v=motion(code,t);
                require(v>=0&&v<=1&&abs(v-last)<.066,"bad easing");
                if(t<=0||t>=duration(code))require(v==0,"unbounded");
                if(t==10)require(v==1,"invisible");
                last=v;
            }
        }
        for(int side:new int[]{-1,1}){
            var first=pair(side*1.72);
            for(int t=15;t<25;t++)require(first.answer(t,true)==0,"early reply");
            require(first.answer(25,true)==(side<0?LEFT:RIGHT)&&first.answer(25,true)==0&&!first.pending(),"answer twice");
        }
        interruption();admission();
        for(int i=0;i<5;i++){crossing(true,i);crossing(false,i);}
        System.out.println("BRIDGE_GREETING_OK lanes=2 phases=10 interruptions="+(REPLY+1)+" codes=256");
    }
}
