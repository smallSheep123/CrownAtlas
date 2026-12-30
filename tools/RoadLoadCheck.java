package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.RoadLoad.*;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;

/** Runs against the mapped Forge jars without launching a world. Actual
 * registered items and slot layout are checked separately by AtlasSmokeLoad. */
public final class RoadLoadCheck {
    private static final UUID A=new UUID(14,1), B=new UUID(14,2);
    private static int checks;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static void curve(){
        int previous=0;
        for(int n=0;n<=100_000;n++){
            var v=new View(n);
            int slow=v.slowPercent();
            check(v.limitGrams()==35_000&&(n>v.limitGrams())==(slow>0),"threshold");
            check(slow>=previous&&slow<=previous+1&&slow<=30,"uncapped speed");
            previous=slow;
        }
        check(new View(36_000).slowPercent()==1&&new View(36_001).slowPercent()==2,"tiers");
        check(new View(Integer.MAX_VALUE).slowPercent()==30,"extreme load");
        check(new View(35_050).kg().equals("35.05")&&new View(0).kg().equals("0")&&
                new View(36_125).kg().equals("36.125")&&new View(1).limitKg().equals("35"),"display precision");
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            for(int value:new int[]{0,1,34_999,35_000,35_001,64_500,75_000,Integer.MAX_VALUE}){
                var v=new View(value);
                v.write(buf);
                check(View.read(buf).equals(v)&&!buf.isReadable(),"wire round trip");
            }
            buf.writeVarInt(-1);
            try{View.read(buf);throw new AssertionError("negative weight accepted");}
            catch(IllegalArgumentException expected){checks++;}
        }finally{buf.release();}
    }
    private static void modifiers(){
        int[] dirty={0};
        var speed=new AttributeInstance(new RangedAttribute("walk",.1,0,100),a->dirty[0]++);
        var sprint=new AttributeModifier(A,"sprint",.3,MULTIPLY_TOTAL);
        var shoes=new AttributeModifier(B,"boots",.02,ADDITION);
        speed.addTransientModifier(sprint);
        speed.addPermanentModifier(shoes);
        double free=speed.getValue();
        adjust(speed,10);
        check(!speed.removePermanentModifier(ID),"weight stored in player NBT");
        check(Math.abs(speed.getValue()-free*.9)<1e-10,"lost boots or sprint");
        var first=speed.getModifier(ID);
        int old=dirty[0];
        for(int i=0;i<200;i++)adjust(speed,10);
        check(dirty[0]==old&&first==speed.getModifier(ID),"unchanged pack dirtied speed");
        speed.removeModifier(sprint);
        for(int percent=1;percent<=MAX_SLOW;percent++){
            adjust(speed,percent);
            check(Math.abs(speed.getValue()-.12*(1-percent*.01))<1e-10&&
                    speed.getModifiers().size()==2&&speed.getModifier(B)==shoes,"stacked penalty");
        }
        speed.addTransientModifier(sprint);
        adjust(speed,0);
        check(speed.getModifier(A)==sprint&&speed.getModifier(B)==shoes&&
                speed.getModifier(ID)==null&&speed.getValue()==free,"did not restore");
        var other=new AttributeModifier(ID,"other mod",.004,MULTIPLY_TOTAL);
        speed.addPermanentModifier(other);
        adjust(speed,9);adjust(speed,0);
        check(speed.getModifier(ID)==other,"UUID collision displaced another modifier");
    }
    private static Bale buy(VoyageBook b,UUID who,Good g,Cord cord){
        check(b.trade(who,b.market().revision,g.home,g,0,cord)==Result.BOUGHT,"buy");
        var loads=b.market().pack(who);
        return loads.get(loads.size()-1);
    }
    private static VoyageBook reopen(VoyageBook b){
        var tag=b.save(new CompoundTag());
        var other=VoyageBook.read(tag);
        check(!other.locked()&&parcels(other,A)==parcels(b,A)&&parcels(other,B)==parcels(b,B),"reload");
        check(other.save(new CompoundTag()).equals(tag),"weighing mutated a ledger");
        return other;
    }
    private static void goods(){
        for(var g:GOODS)for(var colour:CORDS){
            var b=new VoyageBook();
            check(parcels(b,A)==0,"empty pack");
            var lot=buy(b,A,g,colour);
            int one=parcels(b,A);
            check(one>=4000&&one<=11000&&parcels(b,B)==0,"ownership");
            buy(b,A,g,CORDS[(colour.ordinal()+1)%CORDS.length]);
            check(parcels(b,A)==2*one,"two bales");
            b=reopen(b);
            check(b.consign(A,g.home,CarrierDesk.Action.SIGN,lot.serial(),b.consignment.revision(),10),"consignment");
            check(parcels(b,A)==one&&b.market().custody.get(A).equals(lot),"entrusted goods");
            reopen(b);
        }
        for(var kind:Rations.Kind.values()){
            var b=new VoyageBook();
            var r=b.rations;
            check(r.commit(b,A,kind.seller,true,1,Rations.Action.BUY,0,0,b.coins(A))==Rations.Action.BUY,"ration");
            int supply=parcels(b,A);
            check(supply==(kind==Rations.Kind.APPLE?3000:2500),"market parcel");
            buy(b,A,Good.SALT,Cord.BLUE);
            buy(b,B,Good.AMBER,Cord.RED);
            check(parcels(b,A)==supply+11000&&parcels(b,B)==4000,"shared journey");
            var v=new ShipRecord(6);
            check(b.offer(v)&&b.bookPassage(v,A,ShipRecord.Job.PASSAGE,7),"sailing");
            b=reopen(b);v=b.find(v.id);
            check(b.hold(v)>0&&parcels(b,A)==supply&&parcels(b,B)==4000,"hold counted on shoulders");
            check(b.cancel(v,A)&&parcels(b,A)==supply+11000,"returned to shore");
            var salt=b.market().pack(A).get(0);
            check(b.trade(A,b.market().revision,7,Good.SALT,salt.serial(),salt.cord())==Result.SOLD&&
                    parcels(b,A)==supply,"sold goods");
            reopen(b);
        }
    }
    public static void main(String[] args){
        curve();modifiers();goods();
        System.out.println("RoadLoadCheck: "+checks+" checks passed");
    }
}
