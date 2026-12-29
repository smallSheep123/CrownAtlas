package cn.crownatlas;

import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.LegacyFleetAudit.*;

/**
 * Developer-only, offline sea geometry. Coordinates are block columns [x,z].
 * Keep the repeated endpoints between sections, just as in PassageBook.
 * For the reverse itinerary read the named sections in the listed order
 * and reverse each section's points. Never round the constituent lengths.
 */
public final class ShippingChart {
    private ShippingChart(){}
    private static final int BERTH=350;

    private static String pair(P p){return "["+p.x()+","+p.z()+"]";}
    private static String quote(String label){
        if(!label.matches("[\\p{IsHan}A-Za-z0-9_]+"))throw new IllegalArgumentException(label);
        return "\""+label+"\"";
    }
    private static double length(List<P> points){
        double d=0;
        P last=null;
        for(P p:points){
            if(last!=null)d+=hypot(p.x()-last.x(),p.z()-last.z());
            last=p;
        }
        return d;
    }
    private record Section(String id,List<P> points){
        P start(){return points.get(0);}
        P end(){return points.get(points.size()-1);}
        String json(){
            var list=new StringJoiner(",","[","]");
            for(P p:points){
                if(column(p.x(),p.z())<2)throw new AssertionError("obstruction "+p);
                list.add(pair(p));
            }
            return "{\"id\":"+quote(id)+",\"lengthBlocks\":"+length(points)+",\"points\":"+list+"}";
        }
    }
    static List<P> approach(Tidewater.Haven t,boolean outward){
        int end=t.riverMouth();
        // A fresh sample grid starts at each departure, not always v=350.
        return line(outward?BERTH:end,outward?end:BERTH,t::channelX,t::waterZ);
    }
    static List<P> offshore(Tidewater.Haven a,Tidewater.Haven b){
        if(a.x()>=b.x()||a.sign()!=b.sign())throw new AssertionError("coast order");
        return line(a.x(),b.x(),x->x,x->a.sign()*(int)round(Tidewater.offshore(x)));
    }
    record Square(P centre,int side,int depth){}
    // First open 193 x 193 square in the LegacyFleetAudit search. Treat
    // a bridge as occupied even if its deck clears a mast. No spawn logic.
    static Square square(List<P> points,int sign){
        final int r=96;
        search:for(int i=points.size()/2;i<points.size()-8;i+=6){
            var p=points.get(i);
            int x=p.x(),z=p.z()+sign*144,depth=Integer.MAX_VALUE;
            for(int u=x-r;u<=x+r;u++)for(int v=z-r;v<=z+r;v++){
                int c=column(u,v);
                if(c<2||c>=256)continue search;
                depth=min(depth,c);
            }
            return new Square(new P(x,z),2*r+1,depth);
        }
        throw new AssertionError("no offshore deployment");
    }
    private record Port(Tidewater.Haven town,Section out,Section in){
        int id(){return town.style();}
        String json(){
            var h=HarbourPlan.ALL[id()];
            var city=Atlas.graph.towns.stream().filter(t->t.kind()==4&&t.x()==town.x()&&
                t.z()==town.z()&&t.name().equals(town.name())).findFirst().orElseThrow();
            var berth=local(h,0,190);
            var landing=local(h,HarbourPlan.SLIP,HarbourPlan.LIP);
            if(!berth.equals(out.start())||!berth.equals(in.end())||!out.end().equals(in.start()))
                throw new AssertionError("port mismatch "+h.town);
            return "{\"id\":"+id()+",\"townId\":"+city.id()+",\"name\":"+quote(h.town)+
                ",\"berth\":"+pair(berth)+",\"landing\":"+pair(landing)+
                ",\"landingTopY\":"+(Relief.SEA+1.5)+",\"turn\":"+pair(out.end())+"}";
        }
        String pilotage(){
            return "{\"port\":"+id()+",\"startV\":"+BERTH+",\"turnV\":"+town.riverMouth()+
                ",\"outbound\":"+out.json()+",\"inbound\":"+in.json()+"}";
        }
    }
    private record Lane(Port from,Port to,Section sea){
        String json(){
            var q=square(sea.points,from.town.sign());
            return "{\"from\":"+from.id()+",\"to\":"+to.id()+",\"section\":"+sea.json()+
                ",\"encounterReference\":{\"centre\":"+pair(q.centre)+",\"sideBlocks\":"+q.side+
                ",\"minDepthBlocks\":"+q.depth+"}}";
        }
    }
    private static String direction(Port a,Port b,List<Section> legs,boolean reverse){
        var ids=new StringJoiner(",","[","]");
        for(int i=0;i<legs.size();i++)ids.add(quote(legs.get(reverse?legs.size()-1-i:i).id));
        return "{\"from\":"+a.id()+",\"to\":"+b.id()+",\"sections\":"+ids+
            ",\"reverseEach\":"+reverse+"}";
    }
    private static String route(Lane first,Lane next){
        Port from=first.from,to=next==null?first.to:next.to;
        var legs=new ArrayList<Section>();
        legs.add(from.out);legs.add(first.sea);
        if(next!=null){
            if(first.to!=next.from)throw new AssertionError("unjoined lanes");
            legs.add(next.sea); // turn at the mouth without entering the middle harbour
        }
        legs.add(to.in);
        var expanded=new ArrayList<P>();
        for(var part:legs){
            if(!expanded.isEmpty()&&!expanded.get(expanded.size()-1).equals(part.start()))
                throw new AssertionError("gap "+part.id);
            expanded.addAll(part.points);
        }
        double length=length(expanded);
        String name=from.town.name()+"至"+to.town.name();
        System.out.printf(Locale.ROOT,"%s %s %.6f -> %d%n",next==null?"lane":"reference",name,length,round(length));
        return "{\"name\":"+quote(name)+",\"distanceBlocks\":"+round(length)+
            ",\"forward\":"+direction(from,to,legs,false)+",\"reverse\":"+direction(to,from,legs,true)+
            (next==null?"":",\"service\":false,\"turnOnlyAt\":"+first.to.id())+"}";
    }
    static String generate(){
        var ports=new ArrayList<Port>();
        var lanes=new ArrayList<Lane>();
        StringJoiner cities=new StringJoiner(",\n"),leads=new StringJoiner(",\n");
        StringJoiner sea=new StringJoiner(",\n"),services=new StringJoiner(",\n");
        for(var t:Tidewater.cities){
            var p=new Port(t,new Section("out"+t.style(),approach(t,true)),
                new Section("in"+t.style(),approach(t,false)));
            ports.add(p);cities.add(p.json());leads.add(p.pilotage());
        }
        for(var link:Tidewater.lanes){
            Port a=ports.get(link[0]),b=ports.get(link[1]);
            var lane=new Lane(a,b,new Section("sea"+a.id()+"_"+b.id(),offshore(a.town,b.town)));
            lanes.add(lane);sea.add(lane.json());services.add(route(lane,null));
        }
        var references=new ArrayList<String>();
        for(var a:lanes)for(var b:lanes)if(a.to==b.from)references.add(route(a,b));
        if(ports.size()!=5||lanes.size()!=3||references.size()!=1)throw new AssertionError("chart changed");
        return "{\"coordinateOrder\":[\"x\",\"z\"],\"surfaceY\":"+(Relief.SEA+1)+
            ",\n\"ports\":["+cities+"],\n\"pilotage\":["+leads+"],\n\"offshore\":["+sea+
            "],\n\"services\":["+services+"],\n\"throughReference\":"+references.get(0)+"}\n";
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=1)throw new IllegalArgumentException("ShippingChart <shipping.json>");
        Path out=Path.of(args[0]);
        String data=generate();
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out,data);
    }
}
