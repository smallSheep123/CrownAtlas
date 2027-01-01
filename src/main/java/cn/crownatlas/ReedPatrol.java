package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** One issue at a time at this single-player checkpoint. The two posted
 * rations travel with the soldiers. No charge, private hire or gate casualty. */
final class ReedPatrol extends SavedData {
    private static final String KEY="crownatlas_reed_patrol";
    static final int REAR=1,RUNNER=2,BANDIT=3;
    // The courier is never a third fighter. ABSENT preserves an existing
    // patrol from a save in which the roadside encounter did not exist.
    enum Rescue { ABSENT, WAITING, SEEN, ESCORT, SAFE, LOST, PASSED }
    enum State { NONE, OUT, HOME, ENDED, BLOCKED }
    record View(State state,int wounded,int dead) {
        int living(){return 2-dead;}
        void write(FriendlyByteBuf b){b.writeEnum(state).writeByte(wounded).writeByte(dead);}
        static View read(FriendlyByteBuf b){return new View(b.readEnum(State.class),b.readUnsignedByte(),b.readUnsignedByte());}
    }
    static final View NONE=new View(State.NONE,0,0);
    private static final int[] SLOTS={0,1,BANDIT};
    private final float[] hp=new float[4];
    private final Vec3[] feet=new Vec3[4];
    private final long[][] effort=new long[4][];
    private UUID batch,owner,run;
    private int side;
    private int shots=-1; // -1 is the original two swords, including old saves.
    private int supplied; // paid arrows, never a reset of shot receipts
    static final int EXTRA=4;
    private State state=State.NONE;
    private Rescue rescue=Rescue.ABSENT;
    private boolean west;
    private ReedOrder order;
    private boolean advancing;
    private CompoundTag damaged;
    final ReedPatrolMarch march=new ReedPatrolMarch(this);

    static ReedPatrol get(ServerLevel l){
        return l.getDataStorage().computeIfAbsent(ReedPatrol::read,()->{
            var file=l.getServer().getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY+".dat");
            return Files.notExists(file,LinkOption.NOFOLLOW_LINKS)?new ReedPatrol():read(new CompoundTag());
        },KEY);
    }
    UUID owner(){return owner;}
    UUID run(){return run;}
    UUID batch(){return batch;}
    int side(){return side;}
    boolean locked(){return damaged!=null;}
    boolean active(){return state==State.OUT;}
    ReedOrder order(){return order;}
    boolean advancing(){return advancing;}
    Rescue rescue(){return rescue;}
    boolean helping(){return rescue==Rescue.ESCORT;}
    boolean west(){return west;}
    float hp(int i){return hp[i];}
    Vec3 feet(int i){return feet[i];}
    boolean bow(int slot){return slot==REAR&&shots>=0;}
    int spent(){return shots;}
    int supplied(){return supplied;}
    int arrows(){return shots<0?0:EscortLedger.QUIVER+supplied-shots;}
    static boolean validQuiver(int spent,int given){
        return given>=0&&given<=EXTRA&&spent>=given&&spent<=EscortLedger.QUIVER+given;
    }
    int needs(int stack){
        return !active()||!bow(REAR)||hp[REAR]<=0||stack<=0?0:
                Math.min(stack,Math.min(EXTRA-supplied,shots-supplied));
    }
    boolean replenish(UUID id,UUID who,int i,int spent,int given,int count){
        if(!active()||!run.equals(id)||!owner.equals(who)||!bow(i)||spent!=shots||given!=supplied||
                count<=0||needs(count)!=count)return false;
        supplied+=count;setDirty();return true;
    }
    RoadReserve reserve(int i){
        return bow(i)?RoadReserve.restorePatrolBow(run,effort[i]):RoadReserve.restore(run,i,effort[i]);
    }
    // Reserve one extra interval behind the shield. A rescued courier
    // follows the last survivor and never stands in the archer's place.
    int rank(int slot){
        if(slot==0)return 0;
        int lead=hp[0]>0?1:0;
        if(hp[REAR]<=0)return lead;
        return lead+(bow(REAR)?1:0)+(slot==RUNNER?1:0);
    }
    boolean shot(UUID id,int slot,int count){
        if(!active()||!run.equals(id)||!bow(slot)||hp[slot]<=0||count!=shots+1||arrows()<=0)return false;
        shots=count;setDirty();return true;
    }
    static UUID identity(UUID battle,UUID who,int side){
        return UUID.nameUUIDFromBytes(("crownatlas/reed/patrol/"+battle+"/"+who+"/"+side).getBytes(StandardCharsets.UTF_8));
    }
    private static boolean slot(int i){return i==0||i==1||i==BANDIT;}
    private static boolean local(Vec3 p){
        return RoadFooting.finite(p)&&p.x>=915&&p.x<=1150&&p.z>=-5&&p.z<=120&&p.y>=35&&p.y<=135;
    }
    View view(UUID current,UUID who,int banner){
        if(available(current))return NONE;
        if(locked()||state==State.NONE||banner!=side||!owner.equals(who)||!batch.equals(current))
            return new View(State.BLOCKED,0,0);
        int fallen=0,hurt=0;
        for(int i=0;i<2;i++)if(hp[i]==0)fallen++;else if(hp[i]<RoadFighter.HEALTH)hurt++;
        return new View(state,hurt,fallen);
    }
    boolean available(UUID battle){
        return !locked()&&!active()&&Freight.carrier(battle)&&!battle.equals(batch);
    }
    boolean issue(ReedFront front,UUID who,int banner,UUID battle,UUID first,UUID second,Vec3 a,Vec3 b){
        return issue(front,who,banner,battle,first,second,a,b,false);
    }
    boolean issue(ReedFront front,UUID who,int banner,UUID battle,UUID first,UUID second,Vec3 a,Vec3 b,boolean withBow){
        if(!available(battle)||front==null||!front.mayPatrol(who,battle,banner,first,second)||
                !local(a)||!local(b)||!FreeMarchTrail.apart(a,b))return false;
        owner=who;side=banner;batch=battle;run=identity(batch,owner,side);state=State.OUT;
        rescue=Rescue.WAITING;west=false;feet[RUNNER]=null;order=null;advancing=false;shots=withBow?0:-1;supplied=0;
        for(int i:SLOTS){
            hp[i]=RoadFighter.HEALTH;feet[i]=i==0?a:i==1?b:null;
            effort[i]=new RoadReserve(run,i).save();
        }
        setDirty();return true;
    }
    boolean inService(ReedFront front){
        if(!active()||front.locked()||front.phase()!=Phase.TRUCE||!batch.equals(front.batch()))return false;
        var s=front.service(owner,side);
        return s.rank()==ReedService.Rank.CAPTAIN&&s.banner()==side&&s.mayBack()&&!s.muster().held();
    }
    // Explicit hold or explicit recall, never a toggle. Duplicate packets
    // cannot move an existing watch or reissue the same two footmen.
    boolean direct(ReedFront front,UUID id,UUID who,int slot,ReedOrder next){
        if(front==null||!inService(front)||!run.equals(id)||!owner.equals(who)||
                slot<0||slot>1||hp[slot]<=0||(order==null)==(next==null))return false;
        if(next!=null&&next.screen()&&(slot!=REAR||!ReedScreen.available(this)))return false;
        order=next;advancing=false;setDirty();return true;
    }
    boolean advance(ReedFront front,UUID id,UUID who,int slot,ReedOrder destination){
        if(!ReedAdvance.ready(this)||!ReedAdvance.destination(destination)||
                !direct(front,id,who,slot,destination))return false;
        advancing=true;return true;
    }
    boolean post(UUID id){
        if(!advancing||!run.equals(id)||!ReedAdvance.formed(order,feet[0],feet[REAR]))return false;
        advancing=false;setDirty();return true;
    }
    // Only the scene that currently owns the body can call this. Never
    // recreate a casualty or heal from a stale pre-unload snapshot.
    boolean remember(UUID id,int slot,Vec3 at,float health,RoadReserve bar){
        if(!active()||!run.equals(id)||!slot(slot)||hp[slot]<=0||!(health>=0&&health<=hp[slot])||bar==null)return false;
        var next=bar.save();
        var point=local(at)?at:feet[slot];
        if(point==null||health==hp[slot]&&point.equals(feet[slot])&&Arrays.equals(effort[slot],next))return false;
        hp[slot]=health;feet[slot]=point;effort[slot]=next;
        if(advancing&&(hp[0]<=4||hp[1]<=4)){advancing=false;order=null;}
        if(hp[0]+hp[1]==0)order=null;
        setDirty();return true;
    }
    boolean track(UUID id,Vec3 point){
        if(!active()||!run.equals(id)||rescue==Rescue.ABSENT||!local(point)||point.equals(feet[RUNNER]))return false;
        feet[RUNNER]=point;setDirty();return true;
    }
    boolean notice(UUID id){
        if(!active()||!run.equals(id)||rescue!=Rescue.WAITING||feet[RUNNER]==null||hp[BANDIT]<=0)return false;
        rescue=Rescue.SEEN;setDirty();return true;
    }
    boolean help(UUID id,UUID who,Vec3 at){
        if(!active()||!run.equals(id)||!owner.equals(who)||hp[BANDIT]!=0||hp[0]+hp[1]<=0||
                rescue!=Rescue.WAITING&&rescue!=Rescue.SEEN||feet[RUNNER]==null||!local(at)||
                at.distanceToSqr(feet[RUNNER])>3.25*3.25)return false;
        rescue=Rescue.ESCORT;setDirty();return true;
    }
    boolean extract(ReedExit.Offer visit,UUID who,UUID courier,int body,Vec3 pos,long now){
        if(visit==null||!visit.matches(this,who,courier,body,pos,now))return false;
        rescue=Rescue.ESCORT;west=true;setDirty();return true;
    }
    boolean end(UUID id,boolean returned){return end(id,returned,false);}
    boolean end(UUID id,boolean returned,boolean escorted){
        if(!active()||!run.equals(id))return false;
        state=returned&&(hp[0]>0||hp[1]>0)?State.HOME:State.ENDED;
        order=null;advancing=false;
        if(helping())rescue=escorted&&state==State.HOME&&ReedPatrolMarch.arrived(feet[RUNNER])?Rescue.SAFE:Rescue.LOST;
        else if(rescue!=Rescue.ABSENT)rescue=Rescue.PASSED;
        setDirty();return true;
    }
    @Override public CompoundTag save(CompoundTag t){
        if(locked())return damaged.copy();
        if(state==State.NONE)return t;
        t.putInt("v",1);t.putUUID("batch",batch);t.putUUID("captain",owner);
        t.putInt("side",side);t.putString("state",state.name());
        if(order!=null)t.put("watch",order.write());
        if(advancing)t.putBoolean("advance",true);
        if(shots>=0)t.putInt("bowShots",shots);
        if(supplied>0)t.putInt("bowSupply",supplied);
        if(rescue!=Rescue.ABSENT){
            var row=new CompoundTag();
            row.putString("state",rescue.name());
            if(west)row.putBoolean("west",true);
            var pos=feet[RUNNER];
            if(pos!=null){row.putDouble("x",pos.x);row.putDouble("y",pos.y);row.putDouble("z",pos.z);}
            t.put("runner",row);
        }
        for(int i:SLOTS){
            var row=new CompoundTag();
            row.putFloat("hp",hp[i]);row.putLongArray("effort",effort[i].clone());
            var pos=feet[i];
            if(pos!=null){
                row.putDouble("x",pos.x);row.putDouble("y",pos.y);row.putDouble("z",pos.z);
            }
            t.put("slot"+i,row);
        }
        return t;
    }
    private static void require(boolean ok){if(!ok)throw new IllegalArgumentException("invalid patrol");}
    static ReedPatrol read(CompoundTag t){
        try{
            var p=new ReedPatrol();
            p.owner=t.getUUID("captain");p.batch=t.getUUID("batch");p.side=t.getInt("side");
            p.state=State.valueOf(t.getString("state"));
            require(Freight.carrier(p.owner)&&Freight.carrier(p.batch)&&(p.side==1||p.side==2)&&
                    (p.active()||p.state==State.HOME||p.state==State.ENDED));
            p.run=identity(p.batch,p.owner,p.side);
            if(t.contains("bowShots")){
                p.shots=t.getInt("bowShots");
                p.supplied=t.getInt("bowSupply");
                require(validQuiver(p.shots,p.supplied)&&t.contains("runner"));
            }
            for(int i:SLOTS){
                var row=t.getCompound("slot"+i);
                p.hp[i]=row.getFloat("hp");
                require(p.hp[i]>=0&&p.hp[i]<=RoadFighter.HEALTH);
                p.effort[i]=row.getLongArray("effort");
                p.effort[i]=p.reserve(i).save();
                if(p.bow(i))require(p.shots>0||p.effort[i][4]==0);
                if(row.contains("x")){
                    p.feet[i]=new Vec3(row.getDouble("x"),row.getDouble("y"),row.getDouble("z"));
                    require(local(p.feet[i]));
                }else require(i==BANDIT&&p.hp[i]==RoadFighter.HEALTH);
            }
            require(p.state!=State.HOME||p.hp[0]>0||p.hp[1]>0);
            if(t.contains("watch")){
                require(p.active()&&p.hp[0]+p.hp[1]>0);
                p.order=ReedOrder.read(t.getCompound("watch"));
                // Depleted arrows and a fallen member are valid after the order was given.
                require(!p.order.screen()||p.bow(REAR));
            }
            if(t.contains("runner")){
                var row=t.getCompound("runner");
                p.rescue=Rescue.valueOf(row.getString("state"));
                p.west=row.getBoolean("west");
                if(row.contains("x")){
                    p.feet[RUNNER]=new Vec3(row.getDouble("x"),row.getDouble("y"),row.getDouble("z"));
                    require(local(p.feet[RUNNER]));
                }else require(p.rescue==Rescue.WAITING||p.rescue==Rescue.PASSED);
                require(switch(p.rescue){
                    case WAITING,SEEN -> p.active()&&!p.west;
                    case ESCORT -> p.active()&&(p.west||p.hp[BANDIT]==0);
                    case SAFE -> p.state==State.HOME&&(p.west||p.hp[BANDIT]==0)&&ReedPatrolMarch.arrived(p.feet[RUNNER]);
                    case LOST -> !p.active()&&(p.west||p.hp[BANDIT]==0);
                    case PASSED -> !p.active()&&!p.west;
                    default -> false;
                });
                require(!p.west||p.feet[BANDIT]!=null);
            }
            if(t.contains("advance")){
                require(!p.bow(REAR)&&p.hp[0]>4&&p.hp[REAR]>4&&ReedAdvance.destination(p.order)&&
                        p.rescue!=Rescue.ABSENT);
                p.advancing=true;
            }
            require(t.equals(p.save(new CompoundTag())));
            return p;
        }catch(RuntimeException ex){
            var blocked=new ReedPatrol();
            blocked.damaged=t==null?new CompoundTag():t.copy();
            return blocked;
        }
    }
}
