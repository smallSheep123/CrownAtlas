package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Relief.*;

/** Control points are metres, not chunks. Curves are cut at the corners and
 * resampled before computing a bounded longitudinal grade in both directions. */
final class Routes {
    static final int KING=0, CART=1, PASS=2, BOARD=3, HUNT=4;
    static final int E=0,S=1,W=2,N=3;
    static final int[] DX={1,0,-1,0}, DZ={0,1,0,-1};
    static final double[] WIDTH={3.55,2.45,1.54,1.58,1.04};
    record Town(String name,int x,int z,int y,int kind,int id){
        double plane(double X,double Z) {
            double dx=X-x,dz=Z-z;
            if(kind==4)return CityPlan.of(this).plane(dx,dz);
            double grade=kind==3?.018:.039;
            return y+grade*((id%2==0?1:-1)*dx*.76+(id%3==0?1:-1)*dz);
        }
        int edge(){return kind==4?CityPlan.rank(id).edge:104;}
        // Keep the road survey tied to the old transition between the
        // internal and external polylines. The wall itself is further in.
        int approach(int dir){return kind==4?edge()-CityPlan.of(this).radius[dir]:0;}
        Point entrance(int dir){
            if(kind!=4)return gate(dir);
            var c=CityPlan.of(this);
            return new Point(x+c.gateX(dir,0),z+c.gateZ(dir,0));
        }
        Point gate(int dir){
            int shift=kind==4?CityPlan.of(this).gateShift(dir):0;
            return new Point(x+DX[dir]*edge()-DZ[dir]*shift,z+DZ[dir]*edge()+DX[dir]*shift);
        }
    }
    record Point(double x,double z){
        double dist(Point p){return Math.hypot(p.x-x,p.z-z);}
        Point at(Point p,double f){return new Point(mix(x,p.x,f),mix(z,p.z,f));}
    }
    record Leg(Point a,Point b,double y0,double y1,double len,int type,double offset) {
        double dx(){return b.x-a.x;}
        double dz(){return b.z-a.z;}
        double factor(double x,double z){return clamp(((x-a.x)*dx()+(z-a.z)*dz())/(len*len));}
        double distanceSq(double x,double z,double t){
            double r=x-a.x-dx()*t,s=z-a.z-dz()*t;
            return r*r+s*s;
        }
        double level(double t){return mix(y0,y1,t);}
    }
    record Place(int x,int z,int y,int kind,int turn,int variant,int footX,int footZ,double footY){}
    record Marker(int x,int z,int type,int dir,int variant){}
    final List<Town> towns=new ArrayList<>();
    final List<RiverSpan> spans=new ArrayList<>();
    final List<Leg> legs=new ArrayList<>();
    final List<Leg> gateLegs=new ArrayList<>();
    final List<Place> places=new ArrayList<>();
    final List<Marker> markers=new ArrayList<>();
    final RoadNotes notes=new RoadNotes();
    final List<int[]> links=new ArrayList<>();
    // Only links between settlements. A gate road can also end at a quay or a field.
    record Crossing(Town from,int dir,Town to,int back,int first,int second,int outside,int limit){}
    final List<Crossing> crossings=new ArrayList<>();
    private final List<Leg> candidates=new ArrayList<>();
    private final Set<Integer> used=new HashSet<>();
    private final Set<Integer> openGates=new HashSet<>();
    boolean gateOpen(Town t,int d){return openGates.contains(t.id*4+d);}
    Routes(){
        Town green=town("青禾村",0,0,81,0), birch=town("白桦驿",-88,-766,112,1),
             red=town("赤脊城",-41,-1568,164,4), reed=town("苇湾",800,38,69,3),
             lea=town("鹿溪磨坊",778,-747,103,0), stone=town("石松寨",-830,-105,114,2),
             gap=town("鸦关",-904,-948,146,2), ford=town("南渡",147,853,77,1),
             cape=town("柳岸村",1015,905,75,3), oak=town("橡木坡",-770,765,91,0);
        road(green,N,birch,S,KING, 0,-183, 83,-296, 65,-419, -97,-563);
        road(birch,N,red,S,KING, -88,-964, 57,-1084, 77,-1193, -41,-1337);
        road(green,E,reed,W,CART, 193,0, 374,0, 493,70, 603,38);
        road(reed,N,lea,S,BOARD, 800,-163, 656,-255, 658,-415, 778,-558);
        road(lea,W,birch,E,CART, 585,-747, 435,-688, 130,-688, 97,-766);
        road(green,W,stone,E,CART, -190,0, -316,56, -514,23,-644,-105);
        road(stone,N,gap,S,PASS, -830,-315,-695,-432,-689,-556,-904,-738);
        road(gap,E,birch,W,HUNT,-697,-948,-550,-813,-427,-856,-300,-766);
        road(gap,N,red,W,PASS,-904,-1156,-718,-1273,-751,-1402,-549,-1506,-359,-1568);
        road(green,S,ford,N,KING,0,165, -97,302, -44,444, 147,651);
        road(ford,E,cape,W,BOARD, 293,853,516,766,690,859,830,905);
        road(reed,S,cape,N,BOARD, 800,238,670,383,783,511,1015,651);
        road(ford,W,oak,E,CART,-42,853,-260,956,-456,909,-586,765);
        road(oak,N,stone,S,HUNT,-770,602,-646,471,-764,368,-830,222);
        // Outer marches. Offset passes and omitted minor links keep the
        // long-distance network connected while leaving unroaded wilderness.
        Town[][] fields=new Town[15][11];
        for(int i=-7;i<=7;i++)for(int j=-5;j<=5;j++){
            if(i==0 && j==0)continue;
            if(i>=1&&i<=4&&Math.abs(j)<=1)continue;
            double bend=fade((Math.max(Math.abs(i),Math.abs(j))-1)*.75);
            int x=i*2510+hash(378,i,j)%1071-535+(int)(bend*(1100*Math.sin(.91*j+.33*i)+490*noise(391,i,j,1.8)));
            int z=j*2455+hash(137,i,j)%879-439+(int)(bend*(1070*Math.sin(.86*i-.42*j)+480*noise(304,i,j,1.6)));
            if(i==0&&Math.abs(x-river(z))<250)x=-361;
            if(i==0&&j==-1){x=-164;z=-2700;}
            if(coast(x,z)<120)continue;
            int y=(int)Math.max(69,Math.min(231,natural(x,z)));
            int kind=hash(78,i,j)%11<2?4:y<74?3:y>137?2:hash(136,i,j)%2;
            var harbour=Tidewater.city(x,z);
            if(harbour!=null&&kind!=4)throw new IllegalStateException("Trade requires a walled city");
            fields[i+7][j+5]=harbour==null?town("",x,z,Math.max(y,kind==4?81:kind==3?69:74),kind):
                    town(harbour.name(),x,z,81,4);
        }
        // The sea has no overland shortcuts. Headlands and four ports are
        // connected by the coastal ring. Port exits remain open to shipping.
        Town west=fields[8][5]=harbour("白帆港",0),north=fields[9][4]=harbour("寒钟港",1),
             east=fields[11][5]=harbour("琥珀津",2),south=fields[10][6]=harbour("南汐湾",3);
        Town nw=fields[8][4]=town("松崖关",2540,-2540,143,2),
             ne=fields[11][4]=town("岬堡",9480,-2810,124,4),
             se=fields[11][6]=town("赭石城",8990,2320,112,4),
             sw=fields[8][6]=town("燕丘",2630,2090,103,0),
             n2=fields[10][4]=town("远望台",7260,-3540,145,2),
             s2=fields[9][6]=town("葡萄谷",4430,2620,88,1);
        road(west,N,nw,S,KING,2170,-189,1962,-578,2051,-1184,2330,-1740,2540,-2210);
        road(nw,E,north,W,PASS,2785,-2540,3070,-2835,3490,-2860,4221,-3297,4765,-3297);
        road(north,E,n2,W,KING,5220,-3297,5590,-3506,6020,-3420,6500,-3650,7000,-3540);
        road(n2,E,ne,W,HUNT,7530,-3540,8180,-3300,8810,-2810,9200,-2810);
        road(ne,S,east,N,CART,9480,-2510,9270,-2330,9570,-1860,9760,-1400,9520,-795);
        road(east,S,se,N,KING,9520,-210,9690,188,9420,887,9160,1450,8990,2030);
        road(south,E,se,W,CART,6800,2517,7260,2670,7790,2460,8280,2240,8740,2320);
        road(s2,E,south,W,KING,4630,2620,5250,2820,5740,2630,6010,2517,6290,2517);
        road(sw,E,s2,W,CART,2830,2090,3550,2320,3840,2620,4180,2620);
        road(west,S,sw,N,BOARD,2170,287,2270,765,2520,1160,2630,1790);
        // A minimum-length backbone plus independent passes, with a bias
        // against long detours through rock. No obligatory north/south rows.
        record Edge(Town a,Town b,int dir,double cost,int dice){}
        List<Edge> edges=new ArrayList<>();
        for(int i=0;i<15;i++)for(int j=0;j<11;j++){
            Town a=fields[i][j];
            if(a==null)continue;
            for(int d:new int[]{E,S}){
                if(i+DX[d]>=15||j+DZ[d]>=11)continue;
                Town b=fields[i+DX[d]][j+DZ[d]];
                if(b==null)continue;
                if(a.id>=west.id&&b.id>=west.id)continue;
                int dice=hash(363,a.x,b.z);
                double cost=Math.hypot(a.x-b.x,a.z-b.z)+Math.abs(a.y-b.y)*4+dice%600;
                edges.add(new Edge(a,b,d,cost,dice));
            }
        }
        int[] region=new int[towns.size()];
        Arrays.setAll(region,i->i);
        for(int i=west.id;i<region.length;i++)region[i]=west.id;
        edges.sort(Comparator.comparingDouble(Edge::cost));
        for(var e:edges) {
            int a=region[e.a.id],b=region[e.b.id];
            if(a==b && e.dice%100>=48)continue;
            connect(e.a,e.dir,e.b,e.dir+2,type(e.a,e.b));
            if(a!=b)for(int i=0;i<region.length;i++)if(region[i]==a)region[i]=b;
        }
        connect(red,N,fields[7][4],S,KING);
        connect(ford,S,fields[7][6],N,KING);
        connect(reed,E,fields[8][5],W,KING);
        connect(stone,W,fields[6][5],E,KING);
        for (Town t:towns) for(int d=0;d<4;d++) if (!used.contains(t.id*4+d)) {
            Point a=new Point(t.x,t.z),b=t.gate(d);
            var h=Tidewater.city(t.x,t.z);
            boolean port=h!=null&&d==(h.sign()==1?S:N);
            // A blind road ends below a watch instead of perforating the
            // curtain wall. Keep one local exit on single-road settlements.
            if(t.kind==4&&!port){
                int count=0;
                for(int i=0;i<4;i++)if(used.contains(t.id*4+i))count++;
                if(count>=2||h!=null)continue;
                int spare=CityPlan.of(t).market;
                if(used.contains(t.id*4+spare))spare=(spare+2)&3;
                if(d!=spare)continue;
            }
            gateRoad(t,d,port?KING:CART);
            if(port){
                legs.add(new Leg(b,new Point(t.x,h.waterZ(258)),t.plane(b.x,b.z),66,258-t.edge(),KING,t.edge()));
            }
        }
    }
    // Keep the gate connection for market selection. Walking, charting
    // and validation use the actual bent road in the public graph.
    private void gateRoad(Town t,int d,int type){
        Point a=new Point(t.x,t.z),b=t.gate(d);
        Leg direct=new Leg(a,b,t.y,t.plane(b.x,b.z),t.edge(),type,0);
        if(t.kind!=4){legs.add(direct);return;}
        openGates.add(t.id*4+d);
        gateLegs.add(direct);
        CityPlan city=CityPlan.of(t);
        int from=t.edge(),to=0;
        for(int k=1;k<t.edge();k++)if(city.streets.offset(d,k)!=0){
            from=Math.min(from,k-1);to=k+1;
        }
        if(to==0){legs.add(direct);return;}
        Point prev=a;double offset=0;
        for(int at=from;at<=t.edge();at=at>=to?t.edge():Math.min(at+5,to)){
            int bend=city.streets.offset(d,at);
            Point next=new Point(t.x+DX[d]*at-DZ[d]*bend,t.z+DZ[d]*at+DX[d]*bend);
            double len=prev.dist(next);
            legs.add(new Leg(prev,next,t.plane(prev.x,prev.z),t.plane(next.x,next.z),len,type,offset));
            if(at==t.edge())break;
            prev=next;offset+=len;
        }
    }
    private static int type(Town a,Town b){
        if(a.kind==4||b.kind==4)return KING;
        if(Math.max(a.y,b.y)<104 && hash(992,a.x,b.z)%3==0)return BOARD;
        if(a.y>160||b.y>160)return hash(22,a.x,b.z)%4==0?HUNT:PASS;
        return switch(hash(82,a.x,b.z)%8){case 0 -> HUNT; case 1 -> KING;default -> CART;};
    }
    private Town town(String name,int x,int z,int y,int kind){
        if(kind==4&&name.isBlank())name=switch(towns.size()){
            case 37->"枫洲城";case 53->"提灯城";case 76->"铁冠城";case 77->"钢印城";
            case 86->"银誓城";case 104->"白尖塔城";case 105->"高堰城";case 107->"纺锤城";
            case 115->"麦束城";case 129->"羽笔城";case 130->"黑曜石城";case 135->"铜铃城";
            case 139->"蜜溪城";case 142->"金锚城";case 144->"星盘城";case 153->"焰角城";
            default->throw new IllegalStateException("Unnamed city "+towns.size());
        };
        if(name.isBlank())name=Hamlets.name(towns.size(),x,z);
        var t=new Town(name,x,z,y,kind,towns.size());
        towns.add(t);
        return t;
    }
    private Town harbour(String name,int index){
        var p=Inland.ports[index];
        return town(name,p.x(),p.z(),69,3);
    }
    private void connect(Town a,int ad,Town b,int bd,int type){
        Point p=a.gate(ad),q=b.gate(bd);
        double len=p.dist(q);
        int steps=Math.max(4,(int)(len/343));
        int[] points=new int[2*(steps+1)];
        for(int i=0;i<=steps;i++){
            double t=i/(double)steps;
            double f=.07+.86*t;
            double side=i==0||i==steps?0:noise(27,a.x+i*193,b.z,211)*Math.min(298,len*.14);
            int x=(int)(mix(p.x,q.x,ad==E?f:fade(t))+side*DZ[ad]);
            int z=(int)(mix(p.z,q.z,ad==E?fade(t):f)+side*DX[ad]);
            points[2*i]=x;points[2*i+1]=z;
        }
        road(a,ad,b,bd,type,points);
    }
    private void road(Town a,int ad,Town b,int bd,int type,int... control) {
        if(!used.add(a.id*4+ad)||!used.add(b.id*4+bd))throw new IllegalStateException("shared exit");
        links.add(new int[]{a.id,b.id,type});
        Point p=a.gate(ad),q=b.gate(bd);
        int first=legs.size();
        gateRoad(a,ad,type);
        int second=legs.size();
        gateRoad(b,bd,type);
        int outside=legs.size();
        List<Point> path=new ArrayList<>();
        path.add(p);
        for(int n=0;n<control.length;n+=2){
            Point point=new Point(control[n],control[n+1]);
            // A knot just outside a city used to be on the old axial line.
            // Move it with the gate so no road doubles back along the wall.
            if(n==0&&a.kind==4&&point.dist(p)<108)
                point=new Point(ad%2==1?p.x:point.x,ad%2==0?p.z:point.z);
            if(n==control.length-2&&b.kind==4&&point.dist(q)<108)
                point=new Point(bd%2==1?q.x:point.x,bd%2==0?q.z:point.z);
            path.add(point);
        }
        path.add(q);
        for(int k=0;k<2;k++) {
            List<Point> round=new ArrayList<>();round.add(p);
            for(int i=1;i<path.size();i++) {
                Point v=path.get(i-1),w=path.get(i);
                round.add(v.at(w,.22));round.add(v.at(w,.78));
            }
            round.add(q);path=round;
        }
        List<Point> points=new ArrayList<>();points.add(p);
        for(int i=1;i<path.size();i++){
            Point v=path.get(i-1),w=path.get(i);
            int count=(int)Math.ceil(v.dist(w)/26);
            for(int k=1;k<=count;k++)points.add(v.at(w,k/(double)count));
        }
        int last=points.size()-1;
        double[] d=new double[last+1],h=new double[last+1];
        double limit=type==KING?.135:type==PASS||type==HUNT?.195:.158;
        h[0]=a.plane(p.x,p.z);h[last]=b.plane(q.x,q.z);
        for(int i=1;i<=last;i++)d[i]=d[i-1]+points.get(i-1).dist(points.get(i));
        for(int i=1;i<last;i++){
            Point v=points.get(i);
            double raw=natural((int)v.x,(int)v.z);
            double ideal=Math.max(68,Math.min(292,raw));
            double dist=Math.min(d[i],d[last]-d[i]);
            double ramp=mix(h[0],h[last],d[i]/d[last]);
            double y=mix(ramp,ideal,fade(dist/142)*.94);
            if(raw<64&&dist>130)y=68;
            h[i]=cap(y,h[i-1],limit*(d[i]-d[i-1]));
        }
        for(int i=last-1;i>0;i--)h[i]=cap(h[i],h[i+1],limit*(d[i+1]-d[i]));
        RiverSpan.plan(spans,points,d,h,limit,type,a.id,b.id);
        var road=notes.start(type,a,ad,b,bd,d[last]);
        double next=d[last]<600?d[last]*.5:213;
        for(int i=1;i<=last;i++) {
            Leg l=new Leg(points.get(i-1),points.get(i),h[i-1],h[i],d[i]-d[i-1],type,d[i-1]);
            legs.add(l);
            if(d[i]>=next && d[i]<d[last]-108){
                candidates.add(l);next+=340+hash(742,i,a.id)%161;
            }
            if((int)(d[i]/137)>(int)(d[i-1]/137) && d[i]<d[last]-42) {
                int v=hash(913,i,a.id),side=(v%2==1?1:-1);
                double r=(WIDTH[type]+2.45)*side/l.len;
                int x=(int)Math.round(l.b.x-l.dz()*r),z=(int)Math.round(l.b.z+l.dx()*r);
                int dir=Math.abs(l.dx())>Math.abs(l.dz())?l.dx()*side>0?N:S:l.dz()*side>0?E:W;
                var marker=new Marker(x,z,type,dir,v);
                markers.add(marker);
                if(road!=null)road.offer(marker,l,d[i]);
            }
        }
        crossings.add(new Crossing(a,ad,b,bd,first,second,outside,legs.size()));
    }
    private static double cap(double y,double a,double delta){return Math.min(a+delta,Math.max(y,a-delta));}

    void sites(java.util.function.BiFunction<Integer,Integer,Atlas.Tile> lookup) {
        int id=0;
        for(Leg l:candidates){
            int v=hash(991,(int)l.a.x,(int)l.a.z);
            for(int j=0;j<4;j++){
                double r=(j<2?39:51)*(((j+v)&1)==0?1:-1)/l.len;
                int x=(int)Math.round(l.a.x-l.dz()*r),z=(int)Math.round(l.a.z+l.dx()*r);
                var tile=lookup.apply(x,z);
                if(natural(x,z)<65 || Math.abs(x-river(z))<50 || inPort(x,z))continue;
                if(tile.roads.stream().anyMatch(k->k.distanceSq(x,z,k.factor(x,z))<32*32))continue;
                if(tile.towns.stream().anyMatch(t->Math.max(Math.abs(t.x-x),Math.abs(t.z-z))<t.edge()+41))continue;
                int turn=Math.abs(l.dx())>Math.abs(l.dz())?l.dx()*r>0?2:0:l.dz()*r>0?3:1;
                int k=id<10?new int[]{4,0,9,7,3,8,1,2,5,6}[id]:v%10;
                places.add(new Place(x,z,Math.max(71,(int)Math.round(l.y0)+2),k,turn,v,
                         (int)Math.round(l.a.x),(int)Math.round(l.a.z),l.y0));
                id++;break;
            }
        }
        for(Inland.Island island:Inland.isles)if(island.relic()>=0) {
            int x=island.x(),z=island.z(),y=(int)natural(x,z);
            double pathY=cap(natural(x,z+35),y,5);
            places.add(new Place(x,z,y,island.relic(),0,hash(539,x,z),x,z+35,pathY));
        }
        for(Town town:towns)if(town.kind!=4&&town.kind!=3)signature(town,lookup);
        stoppingPlaces(lookup);
    }
    // Survey long empty stretches separately from the original clearings.
    // Only one marker in a long gap can acquire a second stop. Anchor a
    // fresh branch to the projected tread, never to the marker's shoulder.
    private void stoppingPlaces(java.util.function.BiFunction<Integer,Integer,Atlas.Tile> lookup){
        for(Marker m:markers){
            if(m.variant()%5!=2||Math.abs(m.x)<1240&&Math.abs(m.z)<1800)continue;
            Leg line=null;double f=0,best=100;
            for(var l:lookup.apply(m.x,m.z).roads){
                double u=l.factor(m.x,m.z),d=l.distanceSq(m.x,m.z,u);
                if(d<best&&l.len>4){line=l;f=u;best=d;}
            }
            if(line==null||line.level(f)<70)continue;
            Point foot=line.a.at(line.b,f);
            for(int side:new int[]{1,-1}){
                double off=side*(38+m.variant%11)/line.len;
                int x=(int)Math.round(foot.x-off*line.dz()),z=(int)Math.round(foot.z+off*line.dx());
                double raw=natural(x,z);
                if(raw<67||Math.abs(raw-line.level(f))>13||inPort(x,z)||
                        Math.abs(x-river(z))<67||Outflow.bed(x,z,raw)<raw-1)continue;
                var tile=lookup.apply(x,z);
                if(tile.towns.stream().anyMatch(t->Math.max(Math.abs(t.x-x),Math.abs(t.z-z))<t.edge()+97)||
                   tile.roads.stream().anyMatch(l->l.distanceSq(x,z,l.factor(x,z))<34*34))continue;
                int choice=hash(730,x,z)%12;
                int k=choice<6?choice:choice<=8?switch(Tradition.region(x,z)){
                    case RIVER,BAY->7;case SAND,GRAIN->6;default->8;
                }:m.type==HUNT?2:m.type==PASS?5:m.type==BOARD?1:0;
                boolean skip=false;
                for(Place p:places){
                    long a=p.x-x,b=p.z-z,d=a*a+b*b;
                    if(d<171*171||d<610*610&&WaysidePlan.kind(p)==WaysidePlan.kind(x,z,14+k,m.variant)){
                        skip=true;break;
                    }
                }
                if(skip)continue;
                int turn=Math.abs(line.dx())>Math.abs(line.dz())?line.dx()*off>0?2:0:line.dz()*off>0?3:1;
                places.add(new Place(x,z,(int)Math.round(line.level(f))+2,14+k,turn,hash(738,x,z),
                        (int)Math.round(foot.x),(int)Math.round(foot.z),line.level(f)));
                break;
            }
        }
    }
    private static boolean inPort(int x,int z){
        var ocean=Tidewater.reach(x,z);
        if(ocean!=null && Math.abs(x-ocean.channelX(ocean.distance(z)))<145)return true;
        for(var p:Inland.ports)if(Math.abs(p.u(x,z))<=124 && p.v(x,z)>55&&p.v(x,z)<310)return true;
        return false;
    }
    // One entrance landmark on the actual approach to each non-walled inland
    // settlement. Align its path to the centre of an existing road segment.
    private void signature(Town town,java.util.function.BiFunction<Integer,Integer,Atlas.Tile> lookup){
        int v=hash(545,town.x,town.z);
        int type=town.kind==0?0:town.kind==2?2:town.id==1?1:3;
        for(int k=0;k<16;k++){
            int dir=(town.id==0?S:town.id==1?N:v%4)+(k/2)%4;dir&=3;
            if(!used.contains(town.id*4+dir))continue;
            int gap=k<8?157:191;
            int a=town.x+DX[dir]*gap,b=town.z+DZ[dir]*gap;
            Leg nearest=null;
            double best=32*32,u=0;
            for(Leg l:lookup.apply(a,b).roads){
                double t=l.factor(a,b),ds=l.distanceSq(a,b,t);
                if(ds<best){best=ds;nearest=l;u=t;}
            }
            if(nearest==null)continue;
            Point foot=nearest.a.at(nearest.b,u);
            int side=(dir+(k%2==0?1:3))%4;
            int x=(int)Math.round(foot.x)+DX[side]*44,z=(int)Math.round(foot.z)+DZ[side]*44;
            if(inPort(x,z)||natural(x,z)<65||Math.abs(x-river(z))<52)continue;
            var tile=lookup.apply(x,z);
            if(tile.roads.stream().anyMatch(l->l.distanceSq(x,z,l.factor(x,z))<34*34))continue;
            if(places.stream().anyMatch(s->Math.abs(x-s.x)<73&&Math.abs(z-s.z)<73))continue;
            int y=(int)Math.round(nearest.level(u))+3;
            int turn=(side+1)%4;
            places.add(new Place(x,z,y,10+type,turn,v,(int)Math.round(foot.x),(int)Math.round(foot.z),nearest.level(u)));
            return;
        }
    }
}
