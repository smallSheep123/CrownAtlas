package cn.crownatlas;

import java.util.List;
import static java.lang.Math.*;

/** Survey test, independent of Forge and the actual block collision pass. */
public final class CoachMotionCheck {
    private static int checks;
    private static void require(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static void rejected(List<Routes.Point> line){
        try{new CoachMotion.Line(new RegionalRoads.Exit(0,1,Routes.N,Routes.S,Routes.KING,0,0,line),120,120);}
        catch(IllegalArgumentException invalid){checks++;return;}
        throw new AssertionError("accepted invalid coach survey");
    }
    // Include both wheels, the hitch and the horse's footprint. A point on
    // the road is insufficient at the inside of a bend or on a stepped bank.
    private static double bed(CoachMotion.Pose pose,double offset,double radius){
        double x=pose.aheadX(offset),z=pose.aheadZ(offset),top=Double.NEGATIVE_INFINITY;
        for(int i=(int)floor(x-radius);i<x+radius;i++)for(int k=(int)floor(z-radius);k<z+radius;k++){
            var c=Atlas.at(i,k);
            require(c.road()&&!c.water(),"wheel left road "+i+","+k);
            top=max(top,c.y()+1+(c.step()?.5:0));
        }
        return top;
    }
    private static void inspect(int from,int to){
        var l=CoachMotion.route(from,to);
        require(l!=null&&l==CoachMotion.route(to,from),"closed road "+from+" to "+to);
        var start=CoachMotion.station(from,to);
        var end=CoachMotion.station(to,from);
        require(start!=null&&end!=null&&l.stop(77)==null,"station");
        var cur=l.at(from,0);
        require(hypot(cur.x()-start.x(),cur.z()-start.z())<1e-6,"departure");
        double speed=0,d=0,previous=0,maxRise=0,maxTurn=0;
        double cart=bed(cur,0,.72),horse=bed(cur,CoachMotion.TEAM,.72),maxLift=0;
        require(abs(cart-start.y())<=.601&&abs(horse-start.y())<=.601,"initial climb");
        int ticks=0;
        while(d<l.length()){
            if(++ticks>24000)throw new AssertionError("unreachable station");
            speed=CoachMotion.stride(speed,l.length()-d);
            require(speed>0&&speed<=CoachMotion.STRIDE,"stride");
            d=min(l.length(),d+speed);
            var p=l.at(from,d);
            var back=l.at(to,l.length()-d);
            require(hypot(p.x()-cur.x(),p.z()-cur.z())<=speed+1e-6,"jump");
            require(hypot(p.x()-back.x(),p.z()-back.z())<1e-6,"route mirror");
            require(cos(toRadians(p.yaw()-back.yaw()))<-.999,"heading mirror");
            maxTurn=max(maxTurn,abs(IEEEremainder(p.yaw()-cur.yaw(),360)));
            var road=Atlas.at((int)floor(p.x()),(int)floor(p.z()));
            require(road.road()&&!road.water(),"centre left road "+p);
            var team=Atlas.at((int)floor(p.aheadX(CoachMotion.TEAM)),(int)floor(p.aheadZ(CoachMotion.TEAM)));
            require(team.road()&&!team.water(),"horse left road "+p);
            double axles=bed(p,0,.72),hooves=bed(p,CoachMotion.TEAM,.72);
            require(abs(cart-axles)<=.601&&abs(horse-hooves)<=.601,"wheel step "+p);
            require(abs(bed(p,0,.31)-axles)<=.601,"dismount "+p);
            cart=axles;horse=hooves;
            maxLift=max(maxLift,abs(horse-cart));
            require(maxLift<=1.001,"hitch angle "+p);
            for(double arm=-1.2;arm<=3.61;arm+=1.2)
                require(bed(p,arm,.72)-(arm<1.5?cart:horse)<=.601,"coach overhang "+p);
            double ground=road.y()+(road.step()?.5:0);
            if(ticks>1)maxRise=max(maxRise,abs(ground-previous));
            previous=ground;
            if(ticks==100)speed=0; // resume from a complete stop
            cur=p;
        }
        require(maxRise<=.5&&maxTurn<12,"grade or heading step");
        require(hypot(cur.x()-end.x(),cur.z()-end.z())<1e-6,"arrival");
        require(abs(CoachMotion.metres(from,to)-l.length())<=.5,"ticket distance");
        System.out.println("COACH "+from+" -> "+to+" "+start+" metres="+CoachMotion.metres(from,to)+
                " ticks="+ticks+" maxRise="+maxRise+" maxYaw="+maxTurn+" maxHorseLift="+maxLift);
    }
    public static void main(String[] args){
        require(CoachMotion.services().size()==8&&CoachMotion.services(0).size()==2&&
                CoachMotion.services(1).size()==2&&CoachMotion.services(5).size()==2&&
                CoachMotion.services(78).size()==1&&CoachMotion.services(-1).isEmpty(),"route directory");
        for(int[] pair:new int[][]{{0,1,Routes.N,606},{1,2,Routes.N,560},{0,5,Routes.W,644},{5,78,Routes.W,2009}}){
            int a=pair[0],b=pair[1],dir=pair[2];
            var road=RegionalRoads.at(a,dir);
            require(road!=null&&road.to()==b&&CoachMotion.direction(a,b)==dir&&
                    CoachMotion.direction(b,a)==road.back()&&CoachMotion.metres(a,b)==pair[3],"departure gate");
            require(CoachMotion.services(a).contains(new CoachMotion.Service(a,b,dir,
                    CoachMotion.station(a,b),pair[3]))&&CoachMotion.services(b).contains(new CoachMotion.Service(b,a,
                    road.back(),CoachMotion.station(b,a),pair[3])),"missing return");
            inspect(a,b);inspect(b,a);
        }
        for(int[] pair:new int[][]{{0,0},{1,1},{0,2},{2,0},{-1,0},{2,3},{3,2},{0,78},{78,0},{5,6},{5,4},{77,78},{Integer.MAX_VALUE,0}})
            require(CoachMotion.station(pair[0],pair[1])==null&&CoachMotion.metres(pair[0],pair[1])==0&&
                    CoachMotion.direction(pair[0],pair[1])==-1,"unsupported line");
        var a=new Routes.Point(0,0);
        rejected(List.of());rejected(List.of(a));rejected(List.of(a,a));rejected(List.of(a,new Routes.Point(0,22)));
        rejected(List.of(a,new Routes.Point(Double.NaN,0)));
        require(CoachMotion.stride(.4,0)==0&&CoachMotion.stride(-.2,1)==0&&CoachMotion.stride(Double.NaN,4)==0&&
                CoachMotion.stride(.2,Double.POSITIVE_INFINITY)==0,"invalid motion");
        System.out.println("COACH_MOTION_OK checks="+checks);
    }
}
