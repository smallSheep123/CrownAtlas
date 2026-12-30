package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortLedger.FULL;
import static cn.crownatlas.EscortLedger.GUARDS;
import static cn.crownatlas.EscortLedger.MEAL;
import static cn.crownatlas.EscortLedger.MULE;
import static cn.crownatlas.EscortLedger.Act.*;
import static cn.crownatlas.EscortLedger.Answer.*;
import static cn.crownatlas.EscortLedger.Place.*;

/**
 * A job releases its bodies but keeps the owner's roster. Within this save
 * a hire is identified by (owner, slot, issue), not by a rotating name or run.
 * Route stations, injuries and reasons for ending are inputs from the field.
 * No entities, simulated player movement or additional party store.
 *
 * After gradlew classes printCompilePath, run from the repository in PowerShell
 * $cp = "build/classes/java/main;" + (Get-Content .localbuild/classpath.txt -Raw)
 * javac -proc:none -encoding UTF-8 -cp $cp -d .localbuild/party tools/PartyTransitionCheck.java
 * java -ea -cp ".localbuild/party;$cp" cn.crownatlas.PartyTransitionCheck
 */
public final class PartyTransitionCheck {
    private static final UUID OWNER=new UUID(103,1);
    private static int cases,reads,checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var before=save(b);
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(before,bytes);
        var next=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!next.locked()&&before.equals(save(next)),"roster changed on reload");
        reads++;
        return next;
    }
    private static void order(VoyageBook b,Place at,Act act,int slot,Answer expected){
        var ledger=b.escorts;
        long rev=ledger.view(OWNER).revision,cash=b.coins(OWNER);
        int price=ledger.quote(0);
        var before=save(b);
        var answer=ledger.act(b,OWNER,at,act,slot,rev,cash,0,price,true);
        check(answer==expected,act+" slot "+slot+" got "+answer+" expected "+expected);
        if(expected!=OK){
            check(before.equals(save(b)),"rejected order changed roster");
            return;
        }
        var after=save(b);
        check(ledger.act(b,OWNER,at,act,slot,rev,cash,0,price,true)==CHANGED&&after.equals(save(b)),
                "replayed "+act);
    }
    private static void station(Company c,Stage stage,double metres){
        var path=EscortTrail.route(c.woods);
        c.metres=metres;
        for(int i=0;i<=MULE;i++){
            if(c.hp[i]<=0)continue;
            var p=i==MULE?path.at(metres):i<GUARDS?path.at(metres-2,i-1):EscortTrail.slot(i);
            c.feet[i]=new Spot(p.x(),p.y(),p.z(),p.yaw());
        }
        c.advance(stage);
    }
    private static Company depart(VoyageBook b,boolean woods){
        order(b,FARM,START,0,OK);
        var c=b.escorts.live(OWNER);
        for(int i=0;i<MEAL;i++)c.stepClock();
        station(c,Stage.FORK,EscortTrail.route(false).fork());
        order(b,FIELD,woods?WOODS:DIRECT,0,OK);
        if(!woods){
            c.hp[3]=c.hp[4]=FULL;
            station(c,Stage.FIGHT,c.metres+12);
            order(b,FIELD,GUARD,0,OK);
        }
        return c;
    }
    private static void deliver(VoyageBook b,Company c){
        var path=EscortTrail.route(c.woods);
        station(c,Stage.CLEAR,path.merge());
        station(c,Stage.ARRIVED,path.length());
        order(b,SHELTER,GIVE,0,OK);
    }
    // Stagger hiring to leave independent service histories of 3, 2 and 1.
    // Proceeds from three forest deliveries pay for the next job's equipment.
    private static CompoundTag veterans(){
        var b=new VoyageBook();
        for(int i=0;i<GUARDS;i++){
            order(b,FARM,HIRE,i,OK);
            if(i!=1)order(b,FARM,FOOD,0,OK);
            deliver(b,depart(b,true));
        }
        check(b.coins(OWNER)==17&&Arrays.equals(b.escorts.live(OWNER).trips,new int[]{3,2,1}),"setup");
        return save(b);
    }
    private static void transition(CompoundTag start,int gear,int fallen,Result why)throws IOException{
        var b=VoyageBook.read(start.copy());
        for(int i=0;i<GUARDS;i++)if((gear&(1<<i))!=0)order(b,FARM,KIT,i,OK);
        var c=depart(b,false);
        var run=c.run;
        // A wounded guard can retreat and survive. An adjacent wound stays above the threshold.
        check(c.retreatHealth()==4,"expected regular retreat threshold");
        float[] health={4,4.25f,20};
        System.arraycopy(health,0,c.hp,0,GUARDS);
        c.falling=1;
        for(int i=0;i<GUARDS;i++)if((fallen&(1<<i))!=0){
            check(c.drop(i)&&!c.drop(i)&&c.feet[i]==null&&!c.kit(i)&&!c.withdrawn(i),"duplicate death");
        }
        if(why==Result.LOST)c.absent=239;
        b=reload(b);
        c=b.escorts.live(OWNER);
        check(run.equals(c.run)&&c.stage==Stage.FIGHT&&c.falling==(1&~fallen),"lost fight state");
        order(b,FARM,HIRE,0,CHANGED);
        switch(why){
            case DELIVERED->{
                check(c.drop(3)&&c.drop(4),"missing bandits");
                deliver(b,c);
            }
            case FLED->order(b,FIELD,ABORT,0,OK);
            case MULE,SLAIN,LOST->{
                if(why==Result.MULE)check(c.drop(MULE),"missing mule");
                if(why==Result.LOST)c.absent++;
                b.escorts.close(b,c,why,0);
            }
            default->throw new AssertionError(why);
        }
        var ended=save(b);
        b.escorts.close(b,c,why,0);
        check(ended.equals(save(b)),"duplicate closure");
        b=reload(b);
        c=b.escorts.live(OWNER);
        int paid=why==Result.DELIVERED?1:0,dead=Integer.bitCount(fallen);
        long balance=17-4L*Integer.bitCount(gear)+9L*paid;
        check(c.last==why&&!c.active()&&c.run==null&&!c.guard&&c.absent==0&&c.falling==0,"job still active");
        check(c.delivered==3+paid&&c.failed==1-paid&&b.coins(OWNER)==balance,"job receipt");
        check(c.dead==dead&&c.count()==3-dead&&c.armoured==(gear&~fallen),"losses or kit");
        for(int i=0;i<=MULE;i++)check(c.feet[i]==null&&(i<GUARDS||c.hp[i]==0),"body retained");
        for(int i=0;i<GUARDS;i++){
            boolean lost=(fallen&(1<<i))!=0;
            check(c.issue[i]==1&&c.hp[i]==(lost?0:health[i])&&c.trips[i]==3-i+(lost?0:paid),"record "+i);
            order(b,SHELTER,HIRE,i,CHANGED);
            if(lost)order(b,FARM,HEAL,i,CHANGED);
            order(b,FARM,HIRE,i,lost?OK:CHANGED);
        }
        b=reload(b);
        order(b,FARM,START,0,OK);
        var next=b.escorts.live(OWNER);
        var started=save(b);
        b.escorts.close(b,c,Result.LOST,0); // detached reference from the previous save
        check(started.equals(save(b))&&next.active()&&!run.equals(next.run),"stale company closed new job");
        check(next.count()==3&&next.dead==dead&&b.coins(OWNER)==balance-dead,"recruitment balance");
        check(Arrays.stream(next.issue).sum()==next.count()+next.dead,"unaccounted hire");
        for(int i=0;i<GUARDS;i++){
            boolean fresh=(fallen&(1<<i))!=0;
            check(next.issue[i]==(fresh?2:1)&&next.hp[i]==(fresh?20:health[i])&&
                    next.trips[i]==(fresh?0:3-i+paid)&&next.kit(i)==(!fresh&&(gear&(1<<i))!=0),
                    "inheritance at slot "+i);
        }
        order(b,FIELD,ABORT,0,OK);
        check(reload(b).escorts.live(OWNER).count()==3,"aborting at the gate dismissed survivors");
        cases++;
    }
    private static void reusedName()throws IOException{
        var b=new VoyageBook();
        int label=-1;
        for(int generation=1;generation<=4;generation++){
            order(b,FARM,HIRE,1,OK);
            b=reload(b);
            var c=b.escorts.live(OWNER);
            check(c.issue[1]==generation&&c.dead==generation-1&&c.count()==1,"replacement identity");
            if(generation==1)label=c.name(1);
            if(generation==4){
                check(c.name(1)==label,"expected the same label on a different recruit");
                return;
            }
            depart(b,false);
            check(c.drop(1),"missing hire");
            order(b,FIELD,ABORT,0,OK);
        }
    }
    public static void main(String[] args)throws IOException{
        var start=veterans();
        for(var result:Result.values())if(result!=Result.NONE)
            for(int gear=0;gear<8;gear++)for(int dead=0;dead<8;dead++){
                try{transition(start,gear,dead,result);}
                catch(AssertionError error){throw new AssertionError(result+" gear="+gear+" dead="+dead,error);}
            }
        reusedName();
        System.out.printf("PARTY_TRANSITION_OK cases=%d generations=4 checks=%d binary=%d%n",cases,checks,reads);
    }
}
