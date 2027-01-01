package cn.crownatlas;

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

/** The east toll gate has one clock and one roster. Scene bodies only report
 * losses. There is no prize, personal contract or second combat ledger. */
final class ReedFront extends SavedData {
    private static final String KEY="crownatlas_reed_front";
    static final int MUSTER=3000,BATTLE=1100,REST=48000;
    private static final int PERIOD=100,ROUNDS=(BATTLE-1)/PERIOD,CYCLE=MUSTER+BATTLE+REST;
    // The original two files and optional bowmen always keep the same slots.
    private static final int[] SLOTS={0,1,3,5};
    private static final int[] REINFORCED={0,1,3,5,2,4};
    private final int[] spent=new int[6];
    private UUID caller,commander;
    private final float[] life=new float[ReedField.LIMIT];
    private final Vec3[] feet=new Vec3[ReedField.LIMIT];
    private final long[][] reserve=new long[ReedField.LIMIT][];
    private int nextField=ReedMuster.EVERY;
    // Temporary entities are owned by this level, never by a process-wide map.
    final ReedGate scene=new ReedGate(this);
    // Negative = stood down. A volunteer may return to the same banner only.
    private final Map<UUID,Integer> volunteers=new TreeMap<>();
    // The roster and the resolved battle share one SavedData write. Do not
    // create an entry for a spectator, a donor or a temporary volunteer.
    private final Map<UUID,ReedService> rolls=new TreeMap<>();
    private UUID world,batch;
    private Conflict conflict;
    private long opened;
    private int owner=1,attacker=2,rounds,held,supplied;
    private boolean observed;
    private CompoundTag damaged;

    static ReedFront get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(ReedFront::read,()->{
            var root=level.getServer().getWorldPath(LevelResource.ROOT);
            var file=DimensionType.getStorageFolder(level.dimension(),root).resolve("data").resolve(KEY+".dat");
            // The loader can return null for an unreadable existing file.
            return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?new ReedFront():read(new CompoundTag());
        },KEY);
    }
    boolean locked(){return damaged!=null;}
    Phase phase(){return conflict==null?Phase.PEACE:conflict.phase();}
    int owner(){return owner;}
    int attacker(){return attacker;}
    UUID batch(){return batch;}
    static int side(int slot){return switch(slot){case 0,1->1;case 3,5->2;default->0;};}
    static boolean bowSlot(int slot){return slot==2||slot==4;}
    static int formationSide(int slot){
        return slot==2?1:slot==4?2:ReedField.reserve(slot)?ReedField.side(slot):side(slot);
    }
    boolean bows(){return caller!=null;}
    boolean field(){return nextField==0;}
    int nextField(){return nextField;}
    private int[] roster(){
        if(field())return bows()?ReedField.ALL:ReedField.FOOT;
        return bows()?REINFORCED:SLOTS;
    }
    private int ranks(){return (field()?6:2)+(bows()?1:0);}
    boolean committed(int slot,long now){
        return phase()==Phase.WAR&&now>=opened+MUSTER+ReedField.delay(slot);
    }
    float hp(int slot){return formationSide(slot)==0?0:life[slot];}
    int spent(int slot){return bows()&&bowSlot(slot)?spent[slot]:0;}
    int arrows(int side){
        int slot=side==1?2:4;
        return bows()&&life[slot]>0?EscortLedger.QUIVER-spent[slot]:0;
    }
    boolean canCall(UUID who,UUID id,int side,long now){
        if(locked()||bows()||phase()!=Phase.STANDOFF||!batch.equals(id)||now<opened||now>=opened+MUSTER||
                !mayBack(who,side)||sideOf(who)!=side)return false;
        var s=rolls.get(who);
        return s!=null&&!s.muster().held()&&s.rank().regular()&&s.banner()==side;
    }
    boolean callBows(UUID who,UUID id,int side,long now){
        if(!canCall(who,id,side,now))return false;
        reinforce(who);setDirty();return true;
    }
    private void reinforce(UUID who){
        // The first combat event has not happened yet. Replay the same
        // dispute with two more places, never reset its clock, levy or roll.
        caller=who;
        life[2]=life[4]=20;
        conflict=Conflict.peace(conflict.key(),opened,REST,ranks(),ranks());
        transition(opened,Conflict.Signal.DISPUTE);
    }
    boolean shot(UUID id,int slot,int count){
        if(locked()||!bows()||phase()!=Phase.WAR||!batch.equals(id)||!bowSlot(slot)||hp(slot)<=0||
                count!=spent[slot]+1||count>EscortLedger.QUIVER)return false;
        spent[slot]=count;setDirty();return true;
    }
    long remaining(long now){
        if(conflict==null)return 0;
        long end=switch(phase()){
            case STANDOFF->opened+MUSTER;
            case WAR->opened+MUSTER+BATTLE;
            case TRUCE->conflict.truceUntil();
            default->0;
        };
        long anchor=phase()==Phase.WAR?conflict.tick()+(long)rounds*PERIOD:conflict.tick();
        return Math.max(0,end-Math.max(now,anchor));
    }
    int allegiance(UUID who){return who==null?0:volunteers.getOrDefault(who,0);}
    record Service(int banner,ReedService.Rank rank,int merit,boolean pending,boolean won,
                   boolean mayBack,boolean mayEnlist,boolean mayRetire,boolean mayPromote,ReedMuster.View muster,
                   boolean mayCommission,int orderSide){}
    ReedMuster.View muster(UUID who){
        var s=who==null?null:rolls.get(who);
        return s==null?ReedMuster.NONE:s.muster();
    }
    private boolean changed(boolean success){
        if(success)setDirty();
        return success;
    }
    boolean summon(UUID who,UUID id,int side,long now){
        var s=rolls.get(who);
        return !locked()&&phase()==Phase.STANDOFF&&batch.equals(id)&&s!=null&&s.serving()&&s.banner()==side&&
                s.duty!=null&&allegiance(who)==0&&changed(s.duty.deliver(batch,opened,now));
    }
    void observeDuty(UUID who,long now,boolean able){
        var s=rolls.get(who);
        if(!locked()&&s!=null&&s.duty!=null)changed(s.duty.observe(now,able));
    }
    boolean closeExcused(UUID who,UUID id,int side,long now){
        if(!mayBack(who,side)||phase()!=Phase.STANDOFF||!batch.equals(id)||sideOf(who)!=0||
                now<opened||remaining(now)==0)return false;
        var s=rolls.get(who);
        return s!=null&&s.serving()&&s.banner()==side&&s.duty!=null&&changed(s.duty.closeOptional(id,now));
    }
    boolean reply(UUID who,UUID id,int side,long now,ReedGateDesk.Action action){
        if(!mayBack(who,side)||!batch.equals(id)||now<opened)return false;
        var s=rolls.get(who);
        if(s==null||!s.serving()||s.banner()!=side)return false;
        if(action==ReedGateDesk.Action.SIGN){
            if(phase()==Phase.WAR||!s.sign())return false;
            alignNew(s);setDirty();return true;
        }
        if(s.duty==null)return false;
        if(action==ReedGateDesk.Action.REVIEW)return changed(s.duty.review());
        if(phase()!=Phase.STANDOFF)return false;
        return changed(switch(action){
            case REPORT->s.duty.report(side,batch,opened,now);
            case DECLINE->sideOf(who)==0&&s.duty.decline(batch,opened,now);
            default->false;
        });
    }
    boolean mayBack(UUID who,int banner){
        if(locked()||batch==null||!Freight.carrier(who)||banner<1||banner>2)return false;
        var s=rolls.get(who);
        return s==null||s.mayBack(batch,banner);
    }
    /** The old banner honours a veteran's victories after retirement. Do
     * not exchange enemy victories, unreviewed suspension or a pending hit. */
    Map<UUID,Integer> payroll(UUID who,int side){
        if(!mayBack(who,side)||phase()==Phase.WAR)return Map.of();
        var s=rolls.get(who);
        return s!=null&&s.banner()==side&&!s.muster().held()&&
                (allegiance(who)==0||Math.abs(allegiance(who))==side)?s.history():Map.of();
    }
    Service service(UUID who,int side){
        var s=rolls.get(who);
        boolean support=mayBack(who,side);
        boolean serving=s!=null&&s.serving();
        boolean register=support&&!serving&&phase()!=Phase.WAR&&
                (allegiance(who)==0||Math.abs(allegiance(who))==side);
        return new Service(s==null?0:s.banner(),s==null?ReedService.Rank.CIVILIAN:s.rank(),
                s==null?0:s.merit(),s!=null&&s.pending()!=null,s!=null&&s.won(batch),
                support,register,support&&serving&&phase()==Phase.TRUCE,
                support&&serving&&phase()!=Phase.WAR&&s.canPromote(),muster(who),
                support&&serving&&phase()!=Phase.WAR&&s.canCommission(),orderSide());
    }
    private void alignNew(ReedService s){
        // Signing at a current assembly never creates a retroactive duty.
        s.duty.align(field()?ReedMuster.EVERY:nextField);
    }
    boolean enlist(UUID who,int side){
        if(!service(who,side).mayEnlist())return false;
        var s=rolls.get(who);
        if(s==null)s=ReedService.civilian(who);
        if(!s.enlist(batch,side,allegiance(who),phase()==Phase.WAR))return false;
        alignNew(s);
        rolls.put(who,s);setDirty();return true;
    }
    boolean retire(UUID who,int side){
        if(!service(who,side).mayRetire()||!rolls.get(who).retire(batch,side,phase()==Phase.TRUCE))return false;
        setDirty();return true;
    }
    boolean promote(UUID who,int side){
        if(!service(who,side).mayPromote()||!rolls.get(who).promote(side))return false;
        setDirty();return true;
    }
    boolean commission(UUID who,int side){
        return service(who,side).mayCommission()&&changed(rolls.get(who).commission(side));
    }
    boolean mayPatrol(UUID who,UUID id,int side,UUID first,UUID second){
        if(phase()!=Phase.TRUCE||!mayBack(who,side)||!batch.equals(id))return false;
        var s=rolls.get(who);
        return s!=null&&s.directs(side,first,second);
    }
    int orderSide(){return commander==null?0:rolls.get(commander).banner();}
    boolean mayOrder(UUID who,UUID id,int side,long now){
        if(commander!=null||phase()!=Phase.STANDOFF||!batch.equals(id)||!mayBack(who,side)||
                now<opened||remaining(now)<ReedCommand.DRESS||sideOf(who)!=side)return false;
        var s=rolls.get(who);
        return s!=null&&s.rank()==ReedService.Rank.CAPTAIN&&s.banner()==side&&!s.muster().held();
    }
    boolean massWest(UUID who,UUID id,int side,long now,UUID west,UUID east){
        if(!mayOrder(who,id,side,now)||!rolls.get(who).directs(side,west,east))return false;
        commander=who;
        setDirty();
        return true;
    }
    // Time and casualties belong to the current battle, not to a fresh
    // entity. Reloading cannot grant a second opening attack.
    int priority(int slot,long now){
        if(commander==null||phase()!=Phase.WAR||side(slot)!=orderSide()||
                now<opened+MUSTER||now>=opened+MUSTER+ReedCommand.OPENING)return -1;
        int side=side(slot),target=ReedCommand.west(3-side);
        return hp(ReedCommand.west(side))>0&&hp(ReedCommand.east(side))>0&&hp(target)>0?target:-1;
    }
    boolean witness(UUID who,UUID id,int slot,float before,float after){
        var s=rolls.get(who);
        if(locked()||s==null||phase()!=Phase.WAR||!batch.equals(id)||!opposing(id,slot,who)||
                !s.witness(who,id,sideOf(who),formationSide(slot),before,after))return false;
        setDirty();return true;
    }
    int sideOf(UUID who){return Math.max(0,allegiance(who));}
    int supplied(){return supplied;}
    /** A paid, server-side pledge can be presented again after a reload. It
     * never moves silver here or refreshes a living soldier's hit points. */
    boolean supply(UUID id,int side){
        if(locked()||phase()!=Phase.STANDOFF||!batch.equals(id)||supplied!=0||side<1||side>2)return false;
        supplied=side;setDirty();return true;
    }
    float incoming(int slot,float damage){
        return supplied!=0&&formationSide(slot)==supplied?damage*.75f:damage;
    }
    boolean opposing(UUID id,int first,int other){
        return !locked()&&phase()==Phase.WAR&&batch.equals(id)&&hp(first)>0&&hp(other)>0&&formationSide(first)!=formationSide(other);
    }
    boolean opposing(UUID id,int slot,UUID player){
        int banner=sideOf(player);
        return !locked()&&phase()==Phase.WAR&&batch.equals(id)&&hp(slot)>0&&banner!=0&&banner!=formationSide(slot);
    }
    Vec3 last(int slot){return hp(slot)>0?feet[slot]:null;}
    RoadReserve effort(int slot){
        return hp(slot)>0&&reserve[slot]!=null?RoadReserve.restoreGate(batch,slot,reserve[slot]):null;
    }
    /** Checkpoint the same fighters that fought locally. A disconnected
     * witness or an unloaded chunk is never evidence of a casualty. */
    void remember(UUID id,int slot,Vec3 at,RoadReserve bar){
        if(locked()||batch==null||!batch.equals(id)||hp(slot)<=0||
                phase()!=Phase.WAR&&!(field()&&phase()==Phase.STANDOFF)||
                bar==null||!ReedGate.inside(at))return;
        var saved=bar.save();
        if(at.equals(feet[slot])&&Arrays.equals(saved,reserve[slot]))return;
        feet[slot]=at;reserve[slot]=saved;setDirty();
    }
    private void health(int slot,float hp){
        life[slot]=hp;
        if(hp<=0){feet[slot]=null;reserve[slot]=null;}
    }
    boolean join(UUID who,int side){
        if(!mayBack(who,side)||
                phase()!=Phase.STANDOFF&&phase()!=Phase.WAR)return false;
        int old=volunteers.getOrDefault(who,0);
        if(old!=0&&old!=-side)return false;
        // Joining is independent of reporting. A soldier who actually
        // volunteers before the deadline cannot be penalised for a refusal.
        if(muster(who).active())rolls.get(who).duty.excuse();
        volunteers.put(who,side);setDirty();return true;
    }
    boolean withdraw(UUID who){
        int side=sideOf(who);
        if(locked()||side==0)return false;
        volunteers.put(who,-side);
        var s=rolls.get(who);
        if(s!=null)s.withdraw(batch);
        setDirty();return true;
    }
    boolean wound(UUID id,int slot,float health){
        return id!=null&&id.equals(batch)&&wound(slot,health);
    }
    boolean wound(int slot,float health){
        if(locked()||phase()!=Phase.WAR||hp(slot)<=0||!Float.isFinite(health)||
                health<0||health>=life[slot])return false;
        health(slot,health);
        if(rounds<ROUNDS)observed=true;
        setDirty();return true;
    }

    private void transition(long at,Conflict.Action action){
        var e=new Conflict.Event(conflict.key(),conflict.lastEvent()+1,conflict.version(),at,at+1,action);
        conflict=conflict.propose(e,at).orElseThrow().after();
    }
    static UUID battleId(UUID world,long at){
        return UUID.nameUUIDFromBytes((world+"/reed/"+at).getBytes(StandardCharsets.UTF_8));
    }
    private void open(long at,int defender,int next){
        opened=at;owner=defender;attacker=3-defender;nextField=next;
        rounds=held=supplied=0;observed=false;
        caller=commander=null;Arrays.fill(life,0);Arrays.fill(spent,0);
        Arrays.fill(feet,null);Arrays.fill(reserve,null);
        volunteers.clear();
        for(int slot:roster())life[slot]=20;
        batch=battleId(world,at);
        var key=new Conflict.Key(world.toString(),batch.toString(),"red_ridge","green_bay","reed_east_gate");
        conflict=Conflict.peace(key,at,REST,ranks(),ranks());
        transition(at,Conflict.Signal.DISPUTE);
    }
    private void declare(){transition(opened+MUSTER,new Conflict.Declare(true,true,true));}
    private int alive(int[] files){
        int count=0;
        for(int i:files)if(life[i]>0)count++;
        return count;
    }
    private float strength(int[] files){
        float total=0;
        for(int i:files)total+=life[i];
        return total;
    }
    private int first(int[] files){
        for(int i:files)if(life[i]>0)return i;
        throw new IllegalStateException("empty line");
    }
    int red(){return alive(ReedField.RED);}
    int bay(){return alive(ReedField.BAY);}
    // A tie keeps the incumbent in control but supplies no victory to report.
    private boolean decisive(){
        return phase()==Phase.TRUCE&&(held!=0||strength(ReedField.RED)!=strength(ReedField.BAY));
    }
    ReedPost.Letter dispatch(UUID who,int side){
        if(!mayBack(who,side)||owner!=side||!decisive()||muster(who).held())return null;
        var v=new ReedPost.View(owner,ranks(),ranks()-red(),ranks()-bay(),ReedPost.FEE);
        return new ReedPost.Letter(world,batch,opened,who,v);
    }
    boolean after(ReedPost.Letter letter){
        return !locked()&&letter.world().equals(world)&&opened>letter.opened();
    }
    boolean recognises(ReedPost.Letter letter){
        if(after(letter))return true;
        var v=letter.view();
        return !locked()&&letter.world().equals(world)&&letter.battle().equals(batch)&&decisive()&&
                v.winner()==owner&&v.ranks()==ranks()&&v.redLoss()==ranks()-red()&&v.bayLoss()==ranks()-bay();
    }
    private boolean defeated(){return red()==0||bay()==0;}
    private float force(int side,int count,int rear){
        float strike=side==attacker?2:1.5f;
        // One arrow per complete unseen exchange. An empty quiver leaves a
        // swordsman, not another ranged attack. Never charge a local volley.
        if(arrows(side)==0)return count*strike;
        spent[rear]++;
        return (count-1)*strike+2.5f;
    }
    private void clash(){
        // Simultaneous attacks by the surviving ranks. The attacking column
        // has the initiative. A casualty cannot strike on later exchanges.
        float left=force(1,red(),2),right=force(2,bay(),4);
        int a=first(ReedField.RED),b=first(ReedField.BAY);
        health(a,Math.max(0,life[a]-incoming(a,right)));
        health(b,Math.max(0,life[b]-incoming(b,left)));
    }
    private void close(long at,int holder){
        int left=red(),right=bay();
        commander=null;
        observed=false;
        Arrays.fill(feet,null);Arrays.fill(reserve,null);
        held=left>0&&right>0?holder:0;
        float a=strength(ReedField.RED),b=strength(ReedField.BAY);
        if(held!=0)owner=held;
        else if(a!=b)owner=a>b?1:2;
        // No survivors or a tie leaves the original owner in place.
        transition(at,new Conflict.Clash(ranks()-left,ranks()-right,true));
        for(var s:rolls.values())s.settle(batch,owner);
        volunteers.clear();
    }
    /** holder is the sole side inside the checkpoint, or 0 for neither / contested.
     * Consume observed rounds even on a quiet local scene. The next remote sample
     * may only spend the unconsumed part of the same battle. */
    boolean step(long now,boolean near,int holder){
        if(locked()||now<0||holder<0||holder>2)return false;
        var before=conflict;
        int cursor=rounds;
        boolean partial=observed;
        if(conflict==null){
            if(now>=Long.MAX_VALUE-CYCLE)return false;
            world=UUID.randomUUID();
            open(now,1,ReedMuster.EVERY);
        }
        while(true){
            if(phase()==Phase.STANDOFF&&now>=opened+MUSTER){
                for(var s:rolls.values())if(s.serving()&&s.duty!=null)s.duty.finish(s.banner(),opened,now);
                declare();
            }
            if(phase()==Phase.WAR){
                long start=opened+MUSTER;
                long elapsed=now-start;
                if(elapsed<(long)rounds*PERIOD)return false;
                int due=(int)Math.min(ROUNDS,elapsed/PERIOD);
                long end=Math.min(now,start+BATTLE);
                // Leaving at tick 99 must not charge a full simulated exchange
                // on tick 100, even if the server restarts between the two.
                if(observed&&rounds<due){rounds++;observed=false;}
                if(near||defeated())rounds=due;
                if(near&&rounds<ROUNDS&&elapsed%PERIOD!=0)observed=true;
                while(rounds<due){
                    rounds++;
                    clash();
                    if(defeated()){end=start+(long)rounds*PERIOD;break;}
                }
                if(defeated()||elapsed>=BATTLE)close(end,near?holder:0);
            }
            if(phase()!=Phase.TRUCE||now<conflict.truceUntil())break;
            long next=conflict.truceUntil();
            // Complete unseen, fully restocked battles alternate defenders.
            // Skip only whole cycles, never this battle's real casualties.
            long skipped=(now-next)/CYCLE;
            long latest=next+skipped*CYCLE;
            if(latest>=Long.MAX_VALUE-CYCLE)break;
            transition(next,Conflict.Signal.REST_FINISHED);
            open(latest,!near&&(skipped&1)!=0?3-owner:owner,ReedField.next(nextField,1+skipped));
            for(var s:rolls.values())if(s.serving()&&s.duty!=null)s.duty.align(nextField);
        }
        if(before==conflict&&cursor==rounds&&partial==observed)return false;
        setDirty();return true;
    }

    @Override public CompoundTag save(CompoundTag t){
        if(locked())return damaged.copy();
        t.putInt("v",field()?5:commander!=null?4:bows()?3:rolls.isEmpty()?1:2);t.putString("phase",phase().name());
        if(conflict==null)return t;
        if(nextField!=ReedMuster.EVERY)t.putInt("nextField",nextField);
        t.putUUID("world",world);t.putUUID("batch",batch);
        t.putLong("opened",opened);t.putLong("tick",conflict.tick());
        t.putInt("owner",owner);t.putInt("attacker",attacker);
        t.putInt("rounds",rounds);t.putInt("held",held);
        if(observed)t.putBoolean("observed",true);
        if(supplied!=0)t.putInt("supplied",supplied);
        if(commander!=null)t.putUUID("commander",commander);
        if(bows()){
            t.putUUID("caller",caller);
            t.putInt("spent2",spent[2]);t.putInt("spent4",spent[4]);
        }
        for(int i:roster()){
            t.putFloat("hp"+i,life[i]);
            var point=feet[i];
            if(point==null)continue;
            var record=new CompoundTag();
            record.putDouble("x",point.x);record.putDouble("y",point.y);record.putDouble("z",point.z);
            record.putLongArray("effort",reserve[i].clone());
            t.put("post"+i,record);
        }
        var roll=new ListTag();
        volunteers.forEach((player,side)->{
            var row=new CompoundTag();row.putUUID("player",player);row.putInt("side",side);roll.add(row);
        });
        t.put("volunteers",roll);
        if(!rolls.isEmpty()){
            var people=new ListTag();
            for(var s:rolls.values())people.add(s.save());
            t.put("service",people);
        }
        return t;
    }
    private static void require(boolean valid){
        if(!valid)throw new IllegalArgumentException("invalid Reed gate history");
    }
    private void restore(CompoundTag t){
        var phase=Phase.valueOf(t.getString("phase"));
        if(phase==Phase.PEACE)return;
        require(t.hasUUID("world")&&t.hasUUID("batch"));
        world=t.getUUID("world");
        int invader=t.getInt("attacker");
        long start=t.getLong("opened");
        require(Freight.carrier(world)&&start>=0&&start<Long.MAX_VALUE-CYCLE&&(invader==1||invader==2));
        // Replay the canonical transitions. The save cannot supply a second
        // truce deadline, stock account or replacement roster.
        // Pre-field histories have no global clock. Do not rewrite the
        // ongoing battle, its live summons or its four/six old bodies.
        int next=t.contains("nextField")?t.getInt("nextField"):ReedMuster.EVERY;
        require(next>=0&&next<=ReedMuster.EVERY);
        open(start,3-invader,next);
        if(t.hasUUID("caller")){
            reinforce(t.getUUID("caller"));
            for(int slot:new int[]{2,4}){
                int used=t.getInt("spent"+slot);
                require(used>=0&&used<=EscortLedger.QUIVER&&(phase!=Phase.STANDOFF||used==0));
                spent[slot]=used;
            }
        }
        supplied=t.getInt("supplied");
        require(supplied>=0&&supplied<=2);
        if(phase!=Phase.STANDOFF){
            declare();
            int n=t.getInt("rounds");
            require(n>=0&&n<=ROUNDS);
            rounds=n;
            observed=t.getBoolean("observed");
            require(!observed||rounds<ROUNDS);
        }
        if(phase!=Phase.STANDOFF||field()){
            for(int i:roster()){
                float h=t.getFloat("hp"+i);
                require(Float.isFinite(h)&&h>=0&&h<=20&&(phase!=Phase.STANDOFF||h==20));
                life[i]=h;
                if(t.contains("post"+i)){
                    var record=t.getCompound("post"+i);
                    var point=new Vec3(record.getDouble("x"),record.getDouble("y"),record.getDouble("z"));
                    require((phase==Phase.WAR||field()&&phase==Phase.STANDOFF)&&h>0&&ReedGate.inside(point));
                    feet[i]=point;
                    reserve[i]=RoadReserve.restoreGate(batch,i,record.getLongArray("effort")).save();
                    require(!bowSlot(i)||reserve[i][4]==0||spent[i]>0);
                }
            }
        }
        if(phase==Phase.TRUCE){
            long end=t.getLong("tick");
            int holder=t.getInt("held");
            require(end>=start+MUSTER&&end<=start+MUSTER+BATTLE&&
                    rounds==Math.min(ROUNDS,(end-start-MUSTER)/PERIOD)&&holder>=0&&holder<=2&&
                    (defeated()||end==start+MUSTER+BATTLE));
            close(end,holder);
        }else for(Tag item:t.getList("volunteers",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)item;
            require(row.hasUUID("player"));
            var who=row.getUUID("player");int side=row.getInt("side");
            require(Freight.carrier(who)&&side>=-2&&side<=2&&side!=0&&volunteers.putIfAbsent(who,side)==null);
        }
        for(Tag item:t.getList("service",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)item;
            require(row.hasUUID("player"));
            var who=row.getUUID("player");
            var s=ReedService.read(who,row);
            require(s.banner()!=0&&rolls.putIfAbsent(who,s)==null);
            require(allegiance(who)==0||s.mayBack(batch,Math.abs(allegiance(who))));
            require(s.pending()==null||phase==Phase.WAR&&batch.equals(s.pending())&&sideOf(who)==s.banner());
            require(s.validFor(batch,phase==Phase.TRUCE,owner));
            require(s.duty==null||s.duty.validFor(batch,phase,opened));
            require(!s.muster().active()||allegiance(who)<=0);
        }
        if(bows()){
            var s=rolls.get(caller);
            require(s!=null&&s.couldHaveCalled(batch)&&
                    (phase==Phase.TRUCE||Math.abs(allegiance(caller))==s.banner()));
        }
        if(t.hasUUID("commander")){
            commander=t.getUUID("commander");
            var s=rolls.get(commander);
            require((phase==Phase.STANDOFF||phase==Phase.WAR)&&s!=null&&
                    s.rank()==ReedService.Rank.CAPTAIN&&!s.muster().held()&&
                    Math.abs(allegiance(commander))==s.banner());
        }
    }
    static ReedFront read(CompoundTag t){
        var data=new ReedFront();
        try{
            data.restore(t);
            require(t.equals(data.save(new CompoundTag())));
            return data;
        }catch(RuntimeException invalid){
            var broken=new ReedFront();
            broken.damaged=t==null?new CompoundTag():t.copy();
            return broken;
        }
    }
}
