package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntUnaryOperator;

import static java.lang.Math.*;

/**
 * Headless geometry trial, not a fleet controller. Travel along tangents
 * and circular fillets. All ships are abreast at each section; the inner
 * wing slows and the outer wing speeds up through a bend. Use the live
 * stepped hull and rig against the chart's conservative obstacle boxes.
 */
public final class FormationWaterAudit {
    private static final double GAP=2, BEAM=14.5, STEP=.5, TURN=72, WIDE=31.5;
    private static final double TIP=hypot(12.5,.5);
    private record Point(double x,double z){
        double angle(Point b){return atan2(b.z-z,b.x-x);}
        double length(Point b){return hypot(b.x-x,b.z-z);}
        Point advance(double heading,double d){return new Point(x+d*cos(heading),z+d*sin(heading));}
    }
    private record Leg(Point start,double heading,double length,double curvature){
        Point at(double s){
            if(curvature==0)return start.advance(heading,s);
            double a=heading+curvature*s;
            return new Point(start.x+(sin(a)-sin(heading))/curvature,
                start.z+(cos(heading)-cos(a))/curvature);
        }
    }
    private static List<Leg> course(List<Point> nodes){
        var legs=new ArrayList<Leg>();
        Point last=nodes.get(0);
        for(int i=1;i<nodes.size()-1;i++){
            Point a=nodes.get(i-1),b=nodes.get(i),c=nodes.get(i+1);
            double h=a.angle(b),angle=IEEEremainder(b.angle(c)-h,2*PI);
            if(abs(angle)<1e-7)continue;
            double trim=min(.47*min(a.length(b),b.length(c)),TURN*tan(abs(angle)/2));
            double radius=trim/tan(abs(angle)/2);
            Point start=b.advance(h,-trim);
            legs.add(new Leg(last,h,last.length(start),0));
            var bend=new Leg(start,h,radius*abs(angle),copySign(1/radius,angle));
            legs.add(bend);
            last=bend.at(bend.length);
            if(last.length(b.advance(h+angle,trim))>1e-6)throw new AssertionError("Broken tangent");
        }
        Point end=nodes.get(nodes.size()-1);
        legs.add(new Leg(last,last.angle(end),last.length(end),0));
        return legs;
    }
    // The integer centre line is a staircase. Symmetric low-pass filtering
    // over the sampled knots keeps the endpoints anchored and rounds bends.
    private static List<Point> river(int start,int end,IntUnaryOperator x,IntUnaryOperator z){
        int n=max(1,(int)round((end-start)/24.));
        var raw=new ArrayList<Point>();
        for(int i=0;i<=n;i++){
            int v=start+(int)round((end-start)*(double)i/n);
            raw.add(new Point(x.applyAsInt(v)+.5,z.applyAsInt(v)+.5));
        }
        var smooth=new ArrayList<>(raw);
        for(int i=1;i<n;i++){
            var a=raw.get(i-1);var b=raw.get(i);var c=raw.get(i+1);
            smooth.set(i,new Point((a.x+2*b.x+c.x)/4,(a.z+2*b.z+c.z)/4));
        }
        return smooth;
    }

    // Cache only the obstructed columns of nearby tiles. Low buoys end
    // below y=71 and can strike a hull but not a yard. Tall beacons, rock
    // reservations and bridge soffits block both. The keel needs two wet
    // layers; the separate WaterProfileAudit enforces routing reserves.
    private record Hazard(int x,int z,boolean high,String kind){}
    private record Tile(int cx,int cz,List<Hazard> obstacles){}
    private static final Tile[] cache=new Tile[1024];
    private static Tile tile(int cx,int cz){
        int k=(cx&31)|((cz&31)<<5);
        Tile t=cache[k];
        if(t!=null&&t.cx==cx&&t.cz==cz)return t;
        var hazards=new ArrayList<Hazard>();
        for(int x=cx*16;x<cx*16+16;x++)for(int z=cz*16;z<cz*16+16;z++){
            int value=LegacyFleetAudit.column(x,z);
            if(value>=0&&(value<256||(value>>8)-1>=86-Relief.SEA))continue;
            boolean high=true;
            if(value==-5)for(var b:Atlas.tile(x,z).lights)
                if(b.kind()<2&&max(abs(b.x()-x),abs(b.z()-z))<=1)high=false;
            String kind=switch(value){
                case -5 -> high?"tower":"buoy";
                case -6 -> "landmark";
                case -1 -> "ground";
                default -> value<0?"reserved":"bridge";
            };
            hazards.add(new Hazard(x,z,high,kind));
        }
        return cache[k]=new Tile(cx,cz,hazards);
    }
    private static final class Run {
        final String name;
        final int count;
        final double spacing;
        int frames,hitRuns;
        double length,blocked,gateOnly,padded,worst,streak,minRadius=Double.POSITIVE_INFINITY;
        String first="-",last="-";
        boolean actual;
        Run(String name,int count,double spacing){
            this.name=name;this.count=count;this.spacing=spacing;
            if(spacing<BEAM+GAP)throw new AssertionError("Overlapping rigs");
        }
        private String probe(ShipFrame f,double pad){
            var deck=new PassageClearance.Footprint(f);
            double r=TIP+pad;
            String near=null;
            for(int cx=(int)floor(f.x()-r)>>4;cx<=(int)floor(f.x()+r)>>4;cx++)
                for(int cz=(int)floor(f.z()-r)>>4;cz<=(int)floor(f.z()+r)>>4;cz++){
                    for(var h:tile(cx,cz).obstacles){
                        double x=h.x+.5,z=h.z+.5;
                        if(!deck.overlaps(x,z,.5+pad,.5+pad,false)&&
                            !(h.high&&deck.overlaps(x,z,.5+pad,.5+pad,true)))continue;
                        near=h.kind+"@"+h.x+","+h.z;
                        if(deck.overlaps(x,z,.5,.5,false)||h.high&&deck.overlaps(x,z,.5,.5,true)){
                            actual=true;
                            return near;
                        }
                    }
                }
            return near;
        }
        private void leg(Leg leg){
            double wing=(count-1)*spacing/2;
            double k=abs(leg.curvature);
            if(k*wing>=1)throw new AssertionError("Inner line reverses at "+leg.start);
            if(k>0)minRadius=min(minRadius,1/k);
            // Max displacement includes the ship's own rotation. Inflate
            // each midpoint probe by half the step to cover the interval.
            double scale=1+(wing+TIP)*k;
            int n=max(1,(int)ceil(leg.length*scale/STEP));
            double ds=leg.length/n,pad=ds*scale/2;
            for(int j=0;j<n;j++){
                double s=(j+.5)*ds;
                var p=leg.at(s);
                double a=leg.heading+s*leg.curvature;
                float yaw=(float)(toDegrees(a)-90);
                var leader=ShipFrame.of(p.x,p.z,yaw);
                String obstacle=null;
                actual=false;
                boolean rejected=false;
                for(int i=0;i<count;i++){
                    double u=i*spacing-wing;
                    var f=ShipFrame.of(leader.wx(u,0),leader.wz(u,0),yaw);
                    // All parallel stepped hulls and sails fit within
                    // adjacent 14.5 m strips. Assert the spacing in the
                    // moving frame to catch mirrored or mis-scaled offsets.
                    if(abs(leader.u(f.x(),f.z())-u)>1e-6||abs(leader.v(f.x(),f.z()))>1e-6)
                        throw new AssertionError("Formation drift");
                    String hit=probe(f,pad+1e-5);
                    if(hit!=null)obstacle=hit;
                    if(!SailingLane.safe(f.x(),f.z(),yaw)){
                        rejected=true;
                        if(hit==null)obstacle="gate@"+round(f.x())+","+round(f.z());
                    }
                }
                frames++;
                length+=ds;
                if(obstacle==null){streak=0;continue;}
                if(streak==0)hitRuns++;
                if(first.equals("-"))first=obstacle;
                last=obstacle;
                streak+=ds;
                worst=max(worst,streak);
                padded+=ds;
                if(actual)blocked+=ds;
                else if(rejected)gateOnly+=ds;
            }
        }
        boolean trial(List<Leg> path){
            for(var leg:path)leg(leg);
            System.out.printf(Locale.ROOT,
                "ABREAST %s n=%d spacing=%.1f metres=%.1f frames=%d minRadius=%.1f clear=%.3f%% hits=%.1f gateOnly=%.1f risk=%.1f runs=%d longest=%.1f first=%s last=%s%n",
                name,count,spacing,length,frames,minRadius,100*(1-padded/length),blocked,gateOnly,padded,hitRuns,worst,first,last);
            return padded==0;
        }
    }
    private static void check(String name,List<Point> pts,int count,int minimum){
        var legs=course(pts);
        for(int i=count;i>=minimum;i--)if(new Run(name,i,BEAM+GAP).trial(legs))return;
        throw new AssertionError("No clear line for "+name);
    }
    private static List<Point> points(SkiffLines.Edge edge){
        var nodes=new ArrayList<Point>();
        var p=edge.pts();
        for(int i=0;i<p.size();i+=2)nodes.add(new Point(p.get(i)+.5,p.get(i+1)+.5));
        return nodes;
    }
    private static Point fairway(HarbourPlan h,int v){
        return new Point(h.x(0,v)+.5,h.z(0,v)+.5);
    }
    // Confirm the joined route really crossed the road spans. These depths
    // refer to the centre track only. Run checks the whole formation.
    private static void crossings(Outflow.Channel river,List<Leg> path){
        var missing=new ArrayList<>(RiverSpan.ordered().stream().filter(s->s.river==river).toList());
        int count=missing.size(),depth=999,air=999;
        for(var leg:path)for(double d=0;d<leg.length;d+=STEP){
            var p=leg.at(d);
            int x=(int)floor(p.x),z=(int)floor(p.z),value=LegacyFleetAudit.column(x,z);
            if(value<0)throw new AssertionError("Blocked centre at "+p);
            depth=min(depth,value&255);
            if(value>=256){
                air=min(air,(value>>8)-1);
                missing.remove(Atlas.tile(x,z).crossing);
            }
        }
        if(count<4||!missing.isEmpty()||air<RiverSpan.AIR||depth<4)
            throw new AssertionError("Southern crossing changed, missed "+missing);
        System.out.printf(Locale.ROOT,"SOUTH spans=%d centreDepth=%d centreAir=%d%n",count,depth,air);
    }
    // Join the actual lake and sea links through the south river without
    // resetting heading at either end. Do not test a fleet inside a dock.
    private static void south(){
        var chart=SkiffLines.chart();
        var river=Outflow.channels[1];
        var stream=river(river.head,river.end,river::x,river::z);
        var sea=points(chart.edge(22,28));
        var end=sea.get(sea.size()-1);
        double heading=sea.get(sea.size()-2).angle(end);
        var offing=end.advance(heading,-96);
        for(int port:new int[]{0,3}){
            var h=HarbourPlan.ALL[port];
            var slip=chart.edge(port,9+port);
            var lake=chart.edge(9+port,19);
            var berth=points(slip);
            int depth=SkiffLines.checkedDepth(slip,lake);
            System.out.printf(Locale.ROOT,"SKIFF %s launch=%s yaw=%.1f lakeDepth=%d%n",
                h.town,berth.get(0),toDegrees(berth.get(0).angle(berth.get(1)))-90,depth);
            var basin=points(lake);
            if(!basin.get(0).equals(fairway(h,258))||!basin.get(basin.size()-1).equals(stream.get(0))
                ||!stream.get(stream.size()-1).equals(sea.get(0)))throw new AssertionError("Disconnected chart");
            // Stay on the harbour axis until past the lights. Leave space
            // on the river side for the tangent arcs. A raw 24-block knot
            // here makes the innermost ship reverse on both junctions.
            var nodes=new ArrayList<Point>();
            nodes.add(fairway(h,320));nodes.add(fairway(h,370));
            nodes.addAll(basin.subList(1,basin.size()));
            int approach=port==0?96:288; // the southern quay doubles back
            for(var p:stream)if(p.z>=river.head+.5+approach&&p.z<=river.end+.5-192)nodes.add(p);
            nodes.addAll(sea.subList(0,sea.size()-1));
            nodes.add(offing);
            var path=course(nodes);
            if(!new Run(h.town+"-offing",4,BEAM+GAP).trial(path))throw new AssertionError(h.town);
            crossings(river,path);
            if(port==0){
                // A short rowing trip to view the ruined keep. Stay afloat,
                // turn back here, and retrace the path through both lights.
                var keep=Atlas.graph.places.stream().filter(p->p.x()==2654&&p.z()==-176&&p.kind()==1)
                    .findFirst().orElseThrow();
                int x=h.x(0,258),z=h.z(0,258),u=keep.x()+2,v=keep.z()+95;
                int open=SkiffLines.checkedLakeDepth(List.of(x,z,2500,38,u,v,2500,38,x,z));
                System.out.printf(Locale.ROOT,"SKIFF turn=%d,%d outAndBackDepth=%d%n",u,v,open);
                // One continuous three-ship track from before the white
                // harbour lights all the way to the offshore turn.
                nodes.set(0,fairway(h,268));nodes.set(nodes.size()-1,end);
                check(h.town+"-through",nodes,3,3);
                check(h.town+"-lights",List.of(fairway(h,268),fairway(h,370)),4,3);
            }
        }
        check("amber-turn",List.of(offing,end),4,3);
    }
    public static void main(String[] args){
        var deck=new PassageClearance.Footprint(ShipFrame.of(0,0,0));
        if(!deck.overlaps(BEAM/2-.01,0,0,0,true)||deck.overlaps(BEAM/2+.01,0,0,0,true)
            ||!deck.overlaps(0,12.49,0,0,false)||deck.overlaps(0,12.51,0,0,false))
            throw new AssertionError("Ship dimensions changed");
        if(args.length==1&&args[0].equals("--south")){south();return;}
        for(var c:Outflow.channels)
            check(c.name,river(c.head,c.end,c::x,c::z),4,4);
        for(var e:SkiffLines.trunks()){
            int n=e.a()<21?4:3;
            check("link"+e.a()+"-"+e.b(),points(e),n,n);
        }
        for(var pair:Tidewater.lanes){
            var a=Tidewater.cities[pair[0]];var b=Tidewater.cities[pair[1]];
            String name=a.name()+"-"+b.name();
            var path=river(a.x(),b.x(),x->x,x->a.sign()*(int)round(Tidewater.offshore(x)));
            check(name,path,3,2);
            // Alternate, open-sea geometry only. Both wings move outside
            // the lateral buoys. This cannot be used inside the harbour.
            new Run(name+"-wide",3,WIDE).trial(course(path));
            // Keep the same smoothed knots. Exclude about 96 m at each
            // end to test the open sector independently of the turn lights.
            if(!new Run(name+"-offing",3,WIDE).trial(course(path.subList(4,path.size()-4))))
                throw new AssertionError("Outer wing obstructed on "+name);
        }
        for(var h:Tidewater.cities)
            check(h.name(),river(454,h.riverMouth()-84,h::channelX,h::waterZ),3,1);
    }
}
