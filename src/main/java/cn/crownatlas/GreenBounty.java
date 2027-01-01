package cn.crownatlas;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import static cn.crownatlas.EscortLedger.*;

/** One voluntary commission at the private Greenfields picket. The payment
 * receipt belongs to the purse. A camp can only identify the current band. */
final class GreenBounty {
    static final int PAY=3;
    private static final String KEY="greenBounty",PREVIOUS="beforeGreenBounty";
    private static final int VERSION=23;
    private Ticket last;

    enum Status { OPEN, TAKEN, READY, PAID, QUIET, ESCORT, FULL, CLOSED }

    // The time the new band actually appeared, never a predicted respawn
    // date. A change of entity IDs, freight run, day or scene cannot advance it.
    record Band(UUID site,long raised){
        Band {
            if(!Freight.carrier(site)||raised<0||raised!=0&&raised<RoadCamp.PEACE)throw invalid();
        }
    }

    private record Ticket(UUID owner,Band band,long signed,long hit,UUID strike,long cleared,long paid){
        Ticket {
            if(!Freight.carrier(owner)||band==null||signed<band.raised||hit!=-1&&hit<signed||
                    (hit==-1?strike!=null:!Freight.carrier(strike))||
                    cleared!=-1&&(hit<0||cleared<hit)||paid!=-1&&(cleared<0||paid<cleared))throw invalid();
        }
        CompoundTag write(){
            var row=new CompoundTag();
            row.putUUID("owner",owner);row.putUUID("site",band.site);row.putLong("raised",band.raised);
            row.putLong("signed",signed);row.putLong("hit",hit);
            if(strike!=null)row.putUUID("strike",strike);
            row.putLong("cleared",cleared);row.putLong("paid",paid);
            return row;
        }
        static Ticket read(CompoundTag row){
            var b=new Band(row.getUUID("site"),row.getLong("raised"));
            var r=new Ticket(row.getUUID("owner"),b,row.getLong("signed"),row.getLong("hit"),
                    row.hasUUID("strike")?row.getUUID("strike"):null,row.getLong("cleared"),row.getLong("paid"));
            if(!r.write().equals(row))throw invalid();
            return r;
        }
    }

    static Status status(VoyageBook book,RoadCamp camp,UUID who){
        if(book==null||book.locked()||camp==null||camp.count()<0||!Freight.carrier(who)||
                book.mounts.issued(who))return Status.CLOSED;
        Ticket r=book.bounty.last;
        Band band=camp.band();
        if(r==null&&camp.strike()!=null)return Status.CLOSED;
        if(r!=null){
            if(!who.equals(r.owner)||!band.site.equals(r.band.site)||band.raised<r.band.raised)
                return Status.CLOSED;
            boolean same=band.equals(r.band);
            long latest=Math.max(r.signed,Math.max(r.hit,r.cleared));
            if(same?!Objects.equals(r.strike,camp.strike()):
                    band.raised<RoadCamp.reliefAfter(latest)||camp.strike()!=null)return Status.CLOSED;
            if(r.cleared>=0){
                if(same&&!camp.clearedAt(r.cleared))return Status.CLOSED;
                // A duly earned, unpaid reward survives a long trip. It
                // never credits the replacement band or arms another order.
                if(r.paid<0)return book.coins(who)>Long.MAX_VALUE-PAY?Status.FULL:Status.READY;
                if(same)return Status.PAID;
            }else if(same){
                if(camp.count()==0)return Status.QUIET;
                return book.escorts.active(who)?Status.ESCORT:Status.TAKEN;
            }
        }
        if(camp.count()==0)return Status.QUIET;
        return book.escorts.active(who)?Status.ESCORT:Status.OPEN;
    }

    // A traveller can collect for A after B has occupied the post. A
    // quote for that old reward must never collect B's future reward.
    record Offer(UUID owner,Band band,Status status,Ticket receipt){}
    static Offer quote(VoyageBook book,RoadCamp camp,UUID who){
        var s=status(book,camp,who);
        return s==Status.OPEN||s==Status.READY?new Offer(who,camp.band(),s,book.bounty.last):null;
    }
    static boolean accept(VoyageBook book,RoadCamp camp,UUID who,Offer offer,long now){
        if(offer==null||offer.status!=Status.OPEN||!offer.equals(quote(book,camp,who))||
                now<offer.band.raised||offer.receipt!=null&&now<offer.receipt.paid)return false;
        var ticket=new Ticket(who,offer.band,now,-1,null,-1,-1);
        book.credit(who,0);
        camp.rememberBand();
        book.bounty.last=ticket;
        return true;
    }
    static boolean collect(VoyageBook book,RoadCamp camp,UUID who,Offer offer,long now){
        if(offer==null||offer.status!=Status.READY||!offer.equals(quote(book,camp,who)))return false;
        Ticket r=book.bounty.last;
        if(now<r.cleared||now<offer.band.raised)return false;
        var receipt=new Ticket(who,r.band,r.signed,r.hit,r.strike,r.cleared,now);
        book.credit(who,PAY);
        book.bounty.last=receipt;
        return true;
    }

    // No saved arrow, or arrow loosed during freight duty, can become a
    // new volunteer's first contribution when the same body returns to post.
    private final Map<AbstractArrow,Flight> flights=new WeakHashMap<>();
    record Flight(UUID owner,Band band,long signed,UUID arrow,long fired){
        boolean matches(UUID who,Band live,long start,UUID projectile,long now){
            return owner.equals(who)&&band.equals(live)&&signed==start&&arrow.equals(projectile)&&
                    fired>=signed&&now>=fired&&now-fired<=200;
        }
    }
    static void launch(ServerPlayer p,AbstractArrow arrow){
        var l=p.serverLevel();
        double x=p.getX()-96,z=p.getZ()-5;
        if(arrow.tickCount!=0||arrow.level()!=l||!RoadWatch.local(x*x+z*z,true)||
                !p.isAlive()||p.isSpectator()||p.isCreative()||!RoadCamp.single(l)||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator))return;
        var b=VoyageBook.get(l);
        var r=b.bounty.last;
        if(r!=null&&status(b,RoadCamp.get(l),p.getUUID())==Status.TAKEN)
            b.bounty.flights.put(arrow,new Flight(r.owner,r.band,r.signed,arrow.getUUID(),l.getGameTime()));
    }
    static boolean inFlight(ServerPlayer p,AbstractArrow arrow){
        if(arrow.getOwner()!=p||arrow.level()!=p.level())return false;
        var l=p.serverLevel();
        var bounty=VoyageBook.get(l).bounty;
        Flight f=bounty.flights.get(arrow);
        var r=bounty.last;
        return r!=null&&f!=null&&f.matches(p.getUUID(),r.band,r.signed,arrow.getUUID(),l.getGameTime());
    }

    /** Called only after a current posted body actually lost health in the
     * scene. A patrol may finish the fight but cannot provide the first hit. */
    static boolean witness(VoyageBook book,RoadCamp camp,UUID who,int slot,float before,float after,
                           boolean personal,long now){
        Ticket r=book.bounty.last;
        if(r==null||r.cleared>=0||!r.owner.equals(who)||book.locked()||book.escorts.active(who)||
                camp.count()<0||!r.band.equals(camp.band())||!Objects.equals(r.strike,camp.strike())||
                now<r.signed||now<r.hit||
                slot<GUARDS||slot>=MULE||!(before<=FULL&&before>after&&after>=0)||camp.hp(slot)!=after)
            return false;
        boolean clear=camp.clearedAt(now);
        if(!personal&&(!clear||r.hit<0)||r.hit>=0&&!clear)return false;
        // A matched stamp prevents the camp from before this player's
        // contribution from authorising a later patrol-only clearance.
        UUID strike=r.hit<0?camp.witness(slot):r.strike;
        book.bounty.last=new Ticket(who,r.band,r.signed,r.hit<0?now:r.hit,strike,clear?now:-1,-1);
        book.setDirty();
        return true;
    }

    void wrap(CompoundTag t){
        if(last==null){t.remove(KEY);t.remove(PREVIOUS);return;}
        t.putInt(PREVIOUS,t.getInt("version"));t.putInt("version",VERSION);
        t.put(KEY,last.write());
    }
    int unwrap(CompoundTag t,int current){
        if(current!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return current;
        }
        int before=t.getInt(PREVIOUS);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||before<1||before>=VERSION||
                !t.contains(KEY,Tag.TAG_COMPOUND))throw invalid();
        last=Ticket.read(t.getCompound(KEY));
        return before;
    }
    void verify(VoyageBook book){
        if(last!=null&&(!book.account(last.owner)||book.mounts.issued(last.owner)))throw invalid();
    }
    void clear(){last=null;flights.clear();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid Greenfields bounty");}
}
