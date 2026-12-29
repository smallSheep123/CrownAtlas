package cn.crownatlas;

import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/** Dry plan for AtlasSmoke's first-person W tests. No client or game bootstrap.
 * Coordinates in the planner are column indices. Add .5 exactly once on export. */
final class SpanViews {
    static final int R=110;
    static final double WATER=Relief.SEA+1.,WALK=.2158;
    private final RiverSpan s;
    private final Outflow.Channel river;
    private final int id,v;
    private final CellCache grid=new CellCache();
    private final P mid,along;
    private final List<Leg> road;
    private static final class CellCache {
        final Atlas.Cell[][] cached=new Atlas.Cell[2*R+1][2*R+1];
    }
    record P(double x,double z){
        P add(P b,double k){return new P(x+k*b.x,z+k*b.z);}
        P normal(){return new P(-z,x);}
        double dist(P b){return hypot(x-b.x,z-b.z);}
        double dot(P b){return x*b.x+z*b.z;}
        P toward(P b){double a=dist(b);return new P((b.x-x)/a,(b.z-z)/a);}
        P turn(double deg){
            double a=toRadians(deg),c=cos(a),s=sin(a);
            return new P(c*x-s*z,s*x+c*z);
        }
        double yaw(){return toDegrees(atan2(-x,z));}
        int i(){return (int)round(x);}
        int j(){return (int)round(z);}
    }
    private SpanViews(RiverSpan s,int id){
        this.s=s;this.id=id;river=s.river;v=river.v(s.x,s.z);
        road=Atlas.tile(s.x,s.z).roads.stream().filter(l->l.type()==s.route&&
                hypot(l.b().x()-s.x,l.b().z()-s.z)<140&&abs(l.offset()-s.station)<140).toList();
        mid=point(0);along=point(-22).toward(point(22));
    }
    private P point(double run){
        for(var l:road){
            double d=s.station+run-l.offset();
            if(d<-.00001||d>l.len()+.00001)continue;
            var r=l.a().at(l.b(),d/l.len());
            return new P(r.x(),r.z());
        }
        throw new AssertionError("no leg at "+id+" +"+run);
    }
    private P fair(int reach,int side){return new P(river.east(v+reach,side),river.south(v+reach,side));}
    private Atlas.Cell at(int x,int z){
        int i=x-s.x+R,j=z-s.z+R;
        var a=grid.cached[i][j];
        return a==null?grid.cached[i][j]=Atlas.at(x,z):a;
    }
    private static String row(String key,P start,String height,P dir,double pitch,int time,int ticks){
        return String.format(Locale.ROOT,"%s %.4f %s %.4f %.5f %.1f %d F1 %d %d",key,start.x+.5,height,
                start.z+.5,dir.yaw(),pitch,time,ticks,ticks==0?80:66);
    }
    private int light(P dir){
        // Sun on the near face. Avoid the bright disc in the shooting direction.
        return dir.x<0?2210+id%4*325:9870-id%4*325;
    }
    private boolean quiet(P p,double radius){
        for(var light:Atlas.tile(p.i(),p.j()).lights)
            if(hypot(p.x-light.x(),p.z-light.z())<radius)return false;
        return true;
    }
    private int across(P a){
        return river.u(a.i(),a.j())-river.u(river.x(river.v(a.i(),a.j())),river.z(river.v(a.i(),a.j())));
    }
    // Deliberately stand out on the water rather than looking down at the road.
    private String view(){
        double best=Double.NEGATIVE_INFINITY;
        P eye=null;
        double roof=at(s.x,s.z).y()+4-WATER;
        for(int sign:new int[]{1,-1})for(int r=38;r<=88;r++)for(int k=-21;k<=21;k++){
            var p=fair(r*sign,k);
            double d=mid.dist(p);
            if(d<65||d>88||!quiet(p,11))continue;
            var dir=p.toward(mid);
            double oblique=abs(dir.dot(along));
            if(oblique>.61)continue;
            double goal=min(86,max(76,roof*2.2));
            double score=-abs(d-goal)*.15-abs(oblique-.20)*24-abs(k)*.09+abs(dir.x)*2;
            if(score<=best)continue;
            var here=at(p.i(),p.j());
            if(!here.water()||here.bed()>Relief.SEA-4||here.road()||here.spur()||here.span())continue;
            // Avoid the foreground shore and the channel lamps.
            boolean ok=true;
            for(double j=0;j<d-9;j+=2){
                var q=p.add(dir,j);var a=at(q.i(),q.j());
                if(!a.water()||a.span()||!quiet(q,5)){ok=false;break;}
            }
            if(ok){eye=p;best=score;}
        }
        if(eye==null)throw new AssertionError("no view "+id);
        double d=eye.dist(mid);
        var dir=eye.toward(mid);
        double pitch=-toDegrees(atan2(roof-1.5,d))*.45;
        System.out.printf(Locale.ROOT,"%2d %s %-7s %d,%d distance %.1f camera angle %.0f ",id,river.name,s.form,
                s.x,s.z,d,toDegrees(asin(abs(dir.dot(along)))));
        return row("under_"+id,eye,"64.5",dir,pitch,light(dir),0);
    }
    private String boat(){
        // A fixed heading through the live channel, covering .19 minimum
        // accepted by AtlasSmokeBoat and .4 nominal through coast-down.
        int ticks=200;
        var flow=fair(-26,0).toward(fair(41,0));
        P axis=null;
        double best=1e10;
        for(int j=-42;j<=42;j++){
            var dir=flow.turn(j*.25);
            double cost=0;
            for(double d=-27;d<=60;d+=.33){
                var p=mid.add(dir,d);
                cost=max(cost,abs(across(p))*(abs(d)<12?1.8:1));
            }
            cost+=abs(j)*.035;
            if(cost<best){best=cost;axis=dir;}
        }
        var start=mid.add(axis,-27);
        int maxDist=0,air=999,depth=999;double first=100,last=-1;
        for(double t=0;t<=87;t+=.1){
            var p=start.add(axis,t);
            if(!quiet(p,6))throw new AssertionError("beacon "+id);
            // Conservative 2.5 x 2.5 envelope, wider than a vanilla boat.
            for(int i=(int)round(p.x-1.25);i<=round(p.x+1.25);i++)
                for(int j=(int)round(p.z-1.25);j<=round(p.z+1.25);j++){
                    var a=at(i,j);
                    depth=min(depth,Relief.SEA-a.bed());
                    maxDist=max(maxDist,river.distance(i,j));
                    air=min(air,RiverSpan.air(i,j,a));
                    if(!a.water()||a.spur()||a.quay()||a.road()&&!a.span())throw new AssertionError("blocked course "+id);
                    if(a.span()){
                        if(RiverSpan.on(Atlas.tile(i,j),i,j,a.along(),a.route())!=s)throw new AssertionError("foreign span "+id);
                        first=min(first,t);last=max(last,t);
                    }
                }
        }
        if(depth<3||air<RiverSpan.AIR||maxDist>Outflow.FAIRWAY||last<0||last>=ticks*.19||first<=0)
            throw new AssertionError("ship "+id+" depth="+depth+" air="+air+" width="+maxDist+" first="+first+" last="+last);
        System.out.printf(Locale.ROOT,"ship %.1f..%.1f/%.1f depth=%d air=%d cross=%d ",first,last,ticks*.19,depth,air,maxDist);
        double pitch=-min(25,toDegrees(atan2(air*.4,27)));
        return row("boat_under_"+id,start,"64",axis,pitch,light(axis),ticks);
    }
    // Reject every block column the player's body might touch. Check a
    // lateral safety allowance in addition to the half-width of .30.
    private double reach(P origin,P dir,int sense,double margin){
        double radius=.30+margin;
        for(double d=0;d<=48;d+=.10){
            double x=origin.x+dir.x*d*sense,z=origin.z+dir.z*d*sense;
            for(int i=(int)round(x-radius);i<=round(x+radius);i++)
                for(int j=(int)round(z-radius);j<=round(z+radius);j++){
                    var a=at(i,j);
                    if(!a.road()||a.route()!=s.route||a.spur()||a.dist()>=max(1.85,WIDTH[s.route]-.97)||
                            abs(a.along()-s.station)>55||a.water()&&!a.span())return d-.2;
                }
        }
        return 48;
    }
    private String walk(){
        P origin=null,axis=null;
        double best=-1e9,back=0,forth=0,safety=0;
        var normal=along.normal();
        for(double room:new double[]{.35,.27,.20})
        for(int i=-45;i<=45;i++){
            var dir=along.turn(i*.20);
            for(int j=-24;j<=24;j++){
                var q=mid.add(normal,j*.06);
                double a=reach(q,dir,-1,room),b=reach(q,dir,1,room);
                double small=min(a,b),large=max(a,b);
                if(small<12)continue;
                double score=small*1.35+large*.5+room*31-abs(j)*.12-abs(i)*.025;
                if(score<=best)continue;
                best=score;origin=q;
                axis=a<=b?dir:dir.turn(180);
                back=small;forth=large;safety=room;
            }
        }
        if(axis==null)throw new AssertionError("no walk "+id);
        double before=min(back-1,forth*.94-2);
        var start=origin.add(axis,-before);
        int ticks=(int)floor((before+forth-3)/WALK);
        int a=across(start),b=across(start.add(axis,WALK*ticks)),worst=across(start.add(axis,.13*ticks));
        if(a*b>=0||a*worst>=0)throw new AssertionError("no crest "+id);
        int level=0,step=0;double worstD=0;
        for(double t=0;t<=ticks*WALK+2;t+=.05){
            var w=start.add(axis,t);var c=at(w.i(),w.j());
            int y=2*c.y()+(c.step()?1:0);
            if(level!=0)step=max(step,abs(y-level));level=y;worstD=max(worstD,c.dist());
        }
        if(step>2)throw new AssertionError("rise "+id);
        System.out.printf(Locale.ROOT,"walk %.1f+%.1f margin %.2f lateral %.2f step %.1f across %d..%d worst %d%n",
                before,ticks*WALK-before,safety,worstD,step*.5,a,b,worst);
        return row("crest_"+id,start,"ground",axis,6,light(axis),ticks);
    }
    public static void main(String[] args)throws Exception{
        var list=RiverSpan.ordered();
        if(list.size()!=11)throw new AssertionError("expected eleven crossings");
        List<String> all=new ArrayList<>(),view=new ArrayList<>(),boat=new ArrayList<>(),walk=new ArrayList<>();
        for(int id=0;id<list.size();id++){
            var cam=new SpanViews(list.get(id),id);
            var a=cam.view();view.add(a);all.add(a);
            var b=cam.boat();boat.add(b);all.add(b);
            var c=cam.walk();walk.add(c);all.add(c);
        }
        var dir=Path.of(args.length>0?args[0]:".");
        Files.write(dir.resolve("bridges.tsv"),all);
        Files.write(dir.resolve("under.tsv"),view);
        Files.write(dir.resolve("boat_under.tsv"),boat);
        Files.write(dir.resolve("crest.tsv"),walk);
    }
}
