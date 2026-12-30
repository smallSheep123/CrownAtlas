package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.LandLedger.Action.*;
import static cn.crownatlas.LandLedger.Stop.*;

/** One player's economy from a new save. Travel and reach are fixtures,
 * not measured riding times. No seed money, combat loot or free iron.
 * The last target is a cash reserve, not a housing transaction. */
public final class FirstEstateCheck {
    private static final UUID OWNER=new UUID(47,101),HORSE=new UUID(47,102);
    private static final int DAY=24_000,RESERVE=30;
    private VoyageBook book=new VoyageBook();
    private long now,freightPay,ironCost,ironSales,profit;
    private int loops,reads,checks,lost,shortages;

    private long cash(){return book.coins(OWNER);}
    private void check(boolean ok,String why){
        if(!ok)throw new AssertionError("tick "+now+" "+why);
        checks++;
    }
    private void at(long clock){
        check(now<=clock,"time reversed");
        now=clock;
        book.settleWorks(now);
    }
    private void reload()throws IOException{
        var before=book.save(new CompoundTag());
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(before,bytes);
        book=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!book.locked()&&!book.isDirty()&&before.equals(book.save(new CompoundTag())),"save round trip");
        reads++;
    }
    private void escort(EscortLedger.Place place,EscortLedger.Act action){
        var e=book.escorts;
        check(e.act(book,OWNER,place,action,0,e.view(OWNER).revision,cash(),now,book.grainPrice(now),true)
                ==EscortLedger.Answer.OK,"solo "+action);
    }
    private void walk(EscortLedger.Stage next,double metres,long arrival){
        var c=book.escorts.live(OWNER);
        var point=EscortTrail.route(c.woods).at(metres);
        for(long t=now;t<arrival;t++)c.stepClock();
        at(arrival);
        c.metres=metres;
        c.feet[EscortLedger.MULE]=new EscortLedger.Spot(point.x(),point.y(),point.z(),point.yaw());
        c.advance(next);
    }
    private void solo()throws IOException{
        check(cash()==6&&!book.account(OWNER),"new purse");
        at(300);
        escort(EscortLedger.Place.FARM,EscortLedger.Act.START);
        walk(EscortLedger.Stage.FORK,EscortTrail.route(false).fork(),1800);
        escort(EscortLedger.Place.FIELD,EscortLedger.Act.WOODS);
        walk(EscortLedger.Stage.CLEAR,EscortTrail.route(true).merge(),2700);
        walk(EscortLedger.Stage.ARRIVED,EscortTrail.route(true).length(),3100);
        escort(EscortLedger.Place.SHELTER,EscortLedger.Act.GIVE);
        reload();
        var c=book.escorts.live(OWNER);
        check(c.count()==0&&!c.active()&&c.delivered==1&&cash()==12,"solo wages");
    }
    // Advance an independent convoy with the real distant twenty-tick cadence.
    // Nobody clears the picket. After a loss the driver takes the forest road.
    private void morning(int day){
        long start=(day-1L)*DAY+(day==1?3200:20),before=cash();
        at(start);
        var j=book.bridge.journey;
        check(j.schedule(now,now,3,book.escorts.active(OWNER)),"morning departure");
        for(long t=start+20;!j.finished()&&t<start+5000;t+=20){
            at(t);
            j.tick(now,now,3,false,false);
        }
        boolean back=day%2!=0;
        check(j.finished()&&j.trip().stolen()==(back?2:0)&&j.trip().sold()==(back?0:4),"convoy result");
        check(before==cash()&&book.escorts.live(OWNER).delivered==1,"convoy minted a personal receipt");
        if(back)lost++;
    }
    private void move(LandLedger.Stop here,LandLedger.Action action){
        long before=cash();
        var v=book.land.preview(OWNER,HORSE,here,now,book.market().pack(HORSE).size(),book.grainPrice(now));
        check(LandLedger.transaction(book,OWNER,HORSE,here,now,v,before,action),"road "+action);
        long delta=cash()-before;
        check(delta==switch(action){
            case ACCEPT,RETURN->0;
            case DELIVER->v.wage();
            case BUY_IRON->-v.buy();
            case SELL_IRON->v.sell();
        },"purse "+action);
        if(action==DELIVER)freightPay+=delta;
        if(action==BUY_IRON)ironCost-=delta;
        if(action==SELL_IRON)ironSales+=delta;
    }
    private void circuit(long start)throws IOException{
        at(start);
        long before=cash(),pay=freightPay,buy=ironCost,sell=ironSales;
        move(NORTH,ACCEPT);
        if(++loops==1){
            reload();
            check(cash()==0&&book.land.carryingFeed(HORSE),"free first load");
        }
        at(start+1500);
        move(BRIDGE,DELIVER);
        int bars=loops==1?1:2;
        for(int i=0;i<bars;i++)move(BRIDGE,BUY_IRON);
        check(book.land.count(HORSE)==bars,"loaded iron");
        at(start+3000);
        for(int i=0;i<bars;i++)move(NORTH,SELL_IRON);
        check(book.land.count(HORSE)==0&&book.land.delivered()==loops,"finished circuit");
        System.out.printf("day=%d north-bridge-north=%d cash=%d wage=+%d iron=%d cost=-%d sales=+%d balance=%d%n",
                now/DAY+1,loops,before,freightPay-pay,bars,ironCost-buy,ironSales-sell,cash());
    }
    private BirchWorks.View shop(){
        return book.works.view(OWNER,now,book.ironSupply(),book.grainPrice(now));
    }
    private void order(BirchWorks.Act action){
        var v=shop();
        long before=cash();
        check(HouseholdPlan.daytime(now)&&book.works.act(book,OWNER,now,v,before,action),"daytime "+action);
        if(action==BirchWorks.Act.COLLECT)profit+=v.till();
        check(cash()-before==switch(action){
            case BUY->-v.price();
            case COLLECT->v.till();
            default->0;
        },"shop balance");
    }
    private void run()throws IOException{
        solo();
        morning(1);
        at(7600);
        check(SaddleBook.PRICE==12&&book.mounts.buy(book,OWNER,HORSE,cash())&&cash()==0,"purchase horse");
        System.out.println("travel=simulated ticksPerDay=24000 day=1 start=6 woodsEscort=+6 horse=-12 balance=0");
        for(int day=1;day<=2;day++){
            if(day==2)morning(day);
            long first=(day-1L)*DAY+(day==1?8000:5000);
            for(int leg=0;leg<3;leg++){
                check(cash()<BirchWorks.PRICE,"unnecessary circuit");
                circuit(first+4000L*leg);
            }
        }
        check(cash()==39&&loops<=7&&book.ironSupply()==11,"first shop affordable");
        morning(3);
        at(2L*DAY+6000);
        check(book.tomorrowGrain(now)==3&&book.grainPrice(now)<3,"loss changes tomorrow's price only");
        order(BirchWorks.Act.BUY);
        reload();
        check(cash()==3&&shop().stock()==2&&OWNER.equals(book.works.owner())&&
                shop().mode()==BirchWorks.Mode.TOOLS,"prior sales did not stock the new forge");
        System.out.printf("day=3 birchSmithy=-%d balance=%d stock=2 tomorrowGrain=3%n",BirchWorks.PRICE,cash());
        order(BirchWorks.Act.ARMS);
        morning(4);
        at(3L*DAY+6000);
        check(book.grainPrice(now)==3&&shop().local()==0&&shop().stock()==0&&
                shop().made()==1&&shop().till()==5,"shortage stopped local supply after arms batch");
        shortages++;
        order(BirchWorks.Act.COLLECT);
        order(BirchWorks.Act.TOOLS);
        circuit(3L*DAY+11000);
        reload();
        check(shop().stock()==2&&shop().supplied()==13&&shop().made()==1&&cash()==18,"north replenishment");
        int day=4;
        while(cash()+shop().till()<RESERVE&&day<20){
            morning(++day);
            at((day-1L)*DAY+6000);
            if(shop().local()==0)shortages++;
            if(day==5)check(shop().made()==2&&shop().till()==2&&shop().stock()==2,"tools from delivered iron");
        }
        order(BirchWorks.Act.COLLECT);
        reload();
        check(HORSE.equals(book.mounts.owned(OWNER))&&shop().till()==0&&cash()>=RESERVE&&
                cash()==6+6-SaddleBook.PRICE+freightPay-ironCost+ironSales-BirchWorks.PRICE+profit,"cash reserve");
        System.out.printf("FIRST_ESTATE_OK checks=%d reloads=%d day=%d tick=%d loops=%d convoyLosses=%d shortageDays=%d "+
                "wages=%d ironCost=%d ironSales=%d forgeCollected=%d cash=%d reserveTarget=%d housingPurchased=false%n",
                checks,reads,day,now,loops,lost,shortages,freightPay,ironCost,ironSales,profit,cash(),RESERVE);
    }
    public static void main(String... args)throws IOException{new FirstEstateCheck().run();}
}
