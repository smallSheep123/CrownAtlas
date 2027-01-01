package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;

/** One short-lived entitlement per volunteer. A later battle starts only
 * after the last truce, so its evidence can replace the earlier receipt.
 * The purse and this record are always saved together. */
final class SandWages {
    static final int WIN=5,OTHER=2;
    private static final int VERSION=21;
    private static final String KEY="sandWages",PREVIOUS="beforeSandWages";
    record Offer(UUID who,UUID batch,int side,int winner,int amount,long silver){
        boolean fits(){return amount>0&&silver>=0&&silver<=Long.MAX_VALUE-amount;}
    }
    record Entry(UUID world,UUID batch,long opened,long hit,int side,int slot,float remaining,
                 int win,int other,long closed,int winner){
        Entry {
            if(!Freight.carrier(world)||!Freight.carrier(batch)||opened<0||
                    opened>=Long.MAX_VALUE-SandFront.MUSTER-SandFront.BATTLE-SandFront.REST||
                    !batch.equals(SandFront.battleId(world,opened))||
                    hit<opened+SandFront.MUSTER||hit>=opened+SandFront.MUSTER+SandFront.BATTLE||
                    side<1||side>2||SandFront.side(slot)!=3-side||
                    !Float.isFinite(remaining)||remaining<0||remaining>=20||
                    win<=0||win>1_000_000||other<=0||other>1_000_000||
                    (closed==0?winner!=-1:closed<hit||closed>opened+SandFront.MUSTER+SandFront.BATTLE||
                            winner<0||winner>2))throw invalid();
        }
        boolean paid(){return closed!=0;}
        boolean victory(){return paid()&&side==winner;}
        Entry settled(SandFront f){
            return new Entry(world,batch,opened,hit,side,slot,remaining,win,other,f.tick(),f.owner());
        }
    }
    private final Map<UUID,Entry> latest=new TreeMap<>();

    // No arrow or combat capability is restored from disk. A shot must
    // start inside this fight, with the same volunteer and signed colours.
    record Flight(UUID batch,UUID who,int side,UUID arrow,long fired){
        boolean valid(SandFront f,UUID actor,UUID projectile,int slot,long now){
            return batch.equals(f.batch())&&who.equals(actor)&&arrow.equals(projectile)&&f.sideOf(actor)==side&&
                    now>=fired&&now-fired<=200&&f.remaining(now)>0&&f.opposing(batch,slot,actor);
        }
    }
    private final Map<AbstractArrow,Flight> flights=new WeakHashMap<>();
    static Flight flight(SandFront f,UUID who,UUID projectile,long now){
        if(f==null||f.phase()!=Phase.WAR||!Freight.carrier(projectile)||f.sideOf(who)==0||
                now<f.tick()||f.remaining(now)==0)return null;
        return new Flight(f.batch(),who,f.sideOf(who),projectile,now);
    }
    static void launch(ServerPlayer p,AbstractArrow arrow){
        if(arrow.tickCount!=0||p.level()!=arrow.level()||!p.isAlive()||p.isSpectator()||p.isCreative()||
                !SandField.inside(p.position())||!SandField.inside(arrow.position())||
                !(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))return;
        var level=p.serverLevel();
        var f=SandFront.get(level);
        if(!f.scene.active())return;
        var ticket=flight(f,p.getUUID(),arrow.getUUID(),level.getGameTime());
        if(ticket!=null)VoyageBook.get(level).wages.flights.put(arrow,ticket);
    }
    static boolean inFlight(ServerPlayer p,RoadFighter unit,DamageSource source){
        if(!source.is(DamageTypes.ARROW)||!(source.getDirectEntity() instanceof AbstractArrow arrow)||
                arrow.getOwner()!=p||arrow.level()!=p.level())return false;
        var level=p.serverLevel();
        var ticket=VoyageBook.get(level).wages.flights.get(arrow);
        return ticket!=null&&ticket.valid(SandFront.get(level),p.getUUID(),arrow.getUUID(),unit.sandIndex(),level.getGameTime());
    }

    /** Called after a direct attack or verified shot actually removed health
     * and the temporary body reported the same wound to the durable roster.
     * This also covers a killing blow, where opposing() is already false. */
    static void hit(ServerPlayer p,RoadFighter unit,float before){
        var level=p.serverLevel();
        var f=SandFront.get(level);
        int i=unit.sandIndex();
        if(!f.scene.active()||f.scene.fighter(i)!=unit||!p.getUUID().equals(unit.owner())||
                !unit.run().equals(SandFront.group(f.batch(),i))||unit.gateSide()!=SandFront.side(i)+2)return;
        var b=VoyageBook.get(level);
        b.wages.witness(b,f,p.getUUID(),f.batch(),i,before,unit.getHealth(),level.getGameTime());
    }
    private boolean account(VoyageBook b,UUID who){
        return b!=null&&b.wages==this&&!b.locked()&&Freight.carrier(who)&&!b.mounts.issued(who);
    }
    // Never turn a pending hit into credit for a win. A field restored
    // from before this receipt cannot use it to authorise a proposal.
    Entry previous(VoyageBook b,SandFront f,UUID who){
        if(!account(b,who)||f.batch()==null)return null;
        var e=latest.get(who);
        return e!=null&&!f.batch().equals(e.batch)&&
                f.opened()>=(e.paid()?e.closed:e.hit)+SandFront.REST?e:null;
    }
    boolean witness(VoyageBook b,SandFront f,UUID who,UUID batch,int i,float before,float after,long now){
        if(!account(b,who)||f==null||f.phase()!=Phase.WAR||!f.batch().equals(batch)||
                now<f.tick()||f.remaining(now)==0||f.sideOf(who)==0||!f.inCompany(i)||SandFront.side(i)!=3-f.sideOf(who)||
                !(before<=20&&before>after&&after>=0)||f.hp(i)!=after)return false;
        var old=latest.get(who);
        if(old!=null&&(batch.equals(old.batch)||f.opened()<(old.paid()?old.closed:old.hit)+SandFront.REST))return false;
        var entry=new Entry(f.world(),batch,f.opened(),now,f.sideOf(who),i,after,WIN,OTHER,0,-1);
        // Keep the first paid win for each colour when replacing the one
        // claimable wage. The field cannot issue a payment from a citation.
        f.reserve.remember(b,who);
        b.credit(who,0);
        latest.put(who,entry);
        return true;
    }
    boolean earned(UUID who,UUID batch,int side){
        var entry=who==null?null:latest.get(who);
        return entry!=null&&side==entry.side&&entry.batch.equals(batch);
    }
    boolean paid(UUID who,UUID batch){
        var entry=who==null?null:latest.get(who);
        return entry!=null&&entry.batch.equals(batch)&&entry.paid();
    }
    Offer quote(VoyageBook b,SandFront f,UUID who,int side,long now){
        if(!account(b,who)||f==null||f.phase()!=Phase.TRUCE||now<f.tick()||f.remaining(now)==0||
                !earned(who,f.batch(),side))return null;
        var e=latest.get(who);
        // A battlefield backup from before the qualifying hit cannot
        // substantiate this claim, even if its batch identifier is the same.
        if(e.paid()||!e.world.equals(f.world())||e.opened!=f.opened()||e.hit>f.tick()||
                !f.inCompany(e.slot)||f.hp(e.slot)>e.remaining)return null;
        return new Offer(who,e.batch,side,f.owner(),side==f.owner()?e.win:e.other,b.coins(who));
    }
    boolean collect(VoyageBook b,SandFront f,UUID who,int side,long now,Offer seen){
        if(seen==null||!seen.fits()||!seen.equals(quote(b,f,who,side,now)))return false;
        var receipt=latest.get(who).settled(f);
        b.credit(who,seen.amount);
        latest.put(who,receipt);
        return true;
    }

    static CompoundTag row(UUID who,Entry e){
        var t=new CompoundTag();
        t.putUUID("player",who);t.putUUID("world",e.world);t.putUUID("battle",e.batch);
        t.putLong("opened",e.opened);t.putLong("hit",e.hit);t.putInt("side",e.side);
        if(e.slot>=SandFront.LIMIT)t.putBoolean("relief",true);
        t.putInt("slot",e.slot);t.putFloat("remaining",e.remaining);
        t.putInt("win",e.win);t.putInt("other",e.other);
        t.putLong("closed",e.closed);t.putInt("winner",e.winner);
        return t;
    }
    static Entry receipt(CompoundTag tag){
        var e=new Entry(tag.getUUID("world"),tag.getUUID("battle"),tag.getLong("opened"),tag.getLong("hit"),
                tag.getInt("side"),tag.getInt("slot"),tag.getFloat("remaining"),tag.getInt("win"),tag.getInt("other"),
                tag.getLong("closed"),tag.getInt("winner"));
        var who=tag.getUUID("player");
        if(!Freight.carrier(who)||!row(who,e).equals(tag))throw invalid();
        return e;
    }
    void wrap(CompoundTag t){
        if(latest.isEmpty()){t.remove(KEY);t.remove(PREVIOUS);return;}
        var rows=new ListTag();
        latest.forEach((who,e)->rows.add(row(who,e)));
        t.putInt(PREVIOUS,t.getInt("version"));t.putInt("version",VERSION);t.put(KEY,rows);
    }
    int unwrap(CompoundTag t,int current){
        if(current!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return current;
        }
        int before=t.getInt(PREVIOUS);
        var rows=t.getList(KEY,Tag.TAG_COMPOUND);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||before<1||before>=VERSION||
                rows.isEmpty())throw invalid();
        for(Tag item:rows){
            var tag=(CompoundTag)item;
            var who=tag.getUUID("player");
            if(latest.putIfAbsent(who,receipt(tag))!=null)throw invalid();
        }
        return before;
    }
    void verify(VoyageBook b){
        for(var who:latest.keySet())if(!b.account(who)||b.mounts.issued(who))throw invalid();
    }
    void clear(){latest.clear();flights.clear();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid Sandford wages");}
}
