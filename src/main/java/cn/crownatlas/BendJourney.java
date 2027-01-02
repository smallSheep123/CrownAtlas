package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One small public pack train per shift. No cargo, wages, troop or
 * victory records are borrowed from a player or an army. */
final class BendJourney extends SavedData {
    enum Result { RUNNING,SAFE,WIN,LOSS,HOLD }
    static final String KEY="crownatlas_goldvale_bend";
    static final int SIZE=5,PACK=2,PERIOD=6000,DEPART=3530,FORK=3663;
    static final int CONTACT=3761,CLEAR=3970,LIMIT=4520;
    private final UUID world;
    private UUID batch;
    private long start=-1,tick,opened=-1,ended=-1,next;
    private boolean warned;
    private Result result=Result.RUNNING;
    private final float[] hp=new float[SIZE];
    private final long[][] stamina=new long[SIZE][];
    private final Vec3[] feet=new Vec3[SIZE];
    private final long[] seen=new long[SIZE];
    private CompoundTag damaged;
    final BendScene scene=new BendScene(this);
    BendJourney(UUID id){world=id;}
    boolean locked(){return damaged!=null;}
    UUID batch(){return batch;}
    long start(){return start;}
    long opened(){return opened;}
    long ended(){return ended;}
    Result result(){return result;}
    boolean warned(){return warned;}
    float hp(int i){return hp[i];}
    RoadReserve energy(int i){return RoadReserve.restoreGate(batch,i,stamina[i]);}
    int alive(boolean band){
        int i=band?3:0;
        return (hp[i]>0?1:0)+(hp[i+1]>0?1:0);
    }
    static BendJourney get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(BendJourney::read,()->{
            var root=level.getServer().getWorldPath(LevelResource.ROOT);
            var path=DimensionType.getStorageFolder(level.dimension(),root).resolve("data").resolve(KEY+".dat");
            return Files.notExists(path,LinkOption.NOFOLLOW_LINKS)?
                    new BendJourney(UUID.randomUUID()):read(new CompoundTag());
        },KEY);
    }
    static void tick(ServerLevel l,VoyageBook book){
        if(l.dimension()!=Level.OVERWORLD)return;
        var run=get(l);
        long now=l.getGameTime();
        if(run.locked()||now<run.tick||now>Long.MAX_VALUE-PERIOD)return;
        var p=!book.locked()&&RoadCamp.single(l)?l.players().get(0):null;
        if(p==null||p.isRemoved()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()){
            run.scene.clear();return;
        }
        if(!BendScene.near(p)){
            run.scene.clear();
            if(now%20==0||run.batch==null)run.away(now);
            return;
        }
        run.scene.update(l,p,now);
    }
    private void shift(long at){
        start=at;tick=at;
        batch=UUID.nameUUIDFromBytes((world+"/bend/"+start).getBytes(StandardCharsets.UTF_8));
        warned=false;opened=ended=-1;next=0;result=Result.RUNNING;
        Arrays.fill(hp,20);Arrays.fill(feet,null);Arrays.fill(seen,0);
        for(int i=0;i<SIZE;i++)if(i!=PACK)stamina[i]=RoadReserve.gate(batch,i).save();
        setDirty();
    }
    boolean choice(long now){
        return !locked()&&start>=0&&!warned&&opened<0&&ended<0&&now>=tick&&now-start<FORK;
    }
    boolean warn(long now){
        if(!choice(now))return false;
        tick=now;warned=true;setDirty();return true;
    }
    private void startFight(long now){opened=now;next=now+36;setDirty();}
    private void finish(long now,Result cause){ended=now;next=0;result=cause;setDirty();}
    void hit(int i,float life,long now){
        if(locked()||opened<0||ended>=0||i==PACK||i<0||i>=SIZE||
                now<tick||now>=start+LIMIT||!Float.isFinite(life)||life<0||life>=hp[i])return;
        hp[i]=life;tick=now;setDirty();
        if(alive(false)==0)finish(now,Result.LOSS);
        else if(alive(true)==0)finish(now,Result.WIN);
    }
    void nearby(long now,boolean close,boolean passed){
        if(locked()||start<0||now<tick||ended>=0)return;
        tick=now;
        if(now>=start+LIMIT)finish(start+LIMIT,Result.HOLD);
        else if(opened<0){
            if(close&&now>=start+FORK)startFight(now);
            else if(warned&&passed&&now>=start+CONTACT)finish(now,Result.SAFE);
        }
        // Settle only intervals spent out of sight, never a strike
        // already handled by the equipment, collision and stamina AI.
        if(opened>=0&&ended<0)next=now+36;
        setDirty();
    }
    private int pick(int first,int bit){
        int slot=first+bit;
        return hp[slot]>0?slot:first+1-bit;
    }
    private void exchange(long at){
        long m=batch.getLeastSignificantBits()^Long.rotateLeft(batch.getMostSignificantBits(),21)^at;
        m=(m^(m>>>30))*0xbf58476d1ce4e5b9L;
        m=(m^(m>>>27))*0x94d049bb133111ebL;
        boolean band=m<0;
        int source=pick(band?3:0,(int)(m&1));
        int target=pick(band?0:3,(int)(m>>1&1));
        var effort=energy(source);
        for(int i=0;i<36;i++)effort.advance(at-35+i,false);
        if(effort.commit(false))hit(target,max(0,hp[target]-5),at);
        stamina[source]=effort.save();
    }
    // No iteration over skipped shifts. A long absence costs at most
    // one encounter and the next observed shift has another run ID.
    void away(long now){
        if(locked()||now<tick||now<0||now>Long.MAX_VALUE-PERIOD)return;
        long slot=now/PERIOD*PERIOD;
        if(start<slot)shift(slot);
        if(ended>=0)return;
        if(opened<0){
            if(warned){
                if(now-start>=CLEAR)finish(min(start+LIMIT,max(tick,start+CLEAR)),Result.SAFE);
            }else if(now-start>=CONTACT)startFight(max(tick,start+CONTACT));
        }
        while(ended<0&&opened>=0&&next<=now&&next<start+LIMIT){
            long at=next;next+=36;exchange(at);setDirty();
        }
        if(ended<0&&now-start>=LIMIT)finish(start+LIMIT,Result.HOLD);
        tick=now;
    }
    void record(int i,Vec3 where,RoadReserve effort,long now){
        if(locked()||now<tick||hp[i]<=0||!valid(where))return;
        var old=feet[i];
        boolean moved=old==null||old.distanceToSqr(where)>1e-8;
        long[] reserve=i==PACK?null:effort.save();
        if(!moved&&Arrays.equals(stamina[i],reserve)&&seen[i]>=ended&&now-seen[i]<20)return;
        feet[i]=where;seen[i]=now;tick=now;stamina[i]=reserve;
        setDirty();
    }
    private static boolean valid(Vec3 p){
        return RoadFooting.finite(p)&&p.x>11014&&p.x<11170&&p.z>8050&&p.z<8229&&p.y>85&&p.y<129;
    }
    boolean recent(int i,long now){return feet[i]!=null&&now-seen[i]>=0&&now-seen[i]<=40;}
    boolean returning(int i,long now){
        if(recent(i,now))return true;
        // Stationary feet are written only every 20 ticks. A save plus
        // chunk warm-up can outlast the 40-tick moving-body window even
        // when the player never left the mule. Only restore a recorded
        // arrival in the same shift, never a projected or unseen party.
        return !locked()&&now>=tick&&now-start<PERIOD&&i<=PACK&&hp[i]>0&&
                (result==Result.SAFE||result==Result.WIN)&&seen[i]>=ended&&
                BendRoad.atStop(i,feet[i]);
    }
    Vec3 placement(int i,long now){
        if(returning(i,now))return feet[i];
        var target=BendRoad.goal(this,i,now,null);
        if(feet[i]==null)return target;
        var delta=target.subtract(feet[i]);
        double travel=max(0,now-seen[i]-40)*.17;
        if(delta.horizontalDistance()<=travel)return target;
        var v=feet[i].add(delta.scale(travel/delta.horizontalDistance()));
        return BendRoad.ground(v.x,v.z);
    }

    @Override public CompoundTag save(CompoundTag t){
        if(locked())return damaged.copy();
        t.putInt("version",1);t.putUUID("world",world);
        if(start<0)return t;
        t.putLong("start",start);t.putUUID("batch",batch);t.putLong("tick",tick);
        t.putLong("contact",opened);t.putLong("end",ended);t.putLong("next",next);
        t.putString("result",result.name());t.putBoolean("warn",warned);
        for(int i=0;i<SIZE;i++){
            var body=new CompoundTag();body.putFloat("hp",hp[i]);
            if(i!=PACK)body.putLongArray("effort",stamina[i]);
            if(feet[i]!=null){
                body.putLong("seen",seen[i]);
                body.putDouble("x",feet[i].x);body.putDouble("y",feet[i].y);body.putDouble("z",feet[i].z);
            }
            t.put("body"+i,body);
        }
        return t;
    }
    @Override public void save(java.io.File file){if(!locked())super.save(file);}
    private void load(CompoundTag t){
        long at=t.getLong("start");
        if(at<0||at>Long.MAX_VALUE-PERIOD||at%PERIOD!=0)throw new IllegalArgumentException();
        shift(at);
        tick=t.getLong("tick");warned=t.getBoolean("warn");
        opened=t.getLong("contact");ended=t.getLong("end");next=t.getLong("next");
        result=Result.valueOf(t.getString("result"));
        for(int i=0;i<SIZE;i++){
            var slot=t.getCompound("body"+i);
            hp[i]=slot.getFloat("hp");
            if(!(hp[i]>=0&&hp[i]<=20)||i==PACK&&hp[i]!=20||opened<0&&hp[i]!=20)
                throw new IllegalArgumentException();
            if(i!=PACK){
                stamina[i]=RoadReserve.restoreGate(batch,i,slot.getLongArray("effort")).save();
                if(stamina[i][4]!=0||stamina[i][5]!=0)throw new IllegalArgumentException();
            }
            if(slot.contains("seen")){
                seen[i]=slot.getLong("seen");
                feet[i]=new Vec3(slot.getDouble("x"),slot.getDouble("y"),slot.getDouble("z"));
                if(seen[i]<start||seen[i]>tick||!valid(feet[i]))throw new IllegalArgumentException();
            }
        }
        if(tick<start||tick>Long.MAX_VALUE-PERIOD||opened!= -1&&(opened<start+FORK||opened>tick||opened>=start+LIMIT)||
                ended!= -1&&(ended<start+FORK||ended>tick||ended>start+LIMIT||ended<opened)||
                (result==Result.RUNNING)!=(ended<0)||(alive(false)==0)!=(result==Result.LOSS)||
                (alive(true)==0)!=(result==Result.WIN)||result==Result.SAFE&&(!warned||opened>=0||ended<start+CONTACT)||
                result==Result.HOLD&&ended!=start+LIMIT||
                (opened<0||ended>=0?next!=0:next<=tick||next>tick+36))throw new IllegalArgumentException();
        setDirty(false);
    }
    static BendJourney read(CompoundTag t){
        try{
            var id=t.getUUID("world");
            if((id.getLeastSignificantBits()|id.getMostSignificantBits())==0)throw new IllegalArgumentException();
            var run=new BendJourney(id);
            if(t.contains("start"))run.load(t);
            if(!t.equals(run.save(new CompoundTag())))throw new IllegalArgumentException();
            return run;
        }catch(RuntimeException ignored){
            var run=new BendJourney(null);run.damaged=t==null?new CompoundTag():t.copy();return run;
        }
    }
}
