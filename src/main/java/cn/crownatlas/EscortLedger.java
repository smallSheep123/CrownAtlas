package cn.crownatlas;

import cn.crownatlas.provisions.SquadProvisions;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static java.lang.Math.*;

/** The purse, the roster and the signed receipt belong to one save commit.
 * All mutations happen on the owning level thread. Positions are snapshots,
 * never orders from a client. Only camp interactions can spend silver. */
final class EscortLedger {
    static final int GUARDS=3, MULE=6, FULL=20, PROVISIONS=3, CAP=6, MEAL=360;
    static final int BOWMAN=4, QUIVER=8;
    static final int MAX_ISSUE=100_000_000;
    static final long MAX_REVISION=Long.MAX_VALUE/2;
    static final int HIRE=1, ARM=4, HEAL=1, HIGH=9, LOW=6;
    enum Place { FIELD, FARM, SHELTER }
    enum Stage { HOME, ROAD, FORK, DIRECT, WOODS, FIGHT, CLEAR, ARRIVED }
    enum Result { NONE, DELIVERED, FLED, SLAIN, MULE, LOST }
    enum Act { HIRE, KIT, HEAL, FOOD, START, DIRECT, WOODS, STOP, WALK, GUARD, ATTACK, ABORT, GIVE,
        WEAPON(ARM), SHIELD(2), BOW(4), ARROWS(1), MAIL(9), TAKE_BLADE, TAKE_BOW, SELL_SPOIL, FOLLOW, STAND_DOWN, REPORT_TRACKS;
        final int price;
        Act(){this(0);}
        Act(int price){this.price=price;}
        boolean personal(){return price>0;}
        boolean salvage(){return this==TAKE_BLADE||this==TAKE_BOW;}
    }
    enum Answer { OK, CHANGED, NEED_COIN, LOCKED, BUSY, DISTANT, PACK_FULL }
    static final class Company {
        final UUID owner;
        UUID run;
        Stage stage=Stage.HOME;
        Result last=Result.NONE;
        long revision;
        int delivered,failed,food,dead;
        final RoadReserve[] effort=new RoadReserve[MULE];
        final int[] issue=new int[GUARDS], trips=new int[GUARDS];
        final float[] hp=new float[7];
        final Spot[] feet=new Spot[7];
        int armoured,falling,morale=60,ticks,absent,arrowsSpent;
        boolean woods,paused,guard,ate,spoils,publicFight,passed;
        // Unspent equipment receipts in issue order, independent of the active job.
        final Map<UUID,Integer> recovered=new java.util.LinkedHashMap<>();
        long lastField,finds;
        double metres;
        Company(UUID owner){this.owner=owner;}
        boolean active(){return stage!=Stage.HOME;}
        int count(){
            int n=0;
            for(int i=0;i<GUARDS;i++)if(hp[i]>0)n++;
            return n;
        }
        int pay(){return woods?LOW:HIGH;}
        int name(int i){return i+3*((max(1,issue[i])-1)%3);}
        boolean kit(int i){return (armoured&(1<<i))!=0;}
        // Never persist an additional rank. A replacement gets a new issue
        // and trips reset to zero. Prior saves already store both counters.
        int serviceBonus(int i){
            if(i<0||i>=GUARDS||issue[i]<=0||!(hp[i]>0)||trips[i]<1)return 0;
            return trips[i]>=3?2:1;
        }
        boolean withdrawn(int i){return (falling&(1<<i))!=0;}
        int retreatHealth(){return morale<50?9:4;}
        void change(){revision++;}
        void advance(Stage next){stage=next;change();}
        boolean canRecover(){
            return run!=null&&!woods&&!passed&&hp[MULE]>0&&(stage==Stage.CLEAR||stage==Stage.ARRIVED);
        }
        boolean clearAmbush(){
            if(stage!=Stage.FIGHT||woods||run==null||hp[MULE]<=0||hp[3]!=0||hp[4]!=0||hp[5]!=0)return false;
            spoils=true;
            advance(Stage.CLEAR);
            return true;
        }
        boolean drop(int i){
            if(hp[i]<=0)return false;
            hp[i]=0;feet[i]=null;
            if(i==BOWMAN)arrowsSpent=0;
            if(i<MULE)effort[i]=null;
            if(i<GUARDS){
                dead++;
                falling&=~(1<<i);
                armoured&=~(1<<i);
            }
            change();
            return true;
        }
        void start(){
            run=UUID.randomUUID();
            metres=0;ticks=absent=falling=arrowsSpent=0;
            paused=woods=ate=guard=spoils=publicFight=passed=false;
            hp[MULE]=FULL;
            advance(Stage.ROAD);
        }
        // A short job has one scheduled meal. Pause the active clock at a
        // halt or on logout. No extra demand for a long conversation.
        boolean stepClock(){
            if(!active()||paused||stage==Stage.FORK||stage==Stage.ARRIVED||ate)return false;
            if(++ticks<MEAL)return false;
            ate=true;
            int mouths=count();
            if(mouths==0)return false;
            var state=new SquadProvisions(run,0,0,0,MEAL,
                    new SquadProvisions.Policy(MEAL,1,15,25),
                    new SquadProvisions.Stock(0,food,CAP,0),morale);
            var meal=state.meal(new SquadProvisions.Event(run,1,0,ticks),MEAL,mouths);
            food=(int)meal.after().stock().carried();
            morale=meal.after().morale();
            change();
            return true;
        }
        void end(Result reason){
            last=reason;
            if(reason==Result.DELIVERED){
                delivered++;
                for(int i=0;i<GUARDS;i++)if(hp[i]>0)trips[i]++;
            }else failed++;
            run=null;paused=woods=ate=guard=spoils=publicFight=passed=false;
            falling=ticks=absent=arrowsSpent=0;metres=0;
            java.util.Arrays.fill(hp,GUARDS,hp.length,0);
            java.util.Arrays.fill(feet,null);
            java.util.Arrays.fill(effort,null);
            advance(Stage.HOME);
        }
    }
    record Spot(double x,double y,double z,float yaw) {
        Spot {
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||
                    x< -64||x>208||z< -88||z>112||y<40||y>124)
                throw new IllegalArgumentException("off the Greenfield road");
        }
    }

    final Map<UUID,Company> people=new HashMap<>();
    long day,revision;
    int today,pending;
    // One shared two-day grain board at both ends. A price lasts through
    // the next day only. Reading a board, sleeping or buying supplies
    // never creates deliveries. A backwards clock cannot reopen a day.
    long day(long clock){return max(day,max(0,clock)/24000L);}
    int quote(long clock){
        long d=day(clock)-day;
        return 2+Integer.signum(d==0?today:d==1?pending:0);
    }
    int tomorrow(long clock){return 2+Integer.signum(day(clock)==day?pending:0);}
    boolean dawn(long clock){
        long next=day(clock);
        if(next==day)return false;
        today=next-day==1?pending:0;pending=0;day=next;
        return true;
    }
    private void receipt(long clock,int delta){
        dawn(clock);
        pending=addExact(pending,delta);
    }
    Company view(UUID owner){var c=people.get(owner);return c==null?new Company(owner):c;}
    Company live(UUID owner){return people.get(owner);}
    boolean active(UUID id){var c=people.get(id);return c!=null&&c.active();}
    private static boolean near(Place place){return place!=Place.FIELD;}
    static boolean permitted(Company c,Place place,Act act,int i){
        if(i<0||i>=GUARDS||act.ordinal()>=Act.FOOD.ordinal()&&i!=0)return false;
        return switch(act){
            case HIRE->place==Place.FARM&&!c.active()&&c.hp[i]==0&&c.issue[i]>=0&&c.issue[i]<MAX_ISSUE;
            case KIT->near(place)&&!c.active()&&c.hp[i]>0&&!c.kit(i);
            case HEAL->near(place)&&!c.active()&&c.hp[i]>0&&c.hp[i]<FULL;
            case WEAPON,SHIELD,BOW,ARROWS,MAIL->near(place)&&!c.active();
            case FOOD->near(place)&&!c.active()&&c.food+PROVISIONS<=CAP;
            case START->place==Place.FARM&&!c.active();
            case DIRECT,WOODS->c.stage==Stage.FORK;
            case STOP,WALK->(c.stage==Stage.ROAD||c.stage==Stage.DIRECT||c.stage==Stage.WOODS||
                    c.stage==Stage.CLEAR)&&c.paused==(act==Act.WALK);
            case GUARD,ATTACK->c.stage==Stage.FIGHT&&c.guard==(act==Act.ATTACK);
            case ABORT->c.active();
            // Never accept a salvage choice through the ordinary trade path.
            case TAKE_BLADE,TAKE_BOW,SELL_SPOIL,FOLLOW,STAND_DOWN,REPORT_TRACKS->false;
            case GIVE->place==Place.SHELTER&&c.stage==Stage.ARRIVED&&c.hp[MULE]>0;
        };
    }
    Answer act(VoyageBook book,UUID who,Place place,Act a,int i,long expected,
               long cash,long clock,int quotedPrice,boolean inReach){
        if(book.locked()||book.escorts!=this)return Answer.LOCKED;
        var c=view(who);
        if(expected!=c.revision||book.coins(who)!=cash||!permitted(c,place,a,i)||
                a==Act.FOOD&&book.grainPrice(clock)!=quotedPrice)return Answer.CHANGED;
        if(!EscortCapacity.order(this,c,a,clock))return Answer.CHANGED;
        if(a!=Act.ABORT&&c.active()&&!inReach)return Answer.DISTANT;
        if(a==Act.START&&(book.contract(who)!=null||who.equals(book.packWork.helper())||book.parcels.carrying(who)||
                book.land.carryingFeed(book.mounts.owned(who))))
            return Answer.BUSY;
        int cost=switch(a){
            case HIRE->HIRE;
            case KIT->ARM;
            case WEAPON,SHIELD,BOW,ARROWS,MAIL->a.price;
            case HEAL->HEAL;
            case FOOD->quotedPrice;
            case GIVE->-c.pay();
            default->0;
        };
        if(cash<cost)return Answer.NEED_COIN;
        if(cost<0&&cash>Long.MAX_VALUE-1024)return Answer.CHANGED;
        if(!people.containsKey(who))people.put(who,c);
        // Also open a real account for a first, unaccompanied free job.
        dawn(clock);
        book.credit(who,-cost);
        switch(a){
            case WEAPON,SHIELD,BOW,ARROWS,MAIL->{} // The server has already reserved room for every item.
            case HIRE->{
                c.issue[i]++;c.trips[i]=0;c.hp[i]=FULL;
                if(c.count()==1)c.morale=60;
            }
            case HEAL->c.hp[i]=FULL;
            case KIT->c.armoured|=1<<i;
            case FOOD->c.food+=PROVISIONS;
            case START->c.start();
            case STOP,WALK->c.paused=a==Act.STOP;
            case GUARD,ATTACK->c.guard=a==Act.GUARD;
            case DIRECT,WOODS->{c.woods=a==Act.WOODS;c.advance(c.woods?Stage.WOODS:Stage.DIRECT);}
            case ABORT,GIVE->{
                close(book,c,a==Act.GIVE?Result.DELIVERED:Result.FLED,clock);
                return Answer.OK;
            }
        }
        c.change();revision++;book.setDirty();
        return Answer.OK;
    }
    void close(VoyageBook book,Company c,Result why,long clock){
        if(!c.active()||book.escorts!=this||c!=people.get(c.owner)||book.locked())return;
        if(!EscortCapacity.finish(this,c,why==Result.DELIVERED,day(clock)==day?pending:0))return;
        // Cancelling at the gate must not inflate tomorrow's prices.
        if(why==Result.DELIVERED){
            receipt(clock,-1);
            book.orders.delivered(c.owner,true);
        }
        else if(c.stage!=Stage.ROAD)receipt(clock,1);
        c.end(why);revision++;book.setDirty();
    }
}
