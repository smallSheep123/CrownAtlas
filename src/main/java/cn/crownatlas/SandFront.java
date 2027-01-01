package cn.crownatlas;

import cn.crownatlas.combat.CombatStamina;
import cn.crownatlas.conflict.Conflict;
import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** One contest for the Sandford road. The truce recognises passage, never
 * possession of a town or a permanent commission in either army. */
final class SandFront extends SavedData {
    private static final String KEY="crownatlas_sand_front";
    static final int LIMIT=24,MAX=48,MUSTER=1400,BATTLE=1500,REST=48000;
    // The first southbound night coaches can still carry their normal
    // tickets. A traveller who gets to the field first can see it sooner.
    static final long FIRST=16_000;
    private static final int PERIOD=100,ROUNDS=BATTLE/PERIOD,CYCLE=MUSTER+BATTLE+REST;
    private static final int[] WHEAT={0,1,2},COPPER={3,5,4};
    private final UUID[] groups=new UUID[MAX/6];
    private final float[] life=new float[MAX];
    private final int[] used=new int[MAX];
    private final Vec3[] feet=new Vec3[MAX];
    private final long[][] bars=new long[MAX][];
    private final Map<UUID,Integer> volunteers=new TreeMap<>();
    private UUID world,batch,inWest;
    private Conflict conflict;
    private long opened;
    private int rounds,holder,owner;
    private boolean observed;
    private Dressing dressing;
    private SandPact pact;
    private SandCampaign history;
    private int count=LIMIT;
    int count(){return count;}
    boolean relief(){return count==MAX;}
    int incumbent(){return history==null?0:history.last().winner();}
    boolean nextRelief(){
        return phase()==Phase.TRUCE&&!relief()&&owner!=0&&owner==incumbent()||
                phase()==Phase.PEACE&&history!=null&&history.doubled();
    }
    boolean inCompany(int i){return i>=0&&i<count;}
    boolean agreed(){return pact!=null;}
    boolean talkable(UUID who,long now){
        return !locked()&&valid(who)&&volunteers.isEmpty()&&dressing==null&&
                signalWindow(now)&&remaining(now)>0&&SandPact.even(alive(1),alive(2),count/2);
    }
    /** Both commanders must still have a reason to negotiate when the
     * messenger returns. Unseen advances cannot be countermanded. */
    boolean agree(SandPact offered,UUID who,int other,long now){
        if(offered==null||!talkable(who,now)||!offered.accepts(this,who,other,now))return false;
        settle(offered,now);setDirty();return true;
    }
    private void settle(SandPact terms,long now){
        transition(now,new Conflict.Agreement(true,true));
        rounds=(int)((now-opened-MUSTER)/PERIOD);
        holder=owner=0;
        observed=false;
        pact=terms;
        reserve.clear();
    }
    private CompoundTag damaged;
    final SandReserve reserve=new SandReserve(this);
    final SandSupply supply=new SandSupply(this);
    final SandBattle scene=new SandBattle(this);

    static SandFront get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(SandFront::read,()->{
            var root=level.getServer().getWorldPath(LevelResource.ROOT);
            var file=DimensionType.getStorageFolder(level.dimension(),root).resolve("data").resolve(KEY+".dat");
            return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?new SandFront():read(new CompoundTag());
        },KEY);
    }
    boolean locked(){return damaged!=null;}
    Phase phase(){return conflict==null?Phase.PEACE:conflict.phase();}
    UUID batch(){return batch;}
    UUID world(){return world;}
    long opened(){return opened;}
    long tick(){return conflict==null?0:conflict.tick();}
    int owner(){return owner;}
    // A click can precede the server's end-of-tick step on a round
    // boundary. It cannot place a signal in an already simulated round.
    long signalThrough(){return tick()+(rounds+1L)*PERIOD;}
    boolean signalWindow(long now){
        return phase()==Phase.WAR&&now>=tick()+(long)rounds*PERIOD&&now<=signalThrough();
    }
    long remaining(long now){
        if(conflict==null)return 0;
        long end=switch(phase()){
            case STANDOFF->opened+MUSTER;
            case WAR->opened+MUSTER+BATTLE;
            case TRUCE->conflict.truceUntil();
            default->0;
        };
        long cursor=phase()==Phase.WAR?conflict.tick()+(long)rounds*PERIOD:conflict.tick();
        return Math.max(0,end-Math.max(cursor,now));
    }

    private static boolean valid(UUID id){
        return id!=null&&(id.getLeastSignificantBits()|id.getMostSignificantBits())!=0;
    }
    private static boolean slot(int i){return i>=0&&i<MAX;}
    private static boolean banner(int side){return side==1||side==2;}
    static int side(int i){return !slot(i)?0:i%6<3?1:2;}
    static boolean bow(int i){return slot(i)&&(i%6==2||i%6==4);}
    static UUID battleId(UUID world,long opened){
        return UUID.nameUUIDFromBytes((world+"/sand/"+opened).getBytes(StandardCharsets.UTF_8));
    }
    static UUID group(UUID batch,int i){
        if(!valid(batch)||!slot(i))return null;
        return UUID.nameUUIDFromBytes((batch+"/column/"+(i/6)).getBytes(StandardCharsets.UTF_8));
    }
    float hp(int i){return inCompany(i)?life[i]:0;}
    int spent(int i){return inCompany(i)&&bow(i)?used[i]:0;}
    int alive(int side){
        int n=0;
        for(int i=0;i<count;i++)if(life[i]>0&&side(i)==side)n++;
        return n;
    }
    int arrows(int side){
        int n=0;
        for(int i=0;i<count;i++)if(life[i]>0&&bow(i)&&side(i)==side)n+=EscortLedger.QUIVER-used[i];
        return n;
    }
    Vec3 last(int i){return hp(i)>0?feet[i]:null;}
    RoadReserve effort(int i){
        return hp(i)>0&&bars[i]!=null?RoadReserve.restoreGate(groups[i/6],i%6,bars[i]):null;
    }
    private boolean active(UUID id,int i){
        return batch!=null&&batch.equals(id)&&hp(i)>0;
    }
    boolean deployment(int i,Vec3 v){
        return inCompany(i)&&v!=null&&Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z)&&
                (SandField.inside(v)||phase()==Phase.STANDOFF&&SandMarch.lane(i,v));
    }
    boolean remember(UUID id,int i,Vec3 at,RoadReserve bar){
        if(!active(id,i)||phase()==Phase.TRUCE||!deployment(i,at)||bar==null)return false;
        var next=bar.save();
        if(!bow(i)&&(next[4]!=0||next[5]!=0)||next[4]>0&&used[i]==0||
                next[2]>Long.MAX_VALUE/2||bars[i]!=null&&next[2]<bars[i][2])return false;
        if(at.equals(feet[i])&&Arrays.equals(next,bars[i]))return false;
        feet[i]=at;bars[i]=next;
        setDirty();return true;
    }
    private void health(int i,float hp){
        life[i]=hp;
        if(hp<=0){feet[i]=null;bars[i]=null;}
    }
    boolean wound(UUID id,int i,float hp){
        if(!active(id,i)||phase()!=Phase.WAR||!Float.isFinite(hp)||hp<0||hp>=life[i])return false;
        health(i,supply.resolve(i,life[i],hp));observed=true;
        setDirty();return true;
    }
    // Live treatment is the single exception to a file's decreasing health.
    // Nothing here changes ammunition, paid service, initiative or fatigue.
    record Dressing(UUID batch,UUID helper,int patient,long at,float before,float after,boolean wool){
        CompoundTag write(){
            var row=new CompoundTag();
            row.putUUID("batch",batch);row.putUUID("helper",helper);row.putInt("patient",patient);
            row.putLong("at",at);row.putFloat("before",before);row.putFloat("after",after);
            row.putBoolean("wool",wool);
            return row;
        }
    }
    Dressing dressing(){return dressing;}
    boolean bandage(UUID id,UUID helper,int patient,long now,float observedHealth,boolean wool){
        if(locked()||dressing!=null||!active(id,patient)||!signalWindow(now)||remaining(now)==0||
                sideOf(helper)!=side(patient)||defeated()||observedHealth!=life[patient]||observedHealth>=20)return false;
        float after=Math.min(20,observedHealth+6);
        dressing=new Dressing(batch,helper,patient,now,observedHealth,after,wool);
        health(patient,after);
        setDirty();return true;
    }
    boolean shot(UUID id,int i,int spent){
        if(!active(id,i)||phase()!=Phase.WAR||!bow(i)||spent!=used[i]+1||spent>EscortLedger.QUIVER)return false;
        used[i]=spent;observed=true;
        setDirty();return true;
    }
    boolean opposing(UUID id,int i,int enemy){
        return phase()==Phase.WAR&&active(id,i)&&hp(enemy)>0&&side(i)!=side(enemy);
    }
    boolean opposing(UUID id,int i,UUID actor){
        return phase()==Phase.WAR&&active(id,i)&&sideOf(actor)==3-side(i);
    }
    // Allegiance is active only at this field. Retain the original colour
    // until the two simultaneous battles have both run their course.
    int pledgedSide(UUID who){return who==null?0:Math.abs(volunteers.getOrDefault(who,0));}
    int allegiance(UUID who){
        if(who==null||phase()==Phase.TRUCE)return 0;
        return who.equals(inWest)?-pledgedSide(who):volunteers.getOrDefault(who,0);
    }
    boolean transferable(UUID who){return !locked()&&inWest==null&&sideOf(who)>0;}
    void transfer(UUID who){
        require(transferable(who));
        if(phase()==Phase.STANDOFF){withdraw(who);return;}
        // Keep already-issued orders, treatment and any earned pay intact.
        // A record of their author is not a continuing right to act here.
        inWest=who;setDirty();
    }
    int sideOf(UUID who){return Math.max(0,allegiance(who));}
    boolean join(UUID who,int side){
        if(phase()!=Phase.STANDOFF||!valid(who)||!banner(side))return false;
        int previous=allegiance(who);
        if(previous!=0&&previous!=-side)return false;
        volunteers.put(who,side);setDirty();return true;
    }
    boolean withdraw(UUID who){
        if(phase()!=Phase.STANDOFF||sideOf(who)==0)return false;
        reserve.withdraw(who);
        volunteers.put(who,-sideOf(who));setDirty();return true;
    }

    private void transition(long at,Conflict.Action action){
        var event=new Conflict.Event(conflict.key(),conflict.lastEvent()+1,conflict.version(),at,at+1,action);
        conflict=conflict.propose(event,at).orElseThrow().after();
    }
    private void open(UUID world,long now){
        require(history==null||history.permits(world,now));
        count=history!=null&&history.doubled()?MAX:LIMIT;
        this.world=world;opened=now;
        batch=battleId(world,now);
        var key=new Conflict.Key(world.toString(),batch.toString(),"wheat","copper","sandford_road");
        conflict=Conflict.peace(key,now,REST,count/2,count/2);
        transition(now,Conflict.Signal.DISPUTE);
        supply.open();
        for(int g=0;g<count/6;g++)groups[g]=group(batch,g*6);
        Arrays.fill(life,0,count,20);
    }
    private void declare(){
        // Absent columns have reached their posts by the end of muster.
        // Do not import a stale approach into a live or remote battle.
        for(int i=0;i<count;i++)if(feet[i]!=null)
            feet[i]=SandField.inside(feet[i])?SandMarch.arrive(i,MUSTER,feet[i]):SandField.post(i);
        transition(opened+MUSTER,new Conflict.Declare(true,true,true));
    }
    private boolean defeated(){return alive(1)==0||alive(2)==0;}
    private void close(long at,int held){
        int a=alive(1),b=alive(2);
        holder=a>0&&b>0?held:0;
        double wheat=0,copper=0;
        for(int i=0;i<count;i++)if(side(i)==1)wheat+=life[i];else copper+=life[i];
        owner=holder!=0?holder:wheat==copper?0:wheat>copper?1:2;
        transition(at,new Conflict.Clash(count/2-a,count/2-b,true));
        inWest=null;
        reserve.clear();
        observed=false;
    }
    private void clear(){
        history=SandCampaign.after(history,world,opened,tick(),owner);
        volunteers.clear();
        count=LIMIT;
        transition(conflict.truceUntil(),Conflict.Signal.REST_FINISHED);
        supply.end();
        batch=world=null;conflict=null;dressing=null;pact=null;
        opened=rounds=owner=holder=0;
        Arrays.fill(groups,null);Arrays.fill(life,0);Arrays.fill(used,0);
        Arrays.fill(feet,null);Arrays.fill(bars,null);
    }
    // Each company faces the two opposing shields first. A surviving file
    // only wheels into a neighbouring fight when its own enemies are gone.
    private int target(int i){
        var ranks=side(i)==1?COPPER:WHEAT;
        for(int n=0;n<count/6;n++){
            int row=(i/6+n)%(count/6)*6;
            for(int local:ranks)if(life[row+local]>0)return row+local;
        }
        return -1;
    }
    // Advance a full unseen interval in two stamina operations. A partial
    // interval owned by real bodies never receives this rest or this blow.
    private float strike(int i,boolean waiting){
        var id=groups[i/6];
        int local=i%6;
        var values=bars[i];
        if(values!=null){
            if(values[2]>=Long.MAX_VALUE/2)return 0;
            var energy=new CombatStamina(id,local+1,RoadEffort.RULES,0,values[2],(int)values[0],(int)values[1]);
            long busy=Math.max(0,values[6]-(RoadReserve.RECOVERY-6));
            energy=energy.advance(busy,CombatStamina.Activity.BUSY).advance(PERIOD,CombatStamina.Activity.REST);
            values[0]=energy.points();values[1]=energy.delayLeft();
            for(int k=3;k<values.length;k++)values[k]=Math.max(0,values[k]-PERIOD);
        }
        if(waiting)return 0;
        var bar=values==null?RoadReserve.gate(id,local):RoadReserve.restoreGate(id,local,values);
        bar.advance(0,false);
        boolean shoot=bow(i)&&used[i]<EscortLedger.QUIVER&&bar.canDraw();
        if(!bar.commit(shoot))return 0;
        bars[i]=bar.save();
        if(shoot){used[i]++;return 2.5f;}
        // One flank has the reverse initiative. It stays constant across
        // saves, is independent of the volunteer, and confers no live bonus.
        int lead=(batch.getLeastSignificantBits()&1)==0?1:2;
        if(i/6==(batch.getMostSignificantBits()&(count/6-1)))lead=3-lead;
        return side(i)==lead?2f:1.5f;
    }
    private void clash(){
        float[] damage=new float[MAX];
        long at=tick()+(long)rounds*PERIOD;
        var flank=reserve.flank();
        if(flank!=null)flank.unseen(this,at);
        for(int i=0;i<count;i++)if(life[i]>0){
            int target=target(i);
            if(flank!=null)target=flank.focus(this,i,at,target);
            // If the shield in front falls the file reaches the rear
            // guard. They can defend their post without a release signal.
            int shield=i/6*6+(side(i)==1?0:3);
            if(target>=0)damage[target]+=strike(i,reserve.heldAtStart(i,at)&&life[shield]>0);
        }
        for(int i=0;i<count;i++)if(damage[i]>0)
            health(i,supply.resolve(i,life[i],Math.max(0,life[i]-damage[i])));
    }

    private long earliest(){
        long ends=Math.max(reserve.earliest(),supply.earliest());
        return history==null?ends:Math.max(ends,history.last().ended()+REST);
    }
    long musterAt(){return Math.max(FIRST,earliest());}
    /** Only the real field can take ownership of a live combat interval.
     * A late first load starts a fresh muster now, never a backdated battle.
     * The next muster waits for the actual end of the previous truce. */
    boolean campaign(long now,boolean near,boolean local,int held){
        boolean pending=phase()==Phase.PEACE||phase()==Phase.TRUCE;
        return step(now,pending?near||now>=musterAt():local,local?held:0);
    }

    /** At most 15 exchanges are needed even after years away. In a live
     * battle nearby means the surviving roster owned the prior interval. */
    boolean step(long now,boolean nearby,int held){
        if(locked()||now<0||held<0||held>2||conflict!=null&&now<conflict.tick())return false;
        var before=conflict;
        int prior=rounds;
        boolean partial=observed;
        if(phase()==Phase.STANDOFF&&now>=opened+MUSTER)declare();
        if(phase()==Phase.WAR){
            long elapsed=now-opened-MUSTER;
            if(elapsed<(long)rounds*PERIOD)return false;
            int due=(int)Math.min(ROUNDS,elapsed/PERIOD);
            long end=Math.min(now,opened+MUSTER+BATTLE);
            if(nearby||defeated()){
                if(rounds<due)observed=false;
                rounds=due;
            }
            else while(rounds<due){
                if(!observed)clash();
                rounds++;
                observed=false;
                if(defeated()){end=opened+MUSTER+(long)rounds*PERIOD;break;}
            }
            if(defeated()||elapsed>=BATTLE)close(end,nearby?held:0);
            else if(nearby&&elapsed%PERIOD!=0)observed=true;
        }
        if(phase()==Phase.TRUCE&&now>=conflict.truceUntil())clear();
        if(conflict==null&&nearby&&now>=earliest()&&now<Long.MAX_VALUE-CYCLE)open(UUID.randomUUID(),now);
        if(before==conflict&&prior==rounds&&partial==observed)return false;
        setDirty();return true;
    }

    @Override public CompoundTag save(CompoundTag t){
        if(locked())return damaged.copy();
        // Reserve receipts already own formats 2 and 3. A civilian history
        // uses 4; existing receipts still carry their own shape and version.
        t.putInt("v",history==null?1:4);t.putString("phase",phase().name());
        if(history!=null)t.put("campaign",history.write());
        reserve.save(t);
        supply.save(t);
        if(conflict==null)return t;
        if(inWest!=null)t.putUUID("inWest",inWest);
        if(dressing!=null)t.put("dressing",dressing.write());
        if(pact!=null)t.put("pact",pact.save());
        t.putUUID("world",world);t.putUUID("batch",batch);
        t.putLong("opened",opened);t.putLong("tick",conflict.tick());
        t.putInt("rounds",rounds);t.putBoolean("observed",observed);
        t.putInt("holder",holder);t.putInt("owner",owner);
        var army=new ListTag();
        for(int i=0;i<count;i++){
            var row=new CompoundTag();
            row.putFloat("hp",life[i]);row.putInt("spent",used[i]);
            if(feet[i]!=null){
                var at=feet[i];
                row.putDouble("x",at.x);row.putDouble("y",at.y);row.putDouble("z",at.z);
            }
            if(bars[i]!=null)row.putLongArray("effort",bars[i].clone());
            army.add(row);
        }
        t.put("army",army);
        var roll=new ListTag();
        volunteers.forEach((player,side)->{
            var entry=new CompoundTag();entry.putUUID("player",player);entry.putInt("side",side);
            roll.add(entry);
        });
        t.put("volunteers",roll);
        return t;
    }
    private static void require(boolean ok){if(!ok)throw new IllegalArgumentException("invalid Sandford battle");}
    private void restore(CompoundTag t){
        var phase=Phase.valueOf(t.getString("phase"));
        if(t.contains("campaign"))history=SandCampaign.read(t.getCompound("campaign"));
        if(phase==Phase.PEACE)return;
        var id=t.getUUID("world");long start=t.getLong("opened");
        require(valid(id)&&start>=0&&start<Long.MAX_VALUE-CYCLE);
        open(id,start);
        if(phase!=Phase.STANDOFF)declare();
        rounds=t.getInt("rounds");
        observed=t.getBoolean("observed");
        require(rounds>=0&&rounds<=ROUNDS&&(phase!=Phase.WAR||rounds<ROUNDS)&&
                (phase!=Phase.STANDOFF||rounds==0)&&(!observed||phase==Phase.WAR));
        var army=t.getList("army",Tag.TAG_COMPOUND);
        require(army.size()==count);
        for(int i=0;i<count;i++){
            var row=army.getCompound(i);
            float hp=row.getFloat("hp");int shots=row.getInt("spent");
            require(Float.isFinite(hp)&&hp>=0&&hp<=20&&shots>=0&&shots<=(bow(i)?EscortLedger.QUIVER:0)&&
                    (phase!=Phase.STANDOFF||hp==20&&shots==0));
            life[i]=hp;used[i]=shots;
            if(row.contains("effort")){
                require(hp>0);
                bars[i]=RoadReserve.restoreGate(groups[i/6],i%6,row.getLongArray("effort")).save();
                require(bars[i][4]==0||shots>0);
            }
            if(row.contains("x")){
                var pos=new Vec3(row.getDouble("x"),row.getDouble("y"),row.getDouble("z"));
                require(bars[i]!=null&&deployment(i,pos));
                feet[i]=pos;
            }
        }
        if(phase==Phase.TRUCE){
            long end=t.getLong("tick");
            int held=t.getInt("holder");
            require(end>=opened+MUSTER&&end<=opened+MUSTER+BATTLE&&held>=0&&held<=2&&
                    rounds==(end-opened-MUSTER)/PERIOD);
            if(t.contains("pact")){
                var terms=SandPact.read(t.getCompound("pact"));
                require(!t.contains("dressing")&&talkable(terms.broker(),end)&&
                        terms.accepts(this,terms.broker(),3-terms.first(),end));
                settle(terms,end);
            }else{
                require(defeated()||end==opened+MUSTER+BATTLE);
                close(end,held);
            }
        }
        if(!agreed())for(Tag item:t.getList("volunteers",Tag.TAG_COMPOUND)){
            var entry=(CompoundTag)item;
            var player=entry.getUUID("player");int side=entry.getInt("side");
            require(valid(player)&&side>=-2&&side<=2&&side!=0&&volunteers.putIfAbsent(player,side)==null);
        }
        if(t.contains("dressing")){
            var row=t.getCompound("dressing");
            var d=new Dressing(row.getUUID("batch"),row.getUUID("helper"),row.getInt("patient"),
                    row.getLong("at"),row.getFloat("before"),row.getFloat("after"),row.getBoolean("wool"));
            // The soldier may have taken another hit or died after treatment.
            require(batch.equals(d.batch)&&valid(d.helper)&&inCompany(d.patient)&&d.before>0&&d.before<d.after&&
                    d.after<=20&&life[d.patient]<=d.after&&d.at>=opened+MUSTER&&d.at<opened+MUSTER+BATTLE&&
                    (phase==Phase.WAR&&sideOf(d.helper)==side(d.patient)&&d.at<=signalThrough()||
                            phase==Phase.TRUCE&&d.at<=tick()));
            dressing=d;
        }
    }
    static SandFront read(CompoundTag t){
        var f=new SandFront();
        try{
            f.restore(t);f.reserve.restore(t);f.supply.restore(t);
            // Validate original actions against the original roll before
            // retiring the transferred volunteer from local command.
            if(t.contains("inWest")){
                var who=t.getUUID("inWest");
                require(f.phase()==Phase.WAR&&f.sideOf(who)>0);
                f.inWest=who;
            }
            require(t.equals(f.save(new CompoundTag())));
            return f;
        }catch(RuntimeException invalid){
            var broken=new SandFront();
            broken.damaged=t==null?new CompoundTag():t.copy();
            return broken;
        }
    }
    @Override public void save(java.io.File file){if(!locked())super.save(file);}
}
