package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortLedger.Place.*;
import static cn.crownatlas.EscortLedger.Answer.*;
import static cn.crownatlas.EscortLedger.Act.*;

/** Server arithmetic, no combat outcome prediction. Walking, hurt and survival
 * are explicit inputs. The ledger, stamina model, prices and NBT are real. */
public final class RoadCampaignCheck {
    private static final UUID PLAYER=new UUID(36,11), RUN=new UUID(36,12);
    private static int checks,reads;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag copy(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        var result=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(tag.equals(result),"binary save");
        reads++;
        return result;
    }

    // The four busy flags are the same inputs as RoadVigor.fight().
    private static void tick(RoadEffort bar,boolean swinging,boolean sprint,boolean shield,boolean bow){
        bar.advance(bar.tick()+1,swinging||sprint||shield||bow);
        if(sprint)bar.sprint();
    }
    private static RoadEffort fresh(){return new RoadEffort(PLAYER,RUN,new CompoundTag(),0);}
    private static void blade(int[] interval,int firstWeak){
        var bar=fresh();
        int[] trace=new int[12];
        int weak=0;
        for(int hit=1;hit<=trace.length;hit++){
            if(hit>1){
                int gap=interval[(hit-2)%interval.length];
                for(int t=1;t<=gap;t++)tick(bar,t<=6,false,false,false);
            }
            boolean strong=bar.swing();
            check(strong==bar.swing(),"sweep decision changed");
            if(weak==0&&!strong)weak=hit;
            trace[hit-1]=bar.points();
        }
        check(weak==firstWeak,"swing rhythm "+Arrays.toString(interval)+" first weak = "+weak);
        System.out.printf("BLADE interval=%s weak=%d after=%s%n",Arrays.toString(interval),weak,Arrays.toString(trace));
    }
    private static void tempo(){
        blade(new int[]{4},6);
        blade(new int[]{12},7);
        blade(new int[]{13},7);
        blade(new int[]{12,13},7);
        blade(new int[]{16},12);
        blade(new int[]{20},0);
        var bow=fresh();
        for(int shot=1;shot<=6;shot++){
            for(int t=1;t<=20;t++)tick(bow,false,false,false,true);
            check(bow.release()==(shot<=5),"draw restored");
        }
        check(bow.points()==0,"unpaid arrow");
        for(int t=1;t<=54;t++){
            tick(bow,false,false,false,false);
            check(bow.points()==Math.max(0,t-4)*2,"rest at "+t);
        }
        var defence=fresh();
        for(int n=1;n<=13;n++){
            for(int t=0;t<36;t++)tick(defence,false,false,true,false);
            check(defence.shield(new UUID(0,n),10)==(n<=12?10:4),"shield cost");
        }
        check(defence.points()==4,"shield held regenerated");
        var feet=fresh();
        for(int i=0;i<100;i++)tick(feet,false,true,false,false);
        check(feet.points()==0&&!feet.swing(),"sprint charge");
        System.out.println("TEMPO bowWeak=6 shieldPartial=13 sprintEmpty=100 rested20=14 rested100=54");
    }

    private VoyageBook book=new VoyageBook();
    private CompoundTag data=new CompoundTag();
    private long time;
    private Company team(){return book.escorts.view(PLAYER);}
    private long coins(){return book.coins(PLAYER);}
    private CompoundTag profile(){return RoadEffort.profile(data,PLAYER,true);}
    private int rank(){return RoadEffort.rank(RoadEffort.profile(data,PLAYER,false));}
    private void rejoin()throws IOException{
        var tag=book.save(new CompoundTag());
        var loaded=VoyageBook.read(copy(tag));
        check(!loaded.locked()&&loaded.save(new CompoundTag()).equals(tag),"lost campaign");
        book=loaded;
        data=copy(data);
    }
    private void act(Place place,Act a,int i,Answer want){
        var before=team().revision;
        long silver=coins();
        int price=book.escorts.quote(time);
        var result=book.escorts.act(book,PLAYER,place,a,i,before,silver,time,price,true);
        check(result==want,"action "+a+" yielded "+result);
        if(want!=OK)check(before==team().revision&&silver==coins(),"failed order committed");
        else check(book.escorts.act(book,PLAYER,place,a,i,before,silver,time,price,true)==CHANGED,"duplicate order");
    }
    private void begin(boolean forest){
        act(FARM,START,0,OK);
        var c=team();
        for(int t=0;t<MEAL;t++)c.stepClock();
        check(c.ate&&!c.stepClock(),"duplicate meal");
        c.metres=EscortTrail.route(false).fork();
        c.advance(Stage.FORK);
        act(FIELD,forest?WOODS:DIRECT,0,OK);
        if(!forest){
            c.metres+=12;
            c.hp[3]=c.hp[4]=FULL;
            c.advance(Stage.FIGHT);
        }
    }
    private void contact(boolean damaged)throws IOException{
        UUID run=team().run;
        var effort=new RoadEffort(PLAYER,run,profile(),time);
        check(effort.swing(),"fresh effort");
        if(damaged)check(Math.abs(effort.hit(10,true,rank())-(10+.4*rank()))<1e-5,"rank damage");
        int points=effort.points(),food=team().food,skill=rank();
        team().hp[4]=11;
        rejoin();
        check(run.equals(team().run)&&team().stage==Stage.FIGHT&&team().hp[4]==11&&
                team().hp[3]==FULL&&team().hp[5]==0&&food==team().food&&skill==rank(),"restored roles or meals");
        time+=1000;
        check(new RoadEffort(PLAYER,run,profile(),time).points()==points,"offline refill");
    }
    private void deliver(boolean forest,boolean hit)throws IOException{
        int prior=rank();
        begin(forest);
        if(!forest){
            contact(hit);
            check(team().drop(3)&&team().drop(4),"missing enemy");
        }
        var c=team();
        var path=EscortTrail.route(forest);
        c.metres=path.merge();c.advance(Stage.CLEAR);
        c.metres=path.length();c.advance(Stage.ARRIVED);
        UUID run=c.run;
        int total=c.delivered;
        long purse=coins();
        rejoin();
        check(rank()==prior&&team().run.equals(run)&&team().woods==forest,"premature training");
        long quote=team().revision;
        act(SHELTER,GIVE,0,OK);
        int gain=RoadEffort.award(RoadEffort.profile(data,PLAYER,false),run,forest);
        int expected=hit&&!forest&&prior<3?prior+1:0;
        check(gain==expected,"bad rank award");
        rejoin();
        check(book.escorts.act(book,PLAYER,SHELTER,GIVE,0,quote,purse,time,book.escorts.quote(time),true)==CHANGED,
                "stale payment after reload");
        check(RoadEffort.award(profile(),run,forest)==0&&team().delivered==total+1&&
                coins()==purse+(forest?LOW:HIGH)&&rank()==Math.max(prior,expected),"paid twice or missed rank");
    }
    private static void equalEffort(){
        // Same six ticks of swing, four ticks' delay and two points per
        // resting tick. NPCs may abstain when the player chooses a weak hit.
        var npc=new RoadReserve(RUN,3);
        var p=fresh();
        int weak=0;
        for(int t=0;t<390;t++){
            boolean busy=t%13>=1&&t%13<=6;
            npc.advance(t,busy);
            p.advance(t,busy);
            if(t%13==0){
                boolean swing=p.swing();
                if(!swing)weak++;
                check(npc.commit(false)==swing,"different debit");
            }
            check(p.points()==npc.points(),"different swing recovery at "+t);
        }
        check(weak>0,"pressure too low");
        npc=new RoadReserve(RUN,0);p=fresh();
        for(int t=1;t<=150;t++){
            p.advance(t,true);
            if(t%10==0){
                var source=new UUID(99,t);
                float blocked=p.shield(source,10);
                check(npc.shield(t,source,10)==blocked&&npc.shield(t,source,10)==blocked,"shield receipt");
            }
            npc.advance(t,true);
            check(npc.points()==p.points(),"different block cost");
        }
        check(npc.points()==4,"partial block threshold");
        npc=new RoadReserve(RUN,BOWMAN);p=fresh();
        for(int t=0;t<400;t++){
            boolean drawing=t%51>=6&&t%51<=28;
            npc.advance(t,drawing);p.advance(t,drawing);
            if(t%51==28)check(npc.commit(true)&&p.release()&&!npc.commit(true),"release receipt");
            check(npc.points()==p.points(),"different bow recovery at "+t);
        }
    }
    private void reserves()throws IOException{
        act(FARM,Act.HIRE,0,OK);
        act(FARM,KIT,0,OK);
        begin(false);
        rejoin();
        check(team().effort[0]==null&&team().effort[BOWMAN]==null,"legacy fight changed");
        var run=team().run;
        var guard=team().effort[0]=new RoadReserve(run,0);
        var bow=team().effort[BOWMAN]=new RoadReserve(run,BOWMAN);
        guard.advance(100,true);guard.raise();
        check(guard.shield(100,PLAYER,10)==10,"guard blocked");
        bow.advance(100,true);
        check(bow.commit(true),"opening shot");
        team().arrowsSpent++;
        var raw=book.save(new CompoundTag());
        var row=raw.getCompound(EscortSave.KEY).getList("records",10).getCompound(0);
        for(int i=0;i<7;i++){
            var invalid=bow.save();invalid[i]=Long.MAX_VALUE;
            row.putLongArray("effort4",invalid);
            check(VoyageBook.read(copy(raw)).locked(),"invalid reserve "+i);
        }
        row.putLongArray("effort4",bow.save());
        row.putLongArray("effort1",guard.save());
        check(VoyageBook.read(copy(raw)).locked(),"empty slot got reserve");
        row.remove("effort1");
        row.putLongArray("effort3",bow.save());
        check(VoyageBook.read(copy(raw)).locked(),"archer timer on swordsman");
        rejoin();
        guard=team().effort[0];bow=team().effort[BOWMAN];
        guard.advance(99999,false);bow.advance(99999,false);
        check(guard.points()==92&&!guard.canRaise()&&bow.points()==80&&!bow.canDraw()&&
                team().arrowsSpent==1,"offline refill");
        for(int dt=1;dt<=23;dt++){
            bow.advance(99999+dt,false);
            check(bow.canDraw()==(dt==23),"bow cooldown");
        }
        check(bow.commit(true),"second shot");
        team().arrowsSpent++;
        bow.changeWeapon();
        for(int i=1;i<=18;i++)bow.advance(100022+i,true);
        check(bow.commit(false)&&bow.points()==60,"weapon switch reset");
        rejoin();
        bow=team().effort[BOWMAN];
        bow.advance(1000000,false);
        check(bow.points()==60&&bow.keepBlade()&&bow.recovering()&&team().arrowsSpent==2,"self reloaded");
        check(team().drop(BOWMAN)&&team().effort[BOWMAN]==null,"dead archer retained effort");
        act(FIELD,ABORT,0,OK);
        rejoin();
        check(team().effort[0]==null&&team().arrowsSpent==0,"retired entry retained effort");
    }
    // A synthetic last receipt must not turn a valid fight into a locked world.
    private void lastReceipt()throws IOException{
        act(FARM,Act.HIRE,0,OK);
        begin(false);
        long limit=Long.MAX_VALUE/2;
        var run=team().run;
        for(int slot:new int[]{0,3,BOWMAN})
            team().effort[slot]=RoadReserve.restore(run,slot,new long[]{100,0,limit-1,0,0,0,0});
        rejoin();
        var guard=team().effort[0];
        check(guard.shield(100,PLAYER,5)==5&&guard.shield(100,PLAYER,5)==5&&guard.points()==92,
                "last block charged twice");
        for(int slot:new int[]{3,BOWMAN}){
            var fighter=team().effort[slot];
            fighter.advance(100,true);
            check(fighter.commit(slot==BOWMAN)&&fighter.points()==80,"last attack refused");
        }
        team().arrowsSpent++;
        rejoin();
        for(int slot:new int[]{0,3,BOWMAN}){
            var fighter=team().effort[slot];
            for(int tick=0;tick<=RoadReserve.RELOAD;tick++)fighter.advance(tick,true);
            var before=fighter.save();
            check(before[2]==limit&&!fighter.recovering()&&before[4]==0,"not at receipt boundary");
            if(slot==0){
                check(fighter.shield(RoadReserve.RELOAD,PLAYER,5)==2&&
                        fighter.shield(RoadReserve.RELOAD,PLAYER,5)==2,"unpaid shield contact");
            }else check(!fighter.commit(slot==BOWMAN),"attack beyond final receipt");
            check(Arrays.equals(before,fighter.save()),"unreadable receipt or partial debit");
        }
        rejoin();
        var empty=team().effort[3]=RoadReserve.restore(run,3,new long[]{0,0,limit,0,0,0,0});
        empty.advance(500,true);
        check(!empty.commit(false)&&empty.save()[2]==limit,"exhaustion advanced a full counter");
        rejoin();
        var invalid=book.save(new CompoundTag());
        var row=invalid.getCompound(EscortSave.KEY).getList("records",10).getCompound(0);
        var bad=row.getLongArray("effort3");
        bad[2]=limit+1;
        row.putLongArray("effort3",bad);
        check(VoyageBook.read(copy(invalid)).locked(),"out-of-range receipt accepted");
        var other=new UUID(36,13);
        check(book.escorts.act(book,other,FARM,START,0,0,6,time,2,true)==OK,"blocked another traveller");
        rejoin();
        check(book.escorts.active(other)&&run.equals(team().run)&&team().arrowsSpent==1,"changed contracts");
    }
    private void quiver()throws IOException{
        begin(false);
        var run=team().run;
        for(int spent=0;spent<=QUIVER;spent++){
            team().arrowsSpent=spent;
            rejoin();
            check(team().arrowsSpent==spent&&run.equals(team().run)&&team().hp[BOWMAN]==FULL,
                    "arrows refilled on rejoin");
        }
        check(team().drop(BOWMAN)&&team().arrowsSpent==0,"retired bowman retained quiver");
        rejoin();
        check(team().hp[BOWMAN]==0&&team().arrowsSpent==0,"revived bowman");
        act(FIELD,ABORT,0,OK);
        begin(false);
        check(!run.equals(team().run)&&team().arrowsSpent==0,"new job inherited spent arrows");
    }
    private void progression()throws IOException{
        act(FARM,WEAPON,0,OK);act(FARM,SHIELD,0,OK);
        check(coins()==0,"sword and shield");
        for(Result reason:new Result[]{Result.FLED,Result.SLAIN,Result.MULE,Result.LOST}){
            begin(false);contact(true);
            if(reason==Result.FLED)act(FIELD,ABORT,0,OK);
            else{
                if(reason==Result.MULE)team().drop(MULE);
                book.escorts.close(book,team(),reason,time);
            }
            int failures=team().failed;
            rejoin();
            act(SHELTER,GIVE,0,CHANGED);
            check(team().last==reason&&team().failed==failures&&rank()==0&&coins()==0,"failed run paid");
        }
        check(team().failed==4,"lost failure");
        deliver(true,false);
        check(rank()==0&&coins()==6,"forest rescue");
        deliver(false,false);
        check(rank()==0&&coins()==15,"no-hit run");
        for(int i=1;i<=4;i++){
            deliver(false,true);
            check(rank()==Math.min(i,3),"progression");
        }
        check(coins()==51&&team().delivered==6&&team().failed==4,"campaign totals");
        System.out.printf("PROGRESSION ranks=0/1/2/3/3 damage=1.12 failed=%d completed=%d balance=%d%n",
                team().failed,team().delivered,coins());
    }
    private void prices(String kit,boolean woods,int escorts,Act... gear)throws IOException{
        for(var a:gear)act(FARM,a,0,OK);
        for(int i=0;i<escorts;i++)act(FARM,Act.HIRE,i,OK);
        if(escorts>0)act(FARM,FOOD,0,OK);
        long departure=coins();
        act(FARM,MAIL,0,NEED_COIN);
        deliver(woods,false);
        long first=coins();
        int trips=1;
        while(coins()<MAIL.price){
            if(escorts>0&&team().food<escorts)act(FARM,FOOD,0,OK);
            deliver(woods,false);
            check(++trips<4,"mail unreachable");
        }
        long before=coins();
        act(SHELTER,MAIL,0,OK);
        rejoin();
        check(coins()==before-MAIL.price&&team().count()==escorts,"mail charge or roster");
        System.out.printf(Locale.ROOT,"KIT %s route=%s guards=%d depart=%d first=%d net=%+d tripsToMail=%d afterMail=%d%n",
                kit,woods?"woods":"hard",escorts,departure,first,first-6,trips,coins());
    }
    public static void main(String[] args)throws IOException{
        tempo();
        equalEffort();
        new RoadCampaignCheck().reserves();
        new RoadCampaignCheck().lastReceipt();
        new RoadCampaignCheck().quiver();
        new RoadCampaignCheck().progression();
        // No deaths, repairs or replacement arrows. Guards eat from the stock
        // bought at the normal price. No equipment is bought more than once.
        for(boolean woods:new boolean[]{false,true}){
            new RoadCampaignCheck().prices("none",woods,0);
            new RoadCampaignCheck().prices("sword",woods,0,WEAPON);
            new RoadCampaignCheck().prices("shield",woods,0,SHIELD);
            new RoadCampaignCheck().prices("swordShield",woods,0,WEAPON,SHIELD);
            new RoadCampaignCheck().prices("bow12",woods,0,BOW);
            new RoadCampaignCheck().prices("bow24",woods,0,BOW,ARROWS);
            new RoadCampaignCheck().prices("bareGuard",woods,3);
            new RoadCampaignCheck().prices("shieldGuard",woods,2,SHIELD);
        }
        System.out.printf("ROAD_CAMPAIGN_OK checks=%d binary=%d%n",checks,reads);
    }
}
