package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.ShipRecord.Stage;

public final class SoundingLedgerCheck {
    private static final UUID OWNER=new UUID(12,23);
    private static int reloads,checks,awards;
    private static void check(boolean test){if(!test)throw new AssertionError("sounding ledger "+checks);checks++;}
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var buf=new ByteArrayOutputStream();
        NbtIo.write(b.save(new CompoundTag()),new DataOutputStream(buf));
        var copy=VoyageBook.read(NbtIo.read(new DataInputStream(new ByteArrayInputStream(buf.toByteArray()))));
        check(!copy.locked());reloads++;return copy;
    }
    private static void corrupt(VoyageBook b,int at){
        var tag=b.save(new CompoundTag());
        var vessel=tag.getList("vessels",Tag.TAG_COMPOUND).getCompound(0);
        vessel.putInt("soundingAt",at);
        try{new ShipRecord(vessel);throw new AssertionError("forged station");}
        catch(IllegalArgumentException invalid){check(invalid.getMessage().equals("invalid sounding station"));}
    }
    // One player has a paid lead and salvage, another has a coast escort.
    // Settling either itinerary must preserve the other player's version.
    private static void mixed(int base,boolean first)throws IOException{
        var b=new VoyageBook();
        var buyer=new UUID(2,11);var captain=new UUID(3,11);
        if(base>1){
            b.atMarket(0);
            check(b.trade(buyer,0,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT);
            if(base==3){
                var bale=b.market().pack(buyer).get(0);
                check(b.trade(buyer,b.market().revision,7,Freight.Good.SALT,bale.serial(),
                        Freight.Cord.RED)==Freight.Result.SOLD);
            }
        }
        var lead=new ShipRecord(8);var escort=new ShipRecord(4);
        check(b.offer(lead)&&b.bookPassage(lead,OWNER,ShipRecord.Job.HAND,7));
        check(b.offer(escort)&&b.bookPassage(escort,captain,ShipRecord.Job.CAPTAIN,5));
        check(b.protect(escort,captain,true));
        lead.load=1;lead.stage=Stage.SAILING;lead.course=lead.course.order(false,2,0,false);
        while(lead.course.progress()<370&&lead.sailingTicks<2000){
            lead.course=lead.course.tick();lead.sailingTicks++;
        }
        check(lead.sounding.earn(lead));
        var site=SeaEncounterRoute.sites(8,7).get(0);
        while(lead.course.progress()<site.along()&&lead.sailingTicks<50000){
            lead.course=lead.course.tick();lead.sailingTicks++;
        }
        check(b.recover(lead,OWNER,site)==VoyageBook.LinePay.PAID);
        var tag=b.save(new CompoundTag());
        check(tag.getInt("version")==6&&tag.getInt("base")==base);
        b=reload(b);lead=b.find(lead.id);escort=b.find(escort.id);
        check(lead.sounding.pay()==1&&lead.salvaged!=0&&escort.protection);
        check(b.recover(lead,OWNER,site)==VoyageBook.LinePay.REJECTED);
        if(first)check(b.cancel(escort,captain));
        check(b.save(new CompoundTag()).getInt("version")==6);
        var l=SailingLane.between(8,7);var end=l.at(l.length());
        lead.stage=Stage.ARRIVAL;
        lead.course=new VesselCourse(8,7,l.length(),end.x(),end.z(),end.yaw(),0,0,false,0,true);
        lead.sailingTicks=(long)l.length()*3;
        lead.stations=3;lead.work=9;
        check(!b.settle(lead,OWNER)&&b.coins(OWNER)==7);
        lead.load=0;lead.delivered=1;
        b=reload(b);lead=b.find(lead.id);
        check(lead.wage()==17&&b.settle(lead,OWNER)&&b.coins(OWNER)==24);
        check(!b.settle(lead,OWNER)&&b.save(new CompoundTag()).getInt("version")== (first?base:5));
        if(!first)check(b.cancel(b.find(escort.id),captain));
        var result=b.save(new CompoundTag());
        check(result.getInt("version")==base&&!result.contains("base"));
        check(reload(b).coins(OWNER)==24);
    }
    private static void trial(int from,int to,ShipRecord.Job job,boolean abandon)throws IOException{
        var b=new VoyageBook();
        var v=new ShipRecord(from);
        check(b.offer(v)&&b.bookPassage(v,OWNER,job,to));
        long balance=b.coins(OWNER);
        check(!v.sounding.earn(v)&&!v.write().contains("soundingAt"));
        b=reload(b);v=b.find(v.id);
        check(v.sounding.pay()==0);
        v.stage=Stage.SAILING;v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<400&&v.sailingTicks<2000){
            v.course=v.course.tick();v.sailingTicks++;
            if(v.course.progress()<Sounding.MIN)check(!v.sounding.earn(v));
        }
        var at=v.course;
        v.course=at.halt();
        check(!v.sounding.earn(v));v.course=at;
        boolean hand=job==ShipRecord.Job.HAND;
        check(v.sounding.earn(v)==hand);
        check(!v.sounding.earn(v)&&v.wage()==0&&b.coins(OWNER)==balance);
        corrupt(b,18);corrupt(b,2000);
        if(!hand)corrupt(b,395);
        b=reload(b);v=b.find(v.id);v.course=at;
        check(!v.sounding.active()&&v.sounding.pay()==(hand?1:0)&&!v.sounding.earn(v));
        if(abandon){
            check(b.forfeit(v,OWNER)&&b.coins(OWNER)==balance&&!b.settle(v,OWNER));
            check(reload(b).contract(OWNER)==null);return;
        }
        v.stage=Stage.ARRIVAL;
        var l=SailingLane.between(from,to);var end=l.at(l.length());
        v.course=new VesselCourse(from,to,l.length(),end.x(),end.z(),end.yaw(),0,0,false,0,true);
        v.sailingTicks=(long)l.length()*3;
        int wage=switch(job){case HAND->5;case CAPTAIN->6;case WATCH->5;case PASSAGE->0;};
        b=reload(b);v=b.find(v.id);
        check(v.wage()==wage&&!b.settle(v,new UUID(0,1))&&b.settle(v,OWNER));
        check(!b.settle(v,OWNER)&&b.coins(OWNER)==balance+wage);
        check(v.sounding.pay()==0&&b.bookPassage(v,OWNER,job,from)&&v.sounding.pay()==0);
        if(hand)awards++;
    }
    public static void main(String[] args)throws IOException{
        for(int base=1;base<=3;base++)for(boolean first:new boolean[]{true,false})mixed(base,first);
        for(int leg:new int[]{45,54,67,76,78,87})for(var job:ShipRecord.Job.values())
            for(boolean abandon:new boolean[]{false,true})trial(leg/10,leg%10,job,abandon);
        System.out.printf("SOUNDING_LEDGER checks=%d reloads=%d paid=%d%n",checks,reloads,awards);
    }
}
