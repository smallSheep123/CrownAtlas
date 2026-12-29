package cn.crownatlas;

import java.util.*;
import java.nio.file.*;
import static cn.crownatlas.Relief.SEA;
import static java.lang.Math.*;

/** Headless. Check the entire writable rectangle of each sea mark, not
 * just its anchor. An optional TSV also checks straight boat runs. */
public final class VoyageAudit {
    // River/sea coverage only. SkiffLines verifies freshwater projections.
    private static final List<SeaMarks.Site> sites=SeaMarks.sites().stream()
            .filter(s->s.form()!=SeaMarks.Form.SHOAL).toList();
    private static final List<Tidewater.Beacon> lights=new ArrayList<>();
    private static double fairway=1e6,mooring=1e6,road=1e6,dock=1e6;
    private static void check(boolean ok,String msg){
        if(!ok)throw new AssertionError(msg);
    }
    private static double gap(SeaMarks.Site s,int x,int z,int a,int b){
        return hypot(max(0,abs(s.x()-x)-a-s.rx()),max(0,abs(s.z()-z)-b-s.rz()));
    }
    private static void sites(){
        for(var s:sites){
            int wet=0;
            for(int x=s.x()-s.rx();x<=s.x()+s.rx();x++)for(int z=s.z()-s.rz();z<=s.z()+s.rz();z++){
                var c=Atlas.at(x,z);
                if(c.water())wet++;
                if(c.road()||c.span()||c.spur()||c.reserved()||c.quay())
                    throw new AssertionError("occupied "+x+","+z);
            }
            check(wet>0&&Atlas.at(s.x(),s.z()).water(),"dry site "+s);
            for(var h:Inland.ports)dock=min(dock,gap(s,h.x(),h.z(),248,248));
            for(var h:Tidewater.cities)dock=min(dock,gap(s,h.x(),h.portZ(),80,248));
            for(var b:lights){
                int r=b.kind()<2?1:4;
                mooring=min(mooring,gap(s,b.x(),b.z(),r,r));
            }
            // Subtract the full circumscribed radius for a conservative
            // lower bound, also on oblique segments.
            double radius=hypot(s.rx(),s.rz());
            for(var l:Atlas.graph.legs){
                double d=l.distanceSq(s.x(),s.z(),l.factor(s.x(),s.z()));
                road=min(road,sqrt(d)-radius);
            }
            for(var v:sites)if(v!=s)check(gap(s,v.x(),v.z(),v.rx(),v.rz())>0,"overlap "+s);
            for(var p:Atlas.graph.places)if(gap(s,p.x(),p.z(),68,68)<10)
                throw new AssertionError("wayside overlap "+s);
        }
    }
    private static void routes(){
        Set<SeaMarks.Site> served=new HashSet<>();
        Set<Tidewater.Haven> ports=new HashSet<>();
        check(Outflow.channels.length==3&&Tidewater.lanes.length==3&&Tidewater.cities.length==5,"changed chart");
        // Coverage is a horizontal range proxy, not a visibility guarantee.
        for(int k=0;k<6;k++){
            Set<SeaMarks.Site> nearby=new HashSet<>();
            int seen=0,n=0;
            if(k<3){
                var c=Outflow.channels[k];
                for(int v=c.head;v<=c.end;v++){
                    if(sample(c.x(v),c.z(v),c.axis==0?0:Outflow.FAIRWAY,c.axis==0?Outflow.FAIRWAY:0,nearby))seen++;
                    n++;
                }
                int id=k+1;
                check(nearby.stream().anyMatch(s->s.form()==SeaMarks.Form.LIGHT&&s.relief()==id),"light count "+id);
            }else{
                var leg=Tidewater.lanes[k-3];
                var a=Tidewater.cities[leg[0]];
                var b=Tidewater.cities[leg[1]];
                check(a.x()<b.x()&&a.sign()==b.sign(),"invalid eastbound lane");
                ports.add(a);ports.add(b);
                for(int x=a.x();x<=b.x();x++){
                    if(sample(x,a.sign()*(int)round(Tidewater.offshore(x)),0,5,nearby))seen++;
                    n++;
                }
            }
            check(!nearby.isEmpty(),"unmarked reach "+k);
            served.addAll(nearby);
            System.out.printf(Locale.ROOT,"%s sites=%d range96=%d/%d (%.1f%%)%n",
                k<3?"river"+k:"lane"+(k-3),nearby.size(),seen,n,100.*seen/n);
        }
        check(ports.size()==5,"unserved port");
        for(var h:ports){
            check(Atlas.graph.towns.stream().anyMatch(t->t.kind()==4&&t.x()==h.x()&&t.z()==h.z()),"not a city "+h);
            for(int v=348;v<=h.riverMouth();v++)sample(h.channelX(v),h.waterZ(v),5,0,served);
        }
        check(served.size()==sites.size(),"uncharted landmark");
    }
    private static boolean sample(int x,int z,int a,int b,Set<SeaMarks.Site> found){
        boolean hit=false;
        for(var s:sites){
            if(abs(s.x()-x)>160||abs(s.z()-z)>160)continue;
            fairway=min(fairway,gap(s,x,z,a,b));
            int d=(s.x()-x)*(s.x()-x)+(s.z()-z)*(s.z()-z);
            if(found!=null&&d<=(s.form()==SeaMarks.Form.OFFING?130*130:96*96)){
                found.add(s);
                if(d<=96*96)hit=true;
            }
        }
        return hit;
    }
    // Red to port and green to starboard downstream and eastbound.
    private static void signals(){
        var arms=Outflow.lights();var coast=Tidewater.lights();
        lights.addAll(arms);lights.addAll(coast);lights.addAll(Inland.lights());
        Set<Tidewater.Beacon> pairs=new HashSet<>(lights);
        check(pairs.size()==lights.size(),"duplicate mark");
        for(var b:Inland.lights()){
            var h=Inland.ports[b.id()];
            int u=h.u(b.x(),b.z()),v=h.v(b.x(),b.z());
            check(v>247&&abs(u)>=20&&(b.kind()==0)==(u>0)&&pairs.contains(
                new Tidewater.Beacon(h.east(-u,v),h.south(-u,v),1-b.kind(),b.id())),"town pair "+b);
            for(int x=b.x()-1;x<=b.x()+1;x++)for(int z=b.z()-1;z<=b.z()+1;z++){
                var c=Atlas.at(x,z);
                check(c.water()&&c.bed()<=55&&!c.road()&&!c.span()&&!c.quay(),"town mark depth "+b);
            }
        }
        for(var b:arms)if(b.kind()<2){
            var c=Outflow.near(b.x(),b.z());int v=c.v(b.x(),b.z()),u=(b.kind()==0?1:-1)*c.lightOffset(v);
            check(c.east(v,u)==b.x()&&c.south(v,u)==b.z()&&pairs.contains(
                new Tidewater.Beacon(c.east(v,-u),c.south(v,-u),1-b.kind(),b.id())),"river pair "+b);
        }
        for(var b:coast)if(b.kind()<2){
            int dir=b.kind()==0?1:-1;
            boolean ok=false;
            for(var h:Tidewater.cities){
                int v=h.distance(b.z());
                if(v>=446&&v<h.riverMouth()-110&&b.x()==h.channelX(v)+dir*h.sign()*h.lightOffset(v))
                    ok=pairs.contains(new Tidewater.Beacon(2*h.channelX(v)-b.x(),b.z(),1-b.kind(),b.id()));
            }
            if(!ok)for(var link:Tidewater.lanes){
                var a=Tidewater.cities[link[0]];var to=Tidewater.cities[link[1]];
                if(b.x()>a.x()&&b.x()<to.x()&&b.z()==a.sign()*(int)round(Tidewater.offshore(b.x()))-19*dir)
                    ok=pairs.contains(new Tidewater.Beacon(b.x(),b.z()+38*dir,1-b.kind(),b.id()));
            }
            check(ok,"sea pair "+b);
        }
    }
    // Inside the protected harbour rectangle the reserved flag means
    // the quay builder owns the water as well as the pier. Inspect the
    // actual depth at every eighth block along the angled boat approach.
    // The live survey independently checks solid blocks and the dismount.
    private static void landing(String[] a,int ticks,double x,double z,double yaw){
        var h=HarbourPlan.ALL[Integer.parseInt(a[0].substring("boat_home_".length()))];
        int steps=(int)ceil(.4*ticks*8),depth=999;
        for(int i=0;i<=steps;i++){
            double d=.4*ticks*i/steps;
            double bx=x-d*sin(yaw),bz=z+d*cos(yaw);
            for(int px=(int)floor(bx-.69);px<=(int)floor(bx+.69);px++)
                for(int pz=(int)floor(bz-.69);pz<=(int)floor(bz+.69);pz++){
                    var c=Atlas.at(px,pz);
                    int u=h.u(px,pz),v=h.v(px,pz);
                    depth=min(depth,SEA-c.bed());
                    check(depth>=3&&!c.span()&&!c.spur()&&!c.quay()&&!c.road()&&
                            u>=HarbourPlan.SLIP-1&&u<=2&&v>HarbourPlan.LIP&&v<=250,
                            "Bad approach "+a[0]+" ("+u+", "+v+")");
                }
            if(i==steps){
                double dx=bx-h.x(HarbourPlan.SLIP,HarbourPlan.LIP)-.5,dz=bz-h.z(HarbourPlan.SLIP,HarbourPlan.LIP)-.5;
                double across=dx*h.ux+dz*h.uz,gap=dx*h.vx+dz*h.vz-.5;
                check(abs(across)<.1&&gap>.70&&gap<1.06,"Docking envelope "+a[0]);
                System.out.printf(Locale.ROOT,"%s draft=%d gap=%.2f beamOffset=%.3f%n",a[0],depth,gap,across);
            }
        }
    }
    private static void boat(String row){
        String[] a=row.split("\\s+");
        int ticks=Integer.parseInt(a[8]);
        check(Double.parseDouble(a[2])==64&&ticks>=120&&ticks<=175,"bad course "+row);
        double x=Double.parseDouble(a[1]),z=Double.parseDouble(a[3]),yaw=toRadians(Double.parseDouble(a[4]));
        if(a[0].startsWith("boat_home_")){landing(a,ticks,x,z,yaw);return;}
        int run=(int)ceil(.5*ticks)+22,depth=Integer.MAX_VALUE;
        // Half a block per tick, extra coasting, and a six-block buffer
        // on both sides. The hull must remain clear through the entire run.
        var tested=new BitSet();
        for(int i=0;i<=run;i++){
            int u=(int)floor(x-i*sin(yaw)),v=(int)floor(z+i*cos(yaw));
            for(var l:lights)if(max(abs(u-l.x()),abs(v-l.z()))<=6+(l.kind()<2?1:4))
                throw new AssertionError("beacon "+l+" on "+row);
            for(var s:sites)if(gap(s,u,v,6,6)==0)throw new AssertionError("reef "+s+" on "+row);
            for(int dx=-6;dx<=6;dx++)for(int dz=-6;dz<=6;dz++){
                int index=((v+dz-(int)floor(z)+128)<<8)+u+dx-(int)floor(x)+128;
                if(tested.get(index))continue;
                tested.set(index);
                var c=Atlas.at(u+dx,v+dz);
                if(c.span()||c.spur()||c.quay()||c.road()||c.reserved()||SEA-c.bed()<3)
                    throw new AssertionError("blocked at "+u+","+v+" on "+row);
                depth=min(depth,SEA-c.bed());
            }
        }
        System.out.println(a[0]+" tested="+run+" minimumDepth="+depth);
    }
    public static void main(String[] args)throws Exception{
        signals();sites();routes();
        System.out.printf(Locale.ROOT,"sites=%d marks=%d minGap fairway=%.2f light=%.2f road=%.2f port=%.2f%n",
            sites.size(),lights.size(),fairway,mooring,road,dock);
        check(fairway>=5&&mooring>=24&&road>=40&&dock>=96,"too close to existing navigation");
        for(String file:args)for(String row:Files.readAllLines(Path.of(file))){
            String line=row.replace("\ufeff","").strip();
            if(line.startsWith("boat_"))boat(line);
        }
    }
}
