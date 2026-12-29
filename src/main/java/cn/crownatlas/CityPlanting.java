package cn.crownatlas;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;

/** A temporary mask for the city, discarded after assigning each bed to
 * the chunks it intersects. Every plot includes its hedge and tree crowns. */
final class CityPlanting {
    enum Kind { ORCHARD, BEDS, TERRACE, BENCH, TREE, FLOWERS, TRADE, CISTERN, NOOK }
    record Bed(int x,int z,int rx,int rz,Kind kind,int key,int turn){}
    private static final Map<Integer,CityPlanting> plans=new ConcurrentHashMap<>();
    static CityPlanting of(Town t){return plans.computeIfAbsent(t.id(),id->new CityPlanting(t));}
    final Tradition style;
    final Map<Integer,List<Bed>> sectors=new HashMap<>();
    private final int left,top;
    final BitSet margins=new BitSet();
    private int sector(int i,int j){return (i-left)+64*(j-top);}
    List<Bed> at(int x,int z){return sectors.getOrDefault(sector(x>>4,z>>4),List.of());}
    private CityPlanting(Town t){
        var plan=SettlementPlan.get(t.id());
        var lanes=plan.streets;
        var c=lanes.city;
        style=c.style;
        int r=c.limit,n=2*r+1;
        left=(t.x()-r)>>4;top=(t.z()-r)>>4;
        boolean[] blocked=new boolean[n*n];
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            if(c.wall(x,z)>=-16||c.reserved(x,z)||lanes.street(x,z)!=0)
                blocked[(z+r)*n+x+r]=true;
        }
        for(var yard:lanes.courts)reserve(blocked,r,yard.x(),yard.z(),18,18);
        boolean[] pockets=blocked.clone();
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            int i=(z+r)*n+x+r;
            if(!blocked[i]&&(onVerge(lanes,x,z)||c.wall(x,z)>=-19))blocked[i]=true;
        }
        StreetFurniture.reserve(plan,pockets);
        for(var site:plan.plots){
            int x=site.x()-t.x(),z=site.z()-t.z(),dx=DX[site.face()],dz=DZ[site.face()];
            reserve(pockets,r,x,z,(dx==0?site.a():site.b())+2,(dz==0?site.a():site.b())+2);
            for(int k=site.b()+1;k<=site.b()+site.approach();k++)reserve(pockets,r,x+k*dx,z+k*dz,2,2);
            reserve(blocked,r,x,z,(dx==0?site.a():site.b())+4,(dz==0?site.a():site.b())+4);
            for(int k=site.b();k<=site.b()+site.approach()+1;k++)reserve(blocked,r,x+k*dx,z+k*dz,4,4);
        }
        // Give the public work yards a street frontage before allowing
        // orchards to occupy the larger gaps.
        if(style==Tradition.RIVER)cisterns(t,blocked,c,lanes,plan.seed);
        tradeYards(t,blocked,c,lanes,plan.seed);
        // Save the broadest patches for groups, then fit individual trees
        // and low borders in pockets between the lanes.
        var rng=new Random(plan.seed^0x43ab52L);
        for(int pass=0;pass<3;pass++){
            int attempts=r*r/(pass==0?52:pass==1?31:18);
            for(int i=0;i<attempts;i++){
                int key=rng.nextInt(Integer.MAX_VALUE),x=rng.nextInt(2*r-28)+14-r,z=rng.nextInt(2*r-28)+14-r;
                if(blocked[(z+r)*n+x+r])continue;
                Kind kind=pass==2?(key%3==0?Kind.FLOWERS:Kind.TREE):pass==1?
                    (key%3==0?Kind.BENCH:Kind.TREE):switch(c.district(x,z)){
                        case MANORS -> key%3==0?Kind.ORCHARD:Kind.TERRACE;
                        case LOW -> Kind.BEDS;
                        case COMMON -> key%2==0||style==Tradition.GRAIN?Kind.BEDS:Kind.ORCHARD;
                        default -> Kind.BENCH;
                    };
                int a=switch(kind){case ORCHARD,TERRACE->9;case BEDS->7;case BENCH,TRADE,CISTERN->5;case NOOK->2;case TREE->3;case FLOWERS->2;};
                int b=switch(kind){case ORCHARD,TERRACE->7;case BEDS->5;default->a;};
                if(!fits(blocked,r,x,z,a+1,b+1))continue;
                reserve(blocked,r,x,z,a+2,b+2);
                add(new Bed(x+t.x(),z+t.z(),a,b,kind,key,0));
            }
        }
        for(var items:sectors.values())for(var bed:items)
            reserve(pockets,r,bed.x-t.x(),bed.z-t.z(),bed.rx,bed.rz);
        nooks(plan,pockets);
    }
    private void nooks(SettlementPlan plan,boolean[] blocked){
        var g=plan.streets;
        int r=g.r,n=g.n;
        int target=switch(g.city.rank){case KEEP->18;case CITY->25;case CAPITAL->32;};
        // Try each offset in a shuffled grid of five-block cells, stopping
        // at the local density target. Keep the public side clear of doors.
        boolean[] spacing=blocked.clone();
        Random rng=new Random(plan.seed^178713L);
        for(int pass=0;pass<2&&target>0;pass++){
            for(int tries=0;tries<r*r/4&&target>0;tries++){
                int x=rng.nextInt(2*r-18)+9-r,z=rng.nextInt(2*r-18)+9-r;
                if(spacing[(z+r)*n+x+r])continue;
                int key=SettlementPlan.mix(plan.seed^8129,x,z);
                for(int i=0;i<4;i++){
                    int d=(i+key)&3,u=x+3*DX[d],v=z+3*DZ[d];
                    if(g.street(u,v)==0&&g.street(u+DX[d],v+DZ[d])==0)continue;
                    if(pass==0&&g.street(u,v)<2)continue;
                    int a=DX[d]==0?2:1,b=DZ[d]==0?2:1;
                    if(!fits(spacing,r,x,z,a+1,b+1))continue;
                    if(abs(g.city.height(x,z)-g.city.height(u,v))>.8)continue;
                    reserve(spacing,r,x,z,15,15);
                    reserve(blocked,r,x,z,a,b);
                    add(new Bed(x+plan.t.x(),z+plan.t.z(),a,b,Kind.NOOK,key,(d+3)&3));
                    target--;break;
                }
            }
        }
        for(int i=0;i<blocked.length;i++)if(!blocked[i])margins.set(i);
    }
    private static boolean onVerge(CityStreets roads,int x,int z){
        if(min(abs(x),abs(z))>40)return false;
        int d=abs(x)>abs(z)?(x>0?Routes.E:W):(z>0?S:N);
        return abs(z*DX[d]-x*DZ[d]-roads.offset(d,x*DX[d]+z*DZ[d]))<=10;
    }
    private void add(Bed bed){
        for(int u=(bed.x()-bed.rx())>>4;u<=(bed.x()+bed.rx())>>4;u++)
            for(int v=(bed.z()-bed.rz())>>4;v<=(bed.z()+bed.rz())>>4;v++)
                sectors.computeIfAbsent(sector(u,v),k->new ArrayList<>()).add(bed);
    }
    // Site stepped, enclosed canal remnants on the longest unbuilt sides
    // of existing lanes. The sluice house remains a separate reservation.
    private void cisterns(Town town,boolean[] blocked,CityPlan city,CityStreets lanes,int seed){
        int r=city.limit,n=2*r+1;
        var candidates=new ArrayList<Bed>();
        for(int z=14-r;z<=r-14;z++)for(int x=14-r;x<=r-14;x++){
            if(blocked[(z+r)*n+x+r])continue;
            int key=SettlementPlan.mix(seed^8109,x,z);
            for(int d=0;d<4;d++){
                int dx=DX[d],dz=DZ[d];
                int dist=3;
                while(dist<=6&&lanes.street(x+dx*dist,z+dz*dist)==0)dist++;
                if(dist>6)continue;
                // Prefer to follow the street rather than point across it.
                int parallel=0;
                for(int k=-5;k<=5;k+=10)
                    if(lanes.street(x+dx*dist+dz*k,z+dz*dist-dx*k)!=0)parallel++;
                for(int len=12;len>=6;len-=3){
                    int a=dx==0?len:2,b=dz==0?len:2;
                    if(!fits(blocked,r,x,z,a,b))continue;
                    int weight=32*(12-len)+40*(2-parallel)+dist*6+key%17;
                    candidates.add(new Bed(x,z,a,b,Kind.CISTERN,weight,(d+3)&3));
                    break;
                }
            }
        }
        candidates.sort(Comparator.comparingInt(Bed::key));
        var accepted=new ArrayList<Bed>();
        for(var b:candidates){
            boolean near=false;
            for(var other:accepted)if(max(abs(other.x-b.x),abs(other.z-b.z))<34){near=true;break;}
            if(near)continue;
            reserve(blocked,r,b.x,b.z,b.rx+2,b.rz+2);
            add(new Bed(town.x()+b.x,town.z()+b.z,b.rx,b.rz,b.kind,
                SettlementPlan.mix(seed,b.x,b.z),b.turn));
            accepted.add(b);
            if(accepted.size()>=(city.capital()?9:6))break;
        }
    }
    private void tradeYards(Town town,boolean[] blocked,CityPlan city,CityStreets lanes,int seed){
        int r=city.limit,n=2*r+1;
        var candidates=new ArrayList<Bed>();
        for(int z=9-r;z<=r-9;z++)for(int x=9-r;x<=r-9;x++){
            if(blocked[(z+r)*n+x+r])continue;
            int key=SettlementPlan.mix(seed,x,z);
            if((key&3)!=0)continue;
            for(int d=0;d<4;d++){
                int dx=DX[d],dz=DZ[d];
                if(lanes.street(x+dx*4,z+dz*4)==0&&lanes.street(x+dx*5,z+dz*5)==0)continue;
                int a=dx==0?4:3,b=dz==0?4:3;
                if(!fits(blocked,r,x,z,a,b))continue;
                // Keep the approach walkable across a short level apron.
                // The outer edges of the yard follow the hillside.
                double y=city.height(x,z),front=city.height(x+dx*4,z+dz*4);
                if(abs(y-front)>.9)continue;
                int turn=(d+3)&3;
                candidates.add(new Bed(x,z,a,b,Kind.TRADE,key,turn));
                break;
            }
        }
        Collections.shuffle(candidates,new Random(seed^0x2ffe32L));
        var accepted=new ArrayList<Bed>();
        int quota=city.capital()?12:city.rank==CityPlan.Rank.CITY?9:6;
        for(var bed:candidates){
            int x=bed.x,z=bed.z;
            boolean close=false;
            for(var prev:accepted)if(max(abs(x-prev.x),abs(z-prev.z))<39){close=true;break;}
            if(close)continue;
            reserve(blocked,r,x,z,bed.rx+2,bed.rz+2);
            add(new Bed(x+town.x(),z+town.z(),bed.rx,bed.rz,Kind.TRADE,bed.key,bed.turn));
            accepted.add(bed);
            if(accepted.size()>=quota)break;
        }
    }
    static void reserve(boolean[] mask,int r,int x,int z,int a,int b){
        int n=2*r+1;
        for(int k=max(0,r+z-b);k<=min(r*2,r+z+b);k++)
            Arrays.fill(mask,k*n+max(0,r+x-a),k*n+min(n,r+x+a+1),true);
    }
    private static boolean fits(boolean[] mask,int r,int x,int z,int a,int b){
        int n=2*r+1;
        for(int k=r+z-b;k<=r+z+b;k++)for(int i=k*n+r+x-a;i<=k*n+r+x+a;i++)
            if(mask[i])return false;
        return true;
    }
}
