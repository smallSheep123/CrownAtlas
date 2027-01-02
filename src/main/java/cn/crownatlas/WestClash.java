package cn.crownatlas;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.WestCampaign.COUNT;
import static cn.crownatlas.SandFront.side;
import static cn.crownatlas.SandFront.bow;

/** One detachment order from the ford. The local officers may offer an
 * independent commission, never a field wage or a second SandFront. */
final class WestClash {
    static final int MUSTER=1000,LIMIT=1500,INTERVAL=100;
    private final UUID batch;
    private final long opened;
    private WestArrows.Receipt supply;
    WestArrows.Receipt supply(){return supply;}
    boolean accept(WestArrows.Receipt r){
        long started=opened-MUSTER;
        if(supply!=null||startedFighting()||!WestArrows.eligible(r,started)||
                !WestCampaign.battleId(r.field(),started).equals(batch))return false;
        supply=r;return true;
    }
    boolean supplied(int i){return supply!=null&&bow(i)&&side(i)==supply.side();}
    int limit(int i){return !bow(i)?0:EscortLedger.QUIVER+(supplied(i)?WestArrows.EXTRA:0);}
    boolean prepared(int i){return supplied(i)&&spent[i]==0&&rounds==0&&hp[i]>0&&ended==0;}
    private final float[] hp=new float[COUNT];
    private final int[] spent=new int[COUNT];
    private final Vec3[] feet=new Vec3[COUNT];
    private final long[][] bars=new long[COUNT][];
    private int rounds,chosen,withdrawing;
    int withdrawing(){return withdrawing;}
    private boolean local,stoodDown,pact;
    private UUID helper;
    private long pledged,ended;
    WestRelic relic=new WestRelic();
    // Optional order on the existing roster. A marching man is still
    // alive, but cannot attack, block or take fire before reaching the field.
    private long dispatched=-1;
    private int entered;
    boolean wing(){return dispatched>=0;}
    boolean canSplit(UUID who,long now){
        return !wing()&&ally(who)==1&&now>=pledged&&now<=opened-500&&ended==0&&!startedFighting();
    }
    boolean issueWing(UUID who,long now){
        if(!canSplit(who,now))return false;
        dispatched=now;return true;
    }
    private static final int REAR=WestRoute.REAR;
    boolean arrived(int i){
        return !wing()||!WestRoute.wing(i)||(entered&(1<<(i-REAR)))!=0;
    }
    boolean enter(int i,Vec3 at){
        if(arrived(i)||!WestMelee.inside(at)||at.z<8014)return false;
        entered|=1<<(i-REAR);return true;
    }
    boolean reunited(){return wing()&&entered==7;}

    private WestFlag flag;
    WestFlag flag(){return flag;}
    int flagSource(){return WestFlag.original(chosen);}
    // Keep the original morale calculation until the second living soldier
    // accepts the flag. Merely carrying it cannot save a broken formation.
    int bearer(int faction){
        return faction==chosen&&flag!=null&&flag.raised()!=0?flag.next():WestFlag.original(faction);
    }
    boolean carries(UUID who,long now){
        return flag!=null&&flag.carrying(now)&&permits(who,now);
    }
    boolean displays(int i,long now){
        return i==bearer(side(i))&&(side(i)!=chosen||!carries(helper,now));
    }
    boolean fall(int i,Vec3 at,long now){
        if(flag!=null||i!=flagSource()||hp(i)!=0||!permits(helper,now)||
                !WestMelee.inside(at))return false;
        flag=new WestFlag(now,at,0,0,-1);
        return true;
    }
    boolean relieve(UUID who,int i,long now){
        if(flag!=null||!permits(who,now)||i!=flagSource()||hp(i)<=0||hp(i)>=20)return false;
        flag=new WestFlag(now,null,now,0,-1);
        return true;
    }
    boolean recover(UUID who,long from,long now){
        if(flag==null||!permits(who,now)||!flag.onGround(now)||!flag.onGround(from)||
                now-from!=WestFlag.HOLD-1)return false;
        flag=new WestFlag(flag.start(),flag.drop(),now,0,-1);
        return true;
    }
    boolean pass(UUID who,int i,long now){
        if(!carries(who,now)||!WestFlag.footman(chosen,i)||!arrived(i)||hp(i)<=0)return false;
        flag=new WestFlag(flag.start(),flag.drop(),flag.taken(),now,i);
        return true;
    }

    WestClash(UUID batch,long started){
        this.batch=batch;opened=started+MUSTER;
        Arrays.fill(hp,20);
    }
    int alive(int faction){
        int n=0;
        for(int i=0;i<COUNT;i++)if(side(i)==faction&&hp[i]>0)n++;
        return n;
    }
    int winner(){
        if(ended==0||pact)return 0;
        int a=alive(1),b=alive(2);
        if(a!=b)return a>b?1:2;
        double balance=0;
        for(int i=0;i<COUNT;i++)balance+=side(i)==1?hp[i]:-hp[i];
        return Math.abs(balance)<1e-5?0:balance>0?1:2;
    }
    boolean pact(){return pact;}
    long ended(){return ended;}
    long opened(){return opened;}
    int rounds(){return rounds;}
    boolean startedFighting(){
        for(int i=0;i<COUNT;i++)if(hp[i]!=20||spent[i]!=0||feet[i]!=null)return true;
        return local||rounds!=0||ended!=0||entered!=0;
    }
    int spent(int i){return valid(i)?spent[i]:0;}
    float hp(int i){return valid(i)?hp[i]:0;}
    private static boolean valid(int i){return i>=0&&i<COUNT;}
    Vec3 feet(int i){return hp(i)>0?feet[i]:null;}
    RoadReserve effort(int i){
        return hp(i)>0&&bars[i]!=null?RoadReserve.restoreGate(SandFront.group(batch,i),i%6,bars[i]):null;
    }
    private static boolean known(UUID id){return id!=null&&(id.getMostSignificantBits()|id.getLeastSignificantBits())!=0;}
    int pledgedSide(UUID who){return helper!=null&&helper.equals(who)?chosen:0;}
    int ally(UUID who){return stoodDown?0:pledgedSide(who);}
    boolean withdrawn(UUID who){return stoodDown&&helper!=null&&helper.equals(who);}
    private boolean live(long now){return ended==0&&now>=opened+rounds*INTERVAL&&now<opened+LIMIT;}
    boolean canPledge(long now){
        return helper==null&&ended==0&&now>=opened-MUSTER&&now<opened+LIMIT&&alive(1)>0&&alive(2)>0;
    }
    boolean join(UUID who,int faction,long now){
        if(!known(who)||!canPledge(now)||faction<1||faction>2||
                now>=opened&&now<opened+rounds*INTERVAL)return false;
        helper=who;chosen=faction;pledged=now;
        return true;
    }
    boolean withdraw(UUID who){
        if(ended!=0||ally(who)==0)return false;
        stoodDown=true;relic=new WestRelic();return true;
    }
    boolean permits(UUID who,long now){
        return live(now)&&ally(who)!=0&&now>=pledged;
    }
    boolean updated(int i,float health,int shots,Vec3 at,RoadReserve bar){
        if(hp(i)<=0||!arrived(i)||ended!=0||!Float.isFinite(health)||health<0||health>hp[i]||
                shots<spent[i]||shots>spent[i]+1||shots>limit(i))return false;
        boolean diff=false;
        if(health<hp[i]||shots>spent[i]){
            hp[i]=health;spent[i]=shots;local=true;diff=true;
        }
        if(health==0){
            feet[i]=null;bars[i]=null;
        }else if(bar!=null&&WestMelee.inside(at)){
            var state=bar.save();
            if(state[4]>0&&shots==0||bars[i]!=null&&state[2]<bars[i][2])return diff;
            if(!at.equals(feet[i])||!Arrays.equals(state,bars[i])){
                feet[i]=at;bars[i]=state;diff=true;
            }
        }
        return diff;
    }
    // After settlement only the actual position can change. Preserve
    // combat HP, cooldowns and ammunition even across a mid-retreat save.
    boolean returned(int i,Vec3 at,RoadReserve bar){
        if(withdrawing==0||hp(i)<=0||!arrived(i)||!WestMelee.inside(at)||at.equals(feet[i]))return false;
        if(bars[i]==null){
            if(bar==null)return false;
            var state=bar.save();
            if(state[4]>0&&spent[i]==0)return false;
            bars[i]=state;
        }
        feet[i]=at;return true;
    }
    private boolean defeated(){return alive(1)==0||alive(2)==0;}
    private boolean broken(){
        withdrawing=WestRally.retreat(this);
        return withdrawing!=0||defeated();
    }
    private int next(int i){
        // Fight the opposing file before turning on its neighbour.
        for(int j=0;j<4;j++){
            int base=((i/6+j)%4)*6+(side(i)==1?3:0);
            if(hp[base]>0&&arrived(base))return base;
            // The two files mirror their archer, so match by role.
            int shield=bow(base+1)?base+2:base+1;
            int rear=bow(base+1)?base+1:base+2;
            if(hp[shield]>0&&arrived(shield))return shield;
            if(hp[rear]>0&&arrived(rear))return rear;
        }
        return -1;
    }
    private void exchange(){
        var loss=new float[COUNT];
        // Keep the same roll for a given battle, interval and post even after
        // leaving the site, dropping a casualty or restoring the campaign.
        long seed=batch.getMostSignificantBits()^Long.rotateLeft(batch.getLeastSignificantBits(),17);
        var rolls=new java.util.SplittableRandom(seed+0x9e3779b97f4a7c15L*(rounds*COUNT));
        for(int i=0;i<COUNT;i++){
            int force=rolls.nextInt(2,6);
            if(hp[i]<=0||!arrived(i))continue;
            int target=next(i);
            if(target<0)continue;
            boolean volley=bow(i)&&spent[i]<limit(i);
            // Only the first *entirely unattended* exchange can include
            // the opening shot. A partially witnessed interval is skipped.
            if(volley&&prepared(i)){spent[i]++;loss[target]+=force;}
            if(volley)spent[i]++;
            loss[target]+=i%3==0?force+1:volley?force:force-.5f;
        }
        for(int i=0;i<COUNT;i++)if(hp[i]>0){
            hp[i]=Math.max(0,hp[i]-loss[i]);
            // A whole unattended round releases position and cooldowns.
            // The roster and spent ammunition continue to be authoritative.
            bars[i]=null;feet[i]=null;
        }
    }
    /** Live damage owns the entire interval, even if the witness
     * spends only its first part on the ground. */
    boolean advance(long now,boolean here,boolean peace){
        if(ended!=0||now<opened+rounds*INTERVAL)return false;
        if(peace){pact=true;ended=Math.min(opened+LIMIT,now);local=false;return true;}
        long elapsed=Math.min(LIMIT,now-opened);
        int due=(int)(elapsed/INTERVAL);
        int last=rounds;boolean prior=local;
        if(here||broken()){
            rounds=due;
            local=here&&elapsed%INTERVAL!=0;
        }else while(rounds<due){
            // Only an unwitnessed interval can advance a missing file
            // by timetable. On site, the actor itself has to cross the edge.
            if(!local){
                if(wing()&&rounds>0)entered=7;
                exchange();
                if(wing())entered=7; // All three cross before tick 1100.
            }
            local=false;rounds++;
            if(broken()){elapsed=(long)rounds*INTERVAL;break;}
        }
        if(broken()||elapsed>=LIMIT){
            ended=opened+elapsed;local=false;
        }
        return last!=rounds||prior!=local||ended!=0;
    }

    CompoundTag save(){
        var t=new CompoundTag();t.putInt("v",1);t.putUUID("batch",batch);
        t.putLong("open",opened);t.putInt("period",rounds);t.putBoolean("seen",local);
        t.putBoolean("pact",pact);t.putLong("settled",ended);
        if(supply!=null)t.put("arrows",supply.write());
        if(wing()){t.putLong("wingAt",dispatched);t.putInt("wingMask",entered);}
        if(flag!=null)t.put("flag",flag.save());
        relic.save(t);
        if(withdrawing!=0)t.putInt("fall",withdrawing);
        if(helper!=null){
            t.putUUID("helper",helper);t.putLong("at",pledged);
            t.putInt("side",chosen);t.putBoolean("withdrew",stoodDown);
        }
        var men=new ListTag();
        for(int i=0;i<COUNT;i++){
            var row=new CompoundTag();
            row.putFloat("hp",hp[i]);row.putInt("spent",spent[i]);
            if(feet[i]!=null){
                row.putDouble("x",feet[i].x);row.putDouble("y",feet[i].y);row.putDouble("z",feet[i].z);
                row.putLongArray("effort",bars[i]);
            }
            men.add(row);
        }
        t.put("men",men);return t;
    }
    private static void require(boolean ok){if(!ok)throw new IllegalArgumentException("west roster");}
    static WestClash read(UUID id,long start,CompoundTag t){
        var r=new WestClash(id,start);
        if(t.contains("arrows"))require(r.accept(WestArrows.Receipt.read(t.getCompound("arrows"))));
        r.rounds=t.getInt("period");r.local=t.getBoolean("seen");
        r.ended=t.getLong("settled");r.pact=t.getBoolean("pact");
        require(r.rounds>=0&&r.rounds<=LIMIT/INTERVAL);
        if(r.ended!=0)require(!r.local&&r.ended>=r.opened+r.rounds*INTERVAL&&r.ended<=r.opened+LIMIT);
        else require(!r.pact&&r.rounds<LIMIT/INTERVAL);
        if(t.contains("helper")){
            r.helper=t.getUUID("helper");r.chosen=t.getInt("side");r.stoodDown=t.getBoolean("withdrew");
            r.pledged=t.getLong("at");
            require(known(r.helper)&&r.chosen>=1&&r.chosen<=2&&r.pledged>=start&&r.pledged<r.opened+LIMIT&&
                    (r.ended==0||r.pledged<=r.ended));
        }
        if(t.contains("wingAt")){
            r.dispatched=t.getLong("wingAt");
            r.entered=t.getInt("wingMask");
            require(r.helper!=null&&r.chosen==1&&r.dispatched>=r.pledged&&r.dispatched<=r.opened-500&&
                    r.entered>=0&&r.entered<=7);
        }
        var men=t.getList("men",Tag.TAG_COMPOUND);require(men.size()==COUNT);
        for(int i=0;i<COUNT;i++){
            var row=men.getCompound(i);float life=row.getFloat("hp");int n=row.getInt("spent");
            require(Float.isFinite(life)&&life>=0&&life<=20&&n>=0&&n<=r.limit(i));
            require(r.arrived(i)||life==20&&n==0&&!row.contains("effort"));
            r.hp[i]=life;r.spent[i]=n;
            if(row.contains("effort")){
                r.feet[i]=new Vec3(row.getDouble("x"),row.getDouble("y"),row.getDouble("z"));
                r.bars[i]=row.getLongArray("effort");
                require(life>0&&WestMelee.inside(r.feet[i])&&r.effort(i)!=null&&(n>0||r.bars[i][4]==0));
            }
        }
        // Load the banner after its roster but before validating the rout.
        if(t.contains("flag"))r.flag=WestFlag.read(t.getCompound("flag"),r,r.chosen,r.pledged);
        // Older victories, ties and agreements never become retreats.
        if(t.contains("fall")){
            r.withdrawing=t.getInt("fall");
            require(r.ended!=0&&!r.pact&&r.withdrawing>0&&r.withdrawing==WestRally.retreat(r));
        }
        require(r.ended==0||r.pact||r.defeated()||r.withdrawing!=0||r.ended==r.opened+LIMIT);
        if(t.contains("relic"))r.relic.restore(t.getCompound("relic"),r,r.helper,r.pledged);
        require(t.equals(r.save()));
        return r;
    }
}
