package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** One place in a passing company for a survivor of the ford. The ford
 * keeps the real slot, life and arrows until well after this march ends.
 * Here we record only the reference and the captain's decision. */
final class WestGuide implements LineCommand {
    static final int TAIL=20,DEADLINE=390,MEETING=162,LAG=5;
    static final Vec3 WAIT=new Vec3(11456.5,77,7994.5);
    // The preceding file reaches the waiting man at +805. Give him a
    // little room, then allow 13 steps from the shoulder to the track.
    private static final int LEAVE=813,MERGED=826;
    private static final Vec3 JOIN=WestRoute.at(TAIL,Plan.DETOUR,MERGED-LAG);
    final UUID source,helper;
    final int patient;
    private final long closed;
    private long sent;
    private WestGuide(UUID source,UUID helper,int patient,long closed){
        this.source=source;this.helper=helper;this.patient=patient;this.closed=closed;
    }
    static int number(int patient){return patient/6*3+patient%6+1;}
    int number(){return number(patient);}
    boolean north(){return sent>0;}
    // A west battle sharing this muster can still fight for 1500 ticks
    // and camp for 3600. The 14400 patrol has its own standing detour.
    static long departure(long closed){
        long from=Math.max(SandFront.FIRST,closed+5400);
        return FIRST+(from-FIRST+PERIOD-1)/PERIOD*PERIOD;
    }
    static WestGuide survivor(SandFront f){
        var d=f.dressing();
        if(d==null||f.locked()||f.phase()!=cn.crownatlas.conflict.Conflict.Phase.TRUCE||
                !d.batch().equals(f.batch())||SandFront.side(d.patient())!=1||f.hp(d.patient())<=0)return null;
        return new WestGuide(d.batch(),d.helper(),d.patient(),f.tick());
    }
    boolean matches(SandFront f){
        var d=f.dressing();
        return !f.locked()&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.TRUCE&&d!=null&&
                closed==f.tick()&&source.equals(f.batch())&&source.equals(d.batch())&&helper.equals(d.helper())&&
                patient==d.patient()&&f.hp(patient)>0;
    }
    static void notice(ServerPlayer p,WestCampaign c,long now){
        var g=survivor(SandFront.get(p.serverLevel()));
        if(g==null||!g.helper.equals(p.getUUID()))return;
        long due=departure(g.closed);
        if(now<due)p.sendSystemMessage(msg("guide.notice",g.number(),(due+MEETING-now+19)/20));
        else if(c.guide()!=null&&c.started()==due&&c.guide().source.equals(g.source)&&
                !c.guide().north()&&now<due+DEADLINE)
            p.sendSystemMessage(msg("guide.now",g.number()));
    }

    // A quote belongs to a single physical captain. It cannot survive
    // leaving the scene, a new witness, a new march or a login.
    record Offer(WestGuide guide,UUID batch,UUID who,int captain,long at,long through){}
    Offer offer(WestCampaign c,UUID who,int captain,long now){
        if(c.locked()||c.guide()!=this||c.phase()!=Phase.MARCH||c.plan()!=Plan.PASS||north()||
                captain<0||!helper.equals(who)||!c.met(who)||now<c.started()||now>c.started()+DEADLINE-20)return null;
        return new Offer(this,c.batch(),who,captain,now,Math.min(now+200,c.started()+DEADLINE));
    }
    boolean confirm(WestCampaign c,Offer bid,UUID who,int captain,long now){
        if(bid==null||!bid.equals(offer(c,who,captain,bid.at))||now<bid.at+8||now>bid.through)return false;
        sent=now;return true;
    }

    // Distant projection. A man already in view is walked via goal(),
    // never moved to this projected position.
    Vec3 at(int age){
        if(!north()||age<=LEAVE)return WAIT;
        if(age<MERGED)return WAIT.lerp(JOIN,(age-LEAVE)/(double)(MERGED-LEAVE));
        return WestRoute.at(TAIL,Plan.DETOUR,age-LAG);
    }
    Vec3 goal(int age,Vec3 feet,Vec3 previous){
        if(!north()||age<=LEAVE)return WAIT;
        if(feet.x<WAIT.x+.4&&feet.z>JOIN.z+.35){
            if(previous!=null&&previous.x<WAIT.x+1&&feet.z>WAIT.z-.4)return WAIT;
            return JOIN;
        }
        return WestRoute.goal(TAIL,Plan.DETOUR,age-LAG,feet);
    }
    String response(Vec3 at,long age){
        if(!north()&&age>DEADLINE)return "guide.declined";
        if(!north()||at.distanceToSqr(WAIT)<.25)return "guide.waiting";
        return at.distanceToSqr(WestRoute.camp(1))<49?"guide.home":"guide.walking";
    }
    // The actor keeps the original SandFront group and number, even for
    // the second wing of a 48-man battle. No claim on a WestClash slot.
    @Override public boolean inCompany(int i){return patient==i;}
    @Override public boolean marching(){return true;}
    @Override public boolean hostile(RoadFighter f,Entity other){return false;}
    @Override public void report(RoadFighter f){}
    @Override public void inspect(ServerPlayer p,RoadFighter f){
        var c=get(p.serverLevel());
        if(c.guide()==this&&c.scene.fighter(TAIL)==f)c.scene.inspect(p,f);
    }
    CompoundTag save(){
        var tag=new CompoundTag();
        tag.putUUID("source",source);tag.putUUID("helper",helper);
        tag.putInt("patient",patient);tag.putLong("closed",closed);tag.putLong("sent",sent);
        return tag;
    }
    static WestGuide read(CompoundTag tag,WestCampaign c){
        var g=new WestGuide(tag.getUUID("source"),tag.getUUID("helper"),tag.getInt("patient"),tag.getLong("closed"));
        g.sent=tag.getLong("sent");
        if(!Freight.carrier(g.source)||!Freight.carrier(g.helper)||SandFront.side(g.patient)!=1||
                g.closed<SandFront.MUSTER||g.closed>Long.MAX_VALUE-SandFront.REST||
                c.started()!=departure(g.closed)||c.fight()!=null||g.sent<0||
                c.plan()!=(g.north()?Plan.DETOUR:Plan.PASS)||
                g.north()&&(!c.met(g.helper)||g.sent<c.started()+8||g.sent>c.started()+DEADLINE))
            throw new IllegalArgumentException("invalid west pickup");
        return g;
    }
}
