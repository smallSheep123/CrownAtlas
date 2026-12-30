package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.VoyageBook.LinePay.*;
import static cn.crownatlas.MooringPass.*;
import static java.lang.Math.*;

public final class LineReceiptCheck {
    private static final UUID SAILOR=new UUID(331,17),OTHER=new UUID(661,17);
    private static int checks;
    private static void check(boolean good){
        if(!good)throw new AssertionError("line receipt #"+checks);
        checks++;
    }
    private static void locked(CompoundTag t){
        var b=VoyageBook.read(t.copy());
        check(b.locked()&&b.save(new CompoundTag()).equals(t));
    }
    private static void at(ShipRecord v,SeaEncounterRoute.Site mark){
        var c=v.course;
        var leg=SailingLane.between(c.from(),c.to());
        var p=leg.at(mark.along());
        v.stage=ShipRecord.Stage.SAILING;
        v.sailingTicks=mark.along()*2L;
        v.course=new VesselCourse(c.from(),c.to(),mark.along(),p.x(),p.z(),p.yaw(),0,0,false,0,true);
    }
    private static void setup(VoyageBook b,int base){
        if(base==1)return;
        var g=Good.SALT;
        b.atMarket(0);
        check(b.trade(OTHER,0,6,g,0,Cord.BLUE)==Result.BOUGHT);
        if(base==3){
            var bale=b.market().pack(OTHER).get(0);
            check(b.trade(OTHER,b.market().revision,7,g,bale.serial(),Cord.RED)==Result.SOLD);
        }
    }
    private static void turnBack(){
        var b=new VoyageBook();
        var v=new ShipRecord(6);
        check(b.offer(v)&&b.bookPassage(v,SAILOR,ShipRecord.Job.CAPTAIN,7));
        var site=SeaEncounterRoute.sites(6,7).get(1);
        v.stage=ShipRecord.Stage.SAILING;
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<site.along()+6){
            v.course=v.course.tick();
            check(++v.sailingTicks<12000&&!v.course.anchor());
        }
        check(b.recover(v,SAILOR,site)==PAID);
        long money=b.coins(SAILOR);
        // Turn away from the port-hand skiff. The real wheel takes 267
        // ticks at full rudder before the order to straighten out.
        v.course=v.course.order(true,2,1,false);
        for(int i=0;i<470;i++){
            if(i==267)v.course=v.course.order(true,2,0,false);
            v.course=v.course.tick();v.sailingTicks++;v.atWheel++;
            check(!v.course.anchor());
        }
        check(v.course.progress()+SeaEncounterRoute.SIGHT<site.along());
        var tag=b.save(new CompoundTag());
        var copy=VoyageBook.read(tag.copy());
        var saved=copy.find(v.id);
        System.out.printf("RECEIPT_TURN site=%d progress=%.3f ticks=%d locked=%s%n",
                site.along(),v.course.progress(),v.sailingTicks,copy.locked());
        check(!copy.locked()&&saved!=null&&saved.salvaged==v.salvaged&&copy.coins(SAILOR)==money);
        saved.course=saved.course.order(false,2,0,false);
        for(int i=0;i<1800&&saved.course.progress()<site.along();i++){
            saved.course=saved.course.tick();saved.sailingTicks++;
            check(!saved.course.anchor());
        }
        check(MooringPass.at(saved.course)==site&&copy.recover(saved,SAILOR,site)==REJECTED&&
                copy.coins(SAILOR)==money);
        var tooSoon=tag.copy();
        tooSoon.getList("vessels",Tag.TAG_COMPOUND).getCompound(0).putLong("time",500);
        locked(tooSoon);
    }
    public static void main(String[] args){
        turnBack();
        int jobs=0,saves=0,refused=0;
        for(int from=4;from<=8;from++)for(int to=4;to<=8;to++){
            var sites=SeaEncounterRoute.sites(from,to);
            if(sites.isEmpty())continue;
            for(int schema=1;schema<=3;schema++)for(var job:ShipRecord.Job.values()){
                var b=new VoyageBook();
                setup(b,schema);
                var v=new ShipRecord(from);
                check(b.offer(v)&&b.bookPassage(v,SAILOR,job,to));
                long cash=b.coins(SAILOR);
                jobs++;
                check(b.save(new CompoundTag()).getInt("version")==schema);
                check(b.recover(v,SAILOR,sites.get(0))==REJECTED);
                for(var site:sites){
                    at(v,site);
                    var f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
                    check(MooringPass.at(v.course)==site&&approach(site,v.course));
                    check(onRail(f,site.side(),f.wx(site.side()*3,.6),f.wz(site.side()*3,.6)));
                    check(!onRail(f,site.side(),f.wx(site.side()*2,.6),f.wz(site.side()*2,.6)));
                    check(cue(22,14,2,22,.53,0,.847,true)==Cue.PREPARE_LINE);
                    check(cue(16,14,2,16,.53,0,.847,true)==Cue.CAST_LINE);
                    check(cue(16,14,2,16,-1,0,0,true)==Cue.AIM_AT_MARK);
                    check(cue(16,14,2,16,.53,0,.847,false)==Cue.RAIL);
                    check(cue(-18,14,2,-18,.53,0,-.847,true)==Cue.DISTANT);
                    var fake=new SeaEncounterRoute.Site(site.index(),site.along(),site.side(),0,0,0);
                    check(b.recover(v,OTHER,site)==REJECTED&&b.recover(v,SAILOR,fake)==REJECTED);
                    check(b.recover(v,SAILOR,site)==PAID);
                    cash++;
                    for(int i=0;i<12;i++){
                        check(b.recover(v,SAILOR,site)==REJECTED&&b.coins(SAILOR)==cash);
                        refused++;
                    }
                    var tag=b.save(new CompoundTag());
                    check(tag.getInt("version")==4&&tag.getInt("base")==schema);
                    var copy=VoyageBook.read(tag.copy());
                    var restored=copy.find(v.id);
                    check(!copy.locked()&&restored!=null&&copy.coins(SAILOR)==cash);
                    check(copy.save(new CompoundTag()).equals(tag));
                    b=copy;v=restored;saves++;
                    check(b.recover(v,SAILOR,site)==REJECTED);
                    check(!b.cancel(v,SAILOR)&&!b.settle(v,SAILOR));
                    if(jobs==1&&site.index()==0){
                        var wrong=tag.copy();wrong.remove("base");locked(wrong);
                        wrong=tag.copy();wrong.putInt("version",1);wrong.remove("base");locked(wrong);
                        for(int mask:new int[]{0,-1,3,32,256}){
                            wrong=tag.copy();wrong.getList("vessels",Tag.TAG_COMPOUND)
                                .getCompound(0).putInt("salvaged",mask);
                            locked(wrong);
                        }
                    }
                }
                var l=SailingLane.between(from,to);
                var end=l.at(l.length());
                v.course=new VesselCourse(from,to,l.length(),end.x(),end.z(),end.yaw(),0,0,false,0,true);
                v.stage=ShipRecord.Stage.ARRIVAL;
                int pay=v.wage();
                check(b.settle(v,SAILOR)&&b.coins(SAILOR)==cash+pay);
                check(v.salvaged==0&&b.save(new CompoundTag()).getInt("version")==schema);
                check(b.bookPassage(v,SAILOR,ShipRecord.Job.HAND,from));
                var site=SeaEncounterRoute.sites(to,from).get(0);
                at(v,site);
                b.credit(SAILOR,Long.MAX_VALUE-b.coins(SAILOR));
                check(b.recover(v,SAILOR,site)==FULL&&b.coins(SAILOR)==Long.MAX_VALUE);
                check(b.recover(v,SAILOR,site)==REJECTED);
            }
        }
        check(jobs==72&&saves==288&&refused==3456);
        System.out.println("LINE_RECEIPT_OK jobs="+jobs+" saves="+saves+" replay="+refused+" checks="+checks);
    }
}
