package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.ReedGateDesk.Action.*;

/** Both ledgers are exercised with their real codecs. The only positive
 * evidence is the same live-opponent wound that earns promotion. */
public final class ReedPayCheck {
    private static final UUID A=new UUID(71,1),B=new UUID(71,2),HORSE=new UUID(71,3),ZERO=new UUID(0,0);
    private static final long START=100,WAR=START+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE;
    private static final long CYCLE=END+ReedFront.REST-START;
    private static int checks,reads,rejected;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static VoyageBook reload(CompoundTag t)throws IOException{
        var b=VoyageBook.read(zip(t));
        check(!b.locked()&&!b.isDirty()&&save(b).equals(t),"purse round trip");
        return b;
    }
    private static ReedFront front(CompoundTag t)throws IOException{
        var f=ReedFront.read(zip(t));
        check(!f.locked()&&save(f).equals(t),"front round trip");
        return f;
    }
    private static CompoundTag receipt(CompoundTag t){
        return t.getList("reedPayments",Tag.TAG_COMPOUND).getCompound(0);
    }
    private static void corrupt(VoyageBook b,Consumer<CompoundTag> damage)throws IOException{
        var t=save(b);damage.accept(t);
        var broken=VoyageBook.read(zip(t));
        check(broken.locked()&&save(broken).equals(t)&&!broken.payments.paid(A,receipt(t).hasUUID("battle")?
                receipt(t).getUUID("battle"):ZERO),"do not overwrite corrupt claims");
        rejected++;
    }
    private static ReedFront open(){
        var f=new ReedFront();
        check(f.step(START,true,0),"first standoff");
        return f;
    }
    private static void fight(ReedFront f,int side,int n,boolean win){
        int foe=side==1?3:0;
        check(f.join(A,side)&&f.step(WAR+n*CYCLE,true,0),"real fighting");
        check(f.witness(A,f.batch(),foe,20,17)&&f.wound(foe,17),"hostile contact");
        check(f.step(END+n*CYCLE,true,win?side:3-side)&&f.phase()==Phase.TRUCE&&
                f.service(A,side).won()==win,"settled");
    }
    private static ReedFront won(int side){
        var f=open();
        check(f.enlist(A,side),"signed");
        fight(f,side,0,true);
        return f;
    }
    private static void packet(ReedFront f,int side,ReedPay.View view,boolean offered){
        var page=new ReedGateDesk.Page(71,52,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(A),f.supplied(),0,999,true,ReedGateDesk.Notice.NONE,f.service(A,side),f.bows(),
                f.arrows(1),f.arrows(2),view,null,false);
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(buffer);
            var next=ReedGateDesk.Page.read(buffer);
            check(page.equals(next)&&next.permits(PAY)==offered&&!buffer.isReadable(),"post price and authority");
        }finally{buffer.release();}
    }
    private static void excluded(int side)throws IOException{
        var b=new VoyageBook();
        var pristine=save(b);
        for(int mode=0;mode<=4;mode++){
            var f=open();
            int foe=side==1?3:0;
            if(mode>0)check(f.enlist(A,side),"sign first");
            check(f.join(A,side)&&f.step(WAR,true,0),"fight");
            check(!f.witness(A,f.batch(),foe,20,20),"no damage");
            if(mode!=1){
                check(f.witness(A,f.batch(),foe,20,19)==(mode>0)&&f.wound(foe,19),"volunteer or hit");
                if(mode==2)check(f.withdraw(A),"withdrew");
            }
            check(b.payments.quote(b,f,A,side)==null,"pending");
            check(f.step(END,true,mode==3?3-side:side),"finish");
            if(mode==0)check(f.enlist(A,side),"post-battle signing");
            f=front(save(f));
            if(mode==4){
                check(b.payments.quote(b,f,A,side)!=null,"positive control");
                check(b.payments.quote(b,f,B,side)==null&&b.payments.quote(b,f,A,3-side)==null,"identity");
            }else check(b.payments.quote(b,f,A,side)==null,"no earned victory");
        }
        var report=open();
        long at=START+3*CYCLE;
        check(report.enlist(A,side)&&report.step(at,true,0)&&report.summon(A,report.batch(),side,at)&&
                report.reply(A,report.batch(),side,at,REPORT),"acknowledge assembly");
        check(report.step(END+3*CYCLE,true,side)&&report.muster(A).reports()==1&&
                b.payments.quote(b,report,A,side)==null,"attendance is not a wound");
        check(!b.account(A)&&save(b).equals(pristine),"no incidental wage or new account");
    }
    private static void first(int side,boolean legacy)throws IOException{
        var t=save(won(side));
        if(legacy){
            var row=t.getList("service",Tag.TAG_COMPOUND).getCompound(0);
            row.remove("muster");row.putInt("v",1);
        }
        var f=front(t);
        var battle=f.batch();
        var b=reload(save(new VoyageBook()));
        var before=save(b);
        var q=b.payments.quote(b,f,A,side);
        check(q!=null&&q.view().amount()==6&&q.view().silver()==6&&q.view().unpaid()==1&&
                battle.equals(q.victory()),"first award");
        packet(f,side,q.view(),true);packet(f,3-side,q.view(),false);
        check(!b.payments.collect(b,f,B,side,q)&&!b.payments.collect(b,f,A,3-side,q)&&
                !b.payments.collect(b,f,A,side,null)&&!b.payments.collect(b,f,A,side,
                new ReedPay.Offer(A,battle,side,battle,new ReedPay.View(1,999,6))),"no client price");
        check(save(b).equals(before)&&!b.account(A)&&!b.isDirty(),"opening and cancelling");
        check(b.payments.collect(b,f,A,side,q)&&b.isDirty()&&b.coins(A)==SaddleBook.PRICE&&
                b.payments.paid(A,battle)&&!b.payments.paid(B,battle)&&!b.payments.collect(b,f,A,side,q),
                "one personal payment");
        check(save(f).equals(t)&&f.service(A,side).merit()==1,"career unchanged");
        b=reload(save(b));f=front(save(f));
        check(!b.payments.collect(b,f,A,side,q)&&b.payments.quote(b,f,A,side)==null&&
                b.coins(A)==12&&f.promote(A,side),"reload and promotion");
        check(b.mounts.buy(b,A,HORSE,12)&&b.coins(A)==0,"horse without escort work");
        b=reload(save(b));
        check(HORSE.equals(b.mounts.owned(A))&&b.payments.paid(A,battle)&&
                b.payments.quote(b,f,A,side)==null,"spent reward stays collected");
    }
    private static void campaign(int side)throws IOException{
        var f=won(side);
        var b=new VoyageBook();
        var old=b.payments.quote(b,f,A,side);
        var one=f.batch();
        check(f.promote(A,side)&&f.step(START+CYCLE,true,0),"regular");
        check(!b.payments.collect(b,f,A,side,old),"expired post");
        fight(f,side,1,true);
        var two=f.batch();
        check(f.commission(A,side)&&f.retire(A,side),"retired captain");
        var q=b.payments.quote(b,f,A,side);
        check(q.view().unpaid()==2&&b.payments.collect(b,f,A,side,q)&&b.coins(A)==12&&
                !b.payments.collect(b,f,A,side,q),"deferred pay one at a time");
        f=front(save(f));b=reload(save(b));
        check(b.payments.paid(A,one)!=b.payments.paid(A,two)&&b.payments.quote(b,f,A,side).view().unpaid()==1,
                "one victory left");
        check(f.step(START+2*CYCLE,true,0)&&f.enlist(A,3-side),"new colours");
        check(b.payments.quote(b,f,A,side)==null&&b.payments.quote(b,f,A,3-side)==null,"foreign credit");
        fight(f,3-side,2,true);
        var three=f.batch();
        check(b.payments.collect(b,f,A,3-side,b.payments.quote(b,f,A,3-side))&&
                b.payments.paid(A,three)&&b.coins(A)==18,"other banner paid");
        check(f.retire(A,3-side)&&f.step(START+3*CYCLE,true,0)&&f.enlist(A,side),"original banner");
        f=front(save(f));b=reload(save(b));
        q=b.payments.quote(b,f,A,side);
        check(q!=null&&q.view().unpaid()==1&&b.payments.collect(b,f,A,side,q)&&
                b.payments.paid(A,one)&&b.payments.paid(A,two)&&b.coins(A)==24,"returning veteran");
        check(f.service(A,side).merit()==2&&b.payments.quote(b,f,A,side)==null,"no repeat");
        check(reload(save(b)).payments.paid(A,three),"all receipts survive");
        check(b.payments.quote(b,won(side),A,side)==null,"different front backup");
    }
    private static void wallet()throws IOException{
        var b=new VoyageBook();var f=won(1);
        var initial=b.payments.quote(b,f,A,1);
        b.credit(A,Long.MAX_VALUE-6);
        var over=b.payments.quote(b,f,A,1);
        packet(f,1,over.view(),false);
        check(!b.payments.collect(b,f,A,1,initial)&&!b.payments.collect(b,f,A,1,over)&&
                !b.payments.paid(A,f.batch())&&b.coins(A)==Long.MAX_VALUE,"full purse and changed quote");
        b.credit(A,-6);
        var exact=b.payments.quote(b,f,A,1);
        check(b.payments.collect(b,f,A,1,exact)&&reload(save(b)).coins(A)==Long.MAX_VALUE,"exact fit");
    }
    private static void layers()throws IOException{
        var b=new VoyageBook();var f=open();
        var order=b.orders.quote(b,A,100);
        check(b.orders.act(b,A,100,order,GrainOrders.Act.SIGN)==GrainOrders.Result.OK,"v16");
        var e=b.escorts;
        check(e.act(b,A,EscortLedger.Place.FARM,EscortLedger.Act.FOOD,0,e.view(A).revision,
                b.coins(A),100,b.grainPrice(100),true)==EscortLedger.Answer.OK&&
                b.pledge.send(b,f,A,f.batch(),1,e.live(A).revision),"v17");
        String actor=MarchDelivery.Kind.SEED.stall;
        check(b.parcels.commit(b,B,actor,true,100,b.parcels.quote(b,B,actor,true,100)),"v18");
        check(f.enlist(A,1),"sign after supplying");
        fight(f,1,0,true);
        b=reload(save(b));
        check(b.payments.collect(b,f,A,1,b.payments.quote(b,f,A,1)),"outer payment");
        b=reload(save(b));
        var t=save(b);
        check(t.getInt("version")==19&&t.getInt("beforeReedPayments")==18&&
                t.getInt("beforeMarchParcels")==17&&t.getInt("beforeReedSupplies")==16&&
                b.pledge.side(f.batch())==1&&b.orders.view(A).done()==0&&b.parcels.ticket(B)!=null&&
                b.coins(A)==10&&b.coins(B)==6,"nested ledger");
        receipt(t).putInt("amount",9);
        check(reload(t).coins(A)==10,"historical tariff is not today's price");
        corrupt(b,v->v.remove("reedPayments"));
        corrupt(b,v->v.putInt("beforeReedPayments",19));
        corrupt(b,v->v.putInt("version",18));
        corrupt(b,v->v.putInt("version",20));
        corrupt(b,v->v.getList("reedPayments",Tag.TAG_COMPOUND).add(receipt(v).copy()));
        corrupt(b,v->receipt(v).putUUID("player",HORSE));
        corrupt(b,v->receipt(v).putUUID("battle",ZERO));
        corrupt(b,v->receipt(v).putInt("side",3));
        corrupt(b,v->receipt(v).putInt("amount",0));
        corrupt(b,v->receipt(v).putLong("amount",6));
        corrupt(b,v->receipt(v).putString("other","unknown"));
    }
    private static void independent()throws IOException{
        var b=new VoyageBook();var f=open();
        for(var id:new UUID[]{A,B})check(f.enlist(id,1)&&f.join(id,1),"two soldiers");
        check(f.step(WAR,true,0)&&f.witness(A,f.batch(),3,20,18)&&f.wound(3,18)&&
                f.witness(B,f.batch(),3,18,16)&&f.wound(3,16)&&f.step(END,true,1),"shared fight");
        var qa=b.payments.quote(b,f,A,1);var qb=b.payments.quote(b,f,B,1);
        check(!b.payments.collect(b,f,A,1,qb)&&b.payments.collect(b,f,A,1,qa)&&
                !b.account(B)&&b.payments.collect(b,f,B,1,qb),"personal awards");
        b=reload(save(b));
        check(b.coins(A)==12&&b.coins(B)==12&&b.payments.paid(A,f.batch())&&
                b.payments.paid(B,f.batch()),"same fight, separate purses");
    }
    private static void held()throws IOException{
        var b=new VoyageBook();var f=won(1);
        long at=START+3*CYCLE;
        check(f.step(at,true,0)&&f.summon(A,f.batch(),1,at)&&f.reply(A,f.batch(),1,at,DECLINE),
                "voluntary refusal");
        for(int tick=1;tick<=ReedFront.MUSTER;tick++)f.observeDuty(A,at+tick,true);
        check(f.step(at+ReedFront.MUSTER,true,0)&&f.muster(A).held()&&f.step(END+3*CYCLE,true,1),
                "continuous refusal");
        f=front(save(f));
        check(b.payments.quote(b,f,A,1)==null&&f.reply(A,f.batch(),1,END+3*CYCLE,REVIEW)&&
                b.payments.quote(b,f,A,1).view().unpaid()==1&&!b.account(A),"review does not pay");
    }
    private static void unreadable()throws IOException{
        var path=Files.createTempFile(Path.of("."),"reed-pay-",".fixture");
        try{
            Files.writeString(path,"broken data");
            var b=VoyageBook.missing(path);
            check(b.locked()&&b.payments.quote(b,won(1),A,1)==null,"bad file is not an empty purse");
            b.setDirty();
            b.save(path.toFile());
            check(Files.readString(path).equals("broken data"),"preserve unreadable original");
        }finally{Files.deleteIfExists(path);}
        check(!VoyageBook.missing(path).locked(),"new world");
    }
    private static void language()throws IOException{
        for(String locale:new String[]{"zh_cn","en_us"}){
            String resource="/assets/crownatlas/lang/"+locale+".json";
            try(var r=new InputStreamReader(ReedPayCheck.class.getResourceAsStream(resource),StandardCharsets.UTF_8)){
                var lang=JsonParser.parseReader(r).getAsJsonObject();
                for(String key:new String[]{"collect","ask","paid","full","hint"}){
                    String value=lang.get("journey.crownatlas.front.pay."+key).getAsString();
                    int slots=switch(key){case "ask"->4;case "paid"->2;case "full"->0;default->1;};
                    check(!value.isBlank()&&value.split("%s",-1).length==slots+1,locale+" "+key);
                }
            }
        }
    }
    public static void main(String... args)throws IOException{
        for(int side:new int[]{1,2}){
            excluded(side);first(side,true);first(side,false);campaign(side);
        }
        wallet();layers();independent();held();unreadable();language();
        System.out.println("REED_PAY_OK checks="+checks+" compressed="+reads+" rejected="+rejected+
                " sides=2 silver=6->12->horse");
    }
}
