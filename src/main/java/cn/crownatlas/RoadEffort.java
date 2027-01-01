package cn.crownatlas;

import cn.crownatlas.combat.CombatStamina;
import cn.crownatlas.combat.CombatStamina.*;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

/** One player's current road engagement. No client, world or ship save. */
final class RoadEffort {
    private static final String KEY="crownatlas:road_vigor";
    static final Policy RULES=new Policy(Owner.LOCAL,100,20,8,4,2);
    private static final int MAX_RANK=3;
    private final CompoundTag bout;
    final UUID run;
    private CombatStamina bar;
    private int strides;
    private long stepped=-1,swung=-1,blocked=-1,released=-1;
    private boolean strong,fullShot,awaitingAnimation;
    private final HashMap<UUID,Boolean> contacts=new HashMap<>();

    // Forge copies PlayerPersisted on death. Only this child belongs to us.
    static CompoundTag profile(CompoundTag root,UUID owner,boolean create){
        String key=Player.PERSISTED_NBT_TAG;
        if(root.contains(key)&&!root.contains(key,Tag.TAG_COMPOUND))return null;
        var persistent=root.getCompound(key);
        if(!persistent.contains(KEY)){
            if(!create)return null;
            var data=new CompoundTag();
            data.putInt("v",1);data.putUUID("owner",owner);
            persistent.put(KEY,data);
            if(!root.contains(key))root.put(key,persistent);
            return data;
        }
        var data=persistent.getCompound(KEY);
        return data.getInt("v")==1&&data.hasUUID("owner")&&data.getUUID("owner").equals(owner)?data:null;
    }
    static int rank(CompoundTag profile){
        int n=0;
        if(profile!=null)while(n<MAX_RANK&&profile.hasUUID("won"+n))n++;
        return n;
    }
    // The three actual qualifying run IDs are the rank. Reopening the same
    // contract after a partial save cannot earn it a second time.
    static int award(CompoundTag profile,UUID run,boolean woods){
        if(profile==null||run==null)return 0;
        var b=profile.getCompound("fight");
        if(!b.hasUUID("run")||!run.equals(b.getUUID("run")))return 0;
        profile.remove("fight");
        int n=rank(profile);
        if(woods||n==MAX_RANK||!b.getBoolean("hit"))return 0;
        for(int i=0;i<n;i++)if(run.equals(profile.getUUID("won"+i)))return 0;
        profile.putUUID("won"+n,run);
        return n+1;
    }
    // The personal reserve is independent of a delivery and of transient
    // company IDs. Saving, changing targets or facing another wing cannot give
    // the same player a second pool. Only "fight" can qualify for a rank.
    static RoadEffort field(UUID owner,CompoundTag profile,long now){
        var saved=profile.getCompound("field");
        if(profile.contains("field")&&(!saved.hasUUID("run")||!owner.equals(saved.getUUID("run"))))return null;
        return new RoadEffort(owner,owner,profile,now,"field");
    }
    RoadEffort(UUID owner,UUID run,CompoundTag profile,long now){
        this(owner,run,profile,now,"fight");
    }
    private RoadEffort(UUID owner,UUID run,CompoundTag profile,long now,String key){
        this.run=run;
        long life=Math.max(1,(run.getMostSignificantBits()^run.getLeastSignificantBits())&Long.MAX_VALUE);
        var old=profile.getCompound(key);
        if(old.hasUUID("run")&&run.equals(old.getUUID("run"))){
            bout=old;
            // Rebase at attach. A missing player never earns rest time.
            int points=old.getInt("points"),delay=old.getInt("delay");
            long seq=old.getLong("seq");
            strides=old.getInt("steps");
            if(points<0||points>RULES.capacity()||delay<0||delay>RULES.delay()||
                    seq<0||seq==Long.MAX_VALUE||strides<0||strides>=RULES.swing()){
                points=0;delay=RULES.delay();seq=0;strides=0;bout.remove("hit");
            }
            bar=new CombatStamina(owner,life,RULES,now,seq,points,delay);
        }else{
            bout=new CompoundTag();
            bout.putUUID("run",run);profile.put(key,bout);
            bar=CombatStamina.start(owner,life,RULES,now);
        }
        write();
    }
    private void write(){
        bout.putInt("points",bar.points());bout.putInt("delay",bar.delayLeft());
        bout.putLong("seq",bar.processed());bout.putInt("steps",strides);
    }
    int points(){return bar.points();}
    boolean tired(){return points()<RULES.swing();}
    long tick(){return bar.tick();}
    void advance(long now,boolean busy){
        if(now<=bar.tick())return;
        var previous=bar;
        bar=bar.advance(now,busy||now-previous.tick()>1?Activity.BUSY:Activity.REST);
        if(bar.points()!=previous.points()||bar.delayLeft()!=previous.delayLeft())write();
    }
    private boolean spend(Use use){
        if(bar.processed()==Long.MAX_VALUE)return false;
        var result=bar.attempt(new Attempt(bar.actor(),bar.life(),bar.processed()+1,bar.tick(),use));
        bar=result.after();
        write();
        return result.result()==Result.PAID;
    }
    // Sprint accrues one point of effort per moving tick. Settle in whole
    // swings so frequent taps spend the same as one continuous sprint.
    void sprint(){
        if(stepped==tick())return;
        stepped=tick();
        if(++strides==RULES.swing()){
            strides=0;spend(Use.SWING);
        }else bout.putInt("steps",strides);
    }
    // A sweep can touch several bodies. Its one attack is spent at start.
    boolean swing(){
        if(swung!=tick()){swung=tick();strong=spend(Use.SWING);awaitingAnimation=true;}
        return strong;
    }
    void miss(){
        // The attack and arm animation arrive separately. If they straddle
        // a server tick, Level END can first see the animation two ticks
        // after the attack. Match only its first edge, never a later miss.
        if(swung<0||tick()-swung>(awaitingAnimation?2:1))swing();
        awaitingAnimation=false;
    }
    boolean release(){return spend(Use.SWING);}
    // One native trigger can launch several bolts from a multishot crossbow.
    boolean volley(){
        if(released!=tick()){released=tick();fullShot=release();}
        return fullShot;
    }
    float shield(UUID contact,float blockedAmount){
        if(blocked!=tick()){contacts.clear();blocked=tick();}
        boolean braced=contacts.computeIfAbsent(contact,id->spend(Use.SHIELD_IMPACT));
        return blockedAmount*(braced?1f:.40f);
    }
    float hit(float amount,boolean full,int rank){
        float dealt=amount*(full?1f:.45f)*(1f+.04f*rank);
        if(dealt>0&&Float.isFinite(dealt))bout.putBoolean("hit",true);
        return dealt;
    }
}
