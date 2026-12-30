package cn.crownatlas;

import cn.crownatlas.combat.Duelist;
import cn.crownatlas.combat.Duelist.*;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static java.lang.Math.*;

/** An unresolved contact only. Never replays a command, pays a reward,
 * changes a player's position or health, or probes a live chunk. */
record RaidResume(UUID owner,UUID hull,long run,long tick,ShipRecord.Job job,int cargo,
                  int company,int steps,float yaw,VesselCourse motion,
                  OffingCourse.Mark mark,RaidFight.State duel) {
    private static final String KEY="intercept";

    static RaidResume capture(ShipRecord v,int company,int steps,float yaw,RaidFight fight){
        return capture(v,v.raid.course(),company,steps,yaw,fight);
    }
    static RaidResume capture(ShipRecord v,OffingCourse c,int company,int steps,float yaw,RaidFight fight){
        if(c==null||v.raidState!=1||!v.onDuty()||v.customer==null||v.course.anchor()||
                v.course.speed()!=.5||v.course.sail()!=2)return null;
        var m=c.mark();
        if(m==null||v.protection!=m.contracted())return null;
        var d=steps>=64?fight.state():null;
        if(steps>=64&&(d==null||d.brain().tick()!=v.sailingTicks))return null;
        return new RaidResume(v.customer,v.id,v.run,v.sailingTicks,v.job,v.load,company,steps,yaw,v.course,m,d);
    }
    OffingCourse course(){return OffingCourse.restore(motion,mark,steps);}
    RaidFight fight(){return RaidFight.restore(duel);}

    private boolean bound(ShipRecord v){
        if(v.raidState!=1||v.protection!=mark.contracted()||!v.onDuty()||!owner.equals(v.customer)||!hull.equals(v.id)||
                run!=v.run||run<=0||v.sailingTicks!=tick||job!=v.job||cargo!=v.load||
                company<1||company>3||!angle(yaw)||motion.manual()&&job!=ShipRecord.Job.CAPTAIN||
                !motion.equals(v.course)&&!motion.halt().equals(v.course))return false;
        var start=SailingLane.between(motion.from(),motion.to()).at(mark.origin());
        var berth=SailingLane.berth(motion.from());
        return tick-mark.ticks()>=OffingCourse.station(motion.from(),motion.to(),mark.contracted())&&
                hypot(start.x()-berth.x(),start.z()-berth.z())<=(tick-mark.ticks())*.5+1;
    }
    /** Re-check against the enclosing ledger, including the personal cargo
     * placement and the original company roll, before touching entities. */
    boolean attached(ShipRecord v,long completed,int parcels){
        int at=OffingCourse.station(motion.from(),motion.to(),mark.contracted());
        int roll=Objects.hash(hull,run,owner,completed,at);
        return completed>=(mark.contracted()?0:1)&&company==1+floorMod(roll/11,3)&&bound(v)&&validDuel(parcels);
    }
    private static boolean angle(float a){return Float.isFinite(a)&&abs(a)<16384;}
    private boolean stamp(long time,long since){return time==-100||time>=since&&time<=tick;}
    private boolean validDuel(int parcels){
        if(steps<64)return duel==null;
        if(duel==null)return false;
        var d=duel;
        var b=d.brain();
        var m=b.memory().orElse(null);
        long land=tick-(steps-64);
        return Double.isFinite(d.u())&&Double.isFinite(d.v())&&SparFloor.walkable(d.u(),d.v(),cargo,parcels)&&
                hypot(d.u()-3*mark.side(),d.v()-RaidLadderPath.FORE)<=(steps-64)*.12+1e-6&&
                angle(d.locked())&&d.windup()>=0&&d.windup()<=18&&d.opening()>=0&&d.opening()<=24&&
                d.parries()>=0&&d.parries()<=16&&d.hits()>=0&&d.hits()<3&&d.wounds()>=0&&d.wounds()<3&&
                d.breath()>=0&&d.breath()<=80&&d.rest()>=0&&d.rest()<=14&&
                (d.windup()==0||d.opening()+d.rest()==0&&b.readyAt()==tick+d.windup()+5)&&
                stamp(d.guard(),land)&&stamp(d.press(),land)&&stamp(d.hit(),land)&&d.guard()<=d.press()&&
                (d.covered()==-100||d.covered()>=land+18&&d.covered()<=tick)&&
                (d.hits()==0||d.hit()>=land)&&b.tick()==tick&&b.readyAt()<=tick+23&&
                (b.readyAt()==0||b.readyAt()>=land+23)&&m!=null&&m.cue().opponent().equals(owner)&&
                m.cue().motion()<=steps-63&&m.visibleSince()>=land;
    }

    private CompoundTag data(){
        var t=new CompoundTag();
        // Old duels have no watch intervention. A missing field must not
        // silently rearm a spent lookout in a newer contact.
        t.putInt("format",duel!=null&&duel.covered()>=0?2:1);
        t.putUUID("owner",owner);t.putUUID("hull",hull);
        if(mark.contracted())t.putBoolean("protection",true);
        t.putLong("run",run);t.putLong("clock",tick);t.putLong("started",tick-mark.ticks());
        t.putString("job",job.name());t.putInt("cargo",cargo);t.putInt("company",company);
        t.putInt("steps",steps);t.putFloat("yaw",yaw);
        t.putInt("from",motion.from());t.putInt("to",motion.to());
        t.putDouble("x",motion.x());t.putDouble("z",motion.z());t.putFloat("heading",motion.yaw());
        t.putDouble("along",motion.progress());t.putBoolean("manual",motion.manual());
        t.putFloat("rudder",motion.rudder());t.putFloat("helm",motion.helm());
        t.putDouble("origin",mark.origin());t.putInt("side",mark.side());t.putInt("sprint",mark.run());
        t.putInt("elapsed",mark.ticks());t.putInt("waiting",mark.waiting());
        t.putDouble("trim",mark.trim());t.putInt("hook",mark.zone());
        // The cutter must still be reconstructible on this version's actual
        // lane. Stored coordinates are witnesses, never spawn positions.
        var p=course().pose();
        t.putDouble("boatX",p.x());t.putDouble("boatZ",p.z());t.putFloat("boatYaw",p.yaw());
        if(duel!=null)t.put("duel",writeDuel(duel));
        return t;
    }
    void write(CompoundTag parent){
        parent.remove(KEY);
        // A stale transient frame must never make the parent ledger unsavable.
        if(!validDuel(0))return;
        try{parent.put(KEY,data());}
        catch(IllegalArgumentException invalid){/* contact closes on reload */}
    }

    /** A bad optional frame breaks contact. The enclosing voyage and
     * balances are validated separately and must survive this failure. */
    static RaidResume read(ShipRecord v,CompoundTag parent){
        if(v.raidState!=1||!parent.contains(KEY,Tag.TAG_COMPOUND))return null;
        var t=parent.getCompound(KEY);
        if(!t.hasUUID("owner")||!t.hasUUID("hull"))return null;
        try{
            var motion=new VesselCourse(t.getInt("from"),t.getInt("to"),t.getDouble("along"),
                    t.getDouble("x"),t.getDouble("z"),t.getFloat("heading"),.5,
                    t.getFloat("rudder"),t.getBoolean("manual"),2,false,t.getFloat("helm"));
            var mark=new OffingCourse.Mark(t.getDouble("origin"),t.getInt("side"),t.getInt("sprint"),
                    t.getInt("elapsed"),t.getInt("waiting"),t.getDouble("trim"),t.getInt("hook"),
                    t.getBoolean("protection"));
            UUID who=t.getUUID("owner");
            var d=t.contains("duel")?readDuel(who,t.getCompound("duel")):null;
            var r=new RaidResume(who,t.getUUID("hull"),t.getLong("run"),t.getLong("clock"),
                    ShipRecord.Job.valueOf(t.getString("job")),t.getInt("cargo"),t.getInt("company"),
                    t.getInt("steps"),t.getFloat("yaw"),motion,mark,d);
            // Canonical equality catches missing fields, numeric conversion
            // and overlong/ambiguous variants, even when a default is valid.
            return r.data().equals(t)&&r.bound(v)&&r.validDuel(0)?r:null;
        }catch(IllegalArgumentException|IllegalStateException malformed){return null;}
    }
    private static CompoundTag writeDuel(RaidFight.State d){
        var t=new CompoundTag();
        t.putDouble("u",d.u());t.putDouble("v",d.v());t.putFloat("locked",d.locked());
        t.putInt("windup",d.windup());t.putInt("opening",d.opening());t.putInt("parries",d.parries());
        t.putInt("hits",d.hits());t.putInt("wounds",d.wounds());t.putInt("breath",d.breath());t.putInt("rest",d.rest());
        t.putLong("guard",d.guard());t.putLong("press",d.press());t.putLong("hit",d.hit());
        if(d.covered()>=0)t.putLong("covered",d.covered());
        t.putLong("tick",d.brain().tick());t.putLong("ready",d.brain().readyAt());
        var m=d.brain().memory().orElseThrow();
        t.putString("pose",m.cue().pose().name());t.putLong("motion",m.cue().motion());
        t.putLong("since",m.since());t.putLong("visible",m.visibleSince());
        t.putLong("uncertain",m.uncertainSince());t.putBoolean("facing",m.facing());
        return t;
    }
    private static RaidFight.State readDuel(UUID owner,CompoundTag t){
        var cue=new Cue(owner,Pose.valueOf(t.getString("pose")),t.getLong("motion"));
        var m=new Memory(cue,t.getLong("since"),t.getLong("visible"),t.getLong("uncertain"),t.getBoolean("facing"));
        var brain=new Duelist(t.getLong("tick"),Optional.of(m),t.getLong("ready"));
        return new RaidFight.State(t.getDouble("u"),t.getDouble("v"),t.getInt("windup"),
                t.getInt("opening"),t.getInt("parries"),t.getInt("hits"),t.getInt("wounds"),
                t.getInt("breath"),t.getInt("rest"),t.getLong("guard"),t.getLong("press"),
                t.getLong("hit"),t.getFloat("locked"),brain,t.contains("covered")?t.getLong("covered"):-100);
    }
}
