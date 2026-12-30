package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.Rations.*;
import static cn.crownatlas.Rations.Action.*;
import static cn.crownatlas.Rations.Kind.*;
import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Offline transactions only. Real compressed NBT, player purses, cargo quotes,
 * shoulder packing and all voyage receipt versions. No Minecraft level. */
public final class RationCheck {
    private RationCheck(){}
    static UUID user(int i){return new UUID(713,i+1);}
    static final UUID A=user(0),B=user(1),C=user(2);
    static int checks,binary,refused,trips,wire;
    static void test(boolean ok,String note){
        if(!ok)throw new AssertionError(note+" at "+checks);
        checks++;
    }
    static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    static CompoundTag round(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        var copy=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        test(copy.equals(t),"binary change");binary++;
        return copy;
    }
    static VoyageBook reload(VoyageBook b)throws IOException{
        var tag=round(save(b));
        var copy=VoyageBook.read(tag);
        test(!copy.locked(),"unexpected lock "+tag);
        return copy;
    }
    static void act(VoyageBook b,UUID p,Kind kind,long t,Action action,Action result){
        var r=b.rations;
        String vendor=action==GIVE?DESTINATION:kind.seller;
        long rev=r.revision(),batch=r.day(t),cash=b.coins(p);
        var state=save(b);
        var got=r.commit(b,p,vendor,true,t,action,rev,batch,cash);
        test(got==result,"expected "+result+" got "+got);
        if(!result.enabled()){
            test(save(b).equals(state),"refusal changed the purse");
            return;
        }
        test(r.revision()==rev+1&&b.coins(p)==cash+action.delta(),"money");
        var paid=save(b);
        for(int i=0;i<4;i++){
            test(r.commit(b,p,vendor,true,t,action,rev,batch,cash)==STALE,"replay "+action);
            test(save(b).equals(paid),"replayed money");
        }
    }
    static void daily()throws IOException{
        var b=new VoyageBook();var r=b.rations;
        test(b.coins(A)==6&&r.left(APPLE,0)==STOCK&&save(b).getInt("version")==1,"opening");
        test(r.commit(b,A,APPLE.seller,false,5,BUY,0,0,6)==CLOSED,"closed");
        test(r.commit(b,A,"harbour/5",true,5,BUY,0,0,6)==STALE,"wrong seller");
        test(r.commit(b,A,APPLE.seller,true,5,BUY,0,0,5)==STALE,"cash quote");
        test(r.commit(b,A,APPLE.seller,true,TURN,BUY,0,0,6)==STALE,"new day");
        test(r.commit(b,A,APPLE.seller,true,5,GIVE,0,0,6)==STALE,"invented action");
        test(r.commit(new VoyageBook(),A,APPLE.seller,true,5,BUY,0,0,6)==STALE,"wrong save");
        test(save(b).getInt("version")==1,"read-only opening changed version");
        act(b,A,APPLE,10,BUY,BUY);
        b=reload(b);
        test(b.rations.left(APPLE,11)==3&&b.coins(A)==5&&b.coins(B)==6,"independent");
        act(b,A,BREAD,11,BUY,CARRY);act(b,A,BREAD,11,RETURN,CARRY);
        act(b,B,APPLE,12,GIVE,STALE);act(b,B,APPLE,12,RETURN,STALE);
        var old=b.rations;
        test(old.commit(b,A,APPLE.seller,false,12,RETURN,old.revision(),0,5)==CLOSED,"late refund");
        act(b,A,APPLE,13,RETURN,RETURN);
        test(b.coins(A)==6&&b.rations.left(APPLE,13)==4,"refund stock");
        b=reload(b);
        act(b,A,APPLE,14,RETURN,STALE);
        for(int i=0;i<4;i++)act(b,user(i),APPLE,50+i,BUY,BUY);
        act(b,user(4),APPLE,99,BUY,EMPTY);
        act(b,A,APPLE,100,GIVE,GIVE);
        act(b,A,APPLE,101,BUY,DONE);
        act(b,A,BREAD,102,BUY,BUY);
        act(b,A,BREAD,103,GIVE,GIVE);
        b=reload(b);
        test(b.coins(A)==10&&b.rations.left(APPLE,TURN-1)==0&&b.rations.left(BREAD,TURN-1)==3,"same day");
        test(b.rations.left(APPLE,TURN)==4,"fresh shelf");
        act(b,user(4),APPLE,TURN,BUY,BUY);
        act(b,B,APPLE,TURN+1,RETURN,RETURN);
        test(b.coins(B)==6&&b.rations.left(APPLE,TURN+1)==3,"old refund overstock");
        act(b,C,APPLE,TURN+2,GIVE,GIVE);
        act(b,C,APPLE,TURN+3,BUY,DONE);
        b=reload(b);
        test(b.rations.left(APPLE,TURN+3)==3&&b.coins(C)==8,"old delivery counted today twice");
        act(b,user(3),APPLE,TURN*11000L,GIVE,GIVE);
        test(b.coins(user(3))==8&&b.rations.left(APPLE,0)==4,"long absence");
        act(b,user(3),APPLE,0,BUY,DONE);
        b.credit(user(8),-6);
        act(b,user(8),BREAD,TURN*12000L,BUY,POOR);
        act(b,A,BREAD,TURN*12000L,BUY,BUY);
        b.credit(A,Long.MAX_VALUE-b.coins(A));
        act(b,A,BREAD,TURN*12000L,GIVE,OVERFLOW);act(b,A,BREAD,TURN*12000L,RETURN,OVERFLOW);
        b=reload(b);b.credit(A,-3);
        act(b,A,BREAD,TURN*12000L,GIVE,GIVE);
        test(b.coins(A)==Long.MAX_VALUE,"upper coin limit");
    }
    static void cargo(VoyageBook b,UUID who,Freight.Result expected){
        var f=b.atMarket(0);
        test(b.trade(who,f.revision,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==expected,"freight "+expected);
    }
    static void shoulders()throws IOException{
        var b=new VoyageBook();
        cargo(b,A,Freight.Result.BOUGHT);cargo(b,A,Freight.Result.BOUGHT);
        act(b,A,BREAD,10,BUY,FULL);
        act(b,B,BREAD,11,BUY,BUY);cargo(b,B,Freight.Result.BOUGHT);
        cargo(b,B,Freight.Result.FULL);
        b=reload(b);
        test(b.market().pack(A).size()==2&&b.market().pack(B).size()==1&&b.coins(B)==3,"two shoulders");
        var bale=b.market().pack(B).get(0);
        test(b.trade(B,b.market().revision,7,Freight.Good.SALT,bale.serial(),Freight.Cord.BLUE)==Freight.Result.SOLD,"ordinary sale");
        test(b.coins(B)==8&&b.rations.ticket(B).kind()==BREAD,"sale lost order");
        act(b,B,BREAD,14,GIVE,GIVE);test(b.coins(B)==11,"sale plus provisions");
        for(Kind k:Kind.values()){
            var r=new VoyageBook();
            act(r,A,k,30,BUY,BUY);
            int marker=r.rations.emblem(A);
            for(int i=0;i<(1<<17);i++){
                int both=i|marker,bystander=visible(both);
                test(freight(both)==i&&parcel(both)==k&&parcel(bystander)==k&&
                        freight(bystander)==Freight.worn(i),"receipt bits");
            }
        }
    }
    static void passage(ShipRecord.Job job,boolean abandon)throws IOException{
        var b=new VoyageBook();
        act(b,A,BREAD,60,BUY,BUY);cargo(b,A,Freight.Result.BOUGHT);
        var v=new ShipRecord(6);
        test(b.offer(v)&&b.bookPassage(v,A,job,7),"commission");
        int fare=job==PASSAGE?3:0;
        test(b.coins(A)==3-fare&&b.onFoot(A)==0&&b.hold(v)>0&&b.rations.ticket(A)!=null,"deck");
        b=reload(b);v=b.find(v.id);
        test(b.cancel(v,A)&&b.coins(A)==3&&b.rations.ticket(A)!=null,"cancel");
        test(b.bookPassage(v,A,job,7),"rebook");
        v.stage=SAILING;v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<420&&v.sailingTicks<2200){v.course=v.course.tick();v.sailingTicks++;}
        test(v.course.progress()>410,"travel");
        b=reload(b);v=b.find(v.id);
        test(v.stage==SAILING&&b.coins(A)==3-fare&&b.rations.ticket(A).kind()==BREAD,"floating");
        long finalCash=b.coins(A);
        if(abandon){
            test(b.forfeit(v,A)&&b.coins(A)==finalCash,"abandon");
        }else{
            var lane=SailingLane.between(6,7);var end=lane.at(lane.length());
            v.course=new VesselCourse(6,7,lane.length(),end.x(),end.z(),end.yaw(),0,0,false,0,true);
            v.sailingTicks=(long)lane.length()*3;v.stage=ARRIVAL;
            b=reload(b);v=b.find(v.id);
            int wage=v.wage();finalCash+=wage;
            test(b.settle(v,A)&&b.coins(A)==finalCash&&!b.settle(v,A),"pay once");
        }
        b=reload(b);
        test(b.onFoot(A)>0&&b.market().pack(A).size()==1&&b.rations.ticket(A)!=null,"relanded");
        act(b,A,BREAD,999999,GIVE,GIVE);
        test(b.coins(A)==finalCash+PAY&&b.onFoot(A)>0&&b.rations.ticket(A)==null,"unrelated wages");
        trips++;
    }
    static VoyageBook legacy(int base,int ver)throws IOException{
        var b=new VoyageBook();
        if(base>=2)cargo(b,C,Freight.Result.BOUGHT);
        if(base==3)test(b.trade(C,b.market().revision,7,Freight.Good.SALT,b.market().pack(C).get(0).serial(),Freight.Cord.BLUE)==Freight.Result.SOLD,"freight sold");
        if(ver==5){
            var escort=new ShipRecord(4);
            test(b.offer(escort)&&b.bookPassage(escort,B,CAPTAIN,5)&&b.protect(escort,B,true),"escort");
        }
        if(ver==4||ver==6){
            var v=new ShipRecord(8);
            test(b.offer(v)&&b.bookPassage(v,B,HAND,7),"work");
            v.stage=SAILING;v.course=v.course.order(false,2,0,false);
            var site=SeaEncounterRoute.sites(8,7).get(0);
            while(v.course.progress()<site.along()&&v.sailingTicks<50000){v.course=v.course.tick();v.sailingTicks++;}
            if(ver==4)test(b.recover(v,B,site)==VoyageBook.LinePay.PAID,"salvage");
            else test(v.sounding.earn(v),"lead");
        }
        var old=save(b);
        test(old.getInt("version")==ver&&!old.contains(KEY)&&!old.contains("shipping"),"unmodified "+ver);
        b=reload(b);
        test(save(b).getInt("version")==ver,"changed version");
        act(b,A,APPLE,10,BUY,BUY);
        var tag=save(b);
        test(tag.getInt("version")==7&&tag.getInt("shipping")==ver&&old.getInt("base")==tag.getInt("base"),"wrapper");
        var next=reload(b);
        test(next.rations.ticket(A)!=null&&next.coins(A)==5&&next.coins(B)==b.coins(B)&&next.coins(C)==b.coins(C),"other players");
        act(next,A,APPLE,99999,RETURN,RETURN);
        test(next.coins(A)==6&&save(reload(next)).getInt("shipping")==ver,"wrapped repayment");
        return next;
    }
    static void refuse(CompoundTag good,Consumer<CompoundTag> breakIt)throws IOException{
        var corrupt=good.copy();breakIt.accept(corrupt);
        test(!corrupt.equals(good),"empty corruption");
        var b=VoyageBook.read(round(corrupt));
        test(b.locked()&&save(b).equals(corrupt),"unsafe recovery");
        test(b.rations.commit(b,A,APPLE.seller,true,10,BUY,b.rations.revision(),0,b.coins(A))==LOCKED,"locked purchase");
        test(save(b).equals(corrupt),"changed backup");
        refused++;
    }
    static ListTag records(CompoundTag tag,String key){return tag.getCompound(KEY).getList(key,Tag.TAG_COMPOUND);}
    static void bad()throws IOException{
        var b=new VoyageBook();
        act(b,A,APPLE,10,BUY,BUY);act(b,B,BREAD,12,BUY,BUY);act(b,B,BREAD,13,GIVE,GIVE);
        var good=save(b);
        refuse(good,t->t.remove("shipping"));
        refuse(good,t->t.putInt("shipping",7));
        refuse(good,t->t.putInt("shipping",3));
        refuse(good,t->t.putInt("version",1));
        refuse(good,t->t.putInt("version",8));
        refuse(good,t->t.remove(KEY));
        refuse(good,t->t.getCompound(KEY).remove("bags"));
        refuse(good,t->t.getCompound(KEY).remove("visits"));
        refuse(good,t->t.getCompound(KEY).putLong("revision",4));
        refuse(good,t->t.getCompound(KEY).putLong("batch",-1));
        refuse(good,t->t.remove("purses"));
        refuse(good,t->records(t,"bags").add(records(t,"bags").getCompound(0).copy()));
        refuse(good,t->records(t,"bags").getCompound(0).putString("kind","other"));
        refuse(good,t->records(t,"bags").getCompound(0).putLong("serial",0));
        refuse(good,t->records(t,"bags").getCompound(0).putLong("batch",1));
        refuse(good,t->records(t,"bags").getCompound(0).putUUID("owner",C));
        refuse(good,t->records(t,"visits").getCompound(0).putInt("flags",4));
        refuse(good,t->records(t,"visits").getCompound(0).putInt("flags",0));
        refuse(good,t->records(t,"visits").add(records(t,"visits").getCompound(0).copy()));
    }
    static void concurrent()throws IOException{
        var b=new VoyageBook();var r=b.rations;
        var offer=new Offer(APPLE,BUY,6,4,73);
        act(b,B,BREAD,14,BUY,BUY);
        test(r.currentQuote(A,offer,null,0,14)==1,"other counter invalidated a quote");
        test(r.commit(b,A,APPLE.seller,true,14,BUY,r.currentQuote(A,offer,null,0,14),0,6)==BUY,"independent checkout");
        test(r.currentQuote(C,offer,null,0,14)==0,"changed stock quote");
        var ticket=r.ticket(A);
        var back=new Offer(APPLE,RETURN,5,3,74);
        act(b,B,BREAD,15,RETURN,RETURN);
        test(r.commit(b,A,APPLE.seller,true,TURN+20,RETURN,r.currentQuote(A,back,ticket,2,TURN+20),0,5)==RETURN,
                "old ticket could not cross midnight");
        act(b,A,APPLE,TURN+24,BUY,BUY);
        test(r.commit(b,A,APPLE.seller,true,TURN+30,RETURN,r.currentQuote(A,back,ticket,2,TURN+30),0,5)==STALE,
                "old ticket consumed the next meal");
        var v=new ShipRecord(6);
        test(b.offer(v)&&b.bookPassage(v,C,HAND,7),"active contract");
        act(b,C,BREAD,TURN+31,BUY,ABOARD);
        test(b.cancel(v,C),"release contract");
        test(b.bookPassage(v,A,PASSAGE,7)&&b.coins(A)==2,"signed passenger");
        act(b,A,APPLE,TURN+31,GIVE,GIVE);
        test(b.cancel(v,A)&&b.coins(A)==8,"fare and delivery interfered");
        b=reload(b);
        test(b.rations.ticket(A)==null&&b.rations.served(A,APPLE,TURN+31),"paid twice on reload");
    }
    static void networkAndRecords()throws IOException{
        var b=new VoyageBook();
        for(int i=0;i<4;i++)act(b,user(i),APPLE,1+i,BUY,BUY);
        act(b,user(4),BREAD,9,BUY,BUY);
        var tag=save(b);
        refuse(tag,t->{
            for(Tag row:records(t,"bags"))((CompoundTag)row).putString("kind","apple");
        });
        refuse(tag,t->{
            ListTag list=records(t,"bags");
            list.getCompound(0).putLong("serial",list.getCompound(1).getLong("serial"));
        });
        refuse(tag,t->t.getCompound(KEY).putLong("revision",Long.MAX_VALUE));
        refuse(tag,t->records(t,"bags").remove(0));
        var c=new VoyageBook();
        cargo(c,B,Freight.Result.BOUGHT);cargo(c,B,Freight.Result.BOUGHT);
        act(c,C,APPLE,1,BUY,BUY);
        refuse(save(c),t->records(t,"bags").getCompound(0).putUUID("owner",B));
        var midnight=reload(b);
        for(int i=0;i<4;i++)act(midnight,user(i),APPLE,TURN+i,RETURN,RETURN);
        test(midnight.rations.left(APPLE,TURN+6)==4,"reverse batch overflow");
        for(int i=0;i<4;i++)act(midnight,user(i),APPLE,TURN+60+i,BUY,BUY);
        test(reload(midnight).rations.left(APPLE,TURN+65)==0,"fresh batch");
    }
    static void packet(){
        for(var a:Action.values())for(var kind:Kind.values()){
            var offer=new Offer(kind,a,Long.MAX_VALUE,STOCK,Long.MAX_VALUE);
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            try{
                RationWire.write(buf,offer);
                test(RationWire.read(buf).equals(offer)&&!buf.isReadable(),"quote roundtrip");wire++;
            }finally{buf.release();}
        }
    }
    public static void main(String[] args)throws IOException{
        daily();shoulders();packet();concurrent();
        for(var job:ShipRecord.Job.values())for(boolean partial:new boolean[]{false,true})passage(job,partial);
        for(int base=1;base<=3;base++){
            legacy(base,base);
            for(int schema=4;schema<=6;schema++)legacy(base,schema);
        }
        // The following corruptions are intentional. Mute only the expected
        // lock diagnostic in this standalone JVM; other errors stay visible.
        var logger=(org.apache.logging.log4j.core.Logger)org.apache.logging.log4j.LogManager.getLogger(VoyageBook.class);
        var filter=new org.apache.logging.log4j.core.filter.AbstractFilter(){
            @Override public Result filter(org.apache.logging.log4j.core.LogEvent event){
                return VoyageBook.class.getName().equals(event.getLoggerName())&&
                        event.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")
                        ?Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(filter);
        try{bad();networkAndRecords();}
        finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(filter);}
        System.out.printf("RATIONS_OK checks=%d trips=%d binary=%d malformed=%d wire=%d%n",checks,trips,binary,refused,wire);
    }
}
