package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestRoute.Plan;

/** One local eastbound consignment per western battle, including draws
 * and a negotiated peace. The dispatch and its payment travel with the
 * existing purse. The beneficiary never receives a free cargo item. */
final class WestPack {
    static final int BASE=2,PRIORITY=3;
    static final int DISPATCH=1000;
    static final Vec3 LOAD=new Vec3(11413.5,84,8003.25),LAMP=new Vec3(11526.5,71,7995.37);
    private static final String KEY="westPack",BEFORE="beforeWestPack";
    private static final int VERSION=25;
    private Leg last;

    record Offer(UUID who,UUID batch,int body,long at,int road,int north){}
    record Leg(UUID who,UUID field,UUID batch,WestCampaign.Early early,long start,long peace,int winner,
               long signed,int road,int north,Plan route,Vec3 feet,long sampled,long paid){
        private boolean matches(WestCampaign c){
            var w=c.fight();
            return batch.equals(c.batch())&&field.equals(c.world())&&start==c.started()&&
                    java.util.Objects.equals(early,c.early())&&w!=null&&peace==w.ended()&&winner==w.winner();
        }
        int wage(){return route==null?0:route==Plan.DETOUR?north:road;}
        boolean arrived(){return route!=null&&feet.distanceToSqr(LAMP)<=.85*.85;}
        private Leg at(Plan lane,Vec3 pos,long now,long settled){
            return new Leg(who,field,batch,early,start,peace,winner,signed,road,north,lane,pos,now,settled);
        }
        private CompoundTag write(){
            var t=new CompoundTag();
            t.putUUID("who",who);t.putUUID("field",field);t.putUUID("batch",batch);
            if(early!=null)early.write(t);
            t.putLong("start",start);t.putLong("peace",peace);t.putInt("winner",winner);
            t.putLong("signed",signed);t.putInt("road",road);t.putInt("north",north);
            t.putInt("lane",route==null?0:route==Plan.PASS?1:2);
            t.putDouble("x",feet.x);t.putDouble("y",feet.y);t.putDouble("z",feet.z);
            t.putLong("sample",sampled);t.putLong("paid",paid);
            return t;
        }
        private boolean valid(){
            // History is independent of today's quote. Retain prices even
            // when the next release offers different rates.
            return Freight.carrier(who)&&Freight.carrier(field)&&Freight.carrier(batch)&&
                    WestCampaign.Early.validFor(early,start)&&start<=Long.MAX_VALUE-WestCampaign.PERIOD&&
                    WestCampaign.battleId(field,start).equals(batch)&&peace>=start+WestClash.MUSTER&&
                    peace<=start+WestClash.MUSTER+WestClash.LIMIT&&winner>=0&&winner<=2&&
                    road>0&&north>0&&(winner==2?north>road:road>north)&&
                    signed>=peace&&signed<peace+WestCampaign.CAMP&&
                    sampled>=signed&&sampled<peace+WestCampaign.CAMP&&
                    inLane(feet,route)&&feet.subtract(LOAD).horizontalDistance()<=1.1*(sampled-signed)&&
                    (paid==0||arrived()&&paid>=sampled&&paid<peace+WestCampaign.CAMP);
        }
        private static Leg read(CompoundTag t){
            long start=t.getLong("start");
            var r=new Leg(t.getUUID("who"),t.getUUID("field"),t.getUUID("batch"),
                    WestCampaign.Early.read(t,start),start,t.getLong("peace"),t.getInt("winner"),
                    t.getLong("signed"),t.getInt("road"),t.getInt("north"),
                    switch(t.getInt("lane")){case 0->null;case 1->Plan.PASS;case 2->Plan.DETOUR;default->throw invalid();},
                    new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z")),t.getLong("sample"),t.getLong("paid"));
            if(!r.valid()||!r.write().equals(t))throw invalid();
            return r;
        }
    }

    static boolean rest(WestCampaign c,long now){
        return !c.locked()&&c.plan()==Plan.BATTLE&&c.phase()==WestCampaign.Phase.REST&&
                c.fight()!=null&&c.fight().ended()>0&&now>=c.fight().ended()&&now<c.fight().ended()+WestCampaign.CAMP;
    }
    Leg current(WestCampaign c){return last!=null&&last.matches(c)?last:null;}
    boolean vacant(WestCampaign c){
        return last==null||c.fight()!=null&&last.field.equals(c.world())&&last.start<c.started()&&
                last.peace+WestCampaign.CAMP<=c.fight().ended();
    }
    static Offer quote(VoyageBook b,WestCampaign c,UUID who,int body,long now){
        if(!rest(c,now)||b.locked()||!Freight.carrier(who)||b.mounts.issued(who)||!b.westPack.vacant(c)||
                b.coins(who)>Long.MAX_VALUE-PRIORITY||c.fight().ended()+WestCampaign.CAMP-now<DISPATCH)return null;
        boolean avoid=c.fight().winner()==2;
        return new Offer(who,c.batch(),body,now,avoid?BASE:PRIORITY,avoid?PRIORITY:BASE);
    }
    static boolean take(VoyageBook b,WestCampaign c,UUID who,int body,long now,Offer offer){
        if(offer==null||offer.at>now||now-offer.at<8||now-offer.at>200||
                !rest(c,now)||c.fight().ended()+WestCampaign.CAMP-now<DISPATCH||
                !offer.equals(quote(b,c,who,body,offer.at)))return false;
        b.westPack.last=new Leg(who,c.world(),c.batch(),c.early(),c.started(),c.fight().ended(),c.fight().winner(),
                now,offer.road,offer.north,null,LOAD,now,0);
        b.setDirty();return true;
    }

    // These are the existing two western files, cropped at the roadside
    // lamp before the eastern camp. Never follow the leader off the road.
    static Vec3 goal(Plan lane,Vec3 actual){
        // At the yellow flag the soldier's centre line clears a timber by
        // half a block. Both panniers need another block on the north side.
        if(lane==Plan.DETOUR&&actual.x>=11424&&actual.x<11435){
            if(actual.x<11429&&actual.z>7991.9)return new Vec3(11426.5,83,7991.5);
            return new Vec3(actual.x+1.25,82,7991.6);
        }
        return WestRoute.goal(0,lane==null?Plan.PASS:lane,lane==null?411:lane==Plan.PASS?1037:1102,actual);
    }
    static boolean inLane(Vec3 p,Plan lane){
        if(!RoadFooting.finite(p)||p.x<11410||p.x>11529||p.z<7989||p.z>8006||
                Math.abs(p.y-Math.max(71,84-(p.x-11413.5)*.155))>2.6||lane==Plan.BATTLE)return false;
        if(lane==null)return p.x<=11429&&p.z>=7996;
        if(p.x>11429&&p.x<11477){
            if(lane==Plan.DETOUR)return Math.abs(p.z-7992.5)<2.5;
            return Math.abs(p.z-(7999-(p.x-11430)*.054))<2.8;
        }
        return p.x<11485||Math.abs(p.z-7995.7)<3.4;
    }
    static boolean alongside(Vec3 at,Vec3 player,Plan lane){
        if(!RoadFooting.finite(player)||at.distanceToSqr(player)>11*11||Math.abs(player.y-at.y)>4)return false;
        if(player.x>11430&&player.x<11477&&lane!=null)
            return lane==Plan.DETOUR?player.z<7995:player.z>=7995;
        return player.z>7987&&player.z<8007;
    }
    static Plan choose(Vec3 at,Vec3 leader){
        if(!alongside(at,leader,null)||at.x<11419||leader.y<79||leader.y>85)return null;
        if(leader.x>=11422&&leader.x<=11433&&leader.z>=7989&&leader.z<=7995.5)return Plan.DETOUR;
        return leader.x>=11429&&leader.z>=7996&&leader.z<=8004?Plan.PASS:null;
    }
    // Only genuine grounded observations are resumable. No progress on a
    // timer, while the driver is away, or on the strength of a map pin.
    static boolean observe(VoyageBook b,WestCampaign c,UUID who,long now,Vec3 at,Vec3 leader){
        var leg=b.westPack.current(c);
        if(b.locked()||!rest(c,now)||leg==null||leg.paid!=0||!leg.who.equals(who)||now<=leg.sampled||
                !inLane(at,leg.route)||!alongside(at,leader,leg.route)||at.distanceToSqr(leg.feet)>4*4||
                at.subtract(leg.feet).horizontalDistance()>1.1*(now-leg.sampled))return false;
        var lane=leg.route==null?choose(at,leader):leg.route;
        if(leg.route==lane&&leg.feet.equals(at))return false;
        b.westPack.last=leg.at(lane,at,now,0);b.setDirty();return true;
    }
    static boolean pay(VoyageBook b,WestCampaign c,UUID who,long now,Vec3 at){
        var leg=b.westPack.current(c);
        if(b.locked()||!rest(c,now)||leg==null||leg.paid!=0||!leg.who.equals(who)||leg.sampled>now||
                !leg.arrived()||!RoadFooting.finite(at)||at.distanceToSqr(LAMP)>.85*.85||
                b.coins(who)>Long.MAX_VALUE-leg.wage())return false;
        var receipt=leg.at(leg.route,leg.feet,leg.sampled,now);
        b.credit(who,leg.wage());
        b.westPack.last=receipt;return true;
    }
    void wrap(CompoundTag t){
        if(last==null){t.remove(KEY);t.remove(BEFORE);return;}
        t.putInt(BEFORE,t.getInt("version"));t.putInt("version",VERSION);t.put(KEY,last.write());
    }
    int unwrap(CompoundTag t,int version){
        if(version!=VERSION){
            if(t.contains(KEY)||t.contains(BEFORE))throw invalid();
            return version;
        }
        int old=t.getInt(BEFORE);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(BEFORE,Tag.TAG_INT)||old<1||old>=VERSION||
                !t.contains(KEY,Tag.TAG_COMPOUND))throw invalid();
        last=Leg.read(t.getCompound(KEY));return old;
    }
    void verify(VoyageBook b){
        if(last!=null&&(b.mounts.issued(last.who)||last.paid!=0&&!b.account(last.who)))throw invalid();
    }
    void clear(){last=null;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid west pack tally");}
}
