package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger;
import cn.crownatlas.trade.TradeLedger.Account;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.BridgeConsignment.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;

/**
 * One farm shipment each morning. The time of day schedules departures and
 * prices. Only server ticks travel the road. A conversation, obstruction or
 * turn spends the tick without earning the next metre.
 */
final class BridgeJourney {
    private static final int VERSION=12;
    private static final String KEY="bridgeRoad",PREVIOUS="beforeBridge";
    private static final TradeLedger.Key GRAIN=new TradeLedger.Key("greenfields","south-mule","longbridge","grain");
    static final int SACKS=4,LEAD=300,WAIT=720,BOOT=540;
    private static final long DAY=24_000;
    private static final TradeLedger OPENING=new TradeLedger(GRAIN,0,0,
            new Account(SACKS,SACKS,0),new Account(0,SACKS,4),new Account(0,SACKS,8));
    private UUID world;
    private BridgeMarket market=BridgeMarket.open();
    private BridgeConsignment trip;
    private long day=-1,deadline;
    // Observations are session-only. Keep the preceding cutoff for a short
    // day crossed in bed, so an old print cannot jump over a departure.
    private long previousDeparture=-1;
    private boolean robbed;
    private final BirchOffice office;
    BridgeJourney(){this(null);}
    BridgeJourney(BirchOffice office){this.office=office;}
    long loaded(){return trip==null||finished()?market.serial():market.serial()+1;}
    BridgeConsignment trip(){return trip;}
    boolean robbed(){return robbed;}
    long deadline(){return deadline;}
    boolean finished(){
        return trip!=null&&switch(trip.stage()){
            case DELIVERED,RETREATED,LOST->true;
            default->false;
        };
    }
    private static UUID identity(UUID world,String name){
        return UUID.nameUUIDFromBytes((world+"/"+name).getBytes(StandardCharsets.UTF_8));
    }
    private static Plan plan(UUID world,long serial,long departure,boolean woods){
        var batch=identity(world,"grain/"+serial);
        var merchant=identity(world,"drover");
        var crew=List.of(new Member(merchant,20),new Member(identity(world,"mule"),20));
        var route=EscortTrail.route(woods);
        long steps=(long)Math.ceil(route.length()*10);
        // Stop short of the sentry, on the safe side of the line a player
        // can cross to engage. The detour has a checkpoint but no ambush.
        long gate=(long)Math.ceil((route.fork()+8)*steps/route.length());
        var load=new TradeLedger.Quote(GRAIN,1,0,TradeLedger.Side.BUY_AT_SOURCE,SACKS,1);
        return new Plan(world,batch,merchant,woods,departure,gate,steps,crew,load,2);
    }
    boolean schedule(long now,long clock,int guards,boolean occupied){
        return schedule(now,clock,guards,occupied,null);
    }
    boolean schedule(long now,long clock,int guards,boolean occupied,BridgeWarning warning){
        if(occupied||guards<0||guards>3||now<BOOT||clock<0||clock/DAY<=day||clock%DAY>9000||
                trip!=null&&!finished()||now>Long.MAX_VALUE-10_000||market.serial()==Long.MAX_VALUE)return false;
        if(world==null)world=UUID.randomUUID();
        // A previous loss is a reason for the next driver to take the
        // detour. If the camp is clear the main road is safe again.
        boolean woods=guards>0&&trip!=null&&trip.stolen()>0;
        long serial=market.serial()+1;
        boolean wait=warning!=null&&warning.onLoad(world,identity(world,"grain/"+serial),clock/DAY,now);
        if(trip!=null)previousDeparture=trip.plan().departure();
        trip=BridgeConsignment.load(plan(world,serial,now+LEAD+(wait?BridgeWarning.DELAY:0),woods),OPENING);
        day=clock/DAY;deadline=0;robbed=false;
        return true;
    }
    BridgeWarning.Target nextLoad(long now,long clock){
        if(trip==null||now<0||now>Long.MAX_VALUE-10_000||clock<0||clock/DAY<day)return null;
        var plan=trip.plan();
        if(now<plan.departure()){
            if(clock/DAY!=day||trip.revision()!=0||trip.stage()!=ROAD||trip.progress()!=0||
                    plan.departure()-now>LEAD+BridgeWarning.DELAY)return null;
            return new BridgeWarning.Target(world,plan.batch(),day,plan.departure());
        }
        if(now<trip.time())return null;
        // The market advances its serial only after the previous load settles.
        int ahead=finished()?1:2;
        if(market.serial()>Long.MAX_VALUE-ahead)return null;
        long morning=Math.max(day+1,clock/DAY+(clock%DAY>9000?1:0));
        if(morning>Long.MAX_VALUE/DAY)return null;
        return new BridgeWarning.Target(world,identity(world,"grain/"+(market.serial()+ahead)),morning,0);
    }
    boolean covers(BridgeWarning.Target target,long made,long now){
        return target.departure()==0?made>trip.plan().departure():
                target.departure()-now<=LEAD&&made>previousDeparture;
    }
    boolean hold(BridgeWarning.Target target,long now){
        if(target==null||target.departure()<=now||target.departure()-now>LEAD||
                !target.equals(nextLoad(now,day*DAY)))return false;
        // The cart was already loaded. Move only the unopened departure,
        // preserving its exact ledger, roster, destination and route.
        var s=trip.snapshot();
        var later=plan(world,market.serial()+1,target.departure()+BridgeWarning.DELAY,s.plan().woods());
        trip=BridgeConsignment.restore(world,new Snapshot(s.version(),later,s.opening(),s.ledger(),
                s.side(),s.stage(),s.revision(),later.departure(),s.progress(),s.crew(),s.stolen()));
        return true;
    }
    private boolean threatened(int guards){return guards>0&&!trip.plan().woods();}
    long request(long now){
        if(now<=trip.time()||finished())return trip.progress();
        return switch(trip.stage()){
            case RETURNING->trip.progress()-1;
            case ROAD,CLEAR->trip.progress()+1;
            default->trip.progress();
        };
    }
    private void scene(){
        if(trip.side()==Side.DISTANT)trip=trip.takeOver(trip.ticket(),trip.time(),null);
    }
    private void away(){
        if(trip.side()==Side.SCENE)trip=trip.release(trip.ticket(),trip.time());
    }
    private void resolve(long now,int lost,Decision action){
        scene();
        trip=trip.report(trip.ticket(),now,new Outcome(trip.crew(),lost,action));
        deadline=0;
    }
    private void alarm(long now,int guards,boolean local){
        if(!threatened(guards))resolve(now,0,Decision.CONTINUE);
        // A 20-tick distant sample may already be past the arrival.
        // Start the window on the exact intercepted step, as on foot.
        else if(deadline==0)deadline=trip.time()+WAIT;
        else if(now>=deadline){
            // Only an unresolved road ambush spends the town's fitting.
            // Forest traffic, an actual rescue and personal theft bypass it.
            boolean covered=office!=null&&office.protects(loaded());
            int lost=(guards==1?1:2)-(covered?1:0);
            resolve(now,lost,lost==2?Decision.RETREAT:Decision.CONTINUE);
            if(covered)office.spent();
        }
        if(!local)away();
    }
    // No loading a second cargo when the driver disappears. In particular,
    // never turn a paused scene into an overdue remote trip at the handoff.
    boolean tick(long now,long clock,int guards,boolean local,boolean reached){
        if(trip==null||finished()||now<=trip.time()||guards<0||guards>3||now>Long.MAX_VALUE-5_000)return false;
        var prior=trip;
        if(local)scene();else away();
        if(trip.stage()!=INTERCEPTED){
            long next=request(now);
            if(local)trip=trip.move(trip.ticket(),now,reached?next:trip.progress());
            else if(trip.stage()==ROAD&&now-trip.time()>=trip.plan().intercept()-trip.progress()){
                // Stop exactly at the shared decision point, even during
                // a coarse update. An unseen attack allows the same rescue.
                long gateTime=trip.time()+trip.plan().intercept()-trip.progress();
                trip=trip.takeOver(trip.ticket(),gateTime,null);
            }else trip=trip.advance(trip.ticket(),now,null);
        }
        if(trip.stage()==INTERCEPTED)alarm(now,guards,local);
        if(finished()){
            int arrived=(int)trip.sold(),lost=(int)trip.stolen();
            int back=trip.stage()==RETREATED?SACKS-lost:0;
            var nextMarket=market.finish(market.serial()+1,Math.max(market.clock(),Math.max(day*DAY,clock)),SACKS,arrived,lost,back);
            if(nextMarket==market)throw new IllegalStateException("invalid bridge settlement");
            market=nextMarket;
        }
        return prior!=trip;
    }

    boolean canTake(long now){
        return trip!=null&&trip.stage()==INTERCEPTED&&trip.side()==Side.SCENE&&now>=trip.time()&&
                now<deadline&&!robbed&&trip.stolen()==0;
    }
    boolean take(Ticket seen,long now){
        if(!canTake(now)||trip.ticket()!=seen)return false;
        resolve(now,2,Decision.RETREAT);
        robbed=trip.stage()==RETURNING&&trip.stolen()==2;
        return robbed;
    }
    int quote(long clock,int personal){return market.quote(clock,personal);}
    int tomorrow(long clock,int personal){return market.tomorrow(clock,personal);}
    private BridgeMarket reliefMarket(long clock){
        if(robbed||trip==null||trip.stage()!=RETREATED||trip.stolen()!=2||trip.distributed()!=0)return market;
        return market.relief(clock,trip.ledger().cart().units());
    }
    int reliefTomorrow(long clock,int personal){return reliefMarket(clock).tomorrow(clock,personal);}
    boolean distribute(long clock){
        var next=reliefMarket(clock);
        if(next==market)return false;
        var empty=trip.distribute();
        if(empty==trip)return false;
        market=next;
        trip=empty;
        return true;
    }
    private CompoundTag row(){
        var tag=new CompoundTag();
        tag.putInt("v",1);
        tag.putUUID("world",world);
        tag.putLong("morning",day);
        tag.putLong("deadline",deadline);
        tag.putBoolean("taken",robbed);
        tag.put("price",market.save());
        tag.put("shipment",BridgeCargoTag.write(trip));
        return tag;
    }
    void wrap(CompoundTag t){
        if(trip==null){t.remove(PREVIOUS);t.remove(KEY);return;}
        t.putInt(PREVIOUS,t.getInt("version"));
        t.putInt("version",VERSION);
        t.put(KEY,row());
    }
    private boolean consistent(){
        long serial=finished()?market.serial():market.serial()+1;
        if(serial<=0||day<0||day>Long.MAX_VALUE/DAY||trip.plan().departure()<BOOT+LEAD||
                !trip.plan().equals(plan(world,serial,trip.plan().departure(),trip.plan().woods()))||
                !trip.snapshot().opening().equals(OPENING)||!trip.crew().equals(trip.plan().crew())||
                trip.stolen()>2||robbed&&trip.stolen()!=2||trip.plan().woods()&&trip.stolen()!=0)return false;
        if(finished()&&market.clock()/DAY<day)return false;
        if(trip.distributed()!=0&&(robbed||!market.balanced()))return false;
        if(trip.stage()==INTERCEPTED)return !trip.plan().woods()&&trip.stolen()==0&&deadline>trip.time()&&
                deadline-trip.time()<=WAIT;
        if(deadline!=0)return false;
        return switch(trip.stage()){
            case ROAD->trip.stolen()==0;
            case RETURNING,RETREATED->trip.stolen()==2;
            case CLEAR,DELIVERED->trip.stolen()<=1;
            default->false;
        };
    }
    int unwrap(CompoundTag t){return unwrap(t,t.getInt("version"));}
    int unwrap(CompoundTag t,int v){
        if(v!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw new IllegalArgumentException("orphan bridge manifest");
            return v;
        }
        int previous=t.getInt(PREVIOUS);
        if(!t.contains(PREVIOUS,Tag.TAG_INT)||previous<1||previous>=VERSION)
            throw new IllegalArgumentException("invalid bridge version");
        var tag=t.getCompound(KEY);
        if(!tag.hasUUID("world"))throw new IllegalArgumentException("missing bridge world");
        world=tag.getUUID("world");
        day=tag.getLong("morning");
        deadline=tag.getLong("deadline");
        robbed=tag.getBoolean("taken");
        market=BridgeMarket.read(tag.getCompound("price"));
        trip=BridgeCargoTag.read(world,tag.getCompound("shipment"));
        if(!consistent()||!row().equals(tag))throw new IllegalArgumentException("inconsistent bridge manifest");
        return previous;
    }
}
