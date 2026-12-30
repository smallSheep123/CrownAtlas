package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.BridgeConsignment.Stage.*;
import static cn.crownatlas.EscortLedger.*;

public final class BridgeJourneyCheck {
    private static int checks,reads,paths;
    private static final UUID OWNER=new UUID(1,1),MARE=new UUID(2,1);
    private static void check(boolean passed,String what){
        if(!passed)throw new AssertionError(what);
        checks++;
    }
    private static VoyageBook fresh(){
        var v=new VoyageBook();
        v.credit(OWNER,10);
        check(v.mounts.buy(v,OWNER,MARE,16),"mount");
        check(v.coins(OWNER)==4,"fare");
        return v;
    }
    private static VoyageBook reload(VoyageBook v)throws Exception{
        var tag=v.save(new CompoundTag());
        check(tag.getInt("version")==12&&tag.getInt("beforeBridge")==11,"outer");
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        var read=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!read.locked()&&MARE.equals(read.mounts.owned(OWNER))&&read.coins(OWNER)==v.coins(OWNER),"stable survives");
        check(tag.equals(read.save(new CompoundTag())),"changed on read");
        var old=v.bridge.journey.trip();
        var restored=read.bridge.journey.trip();
        check(old.snapshot().equals(restored.snapshot())&&old.ticket()!=restored.ticket(),"reopened stale ticket");
        reads++;
        return read;
    }
    private static void run(int guards,int mode,boolean rescue,boolean robbery)throws Exception{
        var v=fresh();
        var j=v.bridge.journey;
        check(!j.schedule(539,1100,guards,false)&&!j.schedule(540,1100,guards,true),"early / paid escort");
        check(j.schedule(540,1100,guards,false)&&!j.schedule(541,1101,guards,false),"one loading");
        check(!j.tick(720,1250,guards,true,true)&&j.trip().progress()==0,"loading delay");
        var id=j.trip().plan().batch();
        v=reload(v);j=v.bridge.journey;
        int pauses=0;
        boolean rescued=false,taken=false,held=false,leaving=false;
        for(int t=840;t<6000&&!j.finished();t++){
            boolean local=switch(mode){
                case 0->false;
                case 1->true;
                case 2->t%65<29;
                default->false;
            };
            if(mode==3&&t%20!=0)continue;
            if(robbery&&j.trip().stage()==INTERCEPTED)local=true;
            int camp=rescued?0:guards;
            boolean reached=!local||t%17!=2;
            var prior=j.trip();
            long step=prior.progress();
            long request=j.request(t);
            check(Math.abs(step-request)<=1,"skip a stride");
            long clock=t+700;
            j.tick(t,clock,camp,local,reached);
            if(prior.stage()!=INTERCEPTED&&local&&!reached){
                check(j.trip().progress()==step,"blocked");
                pauses++;
            }
            if(t%360==0&&mode!=3){
                v=reload(v);j=v.bridge.journey;
            }
            if(j.trip().stage()==INTERCEPTED){
                if(!held){
                    held=true;
                    var old=j.trip().ticket();
                    v=reload(v);j=v.bridge.journey;
                    check(!j.take(old,t),"load replay");
                }
                if(t>=j.deadline()-520){
                    if(rescue)rescued=true;
                    if(robbery&&!taken){
                        var ticket=j.trip().ticket();
                        check(!fresh().bridge.take(v,OWNER,ticket,t)&&v.coins(OWNER)==4,"foreign batch");
                        check(v.bridge.take(v,OWNER,ticket,t)&&!v.bridge.take(v,OWNER,ticket,t)&&
                                j.robbed()&&v.coins(OWNER)==6,"once at the hold");
                        v=reload(v);j=v.bridge.journey;
                        check(j.robbed()&&!v.bridge.take(v,OWNER,ticket,t)&&v.coins(OWNER)==6,"save after theft");
                        taken=true;
                    }
                }
            }
            if(j.trip().stage()==RETURNING&&!leaving){
                leaving=true;v=reload(v);j=v.bridge.journey;
            }
            check(id.equals(j.trip().plan().batch()),"swapped batch");
            check(j.trip().stolen()+j.trip().ledger().cart().units()+j.trip().sold()==4,"physical stock");
            check(j.trip().ledger().cart().coins()+j.trip().ledger().source().coins()+
                    j.trip().ledger().destination().coins()==12,"silver");
            if(j.finished())check(!j.tick(t+1,clock+1,camp,local,true),"replayed sale");
        }
        check(j.finished()&&(mode!=1||pauses>0),"stalled");
        boolean back=(guards>=2&&!rescue)||robbery;
        check(j.trip().stage()==(back?RETREATED:DELIVERED),"result");
        check(j.trip().sold()==(back?0:guards==1&&!rescue?3:4),"amount");
        check(held==(guards>0)&&taken==robbery&&rescued==rescue,"gate");
        check(!j.schedule(6000,6000,guards,false),"second dispatch");
        check(j.quote(7100,2)==2&&j.tomorrow(7100,2)==(back?3:1),"notice");
        int purse=robbery?6:4;
        check(v.escorts.revision==0&&v.escorts.view(OWNER).delivered==0&&v.coins(OWNER)==purse,"no personal receipt");
        v=reload(v);j=v.bridge.journey;
        int price=back?3:1;
        check(j.quote(24001,2)==price&&j.quote(48001,2)==2,"daily board");
        check(v.escorts.act(v,OWNER,Place.FARM,Act.FOOD,0,0,purse,24001,2,true)==Answer.CHANGED,"stale sale");
        check(v.escorts.act(v,OWNER,Place.FARM,Act.FOOD,0,0,purse,24001,price,true)==Answer.OK,"current sale");
        check(v.coins(OWNER)==purse-price,"paid");
        v=reload(v);j=v.bridge.journey;
        check(j.schedule(6090,24100,guards,false)&&!id.equals(j.trip().plan().batch()),"next day");
        boolean detour=back||guards==1&&!rescue;
        check(j.trip().plan().woods()==detour,"after loss");
        for(int t=6400;t<10600&&!j.finished();t+=20)j.tick(t,t+18400,guards,false,true);
        check(j.finished()&&(!detour||j.trip().sold()==4),"second trip");
        reload(v);
        paths++;
    }
    // An observer keeps the previous pair visible through a short night.
    // New freight may be booked, never transported by the empty return walk.
    private static void rollover(int guards)throws Exception{
        var v=fresh();
        var j=v.bridge.journey;
        check(j.schedule(540,1100,guards,false),"yesterday's wagon");
        for(int t=840;t<6000&&!j.finished();t+=20)j.tick(t,t+700,guards,false,false);
        var old=j.trip();
        boolean back=old.stage()==RETREATED;
        check(j.finished()&&back==(guards>=2),"completed at correct station");
        var at=new BridgePartyPath(old.plan().woods(),back,old.plan().metres(old.progress()),0);
        var parked=BridgeParty.depotLeg(old.plan().batch(),at,false);
        check(!parked.grain()&&parked.metres()==at.metres()&&BridgeParty.atDepot(at)==back,"unloaded at actual feet");
        check(j.schedule(6000,24100,guards,false)&&!j.schedule(6020,24120,guards,false),"one morning dispatch");
        var next=j.trip().plan();
        check(!next.batch().equals(old.plan().batch())&&next.crew().equals(old.plan().crew()),"same drover, new receipt");
        int t=6000;
        while(!BridgeParty.atDepot(at)){
            var empty=BridgeParty.depotLeg(old.plan().batch(),at,true);
            check(empty.returning()&&!empty.grain()&&empty.trip().equals(old.plan().batch()),"unpaid return");
            var aligned=at.align(empty.woods(),true);
            var step=aligned.step(empty.metres(),0);
            check(step.metres()<at.metres()&&at.metres()-step.metres()<.141&&++t<8200,"walk to depot");
            at=step;
            j.tick(t,t+18100,guards,true,false);
            check(j.trip().progress()==0&&j.trip().sold()==0&&j.trip().stolen()==0,"no second cargo movement");
            if(t==6600){v=reload(v);j=v.bridge.journey;}
        }
        var load=at.align(next.woods(),false);
        for(boolean mule:new boolean[]{false,true}){
            var feet=at.mark(mule);
            check(BridgePartyPath.onMark(load.mark(mule),feet.x(),feet.z()),"new batch starts at the same feet");
        }
        t=(int)Math.max(t,next.departure())+1;
        check(j.tick(t,t+18100,guards,true,true)&&j.trip().progress()==1,"first paid step");
        for(;t<12000&&!j.finished();t+=20)j.tick(t,t+18100,guards,false,false);
        check(j.finished()&&j.trip().sold()==4&&v.coins(OWNER)==4,"one new sale, no personal receipt");
        var tag=reload(v).save(new CompoundTag());
        check(tag.getCompound("bridgeRoad").getCompound("price").getLong("serial")==2,"two daily settlements");
    }
    private static void damaged(){
        var v=fresh();
        var old=v.save(new CompoundTag());
        check(old.getInt("version")==11&&!VoyageBook.read(old).locked(),"upgrade stable");
        var j=v.bridge.journey;
        j.schedule(540,1500,3,false);
        for(int i=0;i<8;i++){
            var tag=v.save(new CompoundTag());
            var row=tag.getCompound("bridgeRoad");
            switch(i){
                case 0->tag.remove("beforeBridge");
                case 1->tag.remove("bridgeRoad");
                case 2->row.putLong("deadline",33);
                case 3->row.putBoolean("taken",true);
                case 4->row.getCompound("price").putLong("serial",8);
                case 5->row.getCompound("shipment").putUUID("batch",UUID.randomUUID());
                case 6->row.putLong("morning",-1);
                case 7->tag.putInt("beforeBridge",10);
            }
            try{
                new BridgeJourney().unwrap(tag);
                check(i==7,"bad ledger accepted "+i);
            }catch(IllegalArgumentException e){check(i!=7,"wrong layer");}
            if(i==0||i==7){
                var invalid=VoyageBook.read(tag);
                check(invalid.locked()&&tag.equals(invalid.save(new CompoundTag())),"preserve bad book");
            }
        }
    }
    public static void main(String[] args)throws Exception{
        for(int mode=0;mode<4;mode++)for(int g=0;g<=3;g++){
            run(g,mode,false,false);
            if(g>0){
                run(g,mode,true,false);
                run(g,mode,false,true);
            }
        }
        rollover(0);rollover(1);rollover(3);
        damaged();
        System.out.println("BRIDGE_JOURNEY_OK paths="+paths+" checks="+checks+" reloads="+reads);
    }
}
