package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import cn.crownatlas.conflict.Conflict.Phase;

/** Test-only prior service for the short patrol route. No affiliation with
 * the new contest. Both victories are historical, never current receipts. */
final class PatrolOrderFixture {
    private PatrolOrderFixture(){}
    static ReedFront prior(UUID who,int side,long now){
        UUID first=new UUID(113,1),second=new UUID(113,2);
        var service=ReedService.civilian(who);
        if(!service.enlist(first,side,0,false))throw new AssertionError("prior service");
        var record=service.save();
        record.putInt("v",3);
        record.putBoolean("promoted",true);
        record.putBoolean("captain",true);
        record.putUUID("regularWin",second);
        var results=new ListTag();
        for(var old:new UUID[]{first,second}){
            var receipt=new CompoundTag();
            receipt.putUUID("battle",old);receipt.putInt("result",side);results.add(receipt);
        }
        record.put("results",results);
        var rolls=new ListTag();rolls.add(ReedService.read(who,record).save());
        var initial=new ReedFront();
        initial.step(now,false,0);
        var front=initial.save(new CompoundTag());front.putInt("v",2);front.put("service",rolls);
        var copy=ReedFront.read(front);
        var s=copy.service(who,side);
        if(copy.locked()||copy.phase()!=Phase.STANDOFF||copy.allegiance(who)!=0||copy.orderSide()!=0||
                s.rank()!=ReedService.Rank.CAPTAIN||s.merit()!=2||s.pending()||s.won()||s.muster().held())
            throw new AssertionError("invalid starting papers");
        return copy;
    }
}
