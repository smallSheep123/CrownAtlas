package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.PierCorner.*;
import net.minecraft.world.phys.Vec3;

/** Local pier footprint for the five night rounds. The real game always
 * checks the actual full blocks, free height and bodies on the server. */
public final class PierCornerCheck {
    private static void check(boolean yes,String text){if(!yes)throw new AssertionError(text);}
    private static Vec3 centre(PierWatch.Point p){return new Vec3(p.u()+.5,66,p.v()+.5);}
    private static boolean deck(int x,int z){
        boolean plank=abs(x)<=4&&z>=150&&z<=172||
                x>=-30&&x<=32&&abs(z-169)<=3||
                x>=-30&&x<=-24&&z>=166&&z<=216||
                x>=26&&x<=32&&z>=166&&z<=199||
                x>=-25&&x<=-18&&abs(z-179)<=5||
                x>=22&&x<=26&&abs(z-190)<=5;
        if(!plank||z==150)return false;
        if(abs(x)==4&&(z==152||z==158||z==164))return false;
        if(x%6==0&&(z==166&&abs(x)>4||z==172&&abs(x)<24))return false;
        if(z>=174&&z%6==0){
            if(x==-30&&z!=186||x==-24&&z>=186&&z!=204&&z!=210)return false;
            if(x==32&&z!=180||x==26&&z<=180)return false;
        }
        if(x<=-29&&(z==201||z==202||z==206||z==207)||x<=-28&&(z==212||z==213))return false;
        if(x>=-25&&x<=-20&&abs(z-179)==2||x==-22&&(z==178||z==179))return false;
        return !(x>=22&&x<=27&&abs(z-190)==2||x==24&&(z==189||z==190));
    }
    private static boolean safe(Vec3 a,Vec3 b,Vec3 standing){
        return !touches(a,b,standing.x,standing.z,.69)&&supported(a,b,PierCornerCheck::deck);
    }
    private static void northCrane(){
        var h=HarbourPlan.ALL[4];
        double x=-8843.500438159663-h.x-.5,z=-14250.394265810084-h.z-.5;
        var from=new Vec3(x*h.ux+z*h.uz+.5,66,x*h.vx+z*h.vz+.5);
        var turn=centre(PierWatch.ROUNDS[0].path()[1]);
        var home=centre(PierWatch.ROUNDS[0].path()[0]);
        check(h.x(-28,178)+.5==-8843.5&&h.z(-28,178)+.5==-14252.5,"camera moved");
        check(!safe(from,turn.add(2.6,0,0),turn),"head beam missing");
        var detour=route(from,turn,home,(a,b)->safe(a,b,turn));
        check(detour!=null&&detour.length>=2,"north crane");
        for(var spot:detour){
            check(safe(from,spot,turn),"crossing northern crane");
            from=spot;
        }
        check(safe(from,home,turn),"unsafe final planks");
        System.out.println("NORTH_CRANE_OK path="+java.util.Arrays.toString(detour));
    }
    private static int corners,attempts,shortLegs;
    private static void exercise(PierWatch.Round round,int before,int bend,int after){
        var path=round.path();
        var pivot=centre(path[bend]);var next=centre(path[after]);
        var incoming=centre(path[before]).subtract(pivot);
        double length=incoming.horizontalDistance();
        String id=round.port()+" "+before+"->"+bend+"->"+after;
        for(double step:new double[]{.02,.07,.11}){
            var from=pivot.add(incoming.normalize().scale(min(length,3.5)-step));
            var plan=route(from,pivot,next,(a,b)->safe(a,b,pivot));
            check(plan!=null,"no route "+id+" from "+from);
            var p=from;
            for(var to:plan){
                check(safe(p,to,pivot),"obstructed "+id);
                p=to;
            }
            double span=next.distanceTo(pivot);
            check(abs(p.distanceTo(next)+min(span,2.6)-span)<.001,"skipped stop "+id);
            if(span<1.7)shortLegs++;
            var end=p;
            for(int tick=0;tick<=20;tick++){
                // No alternate path may count an occupied landing.
                check(route(from,pivot,next,(a,b)->safe(a,b,pivot)&&!touches(a,b,end.x,end.z,.69))==null,"queue "+id);
            }
            check(route(from,pivot,next,(a,b)->safe(a,b,pivot)&&
                    supported(a,b,(x,z)->x!=floor(end.x)||z!=floor(end.z)))==null,"absent floor "+id);
            check(route(from,pivot,next.add(0,.5,0),(a,b)->true)==null,"slope "+id);
            attempts++;
        }
        corners++;
    }
    private static void test(PierWatch.Round round){
        var r=round.route();
        int at=0;
        do{
            int goal=round.next(at);
            while(at!=goal){
                int turn=r.next(at,goal);
                if(turn!=goal&&!round.path()[turn].inspect())
                    exercise(round,at,turn,r.next(turn,goal));
                at=turn;
            }
        }while(at!=0);
    }
    public static void main(String[] args){
        northCrane();
        for(var r:PierWatch.ROUNDS)test(r);
        check(corners>=30&&shortLegs==3,"missing fork");
        var a=new Vec3(.5,66,.5);var b=a.add(3,0,2);
        check(!supported(a,b,(x,z)->x!=1||z!=0),"corner of a missing plank");
        check(!touches(a,b,2,2.8,.69)&&touches(a,b,2.01,1.62,.69),"body sweep");
        System.out.println("PIER_CORNER_OK turns="+corners+" options="+attempts+" short="+shortLegs+" waits=true");
    }
}
