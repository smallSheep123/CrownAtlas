package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Run on the Forge classpath. No world, client, network or mock NBT implementation. */
public final class SeaLedgerCheck {
    private SeaLedgerCheck(){}
    private static final UUID A=new UUID(0,101),B=new UUID(0,102);
    private static int checks,roundTrips,rejected,locked;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag binary(CompoundTag tag)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        var restored=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        check(restored.equals(tag),"binary NBT lost a field");
        roundTrips++;
        return restored;
    }
    private static VoyageBook reload(VoyageBook book)throws IOException{
        var next=VoyageBook.read(binary(book.save(new CompoundTag())));
        check(!next.locked(),"valid ledger refused");
        return next;
    }
    private static ShipRecord offered(VoyageBook book,int port){
        var v=new ShipRecord(port);
        check(book.offer(v)&&book.find(v.id)==v,"offer "+port);
        return v;
    }
    private static void tickets()throws IOException{
        var b=new VoyageBook();
        var v=offered(b,4);
        var w=offered(b,6);
        check(!b.offer(v)&&!b.offer(new ShipRecord(4)),"duplicate berth");
        check(!b.bookPassage(new ShipRecord(8),A,HAND,7),"unregistered vessel");
        check(!b.bookPassage(w,A,PASSAGE,8)&&b.coins(A)==6,"fare charged for nonexistent route");
        check(b.bookPassage(v,A,PASSAGE,5)&&b.coins(A)==3&&v.run==1,"ticket");
        check(b.occupied(4)&&b.occupied(5)&&!b.offer(new ShipRecord(5)),"signed berth reservation");
        check(!b.bookPassage(v,B,HAND,5)&&!b.bookPassage(w,A,PASSAGE,7)&&b.coins(A)==3,"double booking");
        check(b.bookPassage(w,B,WATCH,7)&&!b.offer(new ShipRecord(7)),"second independent booking");
        var original=v;
        b=reload(b);
        v=b.find(v.id);w=b.find(w.id);
        check(v.stage==SIGNED&&A.equals(v.customer)&&b.coins(A)==3&&w.job==WATCH,"signed reload");
        check(!b.cancel(original,A)&&!b.cancel(v,B)&&!b.settle(v,A),"stale owner, wrong player or early claim");
        b.credit(A,Long.MAX_VALUE-3);
        check(!b.cancel(v,A)&&v.stage==SIGNED&&b.coins(A)==Long.MAX_VALUE,"overflow lost ticket");
        b.credit(A,3-Long.MAX_VALUE);
        check(b.cancel(v,A)&&!b.cancel(v,A)&&b.coins(A)==6&&v.free()&&!b.occupied(5),"single refund");
        check(b.cancel(w,B)&&b.coins(B)==6,"no refund for crew");
        b.credit(A,-4);
        check(!b.bookPassage(v,A,PASSAGE,5)&&v.free()&&b.coins(A)==2,"insufficient funds");
        check(b.bookPassage(v,A,HAND,5)&&v.run==2&&b.cancel(v,A)&&b.coins(A)==2,"crew without fare");
        var clean=reload(b);
        check(clean.find(v.id)==null&&clean.find(w.id)==null&&clean.coins(A)==2,"idle ships are not contracts");
    }
    private static void lostContracts()throws IOException{
        for(var role:ShipRecord.Job.values()){
            var b=new VoyageBook();
            var hull=offered(b,6);
            check(b.bookPassage(hull,A,role,7),"depart "+role);
            check(!b.forfeit(hull,A),"must refund unused ticket through cancel");
            hull.stage=SAILING;
            if(role==HAND||role==CAPTAIN)hull.load=1;
            hull.course=hull.course.order(false,2,0,false);
            while(hull.course.progress()<150)advance(hull);
            var departed=hull;
            b=reload(b);
            hull=b.contract(A);
            check(hull!=null&&hull.id.equals(departed.id)&&b.occupied(7),"reopen at sea");
            check(!b.forfeit(departed,A)&&!b.forfeit(hull,B)&&!b.forfeit(hull,null),"invalid void");
            long purse=b.coins(A);
            check(b.forfeit(hull,A)&&b.find(hull.id)==null&&!b.occupied(7),"release lost ship");
            check(!b.forfeit(hull,A)&&!b.settle(hull,A)&&!b.cancel(hull,A),"no duplicate claim");
            b=reload(b);
            check(b.contract(A)==null&&b.coins(A)==purse&&purse==(role==PASSAGE?3:6),"no post-departure refund");
            hull=offered(b,6);
            check(b.bookPassage(hull,A,HAND,7),"rehire");
            hull.stage=SAILING;
            hull.load=1;
            hull.course=hull.course.order(false,2,0,false);
            while(!hull.course.arrived())advance(hull);
            hull.stage=ARRIVAL;
            check(b.forfeit(hull,A)&&hull.free()&&hull.port()==7&&b.occupied(7)&&hull.load==0&&b.coins(A)==purse,
                    "abandoned delivery is unpaid, public boat remains");
            check(!b.forfeit(hull,A)&&b.bookPassage(hull,B,WATCH,6),"another traveller can board");
        }
    }
    private static void advance(ShipRecord v){
        v.course=v.course.tick();
        if(++v.sailingTicks>60_000)throw new AssertionError("passage stalled");
    }
    private static void passage(ShipRecord.Job job,int wage)throws IOException{
        var b=new VoyageBook();
        var v=offered(b,7);
        check(b.bookPassage(v,A,job,8),job+" commission");
        long initial=job==PASSAGE?3:6;
        if(job==HAND||job==CAPTAIN)v.load=6;
        v.stage=SAILING;
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<210)advance(v);
        if(job==CAPTAIN){
            v.course=v.course.order(true,2,.4f,false);
            for(int i=0;i<15;i++){advance(v);v.atWheel++;}
            v.course=v.course.order(true,2,0,false);
            for(int i=0;i<390;i++){advance(v);v.atWheel++;}
            check(v.course.speed()>0,"manual course underway");
        }
        if(job!=PASSAGE){
            v.stations=job==WATCH?1:3;
            v.work=job==WATCH?4:9;
            if(job==WATCH)v.drillPassed=true;
            else{v.drillStart=v.sailingTicks;v.guardHits=2;v.hostileHits=1;}
        }
        v.revision=23;
        var before=v;
        b=reload(b);v=b.find(before.id);
        check(v.stage==SAILING&&v.course.equals(before.course.halt())&&v.sailingTicks==before.sailingTicks
                &&v.atWheel==before.atWheel&&v.revision==23&&v.run==1,job+" anchored at saved position");
        check(!v.training()&&v.guardHits==0&&v.hostileHits==0&&v.drillPassed==before.drillPassed
                &&v.work==before.work&&v.stations==before.stations&&v.load==before.load,job+" saved work");
        check(!b.occupied(7)&&b.occupied(8)&&v.wage()==0&&!b.cancel(v,A)&&!b.settle(v,A),"in transit");
        v.course=v.course.order(false,2,0,false);
        while(!v.course.arrived())advance(v);
        v.stage=ARRIVAL;
        if(v.load>0){
            v.load--;v.delivered++;
            b=reload(b);v=b.find(v.id);
            check(v.load==5&&v.delivered==1&&!b.settle(v,A),"partial delivery cannot pay");
            v.delivered+=v.load;v.load=0;
        }
        b=reload(b);v=b.find(v.id);
        check(v.stage==ARRIVAL&&v.port()==8&&v.wage()==wage&&b.coins(A)==initial,job+" unpaid wage");
        check(!b.settle(v,B)&&!b.cancel(v,A)&&!b.settle(new ShipRecord(v.write()),A),"unauthorized claim");
        if(wage>0){
            b.credit(A,Long.MAX_VALUE-initial);
            check(!b.settle(v,A)&&b.coins(A)==Long.MAX_VALUE&&v.wage()==wage,"overflow consumed wage");
            b.credit(A,initial-Long.MAX_VALUE);
        }
        check(b.settle(v,A)&&!b.settle(v,A)&&b.coins(A)==initial+wage,job+" paid once");
        check(v.free()&&v.port()==8&&v.customer==null&&v.work==0&&v.delivered==0&&!v.drillPassed,"release");
        b=reload(b);
        check(b.find(v.id)==null&&b.coins(A)==initial+wage&&!b.settle(v,A),"no second claim after reload");
    }
    private static void invalid(CompoundTag src,String why,Consumer<CompoundTag> edit){
        var bad=src.copy();edit.accept(bad);
        try{new ShipRecord(bad);}
        catch(IllegalArgumentException expected){rejected++;return;}
        throw new AssertionError("accepted invalid ship: "+why);
    }
    private static ListTag list(CompoundTag t,String key){return t.getList(key,Tag.TAG_COMPOUND);}
    private static void refuse(CompoundTag src,String why,Consumer<CompoundTag> edit)throws IOException{
        var bad=src.copy();edit.accept(bad);
        var original=binary(bad);
        var book=VoyageBook.read(bad);
        bad.putInt("version",-1);
        check(book.locked()&&!book.occupied(4)&&!book.offer(new ShipRecord(8)),why+" did not fail closed");
        try{book.credit(A,1);throw new AssertionError(why+" allowed credit after lock");}
        catch(IllegalStateException expected){/* no partial ledger can be used */}
        book.save(new CompoundTag()).putInt("version",-2);
        check(book.save(new CompoundTag()).equals(original),why+" would rewrite damaged data");
        locked++;
    }
    private static void malformed()throws IOException{
        var b=new VoyageBook();
        var first=offered(b,4);var second=offered(b,6);
        check(b.bookPassage(first,A,PASSAGE,5)&&b.bookPassage(second,B,HAND,7),"ledger setup");
        var t=second.write();
        for(String field:t.getAllKeys())invalid(t,"missing "+field,a->a.remove(field));
        for(String field:new String[]{"speed","x","z","along"})invalid(t,field,a->a.putDouble(field,Double.NaN));
        for(String field:new String[]{"yaw","rudder","helm"})invalid(t,field,a->a.putFloat(field,Float.POSITIVE_INFINITY));
        for(String field:new String[]{"run","revision","time"})invalid(t,field,a->a.putLong(field,-1));
        var sailing=t.copy();
        sailing.putString("stage","SAILING");sailing.putString("job","CAPTAIN");
        sailing.putLong("time",Integer.MAX_VALUE);
        for(String field:new String[]{"run","revision","time"})
            invalid(sailing,"overflow "+field,a->a.putLong(field,Long.MAX_VALUE/2+1));
        invalid(sailing,"wheel overflow",a->a.putInt("helmTicks",Integer.MAX_VALUE));
        invalid(t,"crew on helm",a->a.putBoolean("manual",true));
        invalid(t,"wrong numeric type",a->a.putInt("time",0));
        invalid(t,"invalid flag",a->a.putByte("manual",(byte)2));
        invalid(t,"wrong destination",a->a.putInt("to",8));
        invalid(t,"off chart",a->a.putDouble("x",a.getDouble("x")+102));
        invalid(t,"negative mileage",a->a.putDouble("along",-1));
        invalid(t,"overspeed",a->a.putDouble("speed",.51));
        invalid(t,"unknown role",a->a.putString("job","OTHER"));
        invalid(t,"premature arrival",a->a.putString("stage","ARRIVAL"));
        invalid(t,"excess cargo",a->a.putInt("load",7));
        invalid(t,"pre-delivery",a->a.putInt("delivered",1));
        invalid(t,"unearned work",a->a.putInt("work",4));
        invalid(t,"unearned helm time",a->a.putInt("helmTicks",1));
        invalid(first.write(),"passenger cargo",a->a.putInt("load",1));
        invalid(t,"watch repair",a->{
            a.putString("stage","SAILING");a.putString("job","WATCH");a.putInt("stations",2);a.putInt("work",5);
        });
        // Production logs every invalid save. Scope the mute to these intentional
        // failures in this test JVM. All valid load diagnostics stay visible.
        var logger=(Logger)LogManager.getLogger(VoyageBook.class);
        var mute=new AbstractFilter(){
            @Override public Result filter(LogEvent event){
                return VoyageBook.class.getName().equals(event.getLoggerName())
                        &&event.getThrown() instanceof IllegalArgumentException
                        &&event.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")
                        ?Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(mute);
        try{
            brokenBooks(b.save(new CompoundTag()),first.id);
        }finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(mute);}
    }
    private static void brokenBooks(CompoundTag src,UUID id)throws IOException{
        refuse(src,"unknown version",a->a.putInt("version",2));
        refuse(src,"missing purses",a->a.remove("purses"));
        refuse(src,"wrong list type",a->{var l=new ListTag();l.add(StringTag.valueOf("bad"));a.put("vessels",l);});
        refuse(src,"unfunded passenger",a->list(a,"purses").clear());
        refuse(src,"missing owner",a->list(a,"purses").getCompound(0).remove("player"));
        refuse(src,"truncated balance",a->list(a,"purses").getCompound(0).putInt("silver",3));
        refuse(src,"negative balance",a->list(a,"purses").getCompound(0).putLong("silver",-1));
        refuse(src,"duplicate purse",a->list(a,"purses").add(list(a,"purses").getCompound(0).copy()));
        refuse(src,"duplicate vessel",a->list(a,"vessels").getCompound(1).putUUID("ship",id));
        refuse(src,"duplicate player",a->list(a,"vessels").getCompound(1).putUUID("crew",A));
        refuse(src,"duplicate destination",a->{
            var other=new ShipRecord(8);other.commission(new UUID(0,103),WATCH,7);
            list(a,"vessels").add(other.write());
        });
        refuse(src,"unpaid idle ship",a->list(a,"vessels").add(new ShipRecord(8).write()));
        refuse(src,"bad second record",a->list(a,"vessels").getCompound(1).remove("speed"));
    }
    /** Optional read-only inputs are vanilla SavedData files from game runs. */
    private static void savedData(String path)throws IOException{
        var source=NbtIo.readCompressed(new File(path)).getCompound("data");
        var b=VoyageBook.read(source);
        check(!b.locked(),"could not read "+path);
        b=reload(b);
        for(Tag tag:list(source,"vessels")){
            var record=new ShipRecord((CompoundTag)tag);
            var restored=b.find(record.id);
            check(restored!=null&&restored.write().equals(record.write()),"saved contract changed");
        }
        for(Tag tag:list(source,"purses")){
            var account=(CompoundTag)tag;
            check(b.coins(account.getUUID("player"))==account.getLong("silver"),"saved balance changed");
        }
    }
    public static void main(String[] args)throws IOException{
        tickets();
        lostContracts();
        passage(PASSAGE,0);
        passage(HAND,31);
        passage(WATCH,23);
        passage(CAPTAIN,28);
        malformed();
        for(String path:args)savedData(path);
        System.out.printf("SeaLedgerCheck PASS jobs=4 checks=%d NBT=%d malformedShips=%d lockedBooks=%d worldFiles=%d%n",
                checks,roundTrips,rejected,locked,args.length);
    }
}
