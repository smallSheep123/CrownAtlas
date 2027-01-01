package cn.crownatlas;

import cn.crownatlas.service.ServiceRecord;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** One player's voluntary service at the east gate. The desk owns consent,
 * the front owns the actual battle. Neither a visit nor a temporary alliance
 * is an enlistment. Only the owning server may supply these facts. */
final class ReedService {
    enum Rank {
        CIVILIAN, RECRUIT, REGULAR, RETIRED, CAPTAIN;
        boolean regular(){return this==REGULAR||this==CAPTAIN;}
    }
    static final int PROMOTION=1;
    private final UUID player;
    // One receipt per battle in which this soldier actually fought.
    // Sign records the result, magnitude the banner served at the time.
    private final Map<UUID,Integer> results=new TreeMap<>();
    private int banner;
    private boolean serving,promoted;
    private UUID pending,retiredAt;
    private UUID regularWin;
    private boolean captain;
    // A v1 soldier was never shown call-up terms. Only a new signature
    // by that soldier, at the right post, can bind their existing career.
    ReedMuster duty;

    private ReedService(UUID who){
        require(valid(who));
        player=who;
    }
    static ReedService civilian(UUID who){return new ReedService(who);}
    private static boolean valid(UUID id){
        return id!=null&&(id.getLeastSignificantBits()|id.getMostSignificantBits())!=0;
    }
    private static boolean side(int id){return id==1||id==2;}
    private static void require(boolean ok){
        if(!ok)throw new IllegalArgumentException("invalid Reed service history");
    }
    int banner(){return banner;}
    boolean serving(){return serving;}
    ReedMuster.View muster(){
        return !serving?ReedMuster.NONE:duty==null?ReedMuster.LEGACY:duty.view();
    }
    boolean sign(){
        if(!serving||duty!=null)return false;
        duty=new ReedMuster(0);
        return true;
    }
    Rank rank(){return banner==0?Rank.CIVILIAN:!serving?Rank.RETIRED:captain?Rank.CAPTAIN:promoted?Rank.REGULAR:Rank.RECRUIT;}
    int merit(){
        int count=0;
        for(int result:results.values())if(result==banner)count++;
        return count;
    }
    UUID pending(){return pending;}
    Map<UUID,Integer> history(){return java.util.Collections.unmodifiableMap(results);}
    boolean won(UUID battle){return valid(battle)&&results.getOrDefault(battle,0)>0;}
    boolean couldHaveCalled(UUID battle){
        // A promotion earned from this very fight cannot authorise its opening volley.
        return promoted&&(serving||battle.equals(retiredAt))&&merit()>(won(battle)?1:0);
    }
    boolean validFor(UUID batch,boolean truce,int owner){
        if(batch.equals(retiredAt)&&!truce)return false;
        if(!results.containsKey(batch))return true;
        return truce&&results.get(batch)==(owner==banner?banner:-banner);
    }

    /** Apply to a temporary volunteer or supply request as well as enlistment.
     * The front still checks that the visitor has not already chosen a side. */
    boolean mayBack(UUID batch,int side){
        if(!valid(batch)||!side(side))return false;
        if((serving||batch.equals(retiredAt))&&side!=banner)return false;
        return Math.abs(results.getOrDefault(batch,side))==side;
    }
    boolean enlist(UUID batch,int side,int allegiance,boolean atWar){
        if(serving||atWar||!mayBack(batch,side)||allegiance!=0&&allegiance!=side&&allegiance!=-side)return false;
        if(banner!=side){promoted=captain=false;regularWin=null;}
        banner=side;serving=true;retiredAt=null;
        duty=new ReedMuster(duty==null?0:duty.view().reports());
        return true;
    }
    boolean retire(UUID batch,int side,boolean atPeace){
        if(!serving||!atPeace||pending!=null||side!=banner||!mayBack(batch,side))return false;
        serving=false;retiredAt=batch;
        if(duty!=null)duty=new ReedMuster(duty.view().reports());
        return true;
    }
    boolean canPromote(){return serving&&!promoted&&merit()>=PROMOTION;}
    boolean promote(int side){
        if(side!=banner||!canPromote())return false;
        promoted=true;
        return true;
    }
    boolean canCommission(){
        return rank()==Rank.REGULAR&&regularWin!=null&&merit()>=2&&!muster().held();
    }
    boolean commission(int side){
        if(side!=banner||!canCommission())return false;
        captain=true;
        return true;
    }
    // Snapshot pc-b's public roster only at issue. The career and real
    // battle results remain in this file. Never manufacture an Award or
    // retain entity UUIDs across an unload and reassembly of the guards.
    boolean directs(int side,UUID first,UUID second){
        if(rank()!=Rank.CAPTAIN||side!=banner||muster().held()||!valid(first)||!valid(second)||
                first.equals(second)||first.equals(player)||second.equals(player))return false;
        var wins=new HashSet<String>();
        results.forEach((id,credit)->{if(credit==side)wins.add(id.toString());});
        var prior=new ServiceRecord(player,regularWin,0,ServiceRecord.Role.VETERAN,wins.size(),wins,0,List.of());
        var leader=prior.apply(regularWin,1,new ServiceRecord.Offer(2,true,2,captain));
        var assigned=leader.apply(regularWin,2,new ServiceRecord.Roster(List.of(first,second)));
        return assigned.canDirect(first)&&assigned.canDirect(second);
    }

    /** Called after a verified player hit against a hostile, living guard
     * in the current WAR. Damage requests, blocked blows and NPC blows don't count. */
    boolean witness(UUID actor,UUID batch,int allegiance,int victimSide,float before,float after){
        if(!serving||!player.equals(actor)||!valid(batch)||allegiance!=banner||victimSide!=3-banner||
                pending!=null||results.containsKey(batch)||!Float.isFinite(before)||!Float.isFinite(after)||
                after<0||after>=before)return false;
        pending=batch;
        return true;
    }
    /** Explicit withdrawal cancels the evidence. Walking away and logging
     * out are not withdrawals. A fresh hit is necessary after rejoining. */
    boolean withdraw(UUID batch){
        if(pending==null||!pending.equals(batch))return false;
        pending=null;
        return true;
    }
    /** At truce, the front has already cleared its list of volunteers.
     * Return true for any mutation, including the closure of a lost fight. */
    boolean settle(UUID batch,int owner){
        if(pending==null||!pending.equals(batch)||!side(owner))return false;
        results.put(batch,owner==banner?banner:-banner);
        // No inference from a legacy win count. It cannot tell us which
        // rank the player held at the time they entered that battle.
        if(owner==banner&&promoted&&regularWin==null)regularWin=batch;
        pending=null;
        return true;
    }

    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("v",regularWin!=null?3:duty==null?1:2);t.putUUID("player",player);t.putInt("banner",banner);
        if(regularWin!=null){
            t.putUUID("regularWin",regularWin);
            t.putBoolean("captain",captain);
        }
        if(duty!=null)t.put("muster",duty.save(banner));
        t.putBoolean("serving",serving);t.putBoolean("promoted",promoted);
        if(retiredAt!=null)t.putUUID("retiredAt",retiredAt);
        if(pending!=null)t.putUUID("pending",pending);
        var rows=new ListTag();
        results.forEach((id,result)->{
            var row=new CompoundTag();
            row.putUUID("battle",id);row.putInt("result",result);
            rows.add(row);
        });
        t.put("results",rows);
        return t;
    }
    /** Fail closed. The SavedData owner keeps the original tag on failure. */
    static ReedService read(UUID who,CompoundTag t){
        require(t!=null&&t.hasUUID("player")&&t.getUUID("player").equals(who));
        var s=civilian(who);
        s.banner=t.getInt("banner");
        s.serving=t.getBoolean("serving");s.promoted=t.getBoolean("promoted");
        if(t.contains("muster")){
            require(side(s.banner));
            s.duty=ReedMuster.read(t.getCompound("muster"),s.banner,s.serving);
        }
        if(t.hasUUID("retiredAt"))s.retiredAt=t.getUUID("retiredAt");
        if(t.hasUUID("pending"))s.pending=t.getUUID("pending");
        for(Tag item:t.getList("results",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)item;
            require(row.hasUUID("battle"));
            var id=row.getUUID("battle");int result=row.getInt("result");
            require(valid(id)&&side(Math.abs(result))&&s.results.putIfAbsent(id,result)==null);
        }
        require(s.banner==0?!s.serving&&s.results.isEmpty()&&s.retiredAt==null:side(s.banner)&&
                (s.serving?s.retiredAt==null:s.mayBack(s.retiredAt,s.banner)));
        require(s.pending==null||s.serving&&valid(s.pending)&&!s.results.containsKey(s.pending));
        require(!s.promoted||s.merit()>0);
        if(t.hasUUID("regularWin")){
            s.regularWin=t.getUUID("regularWin");
            s.captain=t.getBoolean("captain");
            require(s.promoted&&s.merit()>=2&&s.results.getOrDefault(s.regularWin,0)==s.banner);
        }
        require(t.equals(s.save()));
        return s;
    }
}
