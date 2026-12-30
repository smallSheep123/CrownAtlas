package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Itinerary for one resident. Count calendar days, including skipped nights.
 * One instance per world, never per hull. A session is an opaque identity
 * belonging to an actor controller. A new controller cannot steal it.
 * No method is a condition on a player's right to buy, sail or settle.
 */
final class GuestPresence {
    static final long VISIT=24000;
    static final String KEY="chandlerVisit";
    static final String NORTH_KEY="sailmakerVisit";
    final GuestRoute route;
    private int city;
    GuestPresence(){this(GuestRoute.CHANDLER);}
    GuestPresence(GuestRoute route){this.route=route;city=route.home;}
    private long arrivedDay=-1,arrivedTick=-1;
    private UUID passage;
    private long run;
    private Object holder;
    private UUID hull;
    ChandlerVisit visit;
    ChandlerRamp ramp;

    int city(){return city;}
    long arrivedDay(){return arrivedDay;}
    long arrivedTick(){return arrivedTick;}
    boolean sailing(){return passage!=null;}
    boolean occupied(){return holder!=null||visit!=null||ramp!=null;}
    boolean owns(Object controller){return holder==controller;}
    void reconcile(VoyageBook book){
        if(ramp!=null)landCanceled(book.find(ramp.hull()));
        if(passage==null)return;
        var v=book.find(passage);
        if(v==null||v.run!=run||!v.crew.guest.seated()||!v.onDuty()||v.course.from()!=city||
                !pair(city,v.course.to()))abandon(passage,run);
    }
    boolean recover(Object session,ShipRecord v){
        int from=v.course.from(),to=v.course.to();
        if(v.free()||session==null||!pair(from,to)||occupied())return false;
        if(sailing())return v.onDuty()&&resume(session,v.id,v.run,from,to);
        if(v.stage==ShipRecord.Stage.ARRIVAL&&city==to){
            holder=session;hull=v.id;
            return true;
        }
        if(city!=from)return false;
        holder=session;hull=v.id;
        if(v.onDuty()||v.stage==ShipRecord.Stage.ARRIVAL){passage=v.id;run=v.run;}
        return true;
    }
    private boolean pair(int from,int to){return route.serves(from,to);}

    // A visitor waits ashore until the return departure has been signed.
    boolean offer(Object session,UUID vessel,int from,int to,boolean confirmed,long now,long desiredStay){
        if(session==null||vessel==null||occupied()||sailing()||from!=city||!pair(from,to)||
                from==route.market&&!confirmed||now<0||desiredStay<0||now<arrivedTick||
                arrivedTick>=0&&now-arrivedTick<desiredStay)return false;
        holder=session;hull=vessel;
        return true;
    }
    boolean cast(Object session,UUID vessel,long serial,int from,int to,boolean physicallyAboard){
        if(session==null||session!=holder||sailing()||!hull.equals(vessel)||serial<=0||
                !pair(from,to)||city!=from||!physicallyAboard)return false;
        passage=vessel;run=serial;ramp=null;
        return true;
    }
    // A refund can release the boat while the visitor is still walking.
    // A different hull can offer an exit, never take over the boarding pass.
    boolean landCanceled(ShipRecord v){
        if(holder!=null||ramp==null||ramp.origin()!=route.market||ramp.u()>-5.5||
                ramp.phase()==GuestWalk.Phase.BOARD&&ramp.matches(v))return false;
        visit=new ChandlerVisit(new ChandlerWay(route,ramp.position(),true));
        ramp=null;
        return true;
    }
    boolean claimRamp(ShipGuest controller,ShipRecord v){
        if(holder!=null||ramp==null||controller==null||!v.docked()||v.port()!=route.market)return false;
        holder=controller;hull=v.id;
        return true;
    }
    // Transfer the existing actor, never just the right to create another.
    boolean handOver(ShipGuest session,Wayfarer person,boolean missed){
        if(person==null||session==null||holder!=session||city!=route.market||sailing()||visit!=null)return false;
        if(!route.knows(person.identity()))return false;
        visit=ChandlerVisit.disembark(route,person,missed);
        ramp=null;
        detach(session);
        return true;
    }
    Wayfarer board(ShipGuest session,ShipRecord vessel,long now){
        if(visit==null||city!=route.market||holder!=null||sailing()||session==null||vessel==null||
                vessel.stage!=ShipRecord.Stage.SIGNED||vessel.port()!=route.market||vessel.course.to()!=route.home||
                !ChandlerWay.due(now,arrivedTick))return null;
        var person=visit.waiting();
        if(person==null)return null;
        person.chandler(route.back);
        holder=session;hull=vessel.id;visit=null;
        return person;
    }
    boolean resume(Object session,UUID vessel,long serial,int from,int to){
        if(session==null||holder!=null||!sailing()||!passage.equals(vessel)||serial!=run||
                city!=from||!pair(from,to))return false;
        holder=session;hull=vessel;
        return true;
    }
    // The real hull must reach its berth with the rider. A player may settle
    // before she finishes walking down the plank, releasing the whole record.
    boolean land(Object session,int port,long now,long day,boolean atBerth){
        if(holder==null||holder!=session||!sailing()||!pair(city,port)||now<0||day<0||
                now<arrivedTick||!atBerth)return false;
        city=port;arrivedTick=now;arrivedDay=day;passage=null;run=0;
        return true;
    }
    void detach(Object session){
        if(session!=null&&holder==session){holder=null;hull=null;}
    }
    void abandon(UUID vessel,long serial){
        if(sailing()&&passage.equals(vessel)&&run==serial){
            passage=null;run=0;holder=null;hull=null;
        }
    }
    CompoundTag write(){
        var tag=new CompoundTag();
        tag.putInt("city",city);tag.putLong("date",arrivedDay);tag.putLong("landed",arrivedTick);
        if(sailing()){tag.putUUID("vessel",passage);tag.putLong("run",run);}
        if(visit!=null)tag.put("exchange",visit.way.write());
        if(ramp!=null)tag.put("gangway",ramp.write());
        return tag;
    }
    static GuestPresence read(CompoundTag t){return read(t,GuestRoute.CHANDLER);}
    static GuestPresence read(CompoundTag t,GuestRoute route){
        if(t==null)return new GuestPresence(route);
        // Ignore only the damaged appearance record. Do not reset a player's
        // cargo account or silently introduce an additional passenger.
        if(!t.contains("city",Tag.TAG_INT)||!t.contains("date",Tag.TAG_LONG)||
                !t.contains("landed",Tag.TAG_LONG))return null;
        var p=new GuestPresence(route);
        p.city=t.getInt("city");p.arrivedDay=t.getLong("date");p.arrivedTick=t.getLong("landed");
        if((p.city!=route.home&&p.city!=route.market)||p.arrivedDay< -1||p.arrivedTick< -1||
                (p.arrivedDay==-1)!=(p.arrivedTick==-1)||p.city==route.market&&p.arrivedTick<0)return null;
        if(t.contains("vessel")||t.contains("run")){
            if(!t.hasUUID("vessel")||!t.contains("run",Tag.TAG_LONG)||t.getLong("run")<=0)return null;
            p.passage=t.getUUID("vessel");p.run=t.getLong("run");
        }
        if(t.contains("exchange")){
            var way=ChandlerWay.read(t.getCompound("exchange"),route);
            if(way==null||p.sailing()||p.city!=route.market)return null;
            p.visit=new ChandlerVisit(way);
        }
        if(t.contains("gangway")){
            if(p.sailing()||p.city!=route.market||p.visit!=null)return null;
            p.ramp=ChandlerRamp.read(t.getCompound("gangway"),route);
            if(p.ramp==null)return null;
        }
        return p;
    }
}
