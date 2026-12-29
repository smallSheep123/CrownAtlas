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
    private int city=6;
    private long arrivedDay=-1,arrivedTick=-1;
    private UUID passage;
    private long run;
    private Object holder;
    private UUID hull;

    int city(){return city;}
    long arrivedDay(){return arrivedDay;}
    long arrivedTick(){return arrivedTick;}
    boolean sailing(){return passage!=null;}
    boolean occupied(){return holder!=null;}
    boolean owns(Object controller){return holder==controller;}
    void reconcile(VoyageBook book){
        if(passage==null)return;
        var v=book.find(passage);
        if(v==null||v.run!=run||!v.crew.guest.seated()||!v.onDuty()||v.course.from()!=city||
                !pair(city,v.course.to()))abandon(passage,run);
    }
    boolean recover(Object session,ShipRecord v){
        int from=v.course.from(),to=v.course.to();
        if(v.free()||session==null||!pair(from,to)||holder!=null)return false;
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
    private static boolean pair(int from,int to){return from==6&&to==7||from==7&&to==6;}

    // The outward berth only serves 7. The return berth also serves 8, so
    // wait ashore until a specific departure to 6 has actually been signed.
    boolean offer(Object session,UUID vessel,int from,int to,boolean confirmed,long now,long desiredStay){
        if(session==null||vessel==null||holder!=null||sailing()||from!=city||!pair(from,to)||
                from==7&&!confirmed||now<0||desiredStay<0||now<arrivedTick||
                arrivedTick>=0&&now-arrivedTick<desiredStay)return false;
        holder=session;hull=vessel;
        return true;
    }
    boolean cast(Object session,UUID vessel,long serial,int from,int to,boolean physicallyAboard){
        if(session==null||session!=holder||sailing()||!hull.equals(vessel)||serial<=0||
                !pair(from,to)||city!=from||!physicallyAboard)return false;
        passage=vessel;run=serial;
        return true;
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
        return tag;
    }
    static GuestPresence read(CompoundTag t){
        if(t==null)return new GuestPresence();
        // Ignore only the damaged appearance record. Do not reset a player's
        // cargo account or silently introduce an additional passenger.
        if(!t.contains("city",Tag.TAG_INT)||!t.contains("date",Tag.TAG_LONG)||
                !t.contains("landed",Tag.TAG_LONG))return null;
        var p=new GuestPresence();
        p.city=t.getInt("city");p.arrivedDay=t.getLong("date");p.arrivedTick=t.getLong("landed");
        if((p.city!=6&&p.city!=7)||p.arrivedDay< -1||p.arrivedTick< -1||
                (p.arrivedDay==-1)!=(p.arrivedTick==-1)||p.city==7&&p.arrivedTick<0)return null;
        if(t.contains("vessel")||t.contains("run")){
            if(!t.hasUUID("vessel")||!t.contains("run",Tag.TAG_LONG)||t.getLong("run")<=0)return null;
            p.passage=t.getUUID("vessel");p.run=t.getLong("run");
        }
        return p;
    }
}
