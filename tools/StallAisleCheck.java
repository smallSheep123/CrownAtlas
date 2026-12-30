package cn.crownatlas;

import java.awt.geom.Line2D;
import java.util.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

/** Check the actual counter routes against the final city plans. The live
 * survey also needs to check footing after paving and decoration are placed. */
public final class StallAisleCheck {
    private StallAisleCheck(){}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}

    // Recesses with a floor, two empty blocks and a roof in MarketStalls.
    // Flags have a different accessible span across the two city grades.
    private static boolean recess(CounterFolk.Member m){
        int u=m.rain(),v=m.side();
        return switch(m.trade()){
            case SCRIBE -> v==2&&u==-1;
            case DYER -> v==2&&u==1;
            case FISH -> v==2&&u==-2;
            case TOOLS -> v==-2&&u==0&&m.town()==76;
            case FLAGS -> v==-2&&u==(m.town()==153?-1:0);
            case SPICES -> v==-2&&u==-1;
            default -> false;
        };
    }

    private static List<Route> neighbours(){
        var routes=new ArrayList<>(List.of(NETS,QUAY,RIDGE,salt(SaltStreet.PAN),salt(SaltStreet.CRANE)));
        var ports=PortLifeRoutes.workers();
        for(int i=0;i<ports.length;i++)routes.add(ShoreDelivery.extend(ports[i],4+i));
        routes.addAll(List.of(PortWorkday.workers()));
        routes.addAll(List.of(GreenWay.locals()));
        routes.addAll(List.of(MarketLife.workers()));
        routes.addAll(List.of(FootTraffic.routes()));
        for(var watch:PierWatch.ROUNDS)routes.add(watch.route());
        return routes;
    }
    private static List<Line2D> legs(Route route){
        var out=new ArrayList<Line2D>();
        for(var a:route.stops()){
            var b=route.stops()[a.parent()];
            if(a!=b)out.add(new Line2D.Double(a.x(),a.z(),b.x(),b.z()));
        }
        return out;
    }
    private static double gap(Line2D a,Line2D b){
        if(a.intersectsLine(b))return 0;
        return min(min(a.ptSegDist(b.getX1(),b.getY1()),a.ptSegDist(b.getX2(),b.getY2())),
                   min(b.ptSegDist(a.getX1(),a.getY1()),b.ptSegDist(a.getX2(),a.getY2())));
    }

    private static void walk(Route r,int start,int end){
        var s=r.stops();
        int at=start;
        for(int k=0;at!=end;k++){
            int next=r.next(at,end);
            check(k<s.length-1&&next!=at&&(s[next].parent()==at||s[at].parent()==next),"shortcut "+r.id());
            at=next;
        }
    }
    private static void verify(Town t,CityForum f,CounterFolk.Member m,Route r){
        String id=m.id();
        var stops=r.stops();
        check(r.id().equals(id)&&r.role()==Wayfarer.Role.TRAVELLER&&r.night()==0&&r.outward()==m.counter(),"route "+id);
        check(abs(m.side())==2&&m.start()>=-4&&m.start()<=-2&&m.end()>=2&&m.end()<=4&&abs(m.work())<=2,"span "+id);
        check(m.roof()==recess(m)&&m.wet()==(m.roof()?m.far()+1:m.counter()),"recess "+id);
        check(stops.length==m.far()+(m.roof()?2:1),"missing stop "+id);
        var stand=f.stands.get(m.index());
        int dx=DX[f.gate],dz=DZ[f.gate],side=Integer.signum(m.side());
        for(int i=0;i<stops.length;i++){
            var p=stops[i];
            int x=p.x()-t.x()-stand[0],z=p.z()-t.z()-stand[1];
            int u=x*dx+z*dz,v=z*dx-x*dz;
            boolean wet=i>m.far();
            int parent=wet?m.rain()-m.start():max(0,i-1);
            check(parent>=0&&parent<=m.far()&&p.parent()==parent,"bad parent "+id);
            check(u==(wet?m.rain():m.start()+i)&&v==(wet?side:m.side()),"step off aisle "+id);
            int tile=f.tile(stand[0]+x,stand[1]+z);
            check(wet?tile==CityForum.ISLAND:tile==CityForum.WAY||tile==CityForum.PATH,"wrong paving "+id);
            double yaw=toRadians(p.facing());
            check(abs(sin(yaw)+side*dz)<1e-5&&abs(cos(yaw)+side*dx)<1e-5,"facing away "+id);
            check(p.y()==Atlas.at(p.x(),p.z()).y()+1&&abs(p.y()-stops[parent].y())<=1,"grade "+id);
        }
        for(int i=0;i<stops.length;i++)for(int j=0;j<stops.length;j++)walk(r,i,j);

        // A counter may be on either endpoint. Do not require a duplicate
        // pause there, but every cycle must cover both ends and do the work.
        int node=0;
        boolean worked=false,far=false;
        for(int i=0;i<3;i++){
            worked|=node==m.counter()&&m.at(node)==Wayfarer.Activity.WORK;
            far|=node==m.far();
            int next=m.next(node);
            check(next!=node&&next>=0&&next<=m.far()&&m.pause(node)>0,"idle loop "+id);
            node=next;
            if(node==0)break;
        }
        check(worked&&far&&node==0&&!m.closed(4000)&&m.closed(16000),"workday "+id);
    }

    public static void main(String[] args){
        var others=new LinkedHashMap<String,List<Line2D>>();
        for(var r:neighbours())others.put(r.id(),legs(r));
        var trades=EnumSet.noneOf(CityForum.Stall.class);
        var numbers=new HashSet<Integer>();
        int towns=0,nodes=0,roofs=0;
        var load=new int[20];
        double nearest=Double.POSITIVE_INFINITY;
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            towns++;
            var f=SettlementPlan.get(t.id()).forum;
            var slots=new HashSet<Integer>();
            for(int i=0;i<f.stands.size();i++){
                String id="stall/"+t.id()+"/"+i;
                var m=CounterFolk.member(id);
                check(m!=null&&m.id().equals(id)&&m.town()==t.id()&&m.index()==i&&m.trade()==f.procession.get(i),"wrong seller "+id);
                check(m.number()>0&&m.number()<=CounterFolk.ALL.size()&&numbers.add(m.number()),"portrait "+id);
                check(slots.add(m.slot())&&++load[m.slot()]<=3,"activation bunching "+id);
                var r=CounterRoute.at(m);
                verify(t,f,m,r);
                trades.add(m.trade());nodes+=r.stops().length;
                if(m.roof())roofs++;
                var own=legs(r);
                for(var e:others.entrySet())for(var a:own)for(var b:e.getValue()){
                    double d=gap(a,b);
                    if(d<2)throw new AssertionError(id+" crosses "+e.getKey()+" gap="+d);
                    nearest=min(nearest,d);
                }
                others.put(id,own);
            }
        }
        check(towns==24&&numbers.size()==50&&CounterFolk.ALL.size()==50&&trades.size()==22&&roofs==11&&nodes==333,"coverage");
        System.out.printf(Locale.ROOT,"StallAisleCheck cities=%d sellers=%d trades=%d stops=%d roofs=%d nearest=%.2f peakSlot=%d%n",
                towns,numbers.size(),trades.size(),nodes,roofs,nearest,Arrays.stream(load).max().orElseThrow());
    }
}
