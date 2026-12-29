package cn.crownatlas;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.SettlementPlan.*;

/** Survey stations in the town, unrelated to the camera or the spawn.
 * Use the same local axes as the houses, including on the far end of a row. */
final class DistrictViews {
    record Station(int x,int z,double y,double yaw,int pitch,String label){
        void write(String id,int time,int ticks){
            System.out.printf(Locale.ROOT,"%s %.1f %.3f %.1f %.2f %d %d F1 %d 55%n",
                    id,x+.5,y,z+.5,(yaw+540)%360-180,pitch,time,ticks);
        }
    }
    static int door(CityPlan c,boolean main){
        int best=-1,score=-1;
        for(int d=0;d<4;d++)if(c.hasGate(d)){
            var kind=FortPurpose.of(c,d);
            if((kind==FortPurpose.STATE)!=main)continue;
            int weight=kind==FortPurpose.HARBOUR?9:kind==FortPurpose.MARKET?8:
                    d==get(c.t.id()).forum.gate?7:kind==FortPurpose.MARCH?4:2;
            if(weight>score){score=weight;best=d;}
        }
        if(best<0)throw new IllegalStateException("No open gate for "+c.t);
        return best;
    }
    static Station portal(CityPlan c,boolean main,int flank){
        return portal(c,door(c,main),main,flank);
    }
    static String photo(CityPlan c,int d){
        String key=c.estate.key.toLowerCase(Locale.ROOT);
        if(d==door(c,true))return "portal_"+key;
        if(d==door(c,false))return "outwork_"+key;
        return "gateview_"+c.t.id()+"_"+d;
    }
    private static Station portal(CityPlan c,int d,boolean main,int flank){
        boolean spire=c.style==Tradition.FIR;
        int a=(c.capital()?58:52)-(main?0:7)+(main&&spire?11:main?4:0);
        boolean market=!main&&FortPurpose.of(c,d)==FortPurpose.MARKET;
        boolean rampart=!main&&FortPurpose.of(c,d)==FortPurpose.MARCH&&c.t.id()!=104&&c.t.id()!=153;
        if(market)a+=12;
        // Include the full watchtower and a stretch of approach on both sides.
        if(rampart)a+=15;
        int b=flank*(c.gateShift(d)>=0?1:-1);
        int x=c.t.x()+c.gateX(d,a)-DZ[d]*b,z=c.t.z()+c.gateZ(d,a)+DX[d]*b;
        double level=max(Atlas.at(x,z).y()+3,c.height(c.gateX(d,0),c.gateZ(d,0))+4)+.125;
        return new Station(x,z,level+(main?2:0),90+90*d+toDegrees(atan2(b,a)),main?(spire?-23:-19):market||rampart?-17:-15,
                "东南西北".charAt(d)+"侧"+FortPurpose.label(c,d));
    }
    static Station lane(CityPlan c,int inverse){
        var plan=get(c.t.id());
        int tx=c.t.x(),tz=c.t.z(),score=Integer.MIN_VALUE;
        Station best=null;
        int side=(c.t.id()%3==0?-1:1)*inverse;
        // Step back from the row until the opposite edge of the lane.
        // Both the first door and the ribbon of shops must stay visible.
        for(Plot p:plan.plots){
            var r=plan.streets.row(p);
            if(r==null||r.index()!=(side==1?0:r.count()-1))continue;
            int d=p.face(),dx=DX[d],dz=DZ[d];
            for(int depth=4;depth<=10;depth++)for(int offset=0;offset<=3;offset++){
                int along=-(p.a()+offset)*side;
                int x=p.x()+dx*(p.b()+depth)+dz*along;
                int z=p.z()+dz*(p.b()+depth)-dx*along;
                if(plan.streets.street(x-tx,z-tz)==0)continue;
                int room=0;
                for(int j=-1;j<=5;j++)for(int u=-1;u<=1;u++)
                    if(plan.streets.street(x-tx+dz*j*side+dx*u,z-tz-dx*j*side+dz*u)>0)room++;
                if(room<8)continue;
                int value=5*r.count()+2*p.floors()+min(8,depth)*3+room+(p.use()!=Use.HOME?16:0)+offset;
                if(value<=score)continue;
                var cell=Atlas.at(x,z);
                double yaw=toDegrees(atan2(-dz*side*12+dx*(depth-1),-dx*side*12-dz*(depth-1)));
                score=value;
                best=new Station(x,z,cell.y()+(cell.grade()>=.5?1.625:1.125),yaw,-11-(p.floors()-2)*3,
                        c.district(p.x()-tx,p.z()-tz).label);
            }
        }
        return Objects.requireNonNull(best,"No visible row in "+c.t);
    }
    static Station court(CityPlan c,int nth,int flank){
        int kind=switch(c.style){
            case SAND,BAY,RED,RIVER,MAPLE->2;
            case FROST,GRAIN->1;
            case FIR,IRON->3;
        };
        if(!c.capital())kind=1+(kind+c.t.id())%3;
        if(c.t.id()==153)kind=2;
        int k=1+(kind-1+nth)%3;
        var yard=c.streets.courts.stream().filter(a->a.kind()==k).findFirst().orElseThrow();
        boolean high=c.t.id()==115||c.t.id()==107||c.t.id()==153||c.capital()&&c.style==Tradition.FROST;
        int d=yard.turn(),u=high&&flank!=0?flank-3:flank,v=u==0?14:high?22:16,cx=c.t.x()+yard.x(),cz=c.t.z()+yard.z();
        int x=cx+u*DX[d]-v*DZ[d],z=cz+u*DZ[d]+v*DX[d];
        double level=Atlas.at(cx,cz).y()+(u==0?1.625:high?23.125:16.125);
        return new Station(x,z,level,180+90*d-toDegrees(atan2(u,v)),u==0?-14:high?27:33,CivicForm.label(c,k));
    }
    public static void main(String[] args){
        if(args.length>0&&args[0].equals("entrances")){
            int visits=0,other=0;
            for(var t:Atlas.graph.towns)if(t.kind()==4){
                var c=CityPlan.of(t);
                for(var yard:c.streets.courts){
                    // Stand on the outside lane. Aim in from the natural
                    // grade so the light slope along the apron stays visible.
                    int d=yard.turn(),h=Atlas.at(t.x()+yard.x(),t.z()+yard.z()).y();
                    int u=switch(yard.kind()){case 2->-4; case 3->3; default->-2;},v=17;
                    int x=t.x()+yard.x()+u*DX[d]-v*DZ[d],z=t.z()+yard.z()+u*DZ[d]+v*DX[d];
                    var c0=Atlas.at(x,z);
                    double yaw=180+90*d-toDegrees(atan2(u,v));
                    double pitch=-toDegrees(atan2(h+5.6-c0.y()-c0.grade()-2.62,hypot(u,v)));
                    System.out.printf(Locale.ROOT,"yard_%d_%d %.1f ground %.1f %.2f %.2f %d F1 0 63%n",
                        t.id(),yard.kind(),x+.5,z+.5,(yaw+540)%360-180,pitch,d==0||d==1?2350:8520);
                    visits++;
                }
                for(int d=0;d<4;d++)if(c.hasGate(d)&&photo(c,d).startsWith("gateview_")){
                    portal(c,d,false,3).write(photo(c,d),d==W||d==S?8740:2220,0);
                    other++;
                }
            }
            if(visits!=72||other!=26)throw new AssertionError("entrances "+visits+" "+other);
            return;
        }
        boolean rev=args.length>0&&args[0].equals("reverse");
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            var c=CityPlan.of(t);
            String k=c.estate.key.toLowerCase(Locale.ROOT);
            portal(c,true,rev?-6:4).write("portal_"+k,rev?11870:1860,0);
            portal(c,false,rev?5:-6).write("outwork_"+k,rev?2270:1840,0);
            lane(c,rev?-1:1).write("lane_"+k,rev?2030:1270+233*(t.id()%9),0);
            court(c,0,rev?0:-10).write("court_"+k,rev?2380:1420,0);
        }
        System.out.println("clock_road -70.5 ground -1341.5 180 -25 1350 F1 64 55");
    }
}
