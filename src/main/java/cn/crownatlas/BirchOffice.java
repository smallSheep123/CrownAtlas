package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.BirchWorks.Act;

/** One voluntary appointment per deed. A donated fitting belongs to the
 * road, so relinquishing the office or selling the forge cannot refund it. */
final class BirchOffice {
    static final int RELIEF_COST=2;
    enum Aid {
        NONE(0),PAID(0),TWO(2),THREE(3);
        final int before;
        Aid(int before){this.before=before;}
        boolean offered(){return before!=0;}
    }
    record Status(boolean qualified,boolean serving,boolean ready,boolean used){
        static final Status NONE=new Status(false,false,false,false);
        boolean permits(Act action,int stock){
            return switch(action){
                case TAKE->qualified&&!serving;
                case LEAVE->serving;
                case FIT->serving&&!ready&&stock>0;
                default->false;
            };
        }
        int bits(){return (qualified?1:0)|(serving?2:0)|(ready?4:0)|(used?8:0);}
        static Status read(int bits,boolean owned){
            var s=new Status((bits&1)!=0,(bits&2)!=0,(bits&4)!=0,(bits&8)!=0);
            if(s.bits()!=bits||!owned&&bits!=0||!s.qualified&&(s.serving||s.used)||s.ready&&s.used)
                throw new IllegalArgumentException("invalid office offer");
            return s;
        }
    }
    private record Kit(UUID maker,long revision,long first){}
    private Kit reserve;
    private boolean serving;
    private long issued;
    long issued(){return issued;}
    void relinquish(){serving=false;issued=0;}
    void clear(){relinquish();reserve=null;}
    private static boolean qualified(VoyageBook b,UUID who){
        var c=b.escorts.live(who);
        return c!=null&&c.delivered>0&&b.account(who);
    }
    Status status(VoyageBook b,UUID who){
        if(who==null||b.locked()||b.works.office!=this||!who.equals(b.works.owner()))return Status.NONE;
        return new Status(qualified(b,who),serving,reserve!=null,issued!=0&&reserve==null);
    }
    Aid aid(VoyageBook b,UUID who,long clock){
        if(!status(b,who).serving())return Aid.NONE;
        var road=b.bridge.journey;
        if(road.trip()==null)return Aid.NONE;
        if(road.trip().distributed()>0)return Aid.PAID;
        // Include personal deliveries and the packhorse market, in the
        // same order as the actual morning quote. Never sell a capped benefit.
        int before=b.tomorrowGrain(clock);
        int after=b.land.tomorrow(clock,road.reliefTomorrow(clock,b.escorts.tomorrow(clock)));
        return before-after!=1?Aid.NONE:before==3?Aid.THREE:Aid.TWO;
    }
    boolean relieve(VoyageBook b,UUID who,long clock){
        if(b.coins(who)<RELIEF_COST||!aid(b,who,clock).offered()||!b.bridge.journey.distribute(clock))return false;
        b.credit(who,-RELIEF_COST);
        return true;
    }
    // Called only inside the validated deed transaction. A wagon already
    // loaded, even one still waiting at the yard, cannot receive a new kit.
    boolean order(VoyageBook b,UUID who,BirchWorks.View seen,Act action){
        if(!status(b,who).permits(action,seen.stock()))return false;
        if(action==Act.FIT){
            long loaded=b.bridge.journey.loaded();
            if(loaded==Long.MAX_VALUE)return false;
            reserve=new Kit(who,seen.revision()+1,loaded+1);
            issued++;
        }else serving=action==Act.TAKE;
        return true;
    }
    boolean protects(long serial){return reserve!=null&&serial>=reserve.first;}
    void spent(){reserve=null;}

    // Embed the receipt in the same strict deed as the iron balance.
    // A shop that never held office keeps its original wire-to-disk form.
    CompoundTag attach(CompoundTag deed){
        if(serving||issued!=0||reserve!=null){
            var t=new CompoundTag();
            t.putInt("v",1);t.putBoolean("serving",serving);t.putLong("issued",issued);
            if(reserve!=null){
                t.putUUID("maker",reserve.maker);
                t.putLong("revision",reserve.revision);t.putLong("first",reserve.first);
            }
            deed.put("office",t);
        }
        return deed;
    }
    void read(CompoundTag deed){
        clear();
        if(!deed.contains("office"))return;
        var t=deed.getCompound("office");
        serving=t.getBoolean("serving");issued=t.getLong("issued");
        if(issued<0||issued>Freight.LIMIT)throw invalid();
        if(t.hasUUID("maker"))reserve=new Kit(t.getUUID("maker"),t.getLong("revision"),t.getLong("first"));
        // BirchWorks compares the full canonical tag, including this entry.
    }
    void verify(VoyageBook b,UUID owner,long revision){
        long loaded=b.bridge.journey.loaded();
        if(serving||issued>0){
            if(owner==null||!qualified(b,owner)||revision<issued+(serving?2:3)||
                    issued-(reserve==null?0:1)>loaded)throw invalid();
        }
        if(reserve==null)return;
        if(!qualified(b,reserve.maker)||reserve.first<=0||reserve.first-1>loaded||
                reserve.revision<3||reserve.revision>revision)throw invalid();
        // A pending order from a previous owner predates the sale and,
        // if occupied again, the next purchase.
        if(issued==0){
            if(revision-reserve.revision<(owner==null?1:2))throw invalid();
        }else if(!reserve.maker.equals(owner)||reserve.revision<issued+2||reserve.first<issued)throw invalid();
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid road appointment");}
}
