package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Headless tests for the receipt, projectile permit, campaign clock and
 * the real purse codec. Physical attacks are verified by the client route. */
public final class SandWagesCheck {
    private static final UUID A=new UUID(76,1),B=new UUID(76,2),ARROW=new UUID(76,3),ZERO=new UUID(0,0);
    private static final long START=100,WAR=START+SandFront.MUSTER,END=WAR+SandFront.BATTLE;
    private static final long CYCLE=END-START+SandFront.REST;
    private static int checks,reads,rejected;
    private static void check(boolean ok,String description){
        if(!ok)throw new AssertionError(description);checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var sink=new ByteArrayOutputStream();NbtIo.writeCompressed(t,sink);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(sink.toByteArray()));
    }
    private static SandFront reload(SandFront f)throws IOException{
        var disk=zip(f.save(new CompoundTag()));var next=SandFront.read(disk);
        check(!next.locked()&&!next.isDirty()&&next.save(new CompoundTag()).equals(disk),"battle replay");
        return next;
    }
    private static VoyageBook read(CompoundTag t)throws IOException{
        var b=VoyageBook.read(zip(t));
        check(!b.locked()&&!b.isDirty()&&save(b).equals(t),"purse replay");
        return b;
    }
    private static CompoundTag row(CompoundTag t){return t.getList("sandWages",Tag.TAG_COMPOUND).getCompound(0);}
    private static void bad(VoyageBook b,Consumer<CompoundTag> corrupt)throws IOException{
        var raw=save(b);corrupt.accept(raw);
        // Compare against the actual NBT handed to the loader. Separate
        // floating-point NaN tags do not compare equal across an encoding.
        var data=zip(raw);
        var loaded=VoyageBook.read(data);
        check(loaded.locked()&&save(loaded).equals(data)&&!loaded.account(A)&&
                !loaded.wages.earned(A,row(data).hasUUID("battle")?row(data).getUUID("battle"):ZERO,1),
                "preserve unsupported receipt");
        rejected++;
    }
    private static SandFront start(int side){
        var f=new SandFront();
        check(f.step(START,true,0)&&f.join(A,side)&&f.step(WAR,true,0),"signed battle");
        return f;
    }
    private static void wound(VoyageBook b,SandFront f,int foe,float left,long tick){
        float before=f.hp(foe);
        check(f.wound(f.batch(),foe,left)&&b.wages.witness(b,f,A,f.batch(),foe,before,left,tick),"real loss");
        check(b.wages.earned(A,f.batch(),f.sideOf(A))&&!b.wages.paid(A,f.batch())&&b.isDirty(),"receipt at impact");
        check(!b.wages.witness(b,f,A,f.batch(),foe,before,left,tick)&&
                b.wages.quote(b,f,A,f.sideOf(A),tick)==null,"no repeat or early payment");
    }
    private static void visit(int side,int winner)throws IOException{
        var f=start(side);var b=new VoyageBook();var battle=f.batch();
        var backup=reload(f);
        b.credit(A,-4);
        int slot=side==1?22:20,friend=side==1?20:22;
        float left=winner==side?0:15.5f;
        wound(b,f,slot,left,WAR+8);
        b=read(save(b));f=reload(f);
        check(b.coins(A)==2&&b.wages.earned(A,battle,side)&&!b.wages.earned(A,battle,3-side)&&
                !b.wages.earned(B,battle,side),"only injured foe issued proof");
        check(backup.step(END,true,side)&&b.wages.quote(b,backup,A,side,END)==null,"older field lacks wound");
        if(winner==0)check(f.wound(battle,friend,left),"balanced casualties");
        check(f.step(END,true,winner)&&f.phase()==Phase.TRUCE&&f.owner()==winner&&f.sideOf(A)==0,"resolved battle");
        var ledger=save(b);var field=f.save(new CompoundTag());
        var quote=b.wages.quote(b,f,A,side,END);
        int pay=winner==side?5:2;
        check(quote!=null&&quote.fits()&&quote.who().equals(A)&&quote.side()==side&&quote.batch().equals(battle)&&
                quote.winner()==winner&&quote.amount()==pay&&quote.silver()==2,"original flag tariff");
        check(b.wages.quote(b,f,A,side,END-1)==null&&b.wages.quote(b,f,A,side,END+SandFront.REST)==null&&
                !b.wages.collect(b,f,A,side,END+SandFront.REST,quote),"only in truce");
        check(!b.wages.collect(b,f,B,side,END,quote)&&!b.wages.collect(b,f,A,3-side,END,quote)&&
                !b.wages.collect(b,f,A,side,END,null)&&!b.wages.collect(new VoyageBook(),f,A,side,END,quote),"binding");
        check(!b.wages.collect(b,f,A,side,END,new SandWages.Offer(A,battle,side,winner,99,2))&&
                !b.wages.collect(b,f,A,side,END,new SandWages.Offer(A,ARROW,side,winner,pay,2))&&
                !b.wages.collect(b,f,A,side,END,new SandWages.Offer(A,battle,side,3,pay,2)),"forged terms");
        check(save(b).equals(ledger)&&!b.isDirty(),"preview and refusal do not mutate account");
        b=read(ledger);f=reload(f);
        check(b.wages.collect(b,f,A,side,END+SandFront.REST-1,quote)&&b.coins(A)==2+pay&&
                b.wages.paid(A,battle)&&!b.wages.paid(B,battle)&&b.isDirty(),"claim on last valid tick");
        check(field.equals(f.save(new CompoundTag()))&&!b.wages.collect(b,f,A,side,END+SandFront.REST-1,quote),
                "unchanged field and no repeat");
        b=read(save(b));f=reload(f);
        check(b.wages.earned(A,battle,side)&&b.wages.paid(A,battle)&&!b.wages.collect(b,f,A,side,END+1,quote)&&
                b.wages.quote(b,f,A,side,END+1)==null&&b.coins(A)==2+pay,"paid receipt survives");
        b.credit(A,-pay);
        check(!b.wages.collect(b,f,A,side,END+1,quote)&&b.coins(A)==2,"restoring old balance gives no second fee");
    }
    private static void rejectedHits()throws IOException{
        var b=new VoyageBook();var pristine=save(b);
        var f=new SandFront();
        check(f.step(START,true,0)&&f.join(A,1)&&f.withdraw(A)&&f.step(WAR,true,0),"volunteer changed mind");
        check(f.wound(f.batch(),3,18)&&!b.wages.witness(b,f,A,f.batch(),3,20,18,WAR),"withdrawn");
        f=start(1);
        check(!b.wages.witness(b,f,A,f.batch(),3,20,20,WAR)&&!b.wages.witness(b,f,A,f.batch(),3,20,10,WAR),
                "shield or unreported wound");
        check(f.wound(f.batch(),3,8)&&f.wound(f.batch(),0,8),"real injuries");
        check(!b.wages.witness(b,f,A,f.batch(),0,20,8,WAR)&&!b.wages.witness(b,f,B,f.batch(),3,20,8,WAR)&&
                !b.wages.witness(b,f,A,ARROW,3,20,8,WAR)&&!b.wages.witness(b,f,A,f.batch(),24,20,0,WAR)&&
                !b.wages.witness(b,f,A,f.batch(),3,20,8,WAR-1)&&!b.wages.witness(b,f,A,f.batch(),3,20,8,END)&&
                !b.wages.witness(b,f,A,f.batch(),3,Float.NaN,8,WAR),"ineligible witnesses");
        check(f.step(END,true,1)&&!b.wages.witness(b,f,A,f.batch(),3,20,8,END)&&
                b.wages.quote(b,f,A,1,END)==null&&pristine.equals(save(b))&&!b.account(A)&&!b.isDirty(),
                "victory and participation alone do not pay");
        b=read(pristine);
        check(b.wages.quote(b,f,A,1,END)==null,"no retroactive wage");
    }
    private static void arrows(){
        var f=new SandFront();
        check(f.step(START,true,0)&&f.join(A,2)&&SandWages.flight(f,A,ARROW,START)==null,"no pre-fired arrow");
        check(f.step(WAR,true,0)&&SandWages.flight(f,B,ARROW,WAR)==null&&SandWages.flight(f,A,ZERO,WAR)==null,
                "no observer missile");
        var shot=SandWages.flight(f,A,ARROW,WAR+8);
        check(shot!=null&&shot.valid(f,A,ARROW,0,WAR+10)&&!shot.valid(f,B,ARROW,0,WAR+10)&&
                !shot.valid(f,A,B,0,WAR+10)&&!shot.valid(f,A,ARROW,4,WAR+10)&&
                !shot.valid(f,A,ARROW,0,WAR+7)&&!shot.valid(f,A,ARROW,0,WAR+209),"one live shot, enemy only");
        check(!shot.valid(start(2),A,ARROW,0,WAR+12)&&f.wound(f.batch(),0,0)&&
                !shot.valid(f,A,ARROW,0,WAR+20),"different battle or dead target");
        check(f.step(END,true,1)&&!shot.valid(f,A,ARROW,1,END)&&SandWages.flight(f,A,ARROW,END)==null,
                "truce stops attacks");
    }
    private static void campaigns()throws IOException{
        var b=new VoyageBook();var f=start(1);
        var old=reload(f);wound(b,f,3,17,WAR);
        check(f.step(END,true,1),"first battle");
        var seen=b.wages.quote(b,f,A,1,END);
        check(b.wages.collect(b,f,A,1,END,seen),"first payment");
        var previous=reload(f);
        check(f.step(START+CYCLE,true,0)&&f.join(A,2)&&f.step(WAR+CYCLE,true,0),"switched in new campaign");
        wound(b,f,0,14,WAR+CYCLE+4);
        b=read(save(b));
        check(!b.wages.collect(b,previous,A,1,END,seen)&&old.wound(old.batch(),3,17)&&
                !b.wages.witness(b,old,A,old.batch(),3,20,17,WAR),"reject earlier field saves");
        check(f.step(END+CYCLE,true,1)&&b.wages.quote(b,f,A,1,END+CYCLE)==null,"same faction as original hit only");
        var next=b.wages.quote(b,f,A,2,END+CYCLE);
        check(next.amount()==2&&b.wages.collect(b,f,A,2,END+CYCLE,next)&&b.coins(A)==13,"new campaign only");
        f=start(2);check(f.wound(f.batch(),0,17)&&!b.wages.witness(b,f,A,f.batch(),0,20,17,WAR),
                "different world cannot resurrect an earlier dispute");
        b=new VoyageBook();f=start(2);
        wound(b,f,0,11,WAR+4);
        check(f.step(START+CYCLE,false,0)&&f.phase()==Phase.PEACE&&b.wages.quote(b,f,A,2,START+CYCLE)==null,
                "unclaimed fee expired");
        check(f.step(START+CYCLE,true,0)&&f.join(A,2)&&f.step(WAR+CYCLE,true,0),"new dispute after missed pay");
        wound(b,f,0,18,WAR+CYCLE+9);
        check(f.step(END+CYCLE,false,0),"unattended resolution");
        next=b.wages.quote(b,f,A,2,END+CYCLE);
        check(next!=null&&b.wages.collect(b,f,A,2,END+CYCLE,next)&&b.coins(A)==6+next.amount(),
                "only the latest truce pays");
    }
    private static void balance()throws IOException{
        var b=new VoyageBook();var f=start(1);
        wound(b,f,5,1,WAR);
        check(f.step(END,true,1),"wheat win");
        var seen=b.wages.quote(b,f,A,1,END);
        b.credit(A,Long.MAX_VALUE-6);
        var full=b.wages.quote(b,f,A,1,END);
        check(!full.fits()&&!b.wages.collect(b,f,A,1,END,full)&&!b.wages.collect(b,f,A,1,END,seen)&&
                !b.wages.paid(A,f.batch())&&b.coins(A)==Long.MAX_VALUE,"overflow and stale wallet");
        b.credit(A,-5);
        check(b.wages.collect(b,f,A,1,END,b.wages.quote(b,f,A,1,END))&&read(save(b)).coins(A)==Long.MAX_VALUE,
                "exact fit");
    }
    private static void history()throws IOException{
        var b=new VoyageBook();
        String actor=MarchDelivery.Kind.PAD.stall;
        check(b.parcels.commit(b,B,actor,true,START,b.parcels.quote(b,B,actor,true,START)),"regional parcel");
        b=read(save(b));check(save(b).getInt("version")==18,"unchanged v18");
        var east=new ReedFront();long war=START+ReedFront.MUSTER,end=war+ReedFront.BATTLE;
        check(east.step(START,true,0)&&east.enlist(A,1)&&east.join(A,1)&&east.step(war,true,0)&&
                east.witness(A,east.batch(),3,20,17)&&east.wound(3,17)&&east.step(end,true,1),"eastern victory");
        check(b.payments.collect(b,east,A,1,b.payments.quote(b,east,A,1)),"eastern pay");
        b=read(save(b));check(save(b).getInt("version")==19,"unchanged v19");
        var letter=b.post.offer(b,east,A,1);
        check(b.post.take(b,east,A,1,letter),"dispatch");
        b=read(save(b));check(save(b).getInt("version")==20,"unchanged v20");
        var f=start(1);wound(b,f,3,17,WAR);
        var data=save(b);
        check(data.getInt("version")==21&&data.getInt("beforeSandWages")==20&&data.getInt("beforeReedPost")==19&&
                data.getInt("beforeReedPayments")==18,"nested wages");
        row(data).putInt("win",9);
        b=read(data);
        check(f.step(END,true,1)&&b.wages.quote(b,f,A,1,END).amount()==9&&
                b.wages.collect(b,f,A,1,END,b.wages.quote(b,f,A,1,END)),"historical rate");
        b=read(save(b));
        check(b.coins(A)==21&&b.coins(B)==6&&b.post.held(A).equals(letter)&&b.payments.paid(A,east.batch())&&
                b.parcels.ticket(B)!=null&&b.wages.paid(A,f.batch()),"all accounts retained");
        check(b.post.deliver(b,east,A,east.batch())==ReedPost.Result.PAID&&read(save(b)).coins(A)==25,
                "old dispatch still works");
    }
    private static void corrupt()throws IOException{
        var b=new VoyageBook();var f=start(1);wound(b,f,3,17,WAR);
        bad(b,t->t.remove("sandWages"));bad(b,t->t.remove("beforeSandWages"));
        bad(b,t->t.putInt("beforeSandWages",21));bad(b,t->t.putInt("version",20));bad(b,t->t.putInt("version",22));
        bad(b,t->t.getList("sandWages",Tag.TAG_COMPOUND).add(row(t).copy()));
        bad(b,t->row(t).putUUID("player",B));bad(b,t->row(t).putUUID("battle",ARROW));
        bad(b,t->row(t).putUUID("world",ZERO));bad(b,t->row(t).putLong("opened",START-1));
        bad(b,t->row(t).putLong("hit",END));bad(b,t->row(t).putInt("side",2));
        bad(b,t->row(t).putInt("slot",0));bad(b,t->row(t).putFloat("remaining",Float.NaN));
        bad(b,t->row(t).putFloat("remaining",20));bad(b,t->row(t).putInt("win",0));
        bad(b,t->row(t).putLong("win",5));bad(b,t->row(t).putInt("other",-1));
        bad(b,t->row(t).putInt("winner",0));bad(b,t->row(t).putString("extra","future"));
        check(f.step(END,true,1)&&b.wages.collect(b,f,A,1,END,b.wages.quote(b,f,A,1,END)),"paid fixture");
        bad(b,t->row(t).remove("winner"));bad(b,t->row(t).remove("closed"));
        bad(b,t->row(t).putLong("closed",WAR-1));bad(b,t->row(t).putInt("winner",-1));
        check(read(save(b)).wages.paid(A,f.batch()),"clean data unaffected");
    }
    public static void main(String... args)throws IOException{
        for(int side=1;side<=2;side++)for(int winner=0;winner<=2;winner++)visit(side,winner);
        rejectedHits();arrows();campaigns();balance();history();corrupt();
        System.out.println("SAND_WAGES_OK checks="+checks+" compressed="+reads+" rejected="+rejected+
                " fares=6->2->7/4 ledger=18+19+20+21");
    }
}
