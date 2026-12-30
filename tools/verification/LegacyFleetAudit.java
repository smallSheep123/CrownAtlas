package cn.crownatlas;

import java.util.*;
import java.util.function.IntUnaryOperator;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.SEA;

/**
 * Offline geometric audit of the sea legs, city approaches and river spans.
 * Distances are in blocks, measured from block centres. This makes no old
 * mod, registry, renderer or save part of the new map. It checks charted
 * positions, not steering dynamics, player drift or runtime chunk loading.
 */
public final class LegacyFleetAudit {
    private LegacyFleetAudit(){}
    // v0.3.6 NavalRig + NavalRenderer, local axes starboard, up, aft.
    // Bow iron 11.058, after spar 10.465, roll/rowing sweep 7.097 per
    // side before heel, yard 5.12, mast 1.72 + 12.32. Trader scales
    // (.83,.89,.84) with no oars, cutter (.71,.87,.73) has a bowsprit
    // and a stern pennant. Use rounded-up rectangles, both directions.
    record Hull(String name,double side,double end,int height){}
    private static final Hull[] fleet={
        new Hull("merchant",4.95,9.40,13),new Hull("raider",7.5,11.40,15),
        new Hull("cutter",5.45,9.50,13)};
    // Clip the reported margins to a lower bound for unvisited columns.
    private static final int R=30;
    private static final double MAX_RAD=14;
    record P(int x,int z){
        public String toString(){return x+","+z;}
        double angle(P b){return atan2(b.z-z,b.x-x);}
    }
    static List<P> line(int start,int stop,IntUnaryOperator x,IntUnaryOperator z){
        // PassageBook.Sounding samples *from each harbour*, not merely
        // the reverse of the other direction. Test both chord grids.
        List<P> pts=new ArrayList<>();
        int sign=Integer.signum(stop-start);
        for(int i=start;i!=stop;i+=12*sign){
            pts.add(new P(x.applyAsInt(i),z.applyAsInt(i)));
            if(abs(stop-i)<=12)break;
        }
        pts.add(new P(x.applyAsInt(stop),z.applyAsInt(stop)));
        return pts;
    }
    private static final List<SeaMarks.Site> sites=SeaMarks.sites();
    private static final String[] cause={"","depth","road","reserved","quay","mark","landmark","span"};
    // Negative = excluded whole column. In particular every beacon and
    // sea mark is bounded by its full writable rectangle. In the port,
    // reserve the side berths, crane platforms, counterweights and slip
    // from PortQuay, WaterStairs, PortShip and HarbourPlan.
    private static int sample(int x,int z,int airDraft){
        var c=Atlas.at(x,z);
        if(SEA-c.bed()<2)return -1;
        if(c.road()!=c.span()||c.spur()||c.quay())return -2;
        boolean port=false;
        for(var h:HarbourPlan.ALL)if(h.id>=4&&abs(x-h.x)<96&&abs(z-h.z)<265){
            int u=h.u(x,z),v=h.v(x,z);
            if(v<98||v>253)continue;
            if(v<=172||abs(u)>=22||abs(u)>=18&&v>208||u<=-18&&v<=184||
               airDraft>11&&(u<=-17&&v<=180||u>=19&&h.id==7&&abs(v-190)<=1)||
               u>=HarbourPlan.SLIP-2&&u<=HarbourPlan.SLIP+2&&v<=HarbourPlan.LIP)return -4;
            port=true;
        }
        if(c.reserved()&&!port)return -3;
        var tile=Atlas.tile(x,z);
        for(var b:tile.lights)if(max(abs(x-b.x()),abs(z-b.z()))<=(b.kind()<2?1:4))return -5;
        for(var s:sites)if(abs(x-s.x())<=s.rx()&&abs(z-s.z())<=s.rz())return -6;
        for(var p:tile.places)if(max(abs(x-p.x()),abs(z-p.z()))<=34)return -6;
        // High byte zero means sky; a span stores (net air + 1).
        int overhead=c.span()?RiverSpan.air(x,z,c)+1:0;
        return (overhead<<8)|(SEA-c.bed());
    }
    private static final int MASK=(1<<17)-1;
    private static final long[] keys=new long[MASK+1];
    private static final int[] values=new int[MASK+1];
    static int column(int x,int z){
        int i=(x*39143+z*61997)&MASK;
        long k=((long)x<<32)^(z&0xffff_ffffL);
        if(keys[i]!=k||k==0){keys[i]=k;values[i]=sample(x,z,15);}
        return values[i];
    }
    static final class Minimum {
        double gap;
        String at="outside survey";
        Minimum(double gap){this.gap=gap;}
        void offer(double d,int x,int z,int label,P a,P b){
            if(d<gap){gap=d;at=cause[-label]+"@"+x+","+z+" by "+a+".."+b;}
        }
    }
    static final class Opening {
        Minimum roof=new Minimum(999),opening=new Minimum(R),room=new Minimum(10);
        int depth=999;
        void report(RiverSpan s){
            System.out.printf(Locale.ROOT,"  %s %d-%d @%d,%d depth=%d air=%d %s "+
                    "width15>=%.2f margin>=%.3f %s%n",s.form,s.a,s.b,s.x,s.z,depth,(int)roof.gap,
                roof.at,floor(200*opening.gap)/100,floor(1000*room.gap)/1000,room.at);
            if(roof.gap>=999||depth<2||roof.gap<fleet[1].height)throw new AssertionError("span "+s.x+","+s.z);
        }
    }
    static final class Scan {
        Map<RiverSpan,Opening> spans=new LinkedHashMap<>();
        Minimum fair=new Minimum(R);
        // Beyond the survey, at least one separating axis clears by
        // (distance - circumradius)/sqrt(2), before cell and yaw padding.
        Minimum[] room=Arrays.stream(fleet)
            .map(h->new Minimum((R+1-hypot(h.side,h.end))/sqrt(2)-sqrt(.5)-MAX_RAD*toRadians(1)))
            .toArray(Minimum[]::new);
        int depth=999,segments;
        // A stress case, not the steering AI: keeping a wing abreast at
        // +/-15 instead of closing into single file can put its keel on
        // a daymark. Count distinct posts whose centre comes within one
        // block of such an offset track. Sea transports never need this.
        Set<P> posts=new TreeSet<>(Comparator.comparingInt(P::x).thenComparingInt(P::z));
        // Box hits are possible conflicts, not claims of mesh intersection.
        Set<P> wingSweep=new HashSet<>();
        static double pointToBox(double x,double z){
            return hypot(max(0,abs(x)-.5),max(0,abs(z)-.5));
        }
        static double distance(P a,P b,int x,int z,double dx,double dz,double len){
            double d=min(pointToBox(a.x-x,a.z-z),pointToBox(b.x-x,b.z-z));
            for(double u=x-.5;u<=x+.5;u++)for(double v=z-.5;v<=z+.5;v++){
                double along=(u-a.x)*dx+(v-a.z)*dz;
                if(along>=0&&along<=len)d=min(d,abs((v-a.z)*dx-(u-a.x)*dz));
            }
            return d;
        }
        private void barrier(Minimum m,int x,int z,P a,P b,double dx,double dz,
                             double len,double along,double cross,int c){
            double gap=hypot(max(0,along),max(0,cross));
            if(gap<m.gap){
                if(gap>0)gap=distance(a,b,x,z,dx,dz,len);
                m.offer(gap,x,z,c,a,b);
            }
        }
        // A translated hull sweeps one oriented rectangle. Project each
        // solid unit cell onto the hull axes. A positive separating gap on
        // either axis certifies clearance for the *entire* chord.
        void run(P a,P b,double heading,double pad){
            double dx=cos(heading),dz=sin(heading),e=(abs(dx)+abs(dz))*.5;
            double len=hypot(b.x-a.x,b.z-a.z);
            for(int x=min(a.x,b.x)-R;x<=max(a.x,b.x)+R;x++)
                for(int z=min(a.z,b.z)-R;z<=max(a.z,b.z)+R;z++){
                    double f=(x-a.x)*dx+(z-a.z)*dz;
                    double u=(z-a.z)*dx-(x-a.x)*dz;
                    double along=max(-f,f-len)-e,cross=abs(u)-e;
                    if(along>R||cross>R)continue;
                    int c=column(x,z);
                    int air=0;
                    if(c>=0){
                        air=(c>>>8)-1;
                        int draft=c&255;
                        double margin=max(along-fleet[1].end,cross-fleet[1].side)-pad;
                        if(margin<=0)depth=min(depth,draft);
                        if(air>=0){
                            RiverSpan bridge=Atlas.tile(x,z).crossing;
                            if(bridge==null)throw new AssertionError("unmapped span "+x+","+z);
                            var aperture=spans.computeIfAbsent(bridge,k->new Opening());
                            if(margin<=0){
                                aperture.depth=min(aperture.depth,draft);
                                aperture.roof.offer(air,x,z,-7,a,b);
                            }
                            if(air<fleet[1].height){
                                aperture.room.offer(margin,x,z,-7,a,b);
                                if(len>0)barrier(aperture.opening,x,z,a,b,dx,dz,len,along,cross,-7);
                            }
                        }
                        if(air<0||air>=fleet[1].height)continue;
                        c=-7;
                    }
                    if(len>0){
                        // Distance to the chord, including the two endpoints.
                        barrier(fair,x,z,a,b,dx,dz,len,along,cross,c);
                        if(c==-5&&along<=fleet[2].end+2*e&&abs(abs(u)-15)<fleet[2].side+3*e)
                            for(var light:Atlas.tile(x,z).lights){
                                if(light.x()!=x||light.z()!=z||light.kind()>=2)continue;
                                P mark=new P(x,z);
                                wingSweep.add(mark);
                                if(f>=0&&f<=len&&abs(abs(u)-15)<1)posts.add(mark);
                            }
                    }
                    for(int i=0;i<fleet.length;i++){
                        Hull h=fleet[i];
                        if(h.height>air)room[i].offer(max(along-h.end,cross-h.side)-pad,x,z,c,a,b);
                    }
                }
        }
        void turn(P p,double from,double to){
            // Cover every intermediate yaw. Inflate by the arc length
            // moved by the furthest corner between two angular samples.
            double arc=atan2(sin(to-from),cos(to-from));
            if(abs(arc)<1e-7)return;
            int n=(int)ceil(abs(arc)/toRadians(2));
            for(int i=0;i<n;i++)run(p,p,from+(i+.5)*arc/n,MAX_RAD*abs(arc)/(2*n));
        }
        void route(List<P> pts){
            for(int i=1;i<pts.size();i++){
                P a=pts.get(i-1),b=pts.get(i);
                double dir=a.angle(b);
                if(i>1)turn(a,pts.get(i-2).angle(a),dir);
                run(a,b,dir,0);segments++;
            }
        }
        void report(String id){
            System.out.printf(Locale.ROOT,"%s chords=%d depth=%d centredWidth>=%.2f %s wing15_1m=%d wing15_box=%d example=%s%n",
                id,segments,depth,floor(200*fair.gap)/100,fair.at,posts.size(),wingSweep.size(),
                posts.isEmpty()?"-":posts.iterator().next());
            for(int i=0;i<fleet.length;i++){
                var m=room[i];
                System.out.printf(Locale.ROOT,"  %s margin>=%.3f %s%n",fleet[i].name,floor(1000*m.gap)/1000,m.at);
                if(m.gap<2)throw new AssertionError(id+" "+fleet[i].name+" at "+m.at);
            }
        }
    }
    static P local(HarbourPlan h,int u,int v){return new P(h.x(u,v),h.z(u,v));}
    static void pier(HarbourPlan h){
        int x=HarbourPlan.SLIP,v=HarbourPlan.LIP;
        P anchor=local(h,0,190);
        for(int u=x-1;u<=x+1;u++)for(int r=v+2;r<=v+4;r++){
            var p=local(h,u,r);
            if(column(p.x,p.z)<2)throw new AssertionError("water stairs approach "+p);
        }
        // Full-size vessels turn on the port axis, away from the water stairs.
        var spin=new Scan();spin.turn(anchor,0,PI);
        for(var m:spin.room)if(m.gap<=0)throw new AssertionError("anchor "+m.at);
        // Check all five lanes in front of WaterStairs separately. The first
        // row is below the reserved overhead area for masts over eleven blocks.
        for(int u=x-2;u<=x+2;u++)for(int r=v+1;r<=v+7;r++){
            var p=local(h,u,r);
            int water=sample(p.x,p.z,11);
            if(water<0||(water&255)<2||((water>>>8)!=0&&(water>>>8)<=11))
                throw new AssertionError("water stairs clearance "+p);
        }
        System.out.printf("  %s stairFoot=%s anchor=%s%n",h.town,local(h,x,v),anchor);
    }
    // v0.3.6 NavalChart.clear tested a +/-3-tile survey (scale 32).
    // Find an actual unobstructed 193 x 193 sea square off the line of
    // buoys. During combat centres range to 52, with extra room during
    // grapple and boarding. Do not trigger a duel on the route itself.
    static void deployment(List<P> pts,int sign){
        var q=ShippingChart.square(pts,sign);
        System.out.printf("  candidate square centre=%d,%d radius=%d depth=%d%n",
            q.centre().x(),q.centre().z(),q.side()/2,q.depth());
    }
    static void ocean(int[] leg){
        var a=Tidewater.cities[leg[0]];var b=Tidewater.cities[leg[1]];
        var pts=ShippingChart.offshore(a,b);
        var s=new Scan();s.route(pts);
        P start=pts.get(0),end=pts.get(pts.size()-1);
        s.turn(start,a.sign()*PI/2,start.angle(pts.get(1)));
        s.turn(end,pts.get(pts.size()-2).angle(end),-b.sign()*PI/2);
        s.report(a.name()+"--"+b.name());deployment(pts,a.sign());
    }
    public static void main(String[] args){
        if(SEA!=63||Tidewater.cities.length!=5||Tidewater.lanes.length!=3)throw new AssertionError("chart");
        for(var ship:fleet)if(hypot(ship.end,ship.side)>MAX_RAD)throw new AssertionError(ship);
        for(var t:Tidewater.cities){
            var h=HarbourPlan.ALL[t.style()];
            if(h.id<4||!local(h,0,190).equals(new P(t.channelX(350),t.waterZ(350))))
                throw new AssertionError("disconnected city fairway "+h.town);
            var s=new Scan();
            s.route(ShippingChart.approach(t,true));
            s.route(ShippingChart.approach(t,false));
            s.report(t.name());pier(h);
        }
        for(var leg:Tidewater.lanes)ocean(leg);
        Set<RiverSpan> seen=new HashSet<>();
        for(var river:Outflow.channels){
            var s=new Scan();
            s.route(line(river.head,river.end,river::x,river::z));
            s.route(line(river.end,river.head,river::x,river::z));
            s.report(river.name);
            s.spans.forEach((k,v)->{
                if(k.river!=river||!seen.add(k))throw new AssertionError(river.name);
                v.report(k);
            });
        }
        if(seen.size()!=11||!seen.containsAll(Atlas.graph.spans))
            throw new AssertionError("unexpected bridge count "+seen.size());
    }
}
