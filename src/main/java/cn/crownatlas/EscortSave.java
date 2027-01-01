package cn.crownatlas;

import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.EscortLedger.*;

/** Version 8 adds a paired farmer's ledger only after the first transaction.
 * An older build then refuses to rewrite the shared purse. Empty visits are
 * read-only, including in old saves. */
final class EscortSave {
    static final String KEY="ryeEscort", BASE="beforeEscort";
    private EscortSave(){}
    static int unwrap(CompoundTag t,int version){
        if((version==8)!=t.contains(KEY)||(version==8)!=t.contains(BASE))throw bad();
        if(version!=8)return version;
        int previous=t.getInt(BASE);
        if(previous<1||previous>7||!t.contains(BASE,Tag.TAG_INT))throw bad();
        return previous;
    }
    static void write(CompoundTag t,EscortLedger e){
        if(e.revision==0){t.remove(KEY);t.remove(BASE);return;}
        t.putInt(BASE,t.getInt("version"));t.putInt("version",8);
        var tag=new CompoundTag();
        tag.putLong("revision",e.revision);tag.putLong("day",e.day);
        tag.putInt("today",e.today);tag.putInt("pending",e.pending);
        var rows=new ListTag();
        for(var c:e.people.values())rows.add(row(c));
        tag.put("records",rows);
        t.put(KEY,tag);
    }
    private static CompoundTag row(Company c){
        var t=new CompoundTag();
        t.putUUID("owner",c.owner);
        if(c.active())t.putUUID("run",c.run);
        if(c.publicFight)t.putUUID("publicFor",c.run);
        if(c.passed)t.putUUID("passedFor",c.run);
        if(c.spoils)t.putUUID("spoilsFor",c.run);
        if(c.finds>0){t.putLong("lastField",c.lastField);t.putLong("finds",c.finds);}
        if(!c.recovered.isEmpty()){
            var items=new ListTag();
            c.recovered.forEach((run,kind)->{
                var item=new CompoundTag();
                item.putUUID("run",run);item.putByte("kind",kind.byteValue());items.add(item);
            });
            t.put("recovered",items);
        }
        if(c.arrowsSpent!=0)t.putInt("arrowsSpent",c.arrowsSpent);
        t.putString("stage",c.stage.name());t.putString("result",c.last.name());
        t.putLong("revision",c.revision);
        t.putInt("success",c.delivered);t.putInt("failed",c.failed);
        t.putInt("food",c.food);t.putInt("dead",c.dead);
        t.putIntArray("roll",c.issue.clone());t.putIntArray("trips",c.trips.clone());
        t.putInt("kit",c.armoured);t.putInt("falling",c.falling);t.putInt("morale",c.morale);
        t.putBoolean("woods",c.woods);t.putBoolean("paused",c.paused);
        t.putBoolean("guard",c.guard);t.putBoolean("ate",c.ate);
        t.putInt("ticks",c.ticks);t.putInt("absent",c.absent);t.putDouble("metres",c.metres);
        for(int i=0;i<c.hp.length;i++){
            t.putFloat("hp"+i,c.hp[i]);
            if(c.stage==Stage.FIGHT&&i<MULE&&c.effort[i]!=null)t.putLongArray("effort"+i,c.effort[i].save());
            var v=c.feet[i];
            if(v==null)continue;
            var p=new CompoundTag();
            p.putDouble("x",v.x());p.putDouble("y",v.y());p.putDouble("z",v.z());p.putFloat("yaw",v.yaw());
            t.put("at"+i,p);
        }
        return t;
    }
    static EscortLedger read(CompoundTag t,VoyageBook book,Map<UUID,Long> purses){
        var e=new EscortLedger();
        if(!t.contains(KEY))return e;
        var r=t.getCompound(KEY);
        e.day=r.getLong("day");e.revision=r.getLong("revision");
        e.today=r.getInt("today");e.pending=r.getInt("pending");
        if(e.revision<=0||e.revision>MAX_REVISION||e.day<0||e.day>Long.MAX_VALUE/24000||
                !r.contains("today",Tag.TAG_INT)||!r.contains("pending",Tag.TAG_INT)||
                !r.contains("day",Tag.TAG_LONG)||!r.contains("revision",Tag.TAG_LONG)||r.size()!=5)throw bad();
        var runIds=new HashSet<UUID>();
        var rows=r.getList("records",Tag.TAG_COMPOUND);
        long delivered=0,failed=0;
        if(rows.isEmpty()||rows.size()>purses.size())throw bad();
        for(Tag entry:rows){
            var data=(CompoundTag)entry;
            var c=restore(data);
            if(!purses.containsKey(c.owner)||e.people.put(c.owner,c)!=null||
                    c.active()&&(!runIds.add(c.run)||book.contract(c.owner)!=null||c.owner.equals(book.packWork.helper())))throw bad();
            delivered+=c.delivered;failed+=c.failed;
        }
        // Surpluses must come from deliveries and shortages from failures.
        // The two days cannot both spend the same outcome. Widen before negating MIN_VALUE.
        if(Math.max(0,-(long)e.today)+Math.max(0,-(long)e.pending)>delivered||
                Math.max(0,(long)e.today)+Math.max(0,(long)e.pending)>failed||
                delivered+failed>e.revision||!EscortCapacity.saved(e))throw bad();
        return e;
    }
    private static boolean travel(Company c){
        var path=EscortTrail.route(c.woods);
        double d=c.metres,f=path.fork(),m=path.merge();
        if(c.paused&&c.stage!=Stage.ROAD&&c.stage!=Stage.WOODS&&c.stage!=Stage.DIRECT&&c.stage!=Stage.CLEAR)
            return false;
        return switch(c.stage){
            case HOME->d==0;
            case ROAD->d<=f+.5;
            case FORK->d>=f-1.5&&d<=f+.5;
            case DIRECT->d>=f-1.5&&d<=m;
            case WOODS->d>=f-1.5&&d<=m+1.5;
            case FIGHT->d>=f+6&&d<=m;
            case CLEAR->d>=(c.woods?m-1.5:f+6);
            case ARRIVED->d>=path.length()-1.5;
        };
    }
    private static Company restore(CompoundTag t){
        var c=new Company(t.getUUID("owner"));
        c.stage=Stage.valueOf(t.getString("stage"));c.last=Result.valueOf(t.getString("result"));
        if(c.active())c.run=t.getUUID("run");
        c.revision=t.getLong("revision");c.delivered=t.getInt("success");c.failed=t.getInt("failed");
        c.food=t.getInt("food");c.dead=t.getInt("dead");
        System.arraycopy(t.getIntArray("roll"),0,c.issue,0,GUARDS);
        System.arraycopy(t.getIntArray("trips"),0,c.trips,0,GUARDS);
        c.armoured=t.getInt("kit");c.falling=t.getInt("falling");c.morale=t.getInt("morale");
        c.woods=t.getBoolean("woods");c.paused=t.getBoolean("paused");c.guard=t.getBoolean("guard");c.ate=t.getBoolean("ate");
        c.arrowsSpent=t.getInt("arrowsSpent");
        c.ticks=t.getInt("ticks");c.absent=t.getInt("absent");c.metres=t.getDouble("metres");
        int living=0;long drafted=0;
        for(int i=0;i<c.hp.length;i++){
            float h=c.hp[i]=t.getFloat("hp"+i);
            if(!Float.isFinite(h)||h<0||h>FULL)throw bad();
            if(i<GUARDS){
                if(h>0)living|=1<<i;
                if(c.issue[i]<0||c.issue[i]>MAX_ISSUE||h>0&&c.issue[i]==0||c.trips[i]<0||
                        c.trips[i]>c.delivered||c.trips[i]>0&&c.issue[i]==0)throw bad();
                drafted+=c.issue[i];
            }else if(i<MULE&&h>0&&c.stage!=Stage.FIGHT)throw bad();
            if(t.contains("effort"+i)){
                if(c.stage!=Stage.FIGHT||i>=MULE||h<=0)throw bad();
                c.effort[i]=RoadReserve.restore(c.run,i,t.getLongArray("effort"+i));
            }
            if(t.contains("at"+i)){
                if(!c.active()||h==0)throw bad();
                var p=t.getCompound("at"+i);
                c.feet[i]=new Spot(p.getDouble("x"),p.getDouble("y"),p.getDouble("z"),p.getFloat("yaw"));
            }
        }
        // A public encounter has two slots and belongs to exactly one trip.
        // Older unmarked fights still use the original split-save recovery.
        if(t.contains("publicFor")){
            if(!t.hasUUID("publicFor")||!Freight.carrier(c.run)||!c.run.equals(t.getUUID("publicFor"))||
                    c.woods||c.stage!=Stage.FIGHT&&!c.canRecover()||Float.compare(c.hp[BOWMAN+1],0)!=0)throw bad();
            c.publicFight=true;
        }
        // Passing without combat belongs to this direct delivery. It cannot
        // also be a public fight, an unclaimed victory or a spent grant.
        if(t.contains("passedFor")){
            if(!t.hasUUID("passedFor")||!Freight.carrier(c.run)||!c.run.equals(t.getUUID("passedFor"))||
                    c.publicFight||!c.canRecover())throw bad();
            c.passed=true;
        }
        // Old CLEAR/ARRIVED records never imply an award. Only a real new
        // victory writes the owning run, and the canonical row omits spent grants.
        if(t.contains("spoilsFor")){
            if(!c.canRecover()||!t.hasUUID("spoilsFor")||!c.run.equals(t.getUUID("spoilsFor")))throw bad();
            c.spoils=true;
        }
        if(t.contains("lastField")||t.contains("finds")){
            c.lastField=t.getLong("lastField");c.finds=t.getLong("finds");
            if(c.lastField<RoadCamp.PEACE||c.finds<1||c.finds>c.revision||c.finds>c.lastField/RoadCamp.PEACE)throw bad();
        }
        if(t.contains("recovered")){
            var items=t.getList("recovered",Tag.TAG_COMPOUND);
            if(items.isEmpty()||items.size()>RoadSpoils.RECEIPTS)throw bad();
            for(Tag one:items){
                var item=(CompoundTag)one;
                UUID run=item.getUUID("run");int kind=item.getByte("kind");
                if(kind<1||kind>2||c.recovered.put(run,kind)!=null)throw bad();
            }
            boolean current=c.active()&&c.recovered.containsKey(c.run);
            if(current&&(!c.canRecover()||c.spoils)||
                    items.size()>(long)c.delivered+c.failed+c.finds+(current?1:0))throw bad();
        }
        if(c.arrowsSpent<0||c.arrowsSpent>QUIVER||c.arrowsSpent>0&&(c.stage!=Stage.FIGHT||c.hp[BOWMAN]<=0)||
                c.revision<1||c.revision>MAX_REVISION||drafted-c.count()!=c.dead||c.food<0||c.food>CAP||
                c.delivered<0||c.failed<0||c.morale<0||c.morale>100||((c.falling|c.armoured)&~living)!=0||
                (c.delivered==0&&c.failed==0)!=(c.last==Result.NONE)||
                c.last==Result.DELIVERED&&c.delivered==0||
                c.last!=Result.DELIVERED&&c.last!=Result.NONE&&c.failed==0||
                c.active()!=(c.hp[MULE]>0)||c.ticks<0||c.ticks>MEAL||c.ate!=(c.ticks==MEAL)||
                c.absent<0||c.absent>2400||!Double.isFinite(c.metres)||c.metres<0||
                c.metres>EscortTrail.route(c.woods).length()+.01||
                (c.stage==Stage.WOODS&&!c.woods)||c.woods&&c.stage!=Stage.WOODS&&c.stage!=Stage.CLEAR&&c.stage!=Stage.ARRIVED||
                !c.active()&&(c.falling!=0||c.guard||c.paused||c.ticks!=0||c.absent!=0||c.metres!=0)||
                !travel(c)||!row(c).equals(t))throw bad();
        return c;
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("invalid grain escort ledger");}
}
