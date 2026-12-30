package cn.crownatlas;

import cn.crownatlas.RoadFlank.Orders;
import cn.crownatlas.RoadFlank.Point;
import static java.lang.Math.*;

/** Plain Java 17. Test geometry and time bounds only. The Picket world
 * survey checks real feet, bow releases, damage and reward ownership. */
public final class RoadFlankCheck {
    private static int checks;
    private static void check(boolean ok,String reason){
        checks++;
        if(!ok)throw new AssertionError(reason);
    }
    private static void none(Orders order){
        check(order.first()==null&&order.second()==null&&order.bow()==null,"unexpected instruction");
    }
    private static Point at(Point p,double angle,double along,double side){
        return p.offset(cos(angle)*along-sin(angle)*side,sin(angle)*along+cos(angle)*side);
    }
    private static double cross(Point p,double angle,Point q){
        return cos(angle)*(q.z()-p.z())-sin(angle)*(q.x()-p.x());
    }
    private static void advance(Point origin,double a,int hand,boolean reverse){
        var p=origin;
        Point lead=at(p,a,5,2.1*hand),rear=at(p,a,17,-2.1*hand),bow=at(p,a,12,0);
        Point front=reverse?rear:lead,back=reverse?lead:rear;
        var group=new RoadFlank();
        for(int t=100;t<104;t++)none(group.plan(t,p,front,bow,back,false));
        var start=group.plan(104,p,front,bow,back,false);
        var hold=reverse?start.second():start.first();
        var wide=reverse?start.first():start.second();
        check(hold!=null&&wide!=null&&cross(p,a,hold)*hand>3.7&&cross(p,a,wide)*hand< -1.7,
                "blades did not split to opposite shoulders");
        check(start.bow()==null,"bow drifted from an open lane");
        // Turning to block must not swap roles. A braced opponent invites
        // the wing farther around while the original man's post stays put.
        var brace=group.plan(105,p,front,bow,back,true);
        check(hold.equals(reverse?brace.second():brace.first()),"shield changed lead");
        check(cross(p,a,reverse?brace.first():brace.second())*hand< -2.3,"shield flank");
        none(group.plan(105,p,front,bow,back,true));
        var close=at(p,a,1.9,0);
        var rush=group.plan(106,p,reverse?rear:close,null,reverse?close:rear,false);
        check((reverse?rush.second():rush.first())==null,"screen ignored rush");
        for(int t=107;t<164;t++){
            var orders=group.plan(t,p,front,null,back,false);
            check((reverse?orders.second():orders.first())==null,"screen re-formed after contact");
            if(t==111)check(cross(p,a,reverse?orders.first():orders.second())*hand< -2.3,"flank abandoned on shield drop");
            if(t==118)check(cross(p,a,reverse?orders.first():orders.second())*hand> -2,"stale shield");
        }
        none(group.plan(164,p,front,null,back,false));
        none(group.plan(165,p,null,bow,back,false));
        none(group.plan(166,p,front,bow,back,false));
        none(group.plan(170,p,front,bow,back,false));
        none(group.plan(171,p,null,bow,null,false));
        none(group.plan(172,null,front,bow,back,false));
        group.reset();
        none(group.plan(173,p,front,bow,back,false));
        none(group.plan(174,p,front,null,null,false));
    }
    private static void bow(Point p,double angle,int sign){
        var bow=at(p,angle,12,0);
        var blocked=at(p,angle,7,.45*sign);
        var slide=RoadFlank.reposition(p,bow,blocked,null);
        check(slide!=null&&sign*cross(p,angle,slide)<-2.3&&bow.distance(slide)<2.36,"wrong side of shooter");
        check(slide.equals(RoadFlank.reposition(p,bow,null,blocked)),"missing survivor lane");
        check(RoadFlank.reposition(p,bow,at(p,angle,8,2),at(p,angle,6,-2))==null,"abandoned clear aim");
        check(RoadFlank.reposition(p,bow,at(p,angle,-2,0),at(p,angle,14,0))==null,"outside arc");
        check(RoadFlank.reposition(p,at(p,angle,4,0),at(p,angle,2,0),null)==null,"overrode close retreat");
        check(RoadFlank.reposition(p,at(p,angle,16.2,0),blocked,null)==null,"overrode long approach");
    }
    public static void main(String[] args){
        Point p=new Point(84.85,2.25);
        for(int degrees=0;degrees<360;degrees+=5)for(int hand:new int[]{-1,1}){
            double a=toRadians(degrees);
            advance(p,a,hand,false);advance(p,a,hand,true);bow(p,a,hand);
        }
        for(int age=-2;age<=20;age++)for(int n=0;n<=400;n++){
            double gap=n*.01;
            boolean step=RoadFlank.stepIn(age,gap);
            check(step==(age>=0&&age<4&&gap>1.34&&gap<=2.75),"invalid attacking step");
            if(age>=5)check(!step,"locked wind-up moved");
            check(!RoadFlank.press(gap,true),"pressed into visible shield");
            check(RoadFlank.press(gap,false)==(gap>1.32&&gap<=2.5),"unbounded pressing");
        }
        var g=new RoadFlank();
        for(int t=0;t<100;t++)none(g.plan(t,p,p.offset(3,0),null,p.offset(-3,0),false));
        System.out.println("ROAD_FLANK_OK approaches=288 lanes=144 checks="+checks);
    }
}
