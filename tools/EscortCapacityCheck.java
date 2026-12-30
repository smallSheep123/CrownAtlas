package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortLedger.Act.*;
import static cn.crownatlas.EscortLedger.Answer.*;
import static cn.crownatlas.EscortLedger.Place.*;

/** Test the shared grain board through real saves, orders and automatic losses.
 * All counters and positions belong to synthetic in-memory companies. */
public final class EscortCapacityCheck {
    private static final UUID A=new UUID(31,1),B=new UUID(31,2),H=new UUID(31,3);
    private static final int MAX=Integer.MAX_VALUE,MIN=Integer.MIN_VALUE;
    private static final long LIMIT=Long.MAX_VALUE/2;
    private static int checks;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook again(VoyageBook b){
        var t=save(b);b=VoyageBook.read(t);
        check(!b.locked()&&t.equals(save(b)),"committed unreadable state");
        return b;
    }
    private static void invalid(VoyageBook b){
        try{EscortSave.read(save(b),b,Map.of(A,6L,B,6L,H,6L));}
        catch(IllegalArgumentException expected){checks++;return;}
        throw new AssertionError("unsafe ledger accepted");
    }
    private static Company member(VoyageBook b,UUID who,boolean arrived){
        b.credit(who,0);
        var c=new Company(who);c.revision=10;b.escorts.people.put(who,c);
        if(arrived){
            c.start();c.metres=EscortTrail.route(false).length();c.advance(Stage.ARRIVED);
        }
        return c;
    }
    private static VoyageBook board(int wins,int losses,int today,int pending){
        var b=new VoyageBook();var c=member(b,H,false);
        c.delivered=wins;c.failed=losses;c.last=wins>0?Result.DELIVERED:Result.LOST;
        c.revision=b.escorts.revision=32+8L*((long)wins+losses);
        b.escorts.today=today;b.escorts.pending=pending;
        return b;
    }
    private static void act(VoyageBook b,UUID who,Act a,long time,Answer expect){
        var t=save(b);var e=b.escorts;
        var at=switch(a){case GIVE->SHELTER;case DIRECT,ABORT,STOP,WALK->FIELD;default->FARM;};
        check(e.act(b,who,at,a,0,e.view(who).revision,b.coins(who),time,e.quote(time),true)==expect,"order "+a);
        if(expect!=OK)check(save(b).equals(t),"partial "+a);
    }
    private static void direction(){
        for(int sign:new int[]{-1,1}){
            int wins=sign<0?0:2;
            invalid(board(wins,2-wins,sign,0));
            invalid(board(wins,2-wins,0,sign));
            invalid(board(2,2,sign,sign*2));
            int n=sign<0?1:2;
            invalid(board(n,3-n,2*sign,-sign));
            invalid(board(n,3-n,-sign,2*sign));
            again(board(3-n,n,2*sign,-sign));
            again(board(2,2,sign,sign));
        }
        invalid(board(MAX,2,MIN,-1)); // widen before negating, even when both buckets have the same sign
    }
    private static void receipts(){
        var b=board(MAX,0,0,MIN);
        var c=member(b,A,true);c.delivered=1;c.last=Result.DELIVERED;
        invalid(b); // direction is possible but the current delivery needs another negative slot
        act(b,A,GIVE,1,CHANGED);act(b,A,GIVE,1,CHANGED);
        check(b.coins(A)==6&&c.active(),"paid before overflow");
        act(b,A,GIVE,24001,OK); // the next day has a new bucket
        b=again(b);
        check(b.coins(A)==15&&b.escorts.today==MIN&&b.escorts.pending==-1,"new day");
        act(b,A,GIVE,24001,CHANGED);

        b=board(0,MAX,0,MAX);member(b,A,true);
        invalid(b);act(b,A,ABORT,1,CHANGED);
        b.escorts.pending=MAX-2;member(b,B,true);
        b.escorts.revision=LIMIT-1;invalid(b);
        b.escorts.revision=LIMIT-2;b=again(b);
        act(b,H,FOOD,1,CHANGED); // another player must not spend either closer's revision
        for(var id:new UUID[]{A,B}){
            c=b.escorts.live(id);c.drop(MULE);
            b.escorts.close(b,c,Result.MULE,1);
            b=again(b);
            check(!b.escorts.active(id)&&b.coins(id)==6,"automatic loss");
        }
        check(b.escorts.revision==LIMIT&&b.escorts.pending==MAX,"two losses");
    }
    private static void resume(){
        var b=board(1,0,0,0);member(b,A,false);
        b.escorts.revision=LIMIT-4;
        act(b,A,START,1,OK);act(b,A,STOP,1,CHANGED);
        b=board(1,0,0,0);member(b,A,false);
        b.escorts.revision=LIMIT-5;
        act(b,A,START,1,OK);act(b,A,STOP,1,OK);b=again(b);
        act(b,H,FOOD,1,CHANGED);
        act(b,A,WALK,1,OK);b=again(b);
        var c=b.escorts.live(A);c.metres=EscortTrail.route(false).fork();c.advance(Stage.FORK);
        act(b,A,DIRECT,1,OK);act(b,A,ABORT,1,OK);
        check(again(b).escorts.revision==LIMIT,"resume stranded at fork");
    }
    private static void reserves(){
        var b=board(1,0,0,0);var c=member(b,A,false);
        c.revision=LIMIT-19;act(b,A,START,1,CHANGED);
        c.revision=LIMIT-20;b.escorts.revision=LIMIT-2;act(b,A,START,1,CHANGED);
        b.escorts.revision=LIMIT-3;act(b,A,START,1,OK);
        b=again(b);act(b,A,STOP,1,CHANGED);
        c=b.escorts.live(A);c.metres=EscortTrail.route(false).fork();c.advance(Stage.FORK);
        act(b,A,DIRECT,1,OK);b=again(b);act(b,A,ABORT,1,OK);
        check(again(b).escorts.revision==LIMIT,"route choice stranded");

        b=board(1,0,0,0);c=member(b,A,true);
        c.revision=LIMIT-2;invalid(b);
        c.revision=LIMIT-3;c.spoils=true;b=again(b);c=b.escorts.live(A);
        var player=new CompoundTag();var claim=RoadSpoils.offer(c,player);
        check(claim!=null&&RoadSpoils.take(b,A,player,claim,FIELD,TAKE_BOW,0,c.revision,6,true,true)==CHANGED&&
                c.spoils&&player.isEmpty(),"loot consumed the final reserve");
        act(b,A,GIVE,1,OK);check(again(b).coins(A)==15,"delivery reserved");
    }
    public static void main(String[] args){
        direction();receipts();reserves();resume();
        System.out.println("ESCORT_CAPACITY_OK checks="+checks);
    }
}
