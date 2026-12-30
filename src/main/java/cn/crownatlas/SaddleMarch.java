package cn.crownatlas;

import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.EscortLedger.Company;
import static cn.crownatlas.EscortLedger.GUARDS;
import static cn.crownatlas.FreeMarchRoster.Hire;

/** During a mounted outing, unloading a foot soldier never grants a fresh
 * spawn near the rider. Only dry, actual landings survive in local memory.
 * The sole durable field is an instruction to assemble back at the farm. */
final class SaddleMarch {
    static final String KEY="crownatlas:guard_return";
    private final Hire[] hires=new Hire[GUARDS];
    private final Vec3[] feet=new Vec3[GUARDS];
    boolean tracked,apart;
    private long stamp=-1;

    void clear(){
        Arrays.fill(hires,null);Arrays.fill(feet,null);
        tracked=apart=false;stamp=-1;
    }
    void remember(Hire hire,Vec3 at,boolean grounded){
        if(!tracked||hire==null)return;
        int i=hire.slot();
        if(!hire.equals(hires[i])){
            hires[i]=hire;
            feet[i]=null;
        }
        if(grounded&&RoadFooting.finite(at))feet[i]=at;
    }
    boolean known(Hire hire){return hire!=null&&hire.equals(hires[hire.slot()]);}
    boolean known(Company company,int i){
        var old=hires[i];
        return old!=null&&company.owner.equals(old.owner())&&company.issue[i]==old.issue()&&company.hp[i]>0;
    }
    Vec3 returnPoint(Hire hire,Vec3 leader,int leash){
        if(!known(hire))return null;
        var prior=feet[hire.slot()];
        return prior!=null&&leader.distanceToSqr(prior)<=leash*leash?prior:null;
    }
    static boolean farm(Vec3 p){
        var at=EscortTrail.HIRER;
        return p.distanceToSqr(at.x(),at.y(),at.z())<=14*14;
    }
    private static boolean valid(CompoundTag entry,Company c){
        return entry.size()==3&&entry.contains("v",Tag.TAG_INT)&&entry.getInt("v")==1&&
                entry.hasUUID("owner")&&entry.getUUID("owner").equals(c.owner)&&
                entry.getIntArray("roll").length==GUARDS;
    }
    static boolean waiting(CompoundTag root,Company c){
        if(c==null||c.active()||c.count()==0)return false;
        var entry=root.getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
        if(!valid(entry,c))return false;
        int[] roll=entry.getIntArray("roll");
        for(int i=0;i<GUARDS;i++)if(roll[i]!=(c.hp[i]>0?c.issue[i]:0))return false;
        return true;
    }
    static void assembled(CompoundTag root,Company c){
        if(waiting(root,c))root.getCompound(Player.PERSISTED_NBT_TAG).remove(KEY);
    }
    private static void returnToFarm(CompoundTag root,Company c){
        var key=Player.PERSISTED_NBT_TAG;
        if(root.contains(key)&&!root.contains(key,Tag.TAG_COMPOUND))return;
        var persisted=root.getCompound(key);
        if(persisted.contains(KEY)&&!valid(persisted.getCompound(KEY),c))return;
        int[] roll=new int[GUARDS];
        for(int i=0;i<GUARDS;i++)if(c.hp[i]>0)roll[i]=c.issue[i];
        var entry=new CompoundTag();
        entry.putInt("v",1);entry.putUUID("owner",c.owner);entry.putIntArray("roll",roll);
        persisted.put(KEY,entry);
        if(!root.contains(key))root.put(key,persisted);
    }
    // Cross the outer boundary only once. Coming barely back into range
    // does not count: the returning guard has to reach the formation.
    boolean update(CompoundTag root,Company c,boolean outside,boolean together){
        if(!tracked)return false;
        boolean previous=apart;
        apart=outside||apart&&!together;
        if(apart&&(!previous||stamp!=c.revision)){
            returnToFarm(root,c);stamp=c.revision;
        }else if(!apart&&previous)assembled(root,c);
        return apart&&!previous;
    }
}
