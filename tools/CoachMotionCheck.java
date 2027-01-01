package cn.crownatlas;

import java.util.HashMap;
import java.util.List;
import static java.lang.Math.*;

/** Survey test, independent of Forge and the actual block collision pass. */
public final class CoachMotionCheck {
    private static int checks;
    private static final HashMap<Long,Atlas.Cell> cells=new HashMap<>();
    private static Atlas.Cell cell(int x,int z){
        long key=((long)x<<32)|(z&0xffffffffL);
        return cells.computeIfAbsent(key,k->Atlas.at(x,z));
    }
    private static boolean road(Atlas.Cell c){
        // water() describes the riverbed, not the bridge's running surface.
        return c.road()&&(!c.water()||c.span()&&c.y()>Relief.SEA);
    }
    private static boolean clear(Atlas.Cell c,int x,int z){
        if(!road(c))return false;
        // OldBridge leaves five free lanes at Y=73 and an overhead beam at 79.
        if(x>=196&&x<=280&&abs(z)<=3)
            return abs(z)<3&&c.y()==72&&!c.step()&&c.y()+1+2.91<79;
        // Both Surface.bridge and RiverMasonry raise parapets along the edge.
        return !c.span()||c.dist()<1.85||c.dist()<=Routes.WIDTH[c.route()]-.97;
    }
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
            var c=cell(i,k);
            require(clear(c,i,k),"wheel off deck or parapet "+i+","+k);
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
            var road=cell((int)floor(p.x()),(int)floor(p.z()));
            require(road(road),"centre left road "+p);
            var team=cell((int)floor(p.aheadX(CoachMotion.TEAM)),(int)floor(p.aheadZ(CoachMotion.TEAM)));
            require(road(team),"horse left road "+p);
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
    private static void boarding(int from,int to){
        var origin=CoachMotion.station(from,to);
        double yaw=toRadians(origin.yaw()),last=origin.y();
        // Scan the path to the driver's side, including the clerk's actual
        // 2.5 m offset. A dry centre alone could leave a desk on the railing.
        for(int i=0;i<=10;i++){
            double x=origin.x()+cos(yaw)*i*.25,z=origin.z()+sin(yaw)*i*.25;
            double top=Double.NEGATIVE_INFINITY;
            for(int a=(int)floor(x-.31);a<x+.31;a++)for(int b=(int)floor(z-.31);b<z+.31;b++){
                var c=cell(a,b);
                require(!c.water()&&!c.span()&&!c.quay()&&!c.spur(),"wet boarding "+a+","+b);
                top=max(top,c.y()+(c.step()?1.5:1));
            }
            require(abs(top-last)<=.501,"step to driver "+x+","+z);
            last=top;
        }
    }
    private static void reed(){
        for(int[] p:new int[][]{{0,3},{3,0},{3,158},{158,3}})boarding(p[0],p[1]);
        var west=CoachMotion.station(3,0);
        var east=CoachMotion.station(3,158);
        require(west.z()==east.z()&&west.x()<east.x()&&east.x()-west.x()<512,"transfer");
        double last=west.y();
        for(int i=(int)floor(west.x());i<=floor(east.x());i++){
            var c=cell(i,(int)floor(west.z()));
            double y=c.y()+(c.step()?1.5:1);
            require(clear(c,i,(int)floor(west.z()))&&abs(y-last)<=.501,"Reed Bay walk "+i);
            last=y;
        }
        var line=CoachMotion.route(0,3);
        require(line.at(0,0).x()>175&&line.at(0,0).x()<195,"board past the camp on the west bank");
        // Recheck both directions on the narrowest bend independently of
        // the stride phase. A stopped coach can restart on any fraction.
        for(double d=0;d<line.length();d+=.05){
            var p=line.at(0,d);
            if(p.x()<515||p.x()>546)continue;
            for(var q:List.of(p,line.at(3,line.length()-d)))
                for(double arm=-1.2;arm<=3.61;arm+=1.2)bed(q,arm,.72);
        }
        var gate=CoachMotion.route(3,158).at(3,160);
        require(hypot(gate.x()-1110.5,gate.z()-41.5)<1,"toll junction");
    }
    private static void street(int x,int z,int endX,int endZ){
        require(x==endX||z==endZ,"not a straight street");
        double last=Double.NaN;
        while(true){
            var c=cell(x,z);
            double top=c.y()+(c.step()?1.5:1);
            require(clear(c,x,z)&&!c.water()&&!c.span()&&(Double.isNaN(last)||abs(top-last)<=.501),
                    "transfer on foot "+x+","+z);
            if(x==endX&&z==endZ)return;
            last=top;
            x+=Integer.signum(endX-x);
            z+=Integer.signum(endZ-z);
        }
    }
    private static void relay(){
        for(int[] pair:new int[][]{{115,123},{123,115},{123,134},{134,123},{134,135},{135,134},{135,136},{136,135}}){
            int from=pair[0],to=pair[1];
            require(CoachMotion.services(from).size()==(from==136?1:2),"wrong service count "+from);
            require((RealmAtlas.of(from)!=RealmAtlas.of(to))==(from==123&&to==134||from==134&&to==123),
                    "wrong border crossing");
            boarding(from,to);
        }
        var goldWest=CoachMotion.station(123,115);var goldEast=CoachMotion.station(123,134);
        var sandWest=CoachMotion.station(134,123);var sandSouth=CoachMotion.station(134,135);
        var turn=Atlas.graph.towns.get(134);
        require(goldWest.z()==goldEast.z()&&goldEast.x()-goldWest.x()==240&&sandWest.z()==turn.z()+.5&&
                sandSouth.x()==turn.x()+.5&&sandSouth.x()-sandWest.x()==120&&sandSouth.z()-sandWest.z()==120,
                "walk to the other stand");
        street((int)goldWest.x(),(int)goldWest.z(),(int)goldEast.x(),(int)goldEast.z());
        street((int)sandWest.x(),(int)sandWest.z(),turn.x(),turn.z());
        street(turn.x(),turn.z(),(int)sandSouth.x(),(int)sandSouth.z());
        // Never extend the boarding apron into the guard rail of the bridge.
        var copper=CoachMotion.station(135,134);
        require(copper.z()>10641&&copper.z()<10644&&cell((int)copper.x(),10637).span(),"north bridge abutment");
    }
    private static void spindle(){
        boarding(107,115);boarding(115,107);
        var stop=CoachMotion.station(107,115);
        var west=CoachMotion.station(115,107);var east=CoachMotion.station(115,123);
        require(RealmAtlas.of(107)==RealmAtlas.RIVER&&RealmAtlas.of(115)==RealmAtlas.WHEAT,"river border");
        require(hypot(west.x()-east.x(),west.z()-east.z())<512&&west.x()<east.x(),"wheat change");
        // Walk straight from the old topmost step on the road to the
        // ticket counter. The centre of the road bends north on this side.
        double dx=stop.x()-5338.5,dz=stop.z()-8269.5;
        require(hypot(dx,dz)>39&&hypot(dx,dz)<41&&dx<0,"turn to the quay");
        double last=84.5;
        for(int j=0;j<=200;j++){
            var p=new CoachMotion.Pose(5338.5+dx*j/200,8269.5+dz*j/200,stop.yaw());
            double top=bed(p,0,.31);
            require(abs(top-last)<=.501,"steps to Spindle coach");last=top;
        }
        require(last==stop.y(),"ticket counter height");
    }
    public static void main(String[] args){
        require(CoachMotion.services().size()==22&&CoachMotion.services(0).size()==3&&
                CoachMotion.services(1).size()==2&&CoachMotion.services(5).size()==2&&
                CoachMotion.services(3).size()==2&&CoachMotion.services(158).size()==1&&
                CoachMotion.services(107).size()==1&&CoachMotion.services(115).size()==2&&
                CoachMotion.services(78).size()==1&&CoachMotion.services(-1).isEmpty(),"route directory");
        for(int[] pair:new int[][]{{0,1,Routes.N,606},{1,2,Routes.N,560},{0,5,Routes.W,644},{5,78,Routes.W,2009},
                {0,3,Routes.E,521},{3,158,Routes.E,1100},{115,123,Routes.E,1573},{135,136,Routes.S,1658},
                {123,134,Routes.E,2370},{134,135,Routes.S,2641},{107,115,Routes.E,2372}}){
            int a=pair[0],b=pair[1],dir=pair[2];
            var road=RegionalRoads.at(a,dir);
            require(road!=null&&road.to()==b&&CoachMotion.direction(a,b)==dir&&
                    CoachMotion.direction(b,a)==road.back()&&CoachMotion.metres(a,b)==pair[3],"departure gate");
            require(CoachMotion.services(a).contains(new CoachMotion.Service(a,b,dir,
                    CoachMotion.station(a,b),pair[3]))&&CoachMotion.services(b).contains(new CoachMotion.Service(b,a,
                    road.back(),CoachMotion.station(b,a),pair[3])),"missing return");
            inspect(a,b);inspect(b,a);
        }
        reed();
        relay();
        spindle();
        require(CoachMotion.route(107,123)==null&&CoachMotion.route(123,107)==null,"bypassed wheat change");
        for(int[] pair:new int[][]{{0,0},{1,1},{0,2},{2,0},{-1,0},{2,3},{3,2},{0,78},{78,0},{0,158},{158,0},{5,6},{5,4},{77,78},{115,135},{135,115},{0,115},{135,0},{Integer.MAX_VALUE,0}})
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
