package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortLedger.Act.*;
import static cn.crownatlas.EscortLedger.Place.*;
import static cn.crownatlas.EscortLedger.Answer.*;

/** Server accounting checks. Walking and damage are fixtures taken at trail
 * stations. All orders, costs, meals, losses, deliveries and reloads use
 * the same code as a live escort. No client, entities or test world. */
public final class EscortLedgerCheck {
    private static final UUID A=new UUID(80,1),B=new UUID(80,2);
    private static final int DAY=24_000,M=EscortLedger.MULE;
    private static int checks,reads,locked;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    // Vanilla numeric tags compare by primitive ==, even for malformed
    // NaN samples. In that case compare the typed, sorted SNBT as well.
    private static boolean same(CompoundTag a,CompoundTag b){
        return a.equals(b)||a.toString().contains("NaN")&&a.toString().equals(b.toString());
    }
    private static VoyageBook read(CompoundTag data)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(data,bytes);
        var tag=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        check(same(tag,data),"damaged binary snapshot");
        reads++;
        return VoyageBook.read(tag);
    }
    private static VoyageBook again(VoyageBook b)throws IOException{
        var data=save(b);
        for(int i=0;i<2;i++){
            b=read(data);
            check(!b.locked()&&data.equals(save(b)),"non-idempotent or unreadable ledger "+data);
            data=save(b);
        }
        return b;
    }
    private static void act(VoyageBook b,UUID who,Place where,Act action,int slot,Answer expected){
        var e=b.escorts;
        long r=e.view(who).revision,money=b.coins(who),now=e.day*DAY+1;
        var before=save(b);
        var answer=e.act(b,who,where,action,slot,r,money,now,e.quote(now),true);
        check(answer==expected,"expected "+expected+" for "+action+" got "+answer);
        if(answer!=OK)check(save(b).equals(before),"rejection changed ledger "+action);
        else check(e.live(who).revision>r&&save(b).getInt("version")==8,"order not committed "+action);
    }
    private static void ok(VoyageBook b,Place where,Act action,int slot){act(b,A,where,action,slot,OK);}
    private static Spot spot(EscortTrail.Point p){return new Spot(p.x(),p.y(),p.z(),p.yaw());}
    private static void reach(Company c,Stage stage,double metres){
        var path=EscortTrail.route(c.woods);
        c.metres=metres;
        c.feet[M]=spot(path.at(metres));
        for(int i=0;i<EscortLedger.GUARDS;i++)if(c.hp[i]>0)c.feet[i]=spot(path.at(metres-2,i-1));
        c.advance(stage);
    }
    private static void fork(VoyageBook b,UUID who,boolean woods){
        var c=b.escorts.live(who);
        var road=EscortTrail.route(false);
        reach(c,Stage.FORK,road.fork());
        int ticks=c.ticks;
        check(!c.stepClock()&&c.ticks==ticks,"meal while waiting at fork");
        act(b,who,FIELD,woods?WOODS:DIRECT,0,OK);
        check(c.stage==(woods?Stage.WOODS:Stage.DIRECT)&&c.woods==woods,"branch");
    }
    private static void approach(Company c){
        var path=EscortTrail.route(c.woods);
        reach(c,Stage.CLEAR,path.merge());
        reach(c,Stage.ARRIVED,path.length());
        check(c.hp[M]>0&&!c.stepClock(),"arrival");
    }
    private static void encounter(Company c){
        reach(c,Stage.FIGHT,EscortTrail.route(false).fork()+12);
        for(int i=3;i<M;i++){
            c.hp[i]=EscortLedger.FULL;
            c.feet[i]=spot(EscortTrail.slot(i));
        }
    }
    private static void finishMeal(Company c){
        for(int i=c.ticks;i<EscortLedger.MEAL-1;i++)check(!c.stepClock(),"early meal");
        check(c.stepClock()&&c.ate,"missed meal");
        int stock=c.food,morale=c.morale;
        for(int i=0;i<400;i++)check(!c.stepClock()&&c.food==stock&&c.morale==morale,"repeated meal");
    }
    private static void routes()throws IOException{
        var b=new VoyageBook();
        var old=save(b);
        check(old.getInt("version")==1&&!old.contains(EscortSave.KEY)&&b.escorts.view(A).count()==0,"new board");
        act(b,A,SHELTER,HIRE,0,CHANGED);
        act(b,A,FARM,HIRE,-1,CHANGED);
        act(b,A,FARM,HIRE,3,CHANGED);
        act(b,A,FIELD,FOOD,0,CHANGED);
        act(b,A,FARM,FOOD,1,CHANGED);
        check(b.escorts.live(A)==null&&save(b).equals(old),"observing a board created an account");
        ok(b,FARM,HIRE,0);ok(b,FARM,HIRE,1);ok(b,FARM,FOOD,0);
        act(b,A,FARM,KIT,0,NEED_COIN);
        check(b.coins(A)==2&&save(b).getInt(EscortSave.BASE)==1,"initial costs");
        ok(b,FARM,START,0);
        var c=b.escorts.live(A);
        var run=c.run;
        act(b,A,FARM,HIRE,2,CHANGED);
        act(b,A,FIELD,DIRECT,0,CHANGED);
        for(int i=1;i<EscortLedger.MEAL;i++)check(!c.stepClock(),"ate before departure clock");
        ok(b,FIELD,STOP,0);
        b=again(b);c=b.escorts.live(A);
        check(c.paused&&run.equals(c.run)&&!c.stepClock()&&c.ticks==EscortLedger.MEAL-1,"halt or resume");
        check(b.escorts.act(b,A,FIELD,WALK,0,c.revision,2,100,2,false)==DISTANT,"remote command");
        ok(b,FIELD,WALK,0);
        finishMeal(c);
        check(c.food==1&&c.morale==75&&c.count()==2,"mouths or morale");
        fork(b,A,false);
        act(b,A,FIELD,WOODS,0,CHANGED);
        encounter(c);
        ok(b,FIELD,GUARD,0);
        b=again(b);c=b.escorts.live(A);
        check(c.guard&&c.feet[3].equals(spot(EscortTrail.slot(3)))&&c.food==1,"combat checkpoint");
        ok(b,FIELD,ATTACK,0);
        c.hp[0]=12;
        int lost=c.name(1);
        check(c.drop(1)&&!c.drop(1)&&c.dead==1&&c.feet[1]==null,"duplicate death");
        for(int i=3;i<M;i++)check(c.drop(i),"enemy missing");
        approach(c);
        b=again(b);c=b.escorts.live(A);
        act(b,A,FARM,GIVE,0,CHANGED);
        act(b,B,SHELTER,GIVE,0,CHANGED);
        long revision=c.revision;
        check(b.escorts.act(b,A,SHELTER,GIVE,0,revision,2,500,2,false)==DISTANT,"remote delivery");
        var previous=b.escorts;
        b=again(b);
        check(previous.act(b,A,SHELTER,GIVE,0,revision,2,501,2,true)!=OK&&b.coins(A)==2,"detached receipt");
        ok(b,SHELTER,GIVE,0);
        b=again(b);c=b.escorts.live(A);
        check(c.last==Result.DELIVERED&&c.delivered==1&&c.trips[0]==1&&c.trips[1]==0&&
                c.hp[0]==12&&c.run==null&&!c.active()&&b.coins(A)==11,"direct pay or surviving roster");
        check(b.escorts.act(b,A,SHELTER,GIVE,0,revision,2,502,2,true)==CHANGED&&b.coins(A)==11,"replayed delivery");
        check(b.escorts.quote(DAY-1)==2&&b.escorts.tomorrow(DAY-1)==1&&b.escorts.quote(DAY)==1,"success forecast");
        check(b.escorts.dawn(DAY)&&!b.escorts.dawn(DAY-1)&&b.escorts.quote(0)==1,"day rolled back");
        check(b.escorts.act(b,A,SHELTER,FOOD,0,c.revision,11,DAY,2,true)==CHANGED,"old grain quote");
        act(b,B,FARM,FOOD,0,OK);
        ok(b,SHELTER,FOOD,0);ok(b,SHELTER,HEAL,0);ok(b,SHELTER,KIT,0);
        act(b,A,SHELTER,HEAL,0,CHANGED);
        act(b,A,SHELTER,KIT,0,CHANGED);
        ok(b,FARM,HIRE,1);
        check(c.hp[0]==20&&c.kit(0)&&c.name(1)!=lost&&c.issue[1]==2&&c.trips[1]==0&&
                b.coins(A)==4&&b.coins(B)==5&&c.food==4,"camp prices, heal, kit or replacement");
        ok(b,FARM,START,0);
        check(!run.equals(c.run),"reused run id");
        finishMeal(c);
        fork(b,A,true);
        var grove=EscortTrail.route(true);
        check(grove.length()>EscortTrail.route(false).length(),"forest shortcut");
        reach(c,Stage.WOODS,(grove.fork()+grove.merge())*.5);
        b=again(b);c=b.escorts.live(A);
        check(c.woods&&c.pay()==6&&c.morale==90&&c.food==2&&c.feet[M].z()<0,"woods checkpoint");
        approach(c);
        ok(b,SHELTER,GIVE,0);
        b=again(b);c=b.escorts.live(A);
        check(c.trips[0]==2&&c.trips[1]==1&&c.kit(0)&&b.coins(A)==10&&b.coins(B)==5,"forest payment");
    }
    private static void bonuses(Company c,int first,int second,int third){
        check(c.serviceBonus(0)==first&&c.serviceBonus(1)==second&&c.serviceBonus(2)==third,
                "wrong service for "+c.owner+" after "+c.delivered+" deliveries");
    }
    private static void service()throws IOException{
        var b=new VoyageBook();
        var c=b.escorts.view(A);
        bonuses(c,0,0,0);
        c.trips[0]=3;c.hp[0]=EscortLedger.FULL;
        check(c.serviceBonus(0)==0&&b.escorts.live(A)==null,"unissued name earned service");
        act(b,B,FARM,HIRE,0,OK);
        // Stagger enlistment. The same receipt is each guard's own first,
        // second or third trip, never the company's lifetime delivery count.
        int[][] expected={{0,0,0},{1,0,0},{1,1,0},{2,1,1},{2,2,1}};
        for(int trip=1;trip<=4;trip++){
            if(trip<=3)ok(b,FARM,HIRE,trip-1);
            c=b.escorts.live(A);
            var prev=expected[trip-1];
            if(trip==3){
                ok(b,FARM,START,0);fork(b,A,true);ok(b,FIELD,ABORT,0);
                check(c.failed==1&&c.delivered==2&&c.trips[0]==2,"abandonment earned a trip");
                bonuses(c,1,1,0);
            }
            ok(b,FARM,START,0);fork(b,A,true);approach(c);
            bonuses(c,prev[0],prev[1],prev[2]);
            for(int i:new int[]{Integer.MIN_VALUE,-1,3,4,5,M,M+1,Integer.MAX_VALUE})
                check(c.serviceBonus(i)==0,"bad slot or mule earned service "+i);
            ok(b,SHELTER,GIVE,0);
            act(b,A,SHELTER,GIVE,0,CHANGED);
            var after=expected[trip];
            bonuses(c,after[0],after[1],after[2]);
            b=again(b);c=b.escorts.live(A);
            bonuses(c,after[0],after[1],after[2]);
            bonuses(b.escorts.live(B),0,0,0);
            check(c.trips[0]==trip&&c.delivered==trip,"duplicate or missing trip");
        }
        ok(b,FARM,KIT,1);
        c.hp[0]=.5f;
        bonuses(c,2,2,1);
        ok(b,FARM,HEAL,0);
        var old=save(b);
        for(int i=0;i<20;i++)bonuses(c,2,2,1);
        check(save(b).equals(old),"reading or equipping veterans stacked a bonus");
        // A dead veteran retains the historical trip count in a v8 row.
        // A fresh hire in that slot must start with no inherited benefit.
        ok(b,FARM,START,0);fork(b,A,false);encounter(c);
        check(c.drop(1)&&c.trips[1]==3&&!c.kit(1),"missing veteran casualty");
        bonuses(c,2,0,1);
        check(c.drop(M),"missing lost mule");
        b.escorts.close(b,c,Result.MULE,1);
        b=again(b);c=b.escorts.live(A);
        check(c.failed==2&&c.dead==1&&c.trips[1]==3,"lost history on failed run");
        bonuses(c,2,0,1);
        ok(b,FARM,HIRE,1);
        check(c.issue[1]==2&&c.trips[1]==0,"replacement inherited trips");
        bonuses(c,2,0,1);
        approach(clearRoad(b,A));ok(b,SHELTER,GIVE,0);
        b=again(b);bonuses(b.escorts.live(A),2,1,2);
        bonuses(b.escorts.live(B),0,0,0);

        // Reconstruct from a pre-service v8 record with only roll and trips.
        // The derived benefit must neither require nor write another field.
        var legacy=new VoyageBook();
        for(int i=0;i<3;i++)ok(legacy,FARM,HIRE,i);
        var data=save(legacy);
        var row=rows(data).getCompound(0);
        row.putString("result","DELIVERED");
        row.putInt("success",Integer.MAX_VALUE);
        row.putIntArray("trips",new int[]{Integer.MAX_VALUE,1,0});
        row.putLong("revision",4L*Integer.MAX_VALUE);
        data.getCompound(EscortSave.KEY).putLong("revision",4L*Integer.MAX_VALUE);
        var restored=read(data);
        check(!restored.locked()&&data.getInt("version")==8&&!row.contains("serviceBonus"),"legacy service row");
        bonuses(restored.escorts.live(A),2,1,0);
        act(restored,A,FARM,START,0,CHANGED);
        check(save(restored).equals(data),"service changed old save or overflowed");
    }
    private static void losses()throws IOException{
        var b=new VoyageBook();
        ok(b,FARM,START,0);
        ok(b,FIELD,ABORT,0);
        var c=b.escorts.live(A);
        check(c.failed==1&&c.last==Result.FLED&&b.escorts.tomorrow(1)==2,"gate cancellation inflated grain");
        ok(b,FARM,HIRE,0);ok(b,SHELTER,KIT,0);ok(b,FARM,START,0);
        finishMeal(c);
        check(c.morale==35&&c.retreatHealth()==9&&b.coins(A)==1,"unfed guard");
        fork(b,A,false);encounter(c);
        c.falling=1;
        check(c.drop(0)&&!c.kit(0)&&!c.withdrawn(0)&&c.count()==0,"dead guard retained kit");
        b.escorts.close(b,c,Result.SLAIN,1);
        b.escorts.close(b,c,Result.SLAIN,1);
        b=again(b);c=b.escorts.live(A);
        check(c.failed==2&&c.last==Result.SLAIN&&c.dead==1&&b.escorts.pending==1,"duplicate loss");
        ok(b,FARM,HIRE,0);
        check(c.issue[0]==2&&c.morale==60&&!c.kit(0)&&b.coins(A)==0,"dead guard returned");
        act(b,A,SHELTER,FOOD,0,NEED_COIN);
        check(b.escorts.quote(1)==2&&b.escorts.tomorrow(1)==3&&b.escorts.dawn(DAY),"loss forecast");
        act(b,B,SHELTER,FOOD,0,OK);
        act(b,B,FARM,FOOD,0,OK);
        act(b,B,FARM,FOOD,0,CHANGED);
        check(b.escorts.live(B).food==6&&b.coins(B)==0&&b.escorts.tomorrow(DAY)==2,"price or capacity");
        ok(b,FARM,START,0);fork(b,A,false);encounter(c);
        check(c.drop(M),"mule survived");
        act(b,A,SHELTER,GIVE,0,CHANGED);
        b.escorts.close(b,c,Result.MULE,DAY+1);
        b=again(b);c=b.escorts.live(A);
        check(c.last==Result.MULE&&c.failed==3&&c.hp[M]==0&&b.coins(A)==0,"mule loss paid");
        ok(b,FARM,START,0);fork(b,A,true);
        check(b.escorts.act(b,A,FIELD,ABORT,0,c.revision,0,DAY+2,3,false)==OK&&c.last==Result.FLED&&
                c.failed==4&&b.escorts.pending==2,"abandon outside reach");
        check(b.escorts.dawn(DAY*4)&&b.escorts.quote(DAY*4)==2&&b.escorts.tomorrow(DAY*4)==2&&
                !b.escorts.dawn(DAY)&&b.escorts.quote(DAY)==2,"multi-day recovery");
        again(b);
    }
    private static void shared()throws IOException{
        var b=new VoyageBook();
        ok(b,FARM,START,0);
        act(b,B,FARM,START,0,OK);
        check(!b.escorts.live(A).run.equals(b.escorts.live(B).run),"shared run");
        fork(b,A,true);fork(b,B,false);
        approach(b.escorts.live(A));
        b=again(b);
        ok(b,SHELTER,GIVE,0);
        check(b.escorts.active(B)&&b.coins(B)==6&&b.escorts.tomorrow(1)==1,"cross-player settlement");
        b.escorts.close(b,b.escorts.live(B),Result.LOST,1);
        check(b.escorts.tomorrow(1)==2&&b.coins(A)==12&&b.coins(B)==6,"same-day receipts did not offset");
        var before=save(b);
        for(int i=0;i<300;i++)check(b.escorts.quote(1)==2&&b.escorts.tomorrow(1)==2,"reading price changed it");
        check(save(b).equals(before),"board reads mutated receipts");
        again(b);
    }
    private static void mixedLedger()throws IOException{
        var b=new VoyageBook();
        check(b.trade(B,b.market().revision,6,Freight.Good.SALT,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,"salt");
        var lot=b.market().pack(B).get(0);
        var vessel=new ShipRecord(6);
        check(b.offer(vessel)&&b.bookPassage(vessel,B,ShipRecord.Job.PASSAGE,7),"paid ticket");
        check(b.rations.commit(b,A,Rations.Kind.APPLE.seller,true,0,Rations.Action.BUY,0,0,6)==Rations.Action.BUY,"meal");
        var old=save(b);
        check(old.getInt("version")==7&&!old.contains(EscortSave.KEY),"legacy meal version");
        b=again(b);
        act(b,B,FARM,START,0,BUSY);
        check(old.equals(save(b)),"failed start upgraded save");
        ok(b,FARM,START,0);
        b=again(b);
        check(save(b).getInt(EscortSave.BASE)==7&&b.market().pack(B).equals(List.of(lot))&&b.contract(B)!=null&&
                b.rations.ticket(A)!=null&&b.coins(A)==5&&b.coins(B)==1,"meal, ticket or parcel overwritten");
        var north=new ShipRecord(4);
        check(b.offer(north)&&!b.bookPassage(north,A,ShipRecord.Job.PASSAGE,5),"left escort on a ship");
        check(b.cancel(b.contract(B),B)&&b.coins(B)==4,"ticket refund");
        check(b.trade(B,b.market().revision,7,lot.good(),lot.serial(),lot.cord())==Freight.Result.SOLD,"cargo delivery");
        b=again(b);
        check(b.coins(B)==9&&b.coins(A)==5&&b.goods.held(Freight.Good.SALT,7)==1&&b.escorts.active(A),"cargo cross-payment");
        var work=b.packWork;
        check(work.choose(B,work.offer(B,1,6000,true),6000,1,()->{throw new AssertionError();}),"pack task");
        act(b,B,FARM,START,0,BUSY);
        again(b);
    }
    private static ListTag rows(CompoundTag root){
        return root.getCompound(EscortSave.KEY).getList("records",Tag.TAG_COMPOUND);
    }
    private static void corrupt(CompoundTag original,Consumer<CompoundTag> edit)throws IOException{
        var t=original.copy();
        edit.accept(t);
        var b=read(t);
        check(b.locked()&&b.escorts.act(b,A,FARM,START,0,0,6,0,2,true)==LOCKED,"damaged ledger usable "+t);
        var result=save(b);
        check(same(t,result),"lost unfamiliar data");
        result.remove(EscortSave.KEY);
        check(same(save(b),t),"leaked mutable backup");
        locked++;
    }
    private static CompoundTag playerFile(CompoundTag player)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(player,bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static Company clearRoad(VoyageBook b,UUID who){
        act(b,who,FARM,START,0,OK);
        fork(b,who,false);
        var c=b.escorts.live(who);
        encounter(c);
        c.drop(5); // the current ambush has just two raiders
        check(c.drop(3)&&!c.clearAmbush()&&!c.spoils,"partial win");
        check(c.drop(4)&&c.clearAmbush()&&!c.clearAmbush()&&c.spoils,"opening the same chest twice");
        return c;
    }
    private static void independent()throws IOException{
        var book=new VoyageBook();
        var camp=new RoadCamp();
        var saved=new CompoundTag();
        check(!camp.leaveFind(A,B),"loot granted before last casualty");
        var p=new CompoundTag();
        for(int slot=3;slot<6;slot++)camp.report(slot,0,0,1234);
        check(camp.count()==0&&camp.find()==null,"an arbitrary empty camp granted gear");
        check(camp.leaveFind(A,B)&&!camp.leaveFind(A,A),"victory not exclusive");
        camp.save(saved);
        camp=RoadCamp.read(saved);
        var claim=RoadSpoils.wild(camp,book.escorts.view(A),p);
        check(claim!=null&&claim.owner().equals(A)&&claim.run().equals(B),"unopened cache lost on reload");
        check(RoadSpoils.wild(camp,book.escorts.view(B),p)==null,"owner mismatch");
        for(var a:Act.values()){
            var reply=RoadSpoils.collect(book,A,p,claim,camp,FIELD,a,0,0,6,true,false);
            check(reply==(a.salvage()?PACK_FULL:CHANGED),"bad action or pack full "+a);
        }
        check(RoadSpoils.collect(book,A,p,claim,camp,FIELD,TAKE_BOW,0,0,6,false,true)==DISTANT,"remote claim");
        check(RoadSpoils.collect(book,A,p,claim,camp,FARM,TAKE_BOW,0,0,6,true,true)==CHANGED,"claim at store");
        check(RoadSpoils.collect(book,A,p,claim,camp,FIELD,TAKE_BOW,0,1,6,true,true)==CHANGED,"wrong revision");
        check(RoadSpoils.collect(book,A,p,claim,camp,FIELD,TAKE_BOW,0,0,5,true,true)==CHANGED,"wrong purse");
        check(book.escorts.live(A)==null&&p.isEmpty()&&saved.equals(camp.save(new CompoundTag())),"failed collection mutated state");
        check(RoadSpoils.collect(book,A,p,claim,camp,FIELD,TAKE_BOW,0,0,6,true,true)==OK,"independent loot");
        check(camp.find()==null&&RoadCamp.read(camp.save(new CompoundTag())).find()==null,"spent cache reappeared");
        book=again(book);
        var crew=book.escorts.live(A);
        check(crew!=null&&crew.finds==1&&crew.recovered.get(B)==2&&crew.delivered==0&&crew.failed==0&&
                crew.count()==0&&crew.stage==Stage.HOME&&book.coins(A)==6,"loot fabricated a delivery");
        for(int mask=0;mask<7;mask++){
            var copy=(mask&1)==0?camp:RoadCamp.read(saved);
            var purse=(mask&2)==0?book:new VoyageBook();
            var player=(mask&4)==0?p.copy():new CompoundTag();
            check(RoadSpoils.wild(copy,purse.escorts.view(A),player)==null,"split save granted loot "+mask);
        }
        var restore=RoadCamp.read(saved);
        check(restore.returnIfAway(1234+RoadCamp.PEACE,true,false)&&restore.find()==null,"old loot survived restocking");
        var damaged=saved.copy();damaged.remove("scout");
        check(RoadCamp.read(damaged).count()==RoadCamp.BROKEN&&RoadCamp.read(damaged).find()==null,"partial cache opened");
        for(var name:List.of("finds","lastField"))corrupt(save(book),t->rows(t).getCompound(0).remove(name));
        corrupt(save(book),t->rows(t).getCompound(0).getList("recovered",Tag.TAG_COMPOUND).getCompound(0).putByte("kind",(byte)3));
        corrupt(save(book),t->{
            var records=rows(t).getCompound(0).getList("recovered",Tag.TAG_COMPOUND);
            records.add(records.get(0).copy());
        });
        // Free scouting does not spend the right to sign a real escort afterwards.
        act(book,A,FARM,START,0,OK);
        check(again(book).escorts.live(A).active(),"cannot sign after scouting");
    }
    private static void spoils()throws IOException{
        var b=new VoyageBook();
        var p=new CompoundTag();
        var c=clearRoad(b,A);
        var pending=save(b);
        var pick=RoadSpoils.offer(c,p);
        check(pick!=null&&p.isEmpty()&&RoadSpoils.remaining(TAKE_BLADE)==32&&RoadSpoils.remaining(TAKE_BOW)==64,
                "offering changed inventory");
        for(var phase:List.of(Stage.CLEAR,Stage.ARRIVED)){
            if(phase==Stage.ARRIVED)approach(c);
            var old=save(b);
            rows(old).getCompound(0).remove("spoilsFor");
            var before=read(old);
            check(!before.locked()&&save(before).equals(old)&&RoadSpoils.offer(before.escorts.live(A),p)==null,
                    "retroactive award "+phase);
        }
        b=again(read(pending));
        c=b.escorts.live(A);
        check(pick.equals(RoadSpoils.offer(c,p)),"pending grant lost on reconnect");
        long rev=c.revision;
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BLADE,0,rev,6,true,false)==PACK_FULL,"full pack consumed");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BOW,0,rev,6,false,true)==DISTANT,"remote recovery");
        check(RoadSpoils.take(b,A,p,pick,SHELTER,TAKE_BOW,0,rev,6,true,true)==CHANGED,"wrong desk");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BOW,1,rev,6,true,true)==CHANGED,"bad index");
        check(RoadSpoils.take(b,A,p,pick,FIELD,WEAPON,0,rev,6,true,true)==CHANGED,"substitution");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BLADE,0,rev-1,6,true,true)==CHANGED,"stale grant");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BOW,0,rev,8,true,true)==CHANGED,"changed purse");
        act(b,A,FIELD,TAKE_BLADE,0,CHANGED);
        check(save(b).equals(pending)&&p.isEmpty(),"rejection changed inventory or company");
        var cb=clearRoad(b,B);
        check(RoadSpoils.take(b,B,p,pick,FIELD,TAKE_BLADE,0,cb.revision,6,true,true)==CHANGED,"another party's loot");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BLADE,0,rev,6,true,true)==OK,"blade");
        var after=save(b);p=playerFile(p);
        check(!c.spoils&&cb.spoils&&b.coins(A)==6&&c.revision==rev+1,"shared loot");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BOW,0,rev,6,true,true)==CHANGED,"second click");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BLADE,0,c.revision,6,true,true)==CHANGED,"fresh token replay");
        check(save(b).equals(after)&&RoadSpoils.offer(again(b).escorts.live(A),new CompoundTag())==null,
                "reopened from older player file");
        check(RoadSpoils.offer(read(pending).escorts.live(A),p)==null&&RoadSpoils.offer(cb,p)==null,
                "reopened from older world or foreign owner");
        var broken=new CompoundTag();
        broken.putInt(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG,1);
        check(RoadSpoils.offer(cb,broken)==null,"invalid player data");
        approach(cb);
        var pb=new CompoundTag();
        check(RoadSpoils.take(b,B,pb,RoadSpoils.offer(cb,pb),FIELD,TAKE_BOW,0,cb.revision,6,true,true)==OK,
                "bow at arrival");
        act(b,B,SHELTER,GIVE,0,OK);
        check(b.coins(B)==15&&b.coins(A)==6,"wages changed");
        b.escorts.close(b,c,Result.SLAIN,1);
        b=again(b);
        c=clearRoad(b,A);
        check(RoadSpoils.offer(c,p)!=null&&!pick.equals(RoadSpoils.offer(c,p)),"later road blocked");
        check(RoadSpoils.take(b,A,p,pick,FIELD,TAKE_BLADE,0,c.revision,6,true,true)==CHANGED,"old run replay");
        approach(c);
        ok(b,SHELTER,GIVE,0);
        check(!again(b).escorts.live(A).spoils&&b.coins(A)==15,"optional choice blocked pay");
        for(var reason:List.of(Result.SLAIN,Result.FLED,Result.MULE,Result.LOST)){
            b=read(pending);c=b.escorts.live(A);
            if(reason==Result.MULE)check(c.drop(M)&&RoadSpoils.offer(c,new CompoundTag())==null,"dead mule");
            if(reason==Result.FLED)ok(b,FIELD,ABORT,0);else b.escorts.close(b,c,reason,1);
            b=again(b);c=b.escorts.live(A);
            check(!c.spoils&&b.coins(A)==6&&RoadSpoils.take(b,A,new CompoundTag(),pick,FIELD,
                    TAKE_BLADE,0,c.revision,6,true,true)==CHANGED,"award after "+reason);
        }
        b=new VoyageBook();ok(b,FARM,START,0);fork(b,A,true);c=b.escorts.live(A);
        approach(c);
        check(!c.clearAmbush()&&RoadSpoils.offer(again(b).escorts.live(A),new CompoundTag())==null,"woodland spoof");
    }
    private static void malformed()throws IOException{
        var b=new VoyageBook();
        ok(b,FARM,HIRE,0);ok(b,FARM,START,0);
        act(b,B,FARM,START,0,OK);
        for(var c:b.escorts.people.values())reach(c,Stage.ROAD,8);
        var data=save(again(b));
        var logger=(Logger)LogManager.getLogger(VoyageBook.class);
        var filter=new AbstractFilter(){
            @Override public Result filter(LogEvent event){
                return VoyageBook.class.getName().equals(event.getLoggerName())&&event.getThrown()!=null&&
                        event.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")?Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(filter);
        try{
            independent();
            corrupt(data,t->rows(t).getCompound(0).putIntArray("trips",new int[]{-1,0,0}));
            corrupt(data,t->rows(t).getCompound(0).putIntArray("trips",new int[]{1,0,0}));
            corrupt(data,t->rows(t).getCompound(0).putInt("serviceBonus",2));
            corrupt(data,t->rows(t).getCompound(0).putUUID("spoilsFor",rows(t).getCompound(0).getUUID("run")));
            var proof=new VoyageBook();clearRoad(proof,A);
            corrupt(save(proof),t->rows(t).getCompound(0).putUUID("spoilsFor",B));
            corrupt(save(proof),t->rows(t).getCompound(0).putInt("spoilsFor",1));
            corrupt(data,t->t.remove(EscortSave.BASE));
            corrupt(data,t->t.remove(EscortSave.KEY));
            corrupt(data,t->t.putInt("version",1));
            corrupt(data,t->t.putInt(EscortSave.BASE,8));
            corrupt(data,t->t.getCompound(EscortSave.KEY).putInt("pending",1));
            corrupt(data,t->t.getCompound(EscortSave.KEY).putLong("day",-1));
            corrupt(data,t->t.put("purses",new ListTag()));
            corrupt(data,t->rows(t).getCompound(1).putUUID("run",rows(t).getCompound(0).getUUID("run")));
            corrupt(data,t->rows(t).getCompound(1).putUUID("owner",rows(t).getCompound(0).getUUID("owner")));
            corrupt(data,t->rows(t).getCompound(0).putString("stage","ARRIVED"));
            corrupt(data,t->rows(t).getCompound(0).putDouble("metres",Double.NaN));
            corrupt(data,t->rows(t).getCompound(0).putInt("food",7));
            corrupt(data,t->rows(t).getCompound(0).putInt("kit",8));
            corrupt(data,t->rows(t).getCompound(0).putInt("ticks",EscortLedger.MEAL));
            corrupt(data,t->rows(t).getCompound(0).putFloat("hp6",Float.NaN));
            corrupt(data,t->rows(t).getCompound(0).getCompound("at6").putDouble("z",999));
        }finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(filter);}
    }
    private static void lastHire()throws IOException{
        var b=new VoyageBook();
        ok(b,FARM,HIRE,0);
        var c=b.escorts.live(A);
        check(c.drop(0),"missing recruit");
        c.issue[0]=100_000_000;c.issue[1]=99_999_999;c.dead=c.issue[0]+c.issue[1];
        b.escorts.revision=c.revision=4L*c.dead;
        b=again(b);c=b.escorts.live(A);
        check(!EscortLedger.permitted(c,FARM,HIRE,0)&&EscortLedger.permitted(c,FARM,HIRE,1),
                "exhausted slot hid the next recruit");
        act(b,A,FARM,HIRE,0,CHANGED);
        ok(b,FARM,HIRE,1);
        b=again(b);c=b.escorts.live(A);
        check(c.issue[1]==100_000_000&&c.drop(1)&&b.coins(A)==4,"last hire");
        act(b,A,FARM,HIRE,1,CHANGED);
        long limit=Long.MAX_VALUE/2;
        b.escorts.revision=limit;
        act(b,A,FARM,HIRE,2,CHANGED);
        b.escorts.revision=limit-1;c.revision=limit;
        act(b,A,FARM,HIRE,2,CHANGED);
        c.revision=limit-1;
        ok(b,FARM,HIRE,2);
        b=again(b);
        check(b.escorts.live(A).issue[2]==1&&b.coins(A)==3,"last valid revision");
    }
    private static void airborne(){
        var saved=new net.minecraft.world.phys.Vec3(93.80327583275226,84.93631907901668,-2.7522469745468023);
        var grass=new net.minecraft.world.phys.Vec3(saved.x,84,saved.z);
        check(EscortMarch.landing(saved,grass)==grass,"resume knocked-back .34 fighter");
        check(EscortMarch.landing(saved,null)==saved,"missing or obstructed floor");
        check(EscortMarch.landing(saved,grass.add(.1,0,0))==saved,"do not relocate along the road");
        check(EscortMarch.landing(saved,grass.add(0,0,.1))==saved,"do not relocate across the road");
        check(EscortMarch.landing(saved,saved.add(0,.8,0))==saved,"do not lift to another floor");
        check(EscortMarch.landing(saved,saved.add(0,-.6,0))==saved,"normal step still uses original checks");
        check(EscortMarch.landing(saved,saved.add(0,-1.11,0))==saved,"do not drop to a lower level");
    }
    private static void waypoints(){
        var road=EscortTrail.route(false);
        var grove=EscortTrail.route(true);
        // Real DIRECT save: the route meter was already capped. The old
        // lookahead stopped the animal 1.611 m from a 1.5 m arrival gate.
        double along=128.11404241179022,x=87.10410107917035,z=.34866041752829247;
        var old=road.at(along+1.65);
        var next=EscortMarch.lead(Stage.DIRECT,road,along);
        check(Math.hypot(old.x()-x,old.z()-z)<.32,"old aim did not reproduce halt");
        check(Math.hypot(next.x()-x,next.z()-z)>1.5&&Math.abs(next.x()-85.5)<1e-7&&
                Math.abs(next.z()-.5)<1e-7,"overshot animal must walk back to contact");
        for(Stage stage:List.of(Stage.ROAD,Stage.DIRECT,Stage.WOODS,Stage.CLEAR)){
            var path=stage==Stage.WOODS?grove:road;
            double end=switch(stage){
                case ROAD->path.fork();
                case DIRECT->path.fork()+12;
                case WOODS->path.merge();
                default->path.length();
            };
            check(EscortMarch.legEnd(stage,path)==end,"unexpected gate "+stage);
            check(EscortMarch.lead(stage,path,end-3).equals(path.at((end-3)+1.65)),"normal pace "+stage);
            for(double d:new double[]{-1.64,-1,-.01,0,.05,1.65})
                check(EscortMarch.lead(stage,path,end+d).equals(path.at(end)),"lead beyond "+stage+" "+d);
        }
    }
    public static void main(String[] args)throws IOException{
        waypoints();airborne();
        routes();service();losses();shared();mixedLedger();spoils();malformed();lastHire();
        System.out.printf("ESCORT_LEDGER_OK routes=2 pay=9/6 prices=1/2/3 checks=%d binary=%d locked=%d%n",checks,reads,locked);
    }
}
