package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.*;

/** Immutable after construction. Bucket lookup also covers overlapping chunks
 * and trees whose anchors lie on the neighbouring side of a seam. */
final class Atlas {
    static final Routes graph=new Routes();
    static final class Tile {
        RiverSpan crossing;
        final List<Leg> roads=new ArrayList<>();
        final List<Town> towns=new ArrayList<>();
        final List<Place> places=new ArrayList<>();
        final List<Place> banks=new ArrayList<>();
        final List<Gully> gullies=new ArrayList<>();
        final List<Marker> markers=new ArrayList<>();
        final List<Coppice> clearings=new ArrayList<>();
        final List<Tidewater.Beacon> lights=new ArrayList<>();
    }
    private static final Tile VOID=new Tile();
    private static final Tile[] index=new Tile[384*288];
    private static void register(int x,int z,int r,java.util.function.Consumer<Tile> add){
        for(int i=(x-r)>>7;i<=(x+r)>>7;i++)for(int j=(z-r)>>7;j<=(z+r)>>7;j++){
            int k=(j+144)*384+i+192;
            Tile tile=index[k];
            if(tile==null)index[k]=tile=new Tile();
            add.accept(tile);
        }
    }
    static Tile tile(int x,int z){
        int i=(x>>7)+192,j=(z>>7)+144;
        if(i<0||j<0||i>=384||j>=288)return VOID;
        Tile t=index[j*384+i];
        return t==null?VOID:t;
    }
    static {
        for(Town t:graph.towns)register(t.x(),t.z(),t.edge()+112,b->b.towns.add(t));
        for(Leg l:graph.legs)register((int)(l.a().x()+l.b().x())/2,(int)(l.a().z()+l.b().z())/2,
                118+(int)(l.len()/2),b->b.roads.add(l));
        for(var s:graph.spans)register(s.x,s.z,RiverSpan.RUN+4,t->{
            if(t.crossing!=null)throw new IllegalStateException("Overlapping bridge indexes");
            t.crossing=s;
        });
        graph.sites(Atlas::tile);
        for(Place s:graph.places){
            register(s.x(),s.z(),88,b->b.places.add(s));
            register(s.x(),s.z(),WaysideBank.RANGE,b->b.banks.add(s));
        }
        for(var g:Gully.open(graph.places))
            register(g.site.x(),g.site.z(),Gully.R,b->b.gullies.add(g));
        for(var c:Coppice.load())register(c.x(),c.z(),Coppice.RANGE,b->b.clearings.add(c));
        for(Marker m:graph.markers)register(m.x(),m.z(),18,b->b.markers.add(m));
        for(var light:Inland.lights())register(light.x(),light.z(),21,b->b.lights.add(light));
        for(var light:Tidewater.lights())register(light.x(),light.z(),21,b->b.lights.add(light));
        for(var light:Outflow.lights())register(light.x(),light.z(),21,b->b.lights.add(light));
    }
    record Cell(int y,int bed,int district,int route,double dist,double along,double grade,
                boolean reserved,boolean span,boolean quay,boolean spur) {
        boolean road(){return route>=0 && dist<=WIDTH[route];}
        boolean water(){return bed<SEA;}
        boolean step(){return road() && grade>=.5;}
    }
    static Cell at(int x,int z){
        return Gully.adjust(x,z,surveyed(x,z));
    }
    static Cell surveyed(int x,int z){
        return VillageBank.adjust(x,z,uncut(x,z));
    }
    // Base field for the bank survey. Never enter the bank cache from here.
    static Cell uncut(int x,int z){
        Tile tile=tile(x,z);
        // Cut the final river valleys beneath surveyed roads. The preliminary
        // relief used to select towns, roads and old monuments stays unchanged.
        double coastD=coast(x,z),lakeD=Inland.distance(x,z);
        double raw=Outflow.bed(x,z,natural(x,z,coastD,lakeD)),level=WaysideBank.form(tile,x,z,raw),riverbed=raw;
        double best=101*101,f=0;
        Leg line=null;
        for(Leg leg:tile.roads){
            double t=leg.factor(x,z),d=leg.distanceSq(x,z,t);
            if(d<best){best=d;f=t;line=leg;}
        }
        double distance=Math.sqrt(best),along=0;
        int route=-1;
        boolean reserved=false,span=false,quay=false,spur=false;
        double lotWeight=0,spurWeight=0,spurY=0,dry=1,weather=1;
        if(line!=null){
            route=line.type();along=line.offset()+line.len()*f;
            double grade=line.level(f);
            boolean arches=x>=196&&x<=280&&Math.abs(z)<=5;
            if(x>=169&&x<=307&&Math.abs(z)<30){
                double rise=clamp(Math.min(x-169,307-x)/27.);
                grade=mix(grade,72,rise*fade((30-Math.abs(z))/15.));
            }
            // Leave the riverbed intact below the bridge deck. Across marsh
            // land, timber piles sit at their actual riverbed elevation.
            if(arches)route=KING;
            double w=WIDTH[route];
            boolean wet=raw<=SEA;
            boolean marshDeck=route==BOARD&&marsh(x,z)>.24;
            quay=route==BOARD&&(raw<66.6||marshDeck);
            double skirt=w+2.6;
            double rise=Math.abs(grade-raw);
            double reach=Math.min(92,16+rise*1.3);
            double cut=slope(clamp((distance-skirt)/reach),rise);
            RiverSpan bridge=RiverSpan.on(tile,x,z,along,route);
            double raised=bridge==null?0:bridge.support(grade,raw,along);
            if(wet||marshDeck||arches){
                span=distance<=w;
                dry=0;
                if(span)level=grade;
            } else {
                level=mix(grade,level,cut);
                if(raw<SEA+6||raised>0) {
                    // Continue the same dry bank below the first spans so it
                    // cannot end in a vertical cut at the bridge's edge.
                    dry=ramp(clamp((raw-SEA)/6))*(1-raised);
                    if(distance>w)level=mix(raw,level,dry);
                    else {
                        riverbed=mix(raw,level,dry);
                        span=true;
                    }
                }
            }
            if(!arches&&x>=176&&x<=320&&Math.abs(z)<=4 && distance<=w) {
                span=false;
                level=grade;
            }
        }
        for(Place s:tile.places){
            int dx=x-s.x(),dz=z-s.z(),d=Math.max(Math.abs(dx),Math.abs(dz));
            if(d>72)continue;
            if(d<=23)reserved=true;
            if(d<40)weather=Math.min(weather,fade((d-23)/17.));
            double plateau=s.y()+dx*.032+dz*.038;
            double u=s.footX()-s.x(),v=s.footZ()-s.z();
            double t=clamp((dx*u+dz*v)/(u*u+v*v));
            double a=dx-u*t,b=dz-v*t,ds=Math.sqrt(a*a+b*b);
            // Side paths meet the middle of the nearest public road.
            if(d>14 && ds<9){
                double weight=fade((9-ds)/6)*fade((d-14)/5.);
                if(weight>spurWeight){
                    spurWeight=weight;
                    spurY=mix(s.y()+.032*u*.41+.038*v*.41,s.footY(),clamp((t-.41)/.59));
                }
                if(ds<2.2)spur=true;
                if(ds<4 && distance>5)reserved=true;
            }
            if(d<70){
                double weight=WaysideBank.weight(x,z,dx,dz,d,distance);
                lotWeight=Math.max(lotWeight,weight);
                level=mix(level,plateau,weight);
            }
        }
        if(level>127 && distance>6 && !reserved){
            double weathering=fade((distance-6)/24)*fade((level-127)/52);
            double relief=noise(521,x,z,7)*2.1+noise(322,x,z,24)*4.2;
            level+=weathering*relief*weather;
        }
        for(Town t:tile.towns){
            int dx=x-t.x(),dz=z-t.z(),d=Math.max(Math.abs(dx),Math.abs(dz));
            int radius=t.edge()-6;
            if(d>radius+109)continue;
            CityPlan city=t.kind()==4?CityPlan.of(t):null;
            double outside=city==null?farmEdge(dx,dz,radius):city.wall(dx,dz)-16;
            if(outside<=0)reserved=true;
            double plane=city==null?t.plane(x,z):city.height(dx,dz);
            if(city==null&&distance>7&&d>16&&d<160)
                plane+=meadow(t,x,z,d,distance,raw);
            boolean approach=outside>0;
            if(approach){
                double rise=Math.abs(plane-raw);
                double blend=(city==null?pasture(x,z,outside,rise,distance):
                        foothill(city,dx,dz,d,rise,distance))*(1-lotWeight);
                if(route>=0&&distance<=WIDTH[route]){
                    if(city==null&&outside<26)level=mix(plane,level,fade(outside/26.));
                    // Keep the surveyed road deck. Where it becomes a bridge,
                    // carry the sloping shore underneath it all the way down
                    // to the natural bed. No solid wall at the end of a gate.
                    if(span){
                        riverbed=mix(riverbed,Math.min(level,plane),blend);
                        if(riverbed>level-1.5&&d<t.edge()+30)span=false;
                    }
                }else{
                    level=mix(level,plane,blend);
                    if(city!=null&&!reserved&&route>=0&&!spur&&!span&&!quay&&lotWeight==0&&spurWeight==0)
                        level+=MountainCut.relief(tile,city,dx,dz,distance,raw-plane,level-plane);
                    if(city==null&&route>=0&&distance<WIDTH[route]+9&&dry>0&&blend>0){
                        double shoulder=fade((WIDTH[route]+9-distance)/7.)*dry;
                        double lane=mix(plane,line.level(f),fade(outside/26.));
                        level+=(lane-plane)*blend*shoulder;
                    }
                    if(city!=null&&!reserved&&distance>6&&level>66&&blend>0&&lotWeight<.999&&spurWeight==0)
                        level+=runnels(city,x,z,dx,dz,distance,level,Math.abs(plane-raw),blend)*(1-lotWeight);
                }
            }else{
                level=mix(level,plane,1-lotWeight);
            }
            if(city!=null&&outside<=0){
                if(city.high(dx,dz)){
                    level=city.estate.floorY(city);
                    route=-1;
                }else{
                    int cross=city.streets.cross(dx,dz);
                    int side=Math.abs(dx)>Math.abs(dz)?(dx>=0?E:W):(dz>=0?S:N);
                    boolean lane=cross<=5&&(city.wall(dx,dz)<=-15||city.hasGate(side));
                    route=lane?KING:-1;
                    distance=lane?cross*.69:101;
                }
            }
            if(!approach&&(city==null||d<=radius || (d<t.edge()+30 && (span||quay)))){
                span=false;quay=false;
            }
            if(d<=12) {
                distance=Math.min(distance,Math.max(0,Math.hypot(dx,dz)-7));
                route=KING;
            }
        }
        if(spurWeight>0 && (route<0 || distance>WIDTH[route])){
            if(distance<=5 && line!=null)spurY=mix(line.level(f),spurY,fade((distance-2)/3.));
            level=mix(level,spurY,spurWeight);
        }
        if(Inland.within(x,z))for(var p:Inland.ports) {
            int v=p.v(x,z),u=Math.abs(p.u(x,z));
            if(u>127 || v<98 || v>336)continue;
            double mask=fade((125-u)/45.)*fade((334-v)/80.);
            double apron=v<=135?mix(level,66,fade((v-98)/37.)):v<=149?66:
                    v<=167?66-(v-149)*10./18:Math.min(raw,56);
            level=mix(level,apron,mask);
            if(u<=80&&v<=253){
                reserved=true;span=false;quay=false;
                if(v<=135){distance=u;route=CART;}
                else route=-1;
            }
        }
        var ocean=Tidewater.reach(x,z);
        if(ocean!=null){
            int v=ocean.distance(z),u=Math.abs(x-ocean.x());
            if(v>=258&&v<=413&&u<=80){
                reserved=true;span=false;quay=false;
                level=raw;
                if(v<=295){distance=u;route=KING;}else route=-1;
            }
        }
        int y=(int)Math.floor(level);
        if(y<SEA-3&&!reserved&&!span&&!quay&&!spur&&route<0){
            int raised=Shoal.bed(x,z,y);
            if(raised>y){y=raised;level=raised;}
        }
        int bed=span?Math.min((int)Math.floor(riverbed),y-1):y;
        int district=district(x,z,y,coastD,lakeD);
        return new Cell(y,bed,district,route,distance,along,level-y,reserved,span,quay,spur);
    }

    // Ease the first and last tenth; keep cliffs at a steadier grade between
    // them. A full cubic ease concentrates a disproportionate part of a deep
    // road cut at its half-way point.
    private static double ramp(double t){
        return t<.1?t*t/.18:t>.9?1-(1-t)*(1-t)/.18:(t-.05)/.9;
    }
    /** Rain gathers between ribs of exposed bedrock. Keep foundations,
     * shoulders at the gate, boat channels and the road survey unchanged.
     * The two oblique coordinates avoid tracing the rectangular block grid. */
    private static double runnels(CityPlan city,int x,int z,int dx,int dz,double distance,
                                  double level,double rise,double blend){
        double run=city.foothill(dx,dz)-16;
        double w=fade((run-2)/21.)*fade((102-run)/26.)*fade((distance-6)/16.)
                *fade((level-66)/10.)*fade(blend*4.)*(1-.78*fade((rise-64)/65.));
        if(w<.002)return 0;
        double u=.82*x-.57*z,v=.57*x+.82*z;
        double twist=noise(2044,u,v,29)*5;
        double cut=1-fade(Math.abs(noise(1884,u+twist,v*.74,17))/.37);
        double rock=noise(673,u+twist,v,16)*1.52+noise(774,u,v,7)*.54;
        return w*(rock-(cut-.34)*(1.3+2.8*fade((rise-5.)/30.)));
    }
    private static double slope(double t,double rise){
        return mix(fade(t),ramp(t),fade((rise-95)/100));
    }
    // Round off the corners beyond the last occupied farm lot.
    private static double farmEdge(int x,int z,int radius){
        int a=Math.abs(x),b=Math.abs(z);
        if(a<=62||b<=62)return Math.max(a,b)-radius;
        int u=a-62,v=b-62;
        return Math.sqrt(u*u+v*v)+62-radius;
    }
    private static double meadow(Town t,int x,int z,int edge,double distance,double raw){
        double w=fade((distance-7)/30.)*fade((edge-16)/48.)*fade((160-edge)/68.);
        // Floodplains settle at the quays. Keep the surveyed approaches
        // to each building and the middle of each road at their old level.
        double depth=t.kind()==3?.38:t.kind()==0?1.19:.91;
        return w*depth*(1.38*Math.tanh((raw-t.y())/17.)
                +1.64*noise(413,x,z,36)+.55*noise(425,x,z,15));
    }
    // At a village edge the bridge must not exchange its deck for the bed
    // or lose its banks in the first column beyond the last farm. Release
    // deep valleys more slowly, keeping the line of the road itself intact.
    private static double pasture(int x,int z,double run,double rise,double distance){
        if(run>=106)return 0;
        double reach=Math.min(106,92+noise(531,x,z,68)*12+12*fade(rise/72));
        double blend=1-slope(clamp(run/reach),rise);
        if(distance<38)blend*=1-fade(run/(32+Math.min(65,rise)))*fade((38-distance)/30);
        return blend;
    }
    private static double foothill(CityPlan c,int dx,int dz,int d,double rise,double distance){
        double run=Math.max(0,c.foothill(dx,dz)-16);
        if(run>=104)return 0;
        int x=c.t.x()+dx,z=c.t.z()+dz;
        double steep=fade((rise-12)/46);
        double rock=noise(523,x,z,73)*11+noise(542,x,z,38)*7;
        double reach=Math.min(104,86+14*steep+(1-.56*steep)*rock+24*fade((rise-100)/120));
        double blend=1-slope(clamp(run/reach),rise);
        // The sea gates lead onto a surveyed stone apron, 80 blocks either
        // side of the harbour centre. Join it along its whole landward edge.
        if(c.port!=null&&Math.abs(dx)<112){
            int v=c.port.sign()*dz;
            blend*=1-fade((v-c.limit)/(258.-c.limit))*fade((112-Math.abs(dx))/32.);
        }
        // At the threshold the entire shoulder shares the city's surface.
        // Gradually release it along the road so the wet side of a gate
        // cannot drop to the lake in a single column.
        if(distance<22){
            double coast=Math.max(0,c.limit+30-d);
            double release=coast==0?1:fade(run/(run+coast));
            blend*=1-release*fade((22-distance)/17);
        }
        return blend;
    }
}
