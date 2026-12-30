package cn.crownatlas;

import net.minecraft.network.chat.Component;
import static cn.crownatlas.ShipRecord.Stage.*;
import static cn.crownatlas.ShipRecord.Job.PASSAGE;

/** Receipts are derived from confirmed manifest transitions, never button
 * presses or estimates. No balance is stored locally between ship visits. */
record SailClientReceipt(String key,long before,long after) {
    static SailClientReceipt between(SailState a,SailState b){
        if(a==null||b==null||a.entity()!=b.entity()||!a.ship().equals(b.ship())||b.revision()<=a.revision()
                ||a.balance()<0||b.balance()<0||a.balance()==b.balance())return null;
        if(!a.owner()&&a.stage()==BERTH&&b.owner()&&b.stage()==SIGNED&&b.job()==PASSAGE&&b.balance()<a.balance())
            return new SailClientReceipt("fareSpent",a.balance(),b.balance());
        if(a.owner()&&!b.owner()&&b.stage()==BERTH&&b.balance()>a.balance()){
            if(a.stage()==SIGNED&&a.job()==PASSAGE)return new SailClientReceipt("refund",a.balance(),b.balance());
            if(a.stage()==ARRIVAL&&a.job()!=PASSAGE)return new SailClientReceipt("balanceAdded",a.balance(),b.balance());
        }
        return null;
    }
    Component label(){return Component.translatable("journey.crownatlas."+key,Math.abs(after-before));}
    Component change(){return Component.literal(before+" → "+after);}
    int color(){return after>before?0xffabd4b2:0xffefbd7c;}
}
