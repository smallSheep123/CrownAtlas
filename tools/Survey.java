package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import java.util.*;

/** Run without a game. Tracks exact road columns including segment boundaries. */
public final class Survey {
    public static void main(String[] args) throws Exception {
        BakeVillageBanks.main("--verify");
        BakeCoppices.main("--verify");
        surveyPassages();
        var network=Atlas.graph;
        var connected=new HashSet<Integer>();
        connected.add(0);
        for (int i=0;i<network.towns.size();i++)for(int[] link:network.links){
            if(connected.contains(link[0])||connected.contains(link[1])){connected.add(link[0]);connected.add(link[1]);}
        }
        int bad=0,water=0,gaps=0,walk=0,maxStep=0,steep=0,jump=0;
        double length=0;
        int[] roads=new int[5];
        for(var leg:network.legs) {
            length+=leg.len();
            if(Math.abs(leg.y1()-leg.y0())>leg.len()*.20)steep++;
            int old=-999,lastFeet=-999;
            int steps=(int)Math.ceil(leg.len()*1.5);
            for(int i=0;i<=steps;i++){
                var a=leg.a().at(leg.b(),i/(double)steps);
                int x=(int)Math.round(a.x()),z=(int)Math.round(a.z());
                var cell=Atlas.at(x,z);
                if(!cell.road())gaps++;
                int feet=cell.y()*2+(cell.step()?1:0);
                if(i>0&&Math.abs(feet-lastFeet)>1 && ++jump<6)System.out.printf("jump at x%d z%d height %d -> %d%n",x,z,lastFeet,feet);
                lastFeet=feet;
                if(cell.y()<64)water++;
                if(i!=0){
                    int d=Math.abs(old-cell.y());
                    maxStep=Math.max(maxStep,d);
                    if(d>1 && ++bad<=8)System.out.println("step "+d+" at "+x+","+z+" "+leg.type()+" "+old+"->"+cell.y());
                }
                old=cell.y();walk++;roads[leg.type()]++;
            }
        }
        System.out.printf(Locale.ROOT,"%d towns (%d connected), %d links, %.1f km incl. streets, %d landmarks, %d markers%n",
                network.towns.size(),connected.size(),network.links.size(),length/1000,network.places.size(),network.markers.size());
        System.out.println("samples "+walk+" types "+Arrays.toString(roads)+" steps>1 "+bad+" max "+maxStep+" submerged "+water+" missing "+gaps+" steep "+steep);
        System.out.printf("Over half-slab transitions %d, walled cities %d%n",jump,network.towns.stream().filter(t->t.kind()==4).count());
        for(var t:network.places)if(Math.abs(t.x())<1200 && Math.abs(t.z())<1800)
            System.out.printf("  site %d %d %d %d facing %d access %d %d%n",t.kind(),t.x(),t.y(),t.z(),t.turn(),t.footX(),t.footZ());
        int min=512,max=0,bx=0,bz=0;
        for(int z=-15360;z<15360;z+=39)for(int x=-20480;x<20480;x+=39){
            int y=Atlas.at(x,z).y();
            min=Math.min(min,y);if(y>max){max=y;bx=x;bz=z;}
        }
        System.out.printf("sampled height %d..%d, high at %d,%d%n",min,max,bx,bz);
        if(gaps!=0||jump!=0||water!=0||bad!=0||connected.size()!=network.towns.size())
            throw new AssertionError("Route or grade discontinuity in continental network");
        surveySea();
        surveyShipping();
        surveyArchitecture();
        surveyNeighbourhoods();
        surveySlopes();
        surveyFarms();
        int paths=0;
        for(var site:network.places){
            if(site.y()<=Relief.SEA+3)throw new AssertionError("flooded lot "+site);
            int previous=-1;
            for(int sample=0;sample<=70;sample++){
                int x=(int)Math.round(Relief.mix(site.x(),site.footX(),sample/70.));
                int z=(int)Math.round(Relief.mix(site.z(),site.footZ(),sample/70.));
                int y=Atlas.at(x,z).y();
                if(previous!=-1&&Math.abs(previous-y)>1)throw new AssertionError("approach "+site);
                previous=y;
            }
            paths++;
        }
        System.out.println("Approach terrain checked "+paths);
        if(bad+water+gaps+steep+jump!=0 || connected.size()!=network.towns.size())throw new AssertionError("road network");
    }
    // Compare adjacent columns, including the join between the apron and
    // natural relief. A high bridge and the bed beneath it are two surfaces.
    private record SlopeSample(Atlas.Cell cell,double run) {
        double height(){return cell.y()+cell.grade();}
        double bed(){return cell.span()?cell.bed():height();}
    }
    private static final class SlopeSurvey {
        int pairs,decks,cliffs,bridges;
        double maxGround,maxDeck;
        void compare(SlopeSample a,SlopeSample b,int x,int z){
            if(a==null||b==null)return;
            pairs++;
            double change=Math.abs(a.bed()-b.bed());
            maxGround=Math.max(maxGround,change);
            if(change>5)cliffs++;
            if(!Double.isFinite(change)||Math.abs(a.run-b.run)>1.000001||change>6||
                    change>5&&Math.min(a.cell.dist(),b.cell.dist())<=22)
                throw new AssertionError("Terrain seam near "+x+","+z+" "+a+" -> "+b);
            if(a.cell.road()&&b.cell.road()){
                double lift=Math.abs(a.height()-b.height());
                if(!Double.isFinite(lift)||lift>.5)
                    throw new AssertionError("Discontinuous road near "+x+","+z+" "+a+" -> "+b);
                maxDeck=Math.max(maxDeck,lift);
                decks++;
            }
        }
    }
    private static void surveySlopes(){
        var s=new SlopeSurvey();
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            var c=CityPlan.of(t);
            int r=c.limit+105;
            var line=new SlopeSample[2*r+1];
            for(int v=-r;v<=r;v++){
                SlopeSample previous=null;
                for(int u=-r;u<=r;u++){
                    int x=t.x()+u,z=t.z()+v;
                    SlopeSample sample=null;
                    double outside=c.wall(u,v);
                    if(outside>=15){
                        var q=Atlas.at(x,z);
                        double run=c.foothill(u,v);
                        if(outside<=16&&run>16)throw new AssertionError("Wall gap at "+x+","+z);
                        if(q.span()){
                            if(q.bed()>=q.y()||!q.road()||Outflow.distance(x,z)<=28)
                                throw new AssertionError("Bridge foundation at "+x+","+z+" "+q);
                            s.bridges++;
                        }
                        sample=new SlopeSample(q,run);
                        s.compare(previous,sample,x,z);
                        s.compare(line[u+r],sample,x,z);
                    }
                    previous=line[u+r]=sample;
                }
            }
        }
        if(s.pairs==0||s.decks==0||s.bridges==0)throw new AssertionError("Empty city slope survey");
        System.out.printf(Locale.ROOT,"Outskirts: %d pairs max %.3f, %d remote cliffs >5, %d bridge columns, %d adjoining road pairs max %.3f%n",
                s.pairs,s.maxGround,s.cliffs,s.bridges,s.decks,s.maxDeck);
    }
    // Cross the end of every rural approach one column at a time. Count
    // bridge beds and road surfaces separately so a viaduct is not a step.
    private static void surveyFarms(){
        int towns=0,n=0,decks=0,shoulders=0,walkways=0;
        double ground=0,road=0,verge=0;
        for(var t:Atlas.graph.towns)if(t.kind()!=4){
            towns++;
            for(int d=0;d<4;d++){
                for(int v=-28;v<=28;v++){
                    Atlas.Cell prev=null;
                    for(int u=94;u<=184;u++){
                        int x=t.x()+DX[d]*u-DZ[d]*v,z=t.z()+DZ[d]*u+DX[d]*v;
                        var c=Atlas.at(x,z);
                        if(c.span()&&!c.road()){
                            if(!c.spur()||c.bed()>=c.y()||c.water())throw new AssertionError("Footbridge at "+x+","+z);
                            walkways++;
                        }
                        if(prev!=null){
                            double lift=Math.abs(c.y()+c.grade()-prev.y()-prev.grade());
                            if(c.road()&&prev.road()){
                                decks++;road=Math.max(road,lift);
                                if(lift>.500001)throw new AssertionError("Rural road near "+x+","+z+" "+lift);
                            }
                            if(u<=102){
                                n++;
                                double dy=Math.abs((c.span()?c.bed():c.y()+c.grade())-
                                        (prev.span()?prev.bed():prev.y()+prev.grade()));
                                ground=Math.max(ground,dy);
                                if(Math.min(c.dist(),prev.dist())<=22){
                                    shoulders++;
                                    verge=Math.max(verge,dy);
                                    if(dy>1.05)throw new AssertionError("Farm edge near "+x+","+z+" "+dy);
                                }
                            }
                        }
                        prev=c;
                    }
                }
            }
        }
        if(towns==0||walkways==0||decks==0||shoulders==0)throw new AssertionError("No village approaches");
        System.out.printf(Locale.ROOT,"Rural approaches: %d settlements, %d boundary pairs max %.3f, %d verge pairs max %.3f, %d road pairs max %.3f, %d trestle columns%n",
                towns,n,ground,shoulders,verge,decks,road,walkways);
    }
    private static void surveyPassages() throws Exception {
        RoadNotesCheck.main();
        // Raised river arches and their longer grade transitions.
        RoadSurvey.main("8559572f75d55734");
        FenRoadCheck.main();
        RoadAirCheck.main();
        VoyageAudit.main(new String[]{"tools/seatrials.tsv","tools/shoals.tsv"});
        SkiffLines.main(new String[0]);
        LegacyFleetAudit.main(new String[0]);
        LandfallAudit.main(new String[0]);
    }
    private static void surveyNeighbourhoods(){
        LaneViews.verify();
        int open=0,moved=0,towers=0,rows=0,shared=0,buildings=0,all=0,apart=0;
        var uses=new EnumMap<FortPurpose,Integer>(FortPurpose.class);
        var courts=new HashSet<String>();
        var gatesByCity=new HashSet<String>();
        var streetHouses=new HashSet<String>();
        for(var t:Atlas.graph.towns){
            var p=SettlementPlan.get(t.id());
            all+=p.plots.size();
            if(t.kind()!=4)continue;
            var c=CityPlan.of(t);
            var kinds=EnumSet.noneOf(FortPurpose.class);
            buildings+=p.plots.size();
            for(var lot:p.plots){
                var row=p.streets.row(lot);
                if(row==null)continue;
                shared++;
                if(row.index()!=0)continue;
                rows++;
                for(int i=0;i<row.count();i++){
                    int d=lot.face(),dist=(lot.a()+2)*2*i;
                    int x=lot.x()+DZ[d]*dist,z=lot.z()-DX[d]*dist;
                    var other=p.plots.stream().filter(v->v.x()==x&&v.z()==z).findFirst().orElseThrow();
                    var group=p.streets.row(other);
                    if(group==null||group.index()!=i||group.count()!=row.count()||group.seed()!=row.seed()||
                            other.face()!=d||other.a()!=lot.a()||other.b()!=lot.b()||!streetHouses.add(x+":"+z))
                        throw new AssertionError("broken party wall "+lot);
                }
            }
            for(int d=0;d<4;d++){
                var role=FortPurpose.of(c,d);
                if(c.hasGate(d)&&!gatesByCity.add(FortPurpose.label(c,d)))
                    throw new AssertionError("duplicate open gate "+t+" "+FortPurpose.label(c,d));
                uses.merge(role,1,Integer::sum);
                if(!c.hasGate(d)){
                    if(role!=FortPurpose.WATCH)throw new AssertionError("missing gate "+t);
                    if(FortPurpose.battery(c,d))towers++;
                    continue;
                }
                open++;
                if(c.gateShift(d)!=0)moved++;
                if(role==FortPurpose.WATCH||!kinds.add(role))throw new AssertionError("gate repeated "+t);
            }
            if(kinds.size()<2||!kinds.contains(FortPurpose.STATE)||!c.hasGate(p.forum.gate))
                throw new AssertionError("no through route "+t);
            if(kinds.size()<4)apart++;
            for(var court:p.streets.courts)courts.add(CivicForm.label(c,court.kind()));
        }
        System.out.println("Buildings "+all+", city addresses "+buildings+", joined "+shared+" in "+rows+" rows, public courts "+courts.size()+" designs");
        System.out.println("Fortifications "+uses+", gates "+open+", off-centre "+moved+", fewer than four exits in "+apart+" cities, batteries "+towers);
        if(streetHouses.size()!=shared||shared<buildings/2||courts.size()!=72||gatesByCity.size()!=74||moved==0||apart==0)
            throw new AssertionError("neighbourhood coverage");
        var types=new TreeMap<String,Integer>();
        int burials=0,cues=0,spans=0;
        for(var site:Atlas.graph.places){
            types.merge(WaysidePlan.label(site),1,Integer::sum);
            if(WaysidePlan.burial(WaysidePlan.kind(site)))burials++;
            var sign=SpurSurvey.of(site);
            if(!SpurSurvey.hint(site).isEmpty())cues++;
            if(sign.span()>0)spans++;
        }
        System.out.println("Waypoints "+types+", underground "+burials+", cues "+cues+", cross-road checkpoints "+spans);
        if(types.size()<27||burials<100||cues*10<Atlas.graph.places.size()*9||spans==0)
            throw new AssertionError("wayside coverage");
    }
    private static void surveyArchitecture(){
        var sizes=new EnumMap<SettlementPlan.Scale,IntSummaryStatistics>(SettlementPlan.Scale.class);
        var ranks=new EnumMap<CityPlan.Rank,IntSummaryStatistics>(CityPlan.Rank.class);
        var uses=EnumSet.noneOf(SettlementPlan.Use.class);
        var all=Tradition.values();
        int[] cities=new int[all.length],rural=new int[all.length],capitals=new int[all.length];
        for(var t:Atlas.graph.towns){
            var land=Tradition.at(t.x(),t.z());
            var plan=SettlementPlan.get(t.id());
            var city=plan.streets==null?null:plan.streets.city;
            if((city!=null)!=(t.kind()==4)||land!=plan.land)throw new AssertionError("plan mismatch "+t);
            sizes.computeIfAbsent(plan.scale,k->new IntSummaryStatistics()).accept(plan.plots.size());
            var here=EnumSet.noneOf(SettlementPlan.Use.class);
            int radius=city==null?95:city.limit;
            for(var lot:plan.plots){
                boolean first=here.add(lot.use());
                int dx=lot.x()-t.x(),dz=lot.z()-t.z();
                int halfX=DX[lot.face()]==0?lot.a():lot.b();
                int halfZ=DZ[lot.face()]==0?lot.a():lot.b();
                if(Math.abs(dx)+halfX+3>radius||Math.abs(dz)+halfZ+3>radius||
                        Math.abs(dx)-halfX<8||Math.abs(dz)-halfZ<8||lot.approach()<3||
                        Tradition.at(lot.x(),lot.z())!=land)
                    throw new AssertionError(t+" obstructed "+lot);
                if(lot.use()==SettlementPlan.Use.LODGE&&(lot.floors()<2||lot.a()<6||lot.b()<7))
                    throw new AssertionError("small inn "+lot);
                if(first&&(t.id()==0||t.id()==2)){
                    int floor=Atlas.at(lot.doorX(),lot.doorZ()).y();
                    System.out.printf("Visit town=%d %s centre %d %d door %d %d floor %d dir %d floors %d%n",
                        t.id(),lot.use(),lot.x(),lot.z(),lot.doorX(),lot.doorZ(),floor,lot.face(),lot.floors());
                }
            }
            boolean guilds=city!=null&&city.rank!=CityPlan.Rank.KEEP;
            if(!here.contains(SettlementPlan.Use.HOME)||
                    here.contains(SettlementPlan.Use.ACADEMY)!=guilds||here.contains(SettlementPlan.Use.ARMOURY)!=guilds||
                    (t.kind()!=0&&!here.contains(SettlementPlan.Use.LODGE))||
                    (t.kind()==3&&!here.contains(SettlementPlan.Use.FISH)))throw new AssertionError("wrong services "+t);
            uses.addAll(here);
            (city!=null?cities:rural)[land.ordinal()]++;
            for(int a=-radius;a<=radius;a+=radius)for(int b=-radius;b<=radius;b+=radius){
                if(Tradition.at(t.x()+a,t.z()+b)!=land)throw new AssertionError("split "+t);
            }
            if(city==null)continue;
            if(city.capital())capitals[land.ordinal()]++;
            ranks.computeIfAbsent(city.rank,k->new IntSummaryStatistics()).accept(plan.plots.size());
            surveyStreets(plan);
            surveyEstate(city);
        }
        if(uses.size()!=SettlementPlan.Use.values().length)throw new AssertionError(uses);
        int lastSize=0;
        for(var scale:SettlementPlan.Scale.values()){
            var stats=sizes.get(scale);
            if(stats==null||scale!=SettlementPlan.Scale.CITY&&stats.getMin()<=lastSize)
                throw new AssertionError("inconsistent sizes "+scale+stats);
            lastSize=stats.getMax();
            System.out.println("Size "+scale+" "+stats);
        }
        // Mountains and shoreline pinch the buildable area differently in
        // each town. Compare the populations of lots by rank, not a quota.
        double previous=0;
        for(var rank:CityPlan.Rank.values()){
            var stats=ranks.get(rank);
            System.out.println("Rank "+rank+" "+stats);
            if(stats==null||stats.getAverage()<=previous||stats.getMin()==stats.getMax())
                throw new AssertionError("undifferentiated city rank "+rank+" "+stats);
            previous=stats.getAverage();
        }
        for(var land:all){
            int k=land.ordinal();
            if(cities[k]==0||rural[k]==0||capitals[k]!=1)throw new AssertionError("missing or duplicate seat "+land);
            System.out.printf("%s %d cities, %d towns and villages%n",land,cities[k],rural[k]);
        }
    }
    private static void surveyStreets(SettlementPlan plan){
        var t=plan.t;
        var network=plan.streets;
        var city=network.city;
        int r=network.r,n=network.n;
        boolean[] built=new boolean[n*n],reachable=new boolean[n*n];
        var wards=new EnumMap<CityPlan.Ward,Integer>(CityPlan.Ward.class);
        // Check the physical building footprints independently of the
        // allocator, including the three civic courts and roof overhangs.
        for(var court:network.courts)
            checkPlot(city,built,n,r,court.x(),court.z(),15,15);
        for(var lot:plan.plots){
            int x=lot.x()-t.x(),z=lot.z()-t.z();
            int a=DX[lot.face()]==0?lot.a():lot.b();
            int b=lot.a()+lot.b()-a;
            checkPlot(city,built,n,r,x,z,a+1,b+1);
            wards.merge(city.district(x,z),1,Integer::sum);
        }
        // Check both source markings and the city paving pass, including
        // paths which are not part of an intercity journey.
        for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++)
            if(network.street(x,z)>0&&city.wall(x,z)>-15)
                throw new AssertionError("wall on street "+t+" "+x+","+z);
        int bends=0;
        for(int d=0;d<4;d++){
            int previous=0;
            for(int at=0;at<city.radius[d]-15;at++){
                int delta=network.offset(d,at);
                if(delta!=0)bends++;
                if(Math.abs(delta-previous)>1)throw new AssertionError("centreline jump "+t);
                previous=delta;
                if(network.street(at*DX[d]-delta*DZ[d],at*DZ[d]+delta*DX[d])!=3)
                    throw new AssertionError("missing boulevard "+t+" "+d+" "+at);
            }
        }
        if(bends==0)throw new AssertionError("no terrain routing "+t);
        // Check the final route around the landmark and market canopies.
        var forum=plan.forum;
        checkPlot(city,built,n,r,forum.x,forum.z,2,2);
        for(var p:forum.stands)checkPlot(city,built,n,r,p[0],p[1],
                forum.gate%2==0?3:1,forum.gate%2==0?1:3);
        int[] queue=new int[n*n];
        int total=1;queue[0]=r+forum.x-4*DX[forum.gate]+(r+forum.z-4*DZ[forum.gate])*n;
        if(built[queue[0]]||forum.tile(forum.x,forum.z)!=CityForum.ISLAND)
            throw new AssertionError("market square "+t);
        reachable[queue[0]]=true;
        for(int i=0;i<total;i++){
            int x=queue[i]%n-r,z=queue[i]/n-r;
            for(int d=0;d<4;d++){
                int u=x+DX[d],v=z+DZ[d];
                if(forum.tile(u,v)<=0)continue;
                int key=u+r+(v+r)*n;
                if(built[key]||reachable[key])continue;
                reachable[key]=true;queue[total++]=key;
            }
        }
        for(var lot:plan.plots){
            int d=lot.face(),x=lot.x()-t.x(),z=lot.z()-t.z();
            for(int length=lot.b()+2;length<=lot.b()+lot.approach();length++){
                int u=x+DX[d]*length,v=z+DZ[d]*length,key=u+r+(v+r)*n;
                if(Math.abs(u)>r||Math.abs(v)>r||built[key]||
                        length==lot.b()+lot.approach()&&!reachable[key])
                    throw new AssertionError("disconnected street "+t+" "+lot+" at "+u+","+v);
            }
        }
        for(int d=0;d<4;d++){
            int u=city.gateX(d,-16),v=city.gateZ(d,-16),X=city.gateX(d,0),Z=city.gateZ(d,0);
            if(!reachable[u+r+(v+r)*n]||city.wall(X,Z)!=0||
                    Atlas.at(t.x()+X,t.z()+Z).road()!=city.hasGate(d))
                throw new AssertionError("isolated gate "+t+" dir "+d);
        }
        int exits=0;
        for(int d=0;d<4;d++)if(city.hasGate(d)){
            exits++;
            for(int k=-16;k<=16;k++)for(int s=-4;s<=4;s++)
                if(!Atlas.at(t.x()+city.gateX(d,k)-DZ[d]*s,t.z()+city.gateZ(d,k)+DX[d]*s).road())
                    throw new AssertionError("narrow gate "+t+" "+d+" "+k+" "+s);
        }
        if(!city.hasGate(forum.gate)||exits<1)throw new AssertionError("walled market "+t);
        System.out.printf("Exits %s %d %s%n",t.name(),exits,
                Arrays.toString(java.util.stream.IntStream.range(0,4).map(d->city.hasGate(d)?city.gateShift(d):0).toArray()));
        System.out.printf("City %d %s %s [%d,%d] lots=%d %s%n",
                t.id(),city.rank,city.style,t.x(),t.z(),plan.plots.size(),wards);
        if(wards.containsKey(CityPlan.Ward.COURT)||wards.size()!=4||network.courts.size()!=3)
            throw new AssertionError("missing district "+t+" "+wards);
    }
    private static void checkPlot(CityPlan city,boolean[] built,int n,int r,int x,int z,int a,int b){
        for(int i=x-a;i<=x+a;i++)for(int k=z-b;k<=z+b;k++){
            int key=i+r+(k+r)*n;
            if(Math.abs(i)>r||Math.abs(k)>r||built[key]||city.reserved(i,k)||city.wall(i,k)>-15)
                throw new AssertionError("plot overlap "+city.t+" at "+i+","+k);
            built[key]=true;
        }
    }
    private static void surveyEstate(CityPlan c){
        var q=c.estate;
        var road=Atlas.at(RoyalPlan.x(c,q.entry),RoyalPlan.z(c,q.entry));
        if(!road.road()||road.y()!=q.datum(c))throw new AssertionError("royal street "+q);
        int height=0,travel=0;
        for(int j=0;j<q.approach.length-1;j++){
            var a=q.approach[j];var b=q.approach[j+1];
            int du=Integer.signum(b.u()-a.u()),dv=Integer.signum(b.v()-a.v());
            int len=Math.abs(b.u()-a.u())+Math.abs(b.v()-a.v());
            if(du*dv!=0||len<=q.landing()*2||height!=a.h())throw new AssertionError(q);
            for(int k=1;k<=len;k++){
                int h=q.offsetY(j,k);
                if(h<height||h>height+1)throw new AssertionError("bad stair "+q);
                height=h;travel++;
                int x=72+a.u()+k*du,z=-a.v()-k*dv;
                if(!c.reserved(c.rx(x,z),c.rz(x,z)))throw new AssertionError("path outside "+q);
            }
        }
        if(q.rise!=height||q.door.v()!=q.front)throw new AssertionError("landing "+q);
        for(int u=q.left;u<=q.right;u++)for(int v=q.front;v<=q.back;v++){
            int dx=c.rx(72+u,-v),dz=c.rz(72+u,-v);
            var cell=Atlas.at(c.t.x()+dx,c.t.z()+dz);
            if(cell.y()!=q.floorY(c)||cell.road()||!c.high(dx,dz)||c.wall(dx,dz)>-15)
                throw new AssertionError("royal estate "+q+" "+u+","+v);
        }
        for(var path:new RoyalPlan.Stop[][]{q.audience,q.side}){
            var from=path==q.audience?q.door:path[0];
            for(var to:path){
                if(!q.inside(to.u(),to.v())||(from.u()!=to.u()&&from.v()!=to.v()))
                    throw new AssertionError("bad visit "+q+" "+to);
                from=to;
            }
        }
        System.out.printf(Locale.ROOT,"Estate %s entry=%d,%d rise=%d travel=%d seat=%d,%d wing=%d,%d%n",
                q,RoyalPlan.x(c,q.entry),RoyalPlan.z(c,q.entry),height,travel,
                RoyalPlan.x(c,q.seat),RoyalPlan.z(c,q.seat),RoyalPlan.x(c,q.room),RoyalPlan.z(c,q.room));
    }
    private static void surveyShipping(){
        int soundings=0;
        Set<Tidewater.Haven> stops=new HashSet<>();
        for(var h:Tidewater.cities){
            if(Atlas.graph.towns.stream().noneMatch(t->t.kind()==4&&t.x()==h.x()&&t.z()==h.z()))
                throw new AssertionError("Route must end at a walled city: "+h.name());
            for(int i=0;i<=2;i++){
                int y=-511;
                for(int v=0;v<=295;v++){
                    var c=Atlas.at(h.x()+i,h.waterZ(v));
                    if(!c.road()||c.water()||v>0&&Math.abs(y-c.y())>1)
                        throw new AssertionError("Dock road: "+h.name()+" v"+v);
                    y=c.y();
                }
            }
            for(int v=348;v<=h.riverMouth();v++)for(int u=-5;u<=5;u++){
                checkWater(h.channelX(v)+u,h.waterZ(v));soundings++;
            }
        }
        for(var leg:Tidewater.lanes){
            var a=Tidewater.cities[leg[0]];var b=Tidewater.cities[leg[1]];
            if(a.sign()!=b.sign()||a.x()>=b.x())throw new AssertionError("sea route direction");
            stops.add(a);stops.add(b);
            for(int x=a.x();x<=b.x();x++)for(int u=-5;u<=5;u++){
                checkWater(x,a.sign()*(int)Math.round(Tidewater.offshore(x))+u);soundings++;
            }
        }
        if(stops.size()!=Tidewater.cities.length || stops.size()>=Atlas.graph.towns.stream().filter(t->t.kind()==4).count())
            throw new AssertionError("shipping network must be selective");
        var marks=Tidewater.lights();
        for(var m:marks)checkWater(m.x(),m.z());
        System.out.println("Shipping: "+stops.size()+" walled cities only, "+Tidewater.lanes.length+" lanes, "+marks.size()+" marks, "+soundings+" depth samples");
    }
    private static void checkWater(int x,int z){
        var c=Atlas.at(x,z);
        var haven=Tidewater.reach(x,z);
        boolean harbourWater=haven!=null&&haven.distance(z)>=348&&haven.distance(z)<=413&&Math.abs(haven.x()-x)<=5;
        if(c.bed()>59||c.span()||c.road()||c.reserved()&&!harbourWater)
            throw new AssertionError("navigation obstruction "+x+", "+z+" "+c);
    }
    private static void surveySea(){
        // Six-metre soundings in the lake survey window. The four port
        // approaches and all three outflow heads must be in this same basin.
        final int step=6,w=1500,h=1260,x0=Inland.X-w/2*step,z0=Inland.Z-h/2*step;
        byte[] chart=new byte[w*h];
        int[] queue=new int[w*h];
        int seaRoads=0;
        for(int i=0;i<chart.length;i++){
            int x=x0+i%w*step,z=z0+i/w*step;
            var c=Atlas.at(x,z);
            if(c.bed()<=61&&(!c.span()||c.y()>=68&&Outflow.distance(x,z)<=Outflow.FAIRWAY))chart[i]=1;
            if(c.road()&&Inland.shore(x,z)<-182)seaRoads++;
        }
        int count=0;
        for(var port:Inland.ports){
            for(int a=-76;a<=76;a+=4)for(int b=135;b<=247;b++){
                int y=Atlas.at(port.east(a,b),port.south(a,b)).bed();
                if((b<=149&&y!=66)||(b>=168&&y>56))throw new AssertionError("pier "+port+" "+a+","+b+" bed "+y);
            }
            int key=(port.south(0,270)-z0)/step*w+(port.east(0,270)-x0)/step;
            if(count==0 && chart[key]==1){
                int[] dirs={1,-1,w,-w};
                queue[count++]=key;chart[key]=2;
                for(int i=0;i<count;i++){
                    int q=queue[i];
                    for(int d:dirs){
                        int n=q+d;
                        if(n<0||n>=chart.length||d==1&&q%w==w-1||d==-1&&q%w==0)continue;
                        if(chart[n]==1){chart[n]=2;queue[count++]=n;}
                    }
                }
            }
            if(chart[key]!=2)throw new AssertionError("isolated port "+port);
        }
        for(var c:Outflow.channels){
            int a=(c.x(c.head)-x0)/step,b=(c.z(c.head)-z0)/step;
            if(a<0||b<0||a>=w||b>=h||chart[a+w*b]!=2)throw new AssertionError("disconnected outlet "+c.name);
        }
        System.out.printf(Locale.ROOT,"Connected water in lake window %.2f sq km, 4 ports, inner basin road samples %d, signature buildings %d%n",
             count*step*step/1e6,seaRoads,Atlas.graph.places.stream().filter(p->p.kind()>=10&&p.kind()<14).count());
        if(seaRoads!=0||count<500000)throw new AssertionError("inner basin");
        surveyOutflow();
    }
    private static void surveyOutflow(){
        int crossings=0,samples=0;
        for(var c:Outflow.channels){
            if(Relief.coast(c.x(c.end),c.z(c.end))>=-520)throw new AssertionError("inland mouth "+c.name);
            int previous=c.u(c.x(c.head),c.z(c.head));
            boolean under=false;
            for(int v=c.head;v<=c.end;v++){
                int lateral=c.u(c.x(v),c.z(v));
                if(Math.abs(previous-lateral)>3)throw new AssertionError("abrupt bend "+c.name+" "+v);
                previous=lateral;
                for(int u=-Outflow.FAIRWAY;u<=Outflow.FAIRWAY;u++){
                    int x=c.east(v,u),z=c.south(v,u);
                    var cell=Atlas.at(x,z);
                    if(cell.bed()>59||cell.road()&&(!cell.span()||RiverSpan.air(x,z,cell)<RiverSpan.AIR)||cell.reserved()||cell.spur()||
                            Outflow.distance(x,z)!=Math.abs(u))
                        throw new AssertionError("blocked outlet "+c.name+" "+x+","+z+" "+cell);
                    if(u==0){
                        if(!under&&cell.road())crossings++;
                        under=cell.road();
                    }
                    samples++;
                }
            }
        }
        var lights=Outflow.lights();
        for(var b:lights){
            checkWater(b.x(),b.z());
            if(Outflow.distance(b.x(),b.z())<=Outflow.FAIRWAY+4)throw new AssertionError("light inside fairway "+b);
        }
        if(crossings!=11||Atlas.graph.spans.size()!=crossings)throw new AssertionError("Uncertified water crossing");
        System.out.println("Lake to ocean: "+Outflow.channels.length+" rivers, "+crossings+" bridges, "+
                lights.size()+" lights, "+samples+" soundings");
        WaterProfileAudit.main();
    }
}
