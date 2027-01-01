package cn.crownatlas;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** The two saddlebags are shared with harbour freight. This ledger owns
 * only the land cargo and local demand. Silver and deeds stay in VoyageBook. */
final class LandLedger {
    enum Stop {NORTH,BRIDGE,ROAD}
    enum Action {ACCEPT,DELIVER,BUY_IRON,SELL_IRON,RETURN}
    record View(long revision,int feed,int iron,int wage,int buy,int sell,UUID owner,UUID horse,
                Stop stop,long day,int portSlots,int grainPrice){}
    private record Cargo(UUID owner,int feed,int iron){}
    private static final int VERSION=13;
    private static final String KEY="landCargo",PREVIOUS="beforeLandCargo";
    private static final long DAY=24_000;
    private final Map<UUID,Cargo> loads=new TreeMap<>();
    private long revision,day,supplied,delivered;
    private int pressure,pending;
    private boolean relief;

    long supplied(){return supplied;}
    long delivered(){return delivered;}
    int count(UUID horse){
        var load=horse==null?null:loads.get(horse);
        return load==null?0:load.feed+load.iron;
    }
    boolean carryingFeed(UUID horse){
        var load=horse==null?null:loads.get(horse);
        return load!=null&&load.feed==1;
    }
    private long day(long clock){return Math.max(day,clock/DAY);}
    private int pressure(long elapsed){return elapsed>=pressure?0:pressure-(int)elapsed;}
    private static int price(int base,boolean cheaper){
        return Math.max(1,Math.min(3,base)-(cheaper?1:0));
    }
    // Two deliveries relieve the next day's shortage, not today's wage.
    // Reading the board or skipping a day never creates supply.
    int quote(long clock,int base){
        long elapsed=day(clock)-day;
        return price(base,elapsed==0?relief:elapsed==1&&pending==2);
    }
    int tomorrow(long clock,int base){return price(base,day(clock)==day&&pending==2);}
    private void settleDay(long next){
        if(next==day)return;
        pressure=pressure(next-day);
        relief=next-day==1&&pending==2;
        pending=0;
        day=next;
    }
    View preview(UUID owner,UUID horse,Stop stop,long dayTime,int portSlots,int grainPrice){
        var load=horse==null?null:loads.get(horse);
        long at=day(dayTime);
        return new View(revision,load==null?0:load.feed,load==null?0:load.iron,
                grainPrice==3?5:4,3,6-pressure(at-day),owner,horse,stop,at,portSlots,grainPrice);
    }

    // The station verifies the rider, physical horse and stop. Re-quote
    // here under the same server tick that commits both cargo and silver.
    static boolean transaction(VoyageBook book,UUID rider,UUID horse,Stop where,long clock,
                               View offer,long cash,Action act){
        if(book==null||book.locked()||!Freight.carrier(rider)||!Freight.carrier(horse)||
                where==null||where==Stop.ROAD||clock<0||offer==null||act==null||
                !horse.equals(book.mounts.owned(rider))||book.contract(rider)!=null||
                book.escorts.active(rider)||book.coins(rider)!=cash)return false;
        var land=book.land;
        var old=land.loads.get(horse);
        if(old!=null&&!old.owner.equals(rider))return false;
        int port=book.market().pack(horse).size();
        var live=land.preview(rider,horse,where,clock,port,book.grainPrice(clock));
        if(!live.equals(offer)||land.revision>=Long.MAX_VALUE-land.loads.size()-1)return false;
        int feed=live.feed,iron=live.iron,delta=0;
        switch(act){
            case ACCEPT->{if(where!=Stop.NORTH||feed!=0||book.parcels.carrying(rider))return false;feed=1;}
            case RETURN->{if(where!=Stop.NORTH||feed!=1)return false;feed=0;}
            case DELIVER->{if(where!=Stop.BRIDGE||feed!=1)return false;feed=0;delta=live.wage;}
            case BUY_IRON->{if(where!=Stop.BRIDGE)return false;iron++;delta=-live.buy;}
            case SELL_IRON->{if(where!=Stop.NORTH||iron==0)return false;iron--;delta=live.sell;}
        }
        if(port+feed+iron>2||cash< -delta||delta>0&&cash>Long.MAX_VALUE-delta)return false;
        // Settle elapsed days before admitting the new bundle, not with
        // today's delivery as a source of yesterday's output.
        if(act==Action.SELL_IRON)book.settleWorks(clock);
        book.credit(rider,delta);
        land.settleDay(live.day);
        if(act==Action.SELL_IRON){
            land.supplied++;
            land.pressure=Math.min(2,land.pressure+1);
            book.settleWorks(clock);
        }else if(act==Action.DELIVER){
            land.delivered++;
            land.pending=Math.min(2,land.pending+1);
            book.orders.delivered(rider,false);
        }
        if(feed+iron==0)land.loads.remove(horse);
        else land.loads.put(horse,new Cargo(rider,feed,iron));
        land.revision++;
        return true;
    }
    // A mere dismount, separation or chunk unload is not a loss.
    void lost(UUID horse){
        if(horse!=null&&loads.remove(horse)!=null)revision++;
    }
    void clear(){
        loads.clear();
        revision=day=supplied=delivered=0;
        pressure=pending=0;relief=false;
    }

    private CompoundTag row(){
        var tag=new CompoundTag();
        tag.putInt("v",1);
        tag.putLong("revision",revision);
        tag.putLong("day",day);
        tag.putLong("supplied",supplied);
        tag.putLong("delivered",delivered);
        tag.putInt("pressure",pressure);
        tag.putInt("pending",pending);
        tag.putBoolean("relief",relief);
        var cargo=new ListTag();
        loads.forEach((horse,load)->{
            var t=new CompoundTag();
            t.putUUID("horse",horse);t.putUUID("owner",load.owner);
            t.putInt("feed",load.feed);t.putInt("iron",load.iron);
            cargo.add(t);
        });
        tag.put("loads",cargo);
        return tag;
    }
    void wrap(CompoundTag tag){
        if(revision==0){tag.remove(KEY);tag.remove(PREVIOUS);return;}
        tag.putInt(PREVIOUS,tag.getInt("version"));
        tag.putInt("version",VERSION);
        tag.put(KEY,row());
    }
    int unwrap(CompoundTag tag,int version){
        if(version!=VERSION){
            if(tag.contains(PREVIOUS)||tag.contains(KEY))throw invalid();
            return version;
        }
        int previous=tag.getInt(PREVIOUS);
        // 'version' is the layer exposed by the last outer reader. A deed
        // or workshop may be the actual root version of the same ledger.
        if(!tag.contains("version",Tag.TAG_INT)||
                !tag.contains(PREVIOUS,Tag.TAG_INT)||previous<1||previous>=VERSION)throw invalid();
        var t=tag.getCompound(KEY);
        revision=t.getLong("revision");day=t.getLong("day");
        supplied=t.getLong("supplied");delivered=t.getLong("delivered");
        pressure=t.getInt("pressure");pending=t.getInt("pending");relief=t.getBoolean("relief");
        long units=0;
        for(var item:t.getList("loads",Tag.TAG_COMPOUND)){
            var entry=(CompoundTag)item;
            if(!entry.hasUUID("owner")||!entry.hasUUID("horse"))throw invalid();
            UUID owner=entry.getUUID("owner"),horse=entry.getUUID("horse");
            int feed=entry.getInt("feed"),iron=entry.getInt("iron");
            if(!Freight.carrier(owner)||!Freight.carrier(horse)||owner.equals(horse)||
                    feed<0||feed>1||iron<0||iron>2||feed+iron<1||feed+iron>2||
                    loads.putIfAbsent(horse,new Cargo(owner,feed,iron))!=null)throw invalid();
            units+=feed+iron;
        }
        // Every outstanding unit cost one operation. Deliveries and
        // sales each needed two. Leave room to invalidate all live loads.
        if(day<0||day>Long.MAX_VALUE/DAY||revision<1||revision>Long.MAX_VALUE-loads.size()||
                units>revision||supplied<0||delivered<0||supplied>(revision-units)/2-delivered||
                pressure<0||pressure>2||pressure>supplied||pending<0||pending>2||
                delivered<pending+(relief?2:0)||day==0&&relief||!row().equals(t))throw invalid();
        return previous;
    }
    void verify(VoyageBook book){
        loads.forEach((horse,load)->{
            if(!horse.equals(book.mounts.owned(load.owner))||!book.account(load.owner)||
                    load.feed+load.iron+book.market().pack(horse).size()>2)throw invalid();
        });
    }
    private static IllegalArgumentException invalid(){
        return new IllegalArgumentException("invalid land cargo");
    }
}
